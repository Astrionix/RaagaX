import { exports } from "cloudflare:workers";
import { evictDurableObject, runDurableObjectAlarm, runInDurableObject } from "cloudflare:test";
import { describe, expect, it } from "vite-plus/test";
import { JamRoom } from "../src/jamRoom.ts";
import type { WireParty, WirePreview } from "../src/partyState.ts";
import { isObjectLike } from "../src/partyState.ts";

interface ApiMembership {
	code: string;
	token: string;
	you: {
		memberId: string;
		isHost: boolean;
		connected: boolean;
		displayName: string;
	};
	party: WireParty;
}

interface ParsedTestFrame {
	type: string;
	isHost?: boolean;
	clientMs?: number | string | null;
	hostOnlyControl?: boolean;
	error?: string;
	videoId?: string;
	isPlaying?: boolean;
	queueItemsLen?: number;
	reason?: string;
}

function parseServerFrame(rawText: string): ParsedTestFrame | null {
	const raw: unknown = JSON.parse(rawText);
	if (!isObjectLike(raw)) {
		return null;
	}
	const fields = new Map(Object.entries(raw));
	const kind = fields.get("type");
	if (typeof kind !== "string") {
		return null;
	}

	const frame: ParsedTestFrame = { type: kind };
	const youRaw = fields.get("you");
	if (isObjectLike(youRaw)) {
		const h = new Map(Object.entries(youRaw)).get("isHost");
		if (typeof h === "boolean") {
			frame.isHost = h;
		}
	}
	const clientMsRaw = fields.get("clientMs");
	if (typeof clientMsRaw === "number" || typeof clientMsRaw === "string" || clientMsRaw === null) {
		frame.clientMs = clientMsRaw;
	}
	const hostOnlyRaw = fields.get("hostOnlyControl");
	if (typeof hostOnlyRaw === "boolean") {
		frame.hostOnlyControl = hostOnlyRaw;
	}
	const errRaw = fields.get("error");
	if (typeof errRaw === "string") {
		frame.error = errRaw;
	}
	const reasonRaw = fields.get("reason");
	if (typeof reasonRaw === "string") {
		frame.reason = reasonRaw;
	}

	const playbackRaw = fields.get("playback");
	if (isObjectLike(playbackRaw)) {
		const pbMap = new Map(Object.entries(playbackRaw));
		const playingRaw = pbMap.get("isPlaying");
		if (typeof playingRaw === "boolean") {
			frame.isPlaying = playingRaw;
		}
		const trackRaw = pbMap.get("track");
		if (isObjectLike(trackRaw)) {
			const vidRaw = new Map(Object.entries(trackRaw)).get("videoId");
			if (typeof vidRaw === "string") {
				frame.videoId = vidRaw;
			}
		}
	}

	const queueRaw = fields.get("queue");
	if (isObjectLike(queueRaw)) {
		const itemsRaw = new Map(Object.entries(queueRaw)).get("items");
		if (Array.isArray(itemsRaw)) {
			frame.queueItemsLen = itemsRaw.length;
		}
	}

	return frame;
}

function makeQueue(ws: WebSocket): {
	nextFrame: (
		predicate?: (f: ParsedTestFrame) => boolean,
		timeoutMs?: number,
	) => Promise<ParsedTestFrame>;
	close: () => Promise<void>;
} {
	const buffer: Array<ParsedTestFrame> = [];
	const waiters: Array<{
		predicate: (f: ParsedTestFrame) => boolean;
		resolve: (f: ParsedTestFrame) => void;
		reject: (err: Error) => void;
		timer: ReturnType<typeof setTimeout>;
	}> = [];
	let closed = false;
	const closeWaiters: Array<() => void> = [];

	ws.accept();
	ws.addEventListener("message", (event) => {
		if (typeof event.data !== "string") {
			return;
		}
		const parsed = parseServerFrame(event.data);
		if (!parsed) {
			return;
		}
		for (let i = 0; i < waiters.length; i++) {
			const w = waiters[i];
			if (w.predicate(parsed)) {
				waiters.splice(i, 1);
				clearTimeout(w.timer);
				w.resolve(parsed);
				return;
			}
		}
		buffer.push(parsed);
	});
	ws.addEventListener("close", () => {
		closed = true;
		while (closeWaiters.length > 0) {
			closeWaiters.shift()?.();
		}
	});

	return {
		nextFrame(predicate = () => true, timeoutMs = 2000) {
			const idx = buffer.findIndex(predicate);
			if (idx !== -1) {
				const [hit] = buffer.splice(idx, 1);
				return Promise.resolve(hit);
			}
			return new Promise((resolve, reject) => {
				const timer = setTimeout(() => {
					const pos = waiters.findIndex((w) => w.resolve === resolve);
					if (pos !== -1) {
						waiters.splice(pos, 1);
					}
					reject(new Error("Timed out waiting for WebSocket frame"));
				}, timeoutMs);
				waiters.push({ predicate, resolve, reject, timer });
			});
		},
		close() {
			if (closed) {
				return Promise.resolve();
			}
			return new Promise((resolve) => {
				closeWaiters.push(resolve);
				ws.close(1000, "done");
			});
		},
	};
}

function unwrapWs(res: Response): WebSocket {
	const ws = res.webSocket;
	if (!ws) {
		throw new Error("Expected upgraded WebSocket on response");
	}
	return ws;
}

async function createParty(
	opts: {
		userId?: string;
		deviceId?: string;
		displayName?: string;
		maxMembers?: number;
		autoplayEnabled?: boolean;
	} = {},
): Promise<ApiMembership> {
	const res = await exports.default.fetch("https://jam.example.com/api/parties", {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify({
			userId: opts.userId ?? "usr_host",
			deviceId: opts.deviceId ?? "dev_host",
			displayName: opts.displayName ?? "Host",
			maxMembers: opts.maxMembers ?? 5,
			autoplayEnabled: opts.autoplayEnabled ?? false,
		}),
	});
	expect(res.status).toBe(201);
	return res.json<ApiMembership>();
}

describe("Cloudflare Jam Worker & Durable Object", () => {
	it("serves stateless health, time, discovery, presence, and CORS routes", async () => {
		const health = await exports.default.fetch("https://jam.example.com/healthz");
		expect(health.status).toBe(200);
		const healthJson = await health.json<{ ok: boolean; serverMs: number }>();
		expect(healthJson.ok).toBe(true);
		expect(healthJson.serverMs).toBeGreaterThan(0);

		const time = await exports.default.fetch("https://jam.example.com/api/time");
		expect(time.status).toBe(200);
		expect((await time.json<{ serverMs: number }>()).serverMs).toBeGreaterThan(0);

		const root = await exports.default.fetch("https://jam.example.com/");
		expect(root.status).toBe(200);
		const rootJson = await root.json<{ service: string; maxMembers: number }>();
		expect(rootJson.service).toBe("raaga-listen-together");
		expect(rootJson.maxMembers).toBe(5);

		const cors = await exports.default.fetch("https://jam.example.com/api/parties", {
			method: "OPTIONS",
			headers: { Origin: "https://web.raaga.me" },
		});
		expect(cors.status).toBe(204);
		expect(cors.headers.get("Access-Control-Allow-Origin")).toBe("https://web.raaga.me");

		const presenceBad = await exports.default.fetch("https://jam.example.com/api/presence", {
			method: "POST",
			headers: { "Content-Type": "application/json" },
			body: JSON.stringify({ id: "not-a-uuid", platform: "browser", open: true }),
		});
		expect(presenceBad.status).toBe(400);

		const presenceOk = await exports.default.fetch("https://jam.example.com/api/presence", {
			method: "POST",
			headers: { "Content-Type": "application/json" },
			body: JSON.stringify({ id: crypto.randomUUID(), platform: "browser", open: true }),
		});
		expect(presenceOk.status).toBe(200);
		expect((await presenceOk.json<{ intervalSec: number }>()).intervalSec).toBe(300);
	});

	it("handles create, normalised code join, capacity 409, rejoin, preview, snapshot, invite, and leave", async () => {
		const created = await createParty({ maxMembers: 2, autoplayEnabled: true });
		expect(created.code).toHaveLength(6);
		expect(created.you.isHost).toBe(true);
		expect(created.party.playback.autoplayEnabled).toBe(true);

		const noisyCode = ` ${created.code.toLowerCase().replaceAll("0", "o").replaceAll("1", "i")} `;
		const joinRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${encodeURIComponent(noisyCode)}/join`,
			{
				method: "POST",
				headers: { "Content-Type": "application/json" },
				body: JSON.stringify({ userId: "usr_2", deviceId: "dev_2", displayName: "Listener" }),
			},
		);
		expect(joinRes.status).toBe(200);
		const joined = await joinRes.json<ApiMembership>();
		expect(joined.you.isHost).toBe(false);

		const fullRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}/join`,
			{
				method: "POST",
				headers: { "Content-Type": "application/json" },
				body: JSON.stringify({ userId: "usr_3", deviceId: "dev_3", displayName: "Third" }),
			},
		);
		expect(fullRes.status).toBe(409);
		expect((await fullRes.json<{ error: string }>()).error).toBe("party_full");

		const preview = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}/preview`,
		);
		expect(preview.status).toBe(200);
		const previewJson = await preview.json<WirePreview>();
		expect(previewJson.hostName).toBe("Host");
		expect(previewJson.memberCount).toBe(2);
		expect(previewJson.isFull).toBe(true);

		const unauthSnap = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}`,
		);
		expect(unauthSnap.status).toBe(401);

		const authSnap = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}`,
			{
				headers: { Authorization: `Bearer ${joined.token}` },
			},
		);
		expect(authSnap.status).toBe(200);

		const inviteRes = await exports.default.fetch(`https://jam.example.com/invite/${created.code}`);
		expect(inviteRes.status).toBe(200);
		expect(await inviteRes.text()).toContain(`raaga://party/${created.code}`);

		const leaveRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}/leave`,
			{
				method: "POST",
				headers: { Authorization: `Bearer ${created.token}` },
			},
		);
		expect(leaveRes.status).toBe(200);

		const afterLeave = await exports.default.fetch(
			`https://jam.example.com/api/parties/${created.code}`,
			{
				headers: { Authorization: `Bearer ${joined.token}` },
			},
		);
		const snapAfter = await afterLeave.json<WireParty>();
		expect(snapAfter.members).toHaveLength(1);
		expect(snapAfter.members[0].isHost).toBe(true);
	});

	it("supports WebSocket auth shapes, controls, host-only mode, queue limits, and kick", async () => {
		const host = await createParty({ maxMembers: 4 });
		const joinRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${host.code}/join`,
			{
				method: "POST",
				headers: { "Content-Type": "application/json" },
				body: JSON.stringify({ userId: "usr_2", deviceId: "dev_2", displayName: "Guest" }),
			},
		);
		const guest = await joinRes.json<ApiMembership>();

		const hostWsRes = await exports.default.fetch(
			`https://jam.example.com/ws/parties/${host.code}?token=${host.token}`,
			{ headers: { Upgrade: "websocket" } },
		);
		expect(hostWsRes.status).toBe(101);
		const hostWs = unwrapWs(hostWsRes);
		const hostSock = makeQueue(hostWs);
		const welcome = await hostSock.nextFrame((f) => f.type === "welcome");
		expect(welcome.isHost).toBe(true);

		const guestWsRes = await exports.default.fetch(
			`https://jam.example.com/ws/parties/${host.code}`,
			{
				headers: {
					Upgrade: "websocket",
					"Sec-WebSocket-Protocol": `raaga.v1, raaga.token.${guest.token}`,
				},
			},
		);
		expect(guestWsRes.status).toBe(101);
		expect(guestWsRes.headers.get("Sec-WebSocket-Protocol")).toBe("raaga.v1");
		const guestWs = unwrapWs(guestWsRes);
		const guestSock = makeQueue(guestWs);
		await guestSock.nextFrame((f) => f.type === "welcome");

		hostWs.send(JSON.stringify({ type: "ping", clientMs: 123_456 }));
		const pong = await hostSock.nextFrame((f) => f.type === "pong");
		expect(pong.clientMs).toBe(123_456);

		hostWs.send(JSON.stringify({ type: "control", action: "setHostOnlyControl", enabled: true }));
		const membersLocked = await guestSock.nextFrame(
			(f) => f.type === "members" && f.hostOnlyControl === true,
		);
		expect(membersLocked.hostOnlyControl).toBe(true);

		guestWs.send(JSON.stringify({ type: "control", action: "pause" }));
		const denied = await guestSock.nextFrame((f) => f.type === "error");
		expect(denied.error).toBe("host_only");

		hostWs.send(
			JSON.stringify({
				type: "control",
				action: "setTrack",
				track: { videoId: "vid0", title: "Song Zero", artist: "Artist", durationMs: 200_000 },
				positionMs: 1500,
				isPlaying: true,
			}),
		);
		const guestState = await guestSock.nextFrame((f) => f.type === "state" && f.videoId === "vid0");
		expect(guestState.isPlaying).toBe(true);

		const bulk25 = Array.from({ length: 25 }, (_, i) => ({
			videoId: `q_${i}`,
			title: `Track ${i}`,
			artist: "Artist",
		}));
		hostWs.send(JSON.stringify({ type: "control", action: "queueAdd", tracks: bulk25 }));
		const qFrame = await hostSock.nextFrame((f) => f.type === "queue");
		expect(qFrame.queueItemsLen).toBe(25);

		hostWs.send(
			JSON.stringify({
				type: "control",
				action: "queueAdd",
				track: { videoId: "overflow", title: "Overflow", artist: "Artist" },
			}),
		);
		const qFull = await hostSock.nextFrame((f) => f.type === "error");
		expect(qFull.error).toBe("queue_full");

		hostWs.send(JSON.stringify({ type: "control", action: "kick", memberId: guest.you.memberId }));
		const bye = await guestSock.nextFrame((f) => f.type === "bye");
		expect(bye.reason).toBe("kicked");

		await hostSock.close();
		await guestSock.close();
	});

	it("keeps member connected when replacement socket supersedes original socket", async () => {
		const host = await createParty();

		const ws1Res = await exports.default.fetch(`https://jam.example.com/ws/parties/${host.code}`, {
			headers: { Upgrade: "websocket", Authorization: `Bearer ${host.token}` },
		});
		const q1 = makeQueue(unwrapWs(ws1Res));
		await q1.nextFrame((f) => f.type === "welcome");

		const ws2Res = await exports.default.fetch(`https://jam.example.com/ws/parties/${host.code}`, {
			headers: { Upgrade: "websocket", Authorization: `Bearer ${host.token}` },
		});
		const q2 = makeQueue(unwrapWs(ws2Res));
		await q2.nextFrame((f) => f.type === "welcome");
		await q1.close();

		const snapRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${host.code}`,
			{
				headers: { Authorization: `Bearer ${host.token}` },
			},
		);
		const snap = await snapRes.json<WireParty>();
		expect(snap.members[0].connected).toBe(true);

		await q2.close();
	});

	it("restores room state from SQLite across Durable Object hibernation/eviction and purges via alarm", async () => {
		const host = await createParty({ displayName: "SQLite Host" });
		const stub = exports.JamRoom.getByName(host.code);

		await evictDurableObject(stub);

		const snapAfterEvict = await exports.default.fetch(
			`https://jam.example.com/api/parties/${host.code}`,
			{
				headers: { Authorization: `Bearer ${host.token}` },
			},
		);
		expect(snapAfterEvict.status).toBe(200);
		const snapJson = await snapAfterEvict.json<WireParty>();
		expect(snapJson.members[0].displayName).toBe("SQLite Host");

		await runInDurableObject(stub, (instance: JamRoom, state) => {
			expect(instance).toBeInstanceOf(JamRoom);
			const row = state.storage.sql
				.exec<{ data: string }>("SELECT data FROM room_state WHERE id = 1")
				.one();
			const rowData = String(row.data);
			const updated = rowData.replace(
				/"emptySinceMs":\d+/,
				`"emptySinceMs":${Date.now() - 130_000}`,
			);
			state.storage.sql.exec("UPDATE room_state SET data = ? WHERE id = 1", updated);
		});
		await evictDurableObject(stub);
		await runDurableObjectAlarm(stub);

		const afterExpiry = await exports.default.fetch(
			`https://jam.example.com/api/parties/${host.code}/preview`,
		);
		expect(afterExpiry.status).toBe(404);
	});

	it("auto-advances to the next queued track on DO alarm and validates malformed requests", async () => {
		const badJson = await exports.default.fetch("https://jam.example.com/api/parties", {
			method: "POST",
			headers: { "Content-Type": "application/json" },
			body: "{bad",
		});
		expect(badJson.status).toBe(422);

		const unknownRoom = await exports.default.fetch(
			"https://jam.example.com/api/parties/ZZZZZZ/preview",
		);
		expect(unknownRoom.status).toBe(404);

		const host = await createParty();
		const wsRes = await exports.default.fetch(
			`https://jam.example.com/ws/parties/${host.code}?token=${host.token}`,
			{ headers: { Upgrade: "websocket" } },
		);
		const ws = unwrapWs(wsRes);
		const sock = makeQueue(ws);
		await sock.nextFrame((f) => f.type === "welcome");

		ws.send(
			JSON.stringify({
				type: "control",
				action: "setQueue",
				queueIndex: 0,
				queue: [
					{ videoId: "t1", title: "Track 1", artist: "A", durationMs: 5000 },
					{ videoId: "t2", title: "Track 2", artist: "A", durationMs: 5000 },
				],
			}),
		);
		await sock.nextFrame((f) => f.type === "queue");

		ws.send(
			JSON.stringify({
				type: "control",
				action: "setTrack",
				queueIndex: 0,
				positionMs: 0,
				isPlaying: true,
				track: { videoId: "t1", title: "Track 1", artist: "A", durationMs: 5000 },
			}),
		);
		await sock.nextFrame((f) => f.type === "state" && f.videoId === "t1");

		const stub = exports.JamRoom.getByName(host.code);
		await runInDurableObject(stub, (_instance: JamRoom, state) => {
			const row = state.storage.sql
				.exec<{ data: string }>("SELECT data FROM room_state WHERE id = 1")
				.one();
			const updated = String(row.data).replace(
				/"anchorMs":\d+/,
				`"anchorMs":${Date.now() - 20_000}`,
			);
			state.storage.sql.exec("UPDATE room_state SET data = ? WHERE id = 1", updated);
		});
		await evictDurableObject(stub);
		await runDurableObjectAlarm(stub);

		const snapRes = await exports.default.fetch(
			`https://jam.example.com/api/parties/${host.code}`,
			{
				headers: { Authorization: `Bearer ${host.token}` },
			},
		);
		const snap = await snapRes.json<WireParty>();
		expect(snap.playback.track?.videoId).toBe("t2");
		expect(snap.playback.queueIndex).toBe(1);

		await sock.close();
	});
});

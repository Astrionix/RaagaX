import { DurableObject } from "cloudflare:workers";
import { JAM_CONFIG } from "./config.ts";
import {
	applyControlAction,
	authenticateMember,
	createPartyState,
	expiredMembers,
	isObjectLike,
	isPartyExpired,
	joinPartyMember,
	markConnected,
	parseIncomingClientFrame,
	parsePersistedPartyState,
	partyToWire,
	positionAt,
	previewToWire,
	removeMember,
	spendControlBudget,
	spendFrameBudget,
	stepQueueTrack,
	toMembersFrame,
	toQueueFrame,
	toStateFrame,
} from "./partyState.ts";
import type { JoinRequest, Member, PartyState, ServerFrame } from "./partyState.ts";

interface WsAttachment {
	memberId: string;
	connTag: string;
	replaced: boolean;
}

export interface RpcJsonReply {
	status: number;
	jsonBody: string;
}

export interface InviteInfo {
	active: boolean;
	code: string;
	memberCount: number;
	trackTitle: string;
	trackArtist: string;
}

function parseAttachment(raw: unknown): WsAttachment | null {
	if (!isObjectLike(raw)) {
		return null;
	}
	let memberId: string | undefined;
	let connTag = "";
	let replaced = false;
	for (const [k, v] of Object.entries(raw)) {
		if (k === "memberId" && typeof v === "string") {
			memberId = v;
		} else if (k === "connTag" && typeof v === "string") {
			connTag = v;
		} else if (k === "replaced" && typeof v === "boolean") {
			replaced = v;
		}
	}
	if (memberId === undefined) {
		return null;
	}
	return { memberId, connTag, replaced };
}

export class JamRoom extends DurableObject<Cloudflare.Env> {
	private party: PartyState | null = null;
	private encoder = new TextEncoder();

	constructor(ctx: DurableObjectState, env: Cloudflare.Env) {
		super(ctx, env);
		void ctx.blockConcurrencyWhile(async () => {
			this.ctx.storage.sql.exec(`
				CREATE TABLE IF NOT EXISTS room_state (
					id INTEGER PRIMARY KEY CHECK (id = 1),
					data TEXT NOT NULL
				)
			`);
			const rows = this.ctx.storage.sql
				.exec<{ data: string }>("SELECT data FROM room_state WHERE id = 1")
				.toArray();
			if (rows.length > 0) {
				try {
					const raw: unknown = JSON.parse(rows[0].data);
					this.party = parsePersistedPartyState(raw);
					this.reconcileSocketPresence();
				} catch {
					this.party = null;
				}
			}
		});
	}

	private reconcileSocketPresence(): void {
		if (!this.party) {
			return;
		}
		const connectedIds = new Set<string>();
		for (const ws of this.ctx.getWebSockets()) {
			const att = this.readAttachment(ws);
			if (att && !att.replaced) {
				connectedIds.add(att.memberId);
			}
		}
		for (const member of Object.values(this.party.members)) {
			member.connected = connectedIds.has(member.memberId);
		}
	}

	private readAttachment(ws: WebSocket): WsAttachment | null {
		try {
			const raw: unknown = ws.deserializeAttachment();
			return parseAttachment(raw);
		} catch {
			return null;
		}
	}

	private saveParty(): void {
		if (!this.party) {
			this.ctx.storage.sql.exec("DELETE FROM room_state WHERE id = 1");
			return;
		}
		const json = JSON.stringify(this.party);
		this.ctx.storage.sql.exec(
			`INSERT INTO room_state (id, data) VALUES (1, ?)
			 ON CONFLICT(id) DO UPDATE SET data = excluded.data`,
			json,
		);
	}

	private async purgeIfExpired(now: number): Promise<boolean> {
		if (!this.party) {
			return false;
		}
		if (!isPartyExpired(this.party, now)) {
			return false;
		}
		await this.destroyRoom();
		return true;
	}

	private async destroyRoom(): Promise<void> {
		this.party = null;
		for (const ws of this.ctx.getWebSockets()) {
			try {
				const prev = this.readAttachment(ws);
				ws.serializeAttachment({
					memberId: prev?.memberId ?? "",
					connTag: prev?.connTag ?? "",
					replaced: true,
				} satisfies WsAttachment);
				ws.close(1000, "expired");
			} catch {
				// Ignore closing errors on evicted sockets.
			}
		}
		await this.ctx.storage.deleteAlarm();
		await this.ctx.storage.deleteAll();
	}

	private ensureTableExists(): void {
		this.ctx.storage.sql.exec(`
			CREATE TABLE IF NOT EXISTS room_state (
				id INTEGER PRIMARY KEY CHECK (id = 1),
				data TEXT NOT NULL
			)
		`);
	}

	private async scheduleNextAlarm(now: number): Promise<void> {
		if (!this.party) {
			await this.ctx.storage.deleteAlarm();
			return;
		}

		const deadlines: Array<number> = [this.party.createdAtMs + JAM_CONFIG.partyMaxAgeMs];
		if (this.party.emptySinceMs !== null) {
			deadlines.push(this.party.emptySinceMs + JAM_CONFIG.emptyPartyTtlMs);
		}
		for (const m of Object.values(this.party.members)) {
			if (!m.connected) {
				deadlines.push(m.lastSeenMs + JAM_CONFIG.disconnectGraceMs + 50);
			}
		}

		const hasSockets = this.ctx.getWebSockets().some((ws) => !this.readAttachment(ws)?.replaced);
		const pb = this.party.playback;
		if (pb.isPlaying && hasSockets) {
			deadlines.push(now + JAM_CONFIG.stateHeartbeatMs);
			const duration = pb.track?.durationMs;
			if (duration !== undefined && duration > 0) {
				const endAt = pb.anchorMs + Math.max(0, duration - pb.positionMs) + 2500;
				deadlines.push(Math.max(now + 250, endAt));
			}
		}

		const earliest = Math.min(...deadlines);
		await this.ctx.storage.setAlarm(earliest);
	}

	private sendJson(ws: WebSocket, payload: ServerFrame): void {
		try {
			ws.send(JSON.stringify(payload));
		} catch {
			// Ignore broken socket; close handler reconciles membership.
		}
	}

	private broadcast(payload: ServerFrame, skipMemberId?: string): void {
		const encoded = JSON.stringify(payload);
		for (const ws of this.ctx.getWebSockets()) {
			const att = this.readAttachment(ws);
			if (att?.replaced) {
				continue;
			}
			if (skipMemberId && att?.memberId === skipMemberId) {
				continue;
			}
			try {
				ws.send(encoded);
			} catch {
				// Ignore broken socket.
			}
		}
	}

	private sendToMember(memberId: string, payload: ServerFrame): void {
		const encoded = JSON.stringify(payload);
		for (const ws of this.ctx.getWebSockets(memberId)) {
			const att = this.readAttachment(ws);
			if (att?.replaced) {
				continue;
			}
			try {
				ws.send(encoded);
			} catch {
				// Ignore broken socket.
			}
		}
	}

	private closeMemberSockets(memberId: string, code: number, reason: string): void {
		for (const ws of this.ctx.getWebSockets(memberId)) {
			const att = this.readAttachment(ws);
			try {
				ws.serializeAttachment({
					memberId: att?.memberId ?? memberId,
					connTag: att?.connTag ?? "",
					replaced: true,
				} satisfies WsAttachment);
				ws.close(code, reason);
			} catch {
				// Ignore errors on already-closed socket.
			}
		}
	}

	async createRoom(code: string, req: JoinRequest, hostIp: string): Promise<RpcJsonReply> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (this.party) {
			return {
				status: 409,
				jsonBody: JSON.stringify({
					error: "code_in_use",
					message: "Could not allocate a party code.",
				}),
			};
		}

		this.ensureTableExists();
		const maxMembers = req.maxMembers ?? JAM_CONFIG.maxMembers;
		const party = createPartyState(code, maxMembers, hostIp, now);
		if (req.autoplayEnabled !== null && req.autoplayEnabled !== undefined) {
			party.playback.autoplayEnabled = req.autoplayEnabled;
		}
		const joinRes = joinPartyMember(party, req, now);
		if (!joinRes.ok) {
			return {
				status: joinRes.status,
				jsonBody: JSON.stringify({ error: joinRes.error, message: joinRes.message }),
			};
		}

		this.party = party;
		this.saveParty();
		await this.scheduleNextAlarm(now);

		const wireParty = partyToWire(party, now);
		return {
			status: 201,
			jsonBody: JSON.stringify({
				code: party.code,
				token: joinRes.member.token,
				you: wireParty.members[0],
				party: wireParty,
			}),
		};
	}

	async joinRoom(req: JoinRequest): Promise<RpcJsonReply> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return {
				status: 404,
				jsonBody: JSON.stringify({ error: "no_such_party", message: "No party with that code." }),
			};
		}

		const joinRes = joinPartyMember(this.party, req, now);
		if (!joinRes.ok) {
			return {
				status: joinRes.status,
				jsonBody: JSON.stringify({ error: joinRes.error, message: joinRes.message }),
			};
		}

		this.saveParty();
		await this.scheduleNextAlarm(now);

		const wireParty = partyToWire(this.party, now);
		const memberWire = wireParty.members.find((m) => m.memberId === joinRes.member.memberId);

		return {
			status: 200,
			jsonBody: JSON.stringify({
				code: this.party.code,
				token: joinRes.member.token,
				you: memberWire,
				party: wireParty,
			}),
		};
	}

	async previewRoom(): Promise<RpcJsonReply> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return {
				status: 404,
				jsonBody: JSON.stringify({ error: "no_such_party", message: "No party with that code." }),
			};
		}
		return { status: 200, jsonBody: JSON.stringify(previewToWire(this.party)) };
	}

	async getPartySnapshot(token: string): Promise<RpcJsonReply> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return {
				status: 404,
				jsonBody: JSON.stringify({ error: "no_such_party", message: "No party with that code." }),
			};
		}
		const member = authenticateMember(this.party, token);
		if (!member) {
			return {
				status: 401,
				jsonBody: JSON.stringify({
					error: "unauthorized",
					message: "This device is not a member of that party.",
				}),
			};
		}
		return { status: 200, jsonBody: JSON.stringify(partyToWire(this.party, now)) };
	}

	async leaveRoom(token: string): Promise<RpcJsonReply> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return {
				status: 404,
				jsonBody: JSON.stringify({ error: "no_such_party", message: "No party with that code." }),
			};
		}
		const member = authenticateMember(this.party, token);
		if (!member) {
			return {
				status: 401,
				jsonBody: JSON.stringify({
					error: "unauthorized",
					message: "This device is not a member of that party.",
				}),
			};
		}

		const removedId = member.memberId;
		removeMember(this.party, removedId, now);
		const mFrame = toMembersFrame(this.party, now);

		this.sendToMember(removedId, { type: "bye", reason: "left" });
		this.closeMemberSockets(removedId, 1000, "left");
		this.broadcast(mFrame, removedId);

		this.saveParty();
		await this.scheduleNextAlarm(now);
		return { status: 200, jsonBody: JSON.stringify({ ok: true }) };
	}

	async getInviteInfo(fallbackCode: string): Promise<InviteInfo> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return {
				active: false,
				code: fallbackCode,
				memberCount: 0,
				trackTitle: "",
				trackArtist: "",
			};
		}
		return {
			active: true,
			code: this.party.code,
			memberCount: Object.keys(this.party.members).length,
			trackTitle: this.party.playback.track?.title ?? "",
			trackArtist: this.party.playback.track?.artist ?? "",
		};
	}

	override async fetch(request: Request): Promise<Response> {
		const now = Date.now();
		await this.purgeIfExpired(now);
		if (!this.party) {
			return new Response("no such party", { status: 404 });
		}

		const url = new URL(request.url);
		const token = extractBearerToken(request, url);
		if (!token) {
			return new Response("missing token", { status: 401 });
		}
		const member: Member | null = authenticateMember(this.party, token);
		if (!member) {
			return new Response("bad token", { status: 401 });
		}

		const pair = new WebSocketPair();
		const client = pair[0];
		const server = pair[1];
		const connTag = crypto.randomUUID();

		for (const prevWs of this.ctx.getWebSockets(member.memberId)) {
			const prevAtt = this.readAttachment(prevWs);
			try {
				prevWs.serializeAttachment({
					memberId: prevAtt?.memberId ?? member.memberId,
					connTag: prevAtt?.connTag ?? "",
					replaced: true,
				} satisfies WsAttachment);
				prevWs.close(1000, "replaced");
			} catch {
				// Ignore closing errors on replaced sockets.
			}
		}

		this.ctx.acceptWebSocket(server, [member.memberId, connTag]);
		server.serializeAttachment({
			memberId: member.memberId,
			connTag,
			replaced: false,
		} satisfies WsAttachment);

		markConnected(this.party, member, true, now);
		this.saveParty();
		await this.scheduleNextAlarm(now);

		const wireParty = partyToWire(this.party, now);
		const youWire = wireParty.members.find((m) => m.memberId === member.memberId);
		if (youWire) {
			this.sendJson(server, {
				type: "welcome",
				you: youWire,
				party: wireParty,
				serverMs: now,
			});
		}
		this.broadcast(toMembersFrame(this.party, now));

		const headers = new Headers();
		const reqProto = request.headers.get("Sec-WebSocket-Protocol");
		if (reqProto && reqProto.split(",").some((p) => p.trim() === "raaga.v1")) {
			headers.set("Sec-WebSocket-Protocol", "raaga.v1");
		}
		return new Response(null, { status: 101, webSocket: client, headers });
	}

	override async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
		const now = Date.now();
		const att = this.readAttachment(ws);
		if (!att || att.replaced) {
			return;
		}

		if (typeof message !== "string") {
			return;
		}
		if (this.encoder.encode(message).byteLength > JAM_CONFIG.webSocketMaxBytes) {
			ws.close(1009, "message too large");
			return;
		}

		if (await this.purgeIfExpired(now)) {
			return;
		}
		if (!this.party) {
			ws.close(1000, "no such party");
			return;
		}

		const member = this.party.members[att.memberId];
		if (!member) {
			this.sendJson(ws, { type: "error", error: "bad_token", message: "Membership ended." });
			ws.close(1008, "unauthorized");
			return;
		}

		let rawJson: unknown;
		try {
			rawJson = JSON.parse(message);
		} catch {
			return;
		}
		const rec = parseIncomingClientFrame(rawJson);
		if (!rec) {
			return;
		}

		if (!spendFrameBudget(member, now)) {
			this.sendJson(ws, {
				type: "error",
				error: "rate_limited",
				message: "Too many messages at once.",
			});
			return;
		}
		member.lastSeenMs = now;

		switch (rec.type) {
			case "ping": {
				this.sendJson(ws, {
					type: "pong",
					clientMs: rec.clientMs ?? null,
					serverMs: now,
				});
				return;
			}
			case "sync": {
				this.sendJson(ws, toStateFrame(this.party, now));
				return;
			}
			case "syncQueue": {
				this.sendJson(ws, toQueueFrame(this.party, now));
				return;
			}
			case "report": {
				if (rec.positionMs !== undefined && this.party.playback.isPlaying) {
					const drift = Math.trunc(rec.positionMs) - positionAt(this.party.playback, now);
					if (drift > 1500 || drift < -1500) {
						console.log(
							JSON.stringify({
								event: "playhead_drift",
								code: this.party.code,
								member: member.displayName,
								driftMs: drift,
							}),
						);
					}
				}
				return;
			}
			case "control": {
				if (!spendControlBudget(member, now)) {
					this.sendJson(ws, {
						type: "error",
						error: "rate_limited",
						message: "Too many controls at once.",
					});
					return;
				}
				const outcome = applyControlAction(this.party, member, rec, now);
				if (!outcome.success) {
					if (outcome.error) {
						this.sendJson(ws, {
							type: "error",
							error: outcome.error,
							message: outcome.message ?? "",
						});
					}
					return;
				}

				for (const outFrame of outcome.frames) {
					if (outFrame.targetMemberId) {
						this.sendToMember(outFrame.targetMemberId, outFrame.payload);
					} else {
						this.broadcast(outFrame.payload, outFrame.skipMemberId);
					}
				}
				if (outcome.closeMemberId) {
					this.closeMemberSockets(outcome.closeMemberId, 1000, "kicked");
				}
				this.saveParty();
				await this.scheduleNextAlarm(now);
				return;
			}
		}
	}

	override async webSocketClose(
		ws: WebSocket,
		code: number,
		reason: string,
		_wasClean: boolean,
	): Promise<void> {
		this.handleSocketDisconnect(ws);
		try {
			if (code >= 1000 && code < 5000 && ![1004, 1005, 1006, 1015].includes(code)) {
				ws.close(code, reason);
			} else {
				ws.close();
			}
		} catch {
			// Ignore close errors if already closed.
		}
	}

	override async webSocketError(ws: WebSocket, _error: unknown): Promise<void> {
		this.handleSocketDisconnect(ws);
		try {
			ws.close(1011, "Error");
		} catch {
			// Ignore close errors.
		}
	}

	private handleSocketDisconnect(ws: WebSocket): void {
		const att = this.readAttachment(ws);
		if (!att || att.replaced) {
			return;
		}
		ws.serializeAttachment({ ...att, replaced: true } satisfies WsAttachment);

		if (!this.party) {
			return;
		}
		const member = this.party.members[att.memberId];
		if (!member) {
			return;
		}

		const hasAnotherSocket = this.ctx
			.getWebSockets(att.memberId)
			.some((sock) => sock !== ws && !this.readAttachment(sock)?.replaced);
		if (hasAnotherSocket) {
			return;
		}

		const now = Date.now();
		markConnected(this.party, member, false, now);
		this.saveParty();
		this.broadcast(toMembersFrame(this.party, now));
		this.ctx.waitUntil(this.scheduleNextAlarm(now));
	}

	override async alarm(): Promise<void> {
		const now = Date.now();
		if (!this.party) {
			await this.ctx.storage.deleteAlarm();
			return;
		}
		if (await this.purgeIfExpired(now)) {
			return;
		}

		let dirty = false;
		const gone = expiredMembers(this.party, now);
		if (gone.length > 0) {
			for (const m of gone) {
				removeMember(this.party, m.memberId, now);
			}
			this.broadcast(toMembersFrame(this.party, now));
			dirty = true;
		}

		if (await this.purgeIfExpired(now)) {
			return;
		}

		const hasSockets = this.ctx.getWebSockets().some((ws) => !this.readAttachment(ws)?.replaced);
		const pb = this.party.playback;
		if (hasSockets && pb.isPlaying) {
			const duration = pb.track?.durationMs;
			if (duration !== undefined && duration > 0) {
				const elapsed = Math.max(0, now - pb.anchorMs);
				const pos = pb.positionMs + elapsed;
				if (pos >= duration + 2500) {
					if (stepQueueTrack(pb, null, 1, null, now)) {
						this.party.touchedAtMs = now;
						this.broadcast(toQueueFrame(this.party, now));
						dirty = true;
					}
				}
			}
			this.broadcast(toStateFrame(this.party, now));
		}

		if (dirty) {
			this.saveParty();
		}
		await this.scheduleNextAlarm(now);
	}
}

export function extractBearerToken(request: Request, url: URL): string {
	const auth = request.headers.get("Authorization") ?? "";
	const space = auth.indexOf(" ");
	if (space > 0 && auth.slice(0, space).toLowerCase() === "bearer") {
		return auth.slice(space + 1).trim();
	}
	const proto = request.headers.get("Sec-WebSocket-Protocol") ?? "";
	if (proto) {
		for (const item of proto.split(",")) {
			const trimmed = item.trim();
			if (trimmed.startsWith("raaga.token.")) {
				return trimmed.slice("raaga.token.".length);
			}
		}
	}
	const queryToken = url.searchParams.get("token");
	return queryToken ? queryToken.trim() : "";
}

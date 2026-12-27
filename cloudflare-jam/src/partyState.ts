import { constantTimeEqual, randomHex } from "./codes.ts";
import { JAM_CONFIG } from "./config.ts";

export interface Track {
	videoId: string;
	title: string;
	artist: string;
	thumbnailUrl?: string;
	durationMs?: number;
	fromAutoplay: boolean;
}

export interface PlaybackState {
	track: Track | null;
	queue: Array<Track>;
	queueIndex: number;
	isPlaying: boolean;
	positionMs: number;
	anchorMs: number;
	seq: number;
	queueSeq: number;
	updatedBy: string | null;
	updatedAtMs: number;
	startedBy: string | null;
	startedByName: string | null;
	autoplayEnabled: boolean;
	lastTrackChangeAtMs: number;
}

export interface Member {
	memberId: string;
	userId: string;
	deviceId: string;
	displayName: string;
	avatarUrl: string | null;
	token: string;
	isHost: boolean;
	connected: boolean;
	joinedAtMs: number;
	lastSeenMs: number;
	controlBudget: number;
	controlBudgetAtMs: number;
	frameBudget: number;
	frameBudgetAtMs: number;
}

export interface PartyState {
	code: string;
	members: Record<string, Member>;
	playback: PlaybackState;
	maxMembers: number;
	hostOnlyControl: boolean;
	hostIp: string;
	createdAtMs: number;
	touchedAtMs: number;
	emptySinceMs: number | null;
}

export interface JoinRequest {
	userId: string;
	deviceId: string;
	displayName: string;
	avatarUrl?: string | null;
	maxMembers?: number | null;
	autoplayEnabled?: boolean | null;
}

export interface PartyFailure {
	ok: false;
	status: number;
	error: string;
	message: string;
}

export interface WireMember {
	memberId: string;
	userId: string;
	displayName: string;
	avatarUrl: string | null;
	isHost: boolean;
	connected: boolean;
	joinedAtMs: number;
	lastSeenMs: number;
}

export interface WirePlayback {
	seq: number;
	track: Track | null;
	queueSeq: number;
	queueIndex: number;
	queueLength: number;
	isPlaying: boolean;
	positionMs: number;
	anchorMs: number;
	effectivePositionMs: number;
	updatedBy: string | null;
	startedBy: string | null;
	startedByName: string | null;
	autoplayEnabled: boolean;
	updatedAtMs: number;
}

export interface WireQueue {
	seq: number;
	index: number;
	items: Array<Track>;
}

export interface WireParty {
	code: string;
	createdAtMs: number;
	maxMembers: number;
	hostOnlyControl: boolean;
	members: Array<WireMember>;
	playback: WirePlayback;
	queue: WireQueue;
	serverMs: number;
}

export interface WirePreviewMember {
	displayName: string;
	avatarUrl: string | null;
	isHost: boolean;
}

export interface WirePreview {
	code: string;
	hostName: string;
	memberCount: number;
	maxMembers: number;
	isFull: boolean;
	members: Array<WirePreviewMember>;
}

export type ServerFrame =
	| { type: "welcome"; you: WireMember; party: WireParty; serverMs: number }
	| { type: "state"; playback: WirePlayback; serverMs: number }
	| { type: "queue"; queue: WireQueue; serverMs: number }
	| {
			type: "members";
			members: Array<WireMember>;
			maxMembers: number;
			hostOnlyControl: boolean;
			serverMs: number;
	  }
	| { type: "pong"; clientMs: number | string | null; serverMs: number }
	| { type: "error"; error: string; message: string }
	| { type: "bye"; reason: string; message?: string }
	| { type: "activity"; action: string; by: string; detail: string; atMs: number };

export interface ControlOutcome {
	success: boolean;
	error?: string;
	message?: string;
	frames: Array<{
		targetMemberId?: string;
		skipMemberId?: string;
		payload: ServerFrame;
	}>;
	closeMemberId?: string;
}

export interface IncomingClientFrame {
	type: string;
	clientMs?: number | string | null;
	positionMs?: number;
	action?: string;
	track?: unknown;
	tracks?: Array<unknown>;
	queue?: Array<unknown>;
	isPlaying?: boolean;
	queueIndex?: number;
	playNext?: boolean;
	videoId?: string;
	index?: number;
	fromIndex?: number;
	toIndex?: number;
	maxMembers?: number;
	enabled?: boolean;
	memberId?: string;
}

const CONTROL_ACTIONS = new Set([
	"play",
	"pause",
	"seek",
	"setTrack",
	"setQueue",
	"queueAdd",
	"queueRemove",
	"queueClear",
	"queueMove",
	"next",
	"previous",
	"setAutoplay",
]);

function controlFail(error: string, message: string): ControlOutcome {
	return { success: false, error, message, frames: [] };
}

export function isObjectLike(v: unknown): v is object {
	return typeof v === "object" && v !== null && !Array.isArray(v);
}

function asString(v: unknown): string | undefined {
	return typeof v === "string" ? v : undefined;
}

function asNumber(v: unknown): number | undefined {
	return typeof v === "number" ? v : undefined;
}

function asBoolean(v: unknown): boolean | undefined {
	return typeof v === "boolean" ? v : undefined;
}

function asObject(v: unknown): object | undefined {
	return isObjectLike(v) ? v : undefined;
}

function asNullableString(v: unknown): string | null | undefined {
	if (v === null) {
		return null;
	}
	return typeof v === "string" ? v : undefined;
}

function isMember(v: unknown): v is Member {
	if (!isObjectLike(v)) {
		return false;
	}
	const fields = new Map(Object.entries(v));
	return (
		asString(fields.get("memberId")) !== undefined &&
		asString(fields.get("userId")) !== undefined &&
		asString(fields.get("deviceId")) !== undefined &&
		asString(fields.get("displayName")) !== undefined &&
		asString(fields.get("token")) !== undefined &&
		asBoolean(fields.get("isHost")) !== undefined &&
		asBoolean(fields.get("connected")) !== undefined &&
		asNumber(fields.get("joinedAtMs")) !== undefined &&
		asNumber(fields.get("lastSeenMs")) !== undefined
	);
}

/** Validates persisted PartyState loaded from SQLite storage. */
export function parsePersistedPartyState(raw: unknown): PartyState | null {
	if (!isObjectLike(raw)) {
		return null;
	}
	let code: string | undefined;
	let membersRaw: object | undefined;
	let playbackRaw: object | undefined;
	let maxMembers: number | undefined;
	let hostOnlyControl: boolean | undefined;
	let hostIp: string | undefined;
	let createdAtMs: number | undefined;
	let touchedAtMs: number | undefined;
	let emptySinceMs: number | null | undefined;

	for (const [k, v] of Object.entries(raw)) {
		switch (k) {
			case "code":
				code = asString(v);
				break;
			case "members":
				membersRaw = asObject(v);
				break;
			case "playback":
				playbackRaw = asObject(v);
				break;
			case "maxMembers":
				maxMembers = asNumber(v);
				break;
			case "hostOnlyControl":
				hostOnlyControl = asBoolean(v);
				break;
			case "hostIp":
				hostIp = asString(v);
				break;
			case "createdAtMs":
				createdAtMs = asNumber(v);
				break;
			case "touchedAtMs":
				touchedAtMs = asNumber(v);
				break;
			case "emptySinceMs":
				emptySinceMs = v === null ? null : asNumber(v);
				break;
		}
	}

	if (
		code === undefined ||
		membersRaw === undefined ||
		playbackRaw === undefined ||
		maxMembers === undefined ||
		hostOnlyControl === undefined ||
		hostIp === undefined ||
		createdAtMs === undefined ||
		touchedAtMs === undefined ||
		emptySinceMs === undefined
	) {
		return null;
	}

	let track: Track | null = null;
	let hasInvalidTrack = false;
	const queue: Array<Track> = [];
	let hasQueue = false;
	let queueIndex: number | undefined;
	let isPlaying: boolean | undefined;
	let positionMs: number | undefined;
	let anchorMs: number | undefined;
	let seq: number | undefined;
	let queueSeq: number | undefined;
	let updatedBy: string | null | undefined;
	let updatedAtMs: number | undefined;
	let startedBy: string | null | undefined;
	let startedByName: string | null | undefined;
	let autoplayEnabled: boolean | undefined;
	let lastTrackChangeAtMs: number | undefined;

	for (const [k, v] of Object.entries(playbackRaw)) {
		switch (k) {
			case "track":
				if (v === null) {
					track = null;
				} else {
					const parsed = trackFromWire(v);
					if (!parsed) {
						hasInvalidTrack = true;
					} else {
						track = parsed;
					}
				}
				break;
			case "queue":
				if (Array.isArray(v)) {
					hasQueue = true;
					for (const item of v) {
						const parsed = trackFromWire(item);
						if (parsed) {
							queue.push(parsed);
						}
					}
				}
				break;
			case "queueIndex":
				queueIndex = asNumber(v);
				break;
			case "isPlaying":
				isPlaying = asBoolean(v);
				break;
			case "positionMs":
				positionMs = asNumber(v);
				break;
			case "anchorMs":
				anchorMs = asNumber(v);
				break;
			case "seq":
				seq = asNumber(v);
				break;
			case "queueSeq":
				queueSeq = asNumber(v);
				break;
			case "updatedBy":
				updatedBy = asNullableString(v);
				break;
			case "updatedAtMs":
				updatedAtMs = asNumber(v);
				break;
			case "startedBy":
				startedBy = asNullableString(v);
				break;
			case "startedByName":
				startedByName = asNullableString(v);
				break;
			case "autoplayEnabled":
				autoplayEnabled = asBoolean(v);
				break;
			case "lastTrackChangeAtMs":
				lastTrackChangeAtMs = asNumber(v);
				break;
		}
	}

	if (
		hasInvalidTrack ||
		!hasQueue ||
		queueIndex === undefined ||
		isPlaying === undefined ||
		positionMs === undefined ||
		anchorMs === undefined ||
		seq === undefined ||
		queueSeq === undefined ||
		updatedBy === undefined ||
		updatedAtMs === undefined ||
		startedBy === undefined ||
		startedByName === undefined ||
		autoplayEnabled === undefined ||
		lastTrackChangeAtMs === undefined
	) {
		return null;
	}

	const members: Record<string, Member> = {};
	for (const [k, m] of Object.entries(membersRaw)) {
		if (isMember(m)) {
			members[k] = m;
		}
	}

	return {
		code,
		members,
		playback: {
			track,
			queue,
			queueIndex,
			isPlaying,
			positionMs,
			anchorMs,
			seq,
			queueSeq,
			updatedBy,
			updatedAtMs,
			startedBy,
			startedByName,
			autoplayEnabled,
			lastTrackChangeAtMs,
		},
		maxMembers,
		hostOnlyControl,
		hostIp,
		createdAtMs,
		touchedAtMs,
		emptySinceMs,
	};
}

/** Parses an incoming WebSocket JSON frame safely without unsafe casts. */
export function parseIncomingClientFrame(raw: unknown): IncomingClientFrame | null {
	if (!isObjectLike(raw)) {
		return null;
	}
	let kind: string | undefined;
	let clientMs: number | string | null | undefined;
	let positionMs: number | undefined;
	let action: string | undefined;
	let track: Track | null = null;
	let tracks: Array<Track> | undefined;
	let queue: Array<Track> | undefined;
	let isPlaying: boolean | undefined;
	let queueIndex: number | undefined;
	let playNext: boolean | undefined;
	let videoId: string | undefined;
	let index: number | undefined;
	let fromIndex: number | undefined;
	let toIndex: number | undefined;
	let maxMembers: number | undefined;
	let enabled: boolean | undefined;
	let memberId: string | undefined;

	for (const [k, v] of Object.entries(raw)) {
		switch (k) {
			case "type":
				kind = asString(v);
				break;
			case "clientMs":
				if (typeof v === "number") {
					clientMs = v;
				} else if (typeof v === "string") {
					clientMs = v;
				} else if (v === null) {
					clientMs = null;
				}
				break;
			case "positionMs":
				positionMs = asNumber(v);
				break;
			case "action":
				action = asString(v);
				break;
			case "track":
				track = trackFromWire(v);
				break;
			case "tracks":
				if (Array.isArray(v)) {
					tracks = [];
					for (const item of v) {
						const t = trackFromWire(item);
						if (t) {
							tracks.push(t);
						}
					}
				}
				break;
			case "queue":
				if (Array.isArray(v)) {
					queue = [];
					for (const item of v) {
						const t = trackFromWire(item);
						if (t) {
							queue.push(t);
						}
					}
				}
				break;
			case "isPlaying":
				isPlaying = asBoolean(v);
				break;
			case "queueIndex":
				queueIndex = asNumber(v);
				break;
			case "playNext":
				playNext = asBoolean(v);
				break;
			case "videoId":
				videoId = asString(v);
				break;
			case "index":
				index = asNumber(v);
				break;
			case "fromIndex":
				fromIndex = asNumber(v);
				break;
			case "toIndex":
				toIndex = asNumber(v);
				break;
			case "maxMembers":
				maxMembers = asNumber(v);
				break;
			case "enabled":
				enabled = asBoolean(v);
				break;
			case "memberId":
				memberId = asString(v);
				break;
		}
	}

	if (!kind) {
		return null;
	}
	return {
		type: kind,
		clientMs,
		positionMs,
		action,
		track: track ?? undefined,
		tracks,
		queue,
		isPlaying,
		queueIndex,
		playNext,
		videoId,
		index,
		fromIndex,
		toIndex,
		maxMembers,
		enabled,
		memberId,
	};
}

/** Validates JoinRequest identically to backend/protocol/protocol.go. */
export function validateJoinRequest(raw: unknown): { ok: true; value: JoinRequest } | PartyFailure {
	if (!isObjectLike(raw)) {
		return {
			ok: false,
			status: 422,
			error: "validation_error",
			message: "Request body must be a JSON object",
		};
	}

	let userId = "";
	let deviceId = "";
	let displayName = "";
	let avatarUrl: string | null = null;
	let avatarErr: string | undefined;
	let maxMembers: number | null = null;
	let maxMembersErr = false;
	let autoplayEnabled: boolean | null = null;

	for (const [k, v] of Object.entries(raw)) {
		switch (k) {
			case "userId":
				if (typeof v === "string") {
					userId = v.trim();
				}
				break;
			case "deviceId":
				if (typeof v === "string") {
					deviceId = v.trim();
				}
				break;
			case "displayName":
				if (typeof v === "string") {
					displayName = v.trim();
				}
				break;
			case "avatarUrl":
				if (v !== null && v !== undefined) {
					if (typeof v !== "string") {
						avatarErr = "avatarUrl must be an http(s) URL";
					} else {
						const trimmed = v.trim();
						if (trimmed.length > 0) {
							if (trimmed.length > 1000) {
								avatarErr = "avatarUrl must not exceed 1000 characters";
							} else if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
								avatarErr = "avatarUrl must be an http(s) URL";
							} else {
								avatarUrl = trimmed;
							}
						}
					}
				}
				break;
			case "maxMembers":
				if (v !== null && v !== undefined) {
					if (typeof v !== "number" || !Number.isInteger(v)) {
						maxMembersErr = true;
					} else if (v < JAM_CONFIG.minMembers || v > JAM_CONFIG.maxMembersCeiling) {
						maxMembersErr = true;
					} else {
						maxMembers = v;
					}
				}
				break;
			case "autoplayEnabled":
				if (typeof v === "boolean") {
					autoplayEnabled = v;
				}
				break;
		}
	}

	if (!userId || userId.length > 128) {
		return {
			ok: false,
			status: 422,
			error: "validation_error",
			message: "userId must be between 1 and 128 characters",
		};
	}
	if (!deviceId || deviceId.length > 128) {
		return {
			ok: false,
			status: 422,
			error: "validation_error",
			message: "deviceId must be between 1 and 128 characters",
		};
	}
	if (!displayName || displayName.length > 80) {
		return {
			ok: false,
			status: 422,
			error: "validation_error",
			message: "displayName must be between 1 and 80 characters",
		};
	}
	if (avatarErr) {
		return { ok: false, status: 422, error: "validation_error", message: avatarErr };
	}
	if (maxMembersErr) {
		return {
			ok: false,
			status: 422,
			error: "validation_error",
			message: "maxMembers must be between 2 and 10",
		};
	}

	return {
		ok: true,
		value: {
			userId,
			deviceId,
			displayName,
			avatarUrl,
			maxMembers,
			autoplayEnabled,
		},
	};
}

/** Parses and bounds a track payload matching TrackFromWire. */
export function trackFromWire(raw: unknown): Track | null {
	if (!isObjectLike(raw)) {
		return null;
	}
	let videoId = "";
	let title = "";
	let artist = "";
	let fromAutoplay = false;
	let thumbnailUrl: string | undefined;
	let durationMs: number | undefined;

	for (const [k, v] of Object.entries(raw)) {
		switch (k) {
			case "videoId":
				if (typeof v === "string") {
					videoId = v.slice(0, 128);
				}
				break;
			case "title":
				if (typeof v === "string") {
					title = v.slice(0, 300);
				}
				break;
			case "artist":
				if (typeof v === "string") {
					artist = v.slice(0, 300);
				}
				break;
			case "fromAutoplay":
				fromAutoplay = v === true;
				break;
			case "thumbnailUrl":
				if (typeof v === "string" && v.length > 0) {
					thumbnailUrl = v.slice(0, 1000);
				}
				break;
			case "durationMs":
				if (typeof v === "number" && Number.isFinite(v) && v > 0) {
					durationMs = Math.trunc(v);
				}
				break;
		}
	}

	if (!videoId) {
		return null;
	}
	const track: Track = { videoId, title, artist, fromAutoplay };
	if (thumbnailUrl !== undefined) {
		track.thumbnailUrl = thumbnailUrl;
	}
	if (durationMs !== undefined) {
		track.durationMs = durationMs;
	}
	return track;
}

export function createPartyState(
	code: string,
	maxMembers: number,
	hostIp: string,
	now: number,
): PartyState {
	const boundedMax =
		maxMembers >= JAM_CONFIG.minMembers && maxMembers <= JAM_CONFIG.maxMembersCeiling
			? maxMembers
			: JAM_CONFIG.maxMembers;
	return {
		code,
		members: {},
		playback: {
			track: null,
			queue: [],
			queueIndex: -1,
			isPlaying: false,
			positionMs: 0,
			anchorMs: now,
			seq: 0,
			queueSeq: 0,
			updatedBy: null,
			updatedAtMs: now,
			startedBy: null,
			startedByName: null,
			autoplayEnabled: false,
			lastTrackChangeAtMs: 0,
		},
		maxMembers: boundedMax,
		hostOnlyControl: false,
		hostIp,
		createdAtMs: now,
		touchedAtMs: now,
		emptySinceMs: now,
	};
}

export function positionAt(playback: PlaybackState, serverMs: number): number {
	if (!playback.isPlaying) {
		return playback.positionMs;
	}
	const elapsed = Math.max(0, serverMs - playback.anchorMs);
	const pos = playback.positionMs + elapsed;
	const duration = playback.track?.durationMs;
	if (duration !== undefined && duration > 0 && pos > duration) {
		return duration;
	}
	return pos;
}

function refreshEmptiness(party: PartyState, now: number): void {
	const anyConnected = Object.values(party.members).some((m) => m.connected);
	if (anyConnected) {
		party.emptySinceMs = null;
	} else if (party.emptySinceMs === null) {
		party.emptySinceMs = now;
	}
}

export function markConnected(
	party: PartyState,
	member: Member,
	connected: boolean,
	now: number,
): void {
	member.connected = connected;
	member.lastSeenMs = now;
	party.touchedAtMs = now;
	refreshEmptiness(party, now);
}

export function joinPartyMember(
	party: PartyState,
	req: JoinRequest,
	now: number,
): { ok: true; member: Member } | PartyFailure {
	for (const existing of Object.values(party.members)) {
		if (existing.deviceId === req.deviceId) {
			existing.displayName = req.displayName;
			existing.avatarUrl = req.avatarUrl ?? null;
			existing.userId = req.userId;
			existing.lastSeenMs = now;
			existing.token = randomHex(24);
			party.touchedAtMs = now;
			return { ok: true, member: existing };
		}
	}

	if (Object.keys(party.members).length >= party.maxMembers) {
		return {
			ok: false,
			status: 409,
			error: "party_full",
			message: `This party is full (${party.maxMembers} devices).`,
		};
	}

	const member: Member = {
		memberId: randomHex(8),
		userId: req.userId,
		deviceId: req.deviceId,
		displayName: req.displayName,
		avatarUrl: req.avatarUrl ?? null,
		token: randomHex(24),
		isHost: Object.keys(party.members).length === 0,
		connected: false,
		joinedAtMs: now,
		lastSeenMs: now,
		controlBudget: JAM_CONFIG.controlRatePerSecond,
		controlBudgetAtMs: now,
		frameBudget: JAM_CONFIG.frameRatePerSecond,
		frameBudgetAtMs: now,
	};
	party.members[member.memberId] = member;
	party.touchedAtMs = now;
	return { ok: true, member };
}

export function authenticateMember(party: PartyState, token: string): Member | null {
	if (!token) {
		return null;
	}
	for (const member of Object.values(party.members)) {
		if (constantTimeEqual(member.token, token)) {
			return member;
		}
	}
	return null;
}

export function removeMember(party: PartyState, memberId: string, now: number): Member | null {
	const member = party.members[memberId];
	if (!member) {
		return null;
	}
	delete party.members[memberId];
	if (member.isHost) {
		const ordered = Object.values(party.members).sort((a, b) => a.joinedAtMs - b.joinedAtMs);
		if (ordered.length > 0) {
			ordered[0].isHost = true;
		}
	}
	party.touchedAtMs = now;
	refreshEmptiness(party, now);
	return member;
}

export function spendFrameBudget(member: Member, now: number): boolean {
	const elapsedS = Math.max(0, (now - member.frameBudgetAtMs) / 1000);
	member.frameBudget = Math.min(
		JAM_CONFIG.frameRatePerSecond,
		member.frameBudget + elapsedS * JAM_CONFIG.frameRatePerSecond,
	);
	member.frameBudgetAtMs = now;
	if (member.frameBudget < 1) {
		return false;
	}
	member.frameBudget -= 1;
	return true;
}

export function spendControlBudget(member: Member, now: number): boolean {
	const elapsedS = Math.max(0, (now - member.controlBudgetAtMs) / 1000);
	member.controlBudget = Math.min(
		JAM_CONFIG.controlRatePerSecond,
		member.controlBudget + elapsedS * JAM_CONFIG.controlRatePerSecond,
	);
	member.controlBudgetAtMs = now;
	if (member.controlBudget < 1) {
		return false;
	}
	member.controlBudget -= 1;
	return true;
}

export function expiredMembers(party: PartyState, now: number): Array<Member> {
	return Object.values(party.members).filter(
		(m) => !m.connected && now - m.lastSeenMs > JAM_CONFIG.disconnectGraceMs,
	);
}

export function isPartyExpired(party: PartyState, now: number): boolean {
	if (now - party.createdAtMs > JAM_CONFIG.partyMaxAgeMs) {
		return true;
	}
	if (party.emptySinceMs !== null) {
		return now - party.emptySinceMs > JAM_CONFIG.emptyPartyTtlMs;
	}
	return false;
}

function setTrackInternal(
	playback: PlaybackState,
	memberId: string | null,
	track: Track | null,
	positionMs: number,
	isPlaying: boolean,
	queueIndex: number | null,
	memberName: string | null,
	now: number,
): void {
	playback.track = track;
	playback.positionMs = Math.max(0, Math.trunc(positionMs));
	playback.isPlaying = isPlaying && track !== null;
	playback.anchorMs = now + (playback.isPlaying ? JAM_CONFIG.playLeadMs : 0);

	if (queueIndex !== null) {
		playback.queueIndex = queueIndex;
	} else if (track !== null) {
		playback.queueIndex = playback.queue.findIndex((item) => item.videoId === track.videoId);
	}

	playback.startedBy = memberId;
	playback.startedByName = memberName;
	playback.lastTrackChangeAtMs = now;
	playback.seq += 1;
	playback.updatedBy = memberId;
	playback.updatedAtMs = now;
}

export function stepQueueTrack(
	playback: PlaybackState,
	memberId: string | null,
	delta: number,
	memberName: string | null,
	now: number,
): boolean {
	const target = playback.queueIndex + delta;
	if (target < 0 || target >= playback.queue.length) {
		return false;
	}
	setTrackInternal(playback, memberId, playback.queue[target], 0, true, target, memberName, now);
	return true;
}

function trackTitle(raw: unknown): string {
	if (!isObjectLike(raw)) {
		return "";
	}
	for (const [k, v] of Object.entries(raw)) {
		if (k === "title" && typeof v === "string") {
			return v;
		}
	}
	return "";
}

function activityDetail(action: string, frame: IncomingClientFrame): string {
	switch (action) {
		case "setTrack": {
			const t = trackTitle(frame.track);
			return t ? `Changed the song to "${t}"` : action;
		}
		case "queueAdd": {
			if (frame.tracks && frame.tracks.length > 0) {
				const t = trackTitle(frame.tracks[0]);
				if (t) {
					return frame.tracks.length === 1
						? `Added "${t}" to the queue`
						: `Added "${t}" and ${frame.tracks.length - 1} more to the queue`;
				}
			}
			return action;
		}
		case "setQueue":
			return frame.queue ? `Replaced the queue with ${frame.queue.length} tracks` : action;
		case "queueRemove":
			return "Removed a track from the queue";
		case "queueClear":
			return "Cleared upcoming tracks";
		case "queueMove":
			return "Reordered the upcoming queue";
		case "next":
			return "Skipped to the next song";
		case "previous":
			return "Went back to the previous song";
		case "play":
			return "Started playback";
		case "pause":
			return "Paused playback";
		case "seek":
			return "Changed the playback position";
		case "kick":
			return "Removed a listener from the party";
		case "setMaxMembers":
			return "Changed the party size";
		case "setAutoplay":
			return "Changed AutoPlay";
		default:
			return action;
	}
}

export function applyControlAction(
	party: PartyState,
	member: Member,
	frame: IncomingClientFrame,
	now: number,
): ControlOutcome {
	const action = frame.action ?? "";
	if (CONTROL_ACTIONS.has(action) && party.hostOnlyControl && !member.isHost) {
		return controlFail("host_only", "Only the host can control the music in this party.");
	}

	const playback = party.playback;
	const seqBefore = playback.seq;
	const queueSeqBefore = playback.queueSeq;
	const posNum =
		frame.positionMs !== undefined && Number.isFinite(frame.positionMs)
			? Math.trunc(frame.positionMs)
			: null;

	let closeMemberId: string | undefined;
	const extraFrames: ControlOutcome["frames"] = [];

	switch (action) {
		case "play": {
			const startAt = Math.max(0, posNum ?? positionAt(playback, now));
			playback.positionMs = startAt;
			playback.isPlaying = true;
			playback.anchorMs = now + JAM_CONFIG.playLeadMs;
			playback.seq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "pause": {
			const pauseAt = Math.max(0, posNum ?? positionAt(playback, now));
			playback.positionMs = pauseAt;
			playback.isPlaying = false;
			playback.anchorMs = now;
			playback.seq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "seek": {
			if (posNum === null) {
				return controlFail("missing_position", "seek requires positionMs");
			}
			playback.positionMs = Math.max(0, posNum);
			playback.anchorMs = now + (playback.isPlaying ? JAM_CONFIG.playLeadMs : 0);
			playback.seq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "setTrack": {
			if (now - playback.lastTrackChangeAtMs < JAM_CONFIG.trackChangeLockMs) {
				return controlFail(
					"track_change_locked",
					"Track change locked for 3s to prevent duplicate skip",
				);
			}
			const track = trackFromWire(frame.track);
			if (!track) {
				return controlFail("invalid_track", "Track must include videoId");
			}
			const pos = posNum ?? 0;
			const isPlaying = frame.isPlaying ?? true;
			const queueIndex =
				frame.queueIndex !== undefined && Number.isFinite(frame.queueIndex)
					? Math.trunc(frame.queueIndex)
					: null;
			setTrackInternal(
				playback,
				member.memberId,
				track,
				pos,
				isPlaying,
				queueIndex,
				member.displayName,
				now,
			);
			break;
		}
		case "setQueue": {
			if (!member.isHost) {
				return controlFail("host_only", "Only the host can replace the entire party queue.");
			}
			const itemsRaw = frame.queue ?? [];
			const parsed: Array<Track> = [];
			for (const item of itemsRaw) {
				const tr = trackFromWire(item);
				if (tr) {
					parsed.push(tr);
				}
			}
			let qIdx =
				frame.queueIndex !== undefined && Number.isFinite(frame.queueIndex)
					? Math.trunc(frame.queueIndex)
					: -1;
			if ((qIdx < 0 || qIdx >= parsed.length) && playback.track) {
				qIdx = parsed.findIndex((item) => item.videoId === playback.track?.videoId);
			}
			if (qIdx >= 0 && qIdx < parsed.length) {
				playback.queue = parsed.slice(
					0,
					Math.min(parsed.length, qIdx + 1 + JAM_CONFIG.maxUpcomingQueue),
				);
				playback.queueIndex = qIdx;
			} else {
				playback.queue = parsed.slice(0, JAM_CONFIG.maxQueueLength);
				playback.queueIndex = qIdx >= 0 && qIdx < playback.queue.length ? qIdx : -1;
			}
			playback.queueSeq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "queueAdd": {
			const toAddRaw: Array<unknown> =
				frame.track !== undefined ? [frame.track] : (frame.tracks ?? []);
			const parsed: Array<Track> = [];
			for (const rawItem of toAddRaw) {
				const tr = trackFromWire(rawItem);
				if (tr) {
					parsed.push(tr);
				}
			}
			const currentUpcoming =
				playback.queueIndex >= 0
					? Math.max(0, playback.queue.length - 1 - playback.queueIndex)
					: playback.queue.length;
			const slotsLeft = JAM_CONFIG.maxUpcomingQueue - currentUpcoming;
			if (slotsLeft <= 0) {
				return controlFail(
					"queue_full",
					`Queue is full (maximum ${JAM_CONFIG.maxUpcomingQueue} upcoming songs).`,
				);
			}
			const sliced = parsed.slice(0, slotsLeft);
			if (sliced.length === 0) {
				return controlFail("no_tracks", "Could not add track to queue.");
			}
			if (
				frame.playNext === true &&
				playback.queueIndex >= 0 &&
				playback.queueIndex < playback.queue.length
			) {
				playback.queue.splice(playback.queueIndex + 1, 0, ...sliced);
			} else {
				playback.queue.push(...sliced);
			}
			playback.queueSeq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "queueRemove": {
			let vid = frame.videoId ?? "";
			if (!vid && frame.index !== undefined && Number.isFinite(frame.index)) {
				const idx = Math.trunc(frame.index);
				if (idx >= 0 && idx < playback.queue.length) {
					vid = playback.queue[idx].videoId;
				}
			}
			if (!vid) {
				return controlFail("missing_track", "queueRemove requires videoId or index");
			}
			const match = playback.queue.findIndex((item) => item.videoId === vid);
			if (match === -1 || match === playback.queueIndex) {
				return controlFail("not_found", "Track is not in the upcoming queue");
			}
			playback.queue.splice(match, 1);
			if (playback.queueIndex > match) {
				playback.queueIndex -= 1;
			}
			playback.queueSeq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "queueClear": {
			if (!member.isHost) {
				return controlFail("host_only", "Only the host can clear the entire party queue.");
			}
			if (playback.queueIndex >= 0) {
				if (playback.queue.length <= playback.queueIndex + 1) {
					return controlFail("no_upcoming", "No upcoming tracks to clear");
				}
				playback.queue = playback.queue.slice(0, playback.queueIndex + 1);
			} else {
				if (playback.queue.length === 0) {
					return controlFail("no_upcoming", "No upcoming tracks to clear");
				}
				playback.queue = [];
			}
			playback.queueSeq += 1;
			playback.updatedBy = member.memberId;
			playback.updatedAtMs = now;
			break;
		}
		case "queueMove": {
			if (frame.fromIndex === undefined || frame.toIndex === undefined) {
				return controlFail("missing_indices", "queueMove requires fromIndex and toIndex");
			}
			let fromIdx = Math.trunc(frame.fromIndex);
			const toIdx = Math.trunc(frame.toIndex);
			if (frame.videoId && frame.videoId.length > 0) {
				const match = playback.queue.findIndex((item) => item.videoId === frame.videoId);
				if (match === -1) {
					return controlFail("invalid_move", "Invalid queue move indices");
				}
				fromIdx = match;
			}
			if (
				fromIdx < 0 ||
				fromIdx >= playback.queue.length ||
				toIdx < 0 ||
				toIdx >= playback.queue.length ||
				fromIdx <= playback.queueIndex ||
				toIdx <= playback.queueIndex
			) {
				return controlFail("invalid_move", "Invalid queue move indices");
			}
			if (fromIdx !== toIdx) {
				const [moved] = playback.queue.splice(fromIdx, 1);
				playback.queue.splice(toIdx, 0, moved);
				playback.queueSeq += 1;
				playback.updatedBy = member.memberId;
				playback.updatedAtMs = now;
			}
			break;
		}
		case "next": {
			if (now - playback.lastTrackChangeAtMs < JAM_CONFIG.trackChangeLockMs) {
				return controlFail(
					"track_change_locked",
					"Track change locked for 3s to prevent duplicate skip",
				);
			}
			if (!stepQueueTrack(playback, member.memberId, 1, member.displayName, now)) {
				return controlFail("end_of_queue", "Already at the end of the queue.");
			}
			break;
		}
		case "previous": {
			if (now - playback.lastTrackChangeAtMs < JAM_CONFIG.trackChangeLockMs) {
				return controlFail(
					"track_change_locked",
					"Track change locked for 3s to prevent duplicate skip",
				);
			}
			if (!stepQueueTrack(playback, member.memberId, -1, member.displayName, now)) {
				return controlFail("start_of_queue", "Already at the beginning of the queue.");
			}
			break;
		}
		case "setMaxMembers": {
			if (frame.maxMembers === undefined || !Number.isFinite(frame.maxMembers)) {
				return controlFail("invalid_capacity", "Choose a party size between 2 and 10.");
			}
			const maxMembers = Math.trunc(frame.maxMembers);
			if (!member.isHost) {
				return controlFail("host_only", "Only the host can change the party size.");
			}
			if (maxMembers < JAM_CONFIG.minMembers || maxMembers > JAM_CONFIG.maxMembersCeiling) {
				return controlFail("invalid_capacity", "Party size must be between 2 and 10.");
			}
			if (maxMembers < Object.keys(party.members).length) {
				return controlFail(
					"party_too_small",
					"Party size cannot be smaller than the current member count.",
				);
			}
			party.maxMembers = maxMembers;
			break;
		}
		case "setAutoplay": {
			if (frame.enabled === undefined) {
				return controlFail("invalid_autoplay", "AutoPlay must be enabled or disabled.");
			}
			if (playback.autoplayEnabled !== frame.enabled) {
				playback.autoplayEnabled = frame.enabled;
				playback.updatedBy = member.memberId;
				playback.updatedAtMs = now;
			}
			break;
		}
		case "setHostOnlyControl": {
			if (frame.enabled === undefined) {
				return controlFail(
					"invalid_control_policy",
					"Host-only control must be enabled or disabled.",
				);
			}
			if (!member.isHost) {
				return controlFail("host_only", "Only the host can change who controls the music.");
			}
			party.hostOnlyControl = frame.enabled;
			break;
		}
		case "kick": {
			const targetId = frame.memberId ?? "";
			if (!member.isHost) {
				return controlFail("host_only", "Only the host can remove listeners.");
			}
			if (!targetId || targetId === member.memberId) {
				return controlFail("invalid_member", "Choose another listener to remove.");
			}
			if (!removeMember(party, targetId, now)) {
				return controlFail("not_found", "That listener is no longer in this party.");
			}
			extraFrames.push({
				targetMemberId: targetId,
				payload: {
					type: "bye",
					reason: "kicked",
					message: "The host removed you from this party.",
				},
			});
			closeMemberId = targetId;
			break;
		}
		default:
			return controlFail("unknown_action", `Unknown control action '${action}'`);
	}

	party.touchedAtMs = now;
	const frames: ControlOutcome["frames"] = [...extraFrames];
	if (playback.queueSeq !== queueSeqBefore) {
		frames.push({ payload: toQueueFrame(party, now) });
	}
	if (playback.seq !== seqBefore || action !== "setQueue") {
		frames.push({ payload: toStateFrame(party, now) });
	}
	if (action === "kick" || action === "setMaxMembers" || action === "setHostOnlyControl") {
		frames.push({ payload: toMembersFrame(party, now) });
	}
	frames.push({
		payload: {
			type: "activity",
			action,
			by: member.displayName,
			detail: activityDetail(action, frame),
			atMs: now,
		},
	});

	return { success: true, frames, closeMemberId };
}

export function memberToWire(m: Member): WireMember {
	return {
		memberId: m.memberId,
		userId: m.userId,
		displayName: m.displayName,
		avatarUrl: m.avatarUrl,
		isHost: m.isHost,
		connected: m.connected,
		joinedAtMs: m.joinedAtMs,
		lastSeenMs: m.lastSeenMs,
	};
}

export function playbackToWire(p: PlaybackState, serverMs: number): WirePlayback {
	return {
		seq: p.seq,
		track: p.track,
		queueSeq: p.queueSeq,
		queueIndex: p.queueIndex,
		queueLength: p.queue.length,
		isPlaying: p.isPlaying,
		positionMs: p.positionMs,
		anchorMs: p.anchorMs,
		effectivePositionMs: positionAt(p, serverMs),
		updatedBy: p.updatedBy,
		startedBy: p.startedBy,
		startedByName: p.startedByName,
		autoplayEnabled: p.autoplayEnabled,
		updatedAtMs: p.updatedAtMs,
	};
}

export function queueToWire(p: PlaybackState): WireQueue {
	return {
		seq: p.queueSeq,
		index: p.queueIndex,
		items: p.queue,
	};
}

export function partyToWire(party: PartyState, now: number): WireParty {
	const sorted = Object.values(party.members).sort((a, b) => a.joinedAtMs - b.joinedAtMs);
	return {
		code: party.code,
		createdAtMs: party.createdAtMs,
		maxMembers: party.maxMembers,
		hostOnlyControl: party.hostOnlyControl,
		members: sorted.map(memberToWire),
		playback: playbackToWire(party.playback, now),
		queue: queueToWire(party.playback),
		serverMs: now,
	};
}

export function previewToWire(party: PartyState): WirePreview {
	const sorted = Object.values(party.members).sort((a, b) => a.joinedAtMs - b.joinedAtMs);
	let hostName = "";
	const members = sorted.map((m) => {
		if (m.isHost) {
			hostName = m.displayName;
		}
		return {
			displayName: m.displayName,
			avatarUrl: m.avatarUrl,
			isHost: m.isHost,
		};
	});
	return {
		code: party.code,
		hostName,
		memberCount: sorted.length,
		maxMembers: party.maxMembers,
		isFull: sorted.length >= party.maxMembers,
		members,
	};
}

export function toStateFrame(party: PartyState, now: number): ServerFrame {
	return {
		type: "state",
		playback: playbackToWire(party.playback, now),
		serverMs: now,
	};
}

export function toQueueFrame(party: PartyState, now: number): ServerFrame {
	return {
		type: "queue",
		queue: queueToWire(party.playback),
		serverMs: now,
	};
}

export function toMembersFrame(party: PartyState, now: number): ServerFrame {
	const members = Object.values(party.members).map(memberToWire);
	return {
		type: "members",
		members,
		maxMembers: party.maxMembers,
		hostOnlyControl: party.hostOnlyControl,
		serverMs: now,
	};
}

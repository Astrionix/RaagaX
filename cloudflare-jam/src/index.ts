import { isValidCode, newPartyCode, normaliseCode } from "./codes.ts";
import { isAllowedOrigin, JAM_CONFIG } from "./config.ts";
import { extractBearerToken, JamRoom } from "./jamRoom.ts";
import { isObjectLike, validateJoinRequest } from "./partyState.ts";

export { JamRoom };

const encoder = new TextEncoder();

function buildHeaders(origin: string, contentType = "application/json"): Headers {
	const headers = new Headers({ "Content-Type": contentType });
	if (origin && isAllowedOrigin(origin)) {
		headers.set("Access-Control-Allow-Origin", origin);
		headers.set("Vary", "Origin");
		headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
		headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
	}
	return headers;
}

function rawJsonResponse(status: number, jsonBody: string, origin: string): Response {
	return new Response(jsonBody, {
		status,
		headers: buildHeaders(origin),
	});
}

function jsonResponse(status: number, body: unknown, origin: string): Response {
	return rawJsonResponse(status, JSON.stringify(body), origin);
}

function jsonError(status: number, error: string, message: string, origin: string): Response {
	return jsonResponse(status, { error, message }, origin);
}

function escapeHtml(raw: string): string {
	return raw
		.replaceAll("&", "&amp;")
		.replaceAll("<", "&lt;")
		.replaceAll(">", "&gt;")
		.replaceAll('"', "&quot;")
		.replaceAll("'", "&#39;");
}

function clientIp(request: Request): string {
	const cfIp = request.headers.get("CF-Connecting-IP")?.trim();
	if (cfIp) {
		return cfIp;
	}
	const xff = request.headers.get("X-Forwarded-For")?.split(",")[0]?.trim();
	return xff || "";
}

async function readBoundedJson(
	request: Request,
): Promise<
	{ ok: true; data: unknown } | { ok: false; status: number; error: string; message: string }
> {
	const text = await request.text();
	if (encoder.encode(text).byteLength > JAM_CONFIG.requestMaxBytes) {
		return {
			ok: false,
			status: 413,
			error: "request_too_large",
			message: "Request body is too large.",
		};
	}
	try {
		const data: unknown = JSON.parse(text);
		return { ok: true, data };
	} catch {
		return {
			ok: false,
			status: 422,
			error: "invalid_json",
			message: "Malformed JSON body.",
		};
	}
}

function renderInviteHtml(info: {
	active: boolean;
	code: string;
	memberCount: number;
	trackTitle: string;
	trackArtist: string;
	origin: string;
}): string {
	const escapedCode = escapeHtml(info.code);
	if (!info.active) {
		return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Raaga Listen Together - Party ${escapedCode}</title>
<style>body{background:#0b0b0e;color:#f3f3f7;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px;margin:0}.container{background:rgba(22,22,30,.85);border:1px solid rgba(255,255,255,.08);border-radius:28px;max-width:440px;width:100%;padding:36px 28px;text-align:center}.code-box{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:16px 20px;margin:20px 0}.code-val{font-family:ui-monospace,monospace;font-size:32px;font-weight:800;letter-spacing:6px;color:#a1a1aa}</style>
</head>
<body><div class="container"><h1>Party Not Found</h1><p>This party code has expired or does not exist on this server.</p><div class="code-box"><div class="code-val">${escapedCode}</div></div></div></body>
</html>`;
	}

	const deepLink = `raaga://party/${encodeURIComponent(info.code)}?server=${encodeURIComponent(info.origin)}`;
	const intentUri = `intent://party/${encodeURIComponent(info.code)}?server=${encodeURIComponent(info.origin)}#Intent;scheme=raaga;end`;
	const nowPlaying = info.trackTitle
		? `<div class="now-playing">${escapeHtml(info.trackTitle)} - ${escapeHtml(info.trackArtist)}</div>`
		: "";

	return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Raaga Listen Together - Party ${escapedCode}</title>
<style>body{background:#0b0b0e;color:#f3f3f7;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px;margin:0}.container{background:rgba(22,22,30,.85);border:1px solid rgba(255,255,255,.08);border-radius:28px;max-width:440px;width:100%;padding:36px 28px;text-align:center}.badge{display:inline-flex;align-items:center;gap:6px;background:rgba(124,77,255,.15);color:#b388ff;font-size:13px;font-weight:600;padding:6px 14px;border-radius:9999px;margin-bottom:20px}.code-box{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:16px 20px;margin:24px 0}.code-val{font-family:ui-monospace,monospace;font-size:32px;font-weight:800;letter-spacing:6px}.now-playing{font-size:14px;color:#d1d1d6;margin-top:10px}.btn{display:block;width:100%;padding:16px 24px;background:linear-gradient(135deg,#7c4dff 0%,#3d5afe 100%);color:#fff;font-size:16px;font-weight:600;text-decoration:none;border-radius:16px}</style>
</head>
<body>
<div class="container">
<div class="badge">Listen Together &bull; ${info.memberCount} in party</div>
<h1>Join the Music Party</h1>
<div class="code-box"><div class="code-val">${escapedCode}</div>${nowPlaying}</div>
<a id="joinBtn" href="${escapeHtml(intentUri)}" class="btn">Join Party in Raaga</a>
<script>
var intentUri = ${JSON.stringify(intentUri)};
var deepLink = ${JSON.stringify(deepLink)};
setTimeout(function(){ window.location.href = /Android/i.test(navigator.userAgent) ? intentUri : deepLink; }, 100);
</script>
</div>
</body>
</html>`;
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export default {
	async fetch(request: Request, _env: Cloudflare.Env, ctx: ExecutionContext): Promise<Response> {
		const origin = request.headers.get("Origin") ?? "";
		if (request.method === "OPTIONS") {
			if (origin && !isAllowedOrigin(origin)) {
				return new Response("origin not allowed", { status: 403 });
			}
			const headers = buildHeaders(origin);
			headers.delete("Content-Type");
			return new Response(null, { status: 204, headers });
		}

		const url = new URL(request.url);
		const path = url.pathname;
		const method = request.method.toUpperCase();

		// Stateless endpoints: zero Durable Object invocations.
		if (method === "GET" && path === "/") {
			return jsonResponse(
				200,
				{
					service: "raaga-listen-together",
					maxMembers: JAM_CONFIG.maxMembers,
					parties: 0,
					serverMs: Date.now(),
				},
				origin,
			);
		}
		if (method === "GET" && path === "/healthz") {
			return jsonResponse(200, { ok: true, serverMs: Date.now() }, origin);
		}
		if (method === "GET" && path === "/api/time") {
			return jsonResponse(200, { serverMs: Date.now() }, origin);
		}
		if (method === "GET" && path === "/api/parties/discover") {
			return jsonResponse(200, { parties: [] }, origin);
		}
		if (method === "GET" && path === "/api/presence") {
			return jsonResponse(200, { online: 0, android: 0, pc: 0, updatedAt: Date.now() }, origin);
		}
		if (method === "POST" && path === "/api/presence") {
			const parsedBody = await readBoundedJson(request);
			if (!parsedBody.ok) {
				return jsonError(parsedBody.status, parsedBody.error, parsedBody.message, origin);
			}
			let rawId = "";
			if (isObjectLike(parsedBody.data)) {
				for (const [k, v] of Object.entries(parsedBody.data)) {
					if (k === "id" && typeof v === "string") {
						rawId = v;
						break;
					}
				}
			}
			if (!UUID_RE.test(rawId)) {
				return jsonError(400, "invalid_id", "Malformed UUID", origin);
			}
			return jsonResponse(200, { intervalSec: 300 }, origin);
		}

		// Party creation: allocate deterministic room DO by random 6-char code.
		if (method === "POST" && path === "/api/parties") {
			const parsedBody = await readBoundedJson(request);
			if (!parsedBody.ok) {
				return jsonError(parsedBody.status, parsedBody.error, parsedBody.message, origin);
			}
			const validated = validateJoinRequest(parsedBody.data);
			if (!validated.ok) {
				return jsonError(validated.status, validated.error, validated.message, origin);
			}

			const hostIp = clientIp(request);
			for (let attempt = 0; attempt < JAM_CONFIG.codeAllocAttempts; attempt++) {
				const code = newPartyCode();
				const stub = ctx.exports.JamRoom.getByName(code);
				const reply = await stub.createRoom(code, validated.value, hostIp);
				if (reply.status !== 409) {
					return rawJsonResponse(reply.status, reply.jsonBody, origin);
				}
			}
			return jsonError(503, "code_exhausted", "Could not allocate a party code.", origin);
		}

		// Room-scoped REST routes: /api/parties/:code[/join|/preview|/leave]
		const partyMatch = /^\/api\/parties\/([^/]+?)(?:\/(join|preview|leave))?$/.exec(path);
		if (partyMatch) {
			const code = normaliseCode(decodeURIComponent(partyMatch[1]));
			const subroute = partyMatch[2] ?? "";
			if (!isValidCode(code)) {
				return jsonError(404, "no_such_party", "No party with that code.", origin);
			}
			const stub = ctx.exports.JamRoom.getByName(code);

			if (method === "POST" && subroute === "join") {
				const parsedBody = await readBoundedJson(request);
				if (!parsedBody.ok) {
					return jsonError(parsedBody.status, parsedBody.error, parsedBody.message, origin);
				}
				const validated = validateJoinRequest(parsedBody.data);
				if (!validated.ok) {
					return jsonError(validated.status, validated.error, validated.message, origin);
				}

				const reply = await stub.joinRoom(validated.value);
				return rawJsonResponse(reply.status, reply.jsonBody, origin);
			}

			if (method === "GET" && subroute === "preview") {
				const reply = await stub.previewRoom();
				return rawJsonResponse(reply.status, reply.jsonBody, origin);
			}

			if (method === "GET" && subroute === "") {
				const token = extractBearerToken(request, url);
				if (!token) {
					return jsonError(401, "unauthorized", "Missing bearer token.", origin);
				}
				const reply = await stub.getPartySnapshot(token);
				return rawJsonResponse(reply.status, reply.jsonBody, origin);
			}

			if (method === "POST" && subroute === "leave") {
				const token = extractBearerToken(request, url);
				if (!token) {
					return jsonError(401, "unauthorized", "Missing bearer token.", origin);
				}
				const reply = await stub.leaveRoom(token);
				return rawJsonResponse(reply.status, reply.jsonBody, origin);
			}
		}

		// Invite landing page: GET /invite/:code
		const inviteMatch = /^\/invite\/([^/]+)$/.exec(path);
		if (method === "GET" && inviteMatch) {
			const rawSegment = decodeURIComponent(inviteMatch[1]);
			const code = normaliseCode(rawSegment);
			if (!isValidCode(code)) {
				return new Response(
					renderInviteHtml({
						active: false,
						code: rawSegment,
						memberCount: 0,
						trackTitle: "",
						trackArtist: "",
						origin: url.origin,
					}),
					{ status: 400, headers: { "Content-Type": "text/html; charset=utf-8" } },
				);
			}
			const info = await ctx.exports.JamRoom.getByName(code).getInviteInfo(code);
			return new Response(renderInviteHtml({ ...info, origin: url.origin }), {
				status: info.active ? 200 : 404,
				headers: { "Content-Type": "text/html; charset=utf-8" },
			});
		}

		// WebSocket upgrade: GET /ws/parties/:code
		const wsMatch = /^\/ws\/parties\/([^/]+)$/.exec(path);
		if (method === "GET" && wsMatch) {
			if (origin && !isAllowedOrigin(origin)) {
				return new Response("origin not allowed", { status: 403 });
			}
			const upgradeHeader = request.headers.get("Upgrade") ?? "";
			if (upgradeHeader.toLowerCase() !== "websocket") {
				return new Response("expected websocket upgrade", { status: 426 });
			}
			const token = extractBearerToken(request, url);
			if (!token) {
				return new Response("missing token", { status: 401 });
			}
			const code = normaliseCode(decodeURIComponent(wsMatch[1]));
			if (!isValidCode(code)) {
				return new Response("no such party", { status: 404 });
			}
			return ctx.exports.JamRoom.getByName(code).fetch(request);
		}

		const headers = buildHeaders(origin, "text/plain; charset=utf-8");
		return new Response("Not Found", { status: 404, headers });
	},
} satisfies ExportedHandler<Cloudflare.Env>;

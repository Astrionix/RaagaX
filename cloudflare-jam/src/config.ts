/** Runtime protocol and resource-limit constants aligned with Go backend defaults. */
export const JAM_CONFIG = {
	maxMembers: 5,
	minMembers: 2,
	maxMembersCeiling: 10,
	stateHeartbeatMs: 10_000,
	playLeadMs: 850,
	disconnectGraceMs: 45_000,
	emptyPartyTtlMs: 120_000,
	partyMaxAgeMs: 12 * 60 * 60 * 1000,
	controlRatePerSecond: 25,
	frameRatePerSecond: 30,
	maxUpcomingQueue: 25,
	maxQueueLength: 26,
	requestMaxBytes: 16 * 1024,
	webSocketMaxBytes: 16 * 1024,
	trackChangeLockMs: 3000,
	codeAllocAttempts: 12,
} as const;

const ALLOWED_STATIC_HOSTS = new Set([
	"localhost",
	"127.0.0.1",
	"web.raaga.me",
	"raaga.app",
	"raaga.me",
]);

/** Checks whether an HTTP Origin header is permitted for CORS and WebSocket connections. */
export function isAllowedOrigin(origin: string): boolean {
	if (!origin) {
		return true;
	}
	if (origin.startsWith("chrome-extension://") || origin.startsWith("moz-extension://")) {
		return true;
	}
	try {
		const host = new URL(origin).hostname.toLowerCase();
		if (
			ALLOWED_STATIC_HOSTS.has(host) ||
			host.endsWith(".raaga.me") ||
			host.endsWith(".onrender.com") ||
			host.endsWith(".workers.dev") ||
			host.endsWith(".pages.dev")
		) {
			return true;
		}
	} catch {
		return false;
	}
	// Permissive wildcard matching backend JAM_ALLOWED_ORIGINS default (*), while rejecting malformed URLs.
	return true;
}

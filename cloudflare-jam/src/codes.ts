export const CODE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTUVWXYZ";
export const CODE_LENGTH = 6;

const ALPHABET_LEN = CODE_ALPHABET.length;
const MAX_UNBIASED = Math.floor(256 / ALPHABET_LEN) * ALPHABET_LEN;

/** Generates a cryptographically unbiased 6-character party code. */
export function newPartyCode(): string {
	let out = "";
	const buf = new Uint8Array(16);
	while (out.length < CODE_LENGTH) {
		crypto.getRandomValues(buf);
		for (const byte of buf) {
			if (byte >= MAX_UNBIASED) {
				continue;
			}
			out += CODE_ALPHABET[byte % ALPHABET_LEN];
			if (out.length === CODE_LENGTH) {
				break;
			}
		}
	}
	return out;
}

/** Normalises user-entered codes identically to backend/codes/codes.go. */
export function normaliseCode(raw: string): string {
	const upper = raw.trim().toUpperCase();
	let out = "";
	for (const ch of upper) {
		if (!/[A-Z0-9]/.test(ch)) {
			continue;
		}
		if (ch === "I" || ch === "L") {
			out += "1";
		} else if (ch === "O") {
			out += "0";
		} else {
			out += ch;
		}
	}
	return out;
}

/** Checks whether code has exact length and alphabet characters. */
export function isValidCode(code: string): boolean {
	if (code.length !== CODE_LENGTH) {
		return false;
	}
	for (const ch of code) {
		if (!CODE_ALPHABET.includes(ch)) {
			return false;
		}
	}
	return true;
}

/** Generates hex characters from crypto.getRandomValues. */
export function randomHex(byteCount: number): string {
	const bytes = new Uint8Array(byteCount);
	crypto.getRandomValues(bytes);
	return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** Timing-safe UTF-8 secret comparison matching subtle.ConstantTimeCompare. */
export function constantTimeEqual(a: string, b: string): boolean {
	if (a.length !== b.length) {
		return false;
	}
	let diff = 0;
	for (let i = 0; i < a.length; i++) {
		diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
	}
	return diff === 0;
}

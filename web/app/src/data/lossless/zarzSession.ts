import { trackLog } from '@/playback/trackLog';
import { losslessFetch } from './losslessTransport';

export const ZARZ_BASE = 'https://api.zarz.moe/v2';
export const ZARZ_CALLBACK = 'mornye://session-grant';
const SCHEME = 'ZARZ-HMAC-V1';
const PREFIX = 'X-Zarz-';
const PLATFORM = 'extension';
const WINDOW_SECONDS = 300;
const REFRESH_WINDOW_MS = 3_600_000;
const PROVIDER_RETRY_MS = 1_500;
const STORAGE_PREFIX = 'raaga:';

export class VerificationRequired extends Error {
  readonly url: string;
  constructor(url = '') {
    super('Verification required');
    this.name = 'VerificationRequired';
    this.url = url;
  }
}

export class ZarzException extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ZarzException';
  }
}

interface SessionRecord {
  install_id: string;
  session_id: string;
  session_secret: string;
  expires_at: string;
}

export interface ZarzSnapshot {
  verified: boolean;
  expired: boolean;
  expiresAtMs: number | null;
}

function readStorage(key: string): string | null {
  try {
    return typeof localStorage !== 'undefined' ? localStorage.getItem(STORAGE_PREFIX + key) : null;
  } catch {
    return null;
  }
}

function writeStorage(key: string, value: string): void {
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STORAGE_PREFIX + key, value);
    }
  } catch {
    // Ignore storage quota / private mode errors
  }
}

function randomHex(byteCount: number): string {
  const bytes = new Uint8Array(byteCount);
  globalThis.crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export async function sha256Hex(text: string): Promise<string> {
  const data = new TextEncoder().encode(text);
  const digest = await globalThis.crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('');
}

function toBase64UrlNoPad(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]!);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function hmacSha256Base64Url(key: string, message: string): Promise<string> {
  const enc = new TextEncoder();
  const cryptoKey = await globalThis.crypto.subtle.importKey(
    'raw',
    enc.encode(key),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await globalThis.crypto.subtle.sign('HMAC', cryptoKey, enc.encode(message));
  return toBase64UrlNoPad(new Uint8Array(sig));
}

export function formatZarzTimestamp(nowMs: number): string {
  return new Date(nowMs).toISOString();
}

export interface SignHeadersInput {
  sessionId: string;
  sessionSecret: string;
  appVersion: string;
  method: string;
  path: string;
  body: string;
  nowMs: number;
  nonce: string;
}

/**
 * Ported from Android/Desktop ZarzSession.kt (Mornye `protocol::signed_headers`, LGPL-3.0).
 */
export async function signZarzHeaders(input: SignHeadersInput): Promise<Record<string, string>> {
  const timestamp = formatZarzTimestamp(input.nowMs);
  const hash = await sha256Hex(input.body);
  const windowBucket = Math.floor(Math.floor(input.nowMs / 1000) / WINDOW_SECONDS);
  const rolling = await hmacSha256Base64Url(input.sessionSecret, `${windowBucket}:${input.sessionId}`);
  const signing = [
    SCHEME,
    input.method,
    input.path,
    '',
    hash,
    timestamp,
    input.nonce,
    input.sessionId,
    input.appVersion,
    PLATFORM,
  ].join('\n');
  const signature = await hmacSha256Base64Url(rolling, signing);

  return {
    [`${PREFIX}Session`]: input.sessionId,
    [`${PREFIX}Timestamp`]: timestamp,
    [`${PREFIX}Nonce`]: input.nonce,
    [`${PREFIX}Body-SHA256`]: hash,
    [`${PREFIX}Signature`]: signature,
    [`${PREFIX}App-Version`]: input.appVersion,
    [`${PREFIX}Platform`]: PLATFORM,
  };
}

/** Extracts the `grant` query value only when [url] matches the expected callback prefix. */
export function grantFrom(url: string, callback = ZARZ_CALLBACK): string | null {
  if (!url.startsWith(callback)) return null;
  const qIndex = url.indexOf('?');
  if (qIndex < 0) return null;
  const query = url.slice(qIndex + 1);
  const part = query.split('&').find((p) => p.startsWith('grant='));
  if (!part) return null;
  const raw = part.slice('grant='.length);
  try {
    const decoded = decodeURIComponent(raw.replace(/\+/g, '%2B')).trim();
    return decoded || null;
  } catch {
    return null;
  }
}

function parseExpiryMs(expiresAt: string): number | null {
  if (!expiresAt.trim()) return null;
  const ms = Date.parse(expiresAt);
  return Number.isFinite(ms) ? ms : null;
}

function isRecordUsable(rec: SessionRecord, nowMs = Date.now()): boolean {
  if (!rec.session_id.trim() || !rec.session_secret.trim()) return false;
  const expMs = parseExpiryMs(rec.expires_at);
  return expMs === null || nowMs < expMs;
}

function parseJsonRecord(text: string): Record<string, unknown> {
  if (!text.trim()) throw new ZarzException('Empty response from verification service');
  const parsed = JSON.parse(text);
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new ZarzException('Invalid JSON object from verification service');
  }
  return parsed as Record<string, unknown>;
}

function strField(obj: Record<string, unknown> | null | undefined, key: string): string {
  const val = obj?.[key];
  return typeof val === 'string' ? val : val != null && typeof val !== 'object' ? String(val) : '';
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

/**
 * Signed session manager for the `api.zarz.moe` broker used by Tidal and Qobuz
 * lossless providers (ported from ZarzSession.kt / Mornye `signed_session/`).
 */
export class ZarzSession {
  readonly appVersion: string;
  private readonly storageKey: string;
  private record: SessionRecord;
  private verifiedFlag: boolean;
  private expiredFlag = false;
  private expiresAtMsValue: number | null;
  private lock: Promise<void> = Promise.resolve();
  private listeners = new Set<(snapshot: ZarzSnapshot) => void>();

  constructor(appVersion: string) {
    this.appVersion = appVersion;
    this.storageKey = `zarz_session_${appVersion.split('@')[0]}`;
    this.record = this.loadInitialRecord();
    this.verifiedFlag = isRecordUsable(this.record);
    this.expiresAtMsValue = this.verifiedFlag ? parseExpiryMs(this.record.expires_at) : null;
  }

  get verified(): boolean {
    return this.verifiedFlag;
  }

  get expired(): boolean {
    return this.expiredFlag;
  }

  get expiresAtMs(): number | null {
    return this.expiresAtMsValue;
  }

  snapshot(): ZarzSnapshot {
    return {
      verified: this.verifiedFlag,
      expired: this.expiredFlag,
      expiresAtMs: this.expiresAtMsValue,
    };
  }

  subscribe(listener: (snapshot: ZarzSnapshot) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private emit(): void {
    const snap = this.snapshot();
    for (const fn of this.listeners) fn(snap);
  }

  private loadInitialRecord(): SessionRecord {
    const raw = readStorage(this.storageKey);
    if (raw) {
      try {
        const parsed = JSON.parse(raw) as Partial<SessionRecord>;
        if (parsed && typeof parsed === 'object') {
          return {
            install_id: typeof parsed.install_id === 'string' && parsed.install_id ? parsed.install_id : randomHex(16),
            session_id: typeof parsed.session_id === 'string' ? parsed.session_id : '',
            session_secret: typeof parsed.session_secret === 'string' ? parsed.session_secret : '',
            expires_at: typeof parsed.expires_at === 'string' ? parsed.expires_at : '',
          };
        }
      } catch {
        // Ignore corrupt persisted record
      }
    }
    return { install_id: randomHex(16), session_id: '', session_secret: '', expires_at: '' };
  }

  private withMutex<T>(fn: () => Promise<T>): Promise<T> {
    const next = this.lock.then(fn, fn);
    this.lock = next.then(
      () => undefined,
      () => undefined,
    );
    return next;
  }

  private save(next: SessionRecord): void {
    this.record = next;
    writeStorage(this.storageKey, JSON.stringify(next));
    this.verifiedFlag = isRecordUsable(next);
    this.expiresAtMsValue = this.verifiedFlag ? parseExpiryMs(next.expires_at) : null;
    if (this.verifiedFlag) this.expiredFlag = false;
    this.emit();
  }

  private lose(stale: SessionRecord): void {
    if (this.record.session_id !== stale.session_id || !stale.session_id.trim()) return;
    this.expiredFlag = true;
    this.save({ ...stale, session_id: '', session_secret: '', expires_at: '' });
  }

  check(): void {
    if (!isRecordUsable(this.record)) {
      this.lose(this.record);
    }
  }

  async renewOrCheck(): Promise<void> {
    await this.refresh(true);
    this.check();
  }

  async renewNow(): Promise<number | null> {
    const renewed = await this.refresh(false);
    this.check();
    return renewed ? this.expiresAtMsValue : null;
  }

  forget(): void {
    this.expiredFlag = false;
    this.save({ ...this.record, session_id: '', session_secret: '', expires_at: '' });
  }

  /**
   * Returns the browser verification URL, or `""` when the broker issues a session immediately.
   */
  async verificationUrl(callback: string): Promise<string> {
    return this.withMutex(async () => {
      const url = `${ZARZ_BASE}/bootstrap?app_version=${encodeURIComponent(this.appVersion)}&install_id=${encodeURIComponent(this.record.install_id)}`;
      const res = await losslessFetch({ url, method: 'GET', headers: { Accept: 'application/json' } }, 30_000);
      if (res.status < 200 || res.status >= 300) {
        throw new ZarzException(`Verification service returned HTTP ${res.status}`);
      }
      const body = parseJsonRecord(res.body);
      const sessionId = strField(body, 'session_id');
      const sessionSecret = strField(body, 'session_secret');
      if (sessionId && sessionSecret) {
        this.save({
          ...this.record,
          session_id: sessionId,
          session_secret: sessionSecret,
          expires_at: strField(body, 'expires_at'),
        });
        return '';
      }

      const challengeId = strField(body, 'challenge_id');
      const rawUrl =
        strField(body, 'auth_url') ||
        strField(body, 'challenge_url') ||
        (challengeId ? `${ZARZ_BASE}/challenge?id=${encodeURIComponent(challengeId)}&cb=${encodeURIComponent(callback)}` : '');
      if (!rawUrl) {
        throw new ZarzException('Verification service returned neither a session nor a challenge');
      }
      const resolved = new URL(rawUrl);
      if (callback) {
        resolved.searchParams.set('cb', callback);
      }
      return resolved.toString();
    });
  }

  async completeGrant(grant: string): Promise<void> {
    return this.withMutex(async () => {
      const body = JSON.stringify({
        grant,
        install_id: this.record.install_id,
        app_version: this.appVersion,
        platform: PLATFORM,
      });
      const res = await losslessFetch(
        {
          url: `${ZARZ_BASE}/session/exchange`,
          method: 'POST',
          headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
          body,
        },
        30_000,
      );
      if (res.status < 200 || res.status >= 300) {
        throw new ZarzException(`Verification was not accepted (HTTP ${res.status})`);
      }
      const fields = parseJsonRecord(res.body);
      const sessionId = strField(fields, 'session_id');
      const sessionSecret = strField(fields, 'session_secret');
      if (!sessionId || !sessionSecret) {
        throw new ZarzException('Verification response held no session');
      }
      this.save({
        ...this.record,
        session_id: sessionId,
        session_secret: sessionSecret,
        expires_at: strField(fields, 'expires_at'),
      });
      trackLog.d(`${this.appVersion}: verified`);
    });
  }

  post(path: string, body: Record<string, unknown>, headers: Record<string, string> = {}): Promise<Record<string, unknown>> {
    return this.call('POST', path, JSON.stringify(body), headers);
  }

  get(path: string): Promise<Record<string, unknown>> {
    return this.call('GET', path, null, {});
  }

  private async call(
    method: 'GET' | 'POST',
    path: string,
    text: string | null,
    headers: Record<string, string>,
  ): Promise<Record<string, unknown>> {
    await this.refresh(true);
    let providerRetries = 0;

    while (true) {
      const current = this.record;
      if (!isRecordUsable(current)) {
        await this.withMutex(async () => this.lose(current));
        throw new VerificationRequired();
      }

      const pathOnly = `/v2${path.split('?')[0]}`;
      const signed = await signZarzHeaders({
        sessionId: current.session_id,
        sessionSecret: current.session_secret,
        appVersion: this.appVersion,
        method,
        path: pathOnly,
        body: text ?? '',
        nowMs: Date.now(),
        nonce: randomHex(12),
      });

      const reqHeaders: Record<string, string> = {
        Accept: 'application/json',
        ...signed,
        ...(text !== null ? { 'Content-Type': 'application/json' } : {}),
        ...headers,
      };

      const res = await losslessFetch(
        {
          url: `${ZARZ_BASE}${path}`,
          method,
          headers: reqHeaders,
          ...(text !== null ? { body: text } : {}),
        },
        30_000,
      );

      let parsedError: Record<string, unknown> | null = null;
      try {
        parsedError = parseJsonRecord(res.body);
      } catch {
        parsedError = null;
      }

      if (res.status >= 200 && res.status < 300) {
        return parsedError ?? parseJsonRecord(res.body);
      }

      const code = strField(parsedError, 'code').toUpperCase();
      const origin = strField(parsedError, 'origin').toLowerCase();

      if (res.status === 503 && origin === 'provider' && code === 'PROVIDER_UNAVAILABLE' && providerRetries < 2) {
        providerRetries += 1;
        await delay(PROVIDER_RETRY_MS);
        continue;
      }

      if ((res.status === 401 && code === 'SESSION_INVALID') || (res.status === 428 && code === 'VERIFY_REQUIRED')) {
        await this.withMutex(async () => this.lose(current));
        throw new VerificationRequired();
      }

      const detail = strField(parsedError, 'error');
      throw new ZarzException(`HTTP ${res.status} for ${path}${detail ? `: ${detail}` : ''}`);
    }
  }

  private async refresh(onlyIfDue: boolean): Promise<boolean> {
    return this.withMutex(async () => {
      const nowMs = Date.now();
      const expMs = parseExpiryMs(this.record.expires_at);
      if (expMs === null || !isRecordUsable(this.record, nowMs)) return false;
      if (onlyIfDue && expMs - nowMs > REFRESH_WINDOW_MS) return false;

      const text = JSON.stringify({ install_id: this.record.install_id });
      try {
        const signed = await signZarzHeaders({
          sessionId: this.record.session_id,
          sessionSecret: this.record.session_secret,
          appVersion: this.appVersion,
          method: 'POST',
          path: '/v2/session/refresh',
          body: text,
          nowMs,
          nonce: randomHex(12),
        });
        const res = await losslessFetch(
          {
            url: `${ZARZ_BASE}/session/refresh`,
            method: 'POST',
            headers: { Accept: 'application/json', 'Content-Type': 'application/json', ...signed },
            body: text,
          },
          30_000,
        );
        if (res.status >= 200 && res.status < 300) {
          const fields = parseJsonRecord(res.body);
          this.save({
            ...this.record,
            session_id: strField(fields, 'session_id') || this.record.session_id,
            session_secret: strField(fields, 'session_secret') || this.record.session_secret,
            expires_at: strField(fields, 'expires_at') || this.record.expires_at,
          });
          trackLog.d(`${this.appVersion}: session renewed until ${this.record.expires_at}`);
          return true;
        }
        trackLog.w(`${this.appVersion}: session refresh returned HTTP ${res.status}`);
        return false;
      } catch (err) {
        trackLog.w(`${this.appVersion}: session refresh failed: ${err instanceof Error ? err.message : String(err)}`);
        return false;
      }
    });
  }
}

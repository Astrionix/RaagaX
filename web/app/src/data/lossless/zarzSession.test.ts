// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { setLosslessTransport } from './losslessTransport';
import {
  grantFrom,
  signZarzHeaders,
  VerificationRequired,
  ZarzSession,
} from './zarzSession';

describe('signZarzHeaders', () => {
  it('matches the Android/Desktop ZarzSessionTest vector byte-for-byte', async () => {
    const headers = await signZarzHeaders({
      sessionId: 'sess_abc',
      sessionSecret: 's3cret',
      appVersion: 'tidal-web@1.2.5',
      method: 'POST',
      path: '/v2/dl/tid',
      body: '{"id":"1"}',
      nowMs: 1763600000123,
      nonce: '0123456789abcdef01234567',
    });

    expect(headers['X-Zarz-Timestamp']).toBe('2025-11-20T00:53:20.123Z');
    expect(headers['X-Zarz-Body-SHA256']).toBe('5811967f540d300d249ab30ae681359a7815fdb5d3dc71a94be1d491006a6b27');
    expect(headers['X-Zarz-Signature']).toBe('-Sc29Qr3jhQm3NKVc0iNBUBdh8cTtk6NkgQw9GLRd6I');
    expect(headers['X-Zarz-Platform']).toBe('extension');
  });
});

describe('grantFrom', () => {
  it('reads grants from matching callback URLs only', () => {
    expect(grantFrom('mornye://session-grant?cb_version=v2grant&state=n&grant=gr_4%2F56')).toBe('gr_4/56');
    expect(grantFrom('mornye://session-grant?state=n')).toBeNull();
    expect(grantFrom('https://evil.example/?grant=x')).toBeNull();
    expect(
      grantFrom('https://web.raaga.me/lossless-callback?grant=gr_abc+def', 'https://web.raaga.me/lossless-callback'),
    ).toBe('gr_abc+def');
  });
});

describe('ZarzSession', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    setLosslessTransport(null);
    vi.restoreAllMocks();
  });

  it('exchanges grant for session, persists across instances, and clears on 428 VERIFY_REQUIRED', async () => {
    const calls: string[] = [];
    let failVerify = false;

    setLosslessTransport(async (req) => {
      calls.push(`${req.method ?? 'GET'} ${req.url}`);
      if (req.url.includes('/bootstrap')) {
        return {
          status: 200,
          headers: {},
          body: JSON.stringify({ challenge_url: 'https://api.zarz.moe/v2/challenge?id=ch_1&cb=mornye://session-grant' }),
          bodyEncoding: 'text',
          url: req.url,
        };
      }
      if (req.url.includes('/session/exchange')) {
        return {
          status: 200,
          headers: {},
          body: JSON.stringify({
            session_id: 'sess_live',
            session_secret: 'sec_live',
            expires_at: new Date(Date.now() + 4 * 3600_000).toISOString(),
          }),
          bodyEncoding: 'text',
          url: req.url,
        };
      }
      if (req.url.includes('/tickets')) {
        if (failVerify) {
          return {
            status: 428,
            headers: {},
            body: JSON.stringify({ code: 'VERIFY_REQUIRED' }),
            bodyEncoding: 'text',
            url: req.url,
          };
        }
        return {
          status: 200,
          headers: {},
          body: JSON.stringify({ ticket_id: 'tkt_1' }),
          bodyEncoding: 'text',
          url: req.url,
        };
      }
      throw new Error(`Unexpected request: ${req.url}`);
    });

    const session = new ZarzSession('tidal-web@1.2.5');
    expect(session.verified).toBe(false);

    const url = await session.verificationUrl('https://web.raaga.me/lossless-callback');
    expect(url).toBe('https://api.zarz.moe/v2/challenge?id=ch_1&cb=https%3A%2F%2Fweb.raaga.me%2Flossless-callback');

    await session.completeGrant('gr_123');
    expect(session.verified).toBe(true);
    expect(session.expired).toBe(false);

    const restored = new ZarzSession('tidal-web@1.2.5');
    expect(restored.verified).toBe(true);

    const res = await restored.post('/tickets', { capability: 'download_ticket' });
    expect(res.ticket_id).toBe('tkt_1');

    failVerify = true;
    await expect(restored.post('/tickets', { capability: 'download_ticket' })).rejects.toBeInstanceOf(VerificationRequired);
    expect(restored.verified).toBe(false);
    expect(restored.expired).toBe(true);
  });
});

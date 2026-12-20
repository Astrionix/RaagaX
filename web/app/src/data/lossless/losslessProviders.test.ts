// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { findAddonUpgrade } from '@/data/addon/addonResolver';
import { useAddonStore } from '@/data/addon/addonStore';
import { QobuzProvider, TidalProvider } from './losslessProviders';
import { useLosslessStore } from './losslessStore';
import { setLosslessTransport } from './losslessTransport';

function jsonResponse(data: unknown, status = 200) {
  return {
    status,
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(data),
    bodyEncoding: 'text' as const,
    url: 'https://example.invalid/',
  };
}

describe('LosslessProviders & resolver integration', () => {
  beforeEach(() => {
    localStorage.clear();
    TidalProvider.session.forget();
    QobuzProvider.session.forget();
    useLosslessStore.setState((s) => ({
      ...s,
      providers: {
        tidal: { ...s.providers.tidal, enabled: false, verified: false, expired: false, expiresAtMs: null, verifying: false, renewing: false, blockedUrl: null, error: null },
        qobuz: { ...s.providers.qobuz, enabled: false, verified: false, expired: false, expiresAtMs: null, verifying: false, renewing: false, blockedUrl: null, error: null },
      },
    }));
  });

  afterEach(() => {
    setLosslessTransport(null);
    vi.restoreAllMocks();
  });

  it('resolves Tidal catalog search and decodes BTS FLAC stream via broker', async () => {
    setLosslessTransport(async (req) => {
      if (req.url.includes('/bootstrap')) {
        return jsonResponse({
          session_id: 's_tid',
          session_secret: 'sec_tid',
          expires_at: new Date(Date.now() + 7200_000).toISOString(),
        });
      }
      if (req.url.includes('auth.tidal.com/v1/oauth2/token')) {
        return jsonResponse({ access_token: 'tok_123', expires_in: 3600 });
      }
      if (req.url.includes('tidal.com/v1/search/tracks')) {
        return jsonResponse({
          items: [
            {
              id: 999,
              title: 'Nights',
              artist: { name: 'Frank Ocean' },
              album: { title: 'Blonde', cover: 'aa-bb-cc' },
              duration: 307,
              streamReady: true,
              explicit: true,
            },
            {
              id: 1000,
              title: 'Nights',
              artist: { name: 'Frank Ocean' },
              duration: 307,
              streamReady: false,
            },
          ],
        });
      }
      if (req.url.includes('/v2/tickets')) {
        return jsonResponse({ ticket_id: 'tk_99' });
      }
      if (req.url.includes('/v2/dl/tid')) {
        const bts = btoa(JSON.stringify({ mimeType: 'audio/flac', urls: ['https://sp-pr-cf.audio.tidal.com/nights.flac'] }));
        return jsonResponse({
          data: {
            assetPresentation: 'FULL',
            manifest: bts,
            sampleRate: 44100,
            bitDepth: 16,
          },
        });
      }
      return jsonResponse({ error: 'unexpected ' + req.url }, 500);
    });

    await TidalProvider.session.verificationUrl('https://web.raaga.me/lossless-callback');
    useLosslessStore.setState((s) => ({
      ...s,
      providers: {
        ...s.providers,
        tidal: { ...s.providers.tidal, enabled: true, verified: true },
      },
    }));
    vi.spyOn(useAddonStore.getState(), 'getEnabledAddons').mockReturnValue([]);

    const upgrade = await findAddonUpgrade({
      title: 'Nights',
      artist: 'Frank Ocean',
      durationSec: 307,
      album: 'Blonde',
    });

    expect(upgrade).not.toBeNull();
    expect(upgrade?.addonId).toBe('tidal');
    expect(upgrade?.addonName).toBe('Tidal');
    expect(upgrade?.quality).toBe('LOSSLESS');
    expect(upgrade?.streamUrl).toBe('https://sp-pr-cf.audio.tidal.com/nights.flac');
    expect(upgrade?.format?.sampleRateHz).toBe(44100);
    expect(upgrade?.format?.bitDepth).toBe(16);
  });

  it('normalizes Qobuz kHz sample rate and extracts hi-res stream', async () => {
    setLosslessTransport(async (req) => {
      if (req.url.includes('/bootstrap')) {
        return jsonResponse({
          session_id: 's_qbz',
          session_secret: 'sec_qbz',
          expires_at: new Date(Date.now() + 7200_000).toISOString(),
        });
      }
      if (req.url.includes('/v2/qbz/track/search')) {
        return jsonResponse({
          tracks: {
            items: [
              {
                id: '551122',
                title: 'Get Lucky',
                version: 'Radio Edit',
                duration: 248,
                streamable: true,
                performer: { name: 'Daft Punk' },
                album: { title: 'Random Access Memories', image: { large: 'https://static.qobuz.com/cover.jpg' } },
              },
            ],
          },
        });
      }
      if (req.url.includes('/v2/tickets')) {
        return jsonResponse({ ticket_id: 'tk_qbz' });
      }
      if (req.url.includes('/v2/dl/qbz')) {
        return jsonResponse({
          download_url: 'https://streaming-qobuz-std.akamaized.net/lucky.flac',
          bit_depth: 24,
          sampling_rate: 88.2,
        });
      }
      return jsonResponse({}, 404);
    });

    await QobuzProvider.session.verificationUrl('https://web.raaga.me/lossless-callback');
    const results = await QobuzProvider.search('Get Lucky', 5);
    expect(results).toHaveLength(1);
    expect(results[0]?.title).toBe('Get Lucky (Radio Edit)');
    expect(results[0]?.artist).toBe('Daft Punk');

    const stream = await QobuzProvider.stream('551122');
    expect(stream?.url).toBe('https://streaming-qobuz-std.akamaized.net/lucky.flac');
    expect(stream?.format.bitDepth).toBe(24);
    expect(stream?.format.sampleRateHz).toBe(88200);
  });
});

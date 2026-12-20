import { trackLog } from '@/playback/trackLog';
import { losslessFetch } from './losslessTransport';
import { sha256Hex, VerificationRequired, ZarzException, ZarzSession } from './zarzSession';

export type LosslessProviderId = 'tidal' | 'qobuz';

export interface LosslessTrack {
  id: string;
  title: string;
  artist: string;
  album: string | null;
  durationSec: number | null;
  coverUrl: string | null;
  explicit: boolean;
}

export interface LosslessStreamFormat {
  codec: string;
  sampleRateHz?: number | null;
  bitDepth?: number | null;
}

export interface LosslessStream {
  url: string;
  format: LosslessStreamFormat;
}

export interface LosslessProvider {
  readonly id: LosslessProviderId;
  readonly label: string;
  readonly session: ZarzSession;
  search(query: string, limit?: number): Promise<LosslessTrack[]>;
  stream(trackId: string): Promise<LosslessStream | null>;
}

const SLOW_BROKER_MS = 3_000;

function decodeBase64Utf8(b64: string): string {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

function asObj(val: unknown): Record<string, unknown> | null {
  return val && typeof val === 'object' && !Array.isArray(val) ? (val as Record<string, unknown>) : null;
}

function strVal(obj: Record<string, unknown> | null | undefined, key: string): string {
  const v = obj?.[key];
  return typeof v === 'string' ? v : v != null && typeof v !== 'object' ? String(v) : '';
}

function intVal(obj: Record<string, unknown> | null | undefined, key: string): number | null {
  const v = obj?.[key];
  if (typeof v === 'number' && Number.isFinite(v)) return Math.trunc(v);
  if (typeof v === 'string' && v.trim()) {
    const n = Number(v);
    return Number.isFinite(n) ? Math.trunc(n) : null;
  }
  return null;
}

function numVal(obj: Record<string, unknown> | null | undefined, key: string): number | null {
  const v = obj?.[key];
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (typeof v === 'string' && v.trim()) {
    const n = Number(v);
    return Number.isFinite(n) ? n : null;
  }
  return null;
}

async function requestTicket(session: ZarzSession, provider: string, resource: string): Promise<string> {
  const resourceHash = await sha256Hex(`${provider}:track:${resource.toLowerCase()}`);
  const payload = await session.post('/tickets', {
    capability: 'download_ticket',
    provider,
    resource_hash: resourceHash,
  });
  const ticket = strVal(payload, 'ticket_id') || strVal(payload, 'ticket');
  if (!ticket) throw new ZarzException('Ticket response held no ticket');
  return ticket;
}

function logSlowBroker(label: string, trackId: string, startedAtMs: number, ticketAtMs: number): void {
  const now = Date.now();
  const total = now - startedAtMs;
  if (total < SLOW_BROKER_MS) return;
  trackLog.d(
    `${label} broker took ${total}ms for ${trackId} (ticket ${ticketAtMs - startedAtMs}ms, link ${now - ticketAtMs}ms)`,
  );
}

/**
 * Ported from Android/Desktop `LosslessProviders.kt` (LGPL-3.0, SpotiFLAC-Extension `tidal-web`).
 */
class TidalLosslessProvider implements LosslessProvider {
  readonly id = 'tidal' as const;
  readonly label = 'Tidal';
  readonly session = new ZarzSession('tidal-web@1.2.5');

  private static readonly API = 'https://tidal.com/v1';
  private static readonly CLIENT_ID = 'txNoH4kkV41MfH25';
  private static readonly CLIENT_KEY = 'dQjy0MinCEvxi1O4UmxvxWnDjt4cgHBPw8ll6nYBk98=';
  private token = '';
  private tokenExpiresAtMs = Number.NEGATIVE_INFINITY;
  private tokenPromise: Promise<string> | null = null;

  private async accessToken(): Promise<string> {
    if (this.token && Date.now() < this.tokenExpiresAtMs) return this.token;
    if (this.tokenPromise) return this.tokenPromise;
    this.tokenPromise = (async () => {
      const formBody = `client_id=${TidalLosslessProvider.CLIENT_ID}&client_secret=${encodeURIComponent(TidalLosslessProvider.CLIENT_KEY)}&grant_type=client_credentials`;
      const res = await losslessFetch({
        url: 'https://auth.tidal.com/v1/oauth2/token',
        method: 'POST',
        headers: {
          Accept: 'application/json',
          'Content-Type': 'application/x-www-form-urlencoded',
        },
        body: formBody,
      });
      if (res.status < 200 || res.status >= 300) {
        throw new ZarzException(`Tidal token request failed (HTTP ${res.status})`);
      }
      const parsed = asObj(JSON.parse(res.body));
      const accessToken = strVal(parsed, 'access_token');
      if (!accessToken) throw new ZarzException('Tidal gave no access token');
      const lifetimeSec = intVal(parsed, 'expires_in') ?? 3600;
      this.token = accessToken;
      this.tokenExpiresAtMs = Date.now() + Math.max(60, lifetimeSec - 60) * 1000;
      return accessToken;
    })();
    try {
      return await this.tokenPromise;
    } finally {
      this.tokenPromise = null;
    }
  }

  async search(query: string, limit = 15): Promise<LosslessTrack[]> {
    const token = await this.accessToken();
    const url =
      `${TidalLosslessProvider.API}/search/tracks?query=${encodeURIComponent(query)}&limit=${limit}&offset=0` +
      '&countryCode=US&locale=en_US&deviceType=BROWSER';
    const res = await losslessFetch({
      url,
      method: 'GET',
      headers: { Accept: 'application/json', Authorization: `Bearer ${token}` },
    });
    if (res.status === 401) this.token = '';
    if (res.status < 200 || res.status >= 300) {
      throw new ZarzException(`Tidal search failed (HTTP ${res.status})`);
    }
    const parsed = asObj(JSON.parse(res.body));
    const items = Array.isArray(parsed?.items) ? parsed.items : null;
    if (!items) throw new ZarzException(`Tidal search failed (HTTP ${res.status})`);

    const tracks: LosslessTrack[] = [];
    for (const item of items) {
      const track = asObj(item);
      if (!track) continue;
      if (track.streamReady === false || String(track.streamReady) === 'false') continue;
      const id = strVal(track, 'id');
      if (!id) continue;
      const version = strVal(track, 'version');
      const artistsList = Array.isArray(track.artists)
        ? track.artists.map((a) => strVal(asObj(a), 'name')).filter(Boolean).join(', ')
        : '';
      const fallbackArtist = strVal(asObj(track.artist), 'name');
      const albumTitle = strVal(asObj(track.album), 'title') || null;
      const cover = strVal(asObj(track.album), 'cover');
      tracks.push({
        id,
        title: strVal(track, 'title') + (version ? ` (${version})` : ''),
        artist: artistsList || fallbackArtist,
        album: albumTitle,
        durationSec: intVal(track, 'duration'),
        coverUrl: cover ? `https://resources.tidal.com/images/${cover.replace(/-/g, '/')}/640x640.jpg` : null,
        explicit: track.explicit === true || String(track.explicit) === 'true',
      });
    }
    return tracks;
  }

  async stream(trackId: string): Promise<LosslessStream | null> {
    const startedAt = Date.now();
    const ticket = await requestTicket(this.session, 'tid', trackId);
    const ticketAt = Date.now();
    const payload = await this.session.post('/dl/tid', { id: trackId, quality: 'LOSSLESS' }, { 'X-Zarz-Ticket': ticket });
    logSlowBroker('Tidal', trackId, startedAt, ticketAt);

    const data = asObj(payload.data);
    if (!data) return null;
    if (strVal(data, 'assetPresentation').toUpperCase() === 'PREVIEW') return null;

    const manifestRaw = strVal(data, 'manifest');
    if (!manifestRaw) return null;
    const manifest = decodeBase64Utf8(manifestRaw);

    const format: LosslessStreamFormat = {
      codec: 'flac',
      sampleRateHz: intVal(data, 'sampleRate'),
      bitDepth: intVal(data, 'bitDepth'),
    };

    if (!manifest.trimStart().startsWith('{')) {
      trackLog.w(`Tidal: ${trackId} returned a non-BTS manifest; skipping`);
      return null;
    }

    const bts = asObj(JSON.parse(manifest));
    const url = Array.isArray(bts?.urls) && typeof bts.urls[0] === 'string' ? bts.urls[0] : '';
    if (!url) return null;

    const mime = strVal(bts, 'mimeType').toLowerCase();
    const codec = !mime || mime.includes('flac') ? format.codec : mime.split('/').pop() || format.codec;
    return { url, format: { ...format, codec } };
  }
}

/**
 * Ported from Android/Desktop `LosslessProviders.kt` (LGPL-3.0, SpotiFLAC-Extension `qobuz-web`).
 */
class QobuzLosslessProvider implements LosslessProvider {
  readonly id = 'qobuz' as const;
  readonly label = 'Qobuz';
  readonly session = new ZarzSession('qobuz-web@1.2.21');

  private static readonly WIDGET_APP_ID = '735532640';
  private static readonly APP_ID = '798273057';

  async search(query: string, limit = 15): Promise<LosslessTrack[]> {
    const params = `query=${encodeURIComponent(query)}&limit=${limit}&offset=0`;
    let body: Record<string, unknown> | null = null;

    try {
      body = await this.session.get(`/qbz/track/search?${params}&app_id=${QobuzLosslessProvider.APP_ID}`);
    } catch (err) {
      if (err instanceof VerificationRequired) throw err;
      trackLog.w(`Qobuz: signed search failed: ${err instanceof Error ? err.message : String(err)}`);
    }

    if (!body) {
      const res = await losslessFetch({
        url: `https://www.qobuz.com/api.json/0.2/track/search?${params}`,
        method: 'GET',
        headers: {
          Accept: 'application/json',
          'X-App-Id': QobuzLosslessProvider.WIDGET_APP_ID,
        },
      });
      if (res.status >= 200 && res.status < 300 && res.body) {
        try {
          body = asObj(JSON.parse(res.body));
        } catch {
          body = null;
        }
      }
    }

    const items = asObj(body?.tracks)?.items;
    if (!Array.isArray(items)) {
      throw new ZarzException('Qobuz search returned no track list');
    }

    const tracks: LosslessTrack[] = [];
    for (const item of items) {
      const track = asObj(item);
      if (!track) continue;
      if (track.streamable === false || String(track.streamable) === 'false') continue;
      const id = strVal(track, 'id');
      if (!id) continue;
      const version = strVal(track, 'version');
      const album = asObj(track.album);
      const artist = strVal(asObj(track.performer), 'name') || strVal(asObj(album?.artist), 'name');
      tracks.push({
        id,
        title: strVal(track, 'title') + (version ? ` (${version})` : ''),
        artist,
        album: strVal(album, 'title') || null,
        durationSec: intVal(track, 'duration'),
        coverUrl: strVal(asObj(album?.image), 'large') || null,
        explicit: track.parental_warning === true || String(track.parental_warning) === 'true',
      });
    }
    return tracks;
  }

  async stream(trackId: string): Promise<LosslessStream | null> {
    const trackUrl = `https://open.qobuz.com/track/${trackId}`;
    const startedAt = Date.now();
    const ticket = await requestTicket(this.session, 'qbz', trackUrl);
    const ticketAt = Date.now();
    const payload = await this.session.post(
      '/dl/qbz',
      {
        quality: 'hi-res-max',
        upload_to_r2: false,
        id: trackId,
        type: 'track',
        url: trackUrl,
      },
      { 'X-Zarz-Ticket': ticket },
    );
    logSlowBroker('Qobuz', trackId, startedAt, ticketAt);

    const nested = asObj(payload.data);
    let url = '';
    for (const obj of [payload, nested]) {
      if (!obj) continue;
      for (const field of ['download_url', 'url', 'link']) {
        const val = strVal(obj, field);
        if (val) {
          url = val;
          break;
        }
      }
      if (url) break;
    }
    if (!url) return null;

    const rawRate = numVal(payload, 'sampling_rate') ?? numVal(nested, 'sampling_rate');
    const sampleRateHz = rawRate !== null ? Math.trunc(rawRate < 1000 ? rawRate * 1000 : rawRate) : null;
    const bitDepth = intVal(payload, 'bit_depth') ?? intVal(nested, 'bit_depth');

    return {
      url,
      format: {
        codec: 'flac',
        bitDepth,
        sampleRateHz,
      },
    };
  }
}

export const TidalProvider: LosslessProvider = new TidalLosslessProvider();
export const QobuzProvider: LosslessProvider = new QobuzLosslessProvider();
export const LOSSLESS_PROVIDERS: readonly LosslessProvider[] = [TidalProvider, QobuzProvider];

export function losslessProviderById(id: LosslessProviderId): LosslessProvider {
  return id === 'qobuz' ? QobuzProvider : TidalProvider;
}

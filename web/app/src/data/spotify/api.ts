import type { SpotifyPlaylist, SpotifyTrack } from '@raaga/shared/bridge';
import { best, bestStrict, queries, spotifyQueries, type MatchCandidate } from '@/data/match/trackMatcher';
import { searchSongs, searchVideos } from '@/data/music/api';
import type { Track } from '@/data/music/types';
import { getBridge } from '@/extension/bridge';

/**
 * Spotify through the extension (prompt §7.1): the library, a playlist's
 * tracks, and matching each one to its YouTube Music song. Ports
 * SpotifyLibrary.kt's paging and SpotifyImporter.matchTrack.
 */

export const LIKED_ID = 'liked';

function bridge() {
  const b = getBridge();
  if (!b) throw new Error('The Raaga extension is not installed');
  return b;
}

/** Every playlist in the library, Liked Songs first, however many pages it takes. */
export async function fetchSpotifyPlaylists(): Promise<SpotifyPlaylist[]> {
  const out: SpotifyPlaylist[] = [];
  for (let offset = 0; ; ) {
    const page = await bridge().call('spotify.playlists', { offset }, { timeoutMs: 30_000 });
    out.push(...page.items);
    offset += page.raw;
    if (page.raw === 0 || offset >= page.total) break;
  }
  return out;
}

export function fetchSpotifyPlaylistInfo(playlistId: string) {
  return bridge().call('spotify.playlist', { playlistId }, { timeoutMs: 30_000 });
}

/** Every track of a playlist; [onPage] gets the running list after each page, so a long one fills in. */
export async function fetchSpotifyTracks(playlistId: string, onPage: (soFar: SpotifyTrack[], total: number) => void): Promise<SpotifyTrack[]> {
  const out: SpotifyTrack[] = [];
  for (let offset = 0; ; ) {
    const page = await bridge().call('spotify.tracks', { playlistId, offset }, { timeoutMs: 30_000 });
    out.push(...page.items);
    offset += page.raw;
    onPage([...out], page.total);
    if (page.raw === 0 || offset >= page.total) break;
  }
  return out;
}

/** A Spotify row as a list row, before its YouTube Music version is known. */
export function pendingTrack(track: SpotifyTrack, unavailable: 'matching' | 'missing' = 'matching'): Track {
  return {
    videoId: `spotify:${track.id}`,
    title: track.title,
    artists: track.artist ? track.artist.split(', ').map((name) => ({ name, id: null })) : [],
    album: track.album ? { name: track.album, id: null } : null,
    durationSec: track.durationMs > 0 ? Math.round(track.durationMs / 1000) : null,
    explicit: false,
    thumbnail: track.imageUrl,
    index: null,
    plays: null,
    unavailable,
  };
}

export function candidateOf(track: Track): MatchCandidate {
  return {
    title: track.title,
    artist: track.artists.map((a) => a.name).join(', '),
    durationSec: track.durationSec,
    album: track.album?.name ?? null,
    explicit: track.explicit,
  };
}

export const SPOTIFY_LANGUAGES = [
  'Tamil',
  'Telugu',
  'Kannada',
  'Malayalam',
  'Hindi',
  'English',
  'Punjabi',
  'Marathi',
  'Bengali',
  'Bhojpuri',
  'Gujarati',
] as const;

const MATCH_CACHE_STORAGE_KEY = 'raaga:spotify:matches:v1';
const MATCH_CACHE_MAX_ENTRIES = 1500;

export function normalizeLanguage(language?: string | null): string | null {
  const trimmed = language?.trim();
  if (!trimmed) return null;
  const lower = trimmed.toLowerCase();
  if (lower === 'all' || lower === 'no preference' || lower === 'multilingual') return null;
  return trimmed;
}

export function filterConflictingLanguages(candidates: Track[], language: string): Track[] {
  const langLower = language.toLowerCase();
  const conflicting = SPOTIFY_LANGUAGES
    .filter((l) => l.toLowerCase() !== langLower)
    .map((l) => l.toLowerCase());
  return candidates.filter((candidate) => {
    const meta = `${candidate.title} ${candidate.artists.map((a) => a.name).join(', ')} ${candidate.album?.name ?? ''}`.toLowerCase();
    return !conflicting.some(
      (other) =>
        meta.includes(`(${other})`) ||
        meta.includes(`[${other}]`) ||
        meta.includes(`${other} version`) ||
        meta.includes(`${other} song`) ||
        meta.includes(`- ${other}`),
    );
  });
}

const matched = new Map<string, Track | null>();
const persistedMatches = new Map<string, Track>();
let persistedHydrated = false;

function matchStorage(): Storage | null {
  try {
    return typeof localStorage !== 'undefined' && typeof localStorage.getItem === 'function' ? localStorage : null;
  } catch {
    return null;
  }
}

function cacheKey(track: SpotifyTrack, cleanLang: string | null): string {
  const base = track.id?.trim()
    ? track.id.trim()
    : `${track.title.trim().toLowerCase()}|${track.artist.trim().toLowerCase()}|${(track.album ?? '').trim().toLowerCase()}`;
  return `${base}|${cleanLang ?? ''}`;
}

function hydrateMatchCache(): void {
  if (persistedHydrated) return;
  persistedHydrated = true;
  const storage = matchStorage();
  if (!storage) return;
  try {
    const raw = storage.getItem(MATCH_CACHE_STORAGE_KEY);
    if (!raw) return;
    const parsed = JSON.parse(raw) as Record<string, unknown>;
    if (!parsed || typeof parsed !== 'object') return;
    for (const [k, v] of Object.entries(parsed)) {
      if (!v || typeof v !== 'object') continue;
      const item = v as Partial<Track>;
      if (typeof item.videoId !== 'string' || !item.videoId.trim() || typeof item.title !== 'string') continue;
      if (!Array.isArray(item.artists)) continue;
      persistedMatches.set(k, {
        videoId: item.videoId,
        title: item.title,
        artists: item.artists,
        album: item.album ?? null,
        durationSec: typeof item.durationSec === 'number' ? item.durationSec : null,
        explicit: Boolean(item.explicit),
        thumbnail: typeof item.thumbnail === 'string' ? item.thumbnail : null,
        index: null,
        plays: null,
      });
    }
  } catch {
    // Ignore corrupt or blocked localStorage entries.
  }
}

function flushMatchCache(): void {
  const storage = matchStorage();
  if (!storage) return;
  while (persistedMatches.size > MATCH_CACHE_MAX_ENTRIES) {
    const oldest = persistedMatches.keys().next().value;
    if (!oldest) break;
    persistedMatches.delete(oldest);
  }
  try {
    storage.setItem(MATCH_CACHE_STORAGE_KEY, JSON.stringify(Object.fromEntries(persistedMatches)));
  } catch {
    // Ignore quota / privacy mode failures cleanly.
  }
}

/** Returns any persisted YouTube Music match for [track] under [language], or null. */
export function getCachedSpotifyMatch(track: SpotifyTrack, language?: string | null): Track | null {
  hydrateMatchCache();
  const key = cacheKey(track, normalizeLanguage(language));
  const hit = persistedMatches.get(key);
  if (!hit) return null;
  return { ...hit, thumbnail: hit.thumbnail ?? track.imageUrl };
}

/** Clears both in-memory and persisted Spotify -> YouTube match caches (mainly for tests). */
export function clearSpotifyMatchCache(): void {
  matched.clear();
  persistedMatches.clear();
  persistedHydrated = false;
  try {
    matchStorage()?.removeItem(MATCH_CACHE_STORAGE_KEY);
  } catch {
    // Ignore storage removal errors.
  }
}

/**
 * The YouTube Music song that is [track], or null if no candidate matches
 * title, version tags, and artist (optionally disambiguated by [language]).
 * Duration is intentionally omitted so longer music-video counterparts on
 * InnerTube can still match.
 */
export async function matchToYouTube(track: SpotifyTrack, language?: string | null): Promise<Track | null> {
  const cleanLang = normalizeLanguage(language);
  const key = cacheKey(track, cleanLang);
  const cached = getCachedSpotifyMatch(track, cleanLang);
  if (cached) return cached;
  if (matched.has(key)) return matched.get(key)!;

  const target = {
    title: track.title,
    artist: track.artist,
    durationSec: null,
    album: track.album,
  };
  const searchQueries = spotifyQueries(target);
  const fallbackQuery = [track.title, track.artist].filter((s) => s.trim()).join(' ');
  const baseList = searchQueries.length > 0 ? searchQueries : fallbackQuery ? [fallbackQuery] : [];
  const list =
    cleanLang && baseList.length > 0
      ? [...new Set([`${baseList[0]} ${cleanLang}`, ...baseList])]
      : baseList;

  const pickStrict = (candidates: Track[]): Track | null => {
    const filtered = cleanLang ? filterConflictingLanguages(candidates, cleanLang) : candidates;
    return bestStrict(filtered.map((c) => ({ ...candidateOf(c), track: c })), target)?.track ?? null;
  };

  let found: Track | null = null;
  for (const query of list) {
    found = pickStrict(await searchSongs(query));
    if (found) break;
  }
  if (!found) {
    const base = queries(target);
    const videoQueries = [...new Set([list[0], base[0]].filter((q): q is string => Boolean(q)))];
    for (const vq of videoQueries) {
      found = pickStrict(await searchVideos(vq));
      if (found) break;
    }
  }
  if (!found && cleanLang) {
    // Fallback when candidates lack language tags: still validate strictly without falling back arbitrarily.
    for (const query of baseList) {
      found = bestStrict((await searchSongs(query)).map((c) => ({ ...candidateOf(c), track: c })), target)?.track ?? null;
      if (found) break;
    }
    if (!found) {
      const base = queries(target);
      if (base[0]) {
        found = bestStrict((await searchVideos(base[0])).map((c) => ({ ...candidateOf(c), track: c })), target)?.track ?? null;
      }
    }
  }

  const result = found && { ...found, thumbnail: found.thumbnail ?? track.imageUrl };
  matched.set(key, result);
  if (result) {
    persistedMatches.set(key, { ...result, index: null, plays: null });
    flushMatchCache();
  }
  return result;
}

// ---- Canvas (SpotifyCanvas / DesktopSpotifyCanvas) ---------------------------------

const canvases = new Map<string, string | null>();

/**
 * The looping clip Spotify shows behind [track], or null. The Spotify
 * counterpart is found with the same matcher, so a cover or a remix never
 * lends its canvas to the original.
 */
export async function fetchCanvas(track: { videoId: string; title: string; artist: string; durationSec: number }): Promise<string | null> {
  if (canvases.has(track.videoId)) return canvases.get(track.videoId)!;
  const hits = await bridge().call('spotify.searchTracks', { query: `${track.title} ${track.artist}` }, { timeoutMs: 20_000 });
  const pick = best(
    hits.map((h) => ({
      title: h.title,
      artist: h.artist,
      durationSec: h.durationMs > 0 ? Math.round(h.durationMs / 1000) : null,
      album: h.album,
      id: h.id,
    })),
    { title: track.title, artist: track.artist, durationSec: track.durationSec > 0 ? Math.round(track.durationSec) : null },
  );
  const url = pick ? (await bridge().call('spotify.canvas', { trackId: pick.id }, { timeoutMs: 20_000 })).url : null;
  canvases.set(track.videoId, url);
  if (canvases.size > 200) canvases.delete(canvases.keys().next().value!);
  return url;
}

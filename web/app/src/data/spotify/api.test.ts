import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { SpotifyTrack } from '@raaga/shared/bridge';
import type { Track } from '@/data/music/types';

const searchSongsMock = vi.fn<(q: string) => Promise<Track[]>>();
const searchVideosMock = vi.fn<(q: string) => Promise<Track[]>>();

vi.mock('@/data/music/api', () => ({
  searchSongs: (q: string) => searchSongsMock(q),
  searchVideos: (q: string) => searchVideosMock(q),
}));

const { matchToYouTube } = await import('./api');

function track(videoId: string, title: string, artist: string, durationSec: number, album?: string): Track {
  return {
    videoId,
    title,
    artists: [{ name: artist }],
    durationSec,
    album: album ? { name: album } : undefined,
    thumbnail: null,
  } as Track;
}

describe('matchToYouTube', () => {
  beforeEach(() => {
    searchSongsMock.mockReset();
    searchVideosMock.mockReset();
    searchSongsMock.mockResolvedValue([]);
    searchVideosMock.mockResolvedValue([]);
  });

  it('matches longer InnerTube video duration without vetoing', async () => {
    searchSongsMock.mockResolvedValue([
      track('vid12345678', 'Kesariya (Official Video)', 'Arijit Singh', 365),
    ]);
    const sp: SpotifyTrack = {
      id: 'sp-video-test',
      title: 'Kesariya',
      artist: 'Arijit Singh',
      durationMs: 210_000,
      album: 'Brahmastra',
      imageUrl: null,
    };
    const matched = await matchToYouTube(sp);
    expect(matched?.videoId).toBe('vid12345678');
  });

  it('returns null instead of falling back to wrong remix or cover', async () => {
    searchSongsMock.mockResolvedValue([
      track('rem12345678', 'Kesariya (Slowed Remix)', 'Arijit Singh', 250),
      track('cov12345678', 'Kesariya', 'Cover Artist', 210),
    ]);
    const sp: SpotifyTrack = {
      id: 'sp-reject-test',
      title: 'Kesariya',
      artist: 'Arijit Singh',
      durationMs: 210_000,
      album: 'Brahmastra',
      imageUrl: null,
    };
    const matched = await matchToYouTube(sp);
    expect(matched).toBeNull();
  });

  it('rejects substring title and different movie with same name and artist', async () => {
    searchSongsMock.mockResolvedValue([
      track('sub12345678', 'Hero Theme', 'Anirudh Ravichander', 180),
    ]);
    expect(
      await matchToYouTube({
        id: 'sp-substring-test',
        title: 'Hero',
        artist: 'Anirudh Ravichander',
        durationMs: 200_000,
        album: 'Hero',
        imageUrl: null,
      }),
    ).toBeNull();

    searchSongsMock.mockResolvedValue([
      track('jlr12345678', 'Theme', 'Anirudh Ravichander', 180, 'Jailer'),
    ]);
    expect(
      await matchToYouTube({
        id: 'sp-movie-conflict-test',
        title: 'Theme',
        artist: 'Anirudh Ravichander',
        durationMs: 180_000,
        album: 'Leo',
        imageUrl: null,
      }),
    ).toBeNull();
  });

  it('cleans soundtrack packaging in query and rejects bad first result', async () => {
    searchSongsMock.mockResolvedValue([
      track('bad12345678', 'Paniyon Sa (Karaoke)', 'Atif Aslam', 247),
      track('ok123456789', 'Paniyon Sa', 'Atif Aslam', 247, 'Satyamev Jayate (Original Motion Picture Soundtrack)'),
    ]);
    const sp: SpotifyTrack = {
      id: 'sp-soundtrack-test',
      title: 'Paniyon Sa (From "Satyamev Jayate")',
      artist: 'Atif Aslam',
      durationMs: 247_000,
      album: 'Satyamev Jayate',
      imageUrl: null,
    };
    const matched = await matchToYouTube(sp);
    expect(matched?.videoId).toBe('ok123456789');
  });

  it('matches dotted initials, compilation releases, and unalbumed video fallbacks', async () => {
    searchSongsMock.mockResolvedValue([
      track('AniN-3_k144', 'Thandaane Thandaane', 'Mlr Kartikeyan', 260, 'Vinaya Vidheya Rama'),
    ]);
    const thandaane = await matchToYouTube({
      id: 'sp-thandaane',
      title: 'Thandaane Thandaane',
      artist: 'M.L.R. Karthikeyan, Devi Sri Prasad',
      durationMs: 260_000,
      album: 'Vinaya Vidheya Rama',
      imageUrl: null,
    });
    expect(thandaane?.videoId).toBe('AniN-3_k144');

    searchSongsMock.mockResolvedValue([]);
    searchVideosMock.mockImplementation(async (query) =>
      query.includes('Premikula Roju')
        ? []
        : [track('SkTzT9HgpBg', 'Vaalu Kanuladaanaa', 'Unnimenon', 310)],
    );
    const vaaluVideo = await matchToYouTube({
      id: 'sp-vaalu-video',
      title: 'Vaalu Kanuladaanaa',
      artist: 'Unni Menon',
      durationMs: 295_000,
      album: 'Premikula Roju',
      imageUrl: null,
    });
    expect(vaaluVideo?.videoId).toBe('SkTzT9HgpBg');
  });
});

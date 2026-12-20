import type { ArtistRef, MusicItem, Track } from '@/data/music/types';
import { useConnect } from '@/playback/connect/connectManager';
import type { QueueSource } from '@/playback/queue/timeline';
import { usePlayer } from '@/state/player';

/** A shelf or search item as a queue track. */
export function toTrack(item: Track | MusicItem, fallbackArtwork?: string | null): Track {
  if ('videoId' in item) return item.thumbnail || !fallbackArtwork ? item : { ...item, thumbnail: fallbackArtwork };
  return {
    videoId: item.id,
    title: item.title,
    artists: item.artists,
    album: item.album,
    durationSec: item.durationSec,
    explicit: item.explicit,
    thumbnail: item.thumbnail ?? fallbackArtwork ?? null,
    index: null,
    plays: null,
  };
}

/** One song on its own (Search, Home, a shelf): the queue is that song, then AutoPlay. */
export function playTrack(item: Track | MusicItem, fallbackArtwork?: string | null, source?: QueueSource) {
  const track = toTrack(item, fallbackArtwork);
  const connect = useConnect.getState();
  if (connect.connectedDeviceId && connect.activeRemoteId) {
    void connect.loadTracksOnRemote([track], 0);
    return;
  }
  usePlayer.getState().playTrack(track, source ?? { title: track.title, type: 'other' });
}

export interface ListContext {
  source: QueueSource;
  /** Album artwork, for tracks that have none of their own. */
  fallbackArtwork?: string | null | undefined;
  /** The album's artists, for tracks credited to nobody. */
  fallbackArtists?: ArtistRef[] | undefined;
}

function prepared(tracks: Track[], { fallbackArtwork, fallbackArtists }: ListContext): Track[] {
  return tracks.map((t) => {
    const withArt = toTrack(t, fallbackArtwork);
    return withArt.artists.length || !fallbackArtists ? withArt : { ...withArt, artists: fallbackArtists };
  });
}

/** An album, playlist or list of songs, from [startIndex]: the list becomes the queue's context. */
export function playList(tracks: Track[], startIndex: number, context: ListContext) {
  const list = prepared(tracks, context);
  const connect = useConnect.getState();
  if (connect.connectedDeviceId && connect.activeRemoteId) {
    void connect.loadTracksOnRemote(list, startIndex);
    return;
  }
  usePlayer.getState().playTracks(list, startIndex, context.source);
}

/** The header's Shuffle: shuffle on, and the list from a random track. */
export function shuffleList(tracks: Track[], context: ListContext) {
  if (!tracks.length) return;
  const list = prepared(tracks, context);
  const startIndex = Math.floor(Math.random() * list.length);
  const connect = useConnect.getState();
  if (connect.connectedDeviceId && connect.activeRemoteId) {
    const picked = list[startIndex]!;
    const rest = list.filter((_, i) => i !== startIndex);
    for (let i = rest.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [rest[i], rest[j]] = [rest[j]!, rest[i]!];
    }
    void connect.loadTracksOnRemote([picked, ...rest], 0);
    return;
  }
  const player = usePlayer.getState();
  if (!player.shuffle) player.toggleShuffle();
  player.playTracks(list, startIndex, context.source);
}

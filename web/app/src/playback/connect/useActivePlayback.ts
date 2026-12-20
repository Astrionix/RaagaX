import type { Track } from '@/data/music/types';
import type { NowPlaying, RepeatMode } from '@/state/player';
import { usePlayer } from '@/state/player';
import { connectTrackToTrack, useConnect } from './connectManager';

/**
 * Resolves the active playback surface for Web chrome (PlayerBar, FullScreenPlayer,
 * Lcd, VolumeControl, and UpNext): mirrors the connected phone when acting as remote,
 * otherwise falls back transparently to the local browser player.
 */
export function useActivePlayback() {
  const connectedDeviceId = useConnect((s) => s.connectedDeviceId);
  const activeRemoteId = useConnect((s) => s.activeRemoteId);
  const remoteStatus = useConnect((s) => s.remoteStatus);
  const remoteStatusAtMs = useConnect((s) => s.remoteStatusAtMs);
  const remoteQueue = useConnect((s) => s.remoteQueue);
  const sendControl = useConnect((s) => s.sendControl);

  const localNowPlaying = usePlayer((s) => s.nowPlaying);
  const localStatus = usePlayer((s) => s.status);
  const localError = usePlayer((s) => s.error);
  const localQueue = usePlayer((s) => s.queue);
  const localIndex = usePlayer((s) => s.index);
  const localRepeat = usePlayer((s) => s.repeat);
  const localShuffle = usePlayer((s) => s.shuffle);
  const localAutoplay = usePlayer((s) => s.autoplay);
  const localVolume = usePlayer((s) => s.volume);
  const localMuted = usePlayer((s) => s.muted);

  const isRemote = Boolean(connectedDeviceId && activeRemoteId);

  const remoteTrack: Track | null = isRemote && remoteStatus?.track
    ? connectTrackToTrack(remoteStatus.track)
    : null;

  const remoteNowPlaying: NowPlaying | null = isRemote && remoteStatus?.track
    ? {
        videoId: remoteStatus.track.id,
        title: remoteStatus.track.title,
        artist: remoteStatus.track.artist ?? '',
        artworkUrl: remoteStatus.track.thumbnail ?? null,
        durationSec:
          (remoteStatus.durationMs > 0
            ? remoteStatus.durationMs
            : remoteStatus.track.durationMs ?? 0) / 1000,
        streamInfo: null,
        stream: null,
      }
    : null;

  const localTrack = localQueue[localIndex]?.track.videoId === localNowPlaying?.videoId
    ? localQueue[localIndex]?.track ?? null
    : null;

  const nowPlaying = isRemote ? remoteNowPlaying : localNowPlaying;
  const track = isRemote ? remoteTrack : localTrack;
  const status = isRemote
    ? remoteStatus?.buffering
      ? 'buffering'
      : remoteStatus?.playing
        ? 'playing'
        : 'paused'
    : localStatus;
  const error = isRemote ? null : localError;
  const playing = status === 'playing' || status === 'buffering';
  const hasTrack = nowPlaying !== null;
  const hasNext = isRemote
    ? true
    : localIndex + 1 < localQueue.length || localRepeat !== 'off' || (localAutoplay && localIndex >= 0);
  const shuffle = isRemote ? Boolean(remoteStatus?.shuffle) : localShuffle;
  const repeat: RepeatMode = isRemote ? (remoteStatus?.repeat ?? 'off') : localRepeat;
  const volume = isRemote ? (remoteStatus?.volume ?? 1) : localVolume;
  const muted = isRemote ? volume === 0 : localMuted;

  const localActions = usePlayer.getState();

  return {
    isRemote,
    remoteStatus,
    remoteStatusAtMs,
    remoteQueue,
    nowPlaying,
    track,
    status,
    error,
    playing,
    hasTrack,
    hasNext,
    shuffle,
    repeat,
    volume,
    muted,
    togglePlay: () => {
      if (isRemote) sendControl(remoteStatus?.playing ? 'pause' : 'play');
      else localActions.togglePlay();
    },
    next: () => {
      if (isRemote) sendControl('next');
      else localActions.next();
    },
    previous: () => {
      if (isRemote) sendControl('previous');
      else localActions.previous();
    },
    toggleShuffle: () => {
      if (isRemote) sendControl('shuffle', { shuffle: !remoteStatus?.shuffle });
      else localActions.toggleShuffle();
    },
    cycleRepeat: () => {
      if (isRemote) {
        const nextRepeat: RepeatMode = { off: 'all', all: 'one', one: 'off' }[repeat] as RepeatMode;
        sendControl('repeat', { repeat: nextRepeat });
      } else {
        localActions.cycleRepeat();
      }
    },
    seek: (seconds: number) => {
      if (isRemote) sendControl('seek', { positionMs: Math.max(0, Math.round(seconds * 1000)) });
      else localActions.seek(seconds);
    },
    setVolume: (level: number) => {
      const clamped = Math.min(1, Math.max(0, level));
      if (isRemote) sendControl('volume', { volume: clamped });
      else localActions.setVolume(clamped);
    },
    toggleMute: () => {
      if (isRemote) {
        const nextVol = volume > 0 ? 0 : 1;
        sendControl('volume', { volume: nextVol });
      } else {
        localActions.toggleMute();
      }
    },
  };
}

// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Track } from '@/data/music/types';

const loadMock = vi.fn();
const playMock = vi.fn();
const pauseMock = vi.fn();
const nextMock = vi.fn().mockResolvedValue(undefined);
const previousMock = vi.fn();
const seekMock = vi.fn();
const setRepeatMock = vi.fn();
const setShuffleMock = vi.fn();
const playerActionsMock = {
  status: 'paused',
  nowPlaying: null as any,
  queue: [] as Array<{ track: Track }>,
  index: 0,
  repeat: 'off' as const,
  shuffle: false,
  autoplay: true,
  volume: 1,
  muted: false,
  togglePlay: vi.fn(),
  seek: vi.fn(),
  next: vi.fn(),
  previous: vi.fn(),
  setVolume: vi.fn(),
  setAutoplay: vi.fn(),
  jumpTo: vi.fn(),
  toggleShuffle: vi.fn(),
};

vi.mock('@/state/player', () => ({
  getPlayhead: () => ({ sec: 0, paused: true }),
  getAudio: () => null,
  connectPlayer: {
    load: (...args: unknown[]) => loadMock(...args),
    play: (...args: unknown[]) => playMock(...args),
    pause: (...args: unknown[]) => pauseMock(...args),
    next: (...args: unknown[]) => nextMock(...args),
    previous: (...args: unknown[]) => previousMock(...args),
    seek: (...args: unknown[]) => seekMock(...args),
    setRepeat: (...args: unknown[]) => setRepeatMock(...args),
    setShuffle: (...args: unknown[]) => setShuffleMock(...args),
  },
  usePlayer: {
    getState: () => playerActionsMock,
  },
}));

const {
  connectTrackToTrack,
  handleSessionMessage,
  openSocket,
  parseConnectAddress,
  remotePositionSec,
  trackToConnectTrack,
  useConnect,
} = await import('./connectManager');
const { externalBridge, CONNECT_PORT } = await import('@raaga/shared/bridge');
const { queryClient } = await import('@/lib/queryClient');
const { extensionQueryKey } = await import('@/extension/useExtension');

describe('connectManager protocol & address handling', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    loadMock.mockResolvedValue(undefined);
    useConnect.setState({
      connectedDeviceId: 'phone-1',
      activeRemoteId: 'phone-1',
      remoteStatus: null,
      remoteStatusAtMs: 0,
      remoteQueue: null,
      pairedDevices: [
        {
          id: 'phone-1',
          name: 'Galaxy',
          platform: 'android',
          form: 'phone',
          key: 'AAAA',
          pairedAt: 1,
          host: '192.168.29.29',
          port: 47232,
        },
      ],
    });
  });

  it('parses LAN IPv4, IPv6, explicit port, and bare hosts', () => {
    expect(parseConnectAddress('192.168.29.29')).toEqual({ host: '192.168.29.29', port: 47232 });
    expect(parseConnectAddress('ws://192.168.29.29:47232/connect')).toEqual({ host: '192.168.29.29', port: 47232 });
    expect(parseConnectAddress('[fe80::1]:50000')).toEqual({ host: 'fe80::1', port: 50000 });
    expect(parseConnectAddress('invalid:99999')).toBeNull();
    expect(parseConnectAddress('')).toBeNull();
  });

  it('loads full portable queue with exact position, play flag, repeat, and shuffle', () => {
    handleSessionMessage('phone-1', {
      t: 'load',
      tracks: [
        { id: 'local:/bad.mp3', title: 'Local Skip', artist: 'X' },
        { id: 'dQw4w9WgXcQ', title: 'Track One', artist: 'Artist A', durationMs: 210_000 },
        { id: 'M7lc1UVf-VE', title: 'Track Two', artist: 'Artist B', durationMs: 180_000 },
      ],
      index: 2,
      positionMs: 45_500,
      playing: false,
      repeat: 'all',
      shuffle: true,
    });

    expect(useConnect.getState().activeRemoteId).toBeNull();
    expect(loadMock).toHaveBeenCalledTimes(1);
    const [tracks, mappedIndex, startSec, playing, repeat, shuffle] = loadMock.mock.calls[0]!;
    expect(tracks).toHaveLength(2);
    expect(tracks[0].videoId).toBe('dQw4w9WgXcQ');
    expect(tracks[1].videoId).toBe('M7lc1UVf-VE');
    expect(mappedIndex).toBe(1);
    expect(startSec).toBe(45.5);
    expect(playing).toBe(false);
    expect(repeat).toBe('all');
    expect(shuffle).toBe(true);
  });

  it('dispatches repeat, shuffle, autoplay, and queue jump controls cleanly', () => {
    playerActionsMock.queue = [
      { track: connectTrackToTrack({ id: 'dQw4w9WgXcQ', title: 'A', artist: 'AA' }) },
      { track: connectTrackToTrack({ id: 'M7lc1UVf-VE', title: 'B', artist: 'BB' }) },
    ];
    playerActionsMock.index = 0;

    handleSessionMessage('phone-1', { t: 'control', action: 'repeat', repeat: 'one' });
    handleSessionMessage('phone-1', { t: 'control', action: 'shuffle', shuffle: true });
    handleSessionMessage('phone-1', { t: 'control', action: 'autoplay', autoplay: false });
    handleSessionMessage('phone-1', { t: 'control', action: 'jump', id: 'M7lc1UVf-VE', index: 1 });

    expect(setRepeatMock).toHaveBeenCalledWith('one');
    expect(setShuffleMock).toHaveBeenCalledWith(true);
    expect(playerActionsMock.setAutoplay).toHaveBeenCalledWith(false);
    expect(playerActionsMock.jumpTo).toHaveBeenCalledWith(1);
  });

  it('clears stale pairing entry on unpaired error and round-trips ConnectTrack metadata', () => {
    handleSessionMessage('phone-1', { t: 'error', code: 'unpaired' });
    expect(useConnect.getState().pairedDevices).toEqual([]);

    const original: Track = {
      videoId: 'dQw4w9WgXcQ',
      title: 'Never Gonna Give You Up',
      artists: [{ name: 'Rick Astley', id: null }],
      album: { name: 'Whenever You Need Somebody', id: null },
      durationSec: 213,
      explicit: true,
      thumbnail: 'https://img.example/rick.jpg',
      index: null,
      plays: null,
    };
    const roundTripped = connectTrackToTrack(trackToConnectTrack(original));
    expect(roundTripped.videoId).toBe(original.videoId);
    expect(roundTripped.album?.name).toBe('Whenever You Need Somebody');
    expect(roundTripped.durationSec).toBe(213);
    expect(roundTripped.explicit).toBe(true);
  });

  it('clamps extrapolated remote position to track duration', () => {
    const now = Date.now();
    expect(
      remotePositionSec(
        {
          t: 'state',
          active: true,
          playing: true,
          positionMs: 95_000,
          durationMs: 100_000,
          volume: 1,
          repeat: 'off',
          shuffle: false,
          rate: 1,
        },
        now - 20_000,
      ),
    ).toBe(100);
  });

  it('tunnels ws:// LAN Connect through externalBridge on HTTPS pages', async () => {
    const sentToPort: unknown[] = [];
    let onMsgListener: ((m: unknown) => void) | null = null;
    const portMock = {
      postMessage: vi.fn((msg: unknown) => sentToPort.push(msg)),
      onMessage: {
        addListener: (cb: (m: unknown) => void) => {
          onMsgListener = cb;
        },
      },
      onDisconnect: { addListener: vi.fn() },
      disconnect: vi.fn(),
    };
    const origChrome = (globalThis as { chrome?: unknown }).chrome;
    (globalThis as { chrome?: unknown }).chrome = {
      runtime: {
        sendMessage: vi.fn(),
        connect: vi.fn((_extId: string, info: { name: string }) => {
          expect(info.name).toBe(CONNECT_PORT);
          queueMicrotask(() => onMsgListener?.({ t: 'opened' }));
          return portMock;
        }),
      },
    };
    const prevHref = window.location.href;
    Object.defineProperty(window, 'location', {
      configurable: true,
      value: new URL('https://web.raaga.me/'),
    });

    try {
      const bridge = externalBridge('pkddffeebcmhhanjcigilehaeonkkfih')!;
      queryClient.setQueryData(extensionQueryKey, {
        bridge,
        info: { version: '0.4.7', protocol: 1, browser: 'chromium', capabilities: ['connect'] },
      });

      const conn = await openSocket('192.168.1.50', 47232);
      expect(sentToPort[0]).toEqual({ t: 'open', url: 'ws://192.168.1.50:47232/connect' });

      conn.ws.send('{"t":"hello"}');
      conn.ws.send(new Uint8Array([1, 2, 3]));
      expect(sentToPort[1]).toEqual({ t: 'send', encoding: 'text', data: '{"t":"hello"}' });
      expect(sentToPort[2]).toEqual({ t: 'send', encoding: 'base64', data: 'AQID' });

      onMsgListener?.({ t: 'message', encoding: 'text', data: '{"t":"pong"}' });
      onMsgListener?.({ t: 'message', encoding: 'base64', data: 'BAUG' });
      expect(await conn.next(500)).toEqual({ text: '{"t":"pong"}' });
      const bin = await conn.next(500);
      expect('bytes' in bin && Array.from(bin.bytes)).toEqual([4, 5, 6]);

      conn.ws.close(1000, 'done');
      expect(sentToPort[3]).toEqual({ t: 'close', code: 1000, reason: 'done' });
    } finally {
      queryClient.setQueryData(extensionQueryKey, null);
      Object.defineProperty(window, 'location', { configurable: true, value: new URL(prevHref) });
      (globalThis as { chrome?: unknown }).chrome = origChrome;
    }
  });

  it('uses idempotent play/pause and forwards next, previous, and seek commands from mobile', () => {
    playerActionsMock.status = 'buffering';
    handleSessionMessage('phone-1', { t: 'control', action: 'play' });
    expect(playMock).toHaveBeenCalledTimes(1);
    expect(playerActionsMock.togglePlay).not.toHaveBeenCalled();

    handleSessionMessage('phone-1', { t: 'control', action: 'pause' });
    expect(pauseMock).toHaveBeenCalledTimes(1);

    handleSessionMessage('phone-1', { t: 'control', action: 'seek', positionMs: 42_500 });
    expect(seekMock).toHaveBeenCalledWith(42.5);

    handleSessionMessage('phone-1', { t: 'control', action: 'next' });
    expect(nextMock).toHaveBeenCalledTimes(1);

    handleSessionMessage('phone-1', { t: 'control', action: 'previous' });
    expect(previousMock).toHaveBeenCalledTimes(1);
  });

  it('generates and claims 6-digit Cloud pair codes over wss relay cleanly', async () => {
    const sentFrames: string[] = [];
    let sockRef: {
      readyState: number;
      onopen?: () => void;
      onmessage?: (ev: { data: string }) => void;
      onclose?: () => void;
      onerror?: () => void;
      send: (d: string) => void;
      close: () => void;
    } | null = null;
    const origWs = globalThis.WebSocket;
    const prevSecure = Object.getOwnPropertyDescriptor(window, 'isSecureContext');
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    (globalThis as unknown as { WebSocket: unknown }).WebSocket = function MockWs() {
      const s = {
        readyState: 1,
        send: (d: string) => sentFrames.push(d),
        close: () => {
          s.readyState = 3;
        },
      };
      sockRef = s;
      queueMicrotask(() => s.onopen?.());
      return s;
    };

    try {
      useConnect.getState().setCloudServerUrl('https://relay.example.com');
      const stop = useConnect.getState().startCloud();
      await Promise.resolve();
      await Promise.resolve();
      expect(sentFrames.some((f) => JSON.parse(f).t === 'register')).toBe(true);

      sockRef?.onmessage?.({
        data: JSON.stringify({ t: 'registered', deviceId: useConnect.getState().deviceId, onlinePeers: [] }),
      });
      await Promise.resolve();
      expect(useConnect.getState().cloudOnline).toBe(true);

      useConnect.getState().requestCloudPairCode();
      expect(sentFrames.some((f) => JSON.parse(f).t === 'genCode')).toBe(true);

      sockRef?.onmessage?.({
        data: JSON.stringify({ t: 'pairCode', code: '482910', expiresInSec: 180 }),
      });
      await Promise.resolve();
      expect(useConnect.getState().cloudPairCode).toBe('482910');

      useConnect.getState().pairViaCloudCode('482-910');
      const claim = sentFrames.map((f) => JSON.parse(f)).find((m) => m.t === 'claimCode');
      expect(claim?.code).toBe('482910');

      useConnect.getState().pairViaCloudCode('raaga://connect?code=918273');
      const claims = sentFrames.map((f) => JSON.parse(f)).filter((m) => m.t === 'claimCode');
      expect(claims.at(-1)?.code).toBe('918273');

      stop();
    } finally {
      (globalThis as unknown as { WebSocket: unknown }).WebSocket = origWs;
      if (prevSecure) Object.defineProperty(window, 'isSecureContext', prevSecure);
    }
  });

  it('yields remote control cleanly when another controller takes over speaker', () => {
    const devId = useConnect.getState().deviceId;
    useConnect.setState({
      activeRemoteId: 'speaker-pc',
      remoteStatus: {
        t: 'state',
        active: true,
        playing: true,
        positionMs: 1000,
        durationMs: 120_000,
        volume: 1,
        repeat: 'off',
        shuffle: false,
        rate: 1,
        controlledBy: devId,
      },
    });
    handleSessionMessage('speaker-pc', {
      t: 'state',
      active: true,
      playing: true,
      positionMs: 0,
      durationMs: 90_000,
      volume: 1,
      repeat: 'off',
      shuffle: false,
      rate: 1,
      controlledBy: 'mobile-b',
    });
    expect(useConnect.getState().activeRemoteId).toBeNull();
  });
});

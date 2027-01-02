import { create } from 'zustand';
import type { DetectedExtension } from '@raaga/shared/bridge';
import { config } from '@/config';
import type { Track } from '@/data/music/types';
import { extensionQueryKey } from '@/extension/useExtension';
import { queryClient } from '@/lib/queryClient';
import { connectPlayer, getAudio, getPlayhead, usePlayer } from '@/state/player';
import {
  agree,
  CryptoChannel,
  fromBase64,
  generateKeyPair,
  nonce,
  pairingCode,
  pairingKey,
  randomId,
  sessionKeys,
  toBase64,
  transcript,
} from './crypto';
import {
  CONNECT_DEFAULT_PORT,
  CONNECT_PATH,
  CONNECT_QUEUE_AHEAD,
  CONNECT_QUEUE_BEHIND,
  CONNECT_VERSION,
  isPortableTrackId,
  parseCloudPairCodeInput,
  resolveCloudServerUrls,
  shouldYieldToController,
  type CloudPeerMeta,
  type ConnectMessage,
  type ConnectTrack,
  type ControlMessage,
  type HelloMessage,
  type IncomingPairingRequest,
  type OutgoingPairingState,
  type PairedDevice,
  type QueueMessage,
  type StateMessage,
} from './types';

/**
 * Raaga Connect on Web (LAN direct / extension tunnel + Cloud E2EE relay).
 *
 * Browsers cannot run mDNS or open listening ports, so LAN pairing dials a phone IP
 * via direct WebSocket or the Chromium extension tunnel, while Cloud (/ws/connect)
 * pairs and relays end-to-end encrypted traffic across any Raaga device worldwide
 * using 6-digit pairing codes with no extension required.
 */

const DEVICE_ID_KEY = 'raaga:connect:deviceId';
const CLOUD_SECRET_KEY = 'raaga:connect:cloudSecret';
const PAIRED_KEY = 'raaga:connect:paired';
const LAST_HOST_KEY = 'raaga:connect:lastHost';
const CLOUD_ENABLED_KEY = 'raaga:connect:cloudEnabled';
const CLOUD_SERVER_KEY = 'raaga:connect:cloudServer';

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

function storageGet(key: string): string | null {
  try {
    return typeof localStorage !== 'undefined' ? localStorage.getItem(key) : null;
  } catch {
    return null;
  }
}

function storageSet(key: string, value: string): void {
  try {
    if (typeof localStorage !== 'undefined') localStorage.setItem(key, value);
  } catch {
    // Ignore storage quota or private browsing errors cleanly.
  }
}

function getOrCreateDeviceId(): string {
  let id = storageGet(DEVICE_ID_KEY);
  if (!id) {
    id = typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function' ? randomId() : `web-${Date.now().toString(36)}`;
    storageSet(DEVICE_ID_KEY, id);
  }
  return id;
}

function getOrCreateCloudSecret(): string {
  let sec = storageGet(CLOUD_SECRET_KEY);
  if (!sec || sec.length < 16) {
    sec =
      typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function'
        ? randomId() + randomId()
        : `sec-${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`;
    storageSet(CLOUD_SECRET_KEY, sec);
  }
  return sec;
}

function loadPaired(): PairedDevice[] {
  try {
    const raw = storageGet(PAIRED_KEY);
    return raw ? (JSON.parse(raw) as PairedDevice[]) : [];
  } catch {
    return [];
  }
}

function savePaired(list: PairedDevice[]) {
  storageSet(PAIRED_KEY, JSON.stringify(list));
}

export function parseConnectAddress(input: string): { host: string; port: number } | null {
  const trimmed = input.trim().replace(/^wss?:\/\//i, '').replace(/\/.*$/, '');
  if (!trimmed) return null;
  if (trimmed.startsWith('[')) {
    const close = trimmed.indexOf(']');
    if (close <= 1) return null;
    const host = trimmed.slice(1, close).trim();
    const rest = trimmed.slice(close + 1);
    if (!rest) return { host, port: CONNECT_DEFAULT_PORT };
    if (!rest.startsWith(':')) return null;
    const port = Number(rest.slice(1));
    return host && Number.isInteger(port) && port > 0 && port <= 65535 ? { host, port } : null;
  }
  const lastColon = trimmed.lastIndexOf(':');
  if (lastColon > 0 && trimmed.indexOf(':') === lastColon) {
    const host = trimmed.slice(0, lastColon).trim();
    const port = Number(trimmed.slice(lastColon + 1));
    if (!host || !Number.isInteger(port) || port <= 0 || port > 65535) return null;
    return { host, port };
  }
  if (trimmed.includes(':')) return { host: trimmed, port: CONNECT_DEFAULT_PORT };
  return { host: trimmed, port: CONNECT_DEFAULT_PORT };
}

export function connectTrackToTrack(t: ConnectTrack): Track {
  return {
    videoId: t.id,
    title: t.title,
    artists: t.artist
      ? t.artist
          .split(', ')
          .map((s) => s.trim())
          .filter(Boolean)
          .map((name) => ({ name, id: t.artistId ?? null }))
      : [],
    album: t.album ? { name: t.album, id: t.albumId ?? null } : null,
    durationSec: t.durationMs && t.durationMs > 0 ? t.durationMs / 1000 : null,
    explicit: Boolean(t.explicit),
    thumbnail: t.thumbnail ?? null,
    index: null,
    plays: null,
  };
}

export function trackToConnectTrack(track: Track, fallbackDurationSec?: number): ConnectTrack {
  const sec = track.durationSec ?? fallbackDurationSec ?? 0;
  return {
    id: track.videoId,
    title: track.title,
    artist: track.artists?.map((a) => a.name).join(', ') ?? '',
    album: track.album?.name ?? undefined,
    albumId: track.album?.id ?? undefined,
    durationMs: sec > 0 ? Math.round(sec * 1000) : undefined,
    thumbnail: track.thumbnail ?? undefined,
    explicit: track.explicit || undefined,
  };
}

export function remotePositionSec(status: StateMessage | null, statusAtMs: number): number {
  if (!status) return 0;
  if (!status.playing || status.buffering || statusAtMs <= 0) {
    return Math.max(0, status.positionMs / 1000);
  }
  const elapsed = Math.max(0, Date.now() - statusAtMs) * (status.rate || 1);
  const posMs = status.positionMs + elapsed;
  const clampedMs = status.durationMs > 0 ? Math.min(posMs, status.durationMs) : posMs;
  return Math.max(0, clampedMs / 1000);
}

const CONNECT_WS_OPEN = 1;

export interface ConnectSocket {
  readonly readyState: number;
  send(data: string | Uint8Array<ArrayBuffer>): void;
  close(code?: number, reason?: string): void;
}

interface ActiveLink {
  deviceId: string;
  viaCloud: boolean;
  channel: CryptoChannel;
  send: (msg: ConnectMessage) => Promise<boolean>;
  close: () => void;
}

interface CloudRelaySession {
  peerId: string;
  channel: CryptoChannel;
  sendQueue: Promise<boolean>;
}

interface PendingCloudResume {
  peer: CloudPeerMeta;
  isInitiator: boolean;
  clientNonce: Uint8Array;
  startedAtMs: number;
  channel?: CryptoChannel;
  peerHello?: HelloMessage;
}

interface PendingCloudPair {
  pairId: string;
  peer: CloudPeerMeta;
  isClaimant: boolean;
  keyPair: { privateKey: CryptoKey; pub: Uint8Array };
  ownNonce: Uint8Array;
  peerNonce?: Uint8Array;
  peerHello?: HelloMessage;
  shared?: Uint8Array;
  script?: Uint8Array;
  channel?: CryptoChannel;
}

const CONNECT_DRIFT_MS = 250;

let activeLink: ActiveLink | null = null;
let cloudWs: WebSocket | null = null;
let cloudRunning = false;
let cloudRetryTimer: ReturnType<typeof setTimeout> | null = null;
let cloudPingTimer: ReturnType<typeof setInterval> | null = null;
let cloudCodeExpiryTimer: ReturnType<typeof setTimeout> | null = null;
let cloudBackoffMs = 1500;
let cloudRegistered = false;
let pendingCloudCodeRequest = false;
let activeCloudPairId: string | null = null;
let incomingDecision: ((accept: boolean) => void) | null = null;
const cloudSessions = new Map<string, CloudRelaySession>();
const cloudOnlineMeta = new Map<string, CloudPeerMeta>();
const pendingCloudResumes = new Map<string, PendingCloudResume>();
const pendingCloudPairs = new Map<string, PendingCloudPair>();
let publishTimer: ReturnType<typeof setInterval> | null = null;
let unsubAudioEvents: (() => void) | null = null;
let unsubPlayerStore: (() => void) | null = null;
let lastSentAt = 0;
let lastSentSnapshot: {
  key: string;
  durationMs: number;
  positionMs: number;
  playing: boolean;
  buffering: boolean;
  rate: number;
} | null = null;
let lastSentQueueKey = '';
let lastQueueWindowStart = 0;
let pendingSeekTargetMs: number | null = null;
let pendingSeekUntilMs = 0;
let pendingCancel: (() => void) | null = null;
let servingForPeerId: string | null = null;
let pendingLoadTrackIds = new Set<string>();
let pendingLoadUntilMs = 0;
let cloudServerIndex = 0;
let cloudOnlineListenerAdded = false;

interface ConnectState {
  deviceId: string;
  deviceName: string;
  lastHost: string;
  isHttpsBlocked: boolean;
  isInsecureOrigin: boolean;
  pairedDevices: PairedDevice[];
  connectedDeviceId: string | null;
  connectedViaCloud: boolean;
  cloudEnabled: boolean;
  cloudServerUrl: string;
  cloudOnline: boolean;
  cloudOnlinePeers: CloudPeerMeta[];
  cloudPairCode: string | null;
  incomingPairing: IncomingPairingRequest | null;
  activeRemoteId: string | null;
  remoteStatus: StateMessage | null;
  remoteStatusAtMs: number;
  remoteQueue: QueueMessage | null;
  pairing: OutgoingPairingState;

  startCloud: () => () => void;
  setCloudEnabled: (on: boolean) => void;
  setCloudServerUrl: (url: string) => void;
  requestCloudPairCode: () => void;
  dismissCloudPairCode: () => void;
  pairViaCloudCode: (code: string) => void;
  acceptIncomingPairing: () => void;
  declineIncomingPairing: () => void;
  connectToAddress: (address: string) => Promise<void>;
  connectToPaired: (device: PairedDevice) => Promise<void>;
  connectCloudPeer: (peerId: string) => void;
  disconnect: () => void;
  cancelPairing: () => void;
  forgetDevice: (id: string) => void;
  attachRemote: () => void;
  transferToRemote: () => Promise<void>;
  loadTracksOnRemote: (tracks: Track[], startIndex: number, positionMs?: number) => Promise<void>;
  takeBack: () => void;
  sendControl: (action: ControlMessage['action'], extra?: Partial<Omit<ControlMessage, 't' | 'action'>>) => void;
}

function startPublishing() {
  stopPublishing();
  lastSentSnapshot = null;
  lastSentQueueKey = '';
  lastSentAt = 0;
  publishTimer = setInterval(() => {
    void publishLocalState(false);
  }, 250);
  unsubAudioEvents =
    connectPlayer.subscribe?.((event) => {
      if (event === 'seeked') {
        pendingSeekTargetMs = null;
        pendingSeekUntilMs = 0;
        void publishLocalState(true);
        return;
      }
      if (!getAudio?.()?.seeking) {
        pendingSeekTargetMs = null;
      }
      void publishLocalState(true);
    }) ?? null;
  let lastPlayerSig = '';
  unsubPlayerStore =
    (usePlayer as { subscribe?: (fn: (s: ReturnType<typeof usePlayer.getState>) => void) => () => void }).subscribe?.(
      (s) => {
        const sig = `${s.nowPlaying?.videoId ?? ''}|${s.status}|${s.index}|${s.queue.length}|${s.repeat}|${s.shuffle}`;
        if (sig !== lastPlayerSig) {
          lastPlayerSig = sig;
          void publishLocalState(false);
        }
      },
    ) ?? null;
}

function stopPublishing() {
  if (publishTimer) {
    clearInterval(publishTimer);
    publishTimer = null;
  }
  unsubAudioEvents?.();
  unsubAudioEvents = null;
  unsubPlayerStore?.();
  unsubPlayerStore = null;
  pendingSeekTargetMs = null;
  pendingSeekUntilMs = 0;
}

async function publishLocalState(force = false) {
  if (!activeLink) return;
  const { activeRemoteId } = useConnect.getState();
  const remoteActive = Boolean(activeRemoteId);
  const player = usePlayer.getState();
  const np = player.nowPlaying;
  const playhead = getPlayhead();
  const audio = getAudio?.() ?? null;
  const effectiveVolume = player.muted ? 0 : player.volume;
  const now = Date.now();

  let positionMs = Math.max(0, Math.round((playhead?.sec ?? 0) * 1000));
  if (pendingSeekTargetMs !== null) {
    if (now < pendingSeekUntilMs && (audio?.seeking || Math.abs(positionMs - pendingSeekTargetMs) > 1500)) {
      positionMs = pendingSeekTargetMs;
    } else {
      pendingSeekTargetMs = null;
      pendingSeekUntilMs = 0;
    }
  }

  const audioDurationSec = audio && Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : 0;
  const durationSec = np && np.durationSec > 0 ? np.durationSec : audioDurationSec;
  const durationMs = np && durationSec > 0 ? Math.round(durationSec * 1000) : 0;
  const queueEntry = player.index >= 0 ? player.queue[player.index] : undefined;
  const albumName =
    queueEntry?.track.videoId === np?.videoId ? queueEntry?.track.album?.name ?? undefined : undefined;

  if (!remoteActive && pendingLoadTrackIds.size > 0) {
    if (np && pendingLoadTrackIds.has(np.videoId)) {
      pendingLoadTrackIds.clear();
      pendingLoadUntilMs = 0;
    } else if (now < pendingLoadUntilMs) {
      return;
    } else {
      pendingLoadTrackIds.clear();
      pendingLoadUntilMs = 0;
    }
  }

  const state: StateMessage = {
    t: 'state',
    active: !remoteActive && Boolean(np),
    playing: !remoteActive && player.status === 'playing',
    buffering: !remoteActive && (player.status === 'buffering' || player.status === 'loading'),
    ended: false,
    track: np
      ? {
          id: np.videoId,
          title: np.title,
          artist: np.artist,
          album: albumName,
          thumbnail: np.artworkUrl ?? undefined,
          durationMs: durationMs > 0 ? durationMs : undefined,
        }
      : undefined,
    positionMs,
    durationMs,
    volume: effectiveVolume,
    repeat: player.repeat,
    shuffle: player.shuffle,
    rate: 1,
    controlledBy: remoteActive ? undefined : servingForPeerId ?? undefined,
  };
  const key = JSON.stringify({ ...state, positionMs: 0, durationMs: 0 });
  const expectedPos =
    lastSentSnapshot && lastSentSnapshot.playing && !lastSentSnapshot.buffering
      ? lastSentSnapshot.positionMs + Math.max(0, now - lastSentAt) * lastSentSnapshot.rate
      : lastSentSnapshot?.positionMs ?? 0;
  const drifted = !lastSentSnapshot || Math.abs(expectedPos - state.positionMs) > CONNECT_DRIFT_MS;
  if (
    force ||
    !lastSentSnapshot ||
    key !== lastSentSnapshot.key ||
    state.durationMs !== lastSentSnapshot.durationMs ||
    drifted ||
    now - lastSentAt > 15_000
  ) {
    lastSentSnapshot = {
      key,
      durationMs: state.durationMs,
      positionMs: state.positionMs,
      playing: state.playing,
      buffering: Boolean(state.buffering),
      rate: state.rate,
    };
    lastSentAt = now;
    await activeLink.send(state);
  }

  if (remoteActive) return;

  if (player.index < 0 || !player.queue.length) {
    if (lastSentQueueKey !== 'empty') {
      lastSentQueueKey = 'empty';
      lastQueueWindowStart = 0;
      await activeLink.send({ t: 'queue', tracks: [], index: 0 });
    }
    return;
  }

  const start = Math.max(0, player.index - CONNECT_QUEUE_BEHIND);
  const end = Math.min(player.queue.length - 1, player.index + CONNECT_QUEUE_AHEAD);
  const tracks: ConnectTrack[] = [];
  let mappedIndex = 0;
  for (let i = start; i <= end; i++) {
    const entry = player.queue[i];
    if (!entry || !isPortableTrackId(entry.track.videoId)) continue;
    if (i === player.index) mappedIndex = tracks.length;
    tracks.push(trackToConnectTrack(entry.track, i === player.index ? durationSec || np?.durationSec : undefined));
  }
  const qKey = `${tracks.map((t) => t.id).join(',')}@${mappedIndex}`;
  if (force || qKey !== lastSentQueueKey) {
    lastSentQueueKey = qKey;
    lastQueueWindowStart = start;
    await activeLink.send({ t: 'queue', tracks, index: mappedIndex });
  }
}

export function handleSessionMessage(fromId: string, msg: ConnectMessage) {
  switch (msg.t) {
    case 'state': {
      const ownId = useConnect.getState().deviceId;
      if (useConnect.getState().activeRemoteId === fromId && shouldYieldToController(msg.controlledBy, ownId)) {
        useConnect.setState({
          activeRemoteId: null,
          remoteStatus: msg,
          remoteStatusAtMs: Date.now(),
          remoteQueue: null,
        });
        return;
      }
      useConnect.setState({ remoteStatus: msg, remoteStatusAtMs: Date.now() });
      break;
    }
    case 'queue':
      useConnect.setState({ remoteQueue: msg });
      break;
    case 'ping':
      void activeLink?.send({ t: 'pong', at: msg.at });
      break;
    case 'load': {
      const portable: Track[] = [];
      let mappedIndex = -1;
      msg.tracks.forEach((t, idx) => {
        if (!isPortableTrackId(t.id)) return;
        if (idx === msg.index) mappedIndex = portable.length;
        portable.push(connectTrackToTrack(t));
      });
      if (!portable.length || mappedIndex < 0) {
        void activeLink?.send({ t: 'error', code: 'unplayable' });
        return;
      }
      servingForPeerId = fromId;
      pendingLoadTrackIds = new Set(portable.map((t) => t.videoId));
      pendingLoadUntilMs = Date.now() + 2000;
      useConnect.setState({ activeRemoteId: null });
      void connectPlayer
        .load(
          portable,
          mappedIndex,
          Math.max(0, msg.positionMs) / 1000,
          msg.playing !== false,
          msg.repeat,
          msg.shuffle,
        )
        .finally(() => void publishLocalState(true));
      break;
    }
    case 'release':
      if (useConnect.getState().activeRemoteId === fromId) {
        useConnect.setState({ activeRemoteId: null, remoteStatus: null, remoteStatusAtMs: 0, remoteQueue: null });
      } else if (servingForPeerId === fromId || !servingForPeerId) {
        servingForPeerId = null;
        connectPlayer.pause ? connectPlayer.pause() : (usePlayer.getState().status === 'playing' && usePlayer.getState().togglePlay());
        void publishLocalState(true);
      }
      break;
    case 'control': {
      const player = usePlayer.getState();
      switch (msg.action) {
        case 'play':
          if (connectPlayer.play) connectPlayer.play();
          else if (player.status !== 'playing') player.togglePlay();
          break;
        case 'pause':
        case 'stop':
          if (connectPlayer.pause) connectPlayer.pause();
          else if (player.status === 'playing' || player.status === 'buffering') player.togglePlay();
          break;
        case 'seek':
          if (typeof msg.positionMs === 'number') {
            pendingSeekTargetMs = Math.max(0, Math.round(msg.positionMs));
            pendingSeekUntilMs = Date.now() + 900;
            if (connectPlayer.seek) connectPlayer.seek(pendingSeekTargetMs / 1000);
            else player.seek(pendingSeekTargetMs / 1000);
            void publishLocalState(true);
            setTimeout(() => void publishLocalState(true), 250);
          }
          return;
        case 'next':
          void (connectPlayer.next ? connectPlayer.next() : Promise.resolve(player.next())).finally(() =>
            void publishLocalState(true),
          );
          setTimeout(() => void publishLocalState(true), 80);
          return;
        case 'previous':
          if (connectPlayer.previous) connectPlayer.previous();
          else player.previous();
          break;
        case 'volume':
          if (typeof msg.volume === 'number') player.setVolume(msg.volume);
          break;
        case 'repeat':
          if (msg.repeat) connectPlayer.setRepeat(msg.repeat);
          break;
        case 'shuffle':
          if (typeof msg.shuffle === 'boolean') connectPlayer.setShuffle(msg.shuffle);
          break;
        case 'autoplay':
          if (typeof msg.autoplay === 'boolean') player.setAutoplay(msg.autoplay);
          break;
        case 'jump': {
          const byId = msg.id ? player.queue.findIndex((e) => e.track.videoId === msg.id) : -1;
          const byIdx =
            typeof msg.index === 'number'
              ? (lastQueueWindowStart || Math.max(0, player.index - CONNECT_QUEUE_BEHIND)) + msg.index
              : -1;
          const targetIdx = byId >= 0 ? byId : byIdx;
          if (targetIdx >= 0 && targetIdx < player.queue.length) {
            player.jumpTo(targetIdx);
          }
          break;
        }
      }
      setTimeout(() => void publishLocalState(true), 80);
      break;
    }
    case 'error':
      if (msg.code === 'unpaired') {
        if (activeLink?.deviceId === fromId) {
          activeLink.close();
          activeLink = null;
          stopPublishing();
          useConnect.setState({
            connectedDeviceId: null,
            connectedViaCloud: false,
            activeRemoteId: null,
            remoteStatus: null,
            remoteStatusAtMs: 0,
            remoteQueue: null,
          });
        }
        cloudSessions.delete(fromId);
        const cleaned = useConnect.getState().pairedDevices.filter((p) => p.id !== fromId);
        savePaired(cleaned);
        useConnect.setState({ pairedDevices: cleaned });
        sendCloudWatch();
      }
      break;
  }
}

type IncomingFrame = { text: string } | { bytes: Uint8Array } | { closed: true; reason: string };

function wrapSocket(
  createRaw: () => { ws: ConnectSocket; wire: (h: SocketHandlers) => void },
  failureMessage: string,
): Promise<{
  ws: ConnectSocket;
  next: (timeoutMs: number) => Promise<IncomingFrame>;
  drain: (cb: (frame: IncomingFrame) => void) => void;
}> {
  return new Promise((resolve, reject) => {
    let raw: { ws: ConnectSocket; wire: (h: SocketHandlers) => void };
    try {
      raw = createRaw();
    } catch (err) {
      reject(err);
      return;
    }

    const queue: IncomingFrame[] = [];
    let waiter: ((f: IncomingFrame) => void) | null = null;
    let closed = false;
    let opened = false;

    const push = (f: IncomingFrame) => {
      if (waiter) {
        const w = waiter;
        waiter = null;
        w(f);
      } else {
        queue.push(f);
      }
    };

    const connectTimer = setTimeout(() => {
      if (!opened) {
        raw.ws.close();
        reject(new Error('Connection timed out'));
      }
    }, 4000);

    raw.wire({
      onOpen: () => {
        opened = true;
        clearTimeout(connectTimer);
        resolve({
          ws: raw.ws,
          next: (timeoutMs) => {
            const queued = queue.shift();
            if (queued) return Promise.resolve(queued);
            return new Promise((res, rej) => {
              const t = setTimeout(() => {
                waiter = null;
                rej(new Error('Timed out waiting for response'));
              }, timeoutMs);
              waiter = (item) => {
                clearTimeout(t);
                res(item);
              };
            });
          },
          drain: (cb) => {
            for (const item of queue.splice(0)) cb(item);
            waiter = (item) => {
              cb(item);
              if (!('closed' in item) && !closed) {
                waiter = cb;
              }
            };
          },
        });
      },
      onMessage: (data) => {
        if (typeof data === 'string') push({ text: data });
        else if (data instanceof ArrayBuffer) push({ bytes: new Uint8Array(data) });
      },
      onError: (reason) => {
        clearTimeout(connectTimer);
        if (!closed) {
          closed = true;
          push({ closed: true, reason: reason || 'error' });
        }
        if (!opened) {
          reject(new Error(reason || failureMessage));
        }
      },
      onClose: (code, reason) => {
        if (!closed) {
          closed = true;
          push({ closed: true, reason: reason || String(code) });
        }
      },
    });
  });
}

interface SocketHandlers {
  onOpen: () => void;
  onMessage: (data: string | ArrayBuffer) => void;
  onError: (reason?: string) => void;
  onClose: (code: number, reason: string) => void;
}

async function resolveConnectExtension(): Promise<DetectedExtension | null> {
  const existing = queryClient.getQueryData<DetectedExtension | null>(extensionQueryKey);
  if (existing?.bridge) return existing;
  try {
    const { detectExtension } = await import('@raaga/shared/bridge');
    return await detectExtension({ chromiumExtensionId: config.chromiumExtensionId, timeoutMs: 1500 });
  } catch {
    return null;
  }
}

export async function openSocket(host: string, port: number): Promise<{
  ws: ConnectSocket;
  next: (timeoutMs: number) => Promise<IncomingFrame>;
  drain: (cb: (frame: IncomingFrame) => void) => void;
}> {
  const formattedHost = host.includes(':') && !host.startsWith('[') ? `[${host}]` : host;
  const url = `ws://${formattedHost}:${port}${CONNECT_PATH}`;
  const isHttps = typeof window !== 'undefined' && window.location.protocol === 'https:';

  if (isHttps) {
    const ext = await resolveConnectExtension();
    const openBridgeSocket = ext?.bridge?.openSocket;
    if (!openBridgeSocket || !ext.info.capabilities.includes('connect')) {
      throw new Error(
        'HTTPS blocks plain ws:// LAN connections. Install or update the Raaga Chrome Extension to connect from HTTPS, or run Web on http://localhost.',
      );
    }
    return wrapSocket(
      () => {
        const sock = openBridgeSocket(url);
        if (!sock) throw new Error('The Raaga extension could not open a WebSocket tunnel.');
        return {
          ws: sock,
          wire: (h) => {
            sock.onopen = () => h.onOpen();
            sock.onmessage = (data) => h.onMessage(data);
            sock.onerror = (reason) => h.onError(reason);
            sock.onclose = (code, reason) => h.onClose(code, reason);
          },
        };
      },
      `Extension WebSocket tunnel failed (check IP and port ${port})`,
    );
  }

  return wrapSocket(
    () => {
      const ws = new WebSocket(url);
      ws.binaryType = 'arraybuffer';
      return {
        ws,
        wire: (h) => {
          ws.onopen = () => h.onOpen();
          ws.onmessage = (e) => h.onMessage(e.data);
          ws.onerror = () => h.onError();
          ws.onclose = (e) => h.onClose(e.code, e.reason);
        },
      };
    },
    `WebSocket connection failed (check IP, port ${port}, or HTTPS mixed-content block)`,
  );
}

function attachLink(deviceId: string, ws: ConnectSocket, channel: CryptoChannel, drain: (cb: (f: IncomingFrame) => void) => void) {
  activeLink?.close();
  let sendQueue: Promise<boolean> = Promise.resolve(true);
  const link: ActiveLink = {
    deviceId,
    viaCloud: false,
    channel,
    send: (msg) => {
      const next = sendQueue.then(async () => {
        if (ws.readyState !== CONNECT_WS_OPEN) return false;
        try {
          const plain = textEncoder.encode(JSON.stringify(msg));
          const sealed = await channel.seal(plain);
          if (ws.readyState !== CONNECT_WS_OPEN) return false;
          ws.send(sealed);
          return true;
        } catch {
          return false;
        }
      });
      sendQueue = next.catch(() => false);
      return next;
    },
    close: () => {
      try {
        ws.close(1000, 'bye');
      } catch {}
    },
  };
  activeLink = link;
  useConnect.setState({ connectedDeviceId: deviceId, connectedViaCloud: false });
  startPublishing();
  void link.send({ t: 'addonsRequest' });
  void publishLocalState(true);

  drain((item) => {
    if ('closed' in item) {
      if (activeLink === link) {
        const fallback = cloudSessions.get(deviceId);
        if (fallback) {
          attachCloudActiveLink(fallback);
          return;
        }
        activeLink = null;
        stopPublishing();
        useConnect.setState({
          connectedDeviceId: null,
          connectedViaCloud: false,
          activeRemoteId: null,
          remoteStatus: null,
          remoteStatusAtMs: 0,
          remoteQueue: null,
        });
      }
      return;
    }
    if ('text' in item) {
      try {
        const msg = JSON.parse(item.text) as ConnectMessage;
        if (msg.t === 'error') handleSessionMessage(deviceId, msg);
      } catch {}
      return;
    }
    void channel.open(item.bytes).then((plain) => {
      if (!plain) return;
      try {
        const msg = JSON.parse(textDecoder.decode(plain)) as ConnectMessage;
        handleSessionMessage(deviceId, msg);
      } catch {}
    });
  });
}

function sendCloudEnvelope(env: Record<string, unknown>): boolean {
  if (!cloudWs || cloudWs.readyState !== CONNECT_WS_OPEN) return false;
  try {
    cloudWs.send(JSON.stringify(env));
    return true;
  } catch {
    return false;
  }
}

function sendCloudSealed(session: CloudRelaySession, msg: ConnectMessage, pairId?: string): Promise<boolean> {
  const next = session.sendQueue.then(async () => {
    if (!cloudWs || cloudWs.readyState !== CONNECT_WS_OPEN) return false;
    try {
      const plain = textEncoder.encode(JSON.stringify(msg));
      const sealed = await session.channel.seal(plain);
      return sendCloudEnvelope({
        t: 'relay',
        to: session.peerId,
        ...(pairId ? { pairId } : {}),
        kind: 'bin',
        data: toBase64(sealed),
      });
    } catch {
      return false;
    }
  });
  session.sendQueue = next.catch(() => false);
  return next;
}

function attachCloudActiveLink(session: CloudRelaySession) {
  if (activeLink && !activeLink.viaCloud && activeLink.deviceId === session.peerId) {
    return;
  }
  const link: ActiveLink = {
    deviceId: session.peerId,
    viaCloud: true,
    channel: session.channel,
    send: (msg) => sendCloudSealed(session, msg),
    close: () => {
      // Closing active view stops using it cleanly without tearing down relay socket.
    },
  };
  activeLink = link;
  useConnect.setState({ connectedDeviceId: session.peerId, connectedViaCloud: true });
  startPublishing();
  void link.send({ t: 'addonsRequest' });
  void link.send({ t: 'control', action: 'sync' as unknown as ControlMessage['action'] });
  void publishLocalState(true);
}

let customCloudServerUrl: string | null = storageGet(CLOUD_SERVER_KEY)?.trim() || null;

function cloudServerCandidates(): string[] {
  return resolveCloudServerUrls(customCloudServerUrl || config.connectServerUrl, 'https://raaga.astrionix.online');
}

function cloudWsUrl(): string {
  const list = cloudServerCandidates();
  const base = list[Math.min(cloudServerIndex, Math.max(0, list.length - 1))] ?? 'https://raaga.astrionix.online';
  const wsBase = base.startsWith('https://')
    ? `wss://${base.slice(8)}`
    : base.startsWith('http://')
      ? `ws://${base.slice(7)}`
      : base.startsWith('wss://') || base.startsWith('ws://')
        ? base
        : `wss://${base}`;
  return wsBase.endsWith('/ws/connect') ? wsBase : `${wsBase}/ws/connect`;
}

function sendCloudWatch() {
  if (!cloudRegistered) return;
  const peers = useConnect.getState().pairedDevices.map((d) => d.id);
  sendCloudEnvelope({ t: 'watch', peers });
}

async function initiateCloudResume(peer: CloudPeerMeta) {
  const state = useConnect.getState();
  const paired = state.pairedDevices.find((p) => p.id === peer.id);
  if (!paired) return;
  const clientNonce = nonce();
  pendingCloudResumes.set(peer.id, {
    peer,
    isInitiator: true,
    clientNonce,
    startedAtMs: Date.now(),
  });
  const hello: HelloMessage = {
    t: 'hello',
    v: CONNECT_VERSION,
    id: state.deviceId,
    name: state.deviceName,
    platform: 'web',
    form: 'browser',
    nonce: toBase64(clientNonce),
  };
  sendCloudEnvelope({ t: 'relay', to: peer.id, kind: 'text', data: JSON.stringify(hello) });
}

function syncCloudOnlinePeers(list: CloudPeerMeta[]) {
  const onlineIds = new Set(list.map((p) => p.id));
  for (const id of [...cloudOnlineMeta.keys()]) {
    if (!onlineIds.has(id)) {
      cloudOnlineMeta.delete(id);
      pendingCloudResumes.delete(id);
      cloudSessions.delete(id);
      if (activeLink?.viaCloud && activeLink.deviceId === id) {
        activeLink = null;
        stopPublishing();
        useConnect.setState({
          connectedDeviceId: null,
          connectedViaCloud: false,
          activeRemoteId: null,
          remoteStatus: null,
          remoteStatusAtMs: 0,
          remoteQueue: null,
        });
      }
    }
  }
  const ownId = useConnect.getState().deviceId;
  for (const meta of list) {
    cloudOnlineMeta.set(meta.id, meta);
    if (!cloudSessions.has(meta.id) && ownId < meta.id) {
      void initiateCloudResume(meta);
    }
  }
  useConnect.setState({ cloudOnlinePeers: [...cloudOnlineMeta.values()] });
}

async function handleCloudResumeText(fromId: string, msg: ConnectMessage) {
  const state = useConnect.getState();
  if (msg.t === 'error' && msg.code === 'unpaired') {
    pendingCloudResumes.delete(fromId);
    cloudSessions.delete(fromId);
    const cleaned = state.pairedDevices.filter((p) => p.id !== fromId);
    savePaired(cleaned);
    useConnect.setState({ pairedDevices: cleaned });
    sendCloudWatch();
    return;
  }
  if (msg.t !== 'hello' || msg.v !== CONNECT_VERSION) return;
  const incomingNonce = fromBase64(msg.nonce);
  const existing = state.pairedDevices.find((p) => p.id === fromId);
  const pending = pendingCloudResumes.get(fromId);

  if (pending && pending.isInitiator && typeof msg.known === 'boolean') {
    if (!msg.known || !existing) {
      pendingCloudResumes.delete(fromId);
      const cleaned = state.pairedDevices.filter((p) => p.id !== fromId);
      savePaired(cleaned);
      useConnect.setState({ pairedDevices: cleaned });
      sendCloudWatch();
      return;
    }
    const keyBytes = fromBase64(existing.key);
    const [c2s, s2c] = await sessionKeys(keyBytes, pending.clientNonce, incomingNonce);
    const ch = await CryptoChannel.create(c2s, s2c);
    pending.channel = ch;
    pending.peerHello = msg;
    const readyBytes = textEncoder.encode(JSON.stringify({ t: 'ready', name: state.deviceName }));
    const sealed = await ch.seal(readyBytes);
    sendCloudEnvelope({ t: 'relay', to: fromId, kind: 'bin', data: toBase64(sealed) });
    return;
  }

  if (!existing) {
    const reply: HelloMessage = {
      t: 'hello',
      v: CONNECT_VERSION,
      id: state.deviceId,
      name: state.deviceName,
      platform: 'web',
      form: 'browser',
      nonce: toBase64(nonce()),
      known: false,
    };
    sendCloudEnvelope({ t: 'relay', to: fromId, kind: 'text', data: JSON.stringify(reply) });
    return;
  }

  const sNonce = nonce();
  const keyBytes = fromBase64(existing.key);
  const [c2s, s2c] = await sessionKeys(keyBytes, incomingNonce, sNonce);
  const ch = await CryptoChannel.create(s2c, c2s);
  const meta = cloudOnlineMeta.get(fromId) ?? { id: msg.id, name: msg.name, platform: msg.platform, form: msg.form };
  cloudSessions.delete(fromId);
  pendingCloudResumes.set(fromId, {
    peer: meta,
    isInitiator: false,
    clientNonce: incomingNonce,
    startedAtMs: Date.now(),
    channel: ch,
    peerHello: msg,
  });
  const reply: HelloMessage = {
    t: 'hello',
    v: CONNECT_VERSION,
    id: state.deviceId,
    name: state.deviceName,
    platform: 'web',
    form: 'browser',
    nonce: toBase64(sNonce),
    known: true,
  };
  sendCloudEnvelope({ t: 'relay', to: fromId, kind: 'text', data: JSON.stringify(reply) });
}

async function handleCloudPairingText(pp: PendingCloudPair, msg: ConnectMessage) {
  const state = useConnect.getState();
  if (msg.t === 'error') {
    pendingCloudPairs.delete(pp.pairId);
    if (incomingDecision) {
      incomingDecision(false);
      incomingDecision = null;
    }
    if (pp.isClaimant && activeCloudPairId === pp.pairId) {
      activeCloudPairId = null;
      useConnect.setState({
        pairing: {
          status: msg.code === 'declined' ? 'declined' : 'failed',
          host: 'cloud',
          port: 0,
          name: pp.peer.name,
          message: msg.message,
        },
      });
    }
    return;
  }
  if (msg.t === 'hello') {
    if (msg.v !== CONNECT_VERSION) return;
    pp.peerNonce = fromBase64(msg.nonce);
    pp.peerHello = msg;
    if (pp.isClaimant) {
      sendCloudEnvelope({
        t: 'relay',
        to: pp.peer.id,
        pairId: pp.pairId,
        kind: 'text',
        data: JSON.stringify({ t: 'pair', pub: toBase64(pp.keyPair.pub) }),
      });
    } else {
      const reply: HelloMessage = {
        t: 'hello',
        v: CONNECT_VERSION,
        id: state.deviceId,
        name: state.deviceName,
        platform: 'web',
        form: 'browser',
        nonce: toBase64(pp.ownNonce),
        known: false,
      };
      sendCloudEnvelope({ t: 'relay', to: pp.peer.id, pairId: pp.pairId, kind: 'text', data: JSON.stringify(reply) });
    }
    return;
  }
  if (msg.t === 'pair') {
    const peerPub = fromBase64(msg.pub);
    const cNonce = pp.isClaimant ? pp.ownNonce : pp.peerNonce;
    const sNonce = pp.isClaimant ? pp.peerNonce : pp.ownNonce;
    if (!cNonce || !sNonce) return;
    const clientId = pp.isClaimant ? state.deviceId : pp.peer.id;
    const serverId = pp.isClaimant ? pp.peer.id : state.deviceId;
    const clientPub = pp.isClaimant ? pp.keyPair.pub : peerPub;
    const serverPub = pp.isClaimant ? peerPub : pp.keyPair.pub;

    const shared = await agree(pp.keyPair.privateKey, peerPub);
    const script = await transcript(clientId, serverId, cNonce, sNonce, clientPub, serverPub);
    const sas = await pairingCode(shared, script);
    const keyBytes = await pairingKey(shared, script);
    const [c2s, s2c] = await sessionKeys(keyBytes, cNonce, sNonce);
    pp.shared = shared;
    pp.script = script;

    if (pp.isClaimant) {
      pp.channel = await CryptoChannel.create(c2s, s2c);
      useConnect.setState({
        pairing: { status: 'waiting', host: 'cloud', port: 0, name: pp.peer.name, code: sas },
      });
    } else {
      pp.channel = await CryptoChannel.create(s2c, c2s);
      sendCloudEnvelope({
        t: 'relay',
        to: pp.peer.id,
        pairId: pp.pairId,
        kind: 'text',
        data: JSON.stringify({ t: 'pair', pub: toBase64(pp.keyPair.pub) }),
      });
      const accepted = await new Promise<boolean>((resolve) => {
        incomingDecision = resolve;
        useConnect.setState({
          incomingPairing: {
            name: pp.peerHello?.name ?? pp.peer.name,
            platform: pp.peerHello?.platform ?? pp.peer.platform,
            form: pp.peerHello?.form ?? pp.peer.form,
            code: sas,
          },
        });
        setTimeout(() => resolve(false), 90_000);
      });
      useConnect.setState({ incomingPairing: null });
      incomingDecision = null;
      if (!accepted) {
        sendCloudEnvelope({
          t: 'relay',
          to: pp.peer.id,
          pairId: pp.pairId,
          kind: 'text',
          data: JSON.stringify({ t: 'error', code: 'declined' }),
        });
        pendingCloudPairs.delete(pp.pairId);
        return;
      }
      const nextPaired: PairedDevice[] = [
        ...useConnect.getState().pairedDevices.filter((p) => p.id !== pp.peer.id),
        {
          id: pp.peer.id,
          name: pp.peerHello?.name ?? pp.peer.name,
          platform: pp.peerHello?.platform ?? pp.peer.platform,
          form: pp.peerHello?.form ?? pp.peer.form,
          key: toBase64(keyBytes),
          pairedAt: Date.now(),
          host: 'cloud',
          port: 0,
        },
      ];
      savePaired(nextPaired);
      useConnect.setState({ pairedDevices: nextPaired });
      const sess: CloudRelaySession = { peerId: pp.peer.id, channel: pp.channel, sendQueue: Promise.resolve(true) };
      cloudSessions.set(pp.peer.id, sess);
      pendingCloudPairs.delete(pp.pairId);
      sendCloudWatch();
      await sendCloudSealed(sess, { t: 'ready', name: state.deviceName }, pp.pairId);
      if (!activeLink) attachCloudActiveLink(sess);
    }
  }
}

async function handleCloudPairingBin(pp: PendingCloudPair, msg: ConnectMessage) {
  if (msg.t !== 'ready' || !pp.isClaimant || !pp.shared || !pp.script || !pp.channel) return;
  const keyBytes = await pairingKey(pp.shared, pp.script);
  const state = useConnect.getState();
  const nextPaired: PairedDevice[] = [
    ...state.pairedDevices.filter((p) => p.id !== pp.peer.id),
    {
      id: pp.peer.id,
      name: msg.name?.trim() || pp.peer.name,
      platform: pp.peer.platform,
      form: pp.peer.form,
      key: toBase64(keyBytes),
      pairedAt: Date.now(),
      host: 'cloud',
      port: 0,
    },
  ];
  savePaired(nextPaired);
  const sess: CloudRelaySession = { peerId: pp.peer.id, channel: pp.channel, sendQueue: Promise.resolve(true) };
  cloudSessions.set(pp.peer.id, sess);
  pendingCloudPairs.delete(pp.pairId);
  if (activeCloudPairId === pp.pairId) activeCloudPairId = null;
  useConnect.setState({
    pairedDevices: nextPaired,
    pairing: { status: 'paired', host: 'cloud', port: 0, name: pp.peer.name },
  });
  sendCloudWatch();
  await sendCloudSealed(sess, { t: 'ready', name: state.deviceName }, pp.pairId);
  attachCloudActiveLink(sess);
}

async function handleCloudFrame(rawText: string) {
  let env: any;
  try {
    env = JSON.parse(rawText);
  } catch {
    return;
  }
  const state = useConnect.getState();
  switch (env.t) {
    case 'registered':
      cloudRegistered = true;
      cloudBackoffMs = 1500;
      useConnect.setState({ cloudOnline: true });
      syncCloudOnlinePeers(Array.isArray(env.onlinePeers) ? env.onlinePeers : []);
      if (pendingCloudCodeRequest) {
        pendingCloudCodeRequest = false;
        sendCloudEnvelope({ t: 'genCode' });
      }
      break;
    case 'peers':
      syncCloudOnlinePeers(Array.isArray(env.onlinePeers) ? env.onlinePeers : []);
      break;
    case 'peerOnline':
      if (env.peer?.id) {
        cloudOnlineMeta.set(env.peer.id, env.peer);
        useConnect.setState({ cloudOnlinePeers: [...cloudOnlineMeta.values()] });
        if (!cloudSessions.has(env.peer.id) && state.deviceId < env.peer.id) {
          void initiateCloudResume(env.peer);
        }
      }
      break;
    case 'peerOffline':
      if (env.id) {
        cloudOnlineMeta.delete(env.id);
        pendingCloudResumes.delete(env.id);
        cloudSessions.delete(env.id);
        useConnect.setState({ cloudOnlinePeers: [...cloudOnlineMeta.values()] });
        if (activeLink?.viaCloud && activeLink.deviceId === env.id) {
          activeLink = null;
          stopPublishing();
          useConnect.setState({
            connectedDeviceId: null,
            connectedViaCloud: false,
            activeRemoteId: null,
            remoteStatus: null,
            remoteStatusAtMs: 0,
            remoteQueue: null,
          });
        }
      }
      break;
    case 'pairCode':
      pendingCloudCodeRequest = false;
      if (!activeCloudPairId && useConnect.getState().pairing.host === 'cloud') {
        useConnect.setState({ pairing: { status: 'idle', host: '', port: CONNECT_DEFAULT_PORT } });
      }
      if (env.code) {
        useConnect.setState({ cloudPairCode: env.code });
        if (cloudCodeExpiryTimer) clearTimeout(cloudCodeExpiryTimer);
        cloudCodeExpiryTimer = setTimeout(() => {
          if (useConnect.getState().cloudPairCode === env.code) {
            useConnect.setState({ cloudPairCode: null });
          }
        }, Math.max(5000, Number(env.expiresInSec || 180) * 1000));
      }
      break;
    case 'pairCodeError':
      pendingCloudCodeRequest = false;
      useConnect.setState({
        pairing: {
          status: 'failed',
          host: 'cloud',
          port: 0,
          name: 'Cloud Pairing',
          message: env.message || env.code || 'Pairing failed',
        },
      });
      break;
    case 'pairPeer':
      if (env.pairId && env.peer) {
        useConnect.setState({ cloudPairCode: null });
        const kp = await generateKeyPair();
        pendingCloudPairs.set(env.pairId, {
          pairId: env.pairId,
          peer: env.peer,
          isClaimant: false,
          keyPair: kp,
          ownNonce: nonce(),
        });
      }
      break;
    case 'pairMatched':
      if (env.pairId && env.peer) {
        activeCloudPairId = env.pairId;
        const kp = await generateKeyPair();
        const cNonce = nonce();
        pendingCloudPairs.set(env.pairId, {
          pairId: env.pairId,
          peer: env.peer,
          isClaimant: true,
          keyPair: kp,
          ownNonce: cNonce,
        });
        useConnect.setState({
          pairing: { status: 'connecting', host: 'cloud', port: 0, name: env.peer.name },
        });
        const hello: HelloMessage = {
          t: 'hello',
          v: CONNECT_VERSION,
          id: state.deviceId,
          name: state.deviceName,
          platform: 'web',
          form: 'browser',
          nonce: toBase64(cNonce),
        };
        sendCloudEnvelope({ t: 'relay', to: env.peer.id, pairId: env.pairId, kind: 'text', data: JSON.stringify(hello) });
      }
      break;
    case 'relay': {
      const fromId: string | undefined = env.from;
      const kind: string | undefined = env.kind;
      const data: string | undefined = env.data;
      const pairId: string | undefined = env.pairId;
      if (!fromId || !kind || !data) return;

      if (pairId) {
        const pp = pendingCloudPairs.get(pairId);
        if (!pp || pp.peer.id !== fromId) return;
        if (kind === 'text') {
          await handleCloudPairingText(pp, JSON.parse(data) as ConnectMessage);
        } else if (kind === 'bin' && pp.channel) {
          const plain = await pp.channel.open(fromBase64(data));
          if (plain) await handleCloudPairingBin(pp, JSON.parse(textDecoder.decode(plain)) as ConnectMessage);
        }
        return;
      }

      if (kind === 'text') {
        await handleCloudResumeText(fromId, JSON.parse(data) as ConnectMessage);
      } else if (kind === 'bin') {
        const bytes = fromBase64(data);
        const existing = cloudSessions.get(fromId);
        if (existing) {
          const plain = await existing.channel.open(bytes);
          if (!plain) return;
          const msg = JSON.parse(textDecoder.decode(plain)) as ConnectMessage;
          const ownId = useConnect.getState().deviceId;
          const autoFollowAllowed =
            msg.t === 'load' ||
            (msg.t === 'state' && msg.active && !shouldYieldToController(msg.controlledBy, ownId));
          if (!activeLink && autoFollowAllowed) {
            attachCloudActiveLink(existing);
          }
          if (activeLink?.deviceId === fromId || msg.t === 'load') {
            handleSessionMessage(fromId, msg);
          } else if (msg.t === 'error' && msg.code === 'unpaired') {
            handleSessionMessage(fromId, msg);
          }
          return;
        }
        const pending = pendingCloudResumes.get(fromId);
        if (pending?.channel) {
          const plain = await pending.channel.open(bytes);
          if (!plain) return;
          const msg = JSON.parse(textDecoder.decode(plain)) as ConnectMessage;
          if (msg.t === 'ready') {
            pendingCloudResumes.delete(fromId);
            const sess: CloudRelaySession = {
              peerId: fromId,
              channel: pending.channel,
              sendQueue: Promise.resolve(true),
            };
            cloudSessions.set(fromId, sess);
            if (!pending.isInitiator) {
              await sendCloudSealed(sess, { t: 'ready', name: state.deviceName });
            }
            if (!activeLink) attachCloudActiveLink(sess);
          }
        }
      }
      break;
    }
    case 'relayError':
      if (env.pairId) {
        pendingCloudPairs.delete(env.pairId);
        if (activeCloudPairId === env.pairId) {
          activeCloudPairId = null;
          useConnect.setState({
            pairing: { status: 'failed', host: 'cloud', port: 0, message: 'Peer unreachable' },
          });
        }
      }
      break;
  }
}

function connectCloudSocket() {
  if (!cloudRunning || cloudWs || !useConnect.getState().cloudEnabled) return;
  if (typeof WebSocket === 'undefined' || isInsecureOrigin()) return;
  const isVitest = typeof import.meta !== 'undefined' && Boolean((import.meta as { env?: { VITEST?: unknown } }).env?.VITEST);
  if (isVitest && !customCloudServerUrl) return;

  let registeredThisSocket = false;
  try {
    const ws = new WebSocket(cloudWsUrl());
    cloudWs = ws;
    ws.onopen = () => {
      if (cloudWs !== ws) return;
      registeredThisSocket = true;
      cloudServerIndex = 0;
      const st = useConnect.getState();
      sendCloudEnvelope({
        t: 'register',
        deviceId: st.deviceId,
        secret: getOrCreateCloudSecret(),
        name: st.deviceName,
        platform: 'web',
        form: 'browser',
        watch: st.pairedDevices.map((d) => d.id),
      });
      if (cloudPingTimer) clearInterval(cloudPingTimer);
      cloudPingTimer = setInterval(() => {
        if (!cloudRegistered) return;
        sendCloudEnvelope({ t: 'ping', at: Date.now() });
        const ownId = useConnect.getState().deviceId;
        const now = Date.now();
        for (const [peerId, meta] of cloudOnlineMeta) {
          if (ownId >= peerId || cloudSessions.has(peerId)) continue;
          const p = pendingCloudResumes.get(peerId);
          if (!p || now - p.startedAtMs > 5000) void initiateCloudResume(meta);
        }
      }, 25_000);
    };
    ws.onmessage = (ev) => {
      if (typeof ev.data === 'string') void handleCloudFrame(ev.data);
    };
    ws.onclose = () => {
      if (cloudWs === ws) cloudWs = null;
      cloudRegistered = false;
      if (pendingCloudCodeRequest) {
        pendingCloudCodeRequest = false;
        useConnect.setState({
          pairing: {
            status: 'failed',
            host: 'cloud',
            port: 0,
            name: 'Cloud server',
            message: 'Cloud server offline or updating',
          },
        });
      }
      if (cloudPingTimer) {
        clearInterval(cloudPingTimer);
        cloudPingTimer = null;
      }
      cloudOnlineMeta.clear();
      pendingCloudResumes.clear();
      cloudSessions.clear();
      useConnect.setState({ cloudOnline: false, cloudOnlinePeers: [], cloudPairCode: null });
      if (activeLink?.viaCloud) {
        activeLink = null;
        stopPublishing();
        useConnect.setState({
          connectedDeviceId: null,
          connectedViaCloud: false,
          activeRemoteId: null,
          remoteStatus: null,
          remoteStatusAtMs: 0,
          remoteQueue: null,
        });
      }
      if (cloudRunning && useConnect.getState().cloudEnabled) {
        const candidates = cloudServerCandidates();
        if (!registeredThisSocket && candidates.length > 1) {
          cloudServerIndex = (cloudServerIndex + 1) % candidates.length;
          if (cloudServerIndex !== 0) {
            cloudRetryTimer = setTimeout(() => {
              cloudRetryTimer = null;
              connectCloudSocket();
            }, 350);
            return;
          }
        }
        cloudRetryTimer = setTimeout(() => {
          cloudRetryTimer = null;
          connectCloudSocket();
        }, cloudBackoffMs);
        cloudBackoffMs = Math.min(30_000, cloudBackoffMs * 2);
      }
    };
    ws.onerror = () => {};
  } catch {}
}

const isInsecureOrigin = (): boolean => {
  if (typeof window === 'undefined') return false;
  return !window.isSecureContext || typeof crypto === 'undefined' || !crypto.subtle;
};

async function dialAddress(address: string, allowRepairRetry: boolean): Promise<void> {
  const { deviceId, deviceName } = useConnect.getState();
  if (isInsecureOrigin()) {
    const https = typeof window !== 'undefined' && window.location.protocol === 'https:';
    useConnect.setState({
      pairing: {
        status: 'failed',
        host: '',
        port: CONNECT_DEFAULT_PORT,
        message: https
          ? 'HTTPS blocks plain ws:// LAN connections to phones.'
          : 'WebCrypto requires http://localhost (non-localhost HTTP is blocked by browser security).',
      },
    });
    return;
  }

  const parsed = parseConnectAddress(address);
  if (!parsed) {
    useConnect.setState({
      pairing: { status: 'failed', host: '', port: CONNECT_DEFAULT_PORT, message: 'Enter a valid IP or host:port' },
    });
    return;
  }
  storageSet(LAST_HOST_KEY, `${parsed.host}:${parsed.port}`);
  useConnect.setState({
    lastHost: `${parsed.host}:${parsed.port}`,
    pairing: { status: 'connecting', host: parsed.host, port: parsed.port },
  });

  try {
    const sock = await openSocket(parsed.host, parsed.port);
    pendingCancel = () => sock.ws.close(1000, 'cancelled');

    const clientNonce = nonce();
    const hello: HelloMessage = {
      t: 'hello',
      v: CONNECT_VERSION,
      id: deviceId,
      name: deviceName,
      platform: 'web',
      form: 'browser',
      nonce: toBase64(clientNonce),
    };
    sock.ws.send(JSON.stringify(hello));

    const answer = await sock.next(4000);
    if (!('text' in answer)) throw new Error('Phone closed connection');
    const back = JSON.parse(answer.text) as ConnectMessage;
    if (back.t === 'error') throw new Error(back.message || back.code);
    if (back.t !== 'hello') throw new Error('Unexpected greeting from phone');

    const serverNonce = fromBase64(back.nonce);
    const existing = useConnect.getState().pairedDevices.find((p) => p.id === back.id);
    if (existing && back.known) {
      const keyBytes = fromBase64(existing.key);
      const [c2s, s2c] = await sessionKeys(keyBytes, clientNonce, serverNonce);
      const channel = await CryptoChannel.create(c2s, s2c);
      const readyPlain = textEncoder.encode(JSON.stringify({ t: 'ready', name: deviceName }));
      sock.ws.send(await channel.seal(readyPlain));
      const reply = await sock.next(5000);
      const opened = 'bytes' in reply ? await channel.open(reply.bytes) : null;
      if (!('bytes' in reply) || !opened) {
        sock.ws.close();
        const cleaned = useConnect.getState().pairedDevices.filter((p) => p.id !== back.id);
        savePaired(cleaned);
        useConnect.setState({ pairedDevices: cleaned });
        if (allowRepairRetry) {
          await dialAddress(address, false);
          return;
        }
        throw new Error('Pairing key no longer recognized — please pair again');
      }
      const updated = useConnect.getState().pairedDevices.map((p) =>
        p.id === back.id ? { ...p, host: parsed.host, port: parsed.port, name: back.name } : p,
      );
      savePaired(updated);
      useConnect.setState({
        pairedDevices: updated,
        pairing: { status: 'paired', host: parsed.host, port: parsed.port, name: back.name },
      });
      attachLink(back.id, sock.ws, channel, sock.drain);
      return;
    }

    // Clear stale local record if phone says known=false
    if (existing && !back.known) {
      const cleaned = useConnect.getState().pairedDevices.filter((p) => p.id !== back.id);
      savePaired(cleaned);
      useConnect.setState({ pairedDevices: cleaned });
    }

    // First-time P-256 ECDH pairing
    const mine = await generateKeyPair();
    sock.ws.send(JSON.stringify({ t: 'pair', pub: toBase64(mine.pub) }));
    const offered = await sock.next(5000);
    if (!('text' in offered)) throw new Error('Expected pair offer from phone');
    const theirs = JSON.parse(offered.text) as ConnectMessage;
    if (theirs.t === 'error') throw new Error(theirs.message || theirs.code);
    if (theirs.t !== 'pair') throw new Error('Invalid pair offer');

    const serverPub = fromBase64(theirs.pub);
    const shared = await agree(mine.privateKey, serverPub);
    const script = await transcript(deviceId, back.id, clientNonce, serverNonce, mine.pub, serverPub);
    const code = await pairingCode(shared, script);
    useConnect.setState({
      pairing: { status: 'waiting', host: parsed.host, port: parsed.port, name: back.name, code },
    });

    const decided = await sock.next(95_000);
    if (!('bytes' in decided)) {
      const msg = 'text' in decided ? (JSON.parse(decided.text) as ConnectMessage) : null;
      if (msg?.t === 'error' && msg.code === 'declined') {
        useConnect.setState({ pairing: { status: 'declined', host: parsed.host, port: parsed.port, name: back.name } });
        sock.ws.close();
        return;
      }
      throw new Error('Pairing cancelled or timed out');
    }

    const keyBytes = await pairingKey(shared, script);
    const [c2s, s2c] = await sessionKeys(keyBytes, clientNonce, serverNonce);
    const channel = await CryptoChannel.create(c2s, s2c);
    const readyOpened = await channel.open(decided.bytes);
    if (!readyOpened) throw new Error('Failed to verify phone confirmation');

    const nextPaired: PairedDevice[] = [
      ...useConnect.getState().pairedDevices.filter((p) => p.id !== back.id),
      {
        id: back.id,
        name: back.name,
        platform: back.platform,
        form: back.form,
        key: toBase64(keyBytes),
        pairedAt: Date.now(),
        host: parsed.host,
        port: parsed.port,
      },
    ];
    savePaired(nextPaired);
    sendCloudWatch();
    const myReady = textEncoder.encode(JSON.stringify({ t: 'ready', name: deviceName }));
    sock.ws.send(await channel.seal(myReady));
    useConnect.setState({
      pairedDevices: nextPaired,
      pairing: { status: 'paired', host: parsed.host, port: parsed.port, name: back.name, code },
    });
    attachLink(back.id, sock.ws, channel, sock.drain);
  } catch (err: any) {
    useConnect.setState({
      pairing: {
        status: 'failed',
        host: parsed.host,
        port: parsed.port,
        message: err?.message || 'Connection failed',
      },
    });
  } finally {
    pendingCancel = null;
  }
}

export const useConnect = create<ConnectState>()((set, get) => ({
  deviceId: getOrCreateDeviceId(),
  deviceName: `Raaga Web (${typeof navigator !== 'undefined' && navigator.platform?.includes('Win') ? 'Windows' : 'Browser'})`,
  lastHost: storageGet(LAST_HOST_KEY) || '',
  isHttpsBlocked: typeof window !== 'undefined' && window.location.protocol === 'https:',
  isInsecureOrigin: isInsecureOrigin(),
  pairedDevices: loadPaired(),
  connectedDeviceId: null,
  connectedViaCloud: false,
  cloudEnabled: storageGet(CLOUD_ENABLED_KEY) !== 'false',
  cloudServerUrl: customCloudServerUrl || config.connectServerUrl || 'https://raaga.astrionix.online',
  cloudOnline: false,
  cloudOnlinePeers: [],
  cloudPairCode: null,
  incomingPairing: null,
  activeRemoteId: null,
  remoteStatus: null,
  remoteStatusAtMs: 0,
  remoteQueue: null,
  pairing: { status: 'idle', host: '', port: CONNECT_DEFAULT_PORT },

  startCloud: () => {
    cloudRunning = true;
    if (typeof window !== 'undefined' && !cloudOnlineListenerAdded) {
      cloudOnlineListenerAdded = true;
      window.addEventListener('online', () => {
        if (!cloudRunning || !get().cloudEnabled || cloudWs) return;
        if (cloudRetryTimer) {
          clearTimeout(cloudRetryTimer);
          cloudRetryTimer = null;
        }
        cloudBackoffMs = 1500;
        cloudServerIndex = 0;
        connectCloudSocket();
      });
    }
    if (get().cloudEnabled) connectCloudSocket();
    return () => {
      cloudRunning = false;
      if (cloudRetryTimer) {
        clearTimeout(cloudRetryTimer);
        cloudRetryTimer = null;
      }
      if (cloudPingTimer) {
        clearInterval(cloudPingTimer);
        cloudPingTimer = null;
      }
      cloudWs?.close(1000, 'stop');
      cloudWs = null;
    };
  },

  setCloudEnabled: (on) => {
    storageSet(CLOUD_ENABLED_KEY, on ? 'true' : 'false');
    set({ cloudEnabled: on });
    if (cloudRetryTimer) {
      clearTimeout(cloudRetryTimer);
      cloudRetryTimer = null;
    }
    if (on) {
      cloudBackoffMs = 1500;
      cloudServerIndex = 0;
      if (cloudRunning) connectCloudSocket();
    } else {
      cloudWs?.close(1000, 'disabled');
      cloudWs = null;
    }
  },

  setCloudServerUrl: (url) => {
    const cleaned = url.trim().replace(/\/+$/, '');
    customCloudServerUrl = cleaned || null;
    storageSet(CLOUD_SERVER_KEY, cleaned);
    set({ cloudServerUrl: cleaned || config.connectServerUrl || 'https://raaga.astrionix.online' });
    cloudServerIndex = 0;
    cloudBackoffMs = 1500;
    if (cloudWs) {
      cloudWs.close(1000, 'switch');
      cloudWs = null;
    }
    if (cloudRunning && get().cloudEnabled) connectCloudSocket();
  },

  requestCloudPairCode: () => {
    if (!cloudRunning) get().startCloud();
    if (!get().cloudEnabled) get().setCloudEnabled(true);
    if (!cloudRegistered) {
      pendingCloudCodeRequest = true;
      set({ pairing: { status: 'connecting', host: 'cloud', port: 0, name: 'Cloud server' } });
      return;
    }
    pendingCloudCodeRequest = false;
    set({ pairing: { status: 'connecting', host: 'cloud', port: 0, name: 'Cloud server' } });
    if (!sendCloudEnvelope({ t: 'genCode' })) {
      set({ pairing: { status: 'failed', host: 'cloud', port: 0, name: 'Cloud server', message: 'Cloud server offline' } });
    }
  },

  dismissCloudPairCode: () => {
    if (cloudCodeExpiryTimer) {
      clearTimeout(cloudCodeExpiryTimer);
      cloudCodeExpiryTimer = null;
    }
    set({ cloudPairCode: null });
  },

  pairViaCloudCode: (code) => {
    const digits = parseCloudPairCodeInput(code);
    if (!digits) {
      set({ pairing: { status: 'failed', host: 'cloud', port: 0, message: 'Enter a 6-digit code' } });
      return;
    }
    if (!get().cloudEnabled) get().setCloudEnabled(true);
    if (!cloudRegistered) {
      set({ pairing: { status: 'failed', host: 'cloud', port: 0, message: 'Cloud relay offline' } });
      return;
    }
    set({ pairing: { status: 'connecting', host: 'cloud', port: 0, name: 'Cloud Device' } });
    sendCloudEnvelope({ t: 'claimCode', code: digits });
  },

  acceptIncomingPairing: () => {
    incomingDecision?.(true);
    incomingDecision = null;
  },

  declineIncomingPairing: () => {
    incomingDecision?.(false);
    incomingDecision = null;
  },

  connectCloudPeer: (peerId) => {
    const sess = cloudSessions.get(peerId);
    if (sess) {
      attachCloudActiveLink(sess);
      return;
    }
    const meta = cloudOnlineMeta.get(peerId);
    if (meta) void initiateCloudResume(meta);
  },

  connectToAddress: async (address) => {
    await dialAddress(address, true);
  },

  connectToPaired: async (device) => {
    const sess = cloudSessions.get(device.id);
    if (sess && (!device.host || device.host === 'cloud' || get().isHttpsBlocked)) {
      attachCloudActiveLink(sess);
      return;
    }
    if (!device.host || device.host === 'cloud') {
      get().connectCloudPeer(device.id);
      return;
    }
    await get().connectToAddress(`${device.host}:${device.port}`);
  },

  disconnect: () => {
    activeLink?.close();
    activeLink = null;
    stopPublishing();
    set({
      connectedDeviceId: null,
      connectedViaCloud: false,
      activeRemoteId: null,
      remoteStatus: null,
      remoteStatusAtMs: 0,
      remoteQueue: null,
    });
  },

  cancelPairing: () => {
    pendingCloudCodeRequest = false;
    pendingCancel?.();
    pendingCancel = null;
    if (activeCloudPairId) {
      pendingCloudPairs.delete(activeCloudPairId);
      activeCloudPairId = null;
    }
    set({ pairing: { status: 'idle', host: '', port: CONNECT_DEFAULT_PORT } });
  },

  forgetDevice: (id) => {
    if (activeLink?.deviceId === id) {
      void activeLink.send({ t: 'error', code: 'unpaired' });
      get().disconnect();
    } else {
      const sess = cloudSessions.get(id);
      if (sess) void sendCloudSealed(sess, { t: 'error', code: 'unpaired' });
    }
    cloudSessions.delete(id);
    const updated = get().pairedDevices.filter((p) => p.id !== id);
    savePaired(updated);
    set({ pairedDevices: updated });
    sendCloudWatch();
  },

  attachRemote: () => {
    if (!activeLink) return;
    if (connectPlayer.pause) connectPlayer.pause();
    else if (usePlayer.getState().status === 'playing') usePlayer.getState().togglePlay();
    set({ activeRemoteId: activeLink.deviceId });
    void publishLocalState(true);
  },

  loadTracksOnRemote: async (tracks, startIndex, positionMs = 0) => {
    if (!activeLink) return;
    const portable: ConnectTrack[] = [];
    let mappedIndex = -1;
    tracks.forEach((t, i) => {
      if (!isPortableTrackId(t.videoId)) return;
      if (i === startIndex) mappedIndex = portable.length;
      portable.push(trackToConnectTrack(t));
    });
    if (!portable.length || mappedIndex < 0) {
      throw new Error('Selected track is not a portable YouTube track');
    }
    const player = usePlayer.getState();
    await activeLink.send({
      t: 'load',
      tracks: portable,
      index: mappedIndex,
      positionMs: Math.max(0, positionMs),
      playing: true,
      repeat: player.repeat,
      shuffle: player.shuffle,
    });
    if (connectPlayer.pause) connectPlayer.pause();
    else if (player.status === 'playing') player.togglePlay();
    set({ activeRemoteId: activeLink.deviceId });
    void publishLocalState(true);
  },

  transferToRemote: async () => {
    if (!activeLink) return;
    const player = usePlayer.getState();
    const np = player.nowPlaying;
    if (!np) {
      set({ activeRemoteId: activeLink.deviceId });
      void publishLocalState(true);
      return;
    }
    const start = Math.max(0, player.index - CONNECT_QUEUE_BEHIND);
    const end = Math.min(player.queue.length, player.index + CONNECT_QUEUE_AHEAD + 1);
    const tracks: ConnectTrack[] = [];
    let mappedIndex = -1;
    for (let i = start; i < end; i++) {
      const entry = player.queue[i];
      if (!entry || !isPortableTrackId(entry.track.videoId)) continue;
      if (i === player.index) mappedIndex = tracks.length;
      tracks.push(trackToConnectTrack(entry.track, i === player.index ? np.durationSec : undefined));
    }
    if (mappedIndex < 0 && isPortableTrackId(np.videoId)) {
      const fallback: Track = {
        videoId: np.videoId,
        title: np.title,
        artists: np.artist ? np.artist.split(', ').map((name) => ({ name: name.trim(), id: null })) : [],
        album: null,
        durationSec: np.durationSec > 0 ? np.durationSec : null,
        explicit: false,
        thumbnail: np.artworkUrl,
        index: null,
        plays: null,
      };
      tracks.push(trackToConnectTrack(fallback, np.durationSec));
      mappedIndex = 0;
    }
    if (mappedIndex < 0) {
      throw new Error('Current track is not a portable YouTube track');
    }
    const playhead = getPlayhead();
    const wantPlay = player.status === 'playing' || player.status === 'buffering' || player.status === 'loading';
    await activeLink.send({
      t: 'load',
      tracks,
      index: mappedIndex,
      positionMs: Math.round((playhead?.sec ?? 0) * 1000),
      playing: wantPlay,
      repeat: player.repeat,
      shuffle: player.shuffle,
    });
    if (connectPlayer.pause) connectPlayer.pause();
    else if (player.status === 'playing') player.togglePlay();
    set({ activeRemoteId: activeLink.deviceId });
    void publishLocalState(true);
  },

  takeBack: () => {
    const { remoteStatus, remoteStatusAtMs, remoteQueue } = get();
    const positionSec = remotePositionSec(remoteStatus, remoteStatusAtMs);
    const wantPlay = remoteStatus?.playing ?? true;
    const repeat = remoteStatus?.repeat;
    const shuffle = remoteStatus?.shuffle;

    void activeLink?.send({ t: 'release', stop: true });

    const remoteTracks = remoteQueue?.tracks?.filter((t) => isPortableTrackId(t.id)).map(connectTrackToTrack) ?? [];
    let loadPromise: Promise<void> | null = null;
    if (remoteTracks.length > 0) {
      const trackId = remoteStatus?.track?.id;
      const byId = trackId ? remoteTracks.findIndex((t) => t.videoId === trackId) : -1;
      const idx = byId >= 0 ? byId : Math.max(0, Math.min(remoteTracks.length - 1, remoteQueue?.index ?? 0));
      loadPromise = connectPlayer.load(remoteTracks, idx, positionSec, wantPlay, repeat, shuffle);
    } else if (remoteStatus?.track && isPortableTrackId(remoteStatus.track.id)) {
      loadPromise = connectPlayer.load([connectTrackToTrack(remoteStatus.track)], 0, positionSec, wantPlay, repeat, shuffle);
    }
    set({ activeRemoteId: null, remoteStatus: null, remoteStatusAtMs: 0, remoteQueue: null });
    void (loadPromise ?? Promise.resolve()).finally(() => void publishLocalState(true));
  },

  sendControl: (action, extra) => {
    const { activeRemoteId, connectedDeviceId, remoteStatus } = get();
    if (!activeRemoteId && connectedDeviceId) {
      set({ activeRemoteId: connectedDeviceId });
    }
    if (remoteStatus) {
      const next: StateMessage = { ...remoteStatus };
      if (action === 'play') next.playing = true;
      else if (action === 'pause' || action === 'stop') next.playing = false;
      else if (action === 'seek' && typeof extra?.positionMs === 'number') next.positionMs = extra.positionMs;
      else if (action === 'volume' && typeof extra?.volume === 'number') next.volume = extra.volume;
      else if (action === 'repeat' && extra?.repeat) next.repeat = extra.repeat;
      else if (action === 'shuffle' && typeof extra?.shuffle === 'boolean') next.shuffle = extra.shuffle;
      set({ remoteStatus: next, remoteStatusAtMs: Date.now() });
    }
    void activeLink?.send({ t: 'control', action, ...extra });
  },
}));

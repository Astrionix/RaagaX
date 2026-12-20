import { create } from 'zustand';
import { getPlayhead, usePlayer } from '@/state/player';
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
  type ConnectMessage,
  type ConnectTrack,
  type ControlMessage,
  type HelloMessage,
  type OutgoingPairingState,
  type PairedDevice,
  type StateMessage,
} from './types';

/**
 * Raaga Connect on Web (LAN-only encrypted WebSocket client — zero cloud relay).
 *
 * Browsers cannot run mDNS, read routing tables, or listen on a TCP port, so the user
 * enters the phone's LAN `host:port` (default port 47232). Pairing uses the exact same
 * ephemeral P-256 ECDH + 6-digit visual SAS + AES-256-GCM binary framing as Android and Desktop.
 */

const DEVICE_ID_KEY = 'raaga:connect:deviceId';
const PAIRED_KEY = 'raaga:connect:paired';
const LAST_HOST_KEY = 'raaga:connect:lastHost';

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

function getOrCreateDeviceId(): string {
  let id = localStorage.getItem(DEVICE_ID_KEY);
  if (!id) {
    id = randomId();
    localStorage.setItem(DEVICE_ID_KEY, id);
  }
  return id;
}

function loadPaired(): PairedDevice[] {
  try {
    const raw = localStorage.getItem(PAIRED_KEY);
    return raw ? (JSON.parse(raw) as PairedDevice[]) : [];
  } catch {
    return [];
  }
}

function savePaired(list: PairedDevice[]) {
  localStorage.setItem(PAIRED_KEY, JSON.stringify(list));
}

function parseAddress(input: string): { host: string; port: number } | null {
  const trimmed = input.trim().replace(/^wss?:\/\//i, '').replace(/\/.*$/, '');
  if (!trimmed) return null;
  const lastColon = trimmed.lastIndexOf(':');
  if (lastColon > 0 && !trimmed.endsWith(']')) {
    const host = trimmed.slice(0, lastColon).replace(/^\[|\]$/g, '');
    const port = Number(trimmed.slice(lastColon + 1));
    if (!host || !Number.isInteger(port) || port <= 0 || port > 65535) return null;
    return { host, port };
  }
  return { host: trimmed.replace(/^\[|\]$/g, ''), port: CONNECT_DEFAULT_PORT };
}

interface ActiveLink {
  deviceId: string;
  ws: WebSocket;
  channel: CryptoChannel;
  send: (msg: ConnectMessage) => Promise<boolean>;
  close: () => void;
}

let activeLink: ActiveLink | null = null;
let publishTimer: ReturnType<typeof setInterval> | null = null;
let lastSentAt = 0;
let lastSentStateJson = '';
let pendingCancel: (() => void) | null = null;

interface ConnectState {
  deviceId: string;
  deviceName: string;
  lastHost: string;
  isHttpsBlocked: boolean;
  pairedDevices: PairedDevice[];
  connectedDeviceId: string | null;
  activeRemoteId: string | null;
  remoteStatus: StateMessage | null;
  pairing: OutgoingPairingState;

  connectToAddress: (address: string) => Promise<void>;
  connectToPaired: (device: PairedDevice) => Promise<void>;
  disconnect: () => void;
  cancelPairing: () => void;
  forgetDevice: (id: string) => void;
  transferToRemote: () => Promise<void>;
  takeBack: () => void;
  sendControl: (action: ControlMessage['action'], extra?: Partial<Omit<ControlMessage, 't' | 'action'>>) => void;
}

function startPublishing() {
  stopPublishing();
  publishTimer = setInterval(() => {
    void publishLocalState();
  }, 250);
}

function stopPublishing() {
  if (publishTimer) {
    clearInterval(publishTimer);
    publishTimer = null;
  }
}

async function publishLocalState() {
  if (!activeLink) return;
  const { activeRemoteId } = useConnect.getState();
  if (activeRemoteId) return;
  const player = usePlayer.getState();
  const np = player.nowPlaying;
  const playhead = getPlayhead();
  const state: StateMessage = {
    t: 'state',
    active: Boolean(np),
    playing: player.status === 'playing',
    buffering: player.status === 'buffering' || player.status === 'loading',
    ended: false,
    track: np
      ? {
          id: np.videoId,
          title: np.title,
          artist: np.artist,
          thumbnail: np.artworkUrl ?? undefined,
          durationMs: np.durationSec > 0 ? Math.round(np.durationSec * 1000) : undefined,
        }
      : undefined,
    positionMs: Math.round((playhead?.sec ?? 0) * 1000),
    durationMs: np ? Math.round(np.durationSec * 1000) : 0,
    volume: player.volume,
    repeat: player.repeat,
    shuffle: player.shuffle,
    rate: 1,
  };
  const key = JSON.stringify({ ...state, positionMs: 0 });
  const now = Date.now();
  if (key !== lastSentStateJson || now - lastSentAt > 15_000) {
    lastSentStateJson = key;
    lastSentAt = now;
    await activeLink.send(state);
  }
}

function handleSessionMessage(fromId: string, msg: ConnectMessage) {
  switch (msg.t) {
    case 'state':
      useConnect.setState({ remoteStatus: msg });
      break;
    case 'ping':
      void activeLink?.send({ t: 'pong', at: msg.at });
      break;
    case 'load': {
      const target = msg.tracks[msg.index];
      if (!target || !isPortableTrackId(target.id)) {
        void activeLink?.send({ t: 'error', code: 'unplayable' });
        return;
      }
      useConnect.setState({ activeRemoteId: null });
      usePlayer.getState().playVideo(target.id, {
        title: target.title,
        artist: target.artist ?? '',
        artworkUrl: target.thumbnail ?? null,
      });
      if (msg.positionMs > 0) {
        setTimeout(() => usePlayer.getState().seek(msg.positionMs / 1000), 350);
      }
      break;
    }
    case 'release':
      if (useConnect.getState().activeRemoteId !== fromId) {
        if (usePlayer.getState().status === 'playing') usePlayer.getState().togglePlay();
      }
      break;
    case 'control': {
      const player = usePlayer.getState();
      switch (msg.action) {
        case 'play':
          if (player.status !== 'playing') player.togglePlay();
          break;
        case 'pause':
        case 'stop':
          if (player.status === 'playing') player.togglePlay();
          break;
        case 'seek':
          if (typeof msg.positionMs === 'number') player.seek(msg.positionMs / 1000);
          break;
        case 'next':
          player.next();
          break;
        case 'previous':
          player.previous();
          break;
        case 'volume':
          if (typeof msg.volume === 'number') player.setVolume(msg.volume);
          break;
      }
      break;
    }
  }
}

type IncomingFrame = { text: string } | { bytes: Uint8Array } | { closed: true; reason: string };

function openSocket(host: string, port: number): Promise<{
  ws: WebSocket;
  next: (timeoutMs: number) => Promise<IncomingFrame>;
  drain: (cb: (frame: IncomingFrame) => void) => void;
}> {
  return new Promise((resolve, reject) => {
    const formattedHost = host.includes(':') && !host.startsWith('[') ? `[${host}]` : host;
    let ws: WebSocket;
    try {
      ws = new WebSocket(`ws://${formattedHost}:${port}${CONNECT_PATH}`);
    } catch (err) {
      reject(err);
      return;
    }
    ws.binaryType = 'arraybuffer';
    const queue: IncomingFrame[] = [];
    let waiter: ((f: IncomingFrame) => void) | null = null;
    let closed = false;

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
      ws.close();
      reject(new Error('Connection timed out'));
    }, 4000);

    ws.onopen = () => {
      clearTimeout(connectTimer);
      resolve({
        ws,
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
    };

    ws.onmessage = (e) => {
      if (typeof e.data === 'string') push({ text: e.data });
      else if (e.data instanceof ArrayBuffer) push({ bytes: new Uint8Array(e.data) });
    };

    ws.onerror = () => {
      clearTimeout(connectTimer);
      if (!closed) {
        closed = true;
        push({ closed: true, reason: 'error' });
      }
      reject(new Error(`WebSocket connection failed (check IP, port ${CONNECT_DEFAULT_PORT}, or HTTPS mixed-content block)`));
    };

    ws.onclose = (e) => {
      if (!closed) {
        closed = true;
        push({ closed: true, reason: e.reason || String(e.code) });
      }
    };
  });
}

function attachLink(deviceId: string, ws: WebSocket, channel: CryptoChannel, drain: (cb: (f: IncomingFrame) => void) => void) {
  activeLink?.close();
  const link: ActiveLink = {
    deviceId,
    ws,
    channel,
    send: async (msg) => {
      if (ws.readyState !== WebSocket.OPEN) return false;
      try {
        const plain = textEncoder.encode(JSON.stringify(msg));
        const sealed = await channel.seal(plain);
        ws.send(sealed);
        return true;
      } catch {
        return false;
      }
    },
    close: () => {
      try {
        ws.close(1000, 'bye');
      } catch {}
    },
  };
  activeLink = link;
  useConnect.setState({ connectedDeviceId: deviceId });
  startPublishing();
  void link.send({ t: 'addonsRequest' });

  drain((item) => {
    if ('closed' in item) {
      if (activeLink === link) {
        activeLink = null;
        stopPublishing();
        useConnect.setState({ connectedDeviceId: null, activeRemoteId: null, remoteStatus: null });
      }
      return;
    }
    if (!('bytes' in item)) return;
    void channel.open(item.bytes).then((plain) => {
      if (!plain) return;
      try {
        const msg = JSON.parse(textDecoder.decode(plain)) as ConnectMessage;
        handleSessionMessage(deviceId, msg);
      } catch {}
    });
  });
}

export const useConnect = create<ConnectState>()((set, get) => ({
  deviceId: getOrCreateDeviceId(),
  deviceName: `Raaga Web (${navigator.platform?.includes('Win') ? 'Windows' : 'Browser'})`,
  lastHost: localStorage.getItem(LAST_HOST_KEY) || '',
  isHttpsBlocked: typeof window !== 'undefined' && window.location.protocol === 'https:',
  pairedDevices: loadPaired(),
  connectedDeviceId: null,
  activeRemoteId: null,
  remoteStatus: null,
  pairing: { status: 'idle', host: '', port: CONNECT_DEFAULT_PORT },

  connectToAddress: async (address) => {
    const parsed = parseAddress(address);
    if (!parsed) {
      set({ pairing: { status: 'failed', host: '', port: CONNECT_DEFAULT_PORT, message: 'Enter a valid IP or host:port' } });
      return;
    }
    localStorage.setItem(LAST_HOST_KEY, `${parsed.host}:${parsed.port}`);
    set({ lastHost: `${parsed.host}:${parsed.port}`, pairing: { status: 'connecting', host: parsed.host, port: parsed.port } });

    try {
      const sock = await openSocket(parsed.host, parsed.port);
      pendingCancel = () => sock.ws.close(1000, 'cancelled');

      const clientNonce = nonce();
      const { deviceId, deviceName } = get();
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
      const existing = get().pairedDevices.find((p) => p.id === back.id);
      if (existing && back.known) {
        const keyBytes = fromBase64(existing.key);
        const [c2s, s2c] = await sessionKeys(keyBytes, clientNonce, serverNonce);
        const channel = await CryptoChannel.create(c2s, s2c);
        const readyPlain = textEncoder.encode(JSON.stringify({ t: 'ready', name: deviceName }));
        sock.ws.send(await channel.seal(readyPlain));
        const reply = await sock.next(5000);
        if (!('bytes' in reply)) throw new Error('Phone rejected pairing key');
        const opened = await channel.open(reply.bytes);
        if (!opened) throw new Error('Could not decrypt confirmation');
        const updated = get().pairedDevices.map((p) =>
          p.id === back.id ? { ...p, host: parsed.host, port: parsed.port, name: back.name } : p,
        );
        savePaired(updated);
        set({ pairedDevices: updated, pairing: { status: 'paired', host: parsed.host, port: parsed.port, name: back.name } });
        attachLink(back.id, sock.ws, channel, sock.drain);
        return;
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
      set({
        pairing: { status: 'waiting', host: parsed.host, port: parsed.port, name: back.name, code },
      });

      const decided = await sock.next(95_000);
      if (!('bytes' in decided)) {
        const msg = 'text' in decided ? (JSON.parse(decided.text) as ConnectMessage) : null;
        if (msg?.t === 'error' && msg.code === 'declined') {
          set({ pairing: { status: 'declined', host: parsed.host, port: parsed.port, name: back.name } });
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
        ...get().pairedDevices.filter((p) => p.id !== back.id),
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
      const myReady = textEncoder.encode(JSON.stringify({ t: 'ready', name: deviceName }));
      sock.ws.send(await channel.seal(myReady));
      set({
        pairedDevices: nextPaired,
        pairing: { status: 'paired', host: parsed.host, port: parsed.port, name: back.name, code },
      });
      attachLink(back.id, sock.ws, channel, sock.drain);
    } catch (err: any) {
      set({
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
  },

  connectToPaired: async (device) => {
    await get().connectToAddress(`${device.host}:${device.port}`);
  },

  disconnect: () => {
    activeLink?.close();
    activeLink = null;
    stopPublishing();
    set({ connectedDeviceId: null, activeRemoteId: null, remoteStatus: null });
  },

  cancelPairing: () => {
    pendingCancel?.();
    pendingCancel = null;
    set({ pairing: { status: 'idle', host: '', port: CONNECT_DEFAULT_PORT } });
  },

  forgetDevice: (id) => {
    if (activeLink?.deviceId === id) get().disconnect();
    const updated = get().pairedDevices.filter((p) => p.id !== id);
    savePaired(updated);
    set({ pairedDevices: updated });
  },

  transferToRemote: async () => {
    if (!activeLink) return;
    const player = usePlayer.getState();
    const np = player.nowPlaying;
    if (!np) {
      set({ activeRemoteId: activeLink.deviceId });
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
      tracks.push({
        id: entry.track.videoId,
        title: entry.track.title,
        artist: entry.track.artists?.map((a) => a.name).join(', ') ?? '',
        thumbnail: entry.track.thumbnail ?? undefined,
      });
    }
    if (mappedIndex < 0) {
      throw new Error('Current track is not a portable YouTube track');
    }
    const playhead = getPlayhead();
    await activeLink.send({
      t: 'load',
      tracks,
      index: mappedIndex,
      positionMs: Math.round((playhead?.sec ?? 0) * 1000),
      playing: player.status === 'playing',
      repeat: player.repeat,
    });
    if (player.status === 'playing') player.togglePlay();
    set({ activeRemoteId: activeLink.deviceId });
  },

  takeBack: () => {
    const { remoteStatus } = get();
    void activeLink?.send({ t: 'release', stop: true });
    if (remoteStatus?.track && isPortableTrackId(remoteStatus.track.id)) {
      const t = remoteStatus.track;
      usePlayer.getState().playVideo(t.id, {
        title: t.title,
        artist: t.artist ?? '',
        artworkUrl: t.thumbnail ?? null,
      });
      if (remoteStatus.positionMs > 0) {
        setTimeout(() => usePlayer.getState().seek(remoteStatus.positionMs / 1000), 350);
      }
    }
    set({ activeRemoteId: null, remoteStatus: null });
  },

  sendControl: (action, extra) => {
    void activeLink?.send({ t: 'control', action, ...extra });
  },
}));

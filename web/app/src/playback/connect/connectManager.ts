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
 * enters the phone's LAN `host:port` (default port 47231). Pairing uses the exact same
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
      reject(new Error('WebSocket connection failed (check IP, port 47231, or HTTPS mixed-content block)'));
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
        artist: t.artist,
        artworkUrl: t.thumbnailUrl ?? null,
      });
      if (remoteStatus.positionMs > 0) {
        setTimeout(() => {
          usePlayer.getState().seek(remoteStatus.positionMs / 1000);
        }, 400);
      }
    }

    // Stop playback on remote device
    get().sendControl('PAUSE');
    set({ activeRemoteDevice: null, remoteStatus: null });
  },

  sendControl: (action, extra) => {
    const { activeRemoteDevice, deviceId } = get();
    if (!activeRemoteDevice) return;

    const cmd: ConnectControlCommand = {
      action,
      targetDeviceId: activeRemoteDevice.id,
      commandId: 'cmd_' + Math.random().toString(36).substring(2, 10),
      seq: Date.now(),
      protocolVersion: 2,
      senderDeviceId: deviceId,
      syncKey: localStorage.getItem(SYNC_KEY),
      ...extra,
    };

    broadcastToRelay('control', cmd);
  },

  pairDeviceDirectly: (device) => {
    const paired = get().pairedDevices;
    if (paired.some((p) => p.id === device.id)) return;
    const cleanName = device.name.replace(' (Cloud)', '').replace(' (PC)', '');
    const updated = [
      ...paired,
      {
        id: device.id,
        name: cleanName,
        type: device.type,
        pairedAt: Date.now(),
      },
    ];
    saveStoredPairedDevices(updated);
    set({ pairedDevices: updated });
  },

  unpairDevice: (id) => {
    const isCur = get().activeRemoteDevice?.id === id;
    if (isCur) {
      stopRemoteStatusPolling();
    }
    const updated = get().pairedDevices.filter((p) => p.id !== id);
    saveStoredPairedDevices(updated);
    set({
      pairedDevices: updated,
      activeRemoteDevice: isCur ? null : get().activeRemoteDevice,
      remoteStatus: isCur ? null : get().remoteStatus,
    });
  },

  generatePairCode: () => {
    clearInterval(pairSubmitTimer);
    pairSubmitTimer = null;
    const code = Math.floor(100000 + Math.random() * 900000).toString();
    temporaryPairCode = code;
    set({
      pairCode: code,
      pairCodeExpiresAt: Date.now() + 5 * 60 * 1000,
      pairingFeedback: null,
    });
    connectRelay();
    return code;
  },

  cancelPairCode: () => {
    clearInterval(pairSubmitTimer);
    pairSubmitTimer = null;
    temporaryPairCode = null;
    set({ pairCode: null, pairingFeedback: null });
    connectRelay();
  },

  submitPairCode: async (code) => {
    const clean = code.trim().replace(/\D/g, '');
    if (clean.length !== 6) {
      set({ pairingFeedback: 'Please enter a valid 6-digit code' });
      return false;
    }

    clearInterval(pairSubmitTimer);
    set({ pairingFeedback: 'Connecting to device...' });
    const { deviceId, deviceName } = get();

    // 1. Join room: `raaga_pair_${clean}`
    temporaryPairCode = clean;
    await connectRelay();

    // 2. Transmit pair_request periodically until answered or 12s timeout
    let attempts = 0;
    pairSubmitTimer = setInterval(() => {
      attempts++;
      if (!temporaryPairCode || attempts > 24) {
        clearInterval(pairSubmitTimer);
        pairSubmitTimer = null;
        if (temporaryPairCode === clean) {
          temporaryPairCode = null;
          connectRelay();
          set({ pairingFeedback: 'Device not found or code expired. Try again.' });
        }
        return;
      }

      const req = {
        code: clean,
        fromDevice: {
          id: deviceId,
          name: deviceName,
          type: 'DESKTOP' as const,
          host: 'cloud',
          port: 0,
          lastSeenTimestamp: Date.now(),
          isCloud: true,
        },
      };

      const pairChannel = `raaga_pair_${clean}`;
      broadcastRawToChannel(pairChannel, 'pair_request', req);
    }, 500);

    return true;
  },
}));

async function computeTargetChannel(): Promise<string> {
  if (temporaryPairCode) {
    return `raaga_pair_${temporaryPairCode}`;
  }

  const auth = ytAuthSnapshot();
  const accountId = auth.active?.id?.trim();
  if (accountId) {
    const hash = (await sha256Hex(accountId)).slice(0, 16);
    return `raaga_acc_${hash}`;
  }

  const sync = localStorage.getItem(SYNC_KEY)?.trim();
  if (sync) {
    const hash = (await sha256Hex(sync)).slice(0, 16);
    return `raaga_sync_${hash}`;
  }

  return 'raaga_cloud_public';
}

function connectRelay(): Promise<void> {
  clearTimeout(reconnectTimer);
  clearInterval(heartbeatTimer);
  clearInterval(announceTimer);

  return new Promise((resolve) => {
    let resolved = false;
    const finish = () => {
      if (!resolved) {
        resolved = true;
        resolve();
      }
    };

    computeTargetChannel().then((channel) => {
      activeChannel = channel;
      const state = useConnect.getState();

      const now = Date.now();
      if (!usingCloudflare && now - lastCloudflareFailureTime > 60_000) {
        usingCloudflare = true;
      }

      const url = usingCloudflare
        ? `${CLOUDFLARE_WS_URL}?channel=${channel}&deviceId=${state.deviceId}`
        : SUPABASE_WS_URL;

      try {
        if (socket) {
          try {
            socket.close();
          } catch {}
          socket = null;
        }

        socket = new WebSocket(url);

        socket.onopen = () => {
          useConnect.setState({ isConnected: true });
          if (usingCloudflare) lastCloudflareFailureTime = 0;

          if (!usingCloudflare) {
            // Join Phoenix Supabase topic
            const joinMsg = {
              topic: `realtime:${channel}`,
              event: 'phx_join',
              payload: { config: { broadcast: { ack: false, self: false }, presence: { key: '' } } },
              ref: '1',
            };
            socket?.send(JSON.stringify(joinMsg));
          }

          // Heartbeat
          heartbeatTimer = setInterval(() => {
            if (socket?.readyState === WebSocket.OPEN) {
              socket.send(JSON.stringify({ topic: 'phoenix', event: 'heartbeat', payload: {}, ref: 'hb' }));
            }
          }, 25000);

          // Announcement & Discovery
          sendAnnounce();
          sendDiscover();
          announceTimer = setInterval(sendAnnounce, 25000);
          probeLocalHost();

          finish();
        };

        socket.onmessage = (event) => {
          handleIncomingMessage(event.data);
        };

        socket.onerror = () => {
          if (usingCloudflare) {
            usingCloudflare = false;
            lastCloudflareFailureTime = Date.now();
          }
          finish();
        };

        socket.onclose = () => {
          useConnect.setState({ isConnected: false });
          reconnectTimer = setTimeout(connectRelay, 5000);
          finish();
        };

        // Fallback safety timeout so callers never hang
        setTimeout(finish, 2000);
      } catch {
        reconnectTimer = setTimeout(connectRelay, 5000);
        finish();
      }
    });
  });
}

function disconnectRelay() {
  stopRemoteStatusPolling();
  clearTimeout(reconnectTimer);
  clearInterval(heartbeatTimer);
  clearInterval(announceTimer);
  if (socket) {
    try {
      socket.close();
    } catch {}
    socket = null;
  }
  useConnect.setState({ isConnected: false });
}

function sendAnnounce() {
  const { deviceId, deviceName } = useConnect.getState();
  const payload = {
    id: deviceId,
    name: deviceName,
    type: 'DESKTOP',
    isCloud: true,
  };
  broadcastToRelay('announce', payload);
}

function sendDiscover() {
  const { deviceId } = useConnect.getState();
  broadcastToRelay('discover', { id: deviceId });
}

async function probeLocalHost() {
  for (const port of [8895, 8896, 8894]) {
    try {
      const res = await fetch(`http://127.0.0.1:${port}/raaga-connect/info`, {
        signal: AbortSignal.timeout(600),
      });
      if (res.ok) {
        const info = await res.json();
        if (info && info.deviceId && info.deviceId !== useConnect.getState().deviceId) {
          const dev: ConnectDevice = {
            id: info.deviceId,
            name: info.deviceName || 'Local Raaga',
            type: info.deviceType || 'DESKTOP',
            host: '127.0.0.1',
            port,
            lastSeenTimestamp: Date.now(),
            isCloud: false,
          };
          const exists = useConnect.getState().discoveredDevices.some((d) => d.id === dev.id);
          if (!exists) {
            useConnect.setState((s) => ({ discoveredDevices: [...s.discoveredDevices, dev] }));
          }
        }
      }
    } catch {}
  }
}

async function probeLocalDevice(id: string, host: string, port: number) {
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 1200);
    const res = await fetch(`http://${host}:${port}/raaga-connect/info`, {
      signal: controller.signal,
      mode: 'cors',
    });
    clearTimeout(timer);
    if (res.ok) {
      const data = await res.json();
      const current = useConnect.getState().discoveredDevices;
      const updated = current.map((d) =>
        d.id === id ? { ...d, isCloud: false, host, port, name: data.deviceName || d.name } : d
      );
      useConnect.setState({ discoveredDevices: updated });
    }
  } catch {}
}

function broadcastToRelay(eventName: string, payload: any) {
  if (!socket || socket.readyState !== WebSocket.OPEN || !activeChannel) return;
  broadcastRawToChannel(activeChannel, eventName, payload);
}

function broadcastRawToChannel(channel: string, eventName: string, payload: any) {
  if (!socket || socket.readyState !== WebSocket.OPEN) return;
  const topic = usingCloudflare ? channel : `realtime:${channel}`;
  const msg = {
    topic,
    event: 'broadcast',
    payload: {
      type: 'broadcast',
      event: eventName,
      payload,
    },
    ref: Math.random().toString(36).substring(2, 8),
  };
  try {
    socket.send(JSON.stringify(msg));
  } catch {}
}

function handleIncomingMessage(text: string) {
  try {
    const data = JSON.parse(text);
    if (data.event !== 'broadcast') return;
    const broadcastEvent = data.payload?.event;
    const payload = data.payload?.payload;
    if (!broadcastEvent || !payload) return;

    const { deviceId } = useConnect.getState();

    switch (broadcastEvent) {
      case 'announce': {
        if (payload.id === deviceId) return;
        const devices = useConnect.getState().discoveredDevices;
        const existing = devices.find((d) => d.id === payload.id);
        const host = payload.host || 'cloud';
        const port = Number(payload.port) || 0;
        const updatedDev: ConnectDevice = {
          id: payload.id,
          name: payload.name || 'Remote Device',
          type: payload.type || 'PHONE',
          host,
          port,
          lastSeenTimestamp: Date.now(),
          isCloud: existing ? existing.isCloud : true,
        };
        const nextDevices = existing
          ? devices.map((d) => (d.id === payload.id ? updatedDev : d))
          : [...devices, updatedDev];
        useConnect.setState({ discoveredDevices: nextDevices });

        if (host && host !== 'cloud' && port > 0) {
          probeLocalDevice(payload.id, host, port);
        }
        break;
      }

      case 'discover': {
        if (payload.id === deviceId) return;
        sendAnnounce();
        break;
      }

      case 'handoff': {
        const packet = payload as ConnectHandoffPacket;
        if (packet.targetDeviceId && packet.targetDeviceId !== deviceId) return;

        // Pending response resolver
        const resolver = pendingHandoffs.get(packet.handoffId);
        if (resolver && (packet.phase === 'READY' || packet.phase === 'CONFIRMED')) {
          resolver(packet);
          return;
        }

        // Handle incoming transfer to Web player
        if (packet.phase === 'PREPARE') {
          handleIncomingPrepare(packet);
        } else if (packet.phase === 'COMMIT') {
          handleIncomingCommit(packet);
        }
        break;
      }

      case 'control': {
        const cmd = payload as ConnectControlCommand;
        if (cmd.targetDeviceId && cmd.targetDeviceId !== deviceId) return;
        handleIncomingControl(cmd);
        break;
      }

      case 'status': {
        const status = payload as ConnectDeviceStatus;
        const active = useConnect.getState().activeRemoteDevice;
        if (active && (status.deviceId === active.id || !status.deviceId)) {
          useConnect.setState({
            remoteStatus: {
              ...status,
              localReceiptMonotonicMs: performance.now(),
            },
          });
        }
        break;
      }

      case 'pair_request': {
        // If we have an active pair code matching the request
        const currentCode = useConnect.getState().pairCode;
        if (currentCode && payload.code === currentCode && payload.fromDevice) {
          const incomingDev = payload.fromDevice;
          let syncKey = localStorage.getItem(SYNC_KEY);
          if (!syncKey) {
            syncKey = 'sync_' + Math.random().toString(36).substring(2, 12);
            localStorage.setItem(SYNC_KEY, syncKey);
          }

          const resp = {
            code: currentCode,
            success: true,
            message: `Paired with ${useConnect.getState().deviceName}`,
            fromDevice: {
              id: deviceId,
              name: useConnect.getState().deviceName,
              type: 'DESKTOP' as const,
              host: 'cloud',
              port: 0,
              lastSeenTimestamp: Date.now(),
              isCloud: true,
            },
            targetDeviceId: incomingDev.id,
            syncKey,
          };

          const pairChannel = `raaga_pair_${currentCode}`;
          broadcastRawToChannel(pairChannel, 'pair_response', resp);
          setTimeout(() => broadcastRawToChannel(pairChannel, 'pair_response', resp), 200);

          useConnect.getState().pairDeviceDirectly(incomingDev);
          useConnect.setState({
            pairingFeedback: `Successfully paired with ${incomingDev.name}!`,
            pairCode: null,
          });

          temporaryPairCode = null;
          setTimeout(() => {
            connectRelay();
            setTimeout(sendAnnounce, 400);
          }, 600);
        }
        break;
      }

      case 'pair_response': {
        const state = useConnect.getState();
        const incomingDev = payload.fromDevice || payload.device;
        if (payload.targetDeviceId === state.deviceId && payload.success && incomingDev) {
          clearInterval(pairSubmitTimer);
          pairSubmitTimer = null;
          if (payload.syncKey) {
            localStorage.setItem(SYNC_KEY, payload.syncKey);
          }
          state.pairDeviceDirectly(incomingDev);
          useConnect.setState({
            pairingFeedback: `Successfully paired with ${incomingDev.name}!`,
            pairCode: null,
          });

          // Finished pairing; revert temporary pair code and reconnect to permanent synced channel
          temporaryPairCode = null;
          setTimeout(() => {
            connectRelay();
            setTimeout(sendAnnounce, 400);
          }, 600);
        } else if (payload.targetDeviceId === state.deviceId && !payload.success) {
          clearInterval(pairSubmitTimer);
          pairSubmitTimer = null;
          useConnect.setState({
            pairingFeedback: payload.message || 'Pairing code mismatch or expired',
          });
          temporaryPairCode = null;
          connectRelay();
        }
        break;
      }
    }
  } catch {}
}

function sendHandoffWithReply(
  targetId: string,
  packet: ConnectHandoffPacket,
  timeoutMs: number
): Promise<ConnectHandoffPacket | null> {
  return new Promise((resolve) => {
    const timer = setTimeout(() => {
      pendingHandoffs.delete(packet.handoffId);
      resolve(null);
    }, timeoutMs);

    pendingHandoffs.set(packet.handoffId, (reply) => {
      clearTimeout(timer);
      pendingHandoffs.delete(packet.handoffId);
      resolve(reply);
    });

    broadcastToRelay('handoff', packet);
  });
}

function handleIncomingPrepare(packet: ConnectHandoffPacket) {
  if (!packet.track) return;
  const player = usePlayer.getState();

  // Pre-load track in background
  player.playVideo(packet.track.videoId, {
    title: packet.track.title,
    artist: packet.track.artist,
    artworkUrl: packet.track.thumbnailUrl ?? null,
  });

  // Reply READY
  const ready: ConnectHandoffPacket = {
    ...packet,
    phase: 'READY',
    targetDeviceId: packet.sourceDeviceId,
    sourceDeviceId: useConnect.getState().deviceId,
    bufferReadyDurationMs: 1500,
  };
  broadcastToRelay('handoff', ready);
}

function handleIncomingCommit(packet: ConnectHandoffPacket) {
  const player = usePlayer.getState();
  if (packet.positionMs > 0) {
    player.seek(packet.positionMs / 1000);
  }
  if (packet.isPlaying && player.status !== 'playing') {
    player.togglePlay();
  }

  // Reply CONFIRMED
  const confirmed: ConnectHandoffPacket = {
    ...packet,
    phase: 'CONFIRMED',
    targetDeviceId: packet.sourceDeviceId,
    sourceDeviceId: useConnect.getState().deviceId,
  };
  broadcastToRelay('handoff', confirmed);
}

function handleIncomingControl(cmd: ConnectControlCommand) {
  const player = usePlayer.getState();
  switch (cmd.action) {
    case 'PLAY':
      if (player.status !== 'playing') player.togglePlay();
      break;
    case 'PAUSE':
      if (player.status === 'playing') player.togglePlay();
      break;
    case 'TOGGLE':
      player.togglePlay();
      break;
    case 'NEXT':
      player.next();
      break;
    case 'PREV':
      player.previous();
      break;
    case 'SEEK':
      if (typeof cmd.positionMs === 'number') player.seek(cmd.positionMs / 1000);
      break;
    case 'VOLUME':
      if (typeof cmd.volume === 'number') player.setVolume(cmd.volume);
      break;
    case 'QUERY_STATUS': {
      const nowPlaying = player.nowPlaying;
      const status: ConnectDeviceStatus = {
        deviceId: useConnect.getState().deviceId,
        deviceName: useConnect.getState().deviceName,
        deviceType: 'DESKTOP',
        isPlaying: player.status === 'playing',
        track: nowPlaying
          ? {
              videoId: nowPlaying.videoId,
              title: nowPlaying.title,
              artist: nowPlaying.artist,
              thumbnailUrl: nowPlaying.artworkUrl,
              durationText: `${Math.floor(nowPlaying.durationSec / 60)}:${String(Math.floor(nowPlaying.durationSec % 60)).padStart(2, '0')}`,
            }
          : null,
        positionMs: Math.round(getPlayhead() ? (getPlayhead()?.sec ?? 0) * 1000 : 0),
        durationMs: nowPlaying ? nowPlaying.durationSec * 1000 : 0,
        volume: player.volume,
        playbackSpeed: 1.0,
        anchorMonotonicMs: performance.now(),
        protocolVersion: 2,
        activeSpeakerDeviceId: useConnect.getState().deviceId,
      };
      broadcastToRelay('status', status);
      break;
    }
  }
}

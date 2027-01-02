export const CONNECT_VERSION = 1;
export const CONNECT_DEFAULT_PORT = 47232;
export const CONNECT_PATH = '/connect';
export const CONNECT_QUEUE_AHEAD = 150;
export const CONNECT_QUEUE_BEHIND = 20;

const PORTABLE_ID_REGEX = /^[A-Za-z0-9_-]{11}$/;
export const isPortableTrackId = (id: string): boolean => PORTABLE_ID_REGEX.test(id);

export const shouldYieldToController = (controlledBy: string | undefined, ownDeviceId: string): boolean =>
  Boolean(controlledBy && controlledBy.trim() && controlledBy !== ownDeviceId);

export const parseCloudPairCodeInput = (raw: string): string | null => {
  const trimmed = raw.trim();
  const body =
    trimmed.toLowerCase().startsWith('raaga://') || trimmed.includes('code=')
      ? (trimmed.split('code=')[1] ?? '').split('&')[0] ?? ''
      : trimmed;
  const digits = body.replace(/\D/g, '');
  return digits.length === 6 ? digits : null;
};

export const resolveCloudServerUrls = (primaryRaw?: string | null, defaultUrl = 'https://raaga.astrionix.online'): string[] => {
  const urls: string[] = [];
  const add = (raw?: string | null) => {
    const cleaned = (raw ?? '').trim().replace(/\/+$/, '');
    if (!cleaned) return;
    const normalized = /^(https?|wss?):\/\//i.test(cleaned) ? cleaned : `https://${cleaned}`;
    if (!urls.includes(normalized)) urls.push(normalized);
  };
  add(primaryRaw);
  if (!urls.length) add(defaultUrl);
  return urls;
};

export type ConnectRepeatMode = 'off' | 'all' | 'one';

export interface ConnectTrack {
  id: string;
  title: string;
  artist?: string;
  artistId?: string;
  album?: string;
  albumId?: string;
  durationMs?: number;
  thumbnail?: string;
  explicit?: boolean;
  video?: boolean;
}

export interface ConnectAddon {
  url: string;
  name: string;
  kind?: 'addon' | 'module';
}

export interface HelloMessage {
  t: 'hello';
  v: number;
  id: string;
  name: string;
  platform: string;
  form: string;
  app?: string;
  nonce: string;
  known?: boolean;
}

export interface PairOfferMessage {
  t: 'pair';
  pub: string;
}

export interface ReadyMessage {
  t: 'ready';
  name?: string;
}

export interface ConnectErrorMessage {
  t: 'error';
  code: string;
  message?: string;
}

export interface PingMessage {
  t: 'ping';
  at: number;
}

export interface PongMessage {
  t: 'pong';
  at: number;
}

export interface StateMessage {
  t: 'state';
  active: boolean;
  playing: boolean;
  buffering?: boolean;
  ended?: boolean;
  track?: ConnectTrack;
  positionMs: number;
  durationMs: number;
  volume: number;
  repeat: ConnectRepeatMode;
  shuffle: boolean;
  rate: number;
  controlledBy?: string;
}

export interface QueueMessage {
  t: 'queue';
  tracks: ConnectTrack[];
  index: number;
}

export interface LoadMessage {
  t: 'load';
  tracks: ConnectTrack[];
  index: number;
  positionMs: number;
  playing: boolean;
  repeat?: ConnectRepeatMode;
  shuffle?: boolean;
}

export interface ControlMessage {
  t: 'control';
  action:
    | 'play'
    | 'pause'
    | 'stop'
    | 'seek'
    | 'next'
    | 'previous'
    | 'jump'
    | 'volume'
    | 'repeat'
    | 'shuffle'
    | 'autoplay';
  positionMs?: number;
  id?: string;
  index?: number;
  volume?: number;
  repeat?: ConnectRepeatMode;
  shuffle?: boolean;
  autoplay?: boolean;
}

export interface ReleaseMessage {
  t: 'release';
  stop?: boolean;
}

export interface DeviceInfoMessage {
  t: 'device';
  name: string;
}

export interface AddonsRequestMessage {
  t: 'addonsRequest';
}

export interface AddonsMessage {
  t: 'addons';
  addons: ConnectAddon[];
}

export interface FavoriteMessage {
  t: 'favorite';
  id: string;
  liked: boolean;
}

export type ConnectMessage =
  | HelloMessage
  | PairOfferMessage
  | ReadyMessage
  | ConnectErrorMessage
  | PingMessage
  | PongMessage
  | StateMessage
  | QueueMessage
  | LoadMessage
  | ControlMessage
  | ReleaseMessage
  | DeviceInfoMessage
  | AddonsRequestMessage
  | AddonsMessage
  | FavoriteMessage;

export interface PairedDevice {
  id: string;
  name: string;
  platform: string;
  form: string;
  /** Base64-encoded 32-byte pairing key from ECDH + HKDF. */
  key: string;
  pairedAt: number;
  host: string;
  port: number;
}

export type PairingStatus = 'idle' | 'connecting' | 'waiting' | 'paired' | 'declined' | 'failed';

export interface OutgoingPairingState {
  status: PairingStatus;
  host: string;
  port: number;
  name?: string;
  code?: string;
  message?: string;
}

export interface IncomingPairingRequest {
  name: string;
  platform: string;
  form: string;
  code: string;
}

export interface CloudPeerMeta {
  id: string;
  name: string;
  platform: string;
  form: string;
  app?: string;
}

export const CONNECT_VERSION = 1;
export const CONNECT_DEFAULT_PORT = 47231;
export const CONNECT_PATH = '/connect';
export const CONNECT_QUEUE_AHEAD = 150;
export const CONNECT_QUEUE_BEHIND = 20;

const PORTABLE_ID_REGEX = /^[A-Za-z0-9_-]{11}$/;
export const isPortableTrackId = (id: string): boolean => PORTABLE_ID_REGEX.test(id);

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
}

export interface PairedDevice {
  id: string;
  name: string;
  type: ConnectDeviceType;
  pairedAt: number;
}

export interface ConnectPairRequest {
  code: string;
  fromDevice: ConnectDevice;
  timestamp: number;
}

export interface ConnectPairResponse {
  code: string;
  success: boolean;
  targetDeviceId: string;
  syncKey?: string | null;
  device?: ConnectDevice | null;
}


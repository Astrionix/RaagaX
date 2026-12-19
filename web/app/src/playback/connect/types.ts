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
  type: ConnectDeviceType;
  host: string;
  port: number;
  lastSeenTimestamp: number;
  isCloud: boolean;
}

export type HandoffPhase = 'PREPARE' | 'READY' | 'COMMIT' | 'CONFIRMED' | 'ABORT';

export interface ConnectHandoffPacket {
  handoffId: string;
  phase: HandoffPhase;
  protocolVersion: number;
  sessionId: string;
  sourceDeviceId: string;
  sourceDeviceName: string;
  targetDeviceId: string;
  track?: ConnectTrack | null;
  positionMs: number;
  isPlaying: boolean;
  volume?: number | null;
  queue: ConnectTrack[];
  queueIndex: number;
  scheduledStartEpochMs?: number | null;
  bufferReadyDurationMs: number;
  errorCode?: string | null;
  errorMessage?: string | null;
  timestampMs: number;
  syncKey?: string | null;
}

export interface ConnectControlCommand {
  action: 'PLAY' | 'PAUSE' | 'TOGGLE' | 'NEXT' | 'PREV' | 'SEEK' | 'VOLUME' | 'SPEED' | 'QUERY_STATUS';
  positionMs?: number | null;
  volume?: number | null;
  playbackSpeed?: number | null;
  targetDeviceId: string;
  commandId: string;
  seq: number;
  protocolVersion: number;
  sessionId?: string | null;
  senderDeviceId: string;
  syncKey?: string | null;
}

export interface ConnectDeviceStatus {
  deviceId: string;
  deviceName: string;
  deviceType: ConnectDeviceType;
  isPlaying: boolean;
  track?: ConnectTrack | null;
  positionMs: number;
  durationMs: number;
  volume: number;
  playbackSpeed: number;
  anchorMonotonicMs: number;
  protocolVersion: number;
  sessionId?: string | null;
  activeSpeakerDeviceId?: string | null;
  localReceiptMonotonicMs?: number;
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


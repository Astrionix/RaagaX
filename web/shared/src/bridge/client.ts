import {
  BRIDGE_CHANNEL,
  BRIDGE_PROTOCOL,
  CONNECT_PORT,
  EVENTS_PORT,
  isBridgeEventMessage,
  isBridgeResponse,
  type BridgeError,
  type BridgeEvent,
  type BridgeMethod,
  type BridgeRequest,
  type BridgeResponse,
  type ConnectPortClientMessage,
  type ConnectPortServerMessage,
  type ParamsOf,
  type ResultOf,
} from './protocol';

/** Minimal WebSocket-compatible handle backed either by native `WebSocket` or an extension port tunnel. */
export interface BridgeSocket {
  readyState: number;
  send(data: string | Uint8Array<ArrayBuffer>): void;
  close(code?: number, reason?: string): void;
  onopen: (() => void) | null;
  onmessage: ((data: string | ArrayBuffer) => void) | null;
  onerror: ((reason: string) => void) | null;
  onclose: ((code: number, reason: string) => void) | null;
}

/**
 * Page-side bridge. Two transports behind one call (prompt §4.2):
 *
 * - **Chromium**: `externally_connectable` lets the page message the extension
 *   directly with `chrome.runtime.sendMessage(extensionId, …)`. Chrome only
 *   exposes `chrome.runtime` to a page when some installed extension lists the
 *   page's origin, so its absence already means "not installed".
 * - **Firefox** has no `externally_connectable` for web pages. A content script
 *   on our origin relays `window.postMessage` ↔ `runtime.sendMessage`.
 */
export interface Bridge {
  readonly transport: 'external' | 'relay';
  call<M extends BridgeMethod>(method: M, params: ParamsOf<M>, options?: CallOptions): Promise<ResultOf<M>>;
  /**
   * The extension's pushes (auth changes now, Discord status later). Returns
   * the unsubscribe. Delivery is best effort: an MV3 worker that sleeps drops
   * its ports, so callers still re-read state when the tab regains focus.
   */
  subscribe(listener: (event: BridgeEvent) => void): () => void;
  /** Opens a LAN Raaga Connect WebSocket via the extension worker (bypasses HTTPS mixed content). */
  openSocket?(url: string): BridgeSocket | null;
}

export interface CallOptions {
  timeoutMs?: number;
  signal?: AbortSignal;
}

export class BridgeCallError extends Error {
  readonly code: BridgeError['code'] | 'timeout' | 'unavailable';

  constructor(code: BridgeCallError['code'], message: string) {
    super(message);
    this.name = 'BridgeCallError';
    this.code = code;
  }
}

const DEFAULT_TIMEOUT_MS = 30_000;

let nextId = 0;
const newId = () => `${Date.now().toString(36)}-${(nextId++).toString(36)}`;

function envelope<M extends BridgeMethod>(method: M, params: ParamsOf<M>): BridgeRequest<M> {
  return { channel: BRIDGE_CHANNEL, protocol: BRIDGE_PROTOCOL, direction: 'to-extension', id: newId(), method, params };
}

function unwrap<M extends BridgeMethod>(response: BridgeResponse<M>): ResultOf<M> {
  if (response.ok) return response.result;
  throw new BridgeCallError(response.error.code, response.error.message);
}

/**
 * Runs `start`, settling with its result unless the timeout or the abort
 * signal fires first. `start` receives `settle` and returns a cleanup.
 */
function withDeadline<T>(
  options: CallOptions | undefined,
  start: (settle: (outcome: { value: T } | { error: unknown }) => void) => () => void,
): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    let done = false;
    let cleanup = () => {};
    const finish = (outcome: { value: T } | { error: unknown }) => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      options?.signal?.removeEventListener('abort', onAbort);
      cleanup();
      if ('value' in outcome) resolve(outcome.value);
      else reject(outcome.error);
    };
    const timeoutMs = options?.timeoutMs ?? DEFAULT_TIMEOUT_MS;
    const timer = setTimeout(
      () => finish({ error: new BridgeCallError('timeout', `No answer from the extension within ${timeoutMs} ms`) }),
      timeoutMs,
    );
    const onAbort = () => finish({ error: options?.signal?.reason ?? new DOMException('Aborted', 'AbortError') });
    if (options?.signal?.aborted) return onAbort();
    options?.signal?.addEventListener('abort', onAbort, { once: true });
    cleanup = start(finish);
  });
}

// ---- Chromium: externally_connectable ---------------------------------------

interface ChromePortLike {
  postMessage?(message: unknown): void;
  onMessage: { addListener(listener: (message: unknown) => void): void };
  onDisconnect: { addListener(listener: () => void): void };
  disconnect(): void;
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

function base64ToArrayBuffer(base64: string): ArrayBuffer {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes.buffer;
}

interface ChromeRuntimeLike {
  sendMessage(extensionId: string, message: unknown, callback: (response: unknown) => void): void;
  connect?(extensionId: string, info: { name: string }): ChromePortLike;
  readonly lastError?: { message?: string } | undefined;
}

/** How long a dropped event port waits before reconnecting, while the page is visible. */
const RECONNECT_MS = 2000;

/**
 * Keeps one event port open while subscribed. When the worker drops it (it
 * sleeps after ~30 s idle), it reconnects, but only while the page is
 * visible: a background tab shouldn't keep waking the extension.
 */
function keepPortOpen(open: () => ChromePortLike | null, listener: (event: BridgeEvent) => void): () => void {
  let port: ChromePortLike | null = null;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let stopped = false;

  const connect = () => {
    if (stopped || port) return;
    if (typeof document !== 'undefined' && document.hidden) return; // resumed by visibilitychange
    port = open();
    if (!port) return;
    port.onMessage.addListener((message) => {
      const event = message as BridgeEvent | null;
      if (event && typeof event === 'object' && typeof event.event === 'string') listener(event);
    });
    port.onDisconnect.addListener(() => {
      // Reading lastError marks the drop as handled (Chrome logs it otherwise).
      void (globalThis as { chrome?: { runtime?: { lastError?: unknown } } }).chrome?.runtime?.lastError;
      port = null;
      if (!stopped) timer = setTimeout(connect, RECONNECT_MS);
    });
  };
  const onVisible = () => {
    if (!document.hidden) connect();
  };

  connect();
  if (typeof document !== 'undefined') document.addEventListener('visibilitychange', onVisible);
  return () => {
    stopped = true;
    clearTimeout(timer);
    if (typeof document !== 'undefined') document.removeEventListener('visibilitychange', onVisible);
    port?.disconnect();
    port = null;
  };
}

function chromeRuntime(): ChromeRuntimeLike | null {
  const runtime = (globalThis as { chrome?: { runtime?: Partial<ChromeRuntimeLike> } }).chrome?.runtime;
  return typeof runtime?.sendMessage === 'function' ? (runtime as ChromeRuntimeLike) : null;
}

export function externalBridge(extensionId: string): Bridge | null {
  const runtime = chromeRuntime();
  if (!runtime || !extensionId) return null;
  return {
    transport: 'external',
    call(method, params, options) {
      const request = envelope(method, params);
      return withDeadline(options, (settle) => {
        runtime.sendMessage(extensionId, request, (response) => {
          // Reading lastError is what tells Chrome the failure was handled.
          const failure = runtime.lastError?.message;
          if (failure) return settle({ error: new BridgeCallError('unavailable', failure) });
          if (!isBridgeResponse(response) || response.id !== request.id) {
            return settle({ error: new BridgeCallError('protocol', 'Malformed response from the extension') });
          }
          try {
            settle({ value: unwrap(response as BridgeResponse<typeof method>) });
          } catch (error) {
            settle({ error });
          }
        });
        return () => {};
      });
    },
    subscribe(listener) {
      return keepPortOpen(() => {
        try {
          return runtime.connect?.(extensionId, { name: EVENTS_PORT }) ?? null;
        } catch {
          return null;
        }
      }, listener);
    },
    openSocket(url) {
      if (!runtime.connect) return null;
      let port: ChromePortLike;
      try {
        port = runtime.connect(extensionId, { name: CONNECT_PORT });
      } catch {
        return null;
      }
      let opened = false;
      let closed = false;
      const socket: BridgeSocket = {
        readyState: 0,
        onopen: null,
        onmessage: null,
        onerror: null,
        onclose: null,
        send(data) {
          if (socket.readyState !== 1) return;
          const msg: ConnectPortClientMessage =
            typeof data === 'string'
              ? { t: 'send', encoding: 'text', data }
              : { t: 'send', encoding: 'base64', data: bytesToBase64(data) };
          try {
            port.postMessage?.(msg);
          } catch {}
        },
        close(code, reason) {
          if (closed) return;
          closed = true;
          socket.readyState = 3;
          try {
            const msg: ConnectPortClientMessage = { t: 'close', ...(code !== undefined && { code }), ...(reason && { reason }) };
            port.postMessage?.(msg);
          } catch {}
          try {
            port.disconnect();
          } catch {}
          socket.onclose?.(code ?? 1000, reason ?? 'closed');
        },
      };

      const closeFromRemote = (code = 1006, reason = 'closed') => {
        if (closed) return;
        closed = true;
        socket.readyState = 3;
        if (!opened) socket.onerror?.(reason);
        socket.onclose?.(code, reason);
        try {
          port.disconnect();
        } catch {}
      };

      port.onMessage.addListener((raw) => {
        const msg = raw as ConnectPortServerMessage | null;
        if (!msg || typeof msg !== 'object') return;
        if (msg.t === 'opened') {
          if (closed) return;
          opened = true;
          socket.readyState = 1;
          socket.onopen?.();
        } else if (msg.t === 'message') {
          if (closed) return;
          socket.onmessage?.(msg.encoding === 'base64' ? base64ToArrayBuffer(msg.data) : msg.data);
        } else if (msg.t === 'closed') {
          closeFromRemote(msg.code ?? 1006, msg.reason ?? 'closed');
        }
      });

      port.onDisconnect.addListener(() => {
        const lastError = runtime.lastError?.message;
        closeFromRemote(1006, lastError || 'Extension port disconnected');
      });

      try {
        const openMsg: ConnectPortClientMessage = { t: 'open', url };
        port.postMessage?.(openMsg);
      } catch (err) {
        closeFromRemote(1006, err instanceof Error ? err.message : String(err));
      }
      return socket;
    },
  };
}

// ---- Firefox: content-script relay over window.postMessage --------------------

export function relayBridge(target: Window = window): Bridge {
  return {
    transport: 'relay',
    call(method, params, options) {
      const request = envelope(method, params);
      return withDeadline(options, (settle) => {
        const onMessage = (event: MessageEvent) => {
          // Only our own window, and only replies addressed to this request.
          if (event.source !== target || event.origin !== target.location.origin) return;
          if (!isBridgeResponse(event.data) || event.data.id !== request.id) return;
          try {
            settle({ value: unwrap(event.data as BridgeResponse<typeof method>) });
          } catch (error) {
            settle({ error });
          }
        };
        target.addEventListener('message', onMessage);
        target.postMessage(request, target.location.origin);
        return () => target.removeEventListener('message', onMessage);
      });
    },
    subscribe(listener) {
      // The relay content script holds the port and forwards each push.
      const onMessage = (event: MessageEvent) => {
        if (event.source !== target || event.origin !== target.location.origin) return;
        if (isBridgeEventMessage(event.data)) listener(event.data.payload);
      };
      target.addEventListener('message', onMessage);
      return () => target.removeEventListener('message', onMessage);
    },
  };
}

// ---- Detection ----------------------------------------------------------------

export interface DetectedExtension {
  bridge: Bridge;
  info: ResultOf<'ping'>;
}

export interface DetectOptions {
  /** The Chromium extension id (fixed by the manifest `key` in development). */
  chromiumExtensionId?: string | undefined;
  /** How long to wait for a `ping` answer on each transport. */
  timeoutMs?: number;
}

/**
 * Finds the extension by pinging it: the external transport first when Chrome
 * exposes one, then the relay. Resolves `null` when nothing answers.
 */
export async function detectExtension(options: DetectOptions = {}): Promise<DetectedExtension | null> {
  const timeoutMs = options.timeoutMs ?? 1500;
  const candidates: Bridge[] = [];
  const external = options.chromiumExtensionId ? externalBridge(options.chromiumExtensionId) : null;
  if (external) candidates.push(external);
  if (typeof window !== 'undefined') candidates.push(relayBridge(window));

  for (const bridge of candidates) {
    try {
      const info = await bridge.call('ping', {}, { timeoutMs });
      return { bridge, info };
    } catch {
      // Not on this transport; try the next.
    }
  }
  return null;
}

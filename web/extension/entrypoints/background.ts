import {
  BRIDGE_PROTOCOL,
  CONNECT_PORT,
  errorResponse,
  EVENTS_PORT,
  isBridgeRequest,
  okResponse,
  type BridgeErrorCode,
  type BridgeEvent,
  type BridgeRequest,
  type BridgeResponse,
  type Capability,
  type ConnectPortClientMessage,
  type ConnectPortServerMessage,
  type HttpRequest,
  type HttpResponse,
} from '@raaga/shared/bridge';
import * as discord from '../lib/discord';
import { grantedOrigins, lyricsFetch, requestOrigins } from '../lib/lyricsFetch';
import { installLosslessFetchRule, installRules } from '../lib/rules';
import { authState, invalidateAccounts, isSessionCookie, selectChannel, setConnected } from '../lib/ytAuth';
import * as spotify from '../lib/spotify';
import { ytFetch } from '../lib/ytFetch';

declare const __SITE_ORIGINS__: string[];

/** Exact origins (port included) allowed to talk to the extension: the site's, and the popup's. */
const ALLOWED_ORIGINS = new Set(__SITE_ORIGINS__);
const OWN_ORIGIN = new URL(browser.runtime.getURL('/')).origin;

/** Grows as each phase lands its methods; Discord only in builds that include it. */
const CAPABILITIES: Capability[] = [
  'yt',
  'yt.auth',
  'yt.stats',
  'addon',
  'lyrics',
  'spotify',
  'lossless',
  ...(discord.AVAILABLE ? (['discord'] as const) : []),
  ...(import.meta.env.FIREFOX ? [] : (['connect'] as const)),
];

function toBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

function fromBase64(base64: string): Uint8Array<ArrayBuffer> {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function originOf(sender: Browser.runtime.MessageSender): string | null {
  if (sender.origin) return sender.origin;
  try {
    return sender.url ? new URL(sender.url).origin : null;
  } catch {
    return null;
  }
}

function allowed(sender: Browser.runtime.MessageSender): boolean {
  const origin = originOf(sender);
  return !!origin && (ALLOWED_ORIGINS.has(origin) || (origin === OWN_ORIGIN && sender.id === browser.runtime.id));
}

function failure(id: string, error: unknown): BridgeResponse {
  const known = (error as { code?: string }).code;
  const code: BridgeErrorCode =
    error instanceof spotify.SpotifyAuthError
      ? 'unauthenticated'
      : known === 'forbidden' || known === 'unauthenticated' || known === 'permission'
      ? known
      : error instanceof TypeError
        ? 'network'
        : 'internal';
  return errorResponse(id, code, error instanceof Error ? error.message : String(error));
}

async function proxyHttpFetch(
  request: HttpRequest,
  timeoutMs: number,
  validate: (parsed: URL) => string | null,
): Promise<HttpResponse> {
  const parsed = new URL(request.url);
  const rejection = validate(parsed);
  if (rejection) {
    throw Object.assign(new Error(rejection), { code: 'forbidden' });
  }
  const reqBody =
    request.body === undefined
      ? undefined
      : request.bodyEncoding === 'base64'
        ? fromBase64(request.body)
        : request.body;
  const res = await fetch(parsed.toString(), {
    method: request.method ?? 'GET',
    headers: request.headers ?? {},
    ...(reqBody !== undefined && { body: reqBody }),
    credentials: 'omit',
    signal: AbortSignal.timeout(timeoutMs),
  });
  const respHeaders: Record<string, string> = {};
  res.headers.forEach((v, k) => {
    respHeaders[k] = v;
  });
  const type = res.headers.get('content-type') ?? '';
  const textual = /json|text|javascript|xml|html|svg/.test(type) || !type;
  return {
    status: res.status,
    headers: respHeaders,
    body: textual ? await res.text() : toBase64(new Uint8Array(await res.arrayBuffer())),
    bodyEncoding: textual ? 'text' : 'base64',
    url: res.url,
  };
}

const LOSSLESS_ALLOWED_HOSTS = new Set(['api.zarz.moe', 'auth.tidal.com', 'tidal.com', 'www.qobuz.com']);

async function handle(request: BridgeRequest): Promise<BridgeResponse> {
  if (request.protocol !== BRIDGE_PROTOCOL) {
    return errorResponse(
      request.id,
      'protocol',
      `The page speaks bridge protocol ${request.protocol}; this extension speaks ${BRIDGE_PROTOCOL}. Update whichever is older.`,
    );
  }
  try {
    switch (request.method) {
      case 'ping':
        return okResponse<'ping'>(request.id, {
          version: browser.runtime.getManifest().version,
          protocol: BRIDGE_PROTOCOL,
          browser: import.meta.env.FIREFOX ? 'firefox' : 'chromium',
          capabilities: CAPABILITIES,
        });
      case 'yt.fetch':
        return okResponse<'yt.fetch'>(request.id, await ytFetch((request as BridgeRequest<'yt.fetch'>).params));
      case 'yt.authState':
        return okResponse<'yt.authState'>(
          request.id,
          await authState((request as BridgeRequest<'yt.authState'>).params.refresh === true),
        );
      case 'yt.selectChannel': {
        const state = await selectChannel((request as BridgeRequest<'yt.selectChannel'>).params.channelId);
        broadcast({ event: 'yt.authState', data: state });
        return okResponse<'yt.selectChannel'>(request.id, state);
      }
      case 'yt.setConnected': {
        const state = await setConnected((request as BridgeRequest<'yt.setConnected'>).params.connected === true);
        broadcast({ event: 'yt.authState', data: state });
        return okResponse<'yt.setConnected'>(request.id, state);
      }
      case 'lyrics.fetch':
        return okResponse<'lyrics.fetch'>(request.id, await lyricsFetch((request as BridgeRequest<'lyrics.fetch'>).params));
      case 'lyrics.permissions':
        return okResponse<'lyrics.permissions'>(request.id, {
          granted: await grantedOrigins((request as BridgeRequest<'lyrics.permissions'>).params.origins ?? []),
        });
      case 'lyrics.requestPermissions':
        await requestOrigins((request as BridgeRequest<'lyrics.requestPermissions'>).params.origins ?? []);
        return okResponse<'lyrics.requestPermissions'>(request.id, {});
      case 'addon.fetch':
        return okResponse<'addon.fetch'>(
          request.id,
          await proxyHttpFetch(
            (request as BridgeRequest<'addon.fetch'>).params,
            20_000,
            (parsed) =>
              parsed.protocol === 'http:' || parsed.protocol === 'https:'
                ? null
                : `addon.fetch doesn't serve ${parsed.protocol}`,
          ),
        );
      case 'lossless.fetch': {
        await installLosslessFetchRule();
        return okResponse<'lossless.fetch'>(
          request.id,
          await proxyHttpFetch(
            (request as BridgeRequest<'lossless.fetch'>).params,
            30_000,
            (parsed) =>
              parsed.protocol === 'https:' && LOSSLESS_ALLOWED_HOSTS.has(parsed.hostname)
                ? null
                : `lossless.fetch doesn't serve ${parsed.origin}`,
          ),
        );
      }
      case 'spotify.authState': {
        if ((request as BridgeRequest<'spotify.authState'>).params.refresh) spotify.invalidateSession();
        return okResponse<'spotify.authState'>(request.id, await spotify.authState());
      }
      case 'spotify.setConnected': {
        const state = await spotify.setConnected((request as BridgeRequest<'spotify.setConnected'>).params.connected === true);
        broadcast({ event: 'spotify.authState', data: state });
        return okResponse<'spotify.setConnected'>(request.id, state);
      }
      case 'spotify.signIn':
        await browser.tabs.create({ url: 'https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F' });
        return okResponse<'spotify.signIn'>(request.id, {});
      case 'spotify.playlists': {
        const { offset } = (request as BridgeRequest<'spotify.playlists'>).params;
        return okResponse<'spotify.playlists'>(request.id, await spotify.playlists(offset ?? 0));
      }
      case 'spotify.tracks': {
        const { playlistId, offset } = (request as BridgeRequest<'spotify.tracks'>).params;
        return okResponse<'spotify.tracks'>(request.id, await spotify.tracks(playlistId, offset ?? 0));
      }
      case 'spotify.playlist':
        return okResponse<'spotify.playlist'>(
          request.id,
          await spotify.playlistInfo((request as BridgeRequest<'spotify.playlist'>).params.playlistId),
        );
      case 'spotify.searchTracks':
        return okResponse<'spotify.searchTracks'>(
          request.id,
          await spotify.searchTracks((request as BridgeRequest<'spotify.searchTracks'>).params.query),
        );
      case 'spotify.canvas':
        return okResponse<'spotify.canvas'>(request.id, {
          url: await spotify.canvas((request as BridgeRequest<'spotify.canvas'>).params.trackId),
        });
      case 'discord.state':
        return okResponse<'discord.state'>(request.id, await discord.discordState());
      case 'discord.connect':
        if (!discord.AVAILABLE) return errorResponse(request.id, 'unsupported', 'This build of the extension leaves Discord out.');
        await discord.openConnectPage();
        return okResponse<'discord.connect'>(request.id, {});
      case 'discord.disconnect':
        return okResponse<'discord.disconnect'>(request.id, await discord.disconnect());
      case 'discord.setEnabled':
        return okResponse<'discord.setEnabled'>(
          request.id,
          await discord.setEnabled((request as BridgeRequest<'discord.setEnabled'>).params.enabled === true),
        );
      case 'discord.presence': {
        const { track, options } = (request as BridgeRequest<'discord.presence'>).params;
        await discord.setPresence(track, options);
        return okResponse<'discord.presence'>(request.id, {});
      }
      default:
        return errorResponse(request.id, 'unsupported', `${request.method} isn't available in this version of the extension.`);
    }
  } catch (error) {
    return failure(request.id, error);
  }
}

/**
 * One entry point for both transports: validates the envelope and the
 * sender's origin, then answers through `sendResponse`.
 */
function listener(
  message: unknown,
  sender: Browser.runtime.MessageSender,
  sendResponse: (response: BridgeResponse) => void,
): boolean {
  if (!isBridgeRequest(message)) return false;
  if (!allowed(sender)) {
    sendResponse(errorResponse(message.id, 'forbidden', `Origin ${originOf(sender) ?? 'unknown'} isn't allowed.`));
    return false;
  }
  handle(message)
    .catch((error: unknown) => errorResponse(message.id, 'internal', String(error)))
    .then(sendResponse);
  return true; // answering asynchronously
}

// ---- Event ports (Bridge.subscribe) -------------------------------------------

const ports = new Set<Browser.runtime.Port>();

function broadcast(event: BridgeEvent): void {
  for (const port of ports) {
    try {
      port.postMessage(event);
    } catch {
      ports.delete(port);
    }
  }
}

function acceptEventsPort(port: Browser.runtime.Port): void {
  if (!port.sender || !allowed(port.sender)) {
    port.disconnect();
    return;
  }
  ports.add(port);
  port.onDisconnect.addListener(() => {
    ports.delete(port);
    // A hidden tab's port can drop and come back; only a lasting silence means the player is gone.
    clearTimeout(lastPortTimer);
    if (!ports.size) lastPortTimer = setTimeout(() => !ports.size && discord.allPagesClosed(), 30_000);
  });
}

function isAllowedConnectUrl(raw: string): URL | null {
  try {
    const parsed = new URL(raw);
    if (parsed.protocol !== 'ws:' && parsed.protocol !== 'wss:') return null;
    if (parsed.pathname !== '/connect') return null;
    if (!parsed.hostname) return null;
    return parsed;
  } catch {
    return null;
  }
}

function acceptConnectPort(port: Browser.runtime.Port): void {
  if (!port.sender || !allowed(port.sender)) {
    port.disconnect();
    return;
  }
  let ws: WebSocket | null = null;
  let openTimer: ReturnType<typeof setTimeout> | undefined;
  let disconnected = false;

  const post = (msg: ConnectPortServerMessage) => {
    if (disconnected) return;
    try {
      port.postMessage(msg);
    } catch {}
  };

  const cleanup = (code?: number, reason?: string) => {
    clearTimeout(openTimer);
    openTimer = undefined;
    if (ws) {
      const sock = ws;
      ws = null;
      sock.onopen = null;
      sock.onmessage = null;
      sock.onerror = null;
      sock.onclose = null;
      try {
        if (sock.readyState === WebSocket.CONNECTING || sock.readyState === WebSocket.OPEN) {
          sock.close(code ?? 1000, reason ?? 'bye');
        }
      } catch {}
    }
  };

  port.onDisconnect.addListener(() => {
    disconnected = true;
    cleanup(1000, 'bye');
  });

  port.onMessage.addListener((raw) => {
    const msg = raw as ConnectPortClientMessage | null;
    if (!msg || typeof msg !== 'object') return;
    if (msg.t === 'open') {
      if (ws) return;
      const target = isAllowedConnectUrl(msg.url);
      if (!target) {
        post({ t: 'closed', code: 1008, reason: 'Blocked Connect target URL' });
        port.disconnect();
        return;
      }
      try {
        const sock = new WebSocket(target.toString());
        sock.binaryType = 'arraybuffer';
        ws = sock;
        let opened = false;
        openTimer = setTimeout(() => {
          if (!opened) {
            post({ t: 'closed', code: 1006, reason: 'Connection timed out' });
            cleanup(1000, 'timeout');
            try {
              port.disconnect();
            } catch {}
          }
        }, 5_000);
        sock.onopen = () => {
          opened = true;
          clearTimeout(openTimer);
          openTimer = undefined;
          post({ t: 'opened' });
        };
        sock.onmessage = (event) => {
          if (typeof event.data === 'string') {
            post({ t: 'message', encoding: 'text', data: event.data });
          } else if (event.data instanceof ArrayBuffer) {
            post({ t: 'message', encoding: 'base64', data: toBase64(new Uint8Array(event.data)) });
          }
        };
        sock.onerror = () => {
          if (!opened) {
            post({ t: 'closed', code: 1006, reason: `WebSocket connection failed (${target.host})` });
            cleanup();
            try {
              port.disconnect();
            } catch {}
          }
        };
        sock.onclose = (event) => {
          post({ t: 'closed', code: event.code, reason: event.reason || String(event.code) });
          cleanup();
          try {
            port.disconnect();
          } catch {}
        };
      } catch (err) {
        post({ t: 'closed', code: 1006, reason: err instanceof Error ? err.message : String(err) });
        port.disconnect();
      }
      return;
    }
    if (msg.t === 'send') {
      if (!ws || ws.readyState !== WebSocket.OPEN) return;
      ws.send(msg.encoding === 'base64' ? fromBase64(msg.data) : msg.data);
      return;
    }
    if (msg.t === 'close') {
      cleanup(msg.code ?? 1000, msg.reason ?? 'bye');
      try {
        port.disconnect();
      } catch {}
    }
  });
}

function acceptPort(port: Browser.runtime.Port): void {
  if (port.name === EVENTS_PORT) {
    acceptEventsPort(port);
    return;
  }
  if (port.name === CONNECT_PORT) {
    acceptConnectPort(port);
    return;
  }
  port.disconnect();
}

let lastPortTimer: ReturnType<typeof setTimeout> | undefined;

/** A sign-in or sign-out elsewhere in the browser: re-read the accounts and tell the open pages. */
let cookieTimer: ReturnType<typeof setTimeout> | undefined;
let spotifyCookieTimer: ReturnType<typeof setTimeout> | undefined;
function onCookieChanged({ cookie }: Browser.cookies.CookieChangeInfo): void {
  if (spotify.isSessionCookie(cookie)) {
    spotify.invalidateSession();
    clearTimeout(spotifyCookieTimer);
    spotifyCookieTimer = setTimeout(() => {
      spotify
        .authState()
        .then((data) => broadcast({ event: 'spotify.authState', data }))
        .catch((error: unknown) => console.warn('Raaga: reading the Spotify session failed', error));
    }, 1000);
    return;
  }
  if (!isSessionCookie(cookie)) return;
  invalidateAccounts();
  clearTimeout(cookieTimer);
  // Signing in sets several cookies in a burst; answer the last one.
  cookieTimer = setTimeout(() => {
    authState(true)
      .then((data) => broadcast({ event: 'yt.authState', data }))
      .catch((error: unknown) => console.warn('Raaga: reading the YouTube session failed', error));
  }, 1000);
}

export default defineBackground(() => {
  // Dynamic rules persist, but are rewritten on every install and startup so
  // an update that changes them never leaves stale ones behind.
  const refreshRules = () => {
    installRules(__SITE_ORIGINS__).catch((error: unknown) => console.error('Raaga: installing rules failed', error));
    installLosslessFetchRule().catch((error: unknown) => console.error('Raaga: installing lossless rules failed', error));
  };
  browser.runtime.onInstalled.addListener(refreshRules);
  browser.runtime.onStartup.addListener(refreshRules);

  // Chromium: the page itself, through externally_connectable.
  browser.runtime.onMessageExternal?.addListener(listener);
  browser.runtime.onConnectExternal?.addListener(acceptPort);

  // Firefox: the relay content script on the site's tab, and the popup in
  // both. Only the extension's own scripts can reach onMessage; the sender's
  // URL is the page's origin (or the popup's).
  browser.runtime.onMessage.addListener((message, sender, sendResponse) => {
    if (sender.id !== browser.runtime.id) return false;
    return listener(message, sender, sendResponse);
  });
  browser.runtime.onConnect.addListener((port) => {
    if (port.sender?.id !== browser.runtime.id) return port.disconnect();
    acceptPort(port);
  });

  browser.cookies.onChanged.addListener(onCookieChanged);

  // Discord's account is written by the connect page as well as here.
  discord.onDiscordState((data) => broadcast({ event: 'discord.state', data }));
  browser.storage.onChanged.addListener((changes, area) => {
    if (area !== 'local' || !Object.keys(changes).some((key) => key.startsWith('discord.'))) return;
    void discord.discordState().then((data) => broadcast({ event: 'discord.state', data }));
  });
});

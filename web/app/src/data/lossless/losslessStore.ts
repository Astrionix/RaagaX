import { create } from 'zustand';
import {
  LOSSLESS_PROVIDERS,
  losslessProviderById,
  type LosslessProvider,
  type LosslessProviderId,
} from './losslessProviders';
import { VerificationRequired, type ZarzSnapshot } from './zarzSession';

const ENABLED_STORAGE_KEY = 'raaga:lossless_enabled';
const CHECK_EVERY_MS = 5 * 60_000;
const GRANT_CHANNEL_NAME = 'raaga-lossless-grant';

export interface ProviderUiState extends ZarzSnapshot {
  enabled: boolean;
  verifying: boolean;
  renewing: boolean;
  blockedUrl: string | null;
  error: string | null;
}

type ProviderMap = Record<LosslessProviderId, ProviderUiState>;

function loadEnabledFlags(): Record<LosslessProviderId, boolean> {
  const defaults: Record<LosslessProviderId, boolean> = { tidal: false, qobuz: false };
  try {
    if (typeof localStorage === 'undefined') return defaults;
    const raw = localStorage.getItem(ENABLED_STORAGE_KEY);
    if (!raw) return defaults;
    const parsed = JSON.parse(raw) as Partial<Record<LosslessProviderId, unknown>>;
    return {
      tidal: parsed.tidal === true && losslessProviderById('tidal').session.verified,
      qobuz: parsed.qobuz === true && losslessProviderById('qobuz').session.verified,
    };
  } catch {
    return defaults;
  }
}

function saveEnabledFlags(providers: ProviderMap): void {
  try {
    if (typeof localStorage === 'undefined') return;
    localStorage.setItem(
      ENABLED_STORAGE_KEY,
      JSON.stringify({ tidal: providers.tidal.enabled, qobuz: providers.qobuz.enabled }),
    );
  } catch {
    // Ignore quota errors
  }
}

function makeInitialState(): ProviderMap {
  const enabled = loadEnabledFlags();
  return {
    tidal: {
      ...losslessProviderById('tidal').session.snapshot(),
      enabled: enabled.tidal,
      verifying: false,
      renewing: false,
      blockedUrl: null,
      error: null,
    },
    qobuz: {
      ...losslessProviderById('qobuz').session.snapshot(),
      enabled: enabled.qobuz,
      verifying: false,
      renewing: false,
      blockedUrl: null,
      error: null,
    },
  };
}

interface LosslessStoreState {
  providers: ProviderMap;
  syncFromSession(id: LosslessProviderId, snap: ZarzSnapshot): void;
  disableProvider(id: LosslessProviderId): void;
  verifyProvider(id: LosslessProviderId, popupWindow?: Window | null): Promise<void>;
  renewProvider(id: LosslessProviderId): Promise<void>;
  handleVerificationRequired(id: LosslessProviderId): void;
  getActiveProviders(): LosslessProvider[];
}

const activeVerifications = new Map<LosslessProviderId, () => void>();

export const useLosslessStore = create<LosslessStoreState>()((set, get) => ({
  providers: makeInitialState(),

  syncFromSession(id, snap) {
    set((state) => {
      const prev = state.providers[id];
      // A lost or unverified session switches the toggle off so UI never lies.
      const nextEnabled = snap.verified ? prev.enabled : false;
      const nextProviders: ProviderMap = {
        ...state.providers,
        [id]: {
          ...prev,
          ...snap,
          enabled: nextEnabled,
        },
      };
      if (nextEnabled !== prev.enabled) saveEnabledFlags(nextProviders);
      return { providers: nextProviders };
    });
  },

  disableProvider(id) {
    activeVerifications.get(id)?.();
    activeVerifications.delete(id);
    losslessProviderById(id).session.forget();
    set((state) => {
      const nextProviders: ProviderMap = {
        ...state.providers,
        [id]: {
          ...state.providers[id],
          ...losslessProviderById(id).session.snapshot(),
          enabled: false,
          verifying: false,
          blockedUrl: null,
          error: null,
        },
      };
      saveEnabledFlags(nextProviders);
      return { providers: nextProviders };
    });
  },

  async verifyProvider(id, preOpenedPopup = null) {
    const provider = losslessProviderById(id);
    activeVerifications.get(id)?.();

    // Matches Android LosslessSource.toggled: re-verifying drops any previous session first.
    provider.session.forget();
    set((state) => ({
      providers: {
        ...state.providers,
        [id]: {
          ...state.providers[id],
          ...provider.session.snapshot(),
          enabled: false,
          verifying: true,
          blockedUrl: null,
          error: null,
        },
      },
    }));

    let popup = preOpenedPopup;
    const setBusy = (patch: Partial<ProviderUiState>) => {
      set((state) => {
        const nextProviders: ProviderMap = {
          ...state.providers,
          [id]: { ...state.providers[id], ...provider.session.snapshot(), ...patch },
        };
        saveEnabledFlags(nextProviders);
        return { providers: nextProviders };
      });
    };

    try {
      const callback = `${window.location.origin}/lossless-callback`;
      const challengeUrl = await provider.session.verificationUrl(callback);
      if (!challengeUrl) {
        if (popup && !popup.closed) popup.close();
        setBusy({ enabled: provider.session.verified, verifying: false, blockedUrl: null, error: null });
        return;
      }

      if (!popup || popup.closed) {
        popup = window.open(challengeUrl, 'raaga-lossless-verify', 'width=520,height=760');
      } else {
        popup.location.href = challengeUrl;
      }

      if (!popup || popup.closed) {
        setBusy({
          enabled: false,
          verifying: false,
          blockedUrl: challengeUrl,
          error: 'Browser blocked the verification window. Click "Open check" below.',
        });
        return;
      }

      const grant = await awaitGrantFromWindow(id, popup);
      await provider.session.completeGrant(grant);
      if (!popup.closed) popup.close();
      setBusy({ enabled: provider.session.verified, verifying: false, blockedUrl: null, error: null });
    } catch (err) {
      if (popup && !popup.closed) popup.close();
      const message = err instanceof Error ? err.message : String(err);
      setBusy({
        enabled: false,
        verifying: false,
        error: message === 'Verification cancelled' ? null : message,
      });
    } finally {
      activeVerifications.delete(id);
    }
  },

  async renewProvider(id) {
    const provider = losslessProviderById(id);
    set((state) => ({
      providers: {
        ...state.providers,
        [id]: { ...state.providers[id], renewing: true, error: null },
      },
    }));
    try {
      const nextExpiry = await provider.session.renewNow();
      set((state) => ({
        providers: {
          ...state.providers,
          [id]: {
            ...state.providers[id],
            ...provider.session.snapshot(),
            renewing: false,
            error: nextExpiry ? null : 'Could not renew session automatically; turn on again if expired.',
          },
        },
      }));
    } catch (err) {
      set((state) => ({
        providers: {
          ...state.providers,
          [id]: {
            ...state.providers[id],
            ...provider.session.snapshot(),
            renewing: false,
            error: err instanceof Error ? err.message : String(err),
          },
        },
      }));
    }
  },

  handleVerificationRequired(id) {
    const provider = losslessProviderById(id);
    set((state) => {
      const nextProviders: ProviderMap = {
        ...state.providers,
        [id]: {
          ...state.providers[id],
          ...provider.session.snapshot(),
          enabled: false,
        },
      };
      saveEnabledFlags(nextProviders);
      return { providers: nextProviders };
    });
  },

  getActiveProviders() {
    const { providers } = get();
    return LOSSLESS_PROVIDERS.filter((p) => providers[p.id].enabled && p.session.verified);
  },
}));

function awaitGrantFromWindow(id: LosslessProviderId, popup: Window): Promise<string> {
  return new Promise<string>((resolve, reject) => {
    let settled = false;
    let channel: BroadcastChannel | null = null;
    let closeTimer: ReturnType<typeof setInterval> | null = null;
    let closeGraceTimer: ReturnType<typeof setTimeout> | null = null;

    const cleanup = () => {
      if (closeTimer !== null) clearInterval(closeTimer);
      if (closeGraceTimer !== null) clearTimeout(closeGraceTimer);
      window.removeEventListener('message', onMessage);
      channel?.close();
    };

    activeVerifications.set(id, () => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(new Error('Verification cancelled'));
    });

    const finish = (grant: string) => {
      if (settled) return;
      settled = true;
      cleanup();
      resolve(grant);
    };

    const fail = (err: Error) => {
      if (settled) return;
      settled = true;
      cleanup();
      reject(err);
    };

    const onMessage = (e: MessageEvent) => {
      const allowedOrigin = e.origin === 'https://api.zarz.moe' || e.origin === window.location.origin;
      if (!allowedOrigin || !e.data || typeof e.data !== 'object') return;
      const msg = e.data as { type?: unknown; grant?: unknown };
      if (msg.type === 'zarz_grant' && typeof msg.grant === 'string' && msg.grant.trim()) {
        finish(msg.grant.trim());
      }
    };
    window.addEventListener('message', onMessage);

    if (typeof BroadcastChannel !== 'undefined') {
      channel = new BroadcastChannel(GRANT_CHANNEL_NAME);
      channel.onmessage = (e) => {
        const msg = e.data as { type?: unknown; grant?: unknown } | null;
        if (msg?.type === 'zarz_grant' && typeof msg.grant === 'string' && msg.grant.trim()) {
          finish(msg.grant.trim());
        }
      };
    }

    closeTimer = setInterval(() => {
      if (settled) return;
      try {
        // Also inspect same-origin callback redirect if opener relation was severed.
        if (!popup.closed && popup.location?.origin === window.location.origin && popup.location.pathname === '/lossless-callback') {
          const grant = new URLSearchParams(popup.location.search).get('grant')?.trim();
          if (grant) {
            finish(grant);
            return;
          }
        }
      } catch {
        // Cross-origin while on api.zarz.moe challenge — expected.
      }
      if (popup.closed && closeGraceTimer === null) {
        // Give final postMessage / BroadcastChannel 450ms to flush before treating as cancelled.
        closeGraceTimer = setTimeout(() => fail(new Error('Verification cancelled')), 450);
      }
    }, 350);
  });
}

// Subscribe store to each provider's ZarzSession state changes and run background renewal timer.
for (const provider of LOSSLESS_PROVIDERS) {
  provider.session.subscribe((snap) => {
    useLosslessStore.getState().syncFromSession(provider.id, snap);
  });
}

if (typeof window !== 'undefined') {
  setInterval(() => {
    for (const provider of LOSSLESS_PROVIDERS) {
      if (provider.session.verified) {
        void provider.session.renewOrCheck();
      }
    }
  }, CHECK_EVERY_MS);
}

export { VerificationRequired };

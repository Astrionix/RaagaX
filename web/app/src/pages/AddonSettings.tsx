import { AlertCircle, AudioLines, CheckCircle2, Disc3, ExternalLink, Globe, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { SiTidal } from 'react-icons/si';
import { PrefetchLink } from '@/components/PrefetchLink';
import { AddonClient, maskUrl } from '@/data/addon/addonClient';
import { useAddonStore } from '@/data/addon/addonStore';
import type { AddonSourceConfig, AddonTier } from '@/data/addon/types';
import type { LosslessProviderId } from '@/data/lossless/losslessProviders';
import { useLosslessStore, type ProviderUiState } from '@/data/lossless/losslessStore';
import { useExtension } from '@/extension/useExtension';
import { Select } from '@/components/Select';
import { settingsUi } from './settingsStyles';

function formatValidUntil(expiresAtMs: number | null): string | null {
  if (!expiresAtMs || !Number.isFinite(expiresAtMs)) return null;
  const remainingMin = Math.round((expiresAtMs - Date.now()) / 60_000);
  if (remainingMin <= 0) return null;
  if (remainingMin < 60) return `Valid for ${remainingMin}m`;
  const hh = String(Math.floor(remainingMin / 60));
  const mm = String(remainingMin % 60).padStart(2, '0');
  return `Valid for ${hh}h ${mm}m`;
}

function openBlankVerifyPopup(label: string): Window | null {
  const popup = window.open('about:blank', 'raaga-lossless-verify', 'width=520,height=760');
  if (!popup) return null;
  try {
    popup.document.write(
      `<!doctype html><title>Verify ${label} · Raaga</title><body style="margin:0;min-height:100vh;display:grid;place-items:center;background:#111;color:#f5f5f7;font:15px system-ui,sans-serif;text-align:center;padding:24px"><div><p style="font-weight:600;margin:0 0 8px">Preparing ${label} verification…</p><p style="color:#a1a1aa;margin:0;font-size:13px">Loading check from api.zarz.moe</p></div></body>`,
    );
    popup.document.close();
  } catch {
    // Ignore document write errors
  }
  return popup;
}

function providerStatusText(extState: 'checking' | 'missing' | 'outdated' | 'ready', state: ProviderUiState): string {
  if (extState === 'checking') return 'Checking extension…';
  if (extState === 'missing') return 'Needs the Raaga extension';
  if (extState === 'outdated') return 'Update Raaga extension to v0.4.8+';
  if (state.verifying) return 'Waiting for verification check…';
  if (state.error) return state.error;
  if (state.enabled && state.verified) {
    const valid = formatValidUntil(state.expiresAtMs);
    return valid ? `Verified · Lossless FLAC · ${valid}` : 'Verified · Lossless FLAC';
  }
  if (state.expired) return 'Verification expired · turn on again';
  return 'Up to 24-bit / 192 kHz · verifies when turned on';
}

const BUILT_IN_META: ReadonlyArray<{ id: LosslessProviderId; label: string; color: string; Icon: typeof SiTidal | typeof Disc3 }> = [
  { id: 'tidal', label: 'Tidal', color: '#000000', Icon: SiTidal },
  { id: 'qobuz', label: 'Qobuz', color: '#1d4ed8', Icon: Disc3 },
];

export function AddonSettings() {
  const extension = useExtension();
  const extState: 'checking' | 'missing' | 'outdated' | 'ready' =
    extension.state === 'checking'
      ? 'checking'
      : extension.state === 'missing'
        ? 'missing'
        : extension.extension.info.capabilities.includes('lossless')
          ? 'ready'
          : 'outdated';

  const losslessProviders = useLosslessStore((s) => s.providers);
  const disableLossless = useLosslessStore((s) => s.disableProvider);
  const verifyLossless = useLosslessStore((s) => s.verifyProvider);
  const renewLossless = useLosslessStore((s) => s.renewProvider);

  const addons = useAddonStore((s) => s.addons);
  const addAddon = useAddonStore((s) => s.addAddon);
  const removeAddon = useAddonStore((s) => s.removeAddon);
  const toggleAddon = useAddonStore((s) => s.toggleAddon);
  const setTier = useAddonStore((s) => s.setTier);

  const [inputUrl, setInputUrl] = useState('');
  const [inputName, setInputName] = useState('');
  const [testing, setTesting] = useState(false);
  const [status, setStatus] = useState<{ message: string; ok: boolean } | null>(null);

  const [pingingId, setPingingId] = useState<string | null>(null);
  const [pingResults, setPingResults] = useState<Record<string, { ok: boolean; message: string }>>({});

  const checkAddonHealth = async (addon: AddonSourceConfig) => {
    setPingingId(addon.id);
    const start = performance.now();
    try {
      const client = new AddonClient(addon.baseUrl);
      const manifest = await client.manifest();
      const latency = Math.round(performance.now() - start);
      setPingResults((prev) => ({
        ...prev,
        [addon.id]: {
          ok: true,
          message: `Online (${latency}ms) · ${manifest.name || manifest.id} · Search & Stream ready`,
        },
      }));
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      setPingResults((prev) => ({
        ...prev,
        [addon.id]: {
          ok: false,
          message: msg.includes('404')
            ? 'Server Offline (HTTP 404). Container may be stopped or path invalid.'
            : msg,
        },
      }));
    } finally {
      setPingingId(null);
    }
  };

  const handleAdd = async (e: React.FormEvent) => {
    e.preventDefault();
    const url = inputUrl.trim();
    if (!url) return;

    setTesting(true);
    setStatus(null);

    try {
      const added = await addAddon(url, inputName.trim() || undefined);
      setStatus({ message: `Connected to "${added.name}" successfully!`, ok: true });
      setInputUrl('');
      setInputName('');
    } catch (err) {
      setStatus({ message: err instanceof Error ? err.message : String(err), ok: false });
    } finally {
      setTesting(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Built-in Tidal & Qobuz Lossless Sources */}
      <div className="space-y-1.5">
        <div className={settingsUi.group}>
          {BUILT_IN_META.map(({ id, label, color, Icon }) => {
            const pState = losslessProviders[id];
            const checked = pState.enabled && pState.verified;
            const canToggle = extState === 'ready' && !pState.verifying;
            const statusText = providerStatusText(extState, pState);
            const showRenew = checked && extState === 'ready' && pState.expiresAtMs !== null;

            return (
              <div key={id} className={settingsUi.integration}>
                <span className={settingsUi.integrationIcon} style={{ backgroundColor: color }}>
                  <Icon size={14} />
                </span>
                <div className={settingsUi.rowText}>
                  <div className="flex items-center gap-2">
                    <span className={settingsUi.integrationName}>{label}</span>
                    {checked && (
                      <span className="inline-flex items-center gap-1 rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-mono font-semibold text-emerald-400">
                        <AudioLines className="size-2.5" />
                        LOSSLESS
                      </span>
                    )}
                  </div>
                  <span
                    className={`${settingsUi.rowDetail} ${pState.error || pState.expired ? 'text-amber-300' : ''}`}
                  >
                    {statusText}
                  </span>
                </div>
                <div className="flex items-center gap-2">
                  {(extState === 'missing' || extState === 'outdated') && (
                    <PrefetchLink to="/extension" className={`${settingsUi.inlineButton} ${settingsUi.inlineLink}`}>
                      {extState === 'outdated' ? 'Update' : 'Get Extension'}
                    </PrefetchLink>
                  )}
                  {pState.blockedUrl && extState === 'ready' && (
                    <button
                      type="button"
                      onClick={() => {
                        const popup = openBlankVerifyPopup(label);
                        void verifyLossless(id, popup);
                      }}
                      className={`${settingsUi.inlineButton} inline-flex items-center gap-1`}
                    >
                      <ExternalLink className="size-3" />
                      Open check
                    </button>
                  )}
                  {showRenew && (
                    <button
                      type="button"
                      disabled={pState.renewing}
                      onClick={() => void renewLossless(id)}
                      className={settingsUi.inlineButton}
                      title="Renew verification session"
                    >
                      {pState.renewing ? 'Renewing…' : 'Renew'}
                    </button>
                  )}
                  <input
                    type="checkbox"
                    className={settingsUi.switch}
                    checked={checked || pState.verifying}
                    disabled={!canToggle && !checked}
                    aria-label={`${checked ? 'Disable' : 'Enable'} ${label} lossless`}
                    onChange={(e) => {
                      if (!e.target.checked) {
                        disableLossless(id);
                        return;
                      }
                      if (extState !== 'ready') return;
                      const popup = openBlankVerifyPopup(label);
                      void verifyLossless(id, popup);
                    }}
                  />
                </div>
              </div>
            );
          })}
        </div>
        <p className={settingsUi.footer}>
          Upgrades matching tracks automatically to bit-perfect FLAC (Tidal, then Qobuz) via api.zarz.moe using a one-time browser check.
        </p>
      </div>

      {/* Add New Add-on Form */}
      <form onSubmit={handleAdd} className={`${settingsUi.group} p-4 space-y-3`}>
        <div className="flex items-center gap-2">
          <Globe className="size-4 text-secondary" />
          <span className="type-body-emphasized font-medium text-white">Add New Add-on Server</span>
        </div>

        <div className="space-y-2">
          <input
            type="text"
            placeholder="Addon Server URL (e.g. https://my-addon.example.com)"
            value={inputUrl}
            onChange={(e) => setInputUrl(e.target.value)}
            disabled={testing}
            className="w-full rounded-xl border border-white/10 bg-black/50 px-3.5 py-2.5 text-xs text-white placeholder-zinc-500 focus:border-amber-500 focus:outline-none focus:ring-1 focus:ring-amber-500 disabled:opacity-50"
          />
          <div className="flex gap-2">
            <input
              type="text"
              placeholder="Custom Label (optional)"
              value={inputName}
              onChange={(e) => setInputName(e.target.value)}
              disabled={testing}
              className="flex-1 rounded-xl border border-white/10 bg-black/50 px-3.5 py-2 text-xs text-white placeholder-zinc-500 focus:border-amber-500 focus:outline-none focus:ring-1 focus:ring-amber-500 disabled:opacity-50"
            />
            <button
              type="submit"
              disabled={testing || !inputUrl.trim()}
              className="inline-flex items-center gap-1.5 rounded-xl bg-amber-500 px-4 py-2 text-xs font-semibold text-black transition-all hover:bg-amber-400 active:scale-95 disabled:opacity-40"
            >
              {testing ? (
                <>
                  <div className="size-3 animate-spin rounded-full border-2 border-black border-t-transparent" />
                  <span>Testing…</span>
                </>
              ) : (
                <>
                  <Plus className="size-3.5" />
                  <span>Connect</span>
                </>
              )}
            </button>
          </div>
        </div>

        {status && (
          <div
            className={`flex items-center gap-2 rounded-xl p-2.5 text-xs ${
              status.ok ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20' : 'bg-red-500/10 text-red-300 border border-red-500/20'
            }`}
          >
            {status.ok ? <CheckCircle2 className="size-4 shrink-0" /> : <AlertCircle className="size-4 shrink-0" />}
            <span>{status.message}</span>
          </div>
        )}
      </form>

      {/* Configured Add-ons List */}
      <div className="space-y-2">
        <h4 className="text-xs font-mono uppercase tracking-wider text-secondary px-1">Configured Sources ({addons.length})</h4>

        {addons.length === 0 ? (
          <div className={`${settingsUi.group} p-6 text-center text-xs text-secondary`}>
            No custom Add-ons configured yet. Paste an Add-on URL above to get started.
          </div>
        ) : (
          addons.map((addon) => {
            const ping = pingResults[addon.id];
            const isPinging = pingingId === addon.id;

            return (
              <div
                key={addon.id}
                className={`${settingsUi.group} p-3.5 sm:p-4 flex flex-col gap-2.5`}
              >
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div className="min-w-0 space-y-1">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="type-body-emphasized font-semibold text-white truncate">{addon.name}</span>
                      {addon.manifest?.version && (
                        <span className="rounded bg-white/10 px-1.5 py-0.5 text-[10px] font-mono text-zinc-300">
                          v{addon.manifest.version}
                        </span>
                      )}
                      {addon.enabled ? (
                        <span className="rounded bg-emerald-500/20 px-1.5 py-0.5 text-[9px] font-mono font-bold text-emerald-400">
                          ACTIVE
                        </span>
                      ) : (
                        <span className="rounded bg-zinc-700/50 px-1.5 py-0.5 text-[9px] font-mono text-zinc-400">
                          DISABLED
                        </span>
                      )}
                    </div>
                    <div className="text-[11px] font-mono text-zinc-400 truncate">
                      {maskUrl(addon.baseUrl)}
                    </div>
                  </div>

                  <div className="flex items-center gap-3 shrink-0 self-end sm:self-center">
                    {/* Test Server Ping Button */}
                    <button
                      type="button"
                      onClick={() => checkAddonHealth(addon)}
                      disabled={isPinging}
                      className="rounded-lg p-1.5 text-zinc-400 hover:text-white hover:bg-white/10 transition-colors"
                      title="Test server connection and latency"
                    >
                      <RefreshCw className={`size-3.5 ${isPinging ? 'animate-spin text-amber-400' : ''}`} />
                    </button>

                    {/* Preferred Quality Tier Selector */}
                    <Select<AddonTier>
                      label="Quality"
                      value={addon.tier}
                      options={[
                        { value: 'LOSSLESS', label: 'Lossless FLAC' },
                        { value: 'HIGH', label: 'High (320 kbps)' },
                        { value: 'LOW', label: 'Standard (128 kbps)' },
                      ]}
                      onChange={(tier) => setTier(addon.id, tier)}
                    />

                    {/* Native Apple-style Switch */}
                    <input
                      type="checkbox"
                      className={settingsUi.switch}
                      checked={addon.enabled}
                      onChange={() => toggleAddon(addon.id)}
                      aria-label={addon.enabled ? 'Disable addon' : 'Enable addon'}
                    />

                    {/* Delete Addon Button */}
                    <button
                      type="button"
                      onClick={() => removeAddon(addon.id)}
                      className="rounded-lg p-1.5 text-zinc-400 hover:text-red-400 hover:bg-red-500/10 transition-colors"
                      title="Remove this Add-on"
                    >
                      <Trash2 className="size-4" />
                    </button>
                  </div>
                </div>

                {/* Live Diagnostic Ping Result */}
                {ping && (
                  <div
                    className={`flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-[11px] font-mono ${
                      ping.ok
                        ? 'bg-emerald-500/10 text-emerald-300 border border-emerald-500/20'
                        : 'bg-red-500/10 text-red-300 border border-red-500/20'
                    }`}
                  >
                    {ping.ok ? <CheckCircle2 className="size-3.5 shrink-0" /> : <AlertCircle className="size-3.5 shrink-0" />}
                    <span className="truncate">{ping.message}</span>
                  </div>
                )}
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}

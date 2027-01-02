import { useEffect, useState, type FormEvent } from 'react';
import {
  AlertTriangle,
  Laptop,
  Pause,
  Play,
  SkipBack,
  SkipForward,
  Smartphone,
  Trash2,
  Tv,
  Volume2,
  X,
} from 'lucide-react';
import { ConnectIcon } from '@/components/icons/ConnectIcon';
import { PrefetchLink } from '@/components/PrefetchLink';
import { useExtension } from '@/extension/useExtension';
import { remotePositionSec, useConnect } from '@/playback/connect/connectManager';
import { CONNECT_DEFAULT_PORT, parseCloudPairCodeInput } from '@/playback/connect/types';
import { usePlayer } from '@/state/player';
import { useUi } from '@/state/ui';

export function ConnectPanel() {
  const closeSidePanel = useUi((s) => s.closeSidePanel);
  const localNowPlaying = usePlayer((s) => s.nowPlaying);
  const localStatus = usePlayer((s) => s.status);
  const {
    lastHost,
    isHttpsBlocked,
    isInsecureOrigin,
    pairedDevices,
    connectedDeviceId,
    connectedViaCloud,
    cloudEnabled,
    cloudServerUrl,
    cloudOnline,
    cloudOnlinePeers,
    cloudPairCode,
    incomingPairing,
    activeRemoteId,
    remoteStatus,
    remoteStatusAtMs,
    pairing,
    startCloud,
    setCloudEnabled,
    setCloudServerUrl,
    requestCloudPairCode,
    dismissCloudPairCode,
    pairViaCloudCode,
    acceptIncomingPairing,
    declineIncomingPairing,
    connectToAddress,
    connectToPaired,
    disconnect,
    cancelPairing,
    forgetDevice,
    attachRemote,
    transferToRemote,
    takeBack,
    sendControl,
  } = useConnect();

  useEffect(() => startCloud(), [startCloud]);

  const [, setPositionTick] = useState(0);
  useEffect(() => {
    if (!activeRemoteId || !remoteStatus?.playing || remoteStatus?.buffering) return;
    const id = setInterval(() => setPositionTick((t) => (t + 1) % 10_000), 200);
    return () => clearInterval(id);
  }, [activeRemoteId, remoteStatus?.playing, remoteStatus?.buffering]);

  const [address, setAddress] = useState(lastHost || '');
  const [cloudCode, setCloudCode] = useState('');
  const [showCloudSettings, setShowCloudSettings] = useState(false);
  const [serverInput, setServerInput] = useState(cloudServerUrl);
  const [error, setError] = useState<string | null>(null);
  const extension = useExtension();
  const hasConnectTunnel =
    extension.state === 'present' && extension.extension.info.capabilities.includes('connect');

  useEffect(() => {
    setServerInput(cloudServerUrl);
  }, [cloudServerUrl]);

  const handleConnect = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    await connectToAddress(address);
  };

  const handleCloudPair = (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    const digits = parseCloudPairCodeInput(cloudCode);
    if (digits) {
      setCloudCode('');
      pairViaCloudCode(digits);
    }
  };

  const handleTransfer = async () => {
    setError(null);
    try {
      await transferToRemote();
    } catch (err: any) {
      setError(err?.message || 'Transfer failed');
    }
  };

  const connectedDevice = pairedDevices.find((p) => p.id === connectedDeviceId) ?? null;

  return (
    <div className="flex h-full flex-col select-none overflow-hidden text-primary">
      {/* Header */}
      <div className="flex min-h-[68px] flex-none items-center justify-between gap-2.5 border-b border-quaternary px-5 pt-5 pb-3">
        <div className="flex min-w-0 flex-1 items-center gap-2.5">
          <div
            className={`grid size-8 flex-none place-items-center rounded-lg transition-colors ${
              connectedDeviceId ? 'bg-green/15 text-green' : 'bg-key/10 text-key'
            }`}
          >
            <ConnectIcon size={18} connected={Boolean(connectedDeviceId)} />
          </div>
          <div className="min-w-0 flex-1">
            <h3 className="type-title-3-emphasized leading-tight truncate text-primary">Connect to Devices</h3>
            <p className="mt-0.5 flex items-center gap-1.5 type-footnote leading-tight text-secondary">
              <span
                className={`size-1.5 flex-none rounded-full ${
                  connectedDeviceId || cloudOnline ? 'bg-green' : 'bg-secondary/50'
                }`}
              />
              <span className="truncate">
                {connectedDeviceId
                  ? connectedViaCloud
                    ? 'Encrypted Cloud E2EE Session'
                    : 'Encrypted LAN E2EE Session'
                  : cloudOnline
                    ? 'Cloud Online • LAN Available'
                    : 'Direct LAN • Cloud Offline'}
              </span>
            </p>
          </div>
        </div>
        <button
          onClick={closeSidePanel}
          className="grid size-8 flex-none place-items-center rounded-lg text-secondary hover:bg-quaternary hover:text-primary active:scale-95 transition-all cursor-pointer"
          aria-label="Close"
        >
          <X size={16} strokeWidth={2.2} />
        </button>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto p-4 space-y-4 [scrollbar-width:thin]">
        {(isInsecureOrigin || (isHttpsBlocked && !hasConnectTunnel)) && (
          <div className="flex items-start gap-2.5 rounded-xl border border-key/30 bg-key/10 p-3 text-primary">
            <AlertTriangle size={16} className="mt-0.5 flex-none text-key" />
            <p className="type-callout leading-relaxed text-secondary">
              {isHttpsBlocked ? (
                <>
                  Use <strong>Cloud 6-digit pairing</strong> below directly in this browser without an extension, or install the{' '}
                  <PrefetchLink to="/extension" onClick={closeSidePanel} className="underline text-key hover:text-primary">
                    Raaga Chrome Extension
                  </PrefetchLink>{' '}
                  for offline LAN Wi-Fi connections.
                </>
              ) : (
                <>
                  Browser WebCrypto is unavailable on this insecure address. Open Web on <code>https://</code> or <code>http://localhost</code> to enable E2EE Connect.
                </>
              )}
            </p>
          </div>
        )}

        {/* Active Session Card */}
        {connectedDevice ? (
          <div className="space-y-2.5">
            {!activeRemoteId && (
              <div className="rounded-xl border border-quaternary bg-quinary p-3 flex items-center gap-3">
                <div className="grid size-9 flex-none place-items-center rounded-full bg-white/10 text-primary">
                  <Laptop size={18} />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="type-callout-emphasized text-primary">This Browser</div>
                  <div className="type-footnote truncate text-secondary">
                    {localNowPlaying
                      ? `${localStatus === 'playing' ? 'Playing' : 'Loaded'}: ${localNowPlaying.title}${localNowPlaying.artist ? ` • ${localNowPlaying.artist}` : ''}`
                      : 'Ready for local playback'}
                  </div>
                </div>
              </div>
            )}

            <div className={`rounded-xl border p-3.5 space-y-3 ${activeRemoteId ? 'border-green/50 bg-green/12' : 'border-green/30 bg-green/8'}`}>
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-3 min-w-0">
                  <div className="grid size-10 place-items-center rounded-full bg-green text-black flex-none">
                    <Smartphone size={20} />
                  </div>
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="type-body-emphasized truncate text-primary">{connectedDevice.name}</span>
                      {activeRemoteId && (
                        <span className="rounded bg-green/20 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-green">
                          Playing here
                        </span>
                      )}
                    </div>
                    <div className="type-callout truncate text-green">
                      {remoteStatus?.active && remoteStatus.track
                        ? `${remoteStatus.track.title}${remoteStatus.track.artist ? ` • ${remoteStatus.track.artist}` : ''}`
                        : 'Connected over AES-256-GCM'}
                    </div>
                  </div>
                </div>
                {(activeRemoteId || remoteStatus?.active) && (
                  <button
                    onClick={() => sendControl(remoteStatus?.playing ? 'pause' : 'play')}
                    className="grid size-9 place-items-center rounded-full bg-white/15 hover:bg-white/25 cursor-pointer flex-none"
                    aria-label={remoteStatus?.playing ? 'Pause' : 'Play'}
                  >
                    {remoteStatus?.playing ? <Pause size={16} /> : <Play size={16} />}
                  </button>
                )}
              </div>

              {(activeRemoteId || remoteStatus?.active) && (
                <div className="space-y-2">
                  {(remoteStatus?.durationMs ?? 0) > 0 && (
                    <input
                      type="range"
                      min={0}
                      max={Math.max(1, remoteStatus!.durationMs)}
                      step={500}
                      value={Math.min(
                        remoteStatus!.durationMs,
                        Math.round(remotePositionSec(remoteStatus, remoteStatusAtMs) * 1000),
                      )}
                      onChange={(e) => sendControl('seek', { positionMs: Number(e.target.value) })}
                      aria-label="Seek remote track"
                      className="w-full accent-green cursor-pointer"
                    />
                  )}
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => sendControl('previous')}
                      className="grid size-8 place-items-center rounded-full bg-white/10 hover:bg-white/20 cursor-pointer flex-none"
                      aria-label="Previous"
                    >
                      <SkipBack size={14} />
                    </button>
                    <button
                      onClick={() => sendControl('next')}
                      className="grid size-8 place-items-center rounded-full bg-white/10 hover:bg-white/20 cursor-pointer flex-none"
                      aria-label="Next"
                    >
                      <SkipForward size={14} />
                    </button>
                    <Volume2 size={15} className="text-secondary flex-none ml-1" />
                    <input
                      type="range"
                      min={0}
                      max={1}
                      step={0.02}
                      value={Math.max(0, Math.min(1, remoteStatus?.volume ?? 1))}
                      onChange={(e) => sendControl('volume', { volume: Number(e.target.value) })}
                      aria-label="Remote volume"
                      className="flex-1 accent-green cursor-pointer"
                    />
                  </div>
                </div>
              )}

              <div className="flex flex-wrap gap-2">
                {activeRemoteId ? (
                  <button
                    onClick={takeBack}
                    className="flex-1 rounded-lg bg-white/12 hover:bg-white/20 py-2 type-callout-emphasized text-primary cursor-pointer"
                  >
                    Play on this browser
                  </button>
                ) : (
                  <>
                    {localNowPlaying && (
                      <button
                        onClick={handleTransfer}
                        className="flex-1 rounded-lg bg-green hover:bg-green/90 px-3 py-2 type-callout-emphasized text-black cursor-pointer"
                      >
                        Play on {connectedDevice.name}
                      </button>
                    )}
                    {remoteStatus?.active && remoteStatus.track && (
                      <>
                        <button
                          onClick={attachRemote}
                          className={`${localNowPlaying ? 'bg-white/12 hover:bg-white/20 text-primary' : 'flex-1 bg-green hover:bg-green/90 text-black'} rounded-lg px-3 py-2 type-callout-emphasized cursor-pointer`}
                        >
                          Control {connectedDevice.name}
                        </button>
                        <button
                          onClick={takeBack}
                          className="rounded-lg bg-white/12 hover:bg-white/20 px-3 py-2 type-callout-emphasized text-primary cursor-pointer"
                        >
                          Play phone’s song here
                        </button>
                      </>
                    )}
                    {!localNowPlaying && !remoteStatus?.active && (
                      <button
                        onClick={handleTransfer}
                        className="flex-1 rounded-lg bg-green hover:bg-green/90 py-2 type-callout-emphasized text-black cursor-pointer"
                      >
                        Use {connectedDevice.name}
                      </button>
                    )}
                  </>
                )}
                <button
                  onClick={disconnect}
                  className="rounded-lg bg-white/10 hover:bg-red/20 hover:text-red px-3 py-2 type-callout-emphasized text-secondary cursor-pointer"
                >
                  Disconnect
                </button>
              </div>
            </div>
          </div>
        ) : (
          <div className="rounded-xl border border-quaternary bg-quinary p-3.5 flex items-center gap-3">
            <div className="grid size-10 flex-none place-items-center rounded-full bg-white/10 text-secondary">
              <Laptop size={20} />
            </div>
            <div className="min-w-0">
              <div className="type-body-emphasized text-primary">This Browser</div>
              <div className="type-callout text-secondary">Playing locally</div>
            </div>
          </div>
        )}

        {/* Cloud 6-Digit Pairing (Phone, Desktop, TV, or Browser anywhere) */}
        {incomingPairing && (
          <div className="rounded-xl border border-green/50 bg-black/50 p-4 text-center space-y-2.5">
            <p className="type-callout-emphasized text-primary">
              Pair with {incomingPairing.name} ({incomingPairing.platform})?
            </p>
            <div className="font-mono text-3xl font-bold tracking-widest text-green bg-black/60 py-2.5 rounded-xl border border-green/35">
              {incomingPairing.code.slice(0, 3)} - {incomingPairing.code.slice(3)}
            </div>
            <div className="flex justify-center gap-2">
              <button
                onClick={acceptIncomingPairing}
                className="px-4 py-1.5 rounded-lg bg-green text-black text-xs font-bold hover:bg-green/90 cursor-pointer"
              >
                Pair
              </button>
              <button
                onClick={declineIncomingPairing}
                className="px-4 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-xs font-semibold text-secondary cursor-pointer"
              >
                Decline
              </button>
            </div>
          </div>
        )}

        <div className="rounded-xl border border-quaternary bg-quinary p-3.5 space-y-2.5">
          <div className="flex items-center justify-between">
            <label className="text-[11px] font-bold tracking-wider text-secondary uppercase">
              Cloud Pairing (6-Digit Code)
            </label>
            <span className={`text-[11px] font-semibold ${cloudEnabled && cloudOnline ? 'text-green' : 'text-secondary'}`}>
              {!cloudEnabled ? 'LAN Only' : cloudOnline ? 'Cloud Online' : 'Connecting...'}
            </span>
          </div>
          {cloudPairCode ? (
            <div className="rounded-xl border border-green/35 bg-black/45 p-3 text-center space-y-1.5">
              <div className="font-mono text-2xl font-extrabold tracking-widest text-green">
                {cloudPairCode.slice(0, 3)} - {cloudPairCode.slice(3)}
              </div>
              <p className="type-footnote text-secondary">
                Enter this code on your Phone, PC, TV, or another browser
              </p>
              <button
                type="button"
                onClick={dismissCloudPairCode}
                className="px-3 py-1 rounded-lg bg-white/10 hover:bg-white/20 text-xs text-secondary cursor-pointer"
              >
                Hide
              </button>
            </div>
          ) : (
            <form onSubmit={handleCloudPair} className="flex gap-2">
              <input
                type="text"
                inputMode="numeric"
                value={cloudCode}
                onChange={(e) => {
                  const raw = e.target.value;
                  setCloudCode(parseCloudPairCodeInput(raw) ?? raw.replace(/\D/g, '').slice(0, 6));
                }}
                placeholder="6-digit code"
                className="flex-1 min-w-0 bg-black/40 border border-quaternary rounded-lg px-3 py-2 text-sm text-primary placeholder:text-tertiary focus:border-green focus:outline-none tracking-widest"
              />
              <button
                type="submit"
                disabled={cloudCode.length !== 6}
                className="px-3.5 py-2 rounded-lg bg-green disabled:opacity-40 text-black text-xs font-bold hover:bg-green/90 cursor-pointer flex-none"
              >
                Pair
              </button>
              <button
                type="button"
                onClick={requestCloudPairCode}
                className="px-3 py-2 rounded-lg bg-green/15 text-green text-xs font-bold hover:bg-green/25 cursor-pointer flex-none"
              >
                Get code
              </button>
            </form>
          )}
          <div className="pt-1 border-t border-white/5 space-y-2">
            <div className="flex items-center justify-between text-xs">
              <button
                type="button"
                onClick={() => setShowCloudSettings((v) => !v)}
                className="text-secondary hover:text-primary cursor-pointer"
              >
                {showCloudSettings ? 'Hide Cloud settings' : 'Cloud relay settings'}
              </button>
              <button
                type="button"
                onClick={() => setCloudEnabled(!cloudEnabled)}
                className={`px-2 py-0.5 rounded font-semibold cursor-pointer ${cloudEnabled ? 'bg-green/15 text-green' : 'bg-white/10 text-secondary'}`}
              >
                {cloudEnabled ? 'Relay On' : 'LAN Only'}
              </button>
            </div>
            {showCloudSettings && cloudEnabled && (
              <div className="flex gap-1.5">
                <input
                  type="text"
                  value={serverInput}
                  onChange={(e) => setServerInput(e.target.value)}
                  placeholder="https://raaga.astrionix.online"
                  className="flex-1 min-w-0 bg-black/40 border border-quaternary rounded-lg px-2.5 py-1.5 text-xs text-primary focus:border-green focus:outline-none"
                />
                <button
                  type="button"
                  onClick={() => setCloudServerUrl(serverInput)}
                  className="px-2.5 py-1.5 rounded-lg bg-green text-black text-xs font-bold hover:bg-green/90 cursor-pointer flex-none"
                >
                  Save
                </button>
              </div>
            )}
          </div>
        </div>

        {/* Direct LAN Connect Form */}
        <form onSubmit={handleConnect} className="rounded-xl border border-quaternary bg-quinary p-3.5 space-y-2.5">
          <label className="block text-[11px] font-bold tracking-wider text-secondary uppercase">
            Dial Phone Address (Wi-Fi / Hotspot)
          </label>
          <div className="flex gap-2">
            <input
              type="text"
              value={address}
              onChange={(e) => setAddress(e.target.value)}
              placeholder={`192.168.1.42:${CONNECT_DEFAULT_PORT}`}
              className="flex-1 min-w-0 bg-black/40 border border-quaternary rounded-lg px-3 py-2 text-sm text-primary placeholder:text-tertiary focus:border-green focus:outline-none"
            />
            <button
              type="submit"
              disabled={pairing.status === 'connecting' || pairing.status === 'waiting'}
              className="px-4 py-2 rounded-lg bg-green disabled:opacity-40 text-black text-xs font-bold hover:bg-green/90 transition-colors cursor-pointer flex-none"
            >
              Connect
            </button>
          </div>
          <p className="type-footnote text-secondary">
            Default port is {CONNECT_DEFAULT_PORT}. Check Audio output on your phone for its LAN IP &amp; port. First connection shows a 6-digit P-256 ECDH code on both screens.
          </p>
        </form>

        {/* Active Pairing Confirmation Card */}
        {pairing.status !== 'idle' && pairing.status !== 'paired' && (
          <div className="rounded-xl border border-green/35 bg-black/40 p-4 text-center space-y-2.5">
            <p className="type-callout-emphasized text-primary">
              {pairing.status === 'connecting' && 'Connecting to phone...'}
              {pairing.status === 'waiting' && `Confirm this code on ${pairing.name ?? 'your phone'}`}
              {pairing.status === 'declined' && 'Pairing declined on phone.'}
              {pairing.status === 'failed' && (pairing.message || 'Connection failed')}
            </p>
            {pairing.status === 'waiting' && pairing.code && (
              <div className="font-mono text-3xl font-bold tracking-widest text-green bg-black/50 py-3 rounded-xl border border-green/30">
                {pairing.code.slice(0, 3)} - {pairing.code.slice(3)}
              </div>
            )}
            <button
              onClick={cancelPairing}
              className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-xs font-semibold text-secondary cursor-pointer"
            >
              {pairing.status === 'waiting' || pairing.status === 'connecting' ? 'Cancel' : 'Dismiss'}
            </button>
          </div>
        )}

        {error && (
          <p className="type-callout text-red px-1">{error}</p>
        )}

        {/* Paired Devices */}
        {pairedDevices.length > 0 && (
          <div>
            <div className="px-1 mb-2 text-[11px] font-bold tracking-wider text-secondary uppercase">
              Paired Devices ({pairedDevices.length})
            </div>
            <div className="space-y-1.5">
              {pairedDevices.map((p) => {
                const isConnected = connectedDeviceId === p.id;
                const isOnlineViaCloud = cloudOnlinePeers.some((cp) => cp.id === p.id);
                const DeviceIcon =
                  p.form === 'phone' || p.form === 'tablet'
                    ? Smartphone
                    : p.form === 'tv'
                      ? Tv
                      : Laptop;
                return (
                  <div
                    key={p.id}
                    onClick={() => {
                      if (!isConnected) {
                        void connectToPaired(p);
                      } else if (!activeRemoteId && localNowPlaying) {
                        void handleTransfer();
                      } else if (!activeRemoteId && remoteStatus?.active) {
                        attachRemote();
                      }
                    }}
                    className={`flex items-center justify-between p-2.5 rounded-xl border transition-all cursor-pointer ${
                      isConnected
                        ? 'border-green/40 bg-green/10'
                        : 'border-quaternary bg-quinary hover:bg-quaternary/40'
                    }`}
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="grid size-9 flex-none place-items-center rounded-full bg-green/15 text-green">
                        <DeviceIcon size={17} />
                      </div>
                      <div className="min-w-0">
                        <div className="type-body-emphasized truncate text-primary">{p.name}</div>
                        <div className="type-footnote text-secondary truncate">
                          {isConnected
                            ? activeRemoteId === p.id
                              ? `Playing on ${p.name}`
                              : localNowPlaying
                                ? 'Connected • Click to transfer playback'
                                : 'Connected'
                            : isOnlineViaCloud
                              ? 'Online via Cloud • Click to connect'
                              : p.host && p.host !== 'cloud'
                                ? `${p.host}:${p.port} • Click to connect`
                                : 'Offline • Waiting for peer'}
                        </div>
                      </div>
                    </div>
                    <button
                      onClick={(e) => {
                        e.stopPropagation();
                        forgetDevice(p.id);
                      }}
                      className="p-1.5 rounded-lg text-secondary hover:text-red hover:bg-red/10 cursor-pointer"
                      title="Forget"
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

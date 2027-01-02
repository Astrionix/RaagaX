import { lazy, Suspense, useEffect } from 'react';
import { resumeSession } from '@/party/listenTogether';
import { startPartySync } from '@/party/partySync';
import { useDiscordPresence } from '@/playback/discordPresence';
import { startHistoryReporting } from '@/playback/historyReporting';
import { startListeningTracker } from '@/data/stats/listeningTracker';
import { startLivePresence } from '@/playback/livePresence';
import { useConnect } from '@/playback/connect/connectManager';
import { Outlet } from 'react-router';
import { PrefetchLink } from '@/components/PrefetchLink';
import { config } from '@/config';
import { useExtension } from '@/extension/useExtension';
import { isMobileBrowser } from '@/lib/platform';
import { useUi } from '@/state/ui';
import { useKeyboardShortcuts } from './useKeyboardShortcuts';
import { Banner, bannerButtonClass } from './Banner';
import { JamTopButton } from './JamTopButton';
import { MobileTopBar } from './MobileTopBar';
import { PlayerBar } from './PlayerBar';
import { SidePanel } from './SidePanel';
import { Sidebar } from './Sidebar';

const mobile = isMobileBrowser();

// It carries am-lyrics; loaded the first time it opens, as the side panel's lyrics are.
const FullScreenPlayer = lazy(() => import('./FullScreenPlayer').then((m) => ({ default: m.FullScreenPlayer })));

/**
 * The app frame (report §1): glass sidebar, the scrolling page, the floating
 * player pill, the side panel, and the bottom band when there is one.
 */
export function AppShell() {
  useKeyboardShortcuts();
  useDiscordPresence();
  // Listen Together: pick a party back up after a reload, and keep the player in step with it.
  useEffect(() => {
    resumeSession();
    return startPartySync();
  }, []);
  // Plays into the account's YouTube Music history (Settings › Share Listening Activity).
  useEffect(() => startHistoryReporting(), []);
  // Tracks playback watch time and play counts for "Your listening experience" Replay.
  useEffect(() => startListeningTracker(), []);
  // Counts this tab in the "listening now" figure beside the phone and PC apps.
  useEffect(() => startLivePresence(), []);
  // Keeps this tab reachable in Raaga Connect Cloud Relay for 6-digit pairing & handoff.
  useEffect(() => useConnect.getState().startCloud(), []);
  const incomingPairing = useConnect((s) => s.incomingPairing);
  const acceptIncomingPairing = useConnect((s) => s.acceptIncomingPairing);
  const declineIncomingPairing = useConnect((s) => s.declineIncomingPairing);
  const sidePanel = useUi((s) => s.sidePanel);
  const extension = useExtension();
  const bannerDismissed = useUi((s) => s.installBannerDismissed);
  const dismissBanner = useUi((s) => s.dismissInstallBanner);
  const fullScreen = useUi((s) => s.fullScreen);

  let banner = null;
  if (mobile && !bannerDismissed) {
    banner = (
      <Banner
        title="Raaga is better in the app."
        detail="Phone browsers can’t run the Raaga extension. The Android app has everything."
        action={
          <a className={bannerButtonClass} href={config.androidAppUrl} target="_blank" rel="noreferrer">
            Get the App
          </a>
        }
        onDismiss={dismissBanner}
      />
    );
  } else if (extension.state === 'missing' && !bannerDismissed) {
    banner = (
      <Banner
        title="Play YouTube Music with the Raaga extension."
        detail="Playback, YouTube Music sign-in, Spotify and Discord need the extension. Addons and lyrics work without it."
        action={
          <PrefetchLink className={bannerButtonClass} to="/extension">
            Get the Extension
          </PrefetchLink>
        }
        onDismiss={dismissBanner}
      />
    );
  }

  return (
    <div className="grid h-full grid-rows-[minmax(0,1fr)_auto]">
      {/* The side panel slides in from beyond the right edge; never let it scroll the page. */}
      <div className="relative min-h-0 overflow-hidden">
        <Sidebar />
        <JamTopButton />
        <MobileTopBar />
        {/* The page scrolls under the fixed sidebar and the floating player. */}
        {/* On tablet portrait and mobile (< 1000px), full width is available with top bar offset. */}
        <main
          id="scrollable-page"
          className="absolute inset-0 overflow-x-hidden overflow-y-auto pl-(--web-navigation-width) [scrollbar-gutter:stable] data-tint:bg-(--page-tint) data-tint:transition-[background-color] data-tint:duration-300 data-tint:ease-in max-lg:pt-(--mobile-top-bar-height) max-lg:pl-0 [-webkit-overflow-scrolling:touch]"
        >
          {/* Clears the floating pill: its height, its offset, and some air. */}
          <div className="min-h-full pb-[calc(var(--player-pill-height)+var(--player-bottom-offset)+36px)] max-sm:pb-[calc(var(--player-pill-height)+var(--player-bottom-offset)+20px)]">
            <Outlet />
          </div>
        </main>
        <PlayerBar />
        <SidePanel />
        {incomingPairing && sidePanel !== 'connect' && (
          <div className="fixed right-5 bottom-24 z-50 w-80 rounded-2xl border border-green/45 bg-surface/95 backdrop-blur-xl p-4 shadow-2xl space-y-3 text-center">
            <p className="type-body-emphasized text-primary">
              Pair with {incomingPairing.name} ({incomingPairing.platform})?
            </p>
            <div className="font-mono text-2xl font-bold tracking-widest text-green bg-black/50 py-2 rounded-xl border border-green/30">
              {incomingPairing.code.slice(0, 3)} - {incomingPairing.code.slice(3)}
            </div>
            <div className="flex justify-center gap-2">
              <button
                onClick={acceptIncomingPairing}
                className="flex-1 rounded-lg bg-green py-1.5 text-xs font-bold text-black hover:bg-green/90 cursor-pointer"
              >
                Pair
              </button>
              <button
                onClick={declineIncomingPairing}
                className="flex-1 rounded-lg bg-white/10 py-1.5 text-xs font-semibold text-secondary hover:bg-white/20 cursor-pointer"
              >
                Decline
              </button>
            </div>
          </div>
        )}
      </div>
      {banner}
      {fullScreen && (
        <Suspense fallback={null}>
          <FullScreenPlayer />
        </Suspense>
      )}
    </div>
  );
}

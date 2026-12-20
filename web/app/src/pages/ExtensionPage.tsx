import { AudioLines, ChevronRight, Smartphone } from 'lucide-react';
import { useState, type ComponentType } from 'react';
import { FaChrome, FaFirefoxBrowser } from 'react-icons/fa';
import { SiDiscord, SiSpotify, SiYoutubemusic } from 'react-icons/si';
import type { Capability } from '@raaga/shared/bridge';
import { PageHeader } from '@/components/PageHeader';
import { config } from '@/config';
import { useExtension, type ExtensionStatus } from '@/extension/useExtension';
import { downloadUrl, useExtensionUpdate, usePublishedExtension, type PublishedExtension } from '@/extension/useExtensionUpdate';
import { useYtAuth, type YtAuthStatus } from '@/extension/useYtAuth';
import { PrefetchLink } from '@/components/PrefetchLink';
import { DiscordIntegration, SpotifyIntegration } from './IntegrationSettings';
import { settingsUi } from './settingsStyles';

type Browser = 'chrome' | 'firefox';

interface Download {
  browser: Browser;
  title: string;
  detail: string;
  href: string;
  Icon: ComponentType<{ size?: number; className?: string }>;
  steps: string[];
  updateSteps: string[];
}

/**
 * The two builds, as published (extension.json): the zip holds manifest.json
 * at its root so loading the extracted folder works directly.
 */
function downloadsFor(published: PublishedExtension | null): Download[] {
  return [
    {
      browser: 'chrome',
      title: 'Download for Chrome',
      detail: `${published ? `v${published.version} · ` : ''}Chrome, Edge, Brave and other Chromium browsers`,
      href: published ? downloadUrl(published.files.chrome) : config.extensionChromeUrl,
      Icon: FaChrome,
      steps: [
        'Extract the zip file (all files are kept inside a single folder).',
        'Open chrome://extensions and turn on Developer mode.',
        'Choose Load unpacked and select the extracted folder containing manifest.json.',
        'Come back to this page: the status above turns to Installed.',
      ],
      updateSteps: [
        'Extract the new zip file.',
        'In chrome://extensions, choose Load unpacked and select the extracted folder containing manifest.json. It has the same ID, so it takes the old one’s place and keeps your settings.',
        'Delete the old folder, then come back to this page: the version above updates on its own.',
      ],
    },
    {
      browser: 'firefox',
      title: 'Get on Mozilla Add-ons',
      detail: 'Firefox 128 or newer · Official Firefox Add-on',
      href: config.extensionFirefoxUrl,
      Icon: FaFirefoxBrowser,
      steps: [
        'Open the Firefox Add-ons manager (about:addons or press Ctrl+Shift+A) or click the card above to browse Mozilla Add-ons.',
        'In the search box, search for "Raaga" and press Enter.',
        'Click on "Raaga" in the search results.',
        'Click the blue "Add to Firefox" button, then click "Add" when Firefox prompts for permissions (and optionally check "Allow in Private Windows").',
        'Return to this page: the status above will automatically turn to "Installed" (Connection: Page relay).',
      ],
      updateSteps: [
        'Extensions installed from Mozilla Add-ons update automatically in Firefox.',
        'To check for updates manually, go to about:addons → click the gear icon ⚙ → "Check for Updates".',
        'Return to this page: the version above updates automatically on its own.',
      ],
    },
  ];
}

/** The browser this page is open in, to put its download first. */
const currentBrowser: Browser = /firefox/i.test(navigator.userAgent) ? 'firefox' : 'chrome';

interface Integration {
  name: string;
  Icon: ComponentType<{ size?: number; className?: string }>;
  color: string;
  capability: Capability;
  /** What the row says when the extension serves this integration. */
  ready: string;
}

const INTEGRATIONS: Integration[] = [
  { name: 'YouTube Music', Icon: SiYoutubemusic, color: '#ff0033', capability: 'yt', ready: 'Playback ready · not signed in' },
  { name: 'Spotify', Icon: SiSpotify, color: '#1ed760', capability: 'spotify', ready: 'Not connected' },
  { name: 'Lossless (Tidal & Qobuz)', Icon: AudioLines, color: '#0ea5e9', capability: 'lossless', ready: 'Tidal & Qobuz FLAC ready' },
  { name: 'Discord', Icon: SiDiscord, color: '#5865f2', capability: 'discord', ready: 'Off' },
  { name: 'Connect to Phone (LAN)', Icon: Smartphone, color: '#10b981', capability: 'connect', ready: 'HTTPS tunnel ready' },
];

/** YouTube Music's row: who requests act as, once the extension reports it. */
function youtubeStatus(auth: YtAuthStatus): string | null {
  if (auth.state !== 'ready') return null;
  const { browserSignedIn, connected, active } = auth.auth;
  if (!browserSignedIn) return 'Playback ready · not signed in';
  if (!connected) return 'Disconnected';
  return active ? `Signed in as ${active.name}` : 'Signed in · no account could be read';
}

/** One integration's state, honest about what this extension version can do. */
function integrationStatus(status: ExtensionStatus, integration: Integration, auth: YtAuthStatus): string {
  if (status.state === 'checking') return 'Checking…';
  if (status.state === 'missing') return 'Needs the extension';
  if (integration.capability === 'connect' && status.extension.info.browser === 'firefox') return 'Chromium / Desktop only';
  if (!status.extension.info.capabilities.includes(integration.capability)) return 'Not available in this version yet';
  return (integration.capability === 'yt' && youtubeStatus(auth)) || integration.ready;
}

export default function ExtensionPage() {
  const status = useExtension();
  const update = useExtensionUpdate();
  const DOWNLOADS = downloadsFor(usePublishedExtension());
  const auth = useYtAuth();
  const [chosen, setChosen] = useState<Browser | null>(null);
  const [updating, setUpdating] = useState(false);
  const downloads = [...DOWNLOADS].sort((a, b) => Number(b.browser === currentBrowser) - Number(a.browser === currentBrowser));
  const installedBrowser: Browser | null =
    status.state === 'present' ? (status.extension.info.browser === 'firefox' ? 'firefox' : 'chrome') : null;
  const forUpdate = DOWNLOADS.find((d) => d.browser === (installedBrowser ?? currentBrowser))!;
  const steps = DOWNLOADS.find((d) => d.browser === chosen)?.steps;

  return (
    <div className={settingsUi.centered}>
      <PageHeader title="Raaga Extension" />
      <div className={settingsUi.body}>
        <section className={settingsUi.group} aria-live="polite">
          <div className={settingsUi.row}>
            <span>Status</span>
            <span className={settingsUi.value}>
              {status.state === 'checking' && 'Checking…'}
              {status.state === 'missing' && 'Not installed'}
              {status.state === 'present' && (
                <>
                  <span className={settingsUi.dot} aria-hidden="true" />
                  Installed · v{status.extension.info.version}
                </>
              )}
            </span>
          </div>
          {update.state !== 'unknown' && (
            <div className={settingsUi.row}>
              <span>Latest</span>
              <span className={settingsUi.value}>
                v{update.latest.version}
                {update.state === 'current' && ' · Up to date'}
              </span>
            </div>
          )}
          {status.state === 'present' && (
            <div className={settingsUi.row}>
              <span>Connection</span>
              <span className={settingsUi.value}>
                {status.extension.bridge.transport === 'external' ? 'Direct' : 'Page relay'} ·{' '}
                {status.extension.info.browser === 'firefox' ? 'Firefox' : 'Chromium'}
              </span>
            </div>
          )}
        </section>
        {update.state === 'available' && (
          <>
            <a
              className={`${settingsUi.group} ${settingsUi.download} mt-3`}
              href={forUpdate.href}
              download={forUpdate.browser === 'chrome' ? `raaga-extension-chrome.zip` : undefined}
              target={forUpdate.browser === 'firefox' ? '_blank' : undefined}
              rel={forUpdate.browser === 'firefox' ? 'noopener noreferrer' : undefined}
              onClick={() => setUpdating(true)}
            >
              <span className={settingsUi.updateDot} aria-hidden="true" />
              <span className={settingsUi.downloadText}>
                <span className={settingsUi.downloadTitle}>Update to v{update.latest.version}</span>
                <span className={settingsUi.downloadDetail}>
                  {forUpdate.browser === 'firefox'
                    ? `You have v${update.installed}. Update via Mozilla Add-ons or about:addons.`
                    : `You have v${update.installed}. Download the new Chrome build, then reload the extension.`}
                </span>
              </span>
              <ChevronRight size={16} strokeWidth={2.4} className={settingsUi.chevron} />
            </a>
            {updating && (
              <ol className={settingsUi.steps}>
                {forUpdate.updateSteps.map((step) => (
                  <li key={step}>{step}</li>
                ))}
              </ol>
            )}
          </>
        )}
        <p className={settingsUi.footer}>
          The extension does the networking and sign-in work a web page isn’t allowed to do, including LAN Connect from
          HTTPS. Addons and most lyric providers work without it.
        </p>

        <h2 className={settingsUi.sectionHeader}>Get the extension</h2>
        <section className={settingsUi.group}>
          {downloads.map(({ browser, title, detail, href, Icon }) => (
            <a
              key={browser}
              className={settingsUi.download}
              href={href}
              download={browser === 'chrome' ? `raaga-extension-${browser}.zip` : undefined}
              target={browser === 'firefox' ? '_blank' : undefined}
              rel={browser === 'firefox' ? 'noopener noreferrer' : undefined}
              onClick={() => setChosen(browser)}
            >
              <Icon size={28} className="text-primary" />
              <span className={settingsUi.downloadText}>
                <span className={settingsUi.downloadTitle}>{title}</span>
                <span className={settingsUi.downloadDetail}>
                  {detail}
                  {browser === currentBrowser && ' · This browser'}
                </span>
              </span>
              <ChevronRight size={16} strokeWidth={2.4} className={settingsUi.chevron} />
            </a>
          ))}
        </section>
        {steps ? (
          <ol className={settingsUi.steps}>
            {steps.map((step) => (
              <li key={step}>{step}</li>
            ))}
          </ol>
        ) : (
          <p className={settingsUi.footer}>Pick your browser to download the extension and see how to install it.</p>
        )}

        <h2 className={settingsUi.sectionHeader}>Integrations</h2>
        <section className={settingsUi.group}>
          {INTEGRATIONS.map((integration) => (
            <div key={integration.name} className={settingsUi.integration}>
              <span className={settingsUi.integrationIcon} style={{ backgroundColor: integration.color }}>
                <integration.Icon size={15} />
              </span>
              <span className={settingsUi.integrationName}>{integration.name}</span>
              {status.state === 'present' && integration.capability === 'spotify' ? (
                <SpotifyIntegration />
              ) : status.state === 'present' && integration.capability === 'discord' ? (
                <DiscordIntegration />
              ) : (
                <span className={settingsUi.value}>{integrationStatus(status, integration, auth)}</span>
              )}
            </div>
          ))}
        </section>
        {auth.state === 'ready' && auth.auth.problem && (
          <p className={settingsUi.footer}>YouTube Music: {auth.auth.problem}.</p>
        )}
        <p className={settingsUi.footer}>
          Sign-ins stay inside the extension: this page only ever sees results, never your cookies or tokens.
        </p>
        <p className={settingsUi.footer}>
          Spotify Canvas, Discord presence and Listen Together are in{' '}
          <PrefetchLink to="/settings" className={settingsUi.inlineLink}>
            Settings
          </PrefetchLink>
          .
        </p>
      </div>
    </div>
  );
}

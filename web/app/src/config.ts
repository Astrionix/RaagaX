/** Build-time configuration, from Vite's `VITE_*` environment variables. */
export const config = {
  /** Pinned in development by the manifest `key` (web/extension/wxt.config.ts). */
  chromiumExtensionId: import.meta.env.VITE_EXTENSION_ID_CHROMIUM || DEV_EXTENSION_ID,
  /** The extension packages (web/extension: `pnpm package` copies them into public/downloads). */
  extensionChromeUrl: import.meta.env.VITE_EXTENSION_CHROME_URL || '/downloads/raaga-extension-chrome.zip',
  extensionFirefoxUrl: import.meta.env.VITE_EXTENSION_FIREFOX_URL || 'https://addons.mozilla.org/firefox/search/?q=raaga',
  /** The version the zips above hold, for the "update available" notice. */
  extensionManifestUrl: import.meta.env.VITE_EXTENSION_MANIFEST_URL || '/downloads/extension.json',
  androidAppUrl: import.meta.env.VITE_ANDROID_APP_URL || 'https://raaga.me',
  /** Raaga's Discord community server invite. */
  discordCommunityUrl: import.meta.env.VITE_DISCORD_COMMUNITY_URL || 'https://discord.gg/yGV2HqhSk',
  /** Raaga's Listen Together primary server. */
  partyServerUrl: import.meta.env.VITE_PARTY_SERVER_URL || 'https://raagax.onrender.com',
  /** Secondary backup servers for automatic failover when primary is unavailable. */
  partyBackupServerUrls: (import.meta.env.VITE_PARTY_BACKUP_SERVER_URLS || 'https://raaga.astrionix.online')
    .split(',')
    .map((s: string) => s.trim())
    .filter(Boolean),
  /** Raaga Connect Cloud E2EE relay server. */
  connectServerUrl: import.meta.env.VITE_CONNECT_SERVER_URL || 'https://raaga.astrionix.online',
  /** Desktop Compose Multiplatform release downloads (Windows, macOS, Linux). */
  desktopDownloads: {
    version: 'v2.1.7',
    windowsSetup: 'https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-2.1.7-windows-setup.exe',
    macArm64: 'https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-2.1.7-macos-arm64.dmg',
    macX64: 'https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-2.1.7-macos-x64.dmg',
    linuxAppImage: 'https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-2.1.7-linux-x86_64.AppImage',
    linuxDeb: 'https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-2.1.7-linux-amd64.deb',
    releasePage: 'https://github.com/Astrionix/RaagaX/releases/tag/v2.1.7',
  },
} as const;

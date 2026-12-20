// @vitest-environment happy-dom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import * as useExtensionMod from '@/extension/useExtension';
import * as useExtensionUpdateMod from '@/extension/useExtensionUpdate';
import * as useYtAuthMod from '@/extension/useYtAuth';
import * as useSpotifyAuthMod from '@/extension/useSpotifyAuth';
import * as useDiscordMod from '@/extension/useDiscord';
import ExtensionPage from './ExtensionPage';

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

const PUBLISHED_047: useExtensionUpdateMod.PublishedExtension = {
  version: '0.4.7',
  builtAt: '2026-12-20T13:59:59.820Z',
  files: { chrome: 'raaga-extension-chrome.zip', firefox: 'raaga-extension-firefox.xpi' },
};

async function renderPage() {
  const queryClient = new QueryClient();
  const container = document.createElement('div');
  document.body.appendChild(container);
  const root = createRoot(container);
  await act(async () => {
    root.render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <ExtensionPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );
  });
  return {
    text: () => container.textContent ?? '',
    unmount: () => act(async () => root.unmount()),
  };
}

describe('ExtensionPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(useExtensionUpdateMod, 'usePublishedExtension').mockReturnValue(PUBLISHED_047);
    vi.spyOn(useYtAuthMod, 'useYtAuth').mockReturnValue({ state: 'unavailable' } as any);
    vi.spyOn(useSpotifyAuthMod, 'useSpotifyAuth').mockReturnValue({ state: 'unavailable' } as any);
    vi.spyOn(useDiscordMod, 'useDiscord').mockReturnValue({ state: 'unavailable' } as any);
  });

  it('shows Update to v0.4.7 and pending connect status when Chrome v0.4.6 is installed', async () => {
    vi.spyOn(useExtensionMod, 'useExtension').mockReturnValue({
      state: 'present',
      extension: {
        bridge: { transport: 'external', call: vi.fn(), subscribe: vi.fn(() => () => {}) },
        info: {
          version: '0.4.6',
          protocol: 1,
          browser: 'chromium',
          capabilities: ['yt', 'yt.auth', 'yt.stats', 'addon', 'lyrics', 'spotify', 'discord'],
        },
      },
    });
    vi.spyOn(useExtensionUpdateMod, 'useExtensionUpdate').mockReturnValue({
      state: 'available',
      installed: '0.4.6',
      latest: PUBLISHED_047,
    });

    const view = await renderPage();
    const out = view.text();
    expect(out).toContain('Installed · v0.4.6');
    expect(out).toContain('Update to v0.4.7');
    expect(out).toContain('v0.4.7 · Chrome, Edge, Brave and other Chromium browsers');
    expect(out).toContain('Connect to Phone (LAN)');
    expect(out).toContain('Not available in this version yet');
    await view.unmount();
  });

  it('shows Up to date and HTTPS tunnel ready when Chrome v0.4.7 with connect is installed', async () => {
    vi.spyOn(useExtensionMod, 'useExtension').mockReturnValue({
      state: 'present',
      extension: {
        bridge: { transport: 'external', call: vi.fn(), subscribe: vi.fn(() => () => {}) },
        info: {
          version: '0.4.7',
          protocol: 1,
          browser: 'chromium',
          capabilities: ['yt', 'yt.auth', 'yt.stats', 'addon', 'lyrics', 'spotify', 'discord', 'connect'],
        },
      },
    });
    vi.spyOn(useExtensionUpdateMod, 'useExtensionUpdate').mockReturnValue({
      state: 'current',
      latest: PUBLISHED_047,
    });

    const view = await renderPage();
    const out = view.text();
    expect(out).toContain('Installed · v0.4.7');
    expect(out).toContain('v0.4.7 · Up to date');
    expect(out).toContain('HTTPS tunnel ready');
    await view.unmount();
  });

  it('marks Connect to Phone (LAN) as Chromium / Desktop only on Firefox', async () => {
    vi.spyOn(useExtensionMod, 'useExtension').mockReturnValue({
      state: 'present',
      extension: {
        bridge: { transport: 'relay', call: vi.fn(), subscribe: vi.fn(() => () => {}) },
        info: {
          version: '0.4.7',
          protocol: 1,
          browser: 'firefox',
          capabilities: ['yt', 'yt.auth', 'yt.stats', 'addon', 'lyrics', 'spotify', 'discord'],
        },
      },
    });
    vi.spyOn(useExtensionUpdateMod, 'useExtensionUpdate').mockReturnValue({
      state: 'current',
      latest: PUBLISHED_047,
    });

    const view = await renderPage();
    expect(view.text()).toContain('Chromium / Desktop only');
    await view.unmount();
  });

  it('shows Lossless (Tidal & Qobuz) ready status when lossless capability is present in v0.4.8', async () => {
    vi.spyOn(useExtensionMod, 'useExtension').mockReturnValue({
      state: 'present',
      extension: {
        bridge: { transport: 'external', call: vi.fn(), subscribe: vi.fn(() => () => {}) },
        info: {
          version: '0.4.8',
          protocol: 1,
          browser: 'chromium',
          capabilities: ['yt', 'yt.auth', 'yt.stats', 'addon', 'lyrics', 'spotify', 'lossless', 'discord', 'connect'],
        },
      },
    });
    vi.spyOn(useExtensionUpdateMod, 'useExtensionUpdate').mockReturnValue({
      state: 'current',
      latest: { ...PUBLISHED_047, version: '0.4.8' },
    });

    const view = await renderPage();
    const out = view.text();
    expect(out).toContain('Lossless (Tidal & Qobuz)');
    expect(out).toContain('Tidal & Qobuz FLAC ready');
    await view.unmount();
  });
});

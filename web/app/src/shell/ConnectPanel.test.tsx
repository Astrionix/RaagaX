// @vitest-environment happy-dom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useConnect } from '@/playback/connect/connectManager';
import { usePlayer } from '@/state/player';
import * as useExtensionMod from '@/extension/useExtension';
import { ConnectPanel } from './ConnectPanel';

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

async function renderConnectPanel() {
  const queryClient = new QueryClient();
  const container = document.createElement('div');
  document.body.appendChild(container);
  const root = createRoot(container);
  await act(async () => {
    root.render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <ConnectPanel />
        </MemoryRouter>
      </QueryClientProvider>,
    );
  });
  return {
    container,
    text: () => container.textContent ?? '',
    unmount: () => act(async () => root.unmount()),
  };
}

describe('ConnectPanel device switching', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(useExtensionMod, 'useExtension').mockReturnValue({ state: 'missing' });
    usePlayer.setState({
      status: 'playing',
      nowPlaying: {
        videoId: 'dQw4w9WgXcQ',
        title: 'Browser Song',
        artist: 'Web Artist',
        artworkUrl: null,
        durationSec: 210,
        streamInfo: null,
        stream: null,
      },
    });
    useConnect.setState({
      connectedDeviceId: 'phone-1',
      activeRemoteId: null,
      pairedDevices: [
        {
          id: 'phone-1',
          name: 'Galaxy',
          platform: 'android',
          form: 'phone',
          key: 'AAAA',
          pairedAt: 1,
          host: '192.168.1.42',
          port: 47232,
        },
      ],
      remoteStatus: {
        t: 'state',
        active: true,
        playing: false,
        track: { id: 'M7lc1UVf-VE', title: 'Phone Song', artist: 'Phone Artist', durationMs: 180_000 },
        positionMs: 10_000,
        durationMs: 180_000,
        volume: 0.8,
        repeat: 'off',
        shuffle: false,
        rate: 1,
      },
      remoteStatusAtMs: Date.now(),
    });
  });

  it('keeps "Play on Galaxy" visible even when the phone also has a paused active track', async () => {
    const view = await renderConnectPanel();
    const out = view.text();
    expect(out).toContain('Play on Galaxy');
    expect(out).toContain('Control Galaxy');
    expect(out).toContain('Play phone’s song here');
    await view.unmount();
  });

  it('shows "Play on this browser" and seek/transport controls when playing on mobile', async () => {
    useConnect.setState({ activeRemoteId: 'phone-1' });
    const view = await renderConnectPanel();
    const out = view.text();
    expect(out).toContain('Play on this browser');
    expect(view.container.querySelector('input[aria-label="Seek remote track"]')).not.toBeNull();
    expect(view.container.querySelector('button[aria-label="Next"]')).not.toBeNull();
    expect(view.container.querySelector('button[aria-label="Previous"]')).not.toBeNull();
    await view.unmount();
  });
});

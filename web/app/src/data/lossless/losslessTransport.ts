import type { DetectedExtension, HttpRequest, HttpResponse } from '@raaga/shared/bridge';
import { queryClient } from '@/lib/queryClient';
import { extensionQueryKey } from '@/extension/useExtension';

export class LosslessExtensionError extends Error {
  readonly reason: 'missing' | 'outdated';

  constructor(reason: 'missing' | 'outdated', message: string) {
    super(message);
    this.name = 'LosslessExtensionError';
    this.reason = reason;
  }
}

export type LosslessHttpClient = (request: HttpRequest, timeoutMs?: number) => Promise<HttpResponse>;

let activeTransport: LosslessHttpClient | null = null;

/** Allows tests to substitute the extension bridge transport cleanly. */
export function setLosslessTransport(client: LosslessHttpClient | null): void {
  activeTransport = client;
}

export async function getLosslessExtensionState(): Promise<'ready' | 'missing' | 'outdated'> {
  let ext = queryClient.getQueryData<DetectedExtension | null>(extensionQueryKey) ?? null;
  if (!ext?.bridge) {
    try {
      const { detectExtension } = await import('@raaga/shared/bridge');
      const { config } = await import('@/config');
      ext = await detectExtension({ chromiumExtensionId: config.chromiumExtensionId, timeoutMs: 1200 });
    } catch {
      ext = null;
    }
  }
  if (!ext?.bridge) return 'missing';
  if (!ext.info.capabilities.includes('lossless')) return 'outdated';
  return 'ready';
}

export async function losslessFetch(request: HttpRequest, timeoutMs = 20_000): Promise<HttpResponse> {
  if (activeTransport) {
    return activeTransport(request, timeoutMs);
  }

  let ext = queryClient.getQueryData<DetectedExtension | null>(extensionQueryKey) ?? null;
  if (!ext?.bridge) {
    const { detectExtension } = await import('@raaga/shared/bridge');
    const { config } = await import('@/config');
    ext = await detectExtension({ chromiumExtensionId: config.chromiumExtensionId, timeoutMs: 1500 });
  }

  if (!ext?.bridge) {
    throw new LosslessExtensionError('missing', 'Install the Raaga Extension to use Tidal & Qobuz lossless.');
  }
  if (!ext.info.capabilities.includes('lossless')) {
    throw new LosslessExtensionError(
      'outdated',
      'Update the Raaga Extension to v0.4.8 or newer to enable Tidal & Qobuz lossless.',
    );
  }

  return ext.bridge.call('lossless.fetch', request, { timeoutMs });
}

import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';

const GRANT_CHANNEL_NAME = 'raaga-lossless-grant';

export default function LosslessCallbackPage() {
  const [params] = useSearchParams();
  const grant = params.get('grant')?.trim() ?? '';
  const [done, setDone] = useState(false);

  useEffect(() => {
    if (!grant) return;
    try {
      window.opener?.postMessage({ type: 'zarz_grant', grant }, window.location.origin);
    } catch {
      // Opener may be closed or cross-origin
    }
    try {
      if (typeof BroadcastChannel !== 'undefined') {
        const ch = new BroadcastChannel(GRANT_CHANNEL_NAME);
        ch.postMessage({ type: 'zarz_grant', grant });
        ch.close();
      }
    } catch {
      // Ignore BroadcastChannel unavailability
    }
    setDone(true);
    const timer = setTimeout(() => window.close(), 350);
    return () => clearTimeout(timer);
  }, [grant]);

  return (
    <div className="mx-auto flex min-h-[50vh] max-w-md flex-col items-center justify-center px-6 text-center">
      <h1 className="type-title-2-emphasized text-primary">
        {grant ? (done ? 'Verification complete' : 'Finishing verification…') : 'Verification incomplete'}
      </h1>
      <p className="mt-2 type-body text-secondary">
        {grant
          ? 'You can close this tab and return to Raaga Settings.'
          : 'No verification grant was received. Close this tab and try again.'}
      </p>
    </div>
  );
}

import React, { lazy, Suspense } from 'react';
import { useSearchParams } from 'react-router-dom';
import { InlineLoading } from '@carbon/react';

const TOTPForm = lazy(() => import('./totp-form'));

/**
 * Route-level component rendered when the backend issues a fake redirect to
 * /login?authScheme=totp&returnUrl=<encoded>.
 *
 * Supported authScheme values can be extended here as more schemes are added.
 */
export default function AuthChallengePage() {
  const [params] = useSearchParams();
  const scheme    = params.get('authScheme');
  const returnUrl = params.get('returnUrl') ?? '/';

  if (scheme === 'totp') {
    return (
      <Suspense fallback={<InlineLoading />}>
        <TOTPForm returnUrl={decodeURIComponent(returnUrl)} />
      </Suspense>
    );
  }

  // Unknown scheme — let the normal login flow handle it.
  return null;
}

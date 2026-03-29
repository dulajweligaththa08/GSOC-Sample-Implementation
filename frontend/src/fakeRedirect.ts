import { navigate } from '@openmrs/esm-framework';

const FAKE_REDIRECT_KEY = 'redirectUrl';

/**
 * Wraps the raw fetch response and checks for a "fake redirect" JSON body.
 * The authentication module returns HTTP 200 with { redirectUrl: "..." } instead
 * of a real 302 so the SPA can intercept it and navigate without a full page reload.
 *
 * Call this inside openmrsFetch() after receiving a response, before returning it
 * to the caller.
 */
export async function handleFakeRedirect(response: Response): Promise<Response> {
  if (!isJsonResponse(response)) return response;

  // Clone so the original body stream is not consumed.
  const cloned = response.clone();
  try {
    const body = await cloned.json();
    if (body && typeof body[FAKE_REDIRECT_KEY] === 'string') {
      navigate({ to: body[FAKE_REDIRECT_KEY] });
      // Return a synthetic "redirecting" response so callers can bail early.
      return new Response(JSON.stringify({ redirecting: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }
  } catch {
    // Not JSON or no redirectUrl — fall through.
  }
  return response;
}

function isJsonResponse(response: Response): boolean {
  const ct = response.headers.get('Content-Type') ?? '';
  return ct.includes('application/json');
}

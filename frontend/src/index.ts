/**
 * index.ts — entry point for the authentication challenge extension.
 *
 * Wire AuthChallengePage into the O3 login app by registering it as a route
 * extension in routes.json (see below) and importing this module from the
 * login app's webpack config.
 */
export { default as AuthChallengePage } from './totp/auth-challenge-page';
export { handleFakeRedirect } from './fakeRedirect';

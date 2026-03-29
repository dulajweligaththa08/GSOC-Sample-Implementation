# O3 + openmrs-module-authentication Integration

Integrates the [openmrs-module-authentication](https://github.com/openmrs/openmrs-module-authentication) backend with the [O3 frontend](https://github.com/openmrs/openmrs-esm-core), enabling multi-factor authentication (MFA) flows — starting with TOTP — to work seamlessly inside the O3 SPA.

---

## Table of Contents

- [Background](#background)
- [How It Works](#how-it-works)
- [Project Structure](#project-structure)
- [Backend](#backend)
- [Frontend](#frontend)
- [API Reference](#api-reference)
- [Authentication Flow](#authentication-flow)
- [Adding a New Auth Scheme](#adding-a-new-auth-scheme)
- [Prerequisites](#prerequisites)
- [Getting Started](#getting-started)
- [Tech Stack](#tech-stack)

---

## Background

The `openmrs-module-authentication` module supports pluggable authentication schemes (TOTP, backup codes, etc.) but had no functional integration with the O3 UI. The core problem is that a standard HTTP 302 redirect — what a backend normally issues when a second factor is required — is silently followed by the browser's `fetch` implementation. The SPA never sees it and therefore cannot render the appropriate challenge form.

This project solves that with a **"fake redirect"** contract: the backend returns `HTTP 200` with a JSON body containing a `redirectUrl` field instead of a real redirect. `openmrsFetch()` in `esm-core` detects this field and uses the SPA's own `navigate()` to send the user to the correct challenge page — no full page reload, no broken flow.

---

## How It Works

```
1. User submits username + password (primary factor).
2. Backend sets session["AUTH_CHALLENGE"] = "totp".
3. Any subsequent REST call hits AuthenticationFilter.
4. Filter detects the pending challenge and returns:
       HTTP 200  { "redirectUrl": "/login?authScheme=totp&returnUrl=..." }
5. openmrsFetch() sees redirectUrl → calls navigate() → SPA routes to challenge page.
6. AuthChallengePage renders TOTPForm.
7. User enters 6-digit code → POST /ws/rest/v1/auth/totp/validate.
8. On success: session challenge cleared → navigate(returnUrl).
```

---

## Project Structure

```
.
├── backend/
│   └── src/main/
│       ├── java/org/openmrs/module/authentication/
│       │   ├── filter/
│       │   │   └── AuthenticationFilter.java       # Fake-redirect servlet filter
│       │   ├── scheme/
│       │   │   └── TotpAuthenticationScheme.java   # RFC 6238 TOTP validator
│       │   └── web/
│       │       └── TotpValidationController.java   # REST endpoints
│       └── resources/
│           └── web.xml                             # Filter registration
│
└── frontend/
    └── src/
        ├── totp/
        │   ├── auth-challenge-page.tsx             # Route-level challenge dispatcher
        │   ├── totp-form.tsx                       # TOTP input form (Carbon DS)
        │   └── totp-form.scss
        ├── fakeRedirect.ts                         # handleFakeRedirect() utility
        ├── index.ts                                # Public exports
        ├── openmrs-fetch.patch                     # Patch for openmrsFetch()
        └── routes.json                             # O3 route registration
```

---

## Backend

### `AuthenticationFilter`

A `javax.servlet.Filter` registered on `/ws/rest/*`. On every REST request it checks the session for a pending `AUTH_CHALLENGE` attribute. When one is present it short-circuits the filter chain and writes a fake-redirect JSON response instead of forwarding the request.

```java
// Session flag set by the primary login flow
session.setAttribute("AUTH_CHALLENGE", "totp");

// Filter response (HTTP 200, not 302)
{ "redirectUrl": "/login?authScheme=totp&returnUrl=%2Fws%2Frest%2F..." }
```

### `TotpAuthenticationScheme`

RFC 6238 / HOTP (RFC 4226) implementation using `HmacSHA1`.

- Reads the user's Base32-encoded secret from the `authentication.totp.secret` person attribute.
- Validates the submitted token against the current 30-second time window ±1 (90-second clock-drift tolerance).
- Calls `markChallengeComplete()` on success to remove the session flag and unblock subsequent requests.

### `TotpValidationController`

Spring `@RestController` at `/ws/rest/v1/auth/totp`.

| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/validate` | Validates a 6-digit token. Returns `200` on success, `401` on failure. |
| `POST` | `/status` | Returns `{ "configured": true\|false }` for the current user. |

### `web.xml`

Registers `AuthenticationFilter` on `/ws/rest/*`. Merge this snippet into the module's existing deployment descriptor.

---

## Frontend

### `fakeRedirect.ts`

```ts
export async function handleFakeRedirect(response: Response): Promise<Response>
```

Clones the fetch response, checks for a `redirectUrl` string in the JSON body, and calls `navigate()` if found. Returns a synthetic `{ redirecting: true }` response so `openmrsFetch()` callers can bail early. Plugged in via `openmrs-fetch.patch`.

### `totp-form.tsx`

Carbon Design System form component.

- Accepts only numeric input, capped at 6 digits.
- Posts to `POST /ws/rest/v1/auth/totp/validate`.
- Shows an `InlineNotification` on failure, clears the input, and restores focus.
- Navigates to `returnUrl` on success.
- Supports `autoComplete="one-time-code"` for browser/OS autofill.

### `auth-challenge-page.tsx`

Route-level component rendered at `/login?authScheme=<scheme>&returnUrl=<path>`. Reads `authScheme` from the query string and lazily renders the matching challenge form. Designed to be extended with additional schemes without touching the routing layer.

### `routes.json`

Registers `AuthChallengePage` on the `login` route with a `backendDependencies` guard requiring `authentication >= 2.0.0`.

---

## API Reference

### `POST /ws/rest/v1/auth/totp/validate`

**Request**
```json
{ "token": "123456" }
```

**Response — success**
```json
{ "status": "success" }
```

**Response — failure** `401`
```json
{ "error": "Invalid or expired token" }
```

---

### `POST /ws/rest/v1/auth/totp/status`

**Response**
```json
{ "configured": true }
```

---

## Authentication Flow

```
User submits username + password
          │
          ▼
  Backend sets session["AUTH_CHALLENGE"] = "totp"
          │
          ▼
  Next REST call → AuthenticationFilter
          │
          ├── challenge present?
          │         │
          │        YES
          │         │
          │         ▼
          │   HTTP 200 { "redirectUrl": "/login?authScheme=totp&returnUrl=..." }
          │
          ▼
  openmrsFetch() detects redirectUrl
          │
          ▼
  navigate() → /login?authScheme=totp&returnUrl=...
          │
          ▼
  AuthChallengePage → TOTPForm rendered
          │
          ▼
  User enters 6-digit code
          │
          ▼
  POST /ws/rest/v1/auth/totp/validate
          │
          ├── invalid → inline error, input cleared, focus restored
          │
          └── valid  → session["AUTH_CHALLENGE"] removed
                              │
                              ▼
                        navigate(returnUrl) ✓
```

---

## Adding a New Auth Scheme

1. **Backend** — after primary login, set `session["AUTH_CHALLENGE"] = "your-scheme"`. Implement a controller at `/ws/rest/v1/auth/your-scheme/validate`.
2. **Frontend** — add a branch in `auth-challenge-page.tsx`:

```tsx
if (scheme === 'your-scheme') {
  return <YourChallengeForm returnUrl={decodeURIComponent(returnUrl)} />;
}
```

No changes needed to `fakeRedirect.ts`, `openmrsFetch`, or `routes.json`.

---

## Prerequisites

| Requirement | Version |
|-------------|---------|
| OpenMRS Platform | `>= 2.6` |
| openmrs-module-authentication | `>= 2.0.0` |
| Node.js | `>= 18` |
| Java | `>= 11` |
| Maven | `>= 3.8` |

---

## Getting Started

### Backend

```bash
cd backend
mvn clean install
# Deploy the resulting .omod to your OpenMRS instance
```

### Frontend

```bash
cd frontend
yarn install
yarn start
```

Apply `src/openmrs-fetch.patch` to `openmrs-esm-core` to wire in `handleFakeRedirect()`:

```bash
git apply src/openmrs-fetch.patch
```

---

## Tech Stack

- **Java** — Servlet Filter, Spring MVC, OpenMRS Module API
- **TypeScript / React** — hooks, Carbon Design System, `openmrs-esm-framework` (`openmrsFetch`, `navigate`)
- **TOTP** — RFC 6238 / RFC 4226 (`HmacSHA1`, 30-second window, Base32 secret)

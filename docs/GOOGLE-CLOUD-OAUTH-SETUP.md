# Megh — Google Cloud OAuth Client Setup

The one console-side piece the founder does himself. Everything here is
preparation for M1 definition-of-done #1: *companion app logs in with Google
(`drive.readonly`) and shows the account* (see `M1-DESIGN.md` §5).

Why this is shaped the way it is:

- The companion phone app (`dev.megh.companion`) does standard OAuth 2.0 with
  PKCE via AppAuth (`net.openid:appauth`, no GMS) and needs an **Android**
  OAuth client: package name + SHA-1, **no client secret**.
- The TV reuses the same `client_id` when refreshing tokens
  (`POST https://oauth2.googleapis.com/token`, `grant_type=refresh_token`,
  `client_id` only — no secret, per `M1-DESIGN.md` §4). No second client is
  needed for the TV.
- The only scope is `https://www.googleapis.com/auth/drive.readonly` — a
  **Restricted** scope (confirmed in the M0 fact-check). While the app is
  unverified, Google caps it at 100 users and only *test users* you list can
  consent. That's fine for dev; verification is explicitly out of M1.

## Part A — Create the project

1. Go to [console.cloud.google.com](https://console.cloud.google.com) with the
   Google account that will own the project (any account works for dev).
2. Create a project (name it `megh` or anything memorable). Wait for the
   project to finish provisioning before continuing.

## Part B — OAuth consent screen

1. In the left nav: **APIs & Services → OAuth consent screen**.
2. User type: **External** (with a personal Gmail account this is the only
   option).
3. Fill in: App name `Megh`, User support email (your Gmail), and Developer
   contact information (your Gmail). Leave the rest at defaults for now.
4. **Scopes** → *Add or remove scopes*: search for and tick
   `https://www.googleapis.com/auth/drive.readonly`. It will appear under
   *Restricted scopes* — that's expected; no justification is needed until the
   (much later) verification step.
5. **Test users** → *Add users*: add the Gmail address(es) that will actually
   sign in during dev (your test account, plus the TV-owner's phone account if
   different). Anyone not on this list gets an "access denied" screen until the
   app is verified.
6. Leave the consent screen in **Testing** publishing status. Do not click
   "Publish app" until you're ready for OAuth verification (out of M1).

## Part C — Create the Android OAuth client

1. **APIs & Services → Credentials → Create Credentials → OAuth client ID**.
2. Application type: **Android**.
3. Name: `Megh companion (dev)` (or similar).
4. Package name: `dev.megh.companion` (must match the app's `applicationId` in
   `app/build.gradle.kts` exactly).
5. SHA-1 certificate fingerprint: paste the SHA-1 of the keystore the app will
   be signed with. During dev that's the debug keystore:

```bash
keytool -list -v \
  -keystore ~/.android/debug.keystore \
  -alias androiddebugkey \
  -storepass android -keypass android
```

Copy the `SHA1:` value (40 hex chars, colon-separated).

6. Click Create. Google generates a client ID like
   `NNNNNNNNNNNN-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx.apps.googleusercontent.com`
   — copy the full string. This is the `client_id` the companion app and the
   TV both use. There is no client secret for Android clients.

**When you move to a release build:** create a *second* Android OAuth client
in the same project with the release keystore's SHA-1 (same package name).
Debug and release builds have different fingerprints and Google keys clients
by (package, SHA-1).

## Part D — App-side constants (for the builder)

- **Client ID:** the string from Part C, used verbatim in the AppAuth
  authorization request.
- **Endpoints:** fetch from Google's discovery document rather than hardcoding:
  `AuthorizationServiceConfiguration.fetchFromIssuer(Uri.parse("https://accounts.google.com"))`.
- **Redirect URI:** the code uses the package-name scheme,
  `dev.megh.companion:/oauth2redirect` (`AuthManager.REDIRECT_URI`). AppAuth's
  `RedirectUriReceiverActivity` receives it; its scheme is set by
  `manifestPlaceholders["appAuthRedirectScheme"]` in
  `companion/build.gradle.kts` — keep the two in sync. Google disables custom
  URI schemes on new Android clients by default: in the client's
  **Advanced settings**, enable *Custom URI scheme*, or sign-in fails with
  `invalid_request`. (The reverse-client-ID scheme
  `com.googleusercontent.apps.<prefix>:/oauth2redirect` also works; change
  both places if you switch.)
- **Scope:** `https://www.googleapis.com/auth/drive.readonly`.
- **Getting a refresh token:** the pairing protocol needs the *refresh* token,
  and Google only returns one when the auth request asks for offline access.
  Include these extra parameters in the authorization request:
  `access_type=offline`, and on the very first authorization
  `prompt=consent` (forces Google to issue a fresh refresh token even if the
  account authorized before). Without this, re-auths silently return no
  refresh token and pairing has nothing to hand the TV.

## Part E — The five-second dev sanity check

1. Install the debug companion build on a real phone.
2. Tap sign-in → pick a test-user account → consent to the
   `drive.readonly` screen.
3. The app should show the account and hold a refresh token. That completes
   M1 test-plan proof #1 ("OAuth on a real phone → drive.readonly granted,
   refresh token returned"). If consent fails with an error 403 / access
   denied, the account isn't in the Test users list (Part B, step 5).

## What NOT to do

- Don't pick application type **Web** or **TVs and Limited Input devices**.
  The QR-code/TV-device flow was killed by the M0 fact-check: its allowed
  scopes can't carry `drive.readonly`, and `drive.file` can't scan a
  pre-existing library. The companion phone app is the login path.
- Don't skip the SHA-1 for the release keystore later — Google rejects token
  requests from an APK whose (package, SHA-1) doesn't match a registered
  client.
- Don't publish the consent screen to production before OAuth verification is
  complete — unverified apps with a Restricted scope get the scary "unverified
  app" warning and stay capped at 100 users.

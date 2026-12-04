# Who can use Megh, and how they get access

Megh reads Google Drive with `drive.readonly`, which Google classes as
**Restricted**. That one fact decides the rest: anyone can install Megh, but
Google only lets them sign in as far as the OAuth project allows.

## Now: up to 100 people, unverified

The consent screen is **In production** but not verified. Anyone with a Google
account can sign in, up to **100 people over the project's lifetime** (counted
by Google, never reset), each seeing a "Google hasn't verified this app"
notice. There's no list to maintain.

They install Megh on the TV, open it, and follow the code or QR code to
**sh0013.github.io/megh/link** on a phone or computer, choosing **Continue** on
the unverified notice.

**How the sign-in reaches the TV:** the page sends you to Google, which returns
a one-time code to the page. The page encrypts it to a key only that TV holds
and leaves it on the public relay [ntfy.sh](https://ntfy.sh); the TV collects
it and exchanges it with Google itself. The relay sees only the TV's public key
and ciphertext. The protocol is in code, with tests: `core/.../LinkSignIn.kt`,
`LinkCrypto.kt` and `site/link.html`.

**Why not Google's own TV sign-in (google.com/device):** it only grants
per-file access (`drive.file`), and choosing a folder there doesn't share
what's inside it. That can't show a library.

**Second permission, `drive.appdata`:** Megh's own hidden folder in each
account's Drive, holding one file of watch history so every TV picks up where
you left off. Accounts signed in before it was added sync once signed in again.

### Sharing builds

Give people **release builds signed with your own key**, never debug builds:
updates must be signed with the same key, so changing it later forces everyone
to uninstall. Keep the keystore out of the repo and backed up; point
`local.properties` at it (`megh.keystore`, `megh.keystore.password`,
`megh.key.alias`, `megh.key.password`). Without those, release builds fall
back to the debug key: fine for your own devices only.

Fire TV sticks and most Android TVs take `tv-armeabi-v7a-release.apk`; newer
boxes `tv-arm64-v8a-release.apk`. Publish GPL sources next to any APK you share
(`THIRD_PARTY_NOTICES.md`).

## Later: anyone (Google verification)

Removing the cap and the notice takes Google's review of the Restricted scope:
several weeks to a few months, and a recurring cost.

- [ ] Homepage and privacy policy on a domain you own, verified in Search Console
- [ ] Logo and app details on the consent screen
- [ ] A short demo video of the consent screen and how Drive data is used
- [ ] A written reason for `drive.readonly`: `drive.file` only covers files the
      app created or the user picked, so it can't browse a library
- [ ] A **CASA security assessment** by an approved lab, renewed yearly
- [ ] Submit for verification

There's no backend, so Drive data never leaves the user's devices; have that
answer ready for the assessment. Store listings are separate (Google Play needs
a current `targetSdk`; Amazon has its own review).

## Your own copy instead

Megh is GPL-3.0: anyone technical can build it against their own Google project
(`GOOGLE-CLOUD-OAUTH-SETUP.md`), with their own 100-user limit, without
involving you.

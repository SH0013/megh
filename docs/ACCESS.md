# Who can use Megh, and how they get access

Megh reads Google Drive with the `drive.readonly` scope, which Google classes
as **Restricted**. That one fact decides everything below: anyone can install
the apps, but Google only lets them sign in if your OAuth project allows it.

## Now: up to 100 people, unverified

The consent screen is **In production** but not yet verified. Anyone with a
Google account can sign in, up to **100 people over the project's lifetime**,
with no list to maintain.

**They:**
1. Install **Megh** on their TV (below).
2. Open it. The TV shows a code and a QR code.
3. On a phone or computer, open **sh0013.github.io/megh/link** (the QR code
   opens it with the code filled in), enter the code and sign in with Google.
4. On the "Google hasn't verified this app" notice, choose **Continue**, then
   allow Drive access. The whole library appears on the TV.

**How the sign-in reaches the TV** (`site/link.html`, `core/.../LinkSignIn.kt`):
the page sends you to Google; Google returns a one-time code to the page; the
page encrypts it to a key only that TV holds and posts it to a topic on the
public relay [ntfy.sh](https://ntfy.sh); the TV collects it and swaps it for
tokens with Google itself, using the web client's ID and secret from
`local.properties` (`megh.webClientId`, `megh.webClientSecret`). The relay sees
only the TV's public key and ciphertext. Set `meghRelayUrl` in
`gradle.properties` to use your own relay instead.

**Why not Google's own TV code page (google.com/device):** it only ever grants
per-file access (`drive.file`), and choosing a folder there doesn't share what's
inside it. That can't show a library.

**Limits until verification:**
- 100 people in total, counted by Google and never reset.
- The "hasn't verified this app" notice on every sign-in.

### Installing the apps

Friends need **release builds**, signed with your own key (see below), not the
debug APKs from your PC.

| Device | APK | How |
|---|---|---|
| Fire TV Stick, most Android TVs | `tv-armeabi-v7a-release.apk` | [Downloader](https://www.amazon.com/dp/B01N0BP507) app with a link to the file, or `adb install` |
| Newer boxes (Shield, Google TV Streamer) | `tv-arm64-v8a-release.apk` | Same |
| Android phone | `companion-release.apk` | Open the link on the phone and allow the install |

Publish them as GitHub release files, with the GPL sources next to them (see
`THIRD_PARTY_NOTICES.md`).

### Release signing

1. Create a keystore once, and **back it up**. Lose it and people can't update
   the apps.

   ```bash
   keytool -genkeypair -v -keystore megh-release.jks -alias megh -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Keep it out of the repo, and add this to `local.properties`:

   ```properties
   megh.keystore=C\:\\path\\to\\megh-release.jks
   megh.keystore.password=...
   megh.key.alias=megh
   megh.key.password=...
   ```

3. Get its SHA-1, then create a **second Android OAuth client** in the console
   (package `dev.megh.companion`, this SHA-1) and enable **Custom URI scheme**
   under its Advanced settings.

   ```bash
   keytool -list -v -keystore megh-release.jks -alias megh
   ```

4. Put the new client's ID in `gradle.properties` as `meghOAuthClientId`, then
   build:

   ```bash
   ./gradlew :tv:assembleRelease :companion:assembleRelease
   ```

Accounts already paired through the old client must pair again, because a
refresh token only works with the client that created it.

Without those settings, release builds are signed with the debug key: fine for
testing on your own devices, not for sharing.

## Later: anyone (Google verification)

Removing the 100-user cap and the warning takes Google's review
of the Restricted scope. Allow **several weeks to a few months**, and expect a
recurring cost.

- [ ] A homepage on a domain you own, verified in Google Search Console
- [ ] A privacy policy on that domain, saying what Megh reads and that it stays
      on the device. Include Google's Limited Use wording.
- [ ] Logo and app details on the consent screen (`branding/megh-icon.png`)
- [ ] A short demo video: the consent screen, and how Drive data is used
- [ ] A written reason why `drive.readonly` is needed. `drive.file` only covers
      files the app created or the user picked, so it can't browse a library.
- [ ] **A CASA security assessment** by an approved lab, required for Restricted
      scopes and renewed yearly. Pricing is set by the labs, so get a current quote.
- [ ] Set the publishing status to **In production** and submit for verification

Megh's design helps here: there's no backend, so Drive data never leaves the
user's devices. Have that answer ready for the assessment.

Store listings are separate: Google Play requires a current `targetSdk` (Megh is
on 34 and needs raising first) and Amazon has its own review.

## The open-source route

Megh is GPL-3.0, so anyone technical can skip your project entirely:

1. Create their own Google Cloud project and Android OAuth client
   (`docs/GOOGLE-CLOUD-OAUTH-SETUP.md`).
2. Build the apps with their own `meghOAuthClientId` and signing key.

They become their own test user, with their own 100-user limit, and with the
7-day re-pairing too. It doesn't need your involvement or your verification.

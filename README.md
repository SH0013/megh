<img src="branding/megh-lockup.png" alt="megh" width="320">

Native Android TV / Fire TV app that turns your Google Drive into a media
library, with **no home server**: sign in once on your phone, and your videos
and photos are on the TV.

- Who can use it, and how to share it: `docs/ACCESS.md`
- Pairing protocol: `docs/AUTH-PROTOCOL.md`
- M1 design: `docs/M1-DESIGN.md` · Brand: `branding/README.md`

**Status:** early. Sign-in, pairing and browsing work on a real Fire TV Stick 4K.

## Modules

| Module | What it is |
|---|---|
| `core` | Pure Kotlin/JVM: OAuth token models + refresh (`TokenRefresher`), Drive v3 REST client (OkHttp, no Google client lib), pairing JSON models. Shared by both apps. |
| `tv` | TV app in Compose for TV (`dev.megh.tv`). Home, Videos, Photos and Settings, cached library for instant launch, dual-backend player (Media3 + FFmpeg audio, libmpv fallback — see *Playback* below), NanoHTTPD TLS pairing server (`POST /pair` only), NSD advertiser, self-signed cert + SHA-256 fingerprint, `EncryptedSharedPreferences` token store keyed per account email. |
| `companion` | Phone app in Compose Material 3 (`dev.megh.companion`). AppAuth login (authorization code + PKCE, `drive.readonly`), `megh://pair` QR deep link with a confirm step, NSD discovery and manual address as fallbacks, TLS POST of the pairing JSON. |

**Hard rule, enforced by the dependency catalog:** zero Google Play Services
dependencies. Everything resolves from Google's Maven repo / Maven Central.

## Build

Requires JDK 17 (Android Studio: *Settings → Build Tools → Gradle → Gradle
JDK*) and the Android SDK (`local.properties` → `sdk.dir`). Toolchain: Gradle
8.14.3 wrapper, AGP 8.13, Kotlin 2.2, compileSdk 36.

```bash
# 1. Put your Android OAuth client ID in gradle.properties:
#    meghOAuthClientId=YOUR_CLIENT_ID.apps.googleusercontent.com

# 2. Build (or open the directory in Android Studio):
./gradlew :tv:assembleDebug :companion:assembleDebug :tv:testDebugUnitTest

# 3. Install:
#    - :tv on the Fire TV stick / Android TV. One APK per CPU (~25 MB release):
#      Fire TV sticks → tv-armeabi-v7a, newer boxes → arm64-v8a, emulator → x86_64.
#    - :companion on the phone

# Judge smoothness on :tv:assembleRelease (R8): debug Compose builds are much slower.
```

Compose stays on the 1.9 line (BOM 2025.10): newer versions drop API 25, which
Fire OS 6 sticks run.

## The TV app

A left rail with four places, and every video and photo in the linked Drive
(My Drive and Shared with me, all subfolders):

- **Home:** a hero that follows focus, over *Recently added videos* and
  *Recent photos*.
- **Videos** and **Photos:** a grid of folders. A folder with one file shows the
  file itself.
- **A video** opens a details page (backdrop, "1080p · 2h 49m · 6.7 GB", Play),
  then the player. Videos Drive mislabelled (e.g. `.mkv` as
  `application/octet-stream`) are kept by extension; iPhone `.MOV` (HEVC) is a
  normal video.
- **A photo** opens the viewer (Left/Right to page), showing Drive's
  server-rendered JPEG at screen size, so **HEIC/HEIF works on every TV**,
  including Android 7.1 sticks that can't decode it. The original is the fallback.
- **Settings:** linked accounts (switch, remove), Add account, theme (Twilight, or
  **Pitch black**: true black for OLED screens), subtitles, About and licenses.
- **Subtitles:** size, colour, background (none with an outline, or solid
  black; never see-through) and position, with a true-size preview. By default
  they sit under the picture so they never cover it, including in bars baked
  into the video frame, which Megh detects by sampling the picture
  (`ActiveRegionTracker`); with no room there, they stay low on the screen. Also changeable mid-film
  from the player's Audio and subtitles panel. Picture-based subtitles (PGS,
  VobSub) are images and can't be restyled.

The library is cached per account (`LibraryRepository`), so launches show it
immediately and refresh behind it. Grouping, labels and error wording are plain
Kotlin in `core` (`MediaLibrary`, `MediaLabels`, `AccessError`) with unit tests.
Thumbnails load through Coil with the account's token, sent only to Google's
image hosts.

## Playback

Two backends behind one `PlaybackEngine` interface (`tv/.../playback/`):

| Backend | Used for |
|---|---|
| **Media3** (default) | Hardware video decode, HDR/Dolby Vision as the device is licensed for, AC3/E-AC3/Atmos passthrough. Jellyfin's prebuilt FFmpeg extension decodes the audio the device can't (DTS, DTS-HD, TrueHD, AC3/E-AC3, FLAC, ALAC). Opus/Vorbis use Android's own decoders. |
| **libmpv** (fallback) | Containers Media3 has no extractor for (WMV/ASF, FLV, RealMedia), video codecs the device can't decode (VC-1, MPEG-2, …), styled ASS/SSA subtitles via libass. |

`BackendSelector` picks: WMV/FLV/RM go straight to mpv; everything else opens
on Media3 *paused*, which reports its tracks, and moves to mpv before the
first frame if a codec is unsupported or the file has ASS subtitles. A Media3
container/decoder error also retries once in mpv at the same position. The
controls are one overlay over either backend: Center pauses, Left/Right seek,
and Up or Menu opens audio and subtitles, where you can also switch players by
hand.

mpv streams Drive through `DriveStreamProxy`, a loopback-only HTTP proxy with a
per-session secret in the URL that adds the Bearer token and refreshes it on
401 — FFmpeg's HTTP stack can't do that itself.

**Fire OS 6 (Android 7.1, API 25)** — e.g. the Fire TV Stick 4K (2018) — is
supported, but libmpv needs Android 8.0, so there mpv is off: Media3 (with the
FFmpeg audio decoders) plays everything, ASS subtitles show unstyled, and
files only mpv can open (WMV, FLV, RealMedia, VC-1 without a hardware decoder)
fail with a message saying so.

Not yet: audio passthrough in mpv (`audio-spdif`), HDR tone-mapping in mpv
(HDR content should stay on Media3), Media3 HDR/DV checks per device.

## License

Megh is licensed under the [GNU GPL v3.0](LICENSE). The TV app bundles
GPL-3.0 builds of FFmpeg and mpv (via libmpv-android and Jellyfin's Media3
FFmpeg decoder), so the GPL is required, not just chosen. All other
dependencies are GPL-compatible. Component licenses, and what shipping an APK
obliges you to publish, are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
Both apps show it under *Open-source licenses*. For each release, attach the
GPL sources collected by `pwsh scripts/fetch-gpl-sources.ps1`.

## Pairing flow

Usually: sign in on the phone, scan the QR code on the TV with the phone's
camera, tap **Connect**. The manual fallback, when scanning isn't possible:

1. TV: **Get started** on first launch (later: Settings → **Add account**) —
   shows a QR code, a 6-digit code and the SHA-256 fingerprint of its
   self-signed certificate.
2. Phone: sign in with Google (`drive.readonly`), pick the TV from the
   discovered list.
3. Phone: confirm the fingerprint matches the TV screen, enter the code.
4. Phone POSTs the tokens to `https://<tv>:<port>/pair` over pinned TLS.
5. TV stores the account in encrypted storage and shuts the pairing server
   down. Pairing never runs longer than 5 minutes.

## What the founder must provide (cannot be done in this environment)

From `docs/M1-DESIGN.md` §8:

- A machine with **Android Studio** — the code here is uncompiled until it
  meets a real SDK. First order of business: sync, build, fix whatever the
  compiler disagrees with.
- A **Google Cloud project** with an OAuth consent screen and an **Android**
  OAuth client for `dev.megh.companion` (needs the app's SHA-1 from the
  release/debug keystore). Paste the client ID into `gradle.properties`
  (`meghOAuthClientId`).
- A test Google account with video files in Drive.
- A real **Fire TV stick** (and ideally an Android TV / Google TV) for the
  five device proofs below. The emulator can screen the UI; only hardware
  proves playback, seeking, and the no-GMS path.

## The five real-device proofs (definition of done)

1. OAuth on a real phone → `drive.readonly` granted, refresh token returned.
2. LAN pairing phone → real Android TV / Fire TV stick, code + fingerprint.
3. `files.list` on the TV with the transferred token (no GMS in the path).
4. Stream + seek a compatible MP4 via `alt=media` + `Range` on the TV.
5. Cold-start: token refresh from `EncryptedSharedPreferences` with no phone
   present.

## Explicitly out of M1

TMDB matching, posters/plots, multi-account merged library UI, personal
Year→Month timelines, resume state, incremental sync consumption, OAuth
verification submission, Play/Appstore listings. The Room dependencies are
already in the `tv` module; entities and DAOs land in M2.

Still to check before an Amazon submission: behaviour across Fire OS 7, 8 and 14.

## Security notes

- Refresh tokens cross the LAN only inside TLS pinned to the exact
  certificate the user verified on the TV screen (TOFU with explicit user
  verification — defeats passive sniffing and evil-twin impersonation).
- Pairing codes are single-use, 5-minute TTL, constant-time compared, and
  invalidated after 3 wrong attempts.
- `drive.readonly` is a **Restricted** scope: public launch needs Google
  OAuth verification (unverified builds are capped at 100 users). Start that
  process early; it is independent of this code.
- `android:allowBackup=false` on the TV app so encrypted token key material
  is never cloud-backed-up.

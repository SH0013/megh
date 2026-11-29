# Megh — M1 Technical Design

**Status:** approved for implementation · 2026-09-28
**PRD:** `~/workspace/drive-tv-app/PRD.md`
**Goal:** prove the core thesis on a real device —
connect one Google account → list one Drive folder → stream and seek one video.

M1 is the *proof*, not the product. Multi-account aggregation, TMDB metadata,
personal timelines, resume state and incremental sync are M2+. Nothing in M1
may block those, but nothing in M1 builds them.

---

## 1. Repo layout

```
megh/
├── README.md
├── docs/
│   ├── M1-DESIGN.md          # this file
│   └── AUTH-PROTOCOL.md      # companion → TV token transfer, step by step
├── settings.gradle.kts
├── build.gradle.kts          # root: repos, versions, shared config
├── core/                     # shared Kotlin module (JVM + Android)
│   └── src/main/kotlin/dev/megh/core/
│       ├── auth/             # token models, refresh logic, pairing payload
│       ├── drive/            # Drive REST client (OkHttp, no SDK)
│       └── net/              # LAN pairing server/client helpers
├── tv/                       # Android TV app (Leanback)
│   └── src/main/...
└── companion/                # Android phone app (AppAuth login + sender)
    └── src/main/...
```

**Package root:** `dev.megh`
**Language:** Kotlin · **Build:** Gradle Kotlin DSL
**minSdk:** `tv` 25 (Fire OS 6+, e.g. Fire TV Stick 4K 2018; the libmpv
fallback needs 26 and is disabled below it), `companion` 28 · **compileSdk 36**
**Hard rule:** zero Google Play Services dependencies. Everything must resolve
from Maven Central / Google's Maven repo without GMS.

### Dependency set (all GMS-free)

| Need | Library |
|---|---|
| Playback | `androidx.media3:media3-exoplayer`, `media3-ui`, `media3-datasource-okhttp` |
| TV UI | `androidx.leanback:leanback` |
| Phone OAuth | `net.openid:appauth` (pure OAuth, no GMS) |
| HTTP | `com.squareup.okhttp3:okhttp` |
| Encrypted storage | `androidx.security:security-crypto` (Tink, no GMS) |
| LAN pairing server (TV) | `org.nanohttpd:nanohttpd` (tiny, Apache-2.0) |
| NSD discovery | Android framework `NsdManager` (no dep) |
| JSON | `org.jetbrains.kotlinx:kotlinx-serialization-json` |
| Local DB (M2) | `androidx.room:room-*` (dependency present, schema lands in M2) |

---

## 2. Authentication — companion phone app + LAN transfer (locked)

This is the replacement for the refuted device-code flow. Full step-by-step in
`docs/AUTH-PROTOCOL.md`; the essentials:

1. **TV shows "Add account"** → starts a LAN-only HTTPS server (NanoHTTPD) on
   a random port, generates a single-use 6-digit pairing code (5-min expiry),
   advertises via NSD as `_meghpair._tcp`, and displays the code **plus the
   SHA-256 fingerprint of its self-signed certificate** on screen.
2. **Phone app** (companion) runs standard OAuth 2.0 with PKCE via AppAuth:
   scope `https://www.googleapis.com/auth/drive.readonly`, Google Android
   OAuth client (package `dev.megh.companion` + SHA-1, no client secret).
3. User picks the discovered TV in the phone app, enters the 6-digit code,
   and **confirms the certificate fingerprint matches the TV screen** (TOFU
   with explicit user verification — defeats LAN impersonation).
4. Phone POSTs `/pair` over that TLS connection:
   `{ code, account_email, refresh_token, access_token, access_token_expiry }`.
5. TV validates the code (constant-time compare, single use), writes a
   per-account record to `EncryptedSharedPreferences`, shuts down the pairing
   server.

**Token lifecycle on TV**

- Access tokens live in memory only. Refresh happens over plain HTTPS
  (`oauth2.googleapis.com/token`, refresh_token grant, client_id only) — no
  GMS, no WebView, no browser needed.
- Refresh tokens live in `EncryptedSharedPreferences` (AndroidX Security,
  AES256-GCM MasterKey — works on API 23+ without GMS).
- **Remove account** = delete the record + best-effort POST to
  `oauth2.googleapis.com/revoke`.
- **Off-LAN:** pairing requires phone and TV on the same network. The TV
  screen says so plainly. No relay server in M1 (would violate the no-server
  thesis).

---

## 3. Drive client (`core/drive`)

No Google API client library (it drags GMS-adjacent deps); raw REST via OkHttp.

- `GET /drive/v3/files` — `q`: `mimeType contains 'video/'`,
  `fields`: `nextPageToken,files(id,name,mimeType,size,modifiedTime,createdTime,thumbnailLink,imageMediaMetadata,videoMediaMetadata,capabilities/canDownload)`,
  `pageSize=1000`, `orderBy=folder`. ~5 list calls ≈ 500 quota units for a
  5,000-item library (verified M0 math).
- `GET /drive/v3/changes` — start-page token persisted per account; M1 stores
  the token, M2 consumes the deltas.
- **Streaming URL:** `GET /drive/v3/files/{id}?alt=media` with `Range` and
  `Authorization: Bearer` headers. Honor `capabilities.canDownload == false`
  (show "unavailable", don't retry blindly).
- **Thumbnails:** `thumbnailLink` is short-lived and auth-dependent — resolve
  at bind time in the UI layer, never cache the URL (M0 verdict).

## 4. Playback (`tv`)

- Media3 `ExoPlayer` + `DefaultHttpDataSource.Factory`, with
  `Authorization: Bearer <token>` in default request properties and
  cross-protocol redirects allowed.
- **401 handling:** wrap the factory — on 401, refresh the access token once
  via `core/auth` and retry the request with the new token.
- **Seeking:** `Range` requests are confirmed working; actual seekability is
  container-dependent (fast-start MP4 seeks well, files with the moov atom at
  the end don't). The player surfaces this honestly — no fake seek bar.
- M1 UI: Leanback `BrowseSupportFragment` with one row per folder's videos,
  `PlaybackSupportFragment` (or leanback video fragment) with transport
  controls. Posters/metadata are M2 — M1 shows filenames and does the job.

## 5. What M1 delivers (definition of done)

1. Companion app logs in with Google (`drive.readonly`) and shows the account.
2. TV pairs with the phone over LAN (code + fingerprint check) and stores the
   account.
3. TV lists one Drive folder's videos.
4. TV streams one video and seeks forward/backward on a real device.
5. Second pairing adds a second account record (proves the multi-account data
   model, even though aggregation UI is M2).

## 6. Test plan — the five real-device proofs (from M0)

1. OAuth on a real phone → `drive.readonly` granted, refresh token returned.
2. LAN pairing phone → real Android TV / Fire TV stick, code + fingerprint.
3. `files.list` on the TV with the transferred token (no GMS in the path).
4. Stream + seek a compatible MP4 via `alt=media` + `Range` on the TV.
5. Cold-start: token refresh from `EncryptedSharedPreferences` with no phone
   present.

## 7. Explicitly out of M1

TMDB matching, posters/plots, multi-account merged library UI, personal
Year→Month timelines, resume state, incremental sync consumption, OAuth
verification submission, Play/Appstore listings.

## 8. What the builder needs from the founder (cannot be done in this environment)

- A machine with **Android Studio** (I have no Android SDK here — code is
  written compiling-plausible but **uncompiled** until it meets a real SDK).
- A **Google Cloud project** with an OAuth consent screen and an **Android**
  OAuth client for `dev.megh.companion` (needs the app's SHA-1).
- A test Google account with video files in Drive.
- A real **Fire TV stick** (and ideally an Android TV / Google TV) for the
  five device proofs. The emulator can screen the UI; only hardware proves
  playback, seeking and the no-GMS path.

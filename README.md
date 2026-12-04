<img src="branding/megh-lockup.png" alt="megh" width="320">

A native Android TV / Fire TV app that turns your Google Drive into a
Netflix-style library, with **no server**: sign in once with a code, and your
films, shows, videos and photos are on the TV.

- Who can use it and how to share it: [`docs/ACCESS.md`](docs/ACCESS.md)
- Running it on your own Google project: [`docs/GOOGLE-CLOUD-OAUTH-SETUP.md`](docs/GOOGLE-CLOUD-OAUTH-SETUP.md)
- Brand: [`branding/README.md`](branding/README.md) · Licences: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)

## What it does

- **Sign-in without a phone app:** the TV shows a code; you sign in on any
  phone or computer at Megh's page, and the TV receives the result through an
  encrypted relay.
- **A real library:** files are matched to TMDb (posters, logos, cast,
  English titles), grouped into films and shows with seasons and specials,
  browsable as rows, filtered with one-press pickers, searched by title,
  actor or file name. Several Google accounts can be combined.
- **Folders** mirror Drive as it is, for everything else (home videos, photos,
  PDFs).
- **Player:** resume, separate audio and subtitle choices, English subtitles
  for other-language titles, previous/next episode, watch history shared by
  every TV on the account.

## Modules

| Module | What it is |
|---|---|
| `core` | Pure Kotlin/JVM, unit-tested: sign-in protocol, Drive REST client (no Google client library), library model, TMDb matching, watch-history merge, MKV repairs. |
| `tv` | The TV app (`dev.megh.tv`), Compose for TV. Media3 with FFmpeg audio decoders; libmpv as a fallback on Android 8+. |
| `site` | The homepage, privacy policy and sign-in page, published to GitHub Pages from the `gh-pages` branch. |
| `companion` | The retired phone app, from before code sign-in. Not needed. |

Rules that used to be written here (zero Google Play Services, the sign-in
page agreeing with the app and the privacy policy, no secrets in the repo,
every library in the licence notices) are tests now:
`core/src/test/.../RepoConsistencyTest.kt`.

## Build

JDK 17 and the Android SDK (`local.properties` → `sdk.dir`). Keys go in
`local.properties`, which is never committed: `megh.webClientId`,
`megh.webClientSecret`, `megh.tmdbToken`.

```bash
./gradlew :core:test :tv:testReleaseUnitTest :tv:assembleRelease
```

One APK per CPU: Fire TV sticks take `tv-armeabi-v7a`, newer boxes
`arm64-v8a`, the emulator `x86_64`. Judge smoothness on release builds; debug
Compose builds are much slower. Compose stays on the 1.9 line: newer versions
drop API 25, which Fire OS 6 sticks run.

## License

GPL-3.0 ([LICENSE](LICENSE)). The TV app bundles GPL builds of FFmpeg and mpv,
so the GPL is required, not just chosen. Shipping an APK obliges you to publish
the GPL sources: `pwsh scripts/fetch-gpl-sources.ps1` collects them.

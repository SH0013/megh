<img src="branding/megh-tv.svg" alt="Megh" width="200">

**Browse your Google Drive on Android TV or Fire TV.**

Megh lets you open a folder of family photos or play a home video on the big
screen using just the TV remote. Your files stay in Drive. You don't need to
copy them to the TV or run a separate media server.

## TV library and playback

- Open **Settings → Primary Drive** to choose where to sync lists and combined progress. Each source still syncs its own history. All TVs using that primary share personal preferences. Deliberately removing a secondary account also removes its backup records and exclusive list entries on sync. A temporary outage preserves those records.
- Hold Select on a matched title or open **More → Lists & details** to manage lists, hide recommendations or refresh credits. Saved rows appear on Home when they contain available titles. Use **Save smart collection** in the full grid to save a filter.
- For personal Letterboxd ratings, place an exported `ratings.csv` in a linked Drive. Select **Settings → Import Letterboxd ratings**, choose the file and confirm the matched titles. Exact unique name and year matches update the current library. Other ratings remain unchanged. The Letterboxd QR opens the public movie page on a phone.
- Press Down on movie details to explore credits, facts, available extras, QR links and file information. Audio and subtitle hints in file details use filename tags.
- Media3 tries device decoding before the ARM libgav1 software extension. Throughput, color reproduction and HDR depend on the device. See `docs/MEGH-PREVIEW.md` for the test checklist.

## How it works

1. **Pair the TV.** On the same private network, scan the QR code on your phone or enter the TV code at [Megh Link](https://sh0013.github.io/megh/link) on your computer. Sign in with Google and choose **Send to TV**.
2. **Find a file.** Browse the same folders you use in Drive, switch between connected accounts, or search by filename.
3. **Pick up where you left off.** Resume a video on another connected TV and adjust audio and subtitles with the remote.

For films and shows in your own collection, Megh uses TMDb to identify titles,
add artwork and group episodes by season. Megh supplies no media catalog.

## Getting started

- [Who can sign in and how to share access](docs/ACCESS.md)
- [Set up your own Google Cloud project](docs/GOOGLE-CLOUD-OAUTH-SETUP.md)
- [Build the TV app](#build)
- [Brand assets](branding/README.md) · [Third-party licences](THIRD_PARTY_NOTICES.md)

## TV remote shortcuts

- Press **Down** for Subtitles, Audio, Screen, Chapters and Settings. The row adapts to the file. **Up** opens tracks. **Menu** opens playback settings.
- Use **Left** and **Right** on a setting to adjust it. **Select** resets that setting. A negative audio delay brings sound earlier. Subtitle delay is independent. Timing changes in 50 ms steps up to 3 seconds in either direction. Speed ranges from 0.5× to 2×. The TV remembers these settings per file.
- **Fit** shows the original picture and is the default. **Fill** crops to the display. **Zoom** also crops a screen-shaped frame by 1.35× to remove embedded bars. **Stretch** changes proportions. **Custom zoom** magnifies from 100% to 200%.
- During playback use **Left** and **Right** to seek. Thumbnails come from recent frames held in memory or the new frame after seeking. No second video stream is opened.
- **Settings** also offers playback information, switching movie copies at the same timestamp and previous or next playlist items. Different cuts may have different timing. When a chapter identifies an intro or credits, press **Select** on the skip prompt. The next episode countdown lasts 10 seconds. **Back** cancels it.
- Choose **Versions** to play a specific movie file. This TV remembers that file across launches and account merges. A direct folder selection takes priority. The menu shows the codec when identified in the filename. If the player cannot decode AV1, it tries an HEVC or AVC copy of the same movie at the requested position, preferring a previously saved HEVC copy.
- Hold **Select** on a Home card for more options. The avatar opens Settings.
- Search offers **Clear search** and **Clear history**. Turn off **Save recent searches** in Settings to clear and stop recording searches on this TV.

## Modules

| Module | What it is |
|---|---|
| `core` | Pure Kotlin/JVM, unit-tested: sign-in protocol, Drive REST client (no Google client library), library model, TMDb matching, watch-history merge, MKV repairs. |
| `tv` | The TV app (`dev.megh.cinema`, Kotlin namespace `dev.megh.tv`). For in-place updates of legacy installations, build with `-PmeghApplicationId=dev.megh.tv` and the original signing key. A different application ID starts with separate accounts and history, Compose for TV. Media3 with FFmpeg audio decoders; libmpv as a fallback on Android 8+. |
| `site` | The homepage, privacy policy and sign-in page, published to GitHub Pages from the `gh-pages` branch. |
| `companion` | The retired phone app, from before code sign-in. Not needed. |

Rules that used to be written here (zero Google Play Services, the sign-in
page agreeing with the app and the privacy policy, no secrets in the repo,
every library in the licence notices, Fire OS 6 support, brand colours) are
tests now: `core/src/test/.../RepoConsistencyTest.kt`.

## Build

JDK 17 and the Android SDK (`local.properties` → `sdk.dir`). Keys go in
`local.properties`, which is never committed: `megh.webClientId`,
`megh.webClientSecret`, `megh.tmdbToken`.

```bash
./gradlew :core:test :tv:testReleaseUnitTest :tv:assembleRelease
```

One APK per CPU: Fire TV sticks take `tv-armeabi-v7a`, newer boxes
`arm64-v8a`, the emulator `x86_64`. Judge smoothness on release builds; debug
Compose builds are much slower. `pwsh scripts/tv-install.ps1` installs on a
Fire TV over adb, and refuses while something is playing on it.

## License

GPL-3.0 ([LICENSE](LICENSE)). The TV app bundles GPL builds of FFmpeg and mpv,
so the GPL is required, not just chosen. Shipping an APK obliges you to publish
the GPL sources: `pwsh scripts/fetch-gpl-sources.ps1` collects them.

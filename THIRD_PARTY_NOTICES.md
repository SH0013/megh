# Third-party licenses

Megh is licensed under the **GNU General Public License v3.0** (see
`LICENSE`). That choice is not optional for the TV app: it bundles GPL-3.0
binaries (FFmpeg, mpv). Every other dependency is under a license compatible
with GPL-3.0 (Apache-2.0, MIT, BSD, ISC).

## Bundled native code (TV app)

### `dev.jdtech.mpv:libmpv` 1.0.0

[libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android)
v1.0.0 builds these from source and links them into `libmpv.so` and the
`libav*`/`libsw*` libraries (versions from its
`buildscripts/include/depinfo.sh`):

| Component | Version | License |
|---|---|---|
| **FFmpeg** | 8.1 | GPL-3.0-or-later — built with `--enable-gpl --enable-version3` (checked in the binary) |
| **mpv** | 0.41.0 | GPL-2.0-or-later; with the GPL FFmpeg above the combination is GPL-3.0 |
| libplacebo | 7.360.1 | LGPL-2.1-or-later |
| libass | 0.17.4 | ISC |
| HarfBuzz | 14.1.0 | MIT |
| FriBidi | 1.0.16 | LGPL-2.1-or-later |
| FreeType | 2.14.3 | FTL or GPL-2.0-or-later |
| fontconfig | 2.17.1 | HPND-sell-variant (MIT-style) |
| libxml2 | 2.15.2 | MIT |
| Mbed TLS | 3.6.6 | Apache-2.0 or GPL-2.0-or-later |
| dav1d | 1.5.3 | BSD-2-Clause |
| Lua | 5.2.4 | MIT |
| libunibreak | 6.1 | Zlib |
| libmpv-android wrapper (`MPVLib`, `libplayer.so`) | 1.0.0 | MIT |

### `org.jellyfin.media3:media3-ffmpeg-decoder` 1.8.0+1

[jellyfin-androidx-media](https://github.com/jellyfin/jellyfin-androidx-media)
tag `v1.8.0+1` (`84ef4b72`), published as **GPL-3.0**. `libffmpegJNI.so`
statically links FFmpeg from the `release/6.0` branch (commit `d388c347`),
configured with only these decoders: flac, alac, pcm_mulaw, pcm_alaw, mp3,
aac, ac3, eac3, dca (DTS), mlp, truehd. The JNI glue is androidx/media's
`decoder_ffmpeg` (Apache-2.0) at commit `b7bbc6e2`.

### Also bundled

LLVM libc++ (`libc++_shared.so`, from the NDK builds above):
Apache-2.0 WITH LLVM-exception.

## Java/Kotlin libraries

Every Maven group in `gradle/libs.versions.toml` must appear here
(`RepoConsistencyTest` fails the build otherwise); exact versions live there.

| Library | Maven group | Used in | License |
|---|---|---|---|
| AndroidX Media3 (ExoPlayer, UI, OkHttp data source) | `androidx.media3` | `tv` | Apache-2.0 |
| Jetpack Compose (UI, Foundation, Material 3) | `androidx.compose`, `androidx.compose.ui`, `androidx.compose.foundation`, `androidx.compose.material3` | `tv`, `companion` | Apache-2.0 |
| Compose for TV (`tv-material`) | `androidx.tv` | `tv` | Apache-2.0 |
| Activity, Lifecycle | `androidx.activity`, `androidx.lifecycle` | `tv`, `companion` | Apache-2.0 |
| AndroidX Security Crypto (incl. Tink) | `androidx.security` | `tv` | Apache-2.0 |
| ZXing core (QR codes) | `com.google.zxing` | `tv` | Apache-2.0 |
| AppAuth for Android | `net.openid` | `companion` | Apache-2.0 |
| OkHttp | `com.squareup.okhttp3` | all | Apache-2.0 |
| kotlinx.serialization, Kotlin standard library | `org.jetbrains.kotlinx` | all | Apache-2.0 |
| NanoHTTPD | `org.nanohttpd` | `tv` | BSD-3-Clause |
| Coil (incl. kotlinx.coroutines, Okio) | `io.coil-kt` | `tv` | Apache-2.0 |
| Media3 FFmpeg decoder, libmpv (above) | `org.jellyfin.media3`, `dev.jdtech.mpv` | `tv` | GPL-3.0 |
| Material Icons (as vector drawables) | | `tv` | Apache-2.0 |
| Sora typeface, copyright 2019 The Sora Project Authors | | `tv`, `companion` | SIL OFL 1.1 (text below the GPL) |
| Inter typeface, copyright 2016 The Inter Project Authors | https://github.com/rsms/inter | `tv` | SIL OFL 1.1 (text below the GPL) |

## Data services

| Service | Used for | Terms |
|---|---|---|
| The Movie Database (TMDB), themoviedb.org | Film and TV titles, posters, backdrops, overviews, cast | [TMDB API Terms of Use](https://www.themoviedb.org/api-terms-of-use): free for non-commercial use with attribution. This product uses the TMDB API but is not endorsed or certified by TMDB. |

## What distributing the APKs requires

- **Source for the GPL binaries.** Anyone you give an APK must be able to
  get the Corresponding Source of everything above — sources *plus* the build
  scripts used. Upstream links alone can disappear, so each release mirrors
  them: `pwsh scripts/fetch-gpl-sources.ps1` fetches all 17 sources at the
  exact revisions listed here into `build/gpl-sources/` (with `SHA256SUMS` and
  `SOURCES.md`); attach those files to the release. `-Check` verifies every
  pinned revision still exists upstream without downloading.
- **Source for Megh itself:** this repository, at the tag of the release.
- **License texts in the app.** Both apps show this file and the GPL text
  under *Open-source licenses* (TV: Settings row; phone: main screen). They
  are bundled from the repo root at build time, so keep this file current.
- **When bumping `libmpv` or `media3-ffmpeg-decoder`,** update the tables
  above and `$Sources` in `scripts/fetch-gpl-sources.ps1` from the new
  upstream tag (`depinfo.sh`; the `ffmpeg`/`media` submodule commits).
- **Patents are separate.** The GPL gives no patent rights. Decoding formats
  such as DTS, TrueHD and HEVC in software may need patent licenses in some
  countries; that is a distribution question, not a copyright one.

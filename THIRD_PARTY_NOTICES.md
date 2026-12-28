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

### AV1 software decoding for ARM

Media3 1.8.0 decoder_av1 Java and JNI sources (Android Open Source Project),
libgav1 0.19.0, Abseil 20240116.2 and Google cpu_features 0.9.0.
The sources and versions are listed in scripts/build-av1.ps1.
See the Apache 2.0 and additional cpu_features notices below.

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

## AV1 dependency license texts

                                 Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work
      (an example is provided in the Appendix below).

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship. For the purposes
      of this License, Derivative Works shall not include works that remain
      separable from, or merely link (or bind by name) to the interfaces of,
      the Work and Derivative Works thereof.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner. For the purposes of this definition, "submitted"
      means any form of electronic, verbal, or written communication sent
      to the Licensor or its representatives, including but not limited to
      communication on electronic mailing lists, source code control systems,
      and issue tracking systems that are managed by, or on behalf of, the
      Licensor for the purpose of discussing and improving the Work, but
      excluding communication that is conspicuously marked or otherwise
      designated in writing by the copyright owner as "Not a Contribution."

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work,
      where such license applies only to those patent claims licensable
      by such Contributor that are necessarily infringed by their
      Contribution(s) alone or by combination of their Contribution(s)
      with the Work to which such Contribution(s) was submitted. If You
      institute patent litigation against any entity (including a
      cross-claim or counterclaim in a lawsuit) alleging that the Work
      or a Contribution incorporated within the Work constitutes direct
      or contributory patent infringement, then any patent licenses
      granted to You under this License for that Work shall terminate
      as of the date such litigation is filed.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and

      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and

      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work,
          excluding those notices that do not pertain to any part of
          the Derivative Works; and

      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file, excluding those notices that do not
          pertain to any part of the Derivative Works, in at least one
          of the following places: within a NOTICE text file distributed
          as part of the Derivative Works; within the Source form or
          documentation, if provided along with the Derivative Works; or,
          within a display generated by the Derivative Works, if and
          wherever such third-party notices normally appear. The contents
          of the NOTICE file are for informational purposes only and
          do not modify the License. You may add Your own attribution
          notices within Derivative Works that You distribute, alongside
          or as an addendum to the NOTICE text from the Work, provided
          that such additional attribution notices cannot be construed
          as modifying the License.

      You may add Your own copyright statement to Your modifications and
      may provide additional or different license terms and conditions
      for use, reproduction, or distribution of Your modifications, or
      for any such Derivative Works as a whole, provided Your use,
      reproduction, and distribution of the Work otherwise complies with
      the conditions stated in this License.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.
      Notwithstanding the above, nothing herein shall supersede or modify
      the terms of any separate license agreement you may have executed
      with Licensor regarding such Contributions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor,
      except as required for reasonable and customary use in describing the
      origin of the Work and reproducing the content of the NOTICE file.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work (and each
      Contributor provides its Contributions) on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE. You are solely responsible for determining the
      appropriateness of using or redistributing the Work and assume any
      risks associated with Your exercise of permissions under this License.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort (including negligence), contract, or otherwise,
      unless required by applicable law (such as deliberate and grossly
      negligent acts) or agreed to in writing, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the
      Work (including but not limited to damages for loss of goodwill,
      work stoppage, computer failure or malfunction, or any and all
      other commercial damages or losses), even if such Contributor
      has been advised of the possibility of such damages.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this
      License. However, in accepting such obligations, You may act only
      on Your own behalf and on Your sole responsibility, not on behalf
      of any other Contributor, and only if You agree to indemnify,
      defend, and hold each Contributor harmless for any liability
      incurred by, or claims asserted against, such Contributor by reason
      of your accepting any such warranty or additional liability.

   END OF TERMS AND CONDITIONS

   APPENDIX: How to apply the Apache License to your work.

      To apply the Apache License to your work, attach the following
      boilerplate notice, with the fields enclosed by brackets "[]"
      replaced with your own identifying information. (Don't include
      the brackets!)  The text should be enclosed in the appropriate
      comment syntax for the file format. We also recommend that a
      file or class name and description of purpose be included on the
      same "printed page" as the copyright notice for easier
      identification within third-party archives.

   Copyright [yyyy] [name of copyright owner]

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.

--------------------------------------------------------------------------------
For files in the `ndk_compat` folder:
--------------------------------------------------------------------------------

Copyright (C) 2010 The Android Open Source Project
All rights reserved.
Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions
are met:
 * Redistributions of source code must retain the above copyright
   notice, this list of conditions and the following disclaimer.
 * Redistributions in binary form must reproduce the above copyright
   notice, this list of conditions and the following disclaimer in
   the documentation and/or other materials provided with the
   distribution.
THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS
FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE
COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT,
INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING,
BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS
OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED
AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT
OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF
SUCH DAMAGE.

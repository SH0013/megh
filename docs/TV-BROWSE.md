# Movies and TV Shows on Fire TV

The TV build uses the landing pages and fixed-width landscape cards. Older browse feature switches are no longer supported.

## Build and verify

Use JDK 17, Android platform 36, and the existing local credentials. Keep credentials and APKs outside Git.

```powershell
.\gradlew.bat :core:test :tv:testDebugUnitTest
.\gradlew.bat :tv:assembleRelease -PbrowseTestApp=true
```

The second command builds **Megh Preview** (`dev.megh.cinema.browsetest`) under `tv/build/preview/outputs/apk/release`. Use the armeabi-v7a APK for the API 25 Fire TV Stick 4K. This separate package requires its own sign-in. It cannot replace the regular package. The linked cloud accounts still access the same Drive data.

For a regular update, save the installed APK first. Check the installed version code, package ID and signing certificate against the candidate with `apksigner verify --print-certs`. The project's release configuration uses the debug key when no release keystore is configured. Never uninstall or clear data to resolve a mismatch.

For rollback, archive the known-good APK and its signing details before updating. Build a rollback from that source revision with a higher version code if an in-place rollback is needed. Verify both signatures and version codes before installation.

## Performance gate

Compare the known-good and candidate release builds on the same package, library, display mode and cache conditions.

- Confirm the foreground activity before every input batch. Stop on any unexpected activity. Capture the screen between short batches.
- Time cold launch through a usable Movies or TV Shows landing page. Compare against the first usable row in the original UI.
- Reset `dumpsys gfxinfo <package> reset`. Navigate 20 positions right, down one row, 20 left and repeat across five populated rows, at normal speed and with rapid presses. Collect `dumpsys gfxinfo <package>` and `dumpsys meminfo <package>`.
- Require p90 at most 32 ms, jank within five percentage points of baseline, total PSS within 15% and cold entry within 10%. Compare continuous navigation PSS at one and five minutes for growth below 5%.
- Verify focus, overscan and artwork fallbacks at 720p, 1080p and 4K output. Check both account modes, alternate copies across drives, resume, episodes, folders, long-press actions, all filters, rematches, empty and offline states, and repeated Back navigation.

The local API 25 Robolectric tests exercise navigation with synthetic data. Device performance and live-account behavior require the physical stick.

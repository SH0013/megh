# Megh TV usability and code review

Reviewed 17 December 2026. Scope includes the current TV UI, library and watch-history paths, playback controls, account settings, sign-in site and build instructions. The retired companion app received a unit-test check only. File references under ui and library are relative to tv/src/main/kotlin/dev/megh/tv. Line numbers include the existing local PlayerActivity edits.

## Implementation follow-up

The findings below record the initial review. The working tree now includes the changes described here. Original line numbers and test counts refer to the earlier build.

- Search waits for current results before moving focus. Recent searches can be cleared or disabled, and turning off saving clears the list.
- Home cards support the file menu, with a one-time hint. The Settings label appears on avatar focus. Empty filtered grids offer a direct reset. Account removal focuses Cancel.
- The library refresh checks snapshot content, including parent changes. PDF-only drives are browsable. PDFs stream to individual cache files and render on a worker. Photo albums exclude documents and restricted files.
- Watch sync stops before merging unreadable data and records the latest attempt separately from the last success. Sign-in status announcements distinguish sending the code from TV confirmation.
- The player handles Play and Pause independently, honors pause during startup, and exposes actions to accessibility services. Down opens the control row. Screen offers Fit, Zoom and Stretch for the current video across both engines.
- Both TV launcher crops use the rounded white M on black. The site and retired phone app retain their original artwork.
- The release tests register the host with Robolectric because adding it only to the test manifest did not fix API 25 resolution. The production APK excludes the host. Media3 usage explicitly opts into the libraries’ unstable interfaces. The two Activity remote dispatch overrides have method-level RestrictedApi exceptions for AndroidX’s intermediate override.

## Verification after implementation

All 291 test executions passed, including 123 core, 81 TV debug, 81 TV release and 6 companion debug. The TV variants exercise the same cases. The additional PDF-only folder test initially failed in both variants and passed after focus was requested on layout frames. Release lint reported zero errors, 47 warnings and 3 hints.

The three APKs passed signature and ABI checks, and none includes the test activity. They use the project's debug signing key. Local sign-in checks used mocked responses. No TV was attached, so live playback, rendering on hardware, TalkBack and real account flows remain unverified.

## Initial priorities

| Priority | Finding and evidence | Change and acceptance check |
| --- | --- | --- |
| High | **A sync can overwrite unreadable remote history.** In library/WatchSyncer.kt lines 34–49 and 69–73, a decoding exception becomes an empty map. A TV with local entries can then replace the remote file with its own subset. This is a data-loss risk identified from code. | Distinguish absent, valid and unreadable files. On decode failure, preserve both copies, report a recoverable error and skip upload. Test malformed JSON with nonempty local history and assert zero writes. |
| High | **Search and Folders can disagree with Home.** ui/AppViewModel.kt lines 304–321 rebuild the catalog but update files and the folder tree only when file count or folder names change. Renames, moves and one-for-one replacements bypass that check. | Invalidate the tree and files on a real snapshot change, retaining the existing thumbnail-only fast path. Rename a file, move a folder and replace a file without changing counts. Check all three screens without restarting. |
| High | **A photo selection can open a different file.** ui/MeghApp.kt lines 219–229 drops non-downloadable items from the album and passes index -1 when the selected item is excluded. ui/PhotoActivity.kt lines 119–132 clamps it to zero. The album also accepts PDFs because it only excludes videos. | Build an image-only album, look up the selected ID and explain unavailable access if missing. Test a folder containing a PDF, an accessible photo and a restricted photo. The restricted selection must never show the first photo. |
| High | **Dedicated Play and Pause both toggle.** ui/PlayerActivity.kt lines 801–810 routes both commands to togglePause. A second Pause can resume playback. Audio and display startup callbacks at lines 489–513 can also start playback after input. | Set the desired playback state explicitly in both engines. Reserve toggle for Select and Play/Pause. Test repeated commands and Pause during each startup delay. |
| High | **Release UI tests cannot launch.** tv/build.gradle.kts line 139 includes ui-test-manifest only in debug. The merged debug unit-test manifest contains ComponentActivity. The release unit-test manifest lacks it. | Declare the host activity in the unit-test manifest for both variants, keeping it out of the shipping manifest. Rerun all 68 tests in both variants. |

## Make everyday TV tasks easier

1. **Give Search a reliable landing point.** ui/SearchScreen.kt lines 82–94 and 124–149 move focus immediately on submit, while results arrive after a 250 ms delay. Old matches or a premature empty message can appear. Track which query produced the results, show a pending state and move to the first current result only after layout. For zero matches, keep the field reachable with a Clear action. Test fast typing followed immediately by Enter and selecting a recent search.
2. **Restore the Home card menu.** ui/TitleCard.kt lines 87–94 supplies a file action through WithCardMenu. ui/browse/TitleRow.kt lines 51–72 ignores that action when title is null. Use LocalCardMenu for file tiles, preserve return focus and expose a short “Hold Select for options” hint on first use. Verify Menu and long Select on Your videos and Photos, including Show in folder and Back.
3. **Let people find PDFs.** library/LibraryRepository.kt lines 26 and 95–107 counts only video and photo rows. ui/MeghApp.kt lines 364–371 intercepts a PDF-only account before Folders or Search can open. In ui/FolderBrowserScreen.kt lines 96–131 a PDF-only leaf has no initial focus target. Use the supported file inventory for emptiness and focus Sort or the first PDF. Test a PDF-only account and a PDF-only subfolder.
4. **Protect against accidental removal.** ui/SettingsScreen.kt lines 248–266 gives Remove initial focus again on the confirmation screen. Focus Cancel, keep the email visible and explain that local history will be removed. Verify two quick Select presses leave the account linked.
5. **Make settings and filters easier to find.** The avatar in ui/browse/TopNavBar.kt lines 58–101 gives no visible settings cue. Show “Accounts and settings” when focused. In ui/browse/LibraryGridScreen.kt lines 48–50 and 90–96, place Clear filters next to the zero-results message so it remains visible even if the horizontal filter row overflows.
6. **Give shared TVs a search-history control.** settings/AppSettings.kt lines 113–118 saves eight searches. ui/MeghApp.kt lines 398–404 displays the shared list. Add Clear recent searches and an option to disable saving. Check account switching and removal.

## Accessibility and reliability

| Area | Evidence and recommendation |
| --- | --- |
| Spoken navigation | ui/browse/TopNavBar.kt lines 128–153 renders Search as an icon with a null description in ui/Components.kt line 131. Give the tab an accessible name and selected state. Label each title card independently of artwork, including watched or resume state. In ui/TitleCard.kt lines 116–142 a title painted into the backdrop may be its only name. |
| Player actions | ui/PlayerActivity.kt lines 1232–1258 draws buttons as rows, with selection handled by remote keys. Provide button roles, selected state and accessibility click actions using the same handlers. Verify a screen reader can invoke subtitles and audio and return to playback. |
| Sign-in | site/link.html lines 38–55 and 83–115 updates a plain paragraph and hides the form. Announce progress and errors through a live region, associate validation with the code field and restore focus after failure. A successful relay upload cannot confirm the TV exchanged the code. Say “Code sent. Check your TV to finish signing in.” Test expired codes and interrupted connections. |
| Sync feedback | library/WatchSyncer.kt lines 58–66 discards failure status. ui/SettingsScreen.kt lines 136–147 reads once per account list. Keep last success time and latest attempt separately. Refresh the visible status after each attempt. Test offline mode after a successful sync. |
| PDF responsiveness | ui/DocumentActivity.kt lines 85–121 and 139–156 buffers the whole file, uses one shared cache filename and renders pages on the UI thread. Stream into a unique temporary file, serialize rendering on a worker, discard superseded pages and handle rendering errors. Test rapid paging and closing during download. |
| Rollback instructions | docs/TV-BROWSE.md lines 3, 18 and 22 reference newBrowse and animateBrowse switches with no corresponding implementation in the current build. Verify the rollback artifact independently and update those instructions before relying on them. |

## Original verification before fixes

Executed locally with JDK 17. Core passed 122 of 122 tests, TV debug passed 68 of 68 on a forced rerun, and companion debug passed 6 of 6. TV release passed 47 of 68. All 21 failures had the same unresolved test activity error before UI assertions ran.

The remaining findings come from tracing source paths. No physical TV, screen reader, live Drive account or browser sign-in was exercised. Before shipping, run the acceptance checks above on a Fire TV remote at 720p and 1080p, then verify focus visibility, readable captions, overscan, large-library scrolling and repeated Back navigation on the target hardware.

# Megh Preview on Fire TV

Build with JDK 17 and the project's local sign-in and TMDB settings.

```powershell
.\gradlew.bat -PbrowseTestApp=true :core:test :tv:testDebugUnitTest :tv:assembleRelease
```

Use `tv/build/preview/outputs/apk/release/tv-armeabi-v7a-release.apk` for the first-generation Fire TV Stick 4K. Megh Preview installs alongside Megh and needs a separate sign-in. **The same Google account can access the same live Drive history in both apps.** Use test accounts for recovery and removal checks.

## Direct sign-in

Keep the phone or computer and the TV on the same trusted network. Scan the QR code on a phone or open [Megh Link](https://sh0013.github.io/megh/link) on a computer and enter the code shown on the TV. If the TV shows a local address instead, type it in full. Continue in the same browser tab. Confirm the address matches your TV, approve Google Drive access, then choose **Send to TV**. Allow local network access if prompted. The TV closes its temporary listener after sign-in, on exit, or after ten minutes. If guest Wi-Fi isolates devices, switch to the same private network and start again.

The page sends an encrypted one-time message by local HTTP navigation. Only the TV has the decryption key and PKCE verifier. No ntfy.sh connection is required in this flow. The existing eight-character code flow remains available for older builds. Run `node scripts/test-direct-link.mjs` to exercise the page without a Google account.

## Explore the library

1. Open a matched movie. Check the director, TMDB score and personal rating. For older matches, use **Lists & details → Refresh movie or series details**. Press Down to explore the cast, crew, facts, related films, extras and links. Available sections depend on the match and files. Scan the TMDB and Letterboxd codes on a phone. The two hand-selected production stories cover *Interstellar* and *RRR*. File audio and subtitle labels are filename hints.
2. Put a Letterboxd export named `ratings.csv` on a linked Drive. In **Settings → Import Letterboxd ratings**, select the source and export. Check the preview before importing. Only unique movie names with matching years in the current library qualify. Repeat after adding movies or changing ratings. One rating set applies across sources. Ratings influence discovery without changing resume points. Community ratings are available through the public film link. Live in-app averages require [Letterboxd API access](https://letterboxd.com/api-beta/access/).
3. Hold Select on a title to manage lists. Check Home after adding a favorite, creating a collection and saving a filtered grid. Finish a Watchlist film and a series, then add a new episode. Verify that only the series returns. With no fresh films left, check rediscovery. Correct a match and verify progress and list membership. Imported ratings stay with the film they describe.
4. Search by localized title, character, director and episode code. Check repeated collaborators, duplicate file names and folder paths. Pin a folder, change sorting and reopen it. Check Back and focus restoration using only the remote.

## Check sync with two TVs

Choose the same **Settings → Primary Drive** on both. Each source retains its own history. Each TV writes a combined backup and preferences in the primary Drive's private app data under `megh-library-v1.json`. Choosing another primary opens that account's profile. Keep device clocks accurate for concurrent edits.

Resume different files on each TV, disconnect one, edit lists and reconnect. Retry **Lists and combined progress backup** and check both histories. Simulate expired access on a secondary source. Verify that unavailable titles disappear and return with progress after reconnection. Removing a secondary account explicitly clears local source data and removes its backup progress and known exclusive list entries on sync. It leaves the source Drive's own cloud history intact.

## Check playback on hardware

Under Settings, verify the AV1 software decoder is available. Test AV1-only files first, then a movie with an HEVC or AVC alternative. Include 720p, 1080p and 4K, 8- and 10-bit, SDR and HDR, and 24–60 fps. Check startup, dropped frames, color, audio sync, subtitles, seeking, resume and sustained playback. A decoder error can trigger a compatible copy at the same timestamp. Slow playback alone may require choosing **Versions** manually.

Media3 prefers device decoding and can use libgav1 on ARM without a server. Software decoding does not guarantee smooth 4K or HDR output. To rebuild the bundled ARM libraries, see [build-av1.ps1](../scripts/build-av1.ps1) and [third-party notices](../THIRD_PARTY_NOTICES.md).

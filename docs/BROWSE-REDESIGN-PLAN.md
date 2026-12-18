# Megh TV: Netflix-style Movies and TV Shows redesign (revised plan)

## 1. Objective

Redesign the **Movies** and **TV Shows** tabs and their full-library grids, using the Netflix browsing references as a guide. Keep every existing Megh workflow, and keep the app smooth on Fire TV Stick hardware (the test device is a Fire TV Stick 4K, API 25).

Both tabs already use one component (`BrowseRowsScreen`) fed by `LibraryRows`. The grid uses `PosterGridScreen`, filtered through `LibraryQuery`. That means this is a presentation change only. The library, metadata, Drive access and playback code stay as they are.

## 2. Scope

| Component | Decision |
|---|---|
| Movies landing page | New design |
| TV Shows landing page | New design (after Movies is verified) |
| All films / All shows / See all grids | Restyled grid; behavior unchanged |
| Navigation on Movies and TV Shows | Top bar instead of the side drawer |
| Home, Search, Folders, Settings | Unchanged, side drawer kept |
| Title details, seasons, episodes, Person, Wrong match | Unchanged |
| Player, subtitles, accounts, Drive, watch history, matching | Unchanged |

**Known trade-off:** in this phase the menu sits at the top on two tabs and on the left on the other four. That's deliberate: it keeps the redesign contained. Whether to move every tab to a top bar is a separate later decision, made after Fire Stick testing.

## 3. Navigation

### 3.1 The tab decides which menu shows, the page doesn't

Detail, grid, person and wrong-match pages aren't separate screens. They're layers drawn over the current tab, inside `Shell` in `MeghApp.kt`. So the menu style must follow **the tab**, never the page on top:

- **Top-bar tabs (Movies, TV Shows):** no side drawer is composed and the 88 dp left padding is removed. Pages opened from these tabs (details, grid, person, wrong match, folder via "Show in folder") cover the full width. The drawer **does not** come back when a page opens, so nothing jumps 88 dp on open or Back.
- **Drawer tabs (Home, Search, Folders, Settings):** exactly as today.

### 3.2 Top bar

Items: **Search · Home · Movies · TV Shows · Folders · Settings**, plus the Megh logo on the left and the active account on the right. The account label shows the current view: a single account's email, or "All accounts" for the combined view.

- The focused item is a white pill with black text. The current tab is marked when not focused.
- Choosing a tab does what the drawer does today: it clears the page stack, switches tab and sends focus to the new tab's content (`tabEntry`).
- The top bar scrolls away with the content and returns when focus goes back up to it.

### 3.3 Focus and Back rules

| Where focus is | Key | Result |
|---|---|---|
| Landing page, any row | Back | Scroll to the top and focus the current tab in the top bar |
| Landing page, top bar | Back | Today's behavior with no page open (leaves the app) |
| Landing page, hero or top row | Up | Top bar |
| Any page on a top-bar tab | Back | Close the page and return focus to the card that opened it (existing `openedFrom` / `pendingFocus` logic) |
| Any page on a top-bar tab | Left at the page's left edge | Cancel (stay put). Today this goes to the drawer, which these tabs don't have |
| Side drawer (drawer tabs) | Right | Unchanged |

The existing `BackHandler(enabled = pages.isNotEmpty())` stays for pages. Add a second handler, enabled only on a top-bar tab with no page open and focus below the top bar, that does the "scroll to top and focus the top bar" step.

### 3.4 Covered layers stay composed

Lower layers **must stay in composition**: Back returns to the exact card because that card's `FocusRequester` still exists (see the comment at `MeghApp.kt:387`). To save work on the stick:

- Once the top page's 220 ms entrance animation has finished, stop **drawing** the covered layer (for example, skip its draw with a `graphicsLayer`/`drawWithContent` guard). Never remove it from composition and never cancel its state.
- Draw it again as soon as the cover starts to leave, so the exit animation shows the page underneath.

## 4. Movies / TV Shows landing page

### 4.1 Hero

- **Title choice:** the first title in the existing Recently Added row (`LibraryRows`, key `recent`) that has a backdrop. Store its key with `rememberSaveable` so it stays the same during the session.
- **If it disappears** (rematch, rescan, account removed): use the next Recently Added title with a backdrop, then any title with a backdrop. If none has one, show no hero and the page starts with the first row.
- **Content:** backdrop, then the title logo (`logoPath`) or the title as text, then year · genre · runtime (films) or season count (shows), then up to three lines of synopsis. Show only fields that exist.
- **Look:** rounded corners (about 14 px at 1080p), about 92% of screen width, height set so the first row's title and the top of its cards show beneath it. Use static gradients for readability. No blur and no animation.
- **Focus:** the hero is one focusable element and gets **initial focus** on the tab. Selecting it opens the existing title page (`openTitle`). Down goes to the first row.

### 4.2 Rows

Keep the existing `LibraryRows` rows and order: Continue watching, Recently added, Top rated, actor rows, genres, decades, Not watched yet. Each keeps its See all tile, watched tick and long-press menu (through the existing `LocalCardOpener` / `CardTarget`).

### 4.3 Card geometry

All sizes are fractions of the **screen width W**, taken from `BoxWithConstraints`, so 720p, 1080p and 4K output scale the same way. At 1080p (960 × 540 dp):

| Element | Size | At 1080p |
|---|---|---|
| Row start margin | existing `RowStart` (48 dp) | ≈ 5% W |
| Expanded card | 0.40 W wide, 16:9 | 384 × 216 dp |
| Neighbor poster | **same height as the expanded card**, 2:3 | 144 × 216 dp (≈ 0.15 W) |
| Gap between cards | 12 dp | ≈ 1.25% W |
| Card corner radius | 7 dp | ≈ 14 px |
| Focus outline | 2 dp white | ≈ 4 px |
| Metadata block under the expanded card | fixed 2 lines (≈ 48 dp) | |

**What fits:** margin + expanded card + three posters with gaps ≈ 97% of W, so one expanded card and three full posters show, with a fourth just peeking at the edge.

**Fixed row height:** each row is always heading + 216 dp card + 48 dp metadata block, whether or not it holds focus. Focus changes never change a row's height, so the vertical list never re-flows. About one and a half rows show below the hero area at a time, as on Netflix's TV app.

### 4.4 What expands

- Only the row that holds focus has an expanded card. Every other row shows posters only.
- When focus enters a row, the card focus lands on expands (restoring the last focused card in that row).
- The metadata block shows year · genre · runtime or season count, plus progress for Continue watching. When the row loses focus the block stays empty, but its space is kept.

### 4.5 Expand animation (main performance risk)

- Animate width for **at most two items**: the one gaining focus and the one losing it. Use `animateDpAsState`, 180 ms, ease-out.
- **Fast navigation:** if a new horizontal press comes within 150 ms of the last one (key repeat or quick tapping), snap the widths instead of animating. Animate only the press that settles.
- Keep the row's scroll pinned with the existing `CardRow` bring-into-view setting, so the focused card's left edge stays at the row margin while widths change.
- **Prototype gate (do this first):** build one row with fake titles, run it on the stick and measure frame times (see §7). If it misses the targets, fall back to a **fixed-width** design: no width animation, and the focused slot swaps instantly from poster to artwork. The rest of the plan doesn't change.

### 4.6 Artwork in the expanded card

The expanded card needs the backdrop, which rows don't load today.

- If the backdrop is already in Coil's memory or disk cache, show it immediately.
- If not, show a dark surface with the poster at its left and the title, then load the backdrop **only once focus has stayed on the card for 250 ms**. Cancel the request if focus moves on first.
- Decode at the card's pixel size (`size(widthPx, heightPx)` on the request), not the full TMDb image.
- Titles with no backdrop (unmatched or personal videos) keep the poster-plus-title layout for good.
- Use the existing `ImageLoader` from `vm.images`. Don't add another image cache.

### 4.7 Progress on Continue watching (new)

Rows show no progress bar today, only the watched tick. Add a thin progress bar to Continue watching cards, using `WatchEntry.positionMs / durationMs`. Show it only when `durationMs > 0`.

### 4.8 Controls on the landing page

The current filter bar on the landing page becomes two compact pills under the hero: **All films / All shows** and **Filters**.

- **All** opens the grid with `LibraryFilter(sort = TITLE)`, as the current button does.
- **Filters** opens the same grid with focus on its first filter dropdown.

This avoids designing a new combined filter panel. The full filter bar lives on the grid, unchanged in behavior.

## 5. Full-library grid

Restyle only, with the same behavior:

- Rounded 2:3 posters (7 dp radius) and a 2 dp white focus outline. No preview area.
- About **six posters across**. Most of that comes from removing the 88 dp drawer padding; set the cell width from W so it stays about six at every resolution.
- Keep `FilterBar` behavior exactly: Genres, Languages (when there's more than one), Year, Sort, Watched or not, actor chip, Clear, and the counts in each list. Only restyle the buttons as pills.
- A filter change still replaces the grid page rather than stacking a new one (`onFilter` in `MeghApp.kt`), so Back still returns to the rows.
- Watched tick, long-press menu, lazy loading and focus return all work as today.

## 6. Implementation

### 6.1 New, separate components

Shared components must keep their current look everywhere else. Don't restyle `TitlePoster`, `GridPage` (also used by the person page in `SearchScreen.kt`), `CardRow`, `FilterBar` or `MeghButton` in place. Add:

| New file | Contents |
|---|---|
| `ui/browse/TopNavBar.kt` | Top bar and account label |
| `ui/browse/BrowseHero.kt` | Hero, title choice and fallback |
| `ui/browse/ExpandingRow.kt` | Fixed-height row, expanding card, metadata block, progress |
| `ui/browse/BrowseLandingScreen.kt` | Hero + controls + rows, Back handling |
| `ui/browse/LibraryGridScreen.kt` | Restyled grid around the existing `LibraryQuery.apply` and filter logic |

### 6.2 Changes to existing files

- **`MeghApp.kt`:** choose top bar or drawer by tab (§3.1). Drop the 88 dp padding on top-bar tabs. Set each page's Left-exit rule by tab (§3.3). Add the landing-page Back handler. Skip drawing covered layers (§3.4). Choose the new or old screens through the build switch.
- **`BrowseRowsScreen.kt` / `TitleScreens.kt`:** unchanged; they stay as the old implementation behind the switch.

### 6.3 Build switch

Add `buildConfigField("boolean", "NEW_BROWSE", "true")` in `tv/build.gradle.kts`. With `false`, the app is exactly today's build: drawer everywhere, `BrowseRowsScreen`, `PosterGridScreen`. Remove the switch and the old code only after the redesign has been in daily use for a while.

### 6.4 What doesn't change

No changes to public APIs, authentication, storage formats, the watch-history schema, account selection, file IDs, streaming URLs or playback engines. Callbacks keep passing the original `Title` and `DriveFile` objects (`openTitle`, `openFile`, `play`), which keeps account ownership, alternate versions and cross-drive files working.

### 6.5 Performance rules

- Reuse the existing Coil loader and cache, and decode images at display size.
- Keep lazy rows, columns and grids, and keep the existing cache-window settings.
- Animate only the focused row (§4.5). Load backdrops only after focus settles (§4.6).
- Don't draw covered layers (§3.4).
- Not included: trailers, video previews, animated backgrounds, blur, recommendation services, continuous animation.
- Use only Megh's own artwork, fonts and branding. No Netflix screenshots, fonts or sample content in the app.

## 7. Build, install and testing

### 7.1 Build environment

- `local.properties` points `sdk.dir` at `C:\Users\msree\AppData\Local\Android\Sdk`, which **doesn't exist**. Install Android SDK platform 36 and build-tools there, or update `sdk.dir`. Keep the other keys in `local.properties` (web client ID, signing).
- Run Gradle on **JDK 17**: `JAVA_HOME=%USERPROFILE%\.jdks\jdk-17.0.20.1+1`. The system JDK 25 is too new for this Gradle version.
- Run the existing unit tests (`core` and `tv`) before and after the change.

### 7.2 Backup

Before the first edit: `git init`, then commit the untouched source as the baseline. Also keep a copy of the currently installed release APK for rollback.

### 7.3 Test APK and install

- The app ID is `dev.megh.cinema` and there's no ID suffix. A debug-signed build **cannot** install over the release-signed one without uninstalling it first, and uninstalling wipes the linked accounts and watch history.
- So build the test APK with the **release signing config**, raise `versionCode`, and install with `scripts/tv-install.ps1 -Device 10.0.0.202`. It refuses while something is playing.
- **Rollback:** reinstall the saved APK as a downgrade (`adb install -r -d`). That's safe because storage formats are unchanged.
- Before any scripted key presses, check which app has focus on the TV, and send presses in short batches with a screenshot between them.

### 7.4 Performance measurement

Use the same library on the baseline build (`NEW_BROWSE=false`) and the new build. Do a cold start, then a scripted D-pad sweep (Right ×20, Down, Left ×20, repeated across five rows), at normal and fast speed.

| Metric | Tool | Target |
|---|---|---|
| Janky frames during the sweep | `adb shell dumpsys gfxinfo dev.megh.cinema` (reset before each run) | No more than baseline + 5 percentage points |
| 90th percentile frame time | same | ≤ 32 ms |
| Memory after the sweep | `adb shell dumpsys meminfo dev.megh.cinema` (total PSS) | ≤ baseline + 15% |
| Memory growth | PSS after 5 min of continuous navigation vs after 1 min | < 5% |
| Time to first usable landing page | from launch to hero shown, cold | ≤ baseline + 10% |
| Focus loss / crashes | logcat, manual | none |

Check the layout at 720p and 1080p, plus the 4K output setting.

### 7.5 Functional checklist (manual, pass/fail)

- Single account and the combined "All accounts" view.
- Movies and episodes on different drives. A film with several copies: choosing a copy and resuming.
- Opening a file from Folders and "Show in folder" from a long-press menu.
- Season picker, previous and next episode in the player.
- Long-press: mark watched/unwatched, remove from Continue watching, Wrong match (focus must recover when the card disappears afterwards).
- Every filter and sort option, the counts in each list, the actor chip and Clear.
- Missing artwork, titles with no backdrop, unmatched titles, an empty library, a connection failure (notice bar).
- Back from details, grid and person pages returns to the exact card and scroll position.
- The Back rules in §3.3, and that the drawer never shows on Movies/TV Shows pages.
- Home, Search, Folders and Settings behave exactly as before.

## 8. Rollout order

1. Baseline commit, saved APK, working SDK/JDK build of the unchanged app.
2. Build switch and tab-based menu choice (§3), with the old screens still in place. Run the checklist.
3. Prototype the expanding row on the stick (§4.5 gate). Choose the animated or fixed-width design.
4. Movies landing page. Measure (§7.4) and run the checklist.
5. TV Shows landing page, reusing the verified components.
6. Restyled grid for both.
7. Release-signed test APK on the stick for daily use. Remove the old code only after that.

## 9. Acceptance criteria

1. Every item in §7.5 passes on the stick.
2. Every target in §7.4 is met against the baseline build.
3. The layout matches §4.3 at 720p and 1080p, with nothing clipped by overscan at the 48 dp margin.
4. The look follows the Netflix references (black background, rounded hero, expanding cards, white focus pills) using only Megh's own assets and fonts. Where the look and the performance targets conflict, the performance targets win.
5. With `NEW_BROWSE=false`, the build behaves exactly like the current one.

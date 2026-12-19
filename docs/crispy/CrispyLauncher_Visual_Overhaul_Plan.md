# CrispyLauncher visual upgrade

Review baseline fc536fa8 · Android TV · onn 4K Pro · planning only

Start with **Games → SNES library → Game details**. This path exposes the largest gaps in one pass. Keep the centered carousel, text row selector, focus outline and dot. Judge the design with the same selected game throughout before expanding to other screens.

Use [the local gallery](index.html) for goal IDs and [implementation notes](UI_UX_Implementation_Notes.md) for interaction rules. In the full workspace open `UI upgrade review/comparison.html` for paired evidence. Current numbers diverge after 06. Differences in content, keyboard state and settings limit direct pixel comparisons.

## Review TV and artwork policy

Leave frosted glass On, surface opacity 65%, backdrop blur High and brightness 25% on the review TV. Automatic artwork lookup runs on the launcher. No manual downloads or generated production art. Use [Libretro SNES thumbnails](https://github.com/libretro-thumbnails/Nintendo_-_Super_Nintendo_Entertainment_System) for gameplay fallback only. Never use game boxes. Match publisher banners or landscape posters first and prioritize clean fit over source resolution. Preserve local overrides. Treat catalog misses as unknown, especially ROM hacks.

V2 starts with an offline catalog of North American releases in SnesMetadata.java. Check dates against the [regional release list](https://en.wikipedia.org/wiki/List_of_Super_Nintendo_Entertainment_System_games). Only use known filename suffixes for metadata matching. Separate promotional panoramas and wider metadata coverage remain follow-up work.

## Work in order

### V0 · Reproduce the baseline

Current 11 shows glass Off, blur Off and brightness 100%. SettingsPrefsStore already specifies High blur and 25% brightness by default. Record the build, resolution, selected IDs, art source and saved preferences. Repeat 02, 06 and 08 with glass On, opacity 65%, High blur and 25% brightness. Keep the original V0 captures as historical evidence. Leave the review TV on the recommended profile after testing. Never reset other users. Compare the two sets before attributing sharp backgrounds to blur code. Record which gaps remain.

### V1 · Establish the reference path

1. **Major · legibility.** Busy scenery distracts from the focused title. In media/BackdropBlurRenderer.java:46 the entire bitmap scales to 160×90, distorting non-wide inputs even with blur enabled. Draw a centered source rectangle of the destination aspect into an owned bitmap, then use the existing cached three-pass blur. Keep cards sharp. Add a lower gradient if needed. Preserve Off and test portrait, 4:3, square and wide inputs with a circle test image. Reject stale callbacks during fast scrolling.
2. **Major · recognition.** Compare with existing gameplay art first. Use authentic, permitted landscape art for the separate hero when available. Generated concepts stay outside the APK and production caches. Check that the same game is recognizable on the rail and Details, with no readable HUD behind text at High. Repeat with missing art and offline storage.
3. **Moderate · consistency.** In home/TaperedCarouselView.java:378–441 compare scaled labels and icon bounds against 01, 02 and 17. At 1920×1080 start with hero center near 32% of height, selector near 62% and card center near 80%. These are approximate visual anchors. Compare normalized overlays, tune Inter sizes and icon padding together and keep the focus ring inside safe bounds. Verify long titles and lists of 1, 2 and 5+ items.

Pass when the three captures read clearly from the couch, the selected item stays centered and Back returns to the same game. Save these as regression references.

### V2 · Resolve art and metadata once

Extend GameArtFetcher, ImageArtCache and ArtPreloader. Resolve card and hero independently by stable game ID, role, source revision and crop. Prioritize authentic publisher or game assets, promotional landscapes and well-fitting posters with appropriate rights. Never populate the catalog with generated stand-ins. Prefer permitted local sidecars (proposed stem.png and stem_hero.png), then licensed wide art, then existing Libretro assets. Reject box art, portrait posters and extreme panoramas. Use a dark vignette behind the UI to preserve white text contrast. Fall back to dark tonal color and text. For Watch Next, inspect actual thumbnail and poster dimensions and keep progress separate. Bound memory, disk and worker queues, prioritize visible items and retry temporary misses after expiry.

**Moderate · recognition.** games/ConsoleLibraryActivity.java:365 and games/GameDetailsActivity.java:74 expose filenames. Share a formatter for normalized title, console, year, genre, synopsis and real play history. Cache by platform and game identity. Omit unknown fields and separators. Test hacks, duplicate titles, missing USB and a cold offline restart. Evaluate SteamGridDB, IGDB or TMDB only after checking rights, matching accuracy, credentials and quotas. No provider is required for V1.

### V3 · Automatic discovery across consoles

On cold launch and every successful scan, resolve new titles by platform and filename, retain curated matches and cache results for offline use. Skip uncertain variants. Use the same poster fit, brightness, vignette and no-box-art rules on every console. Test a fresh scan, a relaunch and an unmatched title. In the console library keep A–Z in fixed slots, dim unavailable letters and skip them during navigation.

#### Catalog and artwork sources

- Index the public [LaunchBox export](https://gamesdb.launchbox-app.com/Metadata.zip) with `python tools/build_game_index.py PATH_TO_METADATA_ZIP` from the repo when updating the packaged catalog. The TV matches new scans against the included platform indexes. Only artwork references, titles, years, genres and developer names are bundled. The index is a snapshot, not a live search of new submissions.
- [OpenVGDB v29](https://github.com/OpenVGDB/OpenVGDB/releases/tag/v29.0) provides additional release data and descriptions after a one-time download. Keep the digest and unpacked length paired with the version in GameCatalog. Dreamcast uses LaunchBox. Prefer curated SNES descriptions for known titles.
- Prefer local landscape overrides and matched publisher art. Allow community Fanart - Background images from LaunchBox, then gameplay. Exclude packaging. Fan art can have unknown provenance. Do not generate catalog filler. Keep the original dark-mode fit and brightness checks.
- Optional providers for later evaluation include [IGDB](https://api-docs.igdb.com/) and [SteamGridDB](https://www.steamgriddb.com/api/v2). They require authentication. Keep credentials out of the APK and repository.
- For each release, compare representative captures on the onn and verify the artwork sources and redistribution permissions before publishing.

### V3 follow-up · Alignment, pills and type

Compare 1920×1080 captures with the corresponding goal at identical scale. Begin with goals 02, 06 and 09. Apply the resulting tokens to the other screens only after reviewing these three.

| Element | Measure against the goal | Verification |
|---|---|---|
| Layout | Safe margins, header baseline, hero center, subtitle gap, row selector, card rail, dot, and Details column widths | Overlay both frames at 50% opacity. Record x/y offsets before and after. Aim for anchors within 1% of each screen dimension. |
| Pills | Height, horizontal padding, radius, icon alignment, border width, fill color and opacity | Capture selected, focused, inactive and disabled states. Keep a single white focus outline. |
| Text | Inter Regular/Bold, rendered cap height, font size, baseline spacing, text color and opacity | Compare title, subtitle, card label, menu, action and A–Z samples on bright and dark artwork. Check long titles for clipping. |
| Sidebar | Fixed right inset and equal vertical pitch for A–Z | Test sparse, full, filtered and empty lists. Dim missing letters without shifting their neighbors. |

Use paired screenshots and a remote viewing-distance check to approve changes. Preserve dark-mode contrast over literal color sampling when the source artwork differs.

### Subsequent screen pass

Finish goals 01–06 and 09 first, then overlays 10, 12, 13 and preview 16, then settings 07 and 11, Search 08 and import 14–15. **Major · visibility** for Search since the IME obscures matches in current 13. Start with CrispySearchActivity.java:227 and test keyboard insets and D-pad movement with results visible. Use the checklist below for each pass.

| Goal | Current | Evidence and acceptance check |
|---|---|---|
| 01 · Apps | 01 | The centered card and dot already work. Small marks and a gray hero weaken recognition. Enlarge the white marks against goal 17 and darken the lower rail. |
| 02 · Games | 02 | Mario scenery competes with the console name. Use a dark console backdrop, unify controller stroke width and keep scan actions reachable. |
| 03 · Continue Watching | 03 | The single duration gives less context than the goal. Use available episode or movie fields, landscape crops and verified progress only. |
| 04 · Continue Playing | 04 | Gameplay HUDs and saturated scenery obscure titles. Use clean card art, a separate soft backdrop and real last-played text. |
| 05 · Favorites | 05 | Two apps leave a nearly black screen. Test a mixed five-item list and an app without art. Supply a subtle fallback and keep short lists honest. |
| 06 · Library | 06 | The filename and busy scene bury the game identity. Replace filenames with metadata, add a passive favorite star, enlarge A–Z and retain scan access. |
| 07 · Appearance | 11 | The flat panes and small values obscure hierarchy. Increase heading and value contrast, retain glass controls and group only implemented settings. |
| 08 · Search | 13 | The system keyboard covers results in the capture. Reserve visible results above the IME or use a left keypad and right results. Add thumbnails and test a populated query. |
| 09 · Game details | 08 | The same scene repeats behind the art. Separate the sharp left image from the softened background. Add a readable synopsis and equal-width available actions. |
| 10 · Game menu | 07 | The text-only header and heavy dimming hide game context. Add a thumbnail and platform, lighten the scrim and preserve the invoking screen. |
| 11 · Home rows | 12 | Small arrow and visibility controls are hard to scan. Add row icons, clear toggles and a single focused control. Verify reorder, hide and reset after restart. |
| 12 · App menu | 09 | The menu structure is close. Increase mark and action size, align icon gutters and retain the visible Apps rail behind the menu. |
| 13 · Wi-Fi | 10 | The compact panel compresses status. Separate network, signal and internet state when known. Keep Network settings reachable when offline. |
| 14 · Empty library | — | Capture an empty folder and verify Add game folder is focused. Distinguish missing storage from a genuinely empty library. |
| 15 · Import | — | Capture scanning with unknown and known totals. Verify cancellation, background operation and accurate completion counts. |
| 16 · Backdrop preview | — | Capture live adjustment over Home. Verify blur and brightness update, persist as specified and restore focus on exit. |
| 17 · Icon reference | — | Compare actual Apps and Games crops at equal scale. Match optical weight and padding. The legacy emulator glyph is historical only. |

### V4 · Remote and release checks

Test each implementation phase on the onn with the physical remote. Record build, settings, capture pair, pass/fail and remaining differences for each row. Check matte and glass at 0%, 65% and 100% opacity, bright and dark art, one focus target, trapped modal focus and exact Back restoration. Test standalone launches and return per console. Show Resume only with verified usable state for that emulator and game. Check missing emulator handling. Compare dropped frames and memory against V0 during ten seconds of held Left/Right with cold and warm caches. Investigate regressions before rollout.

  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
  $env:ANDROID_HOME = 'C:\Users\matts\AppData\Local\Android\Sdk'
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  cd F:\CrispyLauncher\repo\launcher
  .\gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease
  ```

Keep publishing and changing default Home separate and explicitly authorized.

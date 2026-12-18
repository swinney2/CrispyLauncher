# CrispyLauncher — UI/UX implementation references

**Status:** 17 existing PNG references. Put this document in the CrispyLauncher project root, next to the images folder. It uses relative image paths and works offline; click a screenshot to view it at full size. The updated frosted-glass instructions take precedence over the original matte screenshots.

## Global rules

- One bottom carousel only on Home, with five visible cards and a centered focused item; the row switcher is text-only and sits immediately above it.
- 1920×1080 is the intended reference canvas. Scale responsively, account for TV safe areas, and keep text legible at viewing distance. Retain Inter Regular and Bold; avoid decorative badges, ads and official colored app banners.
- Near-black base, toggleable frosted-glass surfaces (default On), matte charcoal fallback (Off), rounded corners, thin white outlines, and a deeply blurred/darkened backdrop sourced from the selected item. Do not bake mockup imagery into the UI.
- Only one focus target is active at any moment. True focus is not the same as selected row/filter state. Modal windows trap focus and restore it on dismissal; remote Back must be predictable. No mouse/touch dependency on TV.
- Treat sample titles, counts, timings, networks and artwork as placeholders. Gate platform integration on actual supported hooks, account permissions and device capabilities. Never imply working voice search, deep linking, or emulator resume until verified.
- Use stable item IDs and type-specific metadata, image caches and fallbacks. Use real episode/movie artwork where available and appropriate licensed game artwork; the generated imagery is composition reference only.
- On phone/tablet adapt panes to available width, use touch/native keyboard, and retain the same hierarchy. Android TV remains the primary experience.


## Frosted glass theme — updated implementation requirements

**Theme precedence.** The screenshots establish layout, spacing, hierarchy, content and navigation. The new frosted-glass visual system overrides their matte surface treatment. Do not copy the screenshot backgrounds into the actual app.

**Default and toggle.** Settings > Appearance: Frosted glass (On by default). Off restores the original opaque near-black/matte charcoal surfaces. Make this preference global and persistent, including app and console tiles, settings panes, dialog windows, context menus, popovers, status buttons, search controls and action buttons.

**Surface opacity.** Add a separate Surface opacity slider (0–100%, recommended default 65%, 5% D-pad steps). 0% is the lightest/most transparent tint and 100% is fully opaque charcoal. The slider affects surface tint only; text, icons, focus indicators and media artwork remain opaque. Disable the slider while glass is Off but remember its previous value. Preserve the independent backdrop brightness and backdrop blur settings.

**Glass effect.** Use a subtle blurred sample of the background behind each surface, a charcoal tint and restrained rounded corners. Keep the glass dark and neutral. No colored outline, strong glow, fake lens distortion, excessive gradients or distracting reflections. Blur the background behind surfaces, never the contents themselves. Use the same material tokens across the whole app.

**Artwork and contrast.** Episode/movie and individual game artwork remains clear. Apply surface glass only to its frame, controls and title/progress overlays where needed. Provide local text scrims or adaptive contrast protection at low opacity rather than fading text or increasing the selected card opacity arbitrarily. Maintain clear selection and readable type at TV viewing distance.

**Focus and navigation.** The crisp thin white D-pad focus outline remains fully opaque above the glass, with a tiny dot for the centered home item. Never confuse current selection with active focus. For sliders, left/right changes value, up/down moves between controls, and Back exits the pane. Preview adjustments live and persist them without a separate Save button.

**Rendering and fallbacks.** Avoid expensive per-card live blur passes: prefer a cached downsampled blurred backdrop, shared compositing and inexpensive tint layers where supported. Validate on low-powered Android TV hardware. If blur is unsupported or too costly, use a translucent charcoal material with adequate contrast, falling back to opaque charcoal if necessary. Do not promise an unsupported native effect.

**Adaptive layouts.** Android TV and D-pad remain primary. The same material controls may use touch sliders and native keyboard on phones/tablets; preserve focus semantics on TV and respect reduced-motion preferences.

**Suggested starting defaults.** Frosted glass On; surface opacity 65%; backdrop On; backdrop blur High; brightness 25%. These are recommended starting values, not hard-coded limits. Tune against real TV hardware and artwork.

## Reference gallery

The local filenames match the downloaded project images. Library links are supplemental references only.

### 01 — Home — Apps

[Nuvio Apps Row Launcher.png](https://chatgpt.com/library?file_id=libfile_fde3_f-f3acba43ee8481919cc9dd9c885394fd_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Nuvio focused with a quiet subtitle, one tapered carousel, and subtle top status actions.

**Implementation:** Use one shared home layout for every row. Keep focused item at center, animate neighboring scales; left/right changes item, up transfers focus to row switcher. Press OK to launch. App icons use corrected white vector artwork; do not use official colored banners. Backdrop follows current show when reliable metadata is available.

### 02 — Home — Games

[Super Nintendo Games Launcher.png](https://chatgpt.com/library?file_id=libfile_fde3_f-035399510340819180a82e4dd2ebb267_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Console categories in the same single-row dock, using controller silhouettes on charcoal tiles.

**Implementation:** Selecting a console opens its library; center item shows count, favourites, last played. Use shared focus/scale behavior, not a separate grid. Console cards must remain monochrome and use the definitive icon sheet.

### 03 — Home — Continue Watching

[Premium cinematic TV launcher mockup.png](https://chatgpt.com/library?file_id=libfile_fde3_f-0528b931ca8c8191aa6a5c8c2f67466d_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Episode and movie landscape thumbnails replace generic symbols; progress bars show where playback stopped.

**Implementation:** Use episode-specific images for TV and landscape art for movies. Prefer provider-supplied artwork and verified playback data; use title fallback without a fake progress bar. Resume through supported deep link or launch source app. Never scrape private app data or invent progress.

### 04 — Home — Continue Playing

[Retro game launcher with Super Metroid.png](https://chatgpt.com/library?file_id=libfile_fde3_f-e76e9e3faf20819190edf46cd32d287e_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Recently played games show landscape game artwork and last-played metadata.

**Implementation:** Maintain actual launch history. Resume only where emulator integration exposes a valid save state; otherwise launch normally. Do not use video progress bars for games. Cache artwork keyed by game and platform.

### 05 — Home — Favourites

[A Link to the Past Favorites Screen.png](https://chatgpt.com/library?file_id=libfile_fde3_f-6c84a6086f4081918ec72cc8f2cb22ef_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Mixed media, apps and games share the same carousel.

**Implementation:** Persist favourites using stable typed IDs. App cards remain monochrome, media and game cards use available art. The primary action depends on item type. Do not mix in promoted or recommended content.

### 06 — Super Nintendo library

[Super Nintendo library selection screen.png](https://chatgpt.com/library?file_id=libfile_fde3_f-cafdcaf48a288191b81292f288ed4e36_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Dedicated platform header, filter tabs, one game carousel and vertical A–Z index.

**Implementation:** Build a separate library route. Alphabet index reflects actual sorted selection; moving focus to it supports jumps, with left returning to carousel. Hide letters with no matching title or mark unavailable. Filters and search preserve selection where possible. Use full game titles and ellipsize safely.

### 07 — Settings — Appearance

[Minimal Android TV Appearance Settings.png](https://chatgpt.com/library?file_id=libfile_fde3_f-3178bd8c27cc8191addf4f72b7a70980_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Two-pane settings layout with section navigation and aligned values.

**Implementation:** Include Frosted glass and Surface opacity controls described above. Left pane selects a section; right pane presents settings with distinct focus and selection. Use a single focus ring and predictable Back behavior. Persist changes, expose theme/backdrop controls, and keep defaults dark.

### 08 — Universal Search

[Metroid Search Results on Android TV.png](https://chatgpt.com/library?file_id=libfile_fde3_f-6ef19cce207c8191b01c622df741352c_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Two-pane TV text entry and searchable list of matching content.

**Implementation:** Use compatible Android TV input/voice hooks where available; the mockup keyboard is a visual concept, not a requirement to replace the IME. Hide or disable voice when unsupported. Results should be grouped or typed, updated as text changes, and never claim unavailable provider indexing. Phone/tablet layout may stack panes and use native touch keyboard.

### 09 — Game details

[Super Metroid game details screen.png](https://chatgpt.com/library?file_id=libfile_fde3_f-2448922639588191b907d2713a2aa511_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Game artwork, metadata and three actionable controls.

**Implementation:** Only display Resume if an accessible valid save state is known. Start game must not silently overwrite state. Favourite status needs one canonical toggle, not two different independently actionable stars. Back returns to the previous selection.

### 10 — Game context menu

[Super Metroid menu over single-row launcher.png](https://chatgpt.com/library?file_id=libfile_fde3_f-fc2c916b04b88191a507efccd3224e72_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Long-press menu over the existing single-row launcher.

**Implementation:** Long press OK opens a modal with Resume, Start game, View details, favourite and emulator choice. Transfer focus to overlay and restore original item after Back. Retain original carousel geometry; do not copy the image's incidental row-switcher pill or same-sized background cards.

### 11 — Settings — Home row order

[Home Screen Row Order Settings.png](https://chatgpt.com/library?file_id=libfile_fde3_f-0b00ff4c38c08191b5924c11c6a2a4e0_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Enable, disable and reorder exactly five home rows.

**Implementation:** Persist order and visibility. Use an explicit reorder mode or focused up/down actions; avoid ambiguous D-pad movement between rows versus reorder. Disable move-up at first position and move-down at last. Ensure at least one row remains visible; hidden rows are reversible.

### 12 — App context menu

[Nuvio Android TV Context Menu.png](https://chatgpt.com/library?file_id=libfile_fde3_f-2306bc011d848191b2f94aaf14fd02f5_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** App-specific actions focused within a compact centered panel.

**Implementation:** Open app, favourite, reorder, hide and app info. Hide is a launcher preference, not uninstall. App info should hand off to appropriate system screen if supported. Restore focus on dismissal. Use corrected Nuvio and RetroArch glyphs, not approximations shown here.

### 13 — Wi-Fi quick panel

[Nuvio TV launcher Wi-Fi quick panel.png](https://chatgpt.com/library?file_id=libfile_fde3_f-12643f1cc68c8191b2c34267bc50f567_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Anchored status popover with connection information and network settings action.

**Implementation:** Show trustworthy connection and availability data only. Hand off configuration to Android TV system settings via a supported route; account for devices that restrict SSID access or require permissions. No fake list or controls. Back closes popover and returns focus to Wi-Fi button.

### 14 — Empty game library

[Empty Super Nintendo Game Library.png](https://chatgpt.com/library?file_id=libfile_fde3_f-97cf1e9de1f8819191513a68c5367787_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Purposeful empty state with one clear Add game folder action.

**Implementation:** Keep library header but disable or omit inactive search and empty alphabet index. Request authorized folder access through supported Android storage selection; never assume unrestricted filesystem access. Return a recoverable error if storage access is denied.

### 15 — Game import & scanning

[Game import scanner with focused background button.png](https://chatgpt.com/library?file_id=libfile_fde3_f-3a9631abb00481918b12a73fa53c8d79_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Progress, matched/review/skipped counts, and only one focused action.

**Implementation:** Display actual scan counts and truthful determinate progress when total size is known; otherwise use indeterminate progress. Queue uncertain matches for review, don't auto-assign. Cancel preserves already committed work safely; background scan only if the implementation supports lifecycle and persistence. Revised image has one focus outline.

### 16 — Backdrop customization

[Backdrop customization live preview.png (corrected reference in Library)](https://chatgpt.com/library?file_id=libfile_fde3_f-63ba86f8b0948191868f12b66216c963_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Live backdrop blur/brightness controls over original home dock. The downloaded backdrop preview is the earlier visual. Use the corrected reference linked from Library when available: remove the extra SNES focus border and use the PlayStation controller silhouette, not the PS logo. The revised theme rules also supersede the opaque panel.

**Implementation:** Include a Surface opacity slider separately from backdrop blur and brightness, and a Frosted glass toggle. Adjust with left/right inside slider; up/down selects settings. Keep preview live and cheaply rendered; restrict focus to overlay and restore carousel focus on closing. Persist settings. No secondary white focus ring; the corrected controller icon sheet remains canonical.

### 17 — Definitive icon sheet

[Nuvio and RetroArch icon refinements.png](https://chatgpt.com/library?file_id=libfile_fde3_f-c090d1565ba4819193955270ab6bd270_725b7caf59648191af5f586569b4d2d0&account_id=personal)

**Visual:** Thin/light white vector-style icon silhouettes; Nuvio and RetroArch corrected.

**Implementation:** Use this as the definitive silhouette/stroke-weight reference, not a raster sprite sheet. Create individual vector assets, consistent optical size and stroke; Nuvio triangular loop and RetroArch angular alien silhouette replace all outdated forms. Icons remain white; artwork may be colored only in individual media/game tiles or atmospheric backdrops.


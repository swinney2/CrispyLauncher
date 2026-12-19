# CrispyLauncher — UI/UX implementation references

**Status:** 17 existing PNG references. Put this document in the CrispyLauncher project root, next to the images folder. It uses relative image paths and works offline; click a screenshot to view it at full size. The updated frosted-glass instructions take precedence over the original matte screenshots.

## Current review

[Visual upgrade plan](CrispyLauncher_Visual_Overhaul_Plan.md) maps captures to goal IDs. Compare Games, Library and Details under matched preferences before changing defaults. Use separate sharp card art and aspect-preserving blurred backgrounds. Keep results visible while typing and test every overlay with Back. Use American English in shipped labels, including Favorites.

Use individual emulators per console. SNES uses Snes9x EX+, GBA uses GBA.emu, GB and GBC use GBC.emu, NES uses NES.emu, N64 uses M64Plus FZ and PSX uses DuckStation where installed. The existing LemuroidLauncher class tries standalone emulators first and retains an optional Lemuroid fallback. Verify installed handlers on the TV. Legacy emulator imagery does not define required apps.

## SNES library preferences

Keep the review TV on frosted glass On, 65% surface opacity, High blur and 25% brightness. In the SNES library, Hide hacks excludes identified Super Mario World hacks from All, Favorites, Recent and the A–Z index. Show hacks reverses the filter. Preserve the selection by game ID when possible. Keep scans, files, favorite flags and play history untouched. Unknown titles remain visible unless identified as hacks.

## All console libraries

Keep # and A–Z in fixed slots below the header, including in Recent and empty views. Unavailable entries are dim and skipped by the D-pad. Brighten the active letter without moving other letters. Preserve the selected item after metadata arrives. Use year, genre and synopsis only when matched. Accept landscape community fan art after the same fit and dark-mode checks as publisher art. Do not include packaging.

## Global rules

- One bottom carousel only on Home, with five visible cards and a centered focused item; the row switcher is text-only and sits immediately above it.
- 1920×1080 is the intended reference canvas. Scale responsively, account for TV safe areas, and keep text legible at viewing distance. Retain Inter Regular and Bold; avoid decorative badges, ads and official colored app banners.
- Near-black base, toggleable frosted-glass surfaces (default On), matte charcoal fallback (Off), rounded corners, thin white outlines, and a deeply blurred/darkened backdrop sourced from the selected item. Do not bake mockup imagery into the UI.
- Only one focus target is active at any moment. True focus is not the same as selected row/filter state. Modal windows trap focus and restore it on dismissal; remote Back must be predictable. No mouse/touch dependency on TV.
- Treat sample titles, counts, timings, networks and artwork as placeholders. Gate platform integration on actual supported hooks, account permissions and device capabilities. Never imply working voice search, deep linking, or emulator resume until verified.
- Use stable item IDs and type-specific metadata, image caches and fallbacks. Use real episode/movie artwork where available and appropriate licensed game artwork; generated imagery is for temporary design previews only. Exclude it from release assets and production caches. Never use box art. Prefer promotional landscapes and posters that fit 16:9 without stretching or cutting off titles. Use gameplay captures as fallback. Favor dark scenes. Skip downloaded promotional images with an average luma above 155/255 or more than 20% of samples above 210/255. Darken corners and the rail behind white text while keeping artwork opaque.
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

**Suggested starting defaults.** Frosted glass On; surface opacity 65%; backdrop On; look Cinematic; backdrop blur High (1.0× look sigma); brightness 100% of active look (range 25–150%, stored under `appearance_backdrop_brightness_scale`); bloom, color, and edge fade default to the active look's values (softened color defaults: Cinematic `125%`, Quieter `115%`, More glow `140%`; one-time migration upgrades untouched legacy defaults `150/130/170%` while preserving custom choices). Edge fade adjusts only edge alpha (`e`) while keeping `bars` and `title` protection locked to the look's own values. Backdrop bitmaps render at full alpha through a cached Gaussian/bloom/shadow-deepen pipeline with Bayer 4×4 dithering and a `#04070D` procedural dark overlay plus subtle static screen-resolution grain. Home → Games console tiles blend 40% of the platform's `backdropTint` hue into the filtered art; colorless art (such as Game Boy screenshots) is tinted with a visible lifted platform hue. Tune against real TV hardware and artwork.

**Shared glass material & console glow.** Every non-artwork card, button, selected filter pill, header icon button, menu row, panel, and overlay uses `CrispyGlassSurface` / `CrispyGlassDrawable` with unified `crispy_tokens.xml` corner radii (`14dp` card, `18dp` panel, `10dp` button, `999dp` pill). Layers bottom-to-top: pre-rendered 9-slice soft shadow (`25%` black, `24dp` blur, `+5dp` Y, `36dp` pad), screen-aligned slice of a secondary pre-overlay blurred backdrop light map (`160×90`, `4%` width Gaussian blur, hue-preserving `0.78` peak cap, crossfaded in lockstep; falls back to item/console tint when no art is active), deep obsidian tint (`#080A0F`) scaled by **Surface opacity** with WCAG `≥ 4.5:1` contrast clamping (`≥ 7:1` target at `65%`), subtle diagonal upper-left glossy reflection streak (`~10%` white peak fading before edges & label zone), and — on carousel glass cards only — a cached 9-slice `~12dp` soft edge feather (no border or top line on unfocused surfaces). Frosted glass **Off** uses a clean matte charcoal fallback with the same shadow and half-strength console glow. Zero live blur, shaders, gradients, or bitmap allocations occur inside `onDraw()`.
- **Console glow (`ConsolePlatform.glowColor`):** Console cards only (never Apps or Scan for games) draw a cached smooth radial gradient centered behind the white line icon between the charcoal tint and top sheen (`45%` focused / `30%` neighbors × side fade; kept separate from `backdropTint`). Starting colors: NES `#C8362F`, SNES `#8E6BD0`, N64 `#3558D6`, GB `#8E9B32`, GBC `#12A5A5`, GBA `#5B4BD1`, NDS `#5AA3DC`, PSX `#8494AC`, PSP `#1F78E0`, Genesis `#D02434`, Dreamcast `#F07A1E`, Game Gear `#18B4C6`, Master System `#A3162B`, TurboGrafx-16 `#E5691A`, Atari 2600 `#B85418`.
- **Split carousel side-fade curves (`CarouselMath`):** Animated smoothly during slides (center / next / outer): glass surface & console glow `1.00 / 0.65 / 0.35`; icons & labels `1.00 / 0.80 / 0.55`; artwork cards `1.00 / 0.80 / 0.55`. Real artwork stays sharp with no glass overlay and shares the same cached soft shadow.

## Artwork Picker (per-game, per-slot)

- **Automatic selection stays separate.** Extra picker sources live strictly in picker-only lists (`LaunchBoxIndex.pickerArtUrls`, SteamGridDB, and Libretro `Named_Snaps`/`Named_Titles`). `GameArtFetcher.candidateUrlsFor()`, `LaunchBoxIndex.artUrls`, `artSignature`, existing cache keys, and saved pins are unchanged.
- **Grouped sources in fixed order:** **Local** → **Publisher** → **LaunchBox** (up to 20 backgrounds and 10 banners per game; zero box art) → **SteamGridDB** (opt-in when a key is set; static heroes for Backdrop, wide `920×430`/`460×215` grids for Card, excluding NSFW/humor/epilepsy) → **Screenshots** (Libretro gameplay and title screens, picker-only).
- **Centered crop, not shape rejection.** Picker thumbnails and pinned cards/backdrops center-crop to the active slot (`1.62:1` Card, `16:9` Backdrop) so previews match what gets displayed 1:1. Only broken images, box art, and images below the minimum sharpness threshold are hidden (`≥ 160×120` for retro screenshots; `≥ 240×120` / `≥ 220×120` cropped for Card; `≥ 480×200` / `≥ 400×220` cropped for Backdrop).
- **Performance & matching.** Results are deduplicated across sources and against the active pin, and loaded progressively in batches of 12 as you scroll. SteamGridDB is called only when the Artwork Picker opens (never during ROM scans, scrolling, or preloading), cached on disk for 7 days, and confirms matches by clean title, year, and platform — showing an inline match chooser bar when unsure and remembering the user's choice per game. API failures (`401`/`403`, `429`, network) show a clear warning while keeping all other sources available.
- **SteamGridDB API key hygiene.** Store the local key only in gitignored `repo/.env` (`STEAMGRIDDB_API_KEY`). Use `tools/push-steamgriddb-key.ps1` to stage it via `adb` into the app's external files folder; on next launch `SteamGridDbKeyStore` imports it into `MODE_PRIVATE` storage and immediately deletes the handoff file. **Settings → Appearance → SteamGridDB API key** shows only the last 4 characters and supports replacing or removing the key. Never put API keys in source code, `BuildConfig`, resources, the APK, docs, logs, screenshots, or commits.

## Reference gallery

The local filenames match the downloaded project images. Library links are supplemental references only.

### 01 — Home — Apps

[Nuvio Apps Row Launcher.png](images/Nuvio%20Apps%20Row%20Launcher.png)

**Visual:** Nuvio focused with a quiet subtitle, one tapered carousel, and subtle top status actions.

**Implementation:** Use one shared home layout for every row. Keep focused item at center, animate neighboring scales; left/right changes item, up transfers focus to row switcher. Press OK to launch. App icons use corrected white vector artwork; do not use official colored banners. Backdrop follows current show when reliable metadata is available.

### 02 — Home — Games

[Super Nintendo Games Launcher.png](images/Super%20Nintendo%20Games%20Launcher.png)

**Visual:** Console categories in the same single-row dock, using controller silhouettes on charcoal tiles.

**Implementation:** Selecting a console opens its library; center item shows count, favourites, last played. Use shared focus/scale behavior, not a separate grid. Console cards must remain monochrome and use the definitive icon sheet.

### 03 — Home — Continue Watching

[Premium cinematic TV launcher mockup.png](images/Premium%20cinematic%20TV%20launcher%20mockup.png)

**Visual:** Episode and movie landscape thumbnails replace generic symbols; progress bars show where playback stopped.

**Implementation:** Use episode-specific images for TV and landscape art for movies. Prefer provider-supplied artwork and verified playback data; use title fallback without a fake progress bar. Resume through supported deep link or launch source app. Never scrape private app data or invent progress.

### 04 — Home — Continue Playing

[Retro game launcher with Super Metroid.png](images/Retro%20game%20launcher%20with%20Super%20Metroid.png)

**Visual:** Recently played games show landscape game artwork and last-played metadata.

**Implementation:** Maintain actual launch history. Resume only where emulator integration exposes a valid save state; otherwise launch normally. Do not use video progress bars for games. Cache artwork keyed by game and platform.

### 05 — Home — Favourites

[A Link to the Past Favorites Screen.png](images/A%20Link%20to%20the%20Past%20Favorites%20Screen.png)

**Visual:** Mixed media, apps and games share the same carousel.

**Implementation:** Persist favourites using stable typed IDs. App cards remain monochrome, media and game cards use available art. The primary action depends on item type. Do not mix in promoted or recommended content.

### 06 — Super Nintendo library

[Super Nintendo library selection screen.png](images/Super%20Nintendo%20library%20selection%20screen.png)

**Visual:** Dedicated platform header, filter tabs, one game carousel and vertical A–Z index.

**Implementation:** Build a separate library route. Alphabet index reflects actual sorted selection; moving focus to it supports jumps, with left returning to carousel. Hide letters with no matching title or mark unavailable. Filters and search preserve selection where possible. Use full game titles and ellipsize safely.

### 07 — Settings — Appearance

[Minimal Android TV Appearance Settings.png](images/Minimal%20Android%20TV%20Appearance%20Settings.png)

**Visual:** Two-pane settings layout with section navigation and aligned values.

**Implementation:** Include Frosted glass and Surface opacity controls described above. Left pane selects a section; right pane presents settings with distinct focus and selection. Use a single focus ring and predictable Back behavior. Persist changes, expose theme/backdrop controls, and keep defaults dark.

### 08 — Universal Search

[Metroid Search Results on Android TV.png](images/Metroid%20Search%20Results%20on%20Android%20TV.png)

**Visual:** Two-pane TV text entry and searchable list of matching content.

**Implementation:** Use compatible Android TV input/voice hooks where available; the mockup keyboard is a visual concept, not a requirement to replace the IME. Hide or disable voice when unsupported. Results should be grouped or typed, updated as text changes, and never claim unavailable provider indexing. Phone/tablet layout may stack panes and use native touch keyboard.

### 09 — Game details

[Super Metroid game details screen.png](images/Super%20Metroid%20game%20details%20screen.png)

**Visual:** Game artwork, metadata and three actionable controls.

**Implementation:** Only display Resume if an accessible valid save state is known. Start game must not silently overwrite state. Favourite status needs one canonical toggle, not two different independently actionable stars. Back returns to the previous selection.

### 10 — Game context menu

[Super Metroid menu over single-row launcher.png](images/Super%20Metroid%20menu%20over%20single-row%20launcher.png)

**Visual:** Long-press menu over the existing single-row launcher.

**Implementation:** Long press OK opens a modal with Resume, Start game, View details, favourite and emulator choice. Transfer focus to overlay and restore original item after Back. Retain original carousel geometry; do not copy the image's incidental row-switcher pill or same-sized background cards.

### 11 — Settings — Home row order

[Home Screen Row Order Settings.png](images/Home%20Screen%20Row%20Order%20Settings.png)

**Visual:** Enable, disable and reorder exactly five home rows.

**Implementation:** Persist order and visibility. Use an explicit reorder mode or focused up/down actions; avoid ambiguous D-pad movement between rows versus reorder. Disable move-up at first position and move-down at last. Ensure at least one row remains visible; hidden rows are reversible.

### 12 — App context menu

[Nuvio Android TV Context Menu.png](images/Nuvio%20Android%20TV%20Context%20Menu.png)

**Visual:** App-specific actions focused within a compact centered panel.

**Implementation:** Open app, favourite, reorder, hide and app info. Hide is a launcher preference, not uninstall. App info should hand off to appropriate system screen if supported. Restore focus on dismissal. Use the corrected Nuvio mark from goal 17.

### 13 — Wi-Fi quick panel

[Nuvio TV launcher Wi-Fi quick panel.png](images/Nuvio%20TV%20launcher%20Wi-Fi%20quick%20panel.png)

**Visual:** Anchored status popover with connection information and network settings action.

**Implementation:** Show trustworthy connection and availability data only. Hand off configuration to Android TV system settings via a supported route; account for devices that restrict SSID access or require permissions. No fake list or controls. Back closes popover and returns focus to Wi-Fi button.

### 14 — Empty game library

[Empty Super Nintendo Game Library.png](images/Empty%20Super%20Nintendo%20Game%20Library.png)

**Visual:** Purposeful empty state with one clear Add game folder action.

**Implementation:** Keep library header but disable or omit inactive search and empty alphabet index. Request authorized folder access through supported Android storage selection; never assume unrestricted filesystem access. Return a recoverable error if storage access is denied.

### 15 — Game import & scanning

[Game import scanner with focused background button.png](images/Game%20import%20scanner%20with%20focused%20background%20button.png)

**Visual:** Progress, matched/review/skipped counts, and only one focused action.

**Implementation:** Display actual scan counts and truthful determinate progress when total size is known; otherwise use indeterminate progress. Queue uncertain matches for review, don't auto-assign. Cancel preserves already committed work safely; background scan only if the implementation supports lifecycle and persistence. Revised image has one focus outline.

### 16 — Backdrop customization

[Backdrop customization live preview.png](images/Backdrop%20customization%20live%20preview.png)

**Visual:** Live backdrop blur/brightness controls over original home dock. The downloaded backdrop preview is the earlier visual. Use the corrected reference linked from Library when available: remove the extra SNES focus border and use the PlayStation controller silhouette, not the PS logo. The revised theme rules also supersede the opaque panel.

**Implementation:** Include a Surface opacity slider separately from backdrop blur and brightness, and a Frosted glass toggle. Adjust with left/right inside slider; up/down selects settings. Keep preview live and cheaply rendered; restrict focus to overlay and restore carousel focus on closing. Persist settings. No secondary white focus ring; the corrected controller icon sheet remains canonical.

### 17 — Definitive icon sheet

[Nuvio and RetroArch icon refinements.png](images/Nuvio%20and%20RetroArch%20icon%20refinements.png)

**Visual:** Thin/light white vector-style icon silhouettes; use the corrected Nuvio mark.

**Implementation:** Use this as the definitive silhouette/stroke-weight reference, not a raster sprite sheet. Create individual vector assets, consistent optical size and stroke; use the Nuvio triangular loop and match console stroke weights. Icons remain white; artwork may be colored only in individual media/game tiles or atmospheric backdrops.

**Console icons (v12):** All 15 consoles use dedicated vector drawables (`ic_console_*.xml`, leaving `ic_console_games.xml` for generic fallback): **24×24 grid, 0.75 outline weight, solid buttons, white.**
- **Photo credits:** The Nintendo 64, Dreamcast and Genesis icons were drawn from photos Matt supplied (photographers not recorded). The other 12 were drawn from photos by Evan-Amos on Wikimedia Commons (public domain, except `PSP-1000.png`, CC BY-SA 3.0, cutout by Alphathon).


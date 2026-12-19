# CrispyLauncher master plan

Dec 18, 2026 · @Matt

## Current visual work

Follow the [Visual upgrade plan](CrispyLauncher_Visual_Overhaul_Plan.md) starting with V0. The nine original phases below are historical build guidance. Their checkboxes do not track current completion.

Use individual emulators per console. SNES uses Snes9x EX+, GBA uses GBA.emu, GB and GBC use GBC.emu, NES uses NES.emu, N64 uses M64Plus FZ and PSX uses DuckStation where installed. The existing LemuroidLauncher class tries standalone emulators first and retains an optional Lemuroid fallback. Verify installed handlers on the TV. Legacy emulator imagery does not define required apps.

## Overview

CrispyLauncher is a fork of [cleanyourtv-macdock](https://github.com/snowfluke/cleanyourtv-macdock), rebuilt into a Niagara-style TV home with a gaming hub with per-console emulators, for the onn 4K Pro (Google TV).

- **The design is already done.** The project folder holds the 17 reference images, the gallery and the UI/UX implementation spec (“CrispyLauncher — UI/UX implementation references”). Those are the source of truth for layout, focus and behaviour.
- **This plan covers the rest:** what the fork gives us, what has to change, the order to build it in, and the prompts to hand Claude Code.
- **Core apps:** Nuvio, YouTube, Spotify and Audible. Any other app can still be added.
- **Licence:** the fork is MIT, so we keep the LICENSE file and credit CleanYourTV and macdock.

## Starting point: what the fork already has

The macdock launcher is a small, plain-Java Android TV home that already solves the ugly-banner problem, but it is built under strict rules CrispyLauncher has to break. Checked against commit `cbf4ab6` (28 Oct 2026).

| Area | What’s there now | Useful for us? |
| --- | --- | --- |
| Stack | Plain Java, AndroidX RecyclerView and DynamicAnimation, package `com.gathin.tvhome`, minSdk 26. No Compose, no Kotlin. `MainActivity.java` alone is about 4,000 lines. | Yes, but expect a big refactor |
| App cards | `uniform_tiles` draws each app’s own icon on a card instead of its banner. `app_labels` renames tiles. | Yes. This is the fix for the Projectivy banners |
| Dock | A centred glass band of apps that loops left and right, with an Apps panel below | Partly. Becomes the single bottom carousel |
| Header | Date and time, Wi-Fi and Settings buttons, plus RAM and weather rings | Partly. Keep date, search, Wi-Fi, Settings; drop the rings |
| Font | Outfit (OFL licence) | Swap for Inter |
| Themes | JSON configs in `themes/`; `glass` and `macdock` already exist | Yes, for quick look tweaks |
| Build and install | `launcher/build-and-install.sh` over Wi-Fi ADB, with a Home-safety guard | Yes, as-is |
| Debloat | `PROMPT.md` and `tools/` disable bloat safely; there’s already a tested list for the onn 4K Plus (2025) | Yes, run this first |
| Continue Watching | Documented in `docs/watch-next.md`, not built into macdock’s home | Yes, as reference |

### Rules in the repo that CrispyLauncher breaks

The repo’s `AGENTS.md` and `CLAUDE.md` tell every coding agent to follow upstream’s rules. Left in place, they will make Claude Code refuse or water down most of this plan.

- **No internet permission.** We need it for game art and Continue Watching posters.
- **No blur or video.** The spec’s frosted glass and blurred backdrop need blur.
- **Don’t change the launcher source for a new look.** We are changing it heavily.
- **APK under 576 KB, no new dependencies.** An image loader, a database and Inter will push past this.

Upstream’s own guide says a heavy restyle or new permissions belong in a separate repository, which is exactly what this fork is. So the first job is rewriting those agent files for CrispyLauncher.

## Decisions locked in

Where the spec and these decisions disagree, the spec wins on layout and behaviour; these settle the gaps it leaves open.

| Topic | Decision |
| --- | --- |
| Font | Inter Regular and Bold everywhere, replacing Outfit. Same size and weight for every card label. |
| App cards | Never the app’s TV banner. Dark tile, white mark centred, the name underneath in Inter. |
| Brand marks (YouTube, Nuvio, Spotify, Audible) | Single-colour SVGs from [Simple Icons](https://github.com/simple-icons/simple-icons) (CC0), tinted white. If an app isn’t there, use the app’s own icon from the TV, tinted white. Not redrawn by hand. |
| Generic icons (Settings, Games, consoles, UI) | Drawn as SVGs on a 24×24 grid with one stroke width, matching the thin/light icon sheet |
| Carousel taper | The focused card is biggest; each step out is a little smaller and dimmer, so the row tapers to both edges rather than only the centre card growing |
| Frosted glass | Build matte first. Add glass as its own later phase, behind the On/Off toggle, using one cached blurred backdrop rather than blur per card |
| Game art | Landscape screenshots or title art from ScreenScraper or SteamGridDB, with [libretro thumbnails](https://github.com/libretro-thumbnails) as a fallback; no box art |
| Continue Watching | A bonus row. Shown only if Nuvio actually publishes rows; otherwise hidden, never faked |
| Upstream | No pull requests back to CleanYourTV. CrispyLauncher lives in its own repo and gets a row in upstream’s `SHOWCASE.md` only if you want it listed |

## Gap list

Most of the spec is new work; the fork mainly gives us app tiles, a dock to reshape, the header and the install tooling. Numbers match the spec’s reference gallery.

| Spec screen | What the fork has | Work needed | Phase |
| --- | --- | --- | --- |
| 01 Home: Apps | Dock with icon tiles, header buttons | Reshape into one 5-card tapered carousel, text row switcher, hero title, backdrop | 2, 3 |
| 02 Home: Games | Nothing | Console cards from scanned libraries | 4 |
| 03 Home: Continue Watching | Docs only | Read Watch Next and preview channels, landscape art, progress | 7 |
| 04 Home: Continue Playing | Nothing | Launch history store, game art | 5 |
| 05 Home: Favourites | Nothing | Typed favourites across apps and games | 5 |
| 06 Console library | Nothing | Library route, filters, A–Z index | 4 |
| 07 Settings: Appearance | A basic `LauncherSettingsActivity` | Two-pane settings, backdrop and glass controls | 6, 8 |
| 08 Search | Nothing | Search across apps and games, system keyboard | 6 |
| 09 Game details | Nothing | Details screen; Resume only if a save state is verified | 5 |
| 10 Game context menu | Nothing | Long-press menu with focus trap | 5 |
| 11 Row order settings | Nothing | Enable, hide and reorder rows | 6 |
| 12 App context menu | Tile move and hide exist in the app library | Restyle into the centred menu | 3 |
| 13 Wi-Fi quick panel | A Wi-Fi button | Popover with real status, hand off to system settings | 6 |
| 14 Empty game library | Nothing | Empty state, folder picker | 4 |
| 15 Game import and scanning | Nothing | Scanner with matched, review and skipped counts | 4 |
| 16 Backdrop customisation | Wallpaper dim only | Live blur, brightness and opacity sliders | 8 |
| 17 Icon sheet | Nothing | SVG icon set and brand marks | 1 |

## Build roadmap

Nine phases, each ending with a test on the onn using the real remote. Don’t start a phase until the one before works on the TV.

- [ ] **Phase 0: Fork and set up.** Fork the repo as CrispyLauncher. Debloat the onn with `PROMPT.md` (start from the onn 4K Plus list). Build and install the launcher unchanged to prove the toolchain works. Copy the spec, gallery and 17 images into `docs/crispy/`. Rewrite `AGENTS.md` and `CLAUDE.md` for CrispyLauncher.
- [ ] **Phase 1: Foundation.** New package name and app name. Swap Outfit for Inter. One set of design tokens (colours, radii, spacing, type sizes). Add the SVG icons and the brand marks.
- [ ] **Phase 2: Home shell.** One bottom carousel with five visible cards and the taper. Text-only row switcher above it. Hero title and subtitle. Header with date, search, Wi-Fi and Settings. Dimmed backdrop from the focused item (no blur yet). Focus rules from the spec.
- [ ] **Phase 3: Apps row.** Uniform cards for Nuvio, YouTube, Spotify and Audible first, then any other installed app. App context menu (open, favourite, move, hide, app info).
- [ ] **Phase 4: Games.** Add a game folder through Android’s folder picker. Scan it into per-console libraries. Console cards on Home, the console library screen with filters and A–Z, empty and scanning states. Launch games with the standalone emulator for each console.
- [ ] **Phase 5: Playing and favourites.** Launch history for Continue Playing, typed favourites, game details and the game context menu. Resume only where a save state is confirmed.
- [ ] **Phase 6: Settings and search.** Two-pane settings, row order, the Wi-Fi panel and search.
- [ ] **Phase 7: Continue Watching.** Probe what Nuvio publishes first. Build the row only if there’s real data.
- [ ] **Phase 8: Frosted glass and polish.** Glass toggle, surface opacity, backdrop blur and brightness, then a performance check on the onn.

## Claude Code prompts

Run one phase per session. Each prompt assumes the spec and images are in `docs/crispy/`.

### Kickoff (Phase 0)

```
This repo is my fork of cleanyourtv-macdock. I'm turning it into my own launcher, CrispyLauncher, for an onn 4K Pro (Google TV). It will never be sent back upstream.

The design is final and lives in docs/crispy/: the UI/UX implementation spec and 17 reference images. The spec is the source of truth. Where it says the frosted-glass rules override the screenshots, follow that.

The current AGENTS.md and CLAUDE.md are upstream's rules. Several no longer apply to this fork: no INTERNET permission, no blur, don't change launcher source for a look, the 576 KB APK gate, and no new dependencies. Keep the safety rules for debloating and the Home guard.

1. Read the spec, the images and the launcher source. Tell me how the launcher is structured, what can be reused for the spec, and what you'd rewrite.
2. Rewrite AGENTS.md and CLAUDE.md for CrispyLauncher: point to docs/crispy/, keep the debloat safety rules, remove the rules above, and add: Inter only, no official app banners, one focus target at a time, never fake progress, resume or voice search.
3. Don't change any code yet. Show me the plan for Phase 1 and wait.
```

### Phase prompts

Start each with: “Read AGENTS.md and docs/crispy/ first. Work only on this phase. Build, install with build-and-install.sh, and tell me exactly what to check with the remote.”

| Phase | Prompt |
| --- | --- |
| 1 Foundation | Rename the app to CrispyLauncher with a new package name. Replace Outfit with Inter Regular and Bold. Create one design-token file. Add the icon set as vector drawables and the brand marks tinted white. |
| 2 Home shell | Build the single bottom carousel from spec screen 01: five visible cards, focused card centred and largest, neighbours stepping down in size and brightness. Add the text row switcher, hero title, header and a dimmed backdrop from the focused item. |
| 3 Apps row | Fill the Apps row with uniform cards, core apps first in this order: Nuvio, YouTube, Spotify, Audible. Then any other app. Build the app context menu from screen 12. |
| 4 Games | Build screens 02, 06, 14 and 15. Use the system folder picker for ROM access. Launch games with the matching standalone emulator. |
| 5 Playing and favourites | Build screens 04, 05, 09 and 10 with a real launch history and typed favourites. Show Resume only when a save state is confirmed. |
| 6 Settings and search | Build screens 07, 08, 11 and 13. |
| 7 Continue Watching | First write a probe that lists what Nuvio publishes to Watch Next and preview channels on this TV. Show me the result before building screen 03. |
| 8 Glass | Add the frosted-glass system from the spec with one cached blurred backdrop. Measure performance on the onn before and after. |

## Open questions and risks

- **Does Nuvio publish anything to Android?** On other TVs YouTube published only preview channels, and Stremio published no Watch Next rows, only a “Continue Watching” preview channel with no dates ([watch-next.md](https://github.com/snowfluke/cleanyourtv-macdock/blob/main/docs/watch-next.md)). Nuvio is unknown until the Phase 7 probe runs.
- **Where do the ROMs live?** Internal storage, a USB drive or a network share changes how the folder picker and scanner work.
- **ScreenScraper or SteamGridDB?** Both need a free account and API key for automated downloads.
- **Emulator coverage.** Verify launch, return focus and save-state support separately for each installed emulator.
- **The onn 4K Pro has no tested list yet.** The repo has one for the onn 4K Plus (2025). Treat the Pro as new hardware: back up first and disable in small batches.
- **The refactor is big.** Upstream’s home logic sits mostly in one 4,000-line `MainActivity.java`. If Phase 2 fights it, a cleaner option is a new home screen that reuses only the tiles, settings and install scripts.
- **Glass on low-end hardware.** If the blurred backdrop stutters on the onn, ship the matte theme with glass Off by default.

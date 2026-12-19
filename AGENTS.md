# AGENTS.md

Instructions for coding agents (Claude Code, Codex, Gemini CLI, Antigravity, Cursor, Copilot, and others) working in **CrispyLauncher** — a standalone fork of [cleanyourtv-macdock](https://github.com/snowfluke/cleanyourtv-macdock) (MIT licence; keep `LICENSE` and credit CleanYourTV and macdock) being rebuilt into a Niagara-style Android TV launcher with a gaming hub with individual emulators per console for the **onn 4K Pro (Google TV)**.

This fork will never be sent back upstream. Do not apply upstream's restrictions on `INTERNET` permission, blur, launcher source modifications, the 576 KB APK size gate, or adding new dependencies. CrispyLauncher's own limit is 4 MB (4,194,304 B) for the release APK, chosen for a 2 GB TV and checked in `.github/workflows/ci.yml`.

---

## Source of truth

Everything defining CrispyLauncher's design and build order lives in `docs/crispy/`:

- **`docs/crispy/UI_UX_Implementation_Notes.md`** — the UI/UX specification and source of truth for layout, focus, navigation, and behaviour. **Where its frosted-glass rules override the original matte screenshots, follow the frosted-glass rules.**
- **`docs/crispy/CrispyLauncher master plan.md`** — the locked-in decisions, gap list, and 9-phase build roadmap.
- **`docs/crispy/CrispyLauncher_Visual_Overhaul_Plan.md`** — current visual review sequence and verification checklist. Use individual emulators per console. SNES uses Snes9x EX+, GBA uses GBA.emu, GB and GBC use GBC.emu, NES uses NES.emu, N64 uses M64Plus FZ and PSX uses DuckStation where installed. The existing LemuroidLauncher class tries standalone emulators first and retains an optional Lemuroid fallback. Verify installed handlers on the TV. Legacy emulator imagery does not define required apps.
- **`docs/crispy/images/`**, **`docs/crispy/image_manifest.json`**, and **`docs/crispy/index.html`** — the 17 visual reference screenshots and offline gallery.

Always read `AGENTS.md` and `docs/crispy/` before making changes. Work on one phase at a time and verify each phase on the real onn 4K Pro with the physical remote before moving to the next phase.

---

## CrispyLauncher non-negotiable rules

- **`docs/crispy/` is the spec.** Follow `UI_UX_Implementation_Notes.md` and `CrispyLauncher master plan.md` for all screens, geometry, and behaviour. Where the frosted-glass rules override the matte screenshots, the frosted-glass rules win.
- **Use the one-light font pairing.** Use `Cal Sans` for titles and `Asap` (Regular and Bold) for tabs, menus, and body text (`tools/design/one-light-settings.txt`), replacing Inter where styles consume `crispy_styles.xml`. Keep the same font size and weight across card labels.
- **Use American English everywhere.** All UI labels, menus, settings, and messages use American English spelling (`Favorites`, `Favorite`, `Customize`, `Color`, `Center`, `Behavior`).
- **Never use official app banners.** App cards use dark tiles with a centred white mark and the app name underneath in Inter. Brand marks (YouTube, Nuvio, Spotify, Audible) come from Simple Icons (CC0) tinted white, falling back to the app's own icon tinted white (never redrawn by hand). Generic and console icons use thin/light white vector drawables on a 24×24 grid (`0.75` outline weight, solid buttons, white for the v12 console icons).
- **Keep one focus target at a time.** Only one D-pad focus target may be active at any moment. True focus is distinct from selected row or filter state. Use a crisp, opaque thin white focus outline (plus a tiny dot for the centred Home item). Modal dialogs, context menus, and popovers must trap focus and restore it to the exact prior item on Back. Never depend on mouse or touch input on TV.
- **Never fake progress, resume, or voice search.**
  - Never invent playback progress bars or scrape private app data. Only show Continue Watching if real platform data (Watch Next / preview channels) is verified on the TV; otherwise hide it.
  - Never show video-style progress bars on games. Show **Resume** on a game only when an accessible, valid emulator save state is actually verified; otherwise launch normally.
  - Hide or disable voice search unless supported by real Android TV input/voice hooks.
  - Show only truthful Wi-Fi status, scan counts, and determinate/indeterminate scan progress.
- **Frosted glass & performance.** Build matte first (Phases 1–7), then add the toggleable frosted-glass system in Phase 8 using a single cached atmospheric backdrop (filtered at `320×180` in float, Look `Cinematic` default, Gaussian blur/bloom/shadow-deepen; then `BackdropComposer` enlarges it, blends in the `#04070D` procedural overlay, adds `±1` level noise, and rounds to 8 bits once at full screen size, off the UI thread). Never round or dither before the enlargement, and never draw a gradient over the finished picture: both bring back color banding. This is used rather than expensive per-card live blur passes. Every surface shares `CrispyGlassSurface` / `CrispyGlassDrawable`: flat neutral charcoal with cached 9-slice soft shadows (`24dp` blur / `25%` black), crisp corners, and `crispy_tokens.xml` radii. Colors live in `GlassContrastMath`: menus and panels are fully solid `#131417`, the focused control is `#1B1D21` with a crisp `2dp` white outline, and cards with no artwork are `#17191D` at `85%` (default Surface opacity) with WCAG `≥ 4.5:1` labels. Unfocused buttons, tabs, and menu rows are plain text and icons with no box. Glass never samples the artwork or a console color, and has no gloss streak, glow, or feathered edge. Keep zero live blur, shaders, gradients, or bitmap allocations inside `onDraw()`. Keep the glass toggle, surface opacity slider, and backdrop look/bloom/color/edge-fade controls global and persistent; text, icons, focus outlines, and media/game artwork remain opaque. Never add neon glow to glass panels.
- **Artwork Picker & automatic art.** Keep automatic selection (`candidateUrlsFor()`, `LaunchBoxIndex.artUrls`, `artSignature`, cache keys, saved pins) separate from picker-only sources (expanded LaunchBox up to 20 bg / 10 banners, opt-in SteamGridDB v2, Libretro `Named_Snaps`/`Named_Titles`). Center-crop picker previews and pinned images to the slot aspect instead of rejecting by shape. Call SteamGridDB only when the picker opens, hide it when no key is set, and import any `adb`-staged key file from `tools/push-steamgriddb-key.ps1` into `MODE_PRIVATE` storage while deleting the handoff file immediately.
- **Build & verification.** Target JDK 17, Android SDK platform 34, and build-tools 34.0.0 (`minSdk` 26). Before finishing a phase that touches `launcher/`, run `./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease` (or `.\gradlew.bat` on Windows) with zero lint errors, and install/test on the real TV with the physical remote.

---

## Cleaning a TV: debloat safety rules & the Home guard (non-negotiable)

When debloating a TV or installing/switching Home, follow [PROMPT.md](PROMPT.md) and these safety rules **without exception**:

- **Disable, never uninstall.** `pm disable-user --user 0`, one package per shell call. No `pm uninstall`, no root, nothing flashed. Every step must be undone by `tools/restore.sh`.
- **Back up first.** Package list, disabled list, `getprop` and settings into `backup/` before the first change. `tools/disable.sh` also writes its own record in `~/.cleanyourtv/`; keep the list you applied.
- **Leave alone what the TV needs to work:** the TV app and input services behind HDMI and the tuner, the input/source menu, remote and Bluetooth pairing, the on-screen keyboard, Play Store and Play Services. When a package name says nothing, read `dumpsys package <name>`, then ask.
- **Never disable Android's core packages:** the permission controller, package installer, ext services/shared and module metadata (`com.android.*` and `com.google.android.*`; ext services/shared also as the bare `android.ext.services` and `android.ext.shared`), `com.google.android.overlay.modules*`, `com.android.providers.*` (calendar, contacts, user dictionary and blocked numbers aside), `com.android.systemui`, `com.android.shell`, `com.android.phone`, `com.android.settings`, `com.android.tv.settings`, `android`. Without them Android may not boot (#884); `tools/disable.sh`, `disable.ps1` and `check.py --fix` refuse such a list, with no override.
- **Never start a factory or test package** (`com.cvte.tv.hkcfac`, `mediatek.factorymenu.ui` and the like), not even to look. On some boards that flips a factory-mode flag the shell cannot undo.
- **Keep the Home guard.** The stock launcher is disabled only after the new launcher is installed and confirmed as Home (`dumpsys activity activities | grep mFocusedApp`). On Google TV, check `dumpsys wifi | grep -o 'cname=[^ ]*'` before disabling setupwraith: if it owns the saved Wi-Fi network, disabling it takes the TV off Wi-Fi and ADB. `tools/disable.sh`, `tools/disable.ps1`, `launcher/build-and-install.sh`, and `launcher/build-and-install.ps1` already enforce this. Use `FORCE_HOME=1` or `FORCE_SETUPWRAITH=1` only in the situation the script's own message describes, and only with the person's agreement.
  - On a CVTE board (any `com.cvte.*` package), leave its stock launcher (`com.cvte.tv.launcher.*`) enabled unless the `examples/` folder for that exact board disables it. Make the new launcher Home with `cmd package set-home-activity`, reboot once, and confirm Home and ADB come back before anything else. Don't enable a remote-key helper in the same pass: a JVC set hung on its boot animation with ADB gone after both were done before one reboot (#741).
- **Ask before anything the family uses.** Streaming apps, the voice assistant, Chromecast, Miracast and the firmware updater go into one checklist question; disable only what the person does not tick.
- **Disable in small batches** and screenshot between them (`tools/tv.py --screenshot shots/01.png`). Live TV, HDMI and some streaming apps give empty screenshots; that is the TV, not damage. Treat the onn 4K Pro as new hardware (start from the onn 4K Plus list as reference only, back up first, disable in small batches).
- **An injected key is not proof** for a remote button that goes through an accessibility helper: ask the person to press the real button. `am force-stop <launcher-package>` switches those helpers off.
- **Close ADB afterwards.** Wireless debugging and Network/ADB debugging off, and USB debugging unless the person asks to keep it; authorisations revoked. Wireless debugging has its own port (`adb mdns services` lists it as `_adb-tls-connect._tcp`): check it with `tools/adb-closed.py <tv ip> <port>` straight after switching it off, before the reboot, as it takes a new port each start. Then reboot: `tools/adb-closed.py <tv ip>` must report 5555 closed, with Wireless debugging still off. If 5555 still answers with USB debugging kept on, switch that off too. Only the tool's "closed" counts. Port 5555 is plaintext.
- **Stop and say so** when the TV refuses: `pm disable-user` refused for every package, a sideload that fails verification, or an SDK below the launcher's `minSdk` 26. Do not retry in a loop, and do not lower `minSdk` or hand over an APK built elsewhere.
- **Not an Android TV?** No ADB port at all, or the set identifies as Tizen, webOS, Roku OS, VIDAA or SmartCast: stop, nothing here applies.
- **Do not weaken the safety scripts.** Never remove or bypass the safety checks in `PROMPT.md`, `tools/disable.sh`, `tools/disable.ps1`, `tools/check.py`, `launcher/build-and-install.sh`, or `launcher/build-and-install.ps1`. (Updating the launcher's package name in the install scripts during Phase 1 is expected, while preserving every Home-guard check and rollback path.)

---

## Privacy & repo hygiene

- **Never commit backups, screenshots, or secrets.** `backup/`, `shots/`, `work/`, and `tools/adbkey/` stay ignored and uncommitted.
- **No personal identifiers or credentials** in commits or docs: no real IP addresses, Wi-Fi SSIDs, account emails, API keys (e.g., ScreenScraper/SteamGridDB), serial numbers, Android IDs, MAC addresses, or ADB keys.
- **No prebuilt APKs or binaries** committed to the repo. Build from source.

---

## Repo map

| Path | What it is |
| --- | --- |
| `docs/crispy/` | CrispyLauncher design spec, master plan, gallery (`index.html`), manifest, and 17 reference images. |
| `launcher/` | Android TV launcher project (Gradle, Java, `minSdk` 26, `compileSdk` / `targetSdk` 34) and `build-and-install.{sh,ps1}`. |
| `tools/` | ADB client (`tv.py`), debloat/restore scripts (`disable.*`, `restore.*`), `adb-closed.py`, `bench.py`, etc. `tools/design/` holds the browser pages for tuning the launcher's look. `tools/design/one-light-settings.txt` holds the chosen values. |
| `examples/` | Tested TV debloat lists (including onn 4K Plus 2025 as a starting reference). |
| `PROMPT.md` | Brand-neutral TV debloat procedure and safety rules. |
| `docs/watch-next.md` | Reference notes on Android TV Watch Next and preview channels (useful for Phase 7). |
| `themes/` | Upstream theme configs (reference only; CrispyLauncher owns its own styling and tokens). |
| `tests/` | Python `unittest` suite for the debloat tools and Home guard. |

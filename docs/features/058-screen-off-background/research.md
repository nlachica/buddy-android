# Research: 058-screen-off-background

## 2026-12-19 (Researcher, claude-sonnet-5-5)

AOSP paths are `frameworks/base` on branch `android16-release` unless marked qpr2 (`android16-qpr2-release`), read from
android.googlesource.com on 2026-12-19. `DMS` = services/core/java/com/android/server/display/DisplayManagerService.java,
`LDM` = .../display/LogicalDisplayMapper.java, `VDA` = .../display/VirtualDisplayAdapter.java,
`PMS` = .../power/PowerManagerService.java. Nothing was run on a device.

## Summary
- **No native setting does this.** The existing options all light or hold the physical screen (chat "Keep the screen on", "Wake the phone for this task", upstream's advice "Stay awake while charging"). Sources under Prior art.
- **The failure path:** helper reads display group 0 → `ownPower=false` (`Shell.java:564`) → `wake()` returns false (`:502`) → the "sleeps and wakes with it" error (`:399`, `:90`).
- **Buddy's flags are right per AOSP.** A shell-made trusted display with `OWN_DISPLAY_GROUP` should get a non-default group. `DEVICE_DISPLAY_GROUP` does not override it and is inert without a virtual device (LDM 1078-1097; DMS 2168-2182).
- So group 0 on the S21 FE (brief's `dumpsys`) is not explained by AOSP; a Samsung change is my inference (unverified). Removing `DEVICE_DISPLAY_GROUP` should not change anything in AOSP.
- **On AOSP, a separate group already survives the power button:** it sleeps the default group only (PMS 6218-6219). The group can still time out on its own (PMS 3033-3052); `wakeUpWithDisplayId` handles that.
- **One independent-state path exists in AOSP: a private (no `PUBLIC` flag), non-mirror virtual display is "never blank and always on"** (VDA 325-329), whatever its group does.
- **But it breaks Buddy's screen reading:** accessibility ignores private virtual displays not owned by SystemUI (services/accessibility/.../AccessibilityManagerService.java 5641-5659). Buddy reads hidden screens with `getWindowsOnAllDisplays()` (`Background.java:333,431`).
- The other candidate, a `VirtualDeviceManager` device display group, needs a companion-device association (a device-state change, outside the non-goals as I read them) and is untested against Samsung.
- **Recommendation: report a blocker** unless the Planner can accept one of the two unproven routes below. Nothing found is a safe, small, evidence-backed fix for a phone that forces group 0.

## Repo map
- `app/src/main/java/app/buddy/assistant/Shell.java` (helper, run over adb as shell via `app_process`):
  - `:550-561` flags: PUBLIC, PRESENTATION, OWN_CONTENT_ONLY, touch(6), destroy-on-removal(8); SDK≥33 trusted(10), own group(11), always unlocked(12), no touch feedback(13); SDK≥34 own focus(14), device group(15), no steal top focus(16).
  - `:95-105` `powerGroup()` reads hidden `DisplayInfo.displayGroupId`; returns 0 on any reflection failure too (stderr `BUDDY_SHELL no power group`).
  - `:87` `sharedPower` latch; `:435-446` sleep guard; `:488-518` wake guard (undoes a lit physical screen); `:461-473` `keepResting`; `:603-610` idle release after 10 min.
  - `:60` `VERSION = 14`: bump when helper behaviour changes, or the old helper keeps running (`Background.java:655,664`).
- `Background.java:533-541`: on an error containing "sleeps and wakes", persists `Prefs.bg_shared_power` (UI text and KeepAwake only; the helper does not read it).
- `KeepAwake.java:55-72`: holds the physical screen on when locked on shared-power phones (with the chat switch on). This lights/holds the screen, contrary to the goal.
- `WakeActivity.java`, `Schedules.java:930-935`: "Wake the phone for this task" turns the screen on.
- `Triggers.java:1190-1192`, `WakeService.java:293`: `isInteractive()` stays true while a background display is awake; use default display state for "screen off".
- Tests: `app/src/test/java/app/buddy/assistant/*Test.java`. CI (`.github/workflows/build.yml:70`): `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`. `Shell`'s display calls are not unit-testable as they stand; a regression test needs the flag/eligibility decision pulled into a pure method.

## Cause and platform behaviour
- Permissions: the shell package holds `ADD_TRUSTED_DISPLAY`, `ADD_ALWAYS_UNLOCKED_DISPLAY`, `CREATE_VIRTUAL_DEVICE`, `DEVICE_POWER` (packages/Shell/AndroidManifest.xml 203, 974-976). DMS would throw, not silently drop, an unpermitted own-group flag (DMS 1947-1953).
- DMS strips `OWN_DISPLAY_GROUP` only for auto-mirror displays (DMS 1861-1865); Buddy's sets OWN_CONTENT_ONLY. It adds `DEVICE_DISPLAY_GROUP` only when OWN is absent and a virtual device exists (DMS 1869-1876).
- LDM: `needsOwnDisplayGroup = OWN flag || group name set`; `needsDeviceDisplayGroup = !needsOwn && linked device` (LDM 1078-1087; same in qpr2 LDM 1105-1110).
- Group ids are keyed by group name (LDM 1310-1326), so unnamed own-group displays likely share one group (inference; matches the note at `Shell.java:418`).
- Power group and display state are separate things:
  - Group wakefulness: `isDisplayInteractive(id)` reports the display's **power group** (PMS 4051-4070). `goToSleep` = default group only; `goToSleepWithDisplayId` = that display's whole group (PMS 6218-6241).
  - Display state: power requests go to every display in the group **except `FLAG_NEVER_BLANK`** ones (DMS 2628, 5625-5640).
  - Touch while non-interactive is passed on only if the display state is not OFF and keyguard shows (or default-display dreaming) (services/core/.../policy/PhoneWindowManager.java 5858-5870, 5886-5920).
  - Activities run while their display has no sleep token; ATMS sleeps only when no display is awake (wm/DisplayContent.java 6490-6492; wm/ActivityTaskManagerService.java 5214-5216). Keyguard adds tokens per display (wm/KeyguardController.java 558-573).

## Native options (none meets the goal on a shared-power phone)
| Option | Why not |
|---|---|
| Chat "Keep the screen on while it works" | holds the physical screen (`KeepAwake.java:55-72`) |
| Schedule "Wake the phone for this task" | turns it on (`WakeActivity.java:12-18`) |
| Developer option "Stay awake while charging" (upstream's advice, issue #91) | screen stays on; also a device setting |
| Background browser, Linux tools, computer | no Android app UI, so cannot drive MemoMind (screen-off behaviour unverified) |

## Prior art
- Upstream issue #91 (open), "Background mode doesn't work with the screen off or the phone locked (Pixel 6a)": the owner calls it "a limit of the phone, not a setting"; a contributor's own fix turns/keeps the screen on; shipped in 2.6.2 as keep-screen-on. https://github.com/ghorbelhamdi/buddy-android/issues/91
  - Note: a Pixel also shows shared power, so "Samsung change" may not be the whole story. The AOSP reading above does not explain the Pixel report either (unverified which branch/build it runs).
- Upstream issue #40 (closed): Galaxy Z Flip7, real screen went off every few seconds; fixed in 2.3.8 by never sleeping/waking on shared-power phones. https://github.com/ghorbelhamdi/buddy-android/issues/40
- `git log -S sharedPower` → `9107ea74` (2.3.8). Latest upstream release v2.9.0 (2026-12-15); I found no newer upstream fix (searched issues for "screen off").

## Candidate routes (both unproven; Planner decides)
1. **Private never-blank display** (drop `PUBLIC`, probably `PRESENTATION`), only when the group reads 0.
   - For: state stays ON by AOSP design; no power calls on the physical screen needed; locked keyguard case passes touches (PhoneWindowManager 5900-5903).
   - Against: no accessibility windows on it, so `read_screen`, `hasApp`, TakeOver, Core mode and HiddenMute stop working there. A replacement reader in the helper would be a large change (unverified it can work).
   - Also: `awake()` must stop using `isDisplayInteractive` for such a display (it follows group 0 and reads false); unlocked-but-screen-off input would be dropped unless the keyguard shows; app launch relies on the owner-uid rule (wm/ActivityTaskSupervisor.java 1294-1310); Samsung may not keep AOSP behaviour (unverified).
2. **Virtual device + device display group** (create a `VirtualDevice`, omit the OWN flag).
   - Needs a CDM association with a supported profile (services/companion/.../VirtualDeviceManagerService.java 420-438). Creating one changes device state and needs its own approval; whether One UI honours the group is unknown.

## Constraints and risks
- Never call `goToSleep`/`wakeUp` on a group-0 display: that is the physical screen (PMS 6226-6239; upstream #40). Keep the `sharedPower`/`ownPower` guards.
- `ALWAYS_UNLOCKED` is judged from requested flags, not the resulting group (DMS 1954-1961); whether Samsung keeps it on the display is unknown.
- Public virtual displays are already not never-blank, so no tweak to power calls keeps them ON while group 0 sleeps.
- Safe failure today already exists (the error at `Shell.java:90`); its text could name the reason (group 0) without new behaviour.

## Read-only checks that would narrow it (for Nicholas/verifier, only when authorized; keep output local, summarize)
- `dumpsys display`, Buddy's `buddy-<chat>` entry only: DisplayDeviceInfo flags (is `FLAG_OWN_DISPLAY_GROUP` / `FLAG_ALWAYS_UNLOCKED` present?), LogicalDisplay `displayGroupId`, state.
  - Flag present on the device but group 0 → the system's group assignment differs from AOSP. Flag absent → it was stripped at creation.
- Helper log for `BUDDY_SHELL no power group` (would mean the 0 is a read failure; the brief's dumpsys makes this unlikely).
- `dumpsys power`: list of power groups and their wakefulness, with the screen off and locked.
- `getprop ro.build.version.release_full` / One UI version, to match the right AOSP branch.

## Answers to open questions
None were left by the Planner.

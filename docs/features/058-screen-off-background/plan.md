# Plan: 058-screen-off-background

2026-12-19 (Planner, claude-fable-5-2). Line numbers are `app/src/main/java/app/buddy/assistant/Shell.java` at
`ca48580c` unless a file is named. "The helper" is `Shell` (runs as the shell user); "the hidden screen" is a chat's
virtual display; "group" is the Android display/power group (0 is the phone's own screen).

## Goal

Background app work (scheduled or ordinary) should run on a chat's hidden screen while the phone's own screen is off
and securely locked, without lighting, holding or unlocking it. Done when: the cause, the native options and the
feasibility are established with sources, with display group and power behaviour looked at separately; the smallest
change is in with a regression test and fails safely on phones that don't support it; security, isolation, the
shared-power fallback, concurrent chats, cleanup and locked-screen safety are kept; tests and Android CI pass; and
the read-only device checks for after an authorized release are written down. No device success is claimed without
an observation.

Non-goals (from the brief): waking or holding the physical screen, a black overlay, dimming, unlocking or bypassing
the keyguard, changing device settings, granting permissions, root, private content, live device actions by stage
agents, turning keep-awake on, broad power hacks, raw phone logs, PR/merge/release/install by stage agents.

## Design

### What is established (details and sources: research.md)

1. **No native Buddy setting does this.** Every existing option lights or holds the physical screen.
2. **Why the step fails:** the hidden screen reads group 0 → `ownPower=false` (:564) → `wake()` refuses (:502) → the
   "sleeps and wakes with it" error (:90). That refusal is correct: waking a group-0 display wakes the phone.
3. **Display group and power are two things.** Group: Buddy asks for a group of its own with the right flags and
   the right permissions per AOSP 16, and the S21 FE still answers group 0, with the flag present on the display.
   So this phone's group assignment differs from AOSP; why can't be read from here. Power: inside group 0 a public
   virtual display goes OFF with the phone, by AOSP design. No power call fixes that without acting on the phone's
   own screen.
4. **So the only safe route to the goal is a group other than 0.** Everything else found is outside the brief
   (alternatives below).

### What this plan builds

There is no evidence-backed fix for this phone yet. There is exactly one thing in Buddy's own request that the brief
names and that can be varied at no risk: the helper asks for "own display group" (bit 11) and "device display
group" (bit 15) together. On AOSP bit 15 does nothing without a virtual device (research: LDM 1078-1097, DMS
2168-2182). Buddy has it only because the flags were modelled on scrcpy's `NewDisplayCapture`, which sets the same
pair with no stated reason (checked 2026-12-19:
`raw.githubusercontent.com/Genymobile/scrcpy/master/server/src/main/java/com/genymobile/scrcpy/video/NewDisplayCapture.java`).
Whether Samsung's build treats the pair differently is unknown and can only be learnt on the phone.

So the change is a **second ask**, and it is a probe, not a proven fix:

- When a new hidden screen reads group 0 on Android 14+ (the only versions where bit 15 is sent), the helper lets
  that display go, makes it again without bit 15 and reads the group again.
  - A group other than 0: that display is kept, and the helper leaves bit 15 off for every later display. The
    existing own-power path then applies as on any phone that already works (wake and sleep that display alone,
    with the existing check that the phone's screen didn't follow).
  - Still 0 (or the second make fails): the helper makes the display the first way again and carries on exactly as
    today: shared power, never slept or woken, the same error when the phone's screen is off.
- Asked once per helper run, not per chat. No power call is part of it: it only makes and releases displays.
- A phone whose first ask already gives its own group never reaches the second ask: nothing changes there.
- A group that can't be read (reflection failed) counts as shared, as today, and is not probed.

With that goes the regression test the brief asks for. `Shell`'s display calls can't run in a JVM test, so three
decisions move into pure static methods and are tested: the flags, "may this display be slept or woken at all",
and "ask again?".

If the phone answers 0 both ways, the brief's blocker stands, now on an observation instead of a reading: on this
phone Buddy alone has no safe independently powered hidden screen. That gets reported; no workaround is coded.

### Why this shape

- Smallest: one file of production code (`Shell.java`), one new test file, the helper's version number.
- Safe on failure: the failing case ends with a display made exactly as today and the same guards.
- It reuses the whole existing own-power path and its shared-power fallback; nothing new touches the phone's screen.

### Alternatives considered

- **Private "never blank" display** (research route 1): rejected. Accessibility ignores it, so `read_screen`,
  TakeOver, Core mode and HiddenMute stop working there; input still follows group 0's wakefulness (my reading of
  the native input policy for injected events, unverified); and a later AOSP change stops treating such displays
  as never blank (bug 421917324, seen in a frameworks/base commit mirror, unverified which release). Feature-sized
  and unproven.
- **Virtual device with a device display group** (route 2): rejected. Needs a companion-device association for the
  shell package, which changes device state and grants a role: a non-goal.
- **Panel off while the phone stays awake** (scrcpy's `--turn-screen-off`, `cmd display power-off 0`): rejected.
  The phone must be woken first and its touch panel stays live in a pocket: contrary to the goal.
- **Keep the screen on / Wake the phone for this task:** exist already; Nicholas ruled them out.
- **Drop bit 15 for every phone:** one line less, but it changes phones that work today on the strength of an AOSP
  reading alone. The second ask leaves them untouched.
- **More flag variants in the same probe:** no source gives a reason for any other one.
- **Report the blocker with no code:** leaves the one cheap question open, and any answer needs a build on the
  phone anyway.
- **A new helper command or settings line that shows the group:** not needed, `dumpsys display` already shows it.

## Steps

1. **Pure decisions and their tests (no behaviour change).** `Shell.java`, new
   `app/src/test/java/app/buddy/assistant/ShellPowerTest.java`.
   - `static int displayFlags(int sdk, boolean deviceGroup)`: the flag expression from :552-560, bit 15 only when
     `deviceGroup`. `open()` calls it with `Build.VERSION.SDK_INT, true`.
   - `powerGroup()` (:95-105) returns `-1` instead of `0` when the group can't be read. `Screen.ownPower` becomes
     `int group`.
   - `static boolean mayPower(boolean sharedPower, int group)` = `!sharedPower && group > 0`, used at the two
     guards (:424 `sleepIfAllRest`, :502 `wake`) in place of `sharedPower || !s.ownPower`. Same truth table as
     today; in `wake()` it stays after the `on(s.id)` early return.
   - `static boolean askAgain(int sdk, int group, boolean deviceGroup, boolean asked)` =
     `sdk >= 34 && group == 0 && deviceGroup && !asked` (not called yet).
   - `ASLEEP` (:90) becomes package-private; its text is not changed.
2. **Make and let go of a display in one place each (no behaviour change).** `Shell.java`: pull the body of
   `open()` from `new Screen()` to the group read (:532-564) into `make(chat, w, h, dpi, flags)`, and the body of
   `close()` after the map removal (:589-600) into `discard(Screen)`. `hideKeyboard` and `screens.put` stay in
   `open()`, for the display that is kept.
3. **The second ask.** `Shell.java`:
   - Two helper-wide fields: `deviceGroup` (starts true) and `asked` (starts false).
   - In `open()`, inside the existing `synchronized (screens)`: `s = make(..., displayFlags(sdk, deviceGroup))`.
     If `askAgain(sdk, s.group, deviceGroup, asked)`: set `asked`; `discard(s)`; make again with
     `displayFlags(sdk, false)` inside a try. Its group `> 0`: keep it and set `deviceGroup = false`. Otherwise
     discard it (if it was made) and `s = make(..., displayFlags(sdk, true))`; an error from that last make goes
     to the caller as an `open` error does today.
   - Rules for the Coder: every attempt gets a fresh `ImageReader` and the one before is discarded first (never
     two displays for one chat, never a reused surface); no power-service call in this block; nothing goes into
     `screens` until the display to keep is known.
   - One stderr line when it ran, in the style of :102, with numbers only:
     `BUDDY_SHELL power group: 0 with the device-group flag, <n> without`.
   - `VERSION = 15` (:60) with the usual note, so Buddy starts this helper in place of the running one
     (`Background.java:655,664`).
   - Update the comments that describe the flags (:550-558) and `Screen.group`.
4. **Feature folder.** Planner's decisions are in `decisions.md`; the Coder appends any of its own. `docs/GUIDE.md`
   is not changed: what it says about shared-power phones (GUIDE.md:203) stays true until a device shows otherwise.

Not touched: `Background.java`, `KeepAwake.java`, `Prefs.java`, `WakeActivity`, strings, the manifest, `build.yml`,
`BuildInfo.java` (the release bump is the orchestrator's).

## Test plan

| Done-when | Proof |
|---|---|
| Cause, native options, feasibility, with sources; group and power separately | research.md, and Design above (points 1-4) |
| Repro / regression test | `ShellPowerTest` (below). The repro is the S21 FE's state as inputs: group 0 → never woken or slept → the shared-power error text |
| Smallest change, fails safely on unsupported phones | Diff is `Shell.java` + `ShellPowerTest.java` + the feature folder. `askAgain` and `mayPower` tests; code review walks the "still 0" and "second make throws" branches to a display made with today's flags |
| Security and isolation kept | `displayFlags(36, true)` is pinned to today's value; the only other value differs in bit 15 alone. No change to the token, the socket, `component()`/`pkg()` checks or `show` |
| Shared-power fallback kept, no physical sleep/wake side effects | `mayPower` tests (group 0, unreadable, latched → false). The second ask has no power call (code review). The `sharedPower` latch and its two after-the-fact checks (:435-446, :503-512) are not edited |
| Concurrent chats, cleanup | Code review: the second ask runs under the `screens` lock before the display is stored; `deviceGroup` is helper-wide so later displays match; every display not kept goes through `discard`; `close`, `releaseIdle`, `quit`, `sleepIfAllRest` unchanged in behaviour |
| Locked-screen safety | No keyguard, unlock or wake code is added; the flags that isolate the hidden screen are pinned by the test. Device check 4 below |
| Tests and Android CI | `./gradlew --no-daemon testGithubDebugUnitTest` on a build host. This phone has no Android SDK, so the proof is CI: the `apk` job (`build.yml:70`; before a PR, `gh workflow run build.yml -R nlachica/buddy-android --ref feat/058-screen-off-background`). Every check green, the reproducibility step included; verify.md quotes the run |
| Works with the screen off and locked | Device checks, pending (below). `VERDICT: PARTIAL` until observed |

`ShellPowerTest` (plain JUnit, static calls only; unit tests run with `isReturnDefaultValues`):
- `flagsAreTodaysOnes`: `displayFlags(36, true) == 0x1FD4B`, `(34, true) == 0x1FD4B`, `(33, true) == 0x3D4B`,
  `(32, true) == 0x14B`.
- `secondAskDiffersInTheDeviceGroupBitOnly`: `displayFlags(36, false) == 0x17D4B`; `(33, false) == (33, true)`.
- `groupZeroIsNeverSleptOrWoken` (the S21 FE case): `mayPower(false, 0)` false; `mayPower(false, -1)` false;
  `mayPower(true, 3)` false; `mayPower(false, 3)` true.
- `asksAgainOnlyOnceAndOnlyForGroupZero`: `askAgain(36, 0, true, false)` true; false for `(33, 0, true, false)`,
  `(36, 2, true, false)` (a phone that works is left alone), `(36, -1, true, false)` (unreadable),
  `(36, 0, false, false)`, `(36, 0, true, true)`.
- `theAppStillRecognisesTheError`: `Shell.ASLEEP.contains("sleeps and wakes")` (what `Background.java:538` matches).

**Device checks (after Nicholas authorizes a release and installs it; not a gate for the unattended run).** All
read-only; command output stays on the phone and only the facts below go into verify.md. Keep-awake and "Wake the
phone for this task" stay off throughout.

0. The new helper runs: Settings → Background mode shows it running, not an older helper (it restarts only when
   Wireless debugging is available).
1. Screen on, unlocked: a background chat opens any app. In `dumpsys display`, the `buddy-<chat>` entry only:
   group id, and whether the own-group flag is on the device. In the helper log, only the one
   `BUDDY_SHELL power group:` line.
   - Group 0 and the line says `0 ... 0 without`: the blocker is confirmed for this phone. Stop here; checks 2-4
     don't apply; check 5 still does.
   - Group other than 0: go on.
2. Schedule a background task a few minutes ahead (open MemoMind on the hidden screen and read it). Lock the phone
   with the power button and leave it face up, untouched, screen off for at least a minute before the start.
3. During the task: Nicholas watches that the screen never lights. Read-only, if he allows it during the run:
   `dumpsys power` shows the default group asleep and Buddy's group awake; `dumpsys display` shows display 0 OFF.
4. After the task: the chat shows the app opened and the screen was read (or the shared-power error, which is the
   safe failure). On picking the phone up it shows the lock screen and asks for the usual unlock.
5. Screen-on regression (whatever check 1 said): a background chat still works with the screen on; when its run
   ends the phone's screen stays on; the power button turns the screen off and it stays off.
6. Only if 2-4 passed: two background chats, one finished and one working, with the screen off: the working one
   keeps going.

## Risks

- **The second ask may change nothing.** Nothing found says Samsung treats the flag pair differently; it is the one
  untested variable, not a known cause. Then the result is the blocker, confirmed on the device.
- **A group other than 0 that still shares power.** On a build that departs from AOSP, the reported group could be
  wrong. The existing after-the-fact check then acts as it does on any phone: the phone's screen may light once
  and is put back to sleep at once (or go dark once and is relit), and the helper never sleeps or wakes a display
  again for that run (:435-446, :503-512). That one blip is existing behaviour and the only way such phones are
  detected (upstream #40); checks 3 and 5 look for it. It can repeat once per helper start.
- **Own group but apps still don't run while locked,** for reasons outside the group (maker's app freezing, the
  keyguard on this build ignoring "always unlocked"). Unknown until observed. The failure is a step error or an
  empty read; nothing reaches the physical screen.
- **`bg_shared_power` stays set** on this phone once it was recorded (`Prefs.java:89-95`). It only changes a help
  text and what keep-awake does when its switch is on, which Nicholas keeps off. Clearing it is worth doing only
  after a device shows its own group; not in this change.
- **The helper must be restarted** for any of this to take effect (version 15, needs Wireless debugging): check 0.
- **Extra display churn:** at most two extra make/discard pairs, once per helper run, each with its own reader.

## Open questions

None that block the plan. Why this phone assigns group 0 despite the flag can't be answered by reading AOSP; device
check 1 is what narrows it.

## Questions for Nicholas

1. **This change is a probe that may not fix it: ship it, or stop at the blocker?**
   - **Ship the probe (recommended).** It is small, changes nothing where it doesn't help, and is the only way to
     learn more without touching device settings. It costs you one update and the screen-off check above.
   - **Stop now.** Report "not possible on this phone without lighting the screen" from the reading alone, no code.
   - **Allow a device-state route later.** If the probe says group 0, the remaining candidate is registering a
     companion "virtual device" for the shell user. That is a device-state change you ruled out in the brief; it
     would be its own feature with its own approval and is not planned here.

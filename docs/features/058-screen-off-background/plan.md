# Plan: 058-screen-off-background

2026-12-19 (Planner, claude-fable-5-2). Revised after plan review round 1: the second ask is gone, the plan is the
blocker path. Line numbers are `app/src/main/java/app/buddy/assistant/Shell.java` at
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
4. **So the only safe route to the goal is a group other than 0,** and nothing found gets this phone one within
   the brief (alternatives below).

### Outcome: a blocker on this phone

On the evidence there is, Buddy has no safe way to give a chat's hidden screen its own power on the S21 FE. The
brief says what to do then: report the blocker, code no workaround. So this change leaves what the helper does
exactly as it is: on this phone the hidden screen is never slept or woken, and a step with the phone's screen off
answers the existing shared-power error. That is the safe failure, and it stays.

### What this plan builds

Only the regression test the brief asks for, for that safe failure. `Shell`'s display and power calls can't run in a
JVM test, so the one decision that protects the phone's screen ("may this display be slept or woken at all?") moves
into a pure static method that the two existing guards call, and a test pins it together with the error text the
app recognises. Same truth table as today; nothing else in the helper changes.

The helper's version number stays 14: its protocol and behaviour are unchanged, so the running helper is left alone.

### Why this shape

- The brief asks for an evidence-backed fix or a blocker. There is no evidence for a fix (round 1, F1).
- Smallest: a few lines in `Shell.java` with no change in behaviour, and one new test file.
- Nothing new can reach the phone's screen, its lock, its settings or its permissions.

### Alternatives considered

- **A second ask without the device-group flag (bit 15), kept when it gives a group other than 0** (this plan before
  round 1): rejected. AOSP says bit 15 does nothing without a virtual device, so nothing says it helps; and a group
  number alone would have switched on sleep and wake calls on a phone already known to differ from AOSP, where the
  helper only notices shared power after the phone's screen has lit or gone dark. It also needed a helper version
  bump (see Risks).
- **The same ask as a diagnostic inside the helper (log the group, change nothing):** not in this feature. It is
  still a release, and its result alone would not allow a fix. Option 2 under "Questions for Nicholas" is cheaper.
- **Private "never blank" display** (research route 1): rejected. Accessibility ignores it, so `read_screen`,
  TakeOver, Core mode and HiddenMute stop working there; and it is unproven on Samsung. Feature-sized.
- **Virtual device with a device display group** (route 2): rejected. Needs a companion-device association for the
  shell package, which changes device state and grants a role: a non-goal.
- **Panel off while the phone stays awake** (scrcpy's `--turn-screen-off`, `cmd display power-off 0`): rejected.
  The phone must be woken first and its touch panel stays live in a pocket: contrary to the goal.
- **Keep the screen on / Wake the phone for this task:** exist already; Nicholas ruled them out.
- **No code at all:** the brief's done-when asks for a regression test, and the rule "group 0 is never slept or
  woken" has none today.
- **Reword the error to name the group:** not needed; the app matches the text (`Background.java:538`) and the
  wording is right.

### If a later change makes a display more than once, or acts on the group (not built here)

Conditions from round 1, so they are not lost:
- A group number alone never switches on sleep or wake. Independent power needs its own observation first.
- Each attempt frees its own reader and display on a throw or a null before the next one; nothing goes into
  `screens` until the display to keep is known (F4).
- A `false` from `Display.getDisplayInfo` counts as "group unknown", which counts as shared (F5).
- A helper version bump makes Buddy replace the running helper by itself after the update (see Risks); a diagnostic
  must leave grants, settings and running chats alone (F2).

## Steps

1. **The guard as a pure decision (no behaviour change).** `app/src/main/java/app/buddy/assistant/Shell.java`:
   - `Screen.ownPower` (:79) becomes `int group` (0: the phone's own group, also when it can't be read); :564
     stores `powerGroup(...)` as it is. `powerGroup()` is not changed.
   - `static boolean mayPower(boolean sharedPower, int group)` = `!sharedPower && group != 0`, used at the two
     guards (:424 `sleepIfAllRest`, :502 `wake`) in place of `sharedPower || !s.ownPower`. In `wake()` it stays
     after the `on(s.id)` early return.
   - `ASLEEP` (:90) becomes package-private; its text is not changed.
   - `VERSION` (:60) stays 14. The flags (:552-560), `open()`, `close()`, `sleep()` and the `sharedPower` latch are
     not edited.
2. **The test.** New `app/src/test/java/app/buddy/assistant/ShellPowerTest.java` (below).
3. **Feature folder.** Planner's decisions are in `decisions.md`; the Coder appends any of its own. verify.md states
   the blocker in one line and lists the device checks as pending. `docs/GUIDE.md` is not changed: what it says about
   shared-power phones (GUIDE.md:203) stays true.

Not touched: `Background.java`, `KeepAwake.java`, `Prefs.java`, `WakeActivity`, strings, the manifest, `build.yml`,
`BuildInfo.java`.

## Test plan

| Done-when | Proof |
|---|---|
| Cause, native options, feasibility, with sources; group and power separately | research.md, and Design above (points 1-4, Outcome) |
| Repro / regression test | `ShellPowerTest`. The repro is the S21 FE's state as inputs: group 0 → never woken or slept → the shared-power error text. It pins the rule; it can't reproduce the phone |
| Smallest change, fails safely on unsupported phones | Diff is `Shell.java` (the guard lines only) + `ShellPowerTest.java` + the feature folder. The safe failure is today's, unchanged |
| Security and isolation kept | The flags, the token, the socket, `component()`/`pkg()` checks and `show` are not in the diff (code review) |
| Shared-power fallback kept, no physical sleep/wake side effects | `mayPower` test (group 0 and latched → false). No power call is added, the latch and its two after-the-fact checks (:435-446, :503-512) are not edited (code review) |
| Concurrent chats, cleanup | `open`, `close`, `releaseIdle`, `quit`, `rest` are not in the diff; `sleepIfAllRest` changes only in how its first line is written (code review) |
| Locked-screen safety | No keyguard, unlock or wake code is added; `VERSION` unchanged, so no helper hand-over, grant or setting write follows the update |
| Tests and Android CI | `./gradlew --no-daemon testGithubDebugUnitTest` on a build host. This phone has no Android SDK, so the proof is CI: the `apk` job (`build.yml:70`; before a PR, `gh workflow run build.yml -R nlachica/buddy-android --ref feat/058-screen-off-background`). Every check green, the reproducibility step included; verify.md quotes the run |
| Works with the screen off and locked | Not achieved: blocker. verify.md says so; device checks below are pending, `VERDICT: PARTIAL` |

`ShellPowerTest` (plain JUnit, static calls only; unit tests run with `isReturnDefaultValues`):
- `groupZeroIsNeverSleptOrWoken` (the S21 FE case; an unreadable group is 0 too): `mayPower(false, 0)` false.
- `aPhoneThatSharedPowerOnceIsNeverSleptOrWokenAgain`: `mayPower(true, 3)` false; `mayPower(true, 0)` false.
- `aGroupOfItsOwnIsSleptAndWokenAsBefore`: `mayPower(false, 3)` true.
- `theAppStillRecognisesTheError`: `Shell.ASLEEP.contains("sleeps and wakes")` (what `Background.java:538` matches).

### Device checks (pending for verify.md; not a gate for the unattended run)

Only with Nicholas's authorization, by him or a session he authorizes; no stage agent runs them. This change alters
nothing the helper does, so they need no new release: they confirm the blocker and the safe failure on the Buddy
that is installed, and they are the acceptance checks for any later fix.

Rules:
- **Test app:** the phone's Clock app (nothing private on it). Not MemoMind.
- Keep-awake and "Wake the phone for this task" stay off. No setting is changed, nothing is granted, the helper is
  not restarted.
- **A sample** is three read-only reads, taken from a session other than the chat under test (for example adb from
  the computer), without touching the phone:
  1. the phone's screen: `dumpsys power` (the default group's wakefulness) and `dumpsys display` (display 0's state);
  2. the lock: `dumpsys trust` (device locked for the user) and `dumpsys window` (keyguard showing);
  3. the hidden screen: in `dumpsys display`, the `buddy-<chat>` entry only: its group id and its state.
  Field names differ between builds and were not checked from here: the observer notes which field gave each fact.
  Output stays on the phone; verify.md gets only time, on/off, locked yes/no, group number, state.
- **Task progress** is separate evidence: the chat's own step results with their times (opened, read, or the
  shared-power error).
- A sample that wasn't taken is "unverified". Nothing is inferred from the samples around it; a lock screen on
  pickup says nothing about the minutes before.
- **Stop** at the first sample or glance that shows the phone's screen on, or the phone not locked, while nobody
  touched it: end the task, record it, run nothing further.

Runs:
1. **Baseline, screen on and unlocked:** a background chat opens Clock; one sample. Expected here: group 0.
2. **A scheduled start while locked:** schedule "open Clock on the hidden screen and read it" at least 3 minutes
   ahead. Lock with the power button; phone face up, untouched. Samples: before (a minute or more after locking,
   before the start), during (at least one between the start and the chat's last step; every 30 s if it runs
   longer), after (after the last step, before anyone touches the phone). Then Nicholas picks it up: it asks for the
   usual unlock.
3. **An ordinary chat that goes on across locking:** screen on and unlocked, a background chat gets a task of
   several steps on Clock (open, read, wait, switch tab, read, and so on). One sample before. Lock with the power
   button while it works. Samples during (after locking, while the chat still takes steps) and after.

Expected today: in runs 2 and 3 the first step with the screen off answers the shared-power error, the hidden
screen's group is 0 and its state follows the phone's, and every sample shows the phone dark and locked. That
confirms the blocker and the safe failure by observation. For a later fix the same runs apply, expecting the task
to finish, the hidden screen in a group other than 0 and on, and the phone dark and locked in every sample.

## Risks

- **The goal is not met on this phone.** Background app work still needs the phone's screen on. That is the result
  to report, not a defect of this change.
- **The diagnosis rests on one `dumpsys` reading (the brief) and on reading AOSP.** Why this phone answers group 0
  despite the flag is not known. Run 1 repeats the reading.
- **The guard is rewritten.** A wrong truth table would be a safety regression (a power call on a group-0 display is
  a power call on the phone's screen). The test pins all four cases; the diff is two guard lines.
- **A helper version bump is not harmless** (why there is none): about 5 s after the updated Buddy starts,
  `BuddyService.java:159` → `Background.afterUpdate` → `handOver` (`Background.java:936-947`) has the old helper
  run `pm grant ... WRITE_SECURE_SETTINGS`, ends it (every chat's hidden screen goes with it), starts the new one
  and calls `stay`, which writes `adb_enabled=1` (`Shell.java:352-356`). No Wi-Fi or Wireless debugging is needed
  for that. Any later change that needs a bump has to say so to Nicholas first.
- **After an update the old helper keeps running its old code** until it is next started. Both behave the same.

## Open questions

None that block the plan.

## Questions for Nicholas

1. **There is no safe fix for this phone on today's evidence. What next?**
   - **Close this feature at the blocker (recommended).** Buddy stays as it is: with the screen off, a background
     step fails with the clear error and nothing touches your screen or lock. This change only adds the test that
     keeps it that way. It is the one outcome the evidence supports.
   - **Also allow a one-off experiment, outside Buddy.** A throwaway program run once as the shell user makes one
     hidden display without the device-group flag, prints its group number and exits. No release, no helper restart,
     no setting, no grant, no sleep or wake call. It is a live action on the phone, so only with your OK, as its own
     small task (whether it can be built on the phone is unchecked). AOSP says the answer will be 0 again; if it
     isn't, that is a lead, not yet a fix: independent power would still have to be shown before Buddy relies on it.
   - **Allow a device-state route later.** The remaining candidate is registering a companion "virtual device" for
     the shell user. That is a device-state change you ruled out in the brief; it would be its own feature with its
     own approval and is not planned here.

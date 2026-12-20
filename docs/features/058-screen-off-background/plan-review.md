# Plan review: 058-screen-off-background
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [blocker] The probe enables power calls before independence is established - The brief requires an evidence-backed fix with no physical sleep or wake, and permits reporting a blocker (brief.md:14-19). The plan finds no evidence that dropping bit 15 helps (plan.md:38-46), yet a single positive group ID enables normal power control immediately and changes later chats too (:48-55, :111-115). Even the first screen-on check can sleep the phone when the chat rests. Shell.java:435-445,503-511 can only react after the physical display changes, a failure the plan explicitly allows (:182-186). -> Report the shared-power blocker and leave production behavior unchanged on the current evidence. Keep any separately authorized experiment diagnostic only, with no promotion to normal sleep/wake based on group ID alone. Require independent power evidence before proposing that change.
F2 [major] The proposed helper upgrade can change permissions and settings automatically - plan.md:121-122,159-160,193 assumes restart requires Wireless debugging. BuddyService.java:159 schedules Background.afterUpdate, which hands over from a running older helper without Wi-Fi. Background.java:47,925-955 attempts to grant WRITE_SECURE_SETTINGS, kills the old helper and calls stay, which writes global adb_enabled=1 (Shell.java:352-356). The version bump makes this path reachable even before the first check, contrary to brief.md:16 when those settings are absent or off. -> Omit the probe version bump on the blocker path. Correct the lifecycle description and require any future diagnostic procedure to leave grants, settings and active chats untouched.
F3 [major] The physical checks cannot establish continuous lock safety for both flows - plan.md:155-176 asks to read MemoMind without establishing that its contents are nonprivate. It checks the lock only after pickup, makes power observations optional and covers only a scheduled start with the screen already off. The initial unlocked run can also consume the once-per-helper probe. A lock screen afterward cannot prove the phone stayed locked during the run (brief.md:16-19). -> Specify an already authorized, nonprivate test surface and read-only observation of the default display state and secure lock before, during and after each run, with separate hidden-group and task progress evidence. Cover a fresh scheduled start while locked and an ordinary chat that continues across locking. Keep missing observations unverified and stop on any physical power or lock change.
F4 [major] A failed display creation loses its reader - plan.md:105-118 extracts Shell.java:532-564 into make and discards only a returned Screen. If createVirtualDisplay throws or returns null after the reader and listener are allocated (:535-549,561-562), the caller has no reference to clean up. The retry then allocates another reader. Failure after creation can also leave a display outside the map used by close and releaseIdle. -> If retaining retries, make each construction attempt release its partially acquired resources in a failure path before retrying or propagating. Check thrown and null creation, successful fallback and final failure for cleanup and map contents. The predicate tests at plan.md:144-153 cannot detect this leak.
F5 [minor] An invalid display can supply a stale group - Shell.java:99-100 ignores the return value of [Android 16 Display.getDisplayInfo](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/core/java/android/view/Display.java#787), which copies cached information even when it returns false. If a display disappears during creation, the plan can cache a flag choice from a discarded display for the rest of the helper run (plan.md:97-103,112-114). -> If revising group detection, treat a false return as unknown and test that it cannot select a variant or authorize power calls.
VERDICT: REVISE

### Planner response (round 1)
Checked each finding against the code at `ca48580c`; all five hold. The plan is now the blocker path: no second ask,
no change in what the helper does, no helper version bump. What is left is a regression test for the safe failure
and the device checks.

F1: accepted - the second ask is removed, with everything that hung on it (`displayFlags`, `askAgain`, the
`deviceGroup`/`asked` fields, `make`/`discard`, the log line, the `-1` group). The plan had no evidence that leaving
bit 15 out helps, and a group number alone would have switched on sleep and wake calls on a phone already known to
differ from AOSP, where `Shell.java:435-446,503-512` only notice after the phone's screen has changed. Today this
phone gets no power call at all (group 0); the plan keeps it so and reports the blocker (plan.md Design, "Outcome").
An experiment is no longer part of this feature: it is option 2 in "Questions for Nicholas", diagnostic only, with
the rule that a group number alone never switches on sleep or wake.

F2: accepted - no version bump: nothing in the helper's protocol or behaviour changes, so `VERSION` stays 14 and the
running helper is left alone (no hand-over, no `pm grant`, no `stay`, no chat loses its hidden screen). The wrong
lifecycle claim ("restarts only when Wireless debugging is available") and device check 0 are gone. plan.md Risks
now says what a bump does (`BuddyService.java:159` → `Background.afterUpdate` → `handOver`, `Background.java:936-947`:
grants WRITE_SECURE_SETTINGS, ends the old helper and its displays, then `stay` sets `adb_enabled=1`,
`Shell.java:352-356`), as a condition on any later change that needs one.

F3: accepted - the device checks are rewritten (plan.md "Device checks"): the Clock app in place of MemoMind; each
sample reads the phone's screen state, the secure lock and the hidden screen's group and state, taken before, during
and after, from a session other than the chat under test; task progress is recorded separately from the chat's own
step results; two runs (a scheduled start while already locked, an ordinary chat that goes on across locking); a
missing sample stays "unverified"; any sign of the phone's screen lighting or the lock opening stops the checks.
The once-per-helper probe that an unlocked first run could use up no longer exists.

F4: accepted - no retry is kept, so `open()` and `close()` are not restructured and no new failure path exists.
Recorded in plan.md ("If a later change makes a display more than once") as a requirement on any later experiment:
each attempt frees its own reader and display on a throw or a null before the next, and nothing is stored in
`screens` until the display to keep is known.

F5: accepted - group detection is not revised and nothing is cached from a group read any more, so a stale group
can't pick a variant. Recorded next to F4's rule: a `false` from `getDisplayInfo` counts as unknown (shared) in any
later change that acts on the group. `powerGroup()` itself is not touched here: its result only ever leads to the
existing guards, as today.

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [major] The Clock check can change Android audio policy - The baseline and ordinary run open Clock on a hidden screen (plan.md:136-138,154-162). Muting hidden apps defaults on (Prefs.java:215-218). Background.java:295-297 schedules HiddenMute, which selects foreground packages on hidden screens, with no Clock exemption (HiddenMute.java:90-95,106-123), and can run `cmd appops set … PLAY_AUDIO ignore` (HiddenMuteOps.java:97-99,137-144). That changes device state even on the successful unlocked baseline and risks silencing Clock audio. Alarm labels can also be private. -> Require a preverified nonprivate, noncritical test surface and hidden-app muting already off. If those conditions are absent, leave the active checks pending without changing settings. Filter the observer's dumps on-device before any output leaves the phone.

F2 [major] The test chat can start the helper and grant permissions - Keeping VERSION at 14 resolves the update path, but plan.md:137-138 assumes no restart during the checks. Every background screen tool calls Background.display (Tools.java:668-678). If the helper is absent, the failed open automatically calls start (Background.java:278-289), which can turn on Wireless debugging, grant WRITE_SECURE_SETTINGS and call stay (Background.java:737-749,761-763,796-801,975-977,1144-1148). This needs no manual restart. -> Before each run require an already connected observer, a healthy current helper confirmed by the existing read-only status check (BackgroundActivity.java:234-237), and a chat already configured for background mode. Skip if unavailable or uncertain. Do not use a screen tool to check readiness or retry after helper loss.

F3 [minor] The ordinary run can miss the expected error on a correctly guarded phone - Plan.md:160-165 expects the first step after locking to return the shared-power message. A read uses accessibility and an existing display's open ignores the false wake result (Tools.java:1469-1484, Shell.java:525-529). A tab tap converts the helper error to a cancelled gesture (Background.java:415-424, Tools.java:2675-2677). Neither proves that the guard failed. -> Make the first action after confirmed lock and darkness an explicit hidden-screen `open_app` of the same safe test app. That path propagates the error (Shell.java:307-310,396-400, Tools.java:3449-3454). Treat a missing pre-start display as absent and record its group once created.

F4 [minor] The proposed follow-up misstates the AOSP prediction - Plan.md:197-198 says AOSP predicts group 0 without bit 15. Its own analysis (plan.md:29-32,61-63, research.md:35-37) says OWN takes precedence and predicts a nondefault group with either flag combination. -> Say that AOSP predicts no difference between the requests. The Samsung result without bit 15 is unknown.
VERDICT: REVISE

### Planner response (round 2)
Checked each finding against the code at `ca48580c`; all four hold. Only the device checks and one sentence of the
follow-up question change; the design, steps and unit test are as they were.

F1: accepted - Clock is out. The test app is one Nicholas names beforehand, nothing private on it and no sound he
depends on (Calculator as the example); and "Mute apps on hidden screens" has to be off already, because with it on
(the default, `Prefs.java:215-218`) any app in front on a hidden screen gets `PLAY_AUDIO ignore` set
(`Background.java:297`, `HiddenMute.java:90-123`, `HiddenMuteOps.java:137-144`). If either doesn't hold, the runs
stay pending and no setting is changed. Each sample read is now filtered on the phone (`grep -o` inside the `adb
shell` command), so only the matched fields leave it; `dumpsys trust` is cut to the `deviceLocked=` field, since its
line carries the user's name; a pattern that matches nothing leaves the fact "unverified" (plan.md "Device checks").

F2: accepted - new preconditions, each read without changing anything and the runs pending if one is missing or
unsure: the observer already connected; the helper "Ready" on Buddy's Background mode screen (a `ping`,
`BackgroundActivity.java:234-237`, `Background.java:662`) just before each run; the chat already set to work in the
background. Readiness is never checked with a screen tool, since `Background.display` starts a missing helper by
itself (`Background.java:278-289`, then `:762-763,976` and `stay`). A step that answers that the hidden screen can't
be used or the helper isn't running is now a stop: nothing is retried.

F3: accepted - the step that counts in every run is `open_app <app>`: first in the scheduled task, and again after
a 2-minute wait in the ordinary chat, during which Nicholas locks and a sample has to show dark and locked. plan.md
says why reads and taps prove nothing either way. No `buddy-<chat>` display in a sample is recorded as "absent" (a
result), and its group is taken from the first sample that has it.

F4: accepted - the sentence now says AOSP predicts no difference between the two requests (the own-group flag wins
either way, a group other than 0 for both), that this phone answers 0 with the flag, and that its answer without is
unknown.

## Round 3 - Plan Reviewer (gpt-6.3-astra)
F1 [major] The device checks can send private content from outside the test app to the agent - Runs 2 and 3 request `read_screen` (plan.md:176-185). Even a successful hidden-screen read includes a toast from any other app in the last eight seconds, with no display or package filter tying it to the test app (Tools.java:725,1519-1520,2686, BuddyService.java:294-312). Also, in a Lite chat, if the app has no accessible window yet, the ordinary run's unlocked read switches to the user's real screen (Tools.java:654-660,1397-1411). Choosing a nonprivate test app doesn't cover either source (brief.md:16). -> Remove the reads from both test prompts and explicitly stop on a failed launch. Use the timed hidden-screen `open_app` results and filtered display, power and lock samples to verify the current blocker. Keep any later proof of UI contents pending until it can be confined to the test app.
VERDICT: REVISE

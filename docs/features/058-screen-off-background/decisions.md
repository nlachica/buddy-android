# Decisions: 058-screen-off-background
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Ask a second time without the device-group flag, only when the group reads 0
- Options: (a) no code, report the blocker from the AOSP reading; (b) drop bit 15 (`DEVICE_DISPLAY_GROUP`) for every
  phone; (c) keep today's flags and, once per helper run, when a new display reads group 0 on Android 14+, make it
  again without bit 15 and keep whichever has a group of its own; (d) a ladder of more flag variants.
- Choice: (c). The pair "own group + device group" is the one variable in Buddy's request the brief names; AOSP says
  bit 15 is inert without a virtual device, so asking without it can't cost anything, but only the phone can say
  whether Samsung treats the pair differently. (c) leaves phones that work today byte-for-byte alone, which (b) can't
  promise for non-AOSP builds; (d) has no source behind any other variant; (a) leaves the question open and any
  answer needs a build anyway. It is a probe, not a proven fix: if the phone says 0 both ways the blocker stands.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - No private display, no virtual device, no panel-off-while-awake
- Options: private "never blank" display; `VirtualDeviceManager` device display group; turning only the panel off
  while the phone stays awake (scrcpy's way, `cmd display power-off 0`).
- Choice: none of them. Private display: accessibility doesn't see it, so screen reading and everything built on it
  break (research.md), and it is unproven on Samsung. Virtual device: needs a companion-device association for the
  shell package, a device-state change and role grant the brief rules out. Panel off: the phone has to be woken and
  its touch panel stays live, contrary to the goal.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Keep the existing guards, error text and app side as they are
- Options: reword the "sleeps and wakes" error with the group; add a helper command or settings line showing the
  group; clear `bg_shared_power` when a display gets its own group; leave all three.
- Choice: leave them. The app matches the error by substring (`Background.java:538`), `dumpsys display` already shows
  the group for the device check, and clearing the pref is only worth it once a device shows its own group. The
  `sharedPower` latch and its after-the-fact checks stay untouched: they are the shared-power fallback the brief says
  to preserve. Only the two guard conditions move into a pure `mayPower(sharedPower, group)` so they can be tested.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - An unreadable group is -1, counts as shared, and is not probed
- Options: keep returning 0 on a reflection failure (then the second ask would also run on phones where the read
  itself fails); return -1 and treat only a real 0 as "ask again".
- Choice: -1. Same safety as today (unknown counts as shared), and the second ask runs only on evidence.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Plan review round 1: no second ask; report the blocker, the helper's behaviour unchanged
- Options: (a) keep the second ask and act on a group other than 0 (the entry of this date above); (b) keep it as a
  diagnostic in the helper that only logs the group; (c) no second ask: report the blocker and add only the
  regression test for the safe failure.
- Choice: (c). Replaces the first and the fourth entry above (the `-1` group went with the probe). There is no
  evidence that leaving bit 15 out helps, and a group number alone would have switched on sleep and wake calls on a
  phone known to differ from AOSP, where the helper notices shared power only after the phone's screen has changed
  (`Shell.java:435-446,503-512`). The brief asks for an evidence-backed fix or a blocker. (b) is still a release
  whose result alone allows no fix; an experiment outside Buddy is cheaper and is Nicholas's call (plan.md,
  Questions for Nicholas).
- By: Planner (claude-fable-5-2), on Plan Reviewer F1, F4, F5

## 2026-12-19 - The helper's version stays 14
- Options: bump `Shell.VERSION` as for any helper change; leave it.
- Choice: leave it. The protocol and behaviour don't change, and a bump is not harmless: after the update Buddy has
  the old helper grant WRITE_SECURE_SETTINGS, ends it with every chat's hidden screen, and the new one writes
  `adb_enabled=1` (`BuddyService.java:159`, `Background.java:936-947`, `Shell.java:352-356`), without Wi-Fi or
  Wireless debugging. The brief rules out settings changes and grants.
- By: Planner (claude-fable-5-2), on Plan Reviewer F2

## 2026-12-19 - Device checks use the Clock app and samples before, during and after
- Options: the earlier checks (MemoMind, lock looked at on pickup, power readings optional, scheduled run only); a
  nonprivate app with the phone's screen state, the lock and the hidden screen's group read at each of three
  moments, for a scheduled start while locked and for an ordinary chat that goes on across locking.
- Choice: the second. MemoMind's contents may be private, and a lock screen afterwards doesn't show the phone stayed
  locked and dark during the run. A missing sample stays unverified; any light or unlock stops the checks.
- By: Planner (claude-fable-5-2), on Plan Reviewer F3

## 2026-12-19 - Device checks run only when nothing has to be changed for them
- Options: (a) the checks of the entry above (Clock, helper assumed running, the first step after locking whatever
  it is, whole dumps read by the observer); (b) preconditions that hold already or the runs stay pending: a test app
  Nicholas names (nothing private, no sound he depends on), "Mute apps on hidden screens" off, the helper "Ready"
  on the Background mode screen, the chat already in background mode, the observer already connected; `open_app` as
  the step that counts; dumps filtered on the phone.
- Choice: (b). Replaces "the Clock app" in the entry above; its samples before, during and after stay. With the
  mute switch on (the default) opening any app on a hidden screen sets `PLAY_AUDIO ignore` for it, and Clock's
  sound is its alarms; a screen tool starts a missing helper by itself, which can switch Wireless debugging on and
  grant WRITE_SECURE_SETTINGS; only `open_app` carries the helper's refusal back to the chat; and `dumpsys trust`
  prints the user's name on the line that says locked. The brief rules out settings changes, grants and private
  content.
- By: Planner (claude-fable-5-2), on Plan Reviewer round 2, F1-F3

## 2026-12-19 - orchestrator: plan loop
- Options: run more plan rounds; accept plan.md as is; accept plan.md with round-3 F1 applied.
- Choice: accept plan.md with round-3 F1 applied. The plan's outcome (blocker on the S21 FE, `mayPower` guard
  refactor with no behaviour change, `ShellPowerTest`) is unchallenged; F1 only touches the post-release device checks.
  Coder: remove every `read_screen` request from the device-check prompts for Runs 2 and 3, say explicitly that a
  run stops on a failed launch, and verify the blocker only from the timed hidden-screen `open_app` results and the
  filtered display, power and lock samples. Leave any proof of UI contents pending until it can be confined to the
  test app. Update plan.md and verify.md to match.
- By: orchestrator (Screen-off investigation team member, claude-opus-5-5)

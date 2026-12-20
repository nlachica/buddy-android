---
type: brief
feature: 058-screen-off-background
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 058-screen-off-background

## Ask (verbatim, never edit)
Ok let's solve it then. You sure theres no native buddy setting or anything that will allow this?

## Goal
Nicholas: "I don't want it to actually jeep my phone screen on. I just want it to be able to do everything it needs to do, even when the phone screen is locked."
Find whether existing native Buddy capability can run scheduled and ordinary background app UI work with physical screen OFF and securely locked. If none, diagnose and implement smallest evidence-backed fix in Buddy. Repro: open_app MemoMind failed on the hidden screen when physical screen off with shared-power error. On Samsung Galaxy S21 FE Android 16 API 36 read-only dumpsys display confirmed Buddy hidden display group 0 despite FLAG_TRUSTED and FLAG_OWN_DISPLAY_GROUP. Inspect Shell.java flags including simultaneous DEVICE_DISPLAY_GROUP, Android 16 AOSP precedence and OEM limits, group detection, lifecycle. Use primary sources. Prioritize a safe independently powered virtual display. If no safe path, report blocker rather than code a workaround contrary to the goal.
## Non-goals
Never wake or hold on the physical screen, simulate black via overlay, dim, unlock, bypass keyguard, change device settings, grant permissions, root, access private content, or run live device actions. Leave keep-awake off. No broad power hacks. No raw phone logs. Runner handles approved branch pushes. No PR, merge, release, installation by stage agents.
## Done when
- [ ] Establish cause, native options and feasibility with sources. Check display group and power behavior separately. Repro/regression test, smallest change, fail safely on unsupported devices. Preserve security, isolation and shared-power fallback; no physical display sleep/wake side effects.
- [ ] Preserve concurrent chats, cleanup and locked-screen safety. Verify tests and Android CI. Specify safe read-only physical checks after authorized deployment with screen off before start and during task, verify still locked and dark. No claim of device success without observation.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

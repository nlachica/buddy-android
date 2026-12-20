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

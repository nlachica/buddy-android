# Decisions: 057-no-work-notice-with-glasses
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Signal for "glasses connected": Bluetooth HEADSET profile, MemoMind name
- Options: (a) a `MemoMind*` device in the HEADSET profile's connected list; (b) the OpenClaw link socket in `GlassesLink`; (c) `ACL_CONNECTED`/`ACL_DISCONNECTED` broadcasts; (d) `AudioManager` device list; (e) `GlassesAudio.Android.state()`; (f) HEADSET plus A2DP.
- Choice: (a), because it has an initial state after a Buddy restart (the proxy's list), Buddy already reads it for glasses audio, and it touches no file 056 changes. (b) is MemoMind's socket with an unverified lifetime; (c) has no initial state; (d) lists the glasses only while active; (e) mixes in the Auto setting and call state; (f) only if the device check shows HEADSET is not enough.
- By: Planner (claude-fable-5-2), on the Researcher's recommendation

## 2026-12-19 - Fail open, flag never sticky
- Options: cache a flag set from broadcast extras; read the proxy on every `WorkNotice.update()`; cache a flag recomputed from the proxy's connected list on each event.
- Choice: the recomputed cached flag. No proxy, Bluetooth off or no Nearby devices permission all mean "not connected", so the notice is posted as in fork.12. A flag set from extras could stick and hide the notice for good; a read per update is a binder call on the main thread per chat change. `connected()` retries the start itself, so a permission granted later is picked up without a restart.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Test seam: `WorkNotice.Gate`, a pure nested class
- Options: source-text checks as in 055; a one-line static `wanted(want, glasses)`; move the post/cancel/keep decision with its `shown`/`fresh` state into a pure class.
- Choice: the pure class. JVM tests can't run `update()` (ChatHub, NotificationManager), and "posts again after disconnect" depends on the dedupe state, which a one-line helper would not cover. `update()` has no other copy of that state, so the test runs the shipping logic.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Watcher in its own file, owned by BuddyService
- Options: Bluetooth code inside `WorkNotice.java`; a static helper reachable from anywhere; a small `GlassesBt` instance that BuddyService owns and hands to WorkNotice as a `BooleanSupplier`.
- Choice: the instance in a new file. It keeps Android glue out of the tested class, conflicts with nothing in 056, and is closed with the service. A static accessor has no second user yet.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Other updating notifications left out
- Options: also gate the wake-word notice, file-transfer progress and on-phone-model progress; list them.
- Choice: list them in the plan's open questions. The wake-word notice belongs to a foreground service and can't be withheld (a different fix, in `WakeService`), and whether any of the three reaches the glasses is unverified. Nicholas reported only the work notice.
- By: Planner (claude-fable-5-2)

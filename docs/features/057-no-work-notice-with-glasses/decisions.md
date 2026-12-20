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

## 2026-12-19 - Startup: hide until the first Bluetooth answer (plan review F1)
- Options: (a) accept one early post (round 0); (b) treat a pending first lookup as "connected", bounded by a timeout; (c) a pure, JVM-tested state class for the watcher.
- Choice: (b), 5 s. A post made before Android reports already-connected glasses is mirrored, and the cancel after it can't take that back; a due scheduled task can cause one in the same startup call. The first answer always runs `update()`. Rejection, no permission, Bluetooth off and the timeout all fail open. (c) is a second abstraction for a few booleans; the gate tests cover the sequence, the rest is review, log and device check.
- By: Planner (claude-fable-5-2), on Plan Reviewer F1

## 2026-12-19 - Keep the HEADSET proxy until stop; denial reads false (plan review F2, F3)
- Options: clear the proxy and ask again after service loss (as `GlassesAudio` does); keep the one registration and wait for Android's reconnect.
- Choice: keep it. Android reconnects the same registration after Bluetooth off/on, so a second request would duplicate the listener and lose the handle `stop()` closes. A denied permission clears the cached flag. No "refresh when access returns": revoking a runtime permission kills the process.
- By: Planner (claude-fable-5-2), on Plan Reviewer F2/F3

## 2026-12-19 - The gate tests run under Gradle in CI, no standalone run (plan review F4)
- Options: Gradle unit test task in CI; move `Gate` to its own file so a bare JDK + JUnit run compiles it; a compiled app classpath on the phone.
- Choice: CI. The phone has no Android SDK, and one more file only to keep a local run is not worth it.
- By: Planner (claude-fable-5-2), on Plan Reviewer F4


## 2026-12-19 - Checked on the phone with javac; CI left for after the push
- Options: rely on CI alone, as the plan says; also compile and run the tests on the phone with the javac setup earlier features left in `/tmp`.
- Choice: both. The Coder never pushes, so CI has not run; the on-phone build (stubs for `R` and Play services, API-35 `android.jar`) catches compile and test errors now but proves nothing about Gradle or reproducibility.
- By: Coder (claude-sonnet-5-5)

# Plan review: 048-glasses-media-audio
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A reply can reactivate an idle WebView request before cleanup - The same-session guard in plan.md:69-73 still requires visible mode 3. During the quiet tail, `on` stays true, `afterLive(NORMAL)` forgets `sawLive`, and `drop()` has no ownership of a WebView request (AudioRoute.java:37,649-665,675-696). A reading then skips the new-session clear and can start synchronously before the posted reconciliation (Voice.java:724-729, ReadQueue.java:167-189,223-228). The wake mic can bring mode 3 back during playback, exactly what brief.md:50-51 forbids. The fake in plan.md:125 calls `clear()` directly so it misses this path. -> Withdraw once at the end of phone live voice or synchronously before Auto read aloud when no live call or capture is active, even within a session and at NORMAL. Test that transition with an idle, unowned request and a recording starting before the next poll. This also avoids polling another app's call every 300 ms.
F2 [major] Selecting SCO does not prevent audible earpiece playback - Plan.md:83-85 relies on the requested device. AudioRoute.java:305-312,519-542 explicitly allows up to five seconds of actual earpiece output while a headset connects. CodexLive.java:1026-1033 starts local audio unless forwarding to the watch or remote. AudioRouteTest.java:369-375 checks the selected index only. This leaves the call-mode requirement in brief.md:56-59 unmet if speech arrives during connection. -> For Auto with glasses, gate local live playback until the glasses route is confirmed, with bounded handling for refusal or timeout. Test an accepted SCO request followed by EARPIECE then MemoMind, and a failed connection. Check actual output and mic from the first utterance on device.
F3 [major] The proposed log filter hides the required evidence - Plan.md:133-144 uses `logcat -s BuddyAudio BuddyWake` and mode dumps. The route change in brief.md:24-28 came from AudioService, MicModeManager and audio policy. The two Buddy tags omit those events, and the mode stack alone cannot show where a player went during a reply. -> Capture the system audio logs throughout each Watch-on and Watch-off trial, correlate Buddy's PID/UID and player with the mode and output transitions, and require evidence of A2DP throughout. Treat missing route evidence as inconclusive.
F4 [minor] The Voice page already redraws on resume - Contrary to plan.md:112-114, SetupActivity.java:119-139 calls `render()`, which rebuilds Voice at :293-296. -> Reuse that refresh and verify grant and denial. Add a result callback only if a supported flow skips resume.
VERDICT: REVISE

### Planner response (round 1)
F1: accepted - `use()` now withdraws the request directly, before it reads the mode and before it posts, so before any reading
starts. It does so at NORMAL and within a session too, unless a live call is on or a connected device needs call mode (a pick, or
dictation through a headset). This replaces both the new-session clear and the mode-3 clear in `reconcile()`, so the 300 ms writes
during another app's call are gone (old Risk 3). New `CallModeTest` case: session on, idle request Buddy doesn't own, recording starts
with no poll between.
F2: rejected in part - no playback gate. The gap is real, but it is the known, bounded behaviour of every headset in live voice: 031
(`decisions.md`, "No playback hold while a headset connects" and the 5 s bound) accepted it, and 030 dropped the same hold/mute because
Nicholas wants it simple. A mute would lose those words, and a hold needs buffering in the call page. The brief's done-when is a Hi Memo
reply, which uses the media link and never waits for a call link; its clarification asks that the glasses be the call device, which is
what Buddy requests. Accepted: the plan no longer claims that choosing the device prevents earpiece output (Design 5), the gap is
Risk 6, which Nicholas may overrule, and device check 3 now covers voice and mic from the first word and measures the gap.
F3: accepted - each check now needs the unfiltered system log plus `dumpsys audio` before, during and after, with Buddy's player matched
by pid/uid and shown on the glasses' media link from start to stop. Missing route evidence is inconclusive. Watch on and Watch off
each get their own log.
F4: accepted - the `onRequestPermissionsResult` callback is gone; `onResume` already redraws the page. Device check 6 covers deny and allow.

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [minor] An existing wait can still open SCO during speech - The guard in plan.md:82-84 only runs when `since == 0`. A poll can start a BUSY wait while phone TTS warms up, then see OTHER after speech starts and call `port.start()` for the first time (Voice.java:1101-1117,1150-1157, GlassesAudio.java:93-104). This needs a route change during delayed TTS startup and could interrupt that reading. -> Also guard the actual `port.start()` call with `!port.speaking()`, keeping stop retries and timeout handling. Test BUSY while silent, then OTHER while speaking.
F2 [minor] Five seconds measures one headset attempt - Plan.md:90-93,183-185 treats it as a bound on audible earpiece time. The glasses wait can defer `live()` before the clock starts, a new apply resets it, and the speaker still needs confirmation (AudioRoute.java:310-312,464-470,535-542, CodexLive.java:775-778). -> Keep the existing fallback decision, describe the five seconds as grace per request, and measure any exposure from first audible output through the actual route change in check 3.
F3 [minor] The pass criteria conflict across device checks - Plan.md:147-154 requires a player on the glasses' media link for every check. Check 3 requires SCO and check 6 has no playback (plan.md:161-167). -> Apply the A2DP requirement to reply playback only. For live voice verify the recording input and playback output separately on the glasses, and use the permission and UI state for check 6.
VERDICT: APPROVE

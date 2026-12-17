# Code review: 047-glasses-audio-first
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] Switching from Arctis to Auto can block the glasses for the entire Settings sample - `AudioRoute.java:456-465,668-682`. With both headsets connected, pick Arctis, let its call link come up, then tap Auto during the sample. `SetupActivity.java:1186-1190` stops speech and immediately queues a new sample. Buddy still holds Arctis, so `GlassesAudio.java:172` reports BUSY. The wait returns before `drop(am)`, and the queued sample counts as speaking (`Voice.java:1150-1151`), so the idle poll cannot release the link either. A fake-port run of PICKED → BUSY for 3 s → OTHER made zero switch attempts. The timeout releases the sample to the old order. -> Before waiting for a **non-live** Auto reading, release Buddy's previous communication route when it is no longer wanted. Keep live calls and other apps' links protected. Test Arctis sample → Auto without an intervening finish, with BUSY clearing only on release, then one switch and one playback on READY.

F2 [minor] A failed stop can cancel another session's recognition - `GlassesAudio.java:78-82,108-113`. If the final stop fails, `reset()` leaves `dangling` set. A fake-port run with start true and every stop false through timeout and reset made another stop on the next session's first BUSY check, before checking ownership. [Android 16 HeadsetService](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/android16-release/android/app/src/com/android/bluetooth/hfp/HeadsetService.java#878) redirects a stop to the active device. This needs a failed cleanup and a later recognition session, which can be interrupted even with its link up. -> Make the final best-effort stop in reset clear the retry flag unconditionally. Extend the failed-stop test through timeout, reset and a subsequent BUSY check with no extra stop.

F3 [minor] A rejected headset proxy request leaves every session waiting - `GlassesAudio.java:141-157`. The code sets `asked` before calling [getProfileProxy](https://developer.android.com/reference/android/bluetooth/BluetoothAdapter#getProfileProxy(android.content.Context,android.bluetooth.BluetoothProfile.ServiceListener,int)) and ignores its false error result. Without a registered listener there is no callback to clear the flag. Even with the paired glasses off, every new Auto session can now wait three seconds until process restart. -> Assign the return value to `asked` and fall back immediately on rejection. Verify a later request can succeed.

F4 [minor] Every poll repeats Bluetooth work on the main thread - `GlassesAudio.java:133-140,159-172`. Even with the proxy open, every 300 ms the code reads every bonded device's name, then fetches the connected list twice when a switch is needed. The bonded scan only decides whether to request the proxy. -> Move that scan inside the first-request branch, break on the first match, reuse one connected list for detection and BUSY, and use `!AudioRoute.auto(c)` for the duplicate pick check.

Checks run against `main...HEAD` at `8c1b652`. The 046 speech and version changes came from the `origin/main` merge. All 89 tests in `AudioRouteTest`, `GlassesAudioTest` and `ReadQueueTest` passed for each flavor in a temporary JDK 17 harness using Android 35 and test stubs, with an unrelated API 36 notification call omitted in the temporary copy. The strings XML parsed. Full Android CI and the two-headset playback checks in both connection orders remain unverified.

VERDICT: REVISE

### Coder response (round 1)
- F1: fixed in the fix commit. While the voice waits (`reconcile`), Buddy's own old route is dropped through `drop(am)` when
  `AudioRoute.releasing(applied, other, live, want)`: something applied, no other app's call, no live call, Auto wants nothing.
  The link closes, BUSY clears, one switch, one playback. Test: `AudioRouteTest` (releasing). The full Arctis→Auto sequence
  runs only on a device (CI-only here).
- F2: fixed in the fix commit. `reset()` makes its one best-effort stop and clears `dangling` either way. Test:
  `aFailedStopIsNotCarriedIntoTheNextSession`.
- F3: fixed in the fix commit. `asked = getProfileProxy(...)`; a rejection returns AWAY and the next ask tries again.
  Android side only (CI-only).
- F4: fixed in the fix commit. The bonded scan is inside the first-request branch and stops at the first match; one connected
  list serves detection and BUSY; the pick check is `!AudioRoute.auto(c)`.

Tests not run here: `javac` doesn't start on this phone (PaX) and there is no Gradle. CI-only.

## Round 2 - Code Reviewer (gpt-6.3-astra)

F1 [minor] A restored Watch choice can leave headset-button dictation on the phone mic - `HeadsetMic.java:49,66-69`, `AudioRoute.java:173-175,402-411,420-425`. Restore a GitHub backup with Watch selected on F-Droid and press the voice button with only MemoMind connected. The missing watch link makes Auto effective, so HeadsetMic skips its previous microphone request. Even with the glasses already active, the F-Droid harness returned an empty capture key for saved `watch` and `7:MemoMind One-DFB3` for Auto with the same devices. Neither path requests the glasses mic. This requires the stale pick and clears when the user selects Auto. -> Treat a saved Watch with no link as Auto when resolving capture for the glasses. Test that case alongside a real Watch pick, which should still leave the microphone alone.

All four round 1 findings are resolved at `db47ada`. A temporary simulation combining the release check, glasses state machine and reading queue held BUSY until release, then made one start, one stop and one playback on READY in each flavor. All 91 tests in AudioRouteTest, GlassesAudioTest and ReadQueueTest passed per flavor under JDK 17 with Android 35 and test stubs. The temporary build omitted one unrelated API 36 notification call. The strings XML parsed. Full Android CI and playback on the phone with both headset connection orders remain unverified.

VERDICT: APPROVE

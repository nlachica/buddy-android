# Verification: 057-no-work-notice-with-glasses

Verifier (claude-opus-5-5), 2026-12-19. Branch head 96fa5f06; CI ran on d9440a47, and `git diff d9440a47..96fa5f06` touches only `code-review.md`, so the run covers all code.

| Done-when item | Evidence | Result |
|---|---|---|
| Unit test: WorkNotice posts nothing while the glasses are connected, posts again after they disconnect | `WorkNoticeTest.postsNothingWhileGlassesAreConnectedAndAgainAfter` (POST, then CANCEL on connect, KEEP for every chat change while connected, POST on disconnect), plus `startupLookupThenGlasses`, `startupLookupWithoutGlasses`, `withoutGlassesItBehavesAsBefore`. They run the shipping `WorkNotice.Gate`: `update()` has no other post/cancel state (`WorkNotice.java` diff removes `shown`/`fresh`). Ran in CI [run 50567710547](https://github.com/nlachica/buddy-android/actions/runs/50567710547): `> Task :app:testGithubDebugUnitTest` executed, `BUILD SUCCESSFUL`. Also passed on the phone (Coder) and for the Code Reviewer (25 tests, JDK 17). | PASS |
| Builds, all tests pass, reproducible APK | Run 50567710547 (and 50567242573), both on d9440a47: jobs `apk` and `helper-tests` success, incl. `testGithubDebugUnitTest`, `:wear:testDebugUnitTest`, release APKs, "Check the F-Droid APK is reproducible". | PASS |
| Other notifications unchanged; 055's setLocalOnly kept | Diff vs base 8e50d11c: Java changes only in `WorkNotice.java` (gate for ID 11), new `GlassesBt.java`, `BuddyService.java` (field, constructor arg, `glassesBt.stop()` in `onDestroy`). No other notification code touched. `.setLocalOnly(true)` still at `WorkNotice.java:110`; the existing `onlyWorkNoticeRequestsLocalDelivery` test passes. | PASS |
| Comes back after disconnect (runtime signal) | `GlassesBt` recomputes from the HEADSET proxy's connected list on every `ACTION_CONNECTION_STATE_CHANGED` and runs `workNotice.update()` on a change; no permission / Bluetooth off / service loss read as not connected (fail open). Code read here and traced by the Code Reviewer (startup with/without glasses, timeout, denial, BT off/on, stop while off). Not exercised on hardware. | PASS (code), device pending |
| Device check: glasses on, phone locked, Hi Memo reply while another chat works stays on the glasses | Needs the fork release installed and Nicholas wearing the glasses; not possible in this unattended run (no phone actions allowed). Steps below. | PENDING (Nicholas) |

Scope: the diff holds nothing the brief/plan doesn't call for (the GUIDE.md line is plan step 3). Plan review F1-F4 and round-2 F1 are resolved in plan.md / decisions.md; code review round 1 F1 (stale CI note) is fixed by this file.

VERDICT: PASS (all checkable items; the device check stays pending for Nicholas after release)

## Device check after the release is installed

1. Glasses on and connected, phone locked, one chat working in the background. Say a Hi Memo request. The reply appears on the glasses and stays; *Working in the background* never shows on the glasses.
2. Glasses still connected: the phone's shade shows no *Working in the background* while a chat works; the bubble and Sessions screen show it and can stop it.
3. Switch the glasses off (or disconnect them in Bluetooth settings) while a chat works: the notice appears on the phone within a few seconds. Switch them on: it goes. Then the same with the phone's Bluetooth switched off and on again.
4. Right after the update installs with the glasses connected, `adb logcat -d -s BuddyGlassesBt` shows "asked" and then "glasses connected (N ms after asking)"; *Working in the background* did not show on the glasses.
5. If a reply is overwritten: before toggling anything, note the title of what covered it and the latest `BuddyGlassesBt` line (`adb logcat -d -s BuddyGlassesBt`). No "glasses connected" means the HEADSET signal or the Nearby devices permission; *Working in the background* while connected means the gate or wiring; another title is another notification (see the plan's open questions).

# Verification: 062-glasses-clear-idle

## Coder checks on the 0.1.2 candidate

| Done-when item | Evidence | Result |
|---|---|---|
| Startup, repeat idle and expiry | `node --test glasses/test/*.test.mjs` on Node 24.22.3 passed all 46 tests. The recording display starts with a bordered secret and a third label. Startup and reply/note expiry replace only IDs 2 and 1, clear the mirror and echo the phone version after both writes. Repeated idle adds no writes. | Pass |
| Recovery and safety | The suite holds each label, fails either idle write, rejects spaces and generic fallback, checks fixed warnings, two 1 s delays, suppressed clicks, empty-cursor recovery and later successful blanking. | Pass |
| Wake and reconnect | Tests cover a late response, aborted GET, duplicate wake, timeout, wake during either label or retry, a pending POST, unchanged idle/page redraw, failed refresh, local message replay and narration echo. | Pass |
| Leaving idle and active views | Tests check one authenticated click, listening, unsolicited reply and approval, restored geometry, privacy placeholders, page turns, pairing, off, network and failed-start screens. | Pass |
| Phone behavior | Recompiled this checkout's `Glasses.java` and `GlassesTest.java` in an isolated copy of the 056 Java 17 harness with Android stubs and existing dependency classes. JUnit 4.13.2 passed 63 tests including `aReplyAndANoteExpire`. | Focused pass |
| Plugin package | Built in a disposable copy with the three pinned files from SDK `72cf1d8`. `bash glasses/build.sh` checked all three hashes. `python3 -m zipfile -t glasses/out/buddy-glasses.mmpkg` passed (6 entries, 16,666 bytes). The generated manifest matches the source after permission ordering and the files map. ID `app.buddy.glasses`, version `0.1.2`, entry `index.html`, bridge 2.0 and unchanged permissions. All five payloads matched the folder byte for byte and their generated SHA-256 entries. | Pass |
| Android CI | Java 21 failed to mark a memory page executable here. Java 17 reached Gradle but found no Android SDK. The orchestrator owns the branch workflow run and revision. | Pending |
| Physical MemoMind One | No device actions taken. See checks below. | Pending |

### Studio probe

Headless Chromium 156.0.8078.79 loaded the built `plugin.js` and `buddy.js`. A local SDK adapter routed display writes and event subscriptions through pinned `StudioRuntime.dispatch` and `CanvasDeviceRenderer`. Storage and phone responses were simulated. This exercised both plugin event callbacks outside Desktop Studio and the installed bridge.

- The active reply had 3,939 green pixels. Disconnect retained all 3,939. After simulated expiry, reconnect sent an empty-cursor paged GET with no cached redraw. Idle wrote a space on ID 2 then ID 1, both with zero border and radius. The canvas had **zero green pixels** and the companion status was empty.
- One simulated primary single delivered one event with the idle version. Listening wrote IDs 1 then 2, restoring body border 1 and radius 8, for 4,228 green pixels.
- With unrelated ID 3 present, the complete idle canvas matched an ID-3-only reference byte for byte (257 green pixels). Suspend/resume forced the same idle version through both writes again. The reference still matched, the next poll echoed idle and one subscription remained throughout.
- Separate injected `RUNTIME_CLOSED` and `RUNTIME_REPLACED` failures each stopped the loop after one attempted write.

### Scope and merge note for 060

Coder changes pass `git diff --check dbf1664d`. The full diff against main still flags one pre-existing trailing space in the protected brief at line 14. Changes are confined to the plugin, its tests, guides and 062 feature records. No generated package or SDK files are tracked.

Retain 060's page-fit rulers, calibration and tests when combining branches. Keep the 062 upgrade paragraph in both guides and drop any advice to keep 0.1.1 and skip import. Import **0.1.2 once** for blank idle. Feature 060 needs no plugin change.

### Physical checks still needed

After the combined rollout, check matching-code pairing and legibility, paired startup, 60-second reply and 10-second note expiry, header and corners, and one click from blank with the phone locked. Try unsolicited replies, approvals over replies, manual and narrated turns, notifications, wake and reconnect before and after expiry. Check for stale text, missed events, accidental talk and interference with other apps while running 060's calibration. Record the bridge version and any fallback warning without personal text. A visible generic fallback fails the blanking check. A disconnected display or unsuccessful write can leave pixels until recovery.

VERDICT: PARTIAL

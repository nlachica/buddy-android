# Research: 057-no-work-notice-with-glasses

## 2026-12-19 (Researcher, claude-sonnet-5-5)

Java paths are relative to `app/src/main/java/app/buddy/assistant/`.

## Summary

- One gate in `WorkNotice.update()` is enough: when glasses are connected, make `want` null. The existing path then cancels ID 11, and reposts it once the gate opens (`WorkNotice.java:70-78`). Something must call `update()` on connect and disconnect; today only chat, control and pause changes do (`BuddyService.java:120,881,937,1042`).
- Recommended signal: **a Bluetooth device named `MemoMind*` connected on the HEADSET profile** (`GlassesAudio.glasses(name)`, `GlassesAudio.java:58-61`). The phone links the glasses as HFP + A2DP + SPP (`docs/features/039-glasses-app/research.md:47`).
- The OpenClaw link is a poor signal. It is a socket MemoMind opens to Buddy (`GlassesLink.java:97-128`), tracked in a private set that also holds one-off SSE POSTs. How long MemoMind keeps it open is unverified. Mirroring does not depend on it.
- The Buddy plugin's long poll and pairing token are worse: the plugin is optional, and `Glasses.paired()` only means a token exists in memory (`Glasses.java` `paired`/`forget`).
- Do not use `AudioManager` device lists: Android lists the glasses' audio output only while they are the active device (`docs/features/048-glasses-media-audio/research.md:32-35`).
- Bluetooth needs `BLUETOOTH_CONNECT` (Nearby devices) on Android 12+ (`Events.java:267-270`). Without it the gate cannot see the glasses, so fail open (post as today). Whether it is granted on Nicholas's phone is unverified.
- The only foreground-service notification is the wake word's (`WakeService.java:126`). It reposts when its text changes between listening and paused (`WakeService.java:336-371`), and another app taking the microphone pauses it. It could reach the glasses during a Hi Memo turn (unverified) and cannot simply be withheld: open question.
- "Glasses connected" includes connected but not worn, so the notice is also absent from the phone then. Stop remains in the bubble and Sessions screen (brief).
- JVM tests cannot run `WorkNotice` against real Android (`app/build.gradle.kts:101`, `isReturnDefaultValues`), so the done-when test needs a small pure seam.

## Repo map

- `WorkNotice.java:48-112`: builds the name list, dedupes on `shown`/`fresh`, posts or cancels. The 15 s `recheck` for outside sessions is at lines 67-68 and should keep running while gated. `remove()` sets `gone`.
- `BuddyService.java:65,120-122`: constructs `WorkNotice`, adds it as a ChatHub listener, first `update()`. `:134-141` registers receivers; `:482-501` unregisters and calls `workNotice.remove()`.
- Existing Bluetooth code to copy from:
  - `GlassesAudio.java:120-190` (`Android` port): HEADSET profile proxy, `getConnectedDevices()`, name match, `SecurityException` handling. It is private to audio routing and mixes in the Auto setting and call state, so `state()` must not be reused as the signal (returns PICKED/AWAY for unrelated reasons).
  - `HeadsetMic.java:30-58`: another HEADSET proxy.
  - `Events.java:65-88`: registers `ACL_CONNECTED` with `RECEIVER_EXPORTED` on API 33+, because Bluetooth broadcasts come from the Bluetooth app. No disconnect receiver exists.
- A small hook: a BuddyService-owned watcher that holds the proxy (`onServiceConnected` gives the initial state, e.g. after a Buddy restart) and listens for `BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED`, then calls `workNotice.update()`. The proxy arrives asynchronously, so one early post before it connects is possible.
- Manifest already declares `BLUETOOTH_CONNECT` and legacy `BLUETOOTH` up to API 30 (`app/src/main/AndroidManifest.xml:32-33`).
- Tests: `app/src/test/java/app/buddy/assistant/WorkNoticeTest.java` (source and resource checks; keep them passing). `GlassesAudioTest.java:199-202` covers the name match.
- Build and test: `./gradlew --no-daemon testGithubDebugUnitTest` (CI line: `.github/workflows/build.yml:70`).

## Other notifications that update during a run

| Notification | Source | Updates during a run | Note |
|---|---|---|---|
| Wake word (foreground service) | `WakeService.java:126,365-393` | Only when its text changes (listening, paused for call, paused for mic) | Only with "hey buddy" on. Not tied to chats |
| Control chip | `ControlIndicator.java:99-125` | Posted when phone control starts | Brief says leave unchanged |
| Linux file transfer progress | `LinuxFiles.java:470-487` | Repeatedly | Only during a transfer |
| On-phone model preparing | `WarmUp.java:295-309` | Repeatedly, with percent | Only with an on-phone model |
| Waiting list | `Waiting.java:176-199` | When the list changes | Not a progress notice |
| Live call | `CodexLive.java:375-386` | Posted for a call | Uses a chronometer, no periodic repost seen |
| Completion, approvals, auto-wait, pause, schedules, rules | `KeepAwake.java:100-145`, `Triggers.java`, `AutoPause.java:180` | One-off | Brief says leave unchanged |

The accessibility service (`BuddyService`) posts no foreground notification of its own (`rg startForeground` finds only `WakeService.java:126`).

## Prior art

- 055 added `setLocalOnly(true)` and left the device check pending (`docs/features/055-local-work-notice/verify.md`). Nicholas's report in `brief.md` shows MemoMind mirrors the notice anyway.
- Android: [`BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED`](https://developer.android.com/reference/android/bluetooth/BluetoothHeadset#ACTION_CONNECTION_STATE_CHANGED) requires `BLUETOOTH_CONNECT` on API 31+; [`BluetoothAdapter.getProfileProxy`](https://developer.android.com/reference/android/bluetooth/BluetoothAdapter#getProfileProxy(android.content.Context,%20android.bluetooth.BluetoothProfile.ServiceListener,%20int)) gives the already-connected devices. `BluetoothManager.getConnectedDevices` supports GATT profiles only, so it does not work here. (From API knowledge; pages not re-fetched.)
- Upstream issues: `gh search issues --repo ghorbelhamdi/buddy-android glasses notification` returned `[]`.

## Constraints and risks

- `adb`/`dumpsys` show no device from this Linux, so nothing was checked on the phone. MemoMind's mirroring rules (ongoing, local-only, per-channel, per-app settings) are unverified.
- HEADSET can be disconnected while the glasses are still linked for mirroring (MemoMind's own BLE/SPP link), e.g. if "Calls" is turned off for the device in Android settings (unverified). The device check should confirm the signal with the glasses on.
- `ACL_CONNECTED/DISCONNECTED` alone gives no initial state after a restart and also fires for any transport, so it is weaker than the profile state.
- A sticky "connected" flag would hide the notice for good. Read the proxy's connected list on each change, and treat proxy loss or a missing permission as not connected.
- Register the receiver exported on API 33+ and unregister in `onDestroy`; close the profile proxy too.
- Feature 056 is in flight on `feat/056-narration-paging`. Keep the change to `WorkNotice`, a new small file or helper, and a few `BuddyService` lines.

## For the Planner's open questions

- Should the wake-word notice be addressed? Not the same fix: a foreground service must show a notification. Options are `setLocalOnly` (MemoMind evidently ignores it, per 055) or not reposting on pause text changes while glasses are connected. Suggest listing it and checking on the device first.
- Should file-transfer and model-preparing progress also be gated? They share the risk and are rare.

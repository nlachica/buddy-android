# Plan: 048-glasses-media-audio

`J` = `app/src/main/java/app/buddy/assistant`. Line numbers are from `4850129`.

## Goal

With Audio device = Auto and MemoMind glasses connected, with or without the Watch, Hi Memo replies and read aloud play
**on the glasses**, never on the phone's earpiece. Done when: a Hi Memo reply plays in the glasses; logcat shows no mode 3
and no EARPIECE for Buddy's playback; the new rules have unit tests; CI is green. When Buddy does use call mode (live voice,
dictation), the call device must be the glasses' own, voice and mic, never the earpiece (Nicholas, 2026-12-17). A missing
Nearby devices permission must be shown, not skipped silently.

Non-goals: moving read aloud to the call link; a new way to choose the active headset; changes to the wake word's microphone,
the watch rules, or a device picked by hand; a version bump or release.

## Design

### What really happens (read from the phone's `dumpsys audio` and logcat, 2026-12-17)

Android keeps each app's call-mode request until that app withdraws it or its process dies. While the app plays or records
nothing as a call, the request is **idle** and `getMode()` reads NORMAL. Once the app records with `VOICE_COMMUNICATION`,
the request counts again. Buddy left such a request behind:

| Time | Event |
|---|---|
| 01:51:31 | `setMode(MODE_IN_COMMUNICATION) from package=app.buddy.assistant` (pid 32336) |
| 01:51:55 | `setMode(MODE_NORMAL) from package=android`: Android found it idle. Buddy never withdrew it; it was still in the "Mode owner stack" (`Active: false`) after the 10:23 test |
| 10:23:13.69 | The reply starts as `USAGE_MEDIA` on device 1243, the glasses' media link. **Correct so far** |
| 10:23:13.73 | The wake word's microphone opens with `VOICE_COMMUNICATION`, as it does whenever Buddy speaks |
| 10:23:14.24 | `setMode(MODE_IN_COMMUNICATION) from package=android … by pid=32336`: the old request counts again. No call device is set, so the reply moves to device 2, the earpiece |
| 10:23:29.64 | Back to NORMAL, 6 s after that microphone last closed |

The 04:03 test shows the same mode change with no call-link event at all, and 047's switch could not run then (no
permission). So:

- **047's switch is not the cause.** Its four call-link openings during the reply are a symptom: while the wake microphone
  opened and closed, `getMode()` flickered to NORMAL while Android still routed to the earpiece. 047 read that as "the glasses
  aren't active". The first "active after 307 ms" had no call-link event, so it was probably the wait for Android's headset service.
- **The ChatGPT voice is not the cause.** Its players are `USAGE_MEDIA`, and no `setMode` call came from Buddy during the reply.
- **The glasses' call device does exist.** Android listed it from 10:22:07, when they reconnected; they were
  gone from 04:06:48 until then. `buddy_settings audio_device` now offers `7:MemoMind One-DFB3`, and a phone call at 10:28:02
  was routed to them (`bt_sco_hs`).

**The bug in our code:** `AudioRoute.dropMode()` (`J/AudioRoute.java:667`) withdraws only when `getMode()` reads
IN_COMMUNICATION, then forgets that it owns the request. If the request is idle at that moment, the withdrawal is skipped
for good. Which code path made the 01:51 request isn't in the log any more (`AudioRoute`, or the WebView of a live call, in the
same process), so the fix covers both.

### The fix

1. **Withdraw without asking `getMode()`.** A small class `J/CallMode.java` replaces the `ownMode` flag:

   ```java
   /** Buddy's request for call mode. Android keeps it until withdrawn and getMode() hides it while idle: never ask getMode() here. */
   final class CallMode {
       interface Port { void set(int mode); boolean live(); }   // AudioManager.setMode, CodexLive.on()
       void take()    // set(IN_COMMUNICATION), own = true
       boolean own()  // for ownsMode()
       void drop()    // if own: clear()
       void clear()   // unless live(): set(NORMAL), whoever in this process asked; own = false either way
   }
   ```

   `setMode(MODE_NORMAL)` withdraws only the caller's own request, so a phone call or another app's call isn't touched. In a
   live call the WebView owns the mode, so nothing is withdrawn then, as today.

2. **Call it where a request can be left behind** (`AudioRoute`):
   - `dropMode()` becomes `callMode.drop()`.
   - `finish()`, the end of each voice session: `callMode.clear()`.
   - `use()`, when no session is on (`!on`) and no live call is on: `callMode.clear()` **before** it reads the mode. An old
     request then can't pass for another app's call (`other`).
   - `reconcile()`, when Auto wants nothing and `mode` is IN_COMMUNICATION and `!other`: `callMode.clear()` after `drop(am)`.
     This is the brief's guard: a reply right after a live call, in the same session, isn't left on the earpiece.

3. **047's switch never starts while a reading plays.** `GlassesAudio.Port` gets `boolean speaking()` (`Voice.phoneSpeaking()`).
   In `waiting()`, just before a new try begins (`since == 0`): if `speaking()`, return false. A try under way finishes as
   today, and the next reading asks again. So no call link opens in the middle of a reply.

4. **Read aloud stays on the media link.** Android already played the reply on the glasses there, with better sound and no
   connection wait. With the request gone, the wake microphone alone doesn't move playback: at 10:23:13.7 the player stayed
   on the glasses until the mode changed.

5. **Call mode uses the glasses, voice and mic.** This needs no new code. Once the glasses are the active headset, `liveDevice()`
   and the capturing `want()` choose their call device by name, and the live rule never uses the earpiece. 047's `AudioRouteTest`
   covers it; a device check confirms it.

6. **Missing permission.** Pure rule `AudioRoute.nearbyMissing(auto, allowed, glassesUsed, devices)`: Auto is in effect, Nearby
   devices is not allowed, and either Buddy's glasses feature is in use (`Glasses.on`, or a Hi Memo key `GlassesLink.KEY` exists)
   or a listed device has a MemoMind name. People without glasses see nothing new. When true, on Android 12+:
   - Settings → Voice → Audio device shows one more line. A tap opens Android's own dialog (`requestPermissions` with
     `SetupState.asked(BLUETOOTH)`, as `CheckActivity:201` does).
   - `buddy_settings audio_device` adds the same fact to its `now:` answer.

   Text: "Buddy doesn't have Android's Nearby devices permission, so it can't put your glasses ahead of another headset. Tap to
   allow it." The existing help text already gives the path through Android's settings, for when Android no longer shows the dialog.

Side benefit: the wake word no longer pauses itself as "call" while Buddy speaks ("paused: call" eight times in that reply).

Alternatives considered:
- Drop 047's switch: doesn't fix this (04:03), and brings back the Arctis problem.
- Read aloud over the glasses' call link: call quality and a 1-3 s connection wait, to work around a mode we don't want.
- `setPreferredDevice` on the glasses' output: not available for Android's text-to-speech or the WebView voice.
- Wake microphone without `VOICE_COMMUNICATION`: gives up echo cancelling, and the old request stays.
- Only delete the `getMode()` condition in `dropMode()`: misses a request left by the WebView.

## Steps

1. **`J/CallMode.java` and `CallModeTest.java`**: the class above, not used yet.
2. **`J/AudioRoute.java`**: replace `ownMode` with `callMode` in `reconcile()`, `dropMode()`, `ownsMode()` and `finish()`; add the
   `clear()` calls in `finish()`, `use()` and `reconcile()`. `ownsMode()` keeps its meaning for `AutoPause` and `ManualMic`.
3. **`J/GlassesAudio.java`, `GlassesAudioTest.java`**: `Port.speaking()` and the rule in `waiting()`.
4. **Permission**: `AudioRoute.nearbyMissing` (pure, plus a `Context` version), the line in `J/SetupActivity.java` (about `:1204`;
   `onResume` doesn't redraw this page, so `onRequestPermissionsResult` calls `render()`), the sentence in `J/SettingsTool.java` (`:402`), the string in
   `res/values/strings.xml` (the audio device strings are English only), `AudioRouteTest`.
5. **Docs**: README "Audio device Auto" (`README.md:127`) and `docs/GUIDE.md:125`: one sentence each, that Settings says when
   the permission is missing and asks for it.

## Test plan

Unit tests run in CI only (no Gradle on the phone): `testGithubDebugUnitTest`, through `gh pr checks`.

| Done-when | Proof |
|---|---|
| No mode 3 in a reply | `CallModeTest`, with a fake Android that keeps the request, reads NORMAL while it is idle, and counts it again when a `VOICE_COMMUNICATION` recording starts. **The bug:** `take()`, idle, `drop()`, recording starts → mode stays NORMAL |
| Requests left by others | Same fake: a request not taken through `CallMode` (the WebView's), then `clear()`, recording starts → NORMAL |
| Live call untouched | `live()` true: `drop()` and `clear()` set nothing, and `own()` is false after; a later `clear()` with no live call withdraws |
| No needless writes | `drop()` without `take()` sets nothing |
| No call link mid-reply | `GlassesAudioTest`: `OTHER`, `BUSY` or `PENDING` while speaking, with no try going → false, no start; speaking ends → the next ask starts the switch; a try under way isn't cut short by speaking |
| Order after the switch | Every existing `GlassesAudioTest` and `AudioRouteTest` case passes; the only edit is the fake port's new method, default false |
| Permission shown | `nearbyMissing`: true for Auto + not allowed + glasses in use, and for a listed MemoMind; false when allowed, with a pick in effect, or with no sign of glasses |
| CI green | `gh pr checks`: every check, both flavors |

**Device checks, pending for verify.md** (they need the released app and Nicholas; `VERDICT: PARTIAL` until done). Read the
results with `dumpsys audio`, sections "Mode owner stack" and "phone state", and `logcat -s BuddyAudio BuddyWake`.
1. Glasses on, Watch connected, "Hey Buddy" on, screen on: a Hi Memo reply of 10 s or more plays whole on the glasses. No
   `setMode(MODE_IN_COMMUNICATION)`, no player moved to the earpiece, no "paused: call".
2. **The trigger:** first dictate for more than 10 s, then make a short live call and end it. After each, the mode owner stack
   has no Buddy entry. Then check 1 again.
3. Live voice with the glasses on: voice and mic are on the glasses (`bt_sco_hs`), not the earpiece.
4. Watch disconnected: check 1 again.
5. Glasses and Arctis both connected, Arctis active: a reply waits for the switch, then plays whole on the glasses (047's check 1).
6. Nearby devices off: the line shows in Settings, and a tap opens Android's dialog.

If check 1 still shows mode 3, the same log names who asked for it.

## Risks

1. **That NORMAL also withdraws an idle request comes from how Android's AudioService works (from memory, source not re-read);
   it isn't tested on this phone.** Supporting evidence: at 22:19:31 and 22:19:39 on 2026-12-16 Buddy's own NORMAL ended its active requests on this phone. Check 2 tests the idle case.
2. **A live call's teardown:** `clear()` can run just before or after the WebView sets NORMAL itself. Both ask for the same thing.
3. **Another app's call that starts during a reading** makes `reconcile()` repeat a withdrawal that changes nothing, every
   300 ms until the reading ends.
4. **A headset that connects mid-reading** keeps the rest of that reading; the glasses are taken back at the next one. On F-Droid,
   a reply queued behind a playing one can stay on that headset too.
5. **The old request lives in the running Buddy process.** Installing the new version restarts Buddy and clears it. Until then,
   restarting Buddy should also bring replies back to the glasses, until the next leftover request.

## Open questions

None.

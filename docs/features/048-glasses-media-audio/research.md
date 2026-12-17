# Research: 048-glasses-media-audio

## 2026-12-17 (Researcher, claude-sonnet-5-5)

`J` = `app/src/main/java/app/buddy/assistant`. Base: branch tip `278b64c` (047 shipped as fork.7). No logcat access from here:
the log facts below are the brief's, not re-verified.

## Summary

- **047's own trick is the main suspect for the earpiece.** `GlassesAudio.waiting()` calls `startVoiceRecognition(glasses)` then
  `stopVoiceRecognition` in the same call (`J/GlassesAudio.java:98-100`). That opens and closes an SCO (call) link. The brief's log
  shows playback on A2DP, then moving to EARPIECE "prev BLUETOOTH_SCO_HEADSET" when SCO closed, and 5 "glasses active" lines in one reply.
  `waiting()` is asked at the start of every reading (`J/WatchVoice.java:146`, `J/Voice.java:728`) and every 300 ms poll tick
  (`J/AudioRoute.java:201`), and READY is re-evaluated each ask: it re-tries whenever state is `OTHER` (`J/GlassesAudio.java:98`).
- **Who sets MODE_IN_COMMUNICATION (3) is not proven.** Buddy's own `setMode(3)` happens only in `AudioRoute.reconcile` when `want(app)`
  is non-empty (`J/AudioRoute.java:490-492`); under Auto that is only while `Voice.capturing()` (dictation, 031), so not for a Hi Memo reply
  (unverified: `want()` body not read to the end; check `AudioRoute.java:~380-420`). Other candidates, all in the Buddy process
  (logcat `pid(<Buddy>)`): (a) Chromium in the WebView, see next bullet; (b) the `WakeMic` `AudioRecord(VOICE_COMMUNICATION)` opened "while Buddy speaks"
  (`J/WakeMic.java:11,23`; an AudioRecord does not itself set the mode, unverified on Samsung); (c) the SCO link itself on Samsung (callguard is a Samsung log).
  Plan must have the Verifier/Coder log `AudioManager.getMode()` at each step, or accept a cause-independent guard.
- **ChatGPT voice (`CodexSpeech`) is a WebRTC page** (`RTCPeerConnection`, local silent track, remote track played in an `<audio>`;
  `J/CodexSpeech.java:404-440`). Chromium sets MODE_IN_COMMUNICATION when it opens an **input** stream whose `effects != NO_EFFECTS`
  and no other input stream exists, and restores MODE_NORMAL when the last input stream closes
  (`media/audio/android/audio_manager_android.cc` ~L789-823 and `AudioManagerAndroid.java` `setCommunicationAudioModeOn`, L267-330, chromium main, fetched 2026-12-17).
  The page does not call `getUserMedia` (grep: only `CodexLive.java:1006` does), and its send track comes from `createMediaStreamDestination`,
  so whether Chromium opens an input stream for it is **unverified**. The Chromium *output* path has no mode change in that code. Live voice
  (`CodexLive`, getUserMedia, `AudioRecord VOICE_COMMUNICATION` `CodexLive.java:843`) is the known mode-3 user; AudioRoute already says "the WebView sets and resets the mode itself" (`J/AudioRoute.java:489`).
- **No per-player route API reaches every player.** TTS (`USAGE_ASSISTANT`, `J/Voice.java:820`) has no `setPreferredDevice`; ElevenLabs
  uses `MediaPlayer` (`J/ElevenLabs.java:374`, which has `setPreferredDevice`); ChatGPT voice is a WebView `<audio>` (no hook). Repo
  grep: `setPreferredDevice` is used nowhere; `getAudioDevicesForAttributes` only for reading (`AudioRoute:114`, `:643`, `GlassesAudio:166`).
  (047 research already noted this: `docs/features/047-glasses-audio-first/research.md` Repo map, "Read aloud players".)
- **Android lists the glasses' A2DP output to apps only while it is the active A2DP device** (047 decisions: with the Arctis active,
  Android doesn't list the glasses at all; `docs/features/047-glasses-audio-first/decisions.md`, "Make the glasses the phone's active headset").
  Per the brief, `getAvailableCommunicationDevices` shows only the phone's two devices now (glasses SCO missing). So `setPreferredDevice` to a
  glasses A2DP `AudioDeviceInfo` can only work when the glasses already are the active A2DP sink; otherwise the device isn't in `getDevices(OUTPUTS)`. (Partly unverified: AOSP behavior, not tested.)
- **Making a BT device the active A2DP sink without SCO:** `BluetoothA2dp.setActiveDevice` is hidden/system (brief). Public routes found in the repo:
  none besides `startVoiceRecognition` (also used in `J/HeadsetMic.java:49`) and `setCommunicationDevice`. `MediaRouter2`/`BLUETOOTH_SCAN` was rejected in 047 (decisions).
  Not found: any other public API (unverified; no web check done beyond Chromium source).
- **Simplest candidate (for the Planner, not a design):** if 047's switch is dropped, glasses-alone already worked through Android routing
  ("Glasses alone work through Android's routing today", 047 decisions, `Read aloud keeps the media link...`); the problem case is another sink
  (Arctis / Watch) being the active A2DP device. With the Watch connected as AudioSource (not a sink, per brief) it should not take media.
- **Permission gap is silent today:** `GlassesAudio.Android.state()` returns `AWAY` when `!Events.bluetoothAllowed(c)` (`J/GlassesAudio.java:116`),
  and `bluetoothAllowed` is `checkSelfPermission(BLUETOOTH_CONNECT)` (`J/Events.java:267-270`). The Settings text only says "this needs Android's Nearby devices permission" (`res/values/strings.xml:1581-1582`); no request, no state shown.
  An existing request path: `ChatActivity.askEventPermission(true)` (`J/ChatActivity.java:3352-3355`), and `SetupState` maps `BLUETOOTH` -> `BLUETOOTH_CONNECT` (`J/SetupState.java:157`).

## Repo map

- `J/GlassesAudio.java` (207 lines): pure state machine (`PICKED/AWAY/PENDING/BUSY/READY/OTHER`, `SWITCH_MS=3000`; `waiting()` `:78`,
  `reset()` `:107`) + `Android` port (`state()` `:122`; `start/stop` `:174-190`). Unit test: `app/src/test/java/app/buddy/assistant/GlassesAudioTest.java`
  (and `AudioRouteTest.java`); CI-only, no Gradle on the phone (`docs/features/032-hey-buddy-wake-word/verify.md:4`, per 047 research).
- `J/AudioRoute.java` (717 lines): `waiting(Context)` `:182-190` creates `GlassesAudio`; `use()` `:~345` marks a voice session; `reconcile()` `:~468-500`
  (waiting gate first; `setMode(3)` `:491`, `ownMode=true`); `dropMode()` `:665-672` restores MODE_NORMAL only if `ownMode`, not in live voice, and mode is still 3;
  `poll` `:674-695`, `finish()` `:697-715` (calls `glasses.reset()`). `ownsMode()` `:~438` is read by `AutoPause:149` and `ManualMic:1004`.
  `releasing()` `:451` lets go of Buddy's old route while waiting.
- Reading path (046): `GlassesLink` -> `Voice.speak` (`J/Voice.java:~710-730`: `AudioRoute.use`, then `ReadQueue` via `WatchVoice.speak` if `AudioRoute.waiting(c) || link || WatchVoice.active()`) -> `WatchVoice.Port.phoneBusy()` `:145` (`Voice.phoneSpeaking() || AudioRoute.waiting(app)`) -> `here()` `:149` -> `Voice.here` `:755` -> `CodexSpeech.speak` or TTS (`:820`) / ElevenLabs.
- `J/CodexSpeech.java`: page `:404-440`; `WebView` `:154-157` (`setMediaPlaybackRequiresUserGesture(false)`); no `AudioManager` use in the file (grep).
- `J/HeadsetMic.java:49`: `startVoiceRecognition` for dictation; skips when glasses are first (`glassesFirst` `:68`).
- Mic users: `WakeMic` (VOICE_COMMUNICATION while speaking), `MicServer` (VOICE_RECOGNITION `:179,399`), `CodexLive` (VOICE_COMMUNICATION `:843`), `SpeechRecognizer` (`Voice.java:283`).
- Setting text: `res/values/strings.xml:1581,1582` (`setup_audio_device_info[_watch]`), now-line `setup_audio_device_now` `:1584`, shown in `SetupActivity.java:1195-1210` with `autoTick` at `:171`; `buddy_settings` key `audio_device` at `J/SettingsTool.java:382`.

## Prior art

- Chromium mode switch: `AudioManagerAndroid::MakeAudioInputStream` sets communication mode for input streams with effects, restored on last input close
  (https://chromium.googlesource.com/chromium/src/+/main/media/audio/android/audio_manager_android.cc, fetched 2026-12-17). WebView's version in the phone is unchecked.
- 047 (shipped fork.7) is the origin of the voice-recognition switch; its decision log records "Not yet proven on this phone" (`docs/features/047-glasses-audio-first/decisions.md`). 048's brief now shows it did switch (`glasses active after 307 ms`) but the stream still ended on the earpiece.
- 031 chose A2DP for read aloud on purpose, call link only for dictation (`docs/features/031-headset-route/decisions.md`, cited in 047 research).

## Constraints and risks

- Closing SCO after `stopVoiceRecognition` makes Android re-route; brief log: A2DP -> EARPIECE (prev SCO). Any approach that opens SCO then closes it mid-reply risks the same.
- `getAvailableCommunicationDevices` lacks the glasses (brief), so `setCommunicationDevice` is not a way to reach them from here.
- `waiting()` runs on the main-thread poll (300 ms) and re-tries `start/stop` while state is `OTHER`: five switches in a 17 s reply (brief). Each is an SCO open/close.
- A mode-restore guard must respect: ringing/other app's call (`other`), live voice (WebView owns mode), and `ownMode` bookkeeping (`dropMode` only restores when `ownMode` is true, `AudioRoute.java:665-672`). A guard for a mode Buddy didn't set through `setMode` (e.g. Chromium's) is not covered by `ownMode`; `AutoPause:149` treats mode 3 as own only with `liveUntil` or `ownsMode()`.
- Android 12+ only (`Build.VERSION.SDK_INT < 31` returns early, `AudioRoute:183`); F-Droid build shares this code (047 decisions: "Readings wait for the switch in both builds").
- Hi Memo: Nicholas tests with the glasses on; Watch4 is also connected (AudioSource+Handsfree) and must not capture media.
- BLUETOOTH_CONNECT was missing until ~10:20 per brief; both failed tests means permission alone is not the cause.

## Answers to open questions

None (Planner has not written `## Open questions`). Questions the Planner should settle, from the facts above:
1. Cause of mode 3 (Chromium vs SCO vs WakeMic): add a one-shot diagnostic (log `getMode()` + `getCommunicationDevice()` per `waiting()` ask and per reading start) or guard regardless.
2. Whether dropping the voice-recognition switch is safe: it is when no other A2DP sink (Arctis) is active; 047's own decision says glasses alone play through Android routing.

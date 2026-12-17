# Research: 047-glasses-audio-first

## 2026-12-17 (Researcher, claude-sonnet-5-5)

`J` = `app/src/main/java/app/buddy/assistant`. `SDK` = MemoMind SDK clone at `/tmp/mm039/repo` (see 039 research).
HEAD `e25ceb5`; main has 046 (`dbd7a02`, `GlassesLink` speaks Hi Memo replies; release fork.6).

## Summary

- Auto's order lives in one pure function, `AudioRoute.pick(saved, savedHere, headset, watch)` (`J/AudioRoute.java:101-105`):
  saved pick here, else a headset (returns "" = Android's own routing), else Watch, else "". There is no glasses step; a
  connected glasses A2DP output counts as just another `headset()` type (`:68-81`), so Android chooses among them (latest wins).
- Callers of the order: `target()` `:134` (read aloud, via `WatchVoice:136`), `liveTarget()` `:147` + `livePick` `:143`
  (`LiveWatch:453`), `autoNow()` `:161` (Settings note, `SetupActivity:167`), `androidNow()` `:155`, `liveDevice()` `:192`
  (phone live call's communication device), `want()` `:380` (dictation under Auto). Each needs the glasses step, or the
  glasses lose in that path.
- The only forcing mechanism in the code is `AudioManager.setCommunicationDevice` plus `MODE_IN_COMMUNICATION`
  (`reconcile` `:428-467`, `live` `:475`); `setPreferredDevice` is not used anywhere (`grep`). It takes a device from
  `getAvailableCommunicationDevices()`, which lists the glasses as the **SCO (Handsfree)** device, not A2DP. Header comment: it
  "also moves media (read aloud) and the recognizers' input along" (`:24-27`). So a picked glasses already works through
  the existing pick path (key = `"<type>:<productName>"`, `key()` `:177-183`, type 7 = BLUETOOTH_SCO). A plain A2DP route is not forceable.
- A picked device (e.g. 031's LS2) already gets this treatment; the new feature = "Auto resolves to the glasses' SCO key
  when a glasses device is connected", i.e. make `want()` (or a new step before it) return the glasses key for read aloud and
  live voice too, not only while capturing. Cost: read aloud over SCO is call-quality (031 chose A2DP for read aloud on
  purpose: `docs/features/031-headset-route/decisions.md`, "Over a whole session, read aloud would lose A2DP quality").
- "On" signal: connected over classic Bluetooth is what Android shows. No worn state is available to the phone app
  cheaply: the glasses firmware has `wear_det` in status and `gm_plugin.h:459` `wearing()`, but that is the glasses-side C plugin API
  (`SDK:GlassSDK/include/gm_plugin.h:458`, `SDK:GlassSDK/docs/DEVICE_BUSINESS_PROTOCOL.md:52`); the phone web plugin API
  lists only `button`, `imuGesture`, `connection` events (`SDK:PhoneSDK/docs/web-plugin/developer-guide.md:453-460,486-496`). No
  worn event for a web plugin found. Decision for the brief: **connected = on** (unverified whether the glasses drop the
  classic link when folded or in their case).
- Identify glasses by name prefix `MemoMind` on `AudioDeviceInfo.getProductName()` (case-insensitive; the existing keys already
  use the product name). Needs no new permission: `choices()` / `want()` already read these names; manifest has BLUETOOTH_CONNECT
  (`app/src/main/AndroidManifest.xml:32`). `getProductName` of a BT device is its name (alias); name can be empty or hidden: existing code has the same exposure (`label()` `:324-337`).
- Existing tests are pure: `AudioRouteTest` covers `headsetTypes`, `headsetIn`, `autoOrder`, `pickedDevice`, `liveDevice`, `livePick`, `want`
  (`app/src/test/java/app/buddy/assistant/AudioRouteTest.java:24-380`). Fixtures `COMM/COMM_N/OUT/OUT_N` model LS2 plus the watch's SCO. CI-only
  (no Gradle on the phone, `docs/features/032-hey-buddy-wake-word/verify.md:4`).
- Docs to update: README fork bullet "Audio device Auto" (`README.md:127`), GUIDE glasses line (`docs/GUIDE.md:125`, currently tells
  Nicholas to pick the glasses by hand because "with Auto, another headset … can take it"), AGENTS.md has no Auto-order text. Spike S7 in 039 is
  the origin: Auto picked the Arctis (`docs/features/039-glasses-app/decisions.md:89`).

## Repo map

- `J/AudioRoute.java` (682 lines), the whole feature.
  - `choices(c)` `:55`: Auto, then `getAvailableCommunicationDevices()` (API 31+), then Watch. Glasses SCO already appears (name "MemoMind One-DFB3").
  - `headset(type)` `:68`: wired, USB, A2DP, hearing aid, BLE (26, 27). Not SCO ("a call-only link gets no media").
  - `headsetIn(routed, connected)` `:91`: API 33 `getAudioDevicesForAttributes(USAGE_ASSISTANT, SPEECH)` answer wins, else any connected headset = UNNAMED.
  - `pick` `:101`, `target` `:134`, `livePick` `:143`, `liveTarget` `:147`, `autoNow` `:161`.
  - `liveDevice` `:192`: saved device if connected; else a headset's call device (SCO with same product name as a connected media output via `mediaHeadset` `:210`, or wired/USB/BLE); else speaker; never the earpiece. `liveAttempt` `:220`, refusal handling `:226-229`.
  - `want(saved, capturing, comm, commName, out, outName)` `:380`: Watch -> ""; Auto while capturing -> SCO of a connected media headset; else saved. Instance `want(Context)` `:398` passes `Voice.capturing()`.
  - `reconcile` `:428`: mode NORMAL -> `setMode(IN_COMMUNICATION)`, `setCommunicationDevice(d)`; if refused remember in `refused`; `drop` `:625`. `poll` `:641` ends after 1.5 s quiet. `use()` `:344` is called when voice starts (`Voice.java:168, 724, 951, 1114`).
  - `live()` `:475`: phone live call always forces a device (030), Auto = headset call device, so a connected glasses SCO is already picked for live if it is the first listed headset-like device; with Arctis too, list order decides (no priority).
- Read aloud players: TTS with `USAGE_ASSISTANT` (`J/Voice.java:818-820`), ElevenLabs `MediaPlayer` (`J/ElevenLabs.java:374`), ChatGPT voice in a WebView (`J/CodexSpeech`). None sets a preferred device; all follow Android's routing (and the communication device while in call mode).
- UI/readers: `J/SetupActivity.java:167` (Auto note "now:"), `:1181` (device list); `J/SettingsTool.java:388-405` (`buddy_settings` audio device read incl. `audioNow`); `J/VoiceBar.java:109, 294` (picker); `J/HeadsetMic.java`, `J/AssistActivity.java:39` and `J/Glasses.java:452` (skip `HeadsetMic.start` when `picksInput`).
- Glasses code: `J/Glasses.java`, `J/GlassesLink.java` (OpenClaw gateway; `GlassesLink` speaks replies since 046), no audio-device logic in either.
- Watch precedent: 033 gated Auto's watch step on worn state asked from the watch (`docs/features/033-watch-worn-audio/decisions.md`: gate in `Link.find`, pick() untouched, 30 s cache). Not available for the glasses.

## Prior art

- Android: `setCommunicationDevice` is the documented way to route a call/voice session to a Bluetooth SCO device; it takes effect with a mode (Android docs, AudioManager API 31+; already relied on in 001/016/031 research). A2DP media output follows the system's latest-connected policy; apps can only influence it with `AudioTrack/MediaPlayer.setPreferredDevice` for their own player (unverified for TTS `TextToSpeech`: no per-engine preferred-device API; unverified here, see risks).
- MemoMind audio doc: speak = phone audio source -> native HFP/SCO route; A2DP is "a different native route", and a web plugin has no way to force HFP (`SDK:GlassSDK/docs/AUDIO_PROTOCOL.md:7, 203-243`). Meaning the glasses intend HFP for assistant speech and the host (Buddy) must supply the routing: that is `setCommunicationDevice`.
- 016/031 research set today's order and the 031 "dictation takes the headset's SCO" precedent: `docs/features/016-audio-auto-priority/research.md`, `docs/features/031-headset-route/decisions.md`.
- 046: `GlassesLink` calls `Voice.speak` for Hi Memo replies, so that path ends in the same routing (`git show dbd7a02`).

## Constraints and risks

- **Which mechanism per path**: read aloud (media): only `setCommunicationDevice(SCO)`+call mode moves it to the glasses over another A2DP headset; Android alone picks the latest headset. Live voice: `liveDevice` already forces a communication device, so only its choice rule needs a glasses-first step. Dictation: `want()` already uses the headset SCO while capturing, but picks the **first** matching SCO (Arctis or glasses), so it needs the same glasses-first rule.
- **SCO quality and latency**: read aloud on the glasses over HFP is narrowband/mono and takes about 1-3 s to bring the link up (LS2: 2.7 s, `docs/features/031-headset-route/decisions.md`, grace constants `AudioRoute.java:37`). The glasses speaker may only support HFP for assistant audio anyway (`AUDIO_PROTOCOL.md`).
- **Whether the glasses' A2DP output works for media at all is unverified**: the dumpsys says AudioSink is a profile (`039/research.md:47-48`). If A2DP works and Auto only needs to prefer it, the simpler step could be on API 33 `getAudioDevicesForAttributes`, which can't be forced either, hence SCO.
- **A refusal/slip loop**: SCO that fails (glasses asleep, a link that never connects) goes through `refused`/`liveRefused` and falls back (`:454, 226`); read-aloud path has no 30 s grace, `reconcile` just drops. Test the "glasses connected but off" case on device.
- **Connected vs on**: the phone sees the classic link; whether it stays up when glasses are folded/in the case is unverified. If it stays, Auto would send speech to glasses not on the face. No cheap worn signal for the phone.
- **Name match**: prefix "MemoMind" on product name; a user-renamed device would not match (name is the BT alias) (unverified how Android reports the alias vs the original name).
- **Call mode side effects**: while Buddy holds IN_COMMUNICATION, volume follows the call stream and other apps' media duck/route over SCO; `ownMode`/`dropMode` handle teardown (`:633`). Applying it for all read aloud would be a behaviour change for glasses owners only; keep non-glasses behaviour identical (done-when: "Glasses disconnected: behaviour identical", pick-order tests).
- **Watch worn rule (033) stays**: glasses step goes before it; watch only if no glasses.
- **F-Droid**: `AudioRoute` is shared by both flavors; Watch is github-only (`WatchVoice.link()`); the glasses step must not depend on it.
- API < 31: `use()` returns (`:345`); only Android's own routing there, so the feature is API 31+ only (same as picks).

## Answers to open questions

None: `plan.md` has no `## Open questions`.

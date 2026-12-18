# Research: 050-glasses-phone-voice
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-17 (Researcher, claude-sonnet-5-5)

## Summary
- Only caller to change: `GlassesLink.java:633`, `if (msg.kind == Bubble.Kind.BUDDY) Voice.speak(app, words);`. Errors and status phrases are not spoken (`:628-635`).
- `Voice.speak` (`Voice.java:711-730`) then picks: github build always takes `WatchVoice.speak` -> `ReadQueue` (`link != null`, `:727-728`); otherwise `here()`, which chooses ElevenLabs / ChatGPT / phone by `voice_output` (`:755-773`). Both paths need the phone-only choice.
- `ReadQueue` already supports it: an item with `chatgpt=false, own=false` uses the phone engine on the phone (`Voice.routed`) and on a picked watch (`ReadQueue.java` `quiet`/`readHere`/`watch`). Only `WatchVoice.speak` (`WatchVoice.java:91-95`) derives those flags from `voice_output`.
- The non-queue path is `phoneSpeak(c, clean)` (`Voice.java:775-807`, private), which already uses the pinned `phone_speech_engine` or the system default (`:871-878`).
- **Reply text does not stream.** `ChatHub.add(BUDDY)` gets whole text blocks (`ChatHub.java:2305-2323`); `buddy-run` forwards only `thinking_delta` from `stream_event` and drops text deltas (`linux/buddy-run` `stream_claude`, ~lines 898-925); Codex is sent on completion (`:1091`). First-sentence speech would need changes in `buddy-run`, `ChatHub` and the listener. The brief's fallback (speak when the text arrives) is the small option, and it is when `Voice.speak` already runs.
- The measured "first text 42.13" is 6.07 s after 36.06, which matches the "working" status phrase (`GlassesLink.java:475-479`, 6000 ms), not the reply (inference; `first text` logs any `reply.text`, `:425`). The reply probably arrived shortly before end 44.49.
- Latency left after the change (none measured): engine cold start, language detection thread (`Voice.java:962-1000`), a glasses route switch of up to 3 s (`GlassesAudio.SWITCH_MS`, `:28`), and `ReadQueue`'s 300 ms poll while `phoneBusy()` (`WAIT_MS`).
- Tests run only in CI: `javac` fails on this phone ("Failed to mark memory page as executable ... PaX").

## Repo map
- `GlassesLink.Phone.Turn.onMessage` `GlassesLink.java:622-635`: the glasses speak call. `deliver` `:557-595` is where a question arrives (possible engine warm-up point).
- `ChatHub.add` `ChatHub.java:3059-3061`: the normal read-aloud skips `ses.watch` chats, which GlassesLink sets (`GlassesLink.java:615`). So glasses replies are spoken once, by GlassesLink.
- `Voice.java`: `speak` 711; `here` 755; `phoneSpeak` 775; `initPhoneTts` 809; `say` 951 (`QUEUE_ADD`, `AudioRoute.use`); `routed` 1091; `submitRouted` 1106; `stopSpeaking` 1159.
- `WatchVoice.java`: `speak` 91; `Phone.tts` -> `Voice.routed`, `Phone.here` -> `Voice.here`, `phoneBusy` = `phoneSpeaking() || AudioRoute.waiting` (~110-155).
- `ReadQueue.java`: `speak(text, chatgpt, own, quiet)` is the 4-argument entry; FIFO, one reading at a time.
- Setting: `phone_speech_engine` `SettingsTool.java:555-575` -> `Prefs.ttsEngine` `Prefs.java:1225`; its help says it "reads when the phone's own voice speaks". `voice_output` = `Prefs.speechEngine`, `Prefs.java:1213`. Changing either calls `stopSpeaking` (`SettingsTool.java:494-495`).
- Tests: `app/src/test/java/app/buddy/assistant/ReadQueueTest.java` (fake `Out`), `SpeechEngineTest.java` (Voice statics), `GlassesLinkTest.java`. JUnit 4, `isReturnDefaultValues = true` (`app/build.gradle.kts:101,109`), no Robolectric listed.
- Build/test (CI, `.github/workflows/build.yml`): `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`.

## Prior art
- 046 added the speak call (`docs/features/046-glasses-speak/brief.md`).
- 047/048 decisions: readings wait for the glasses switch in both builds; read aloud stays on the media link (`docs/features/047-glasses-audio-first/decisions.md`, `048-glasses-media-audio/decisions.md`). Keep going through `Voice`/`ReadQueue` so these still apply.
- Smallest shape seen in the code (for the Planner to judge): a `Voice.speak` variant with a phone-only flag that passes `chatgpt=false, own=false` to the queue, or calls `phoneSpeak` when not queued.

## Constraints and risks
- Keep `speak`'s guards: main-thread repost, `listening()` skip, `spoken()`, `SpeechPause.begin`, `AudioRoute.use` (`Voice.java:712-724`).
- With a picked Watch the reading goes to the watch (not quiet); phone-only then means the phone engine's audio streamed to the watch (`Voice.routed` with a sink).
- A reading already playing from another chat (cloud voice included) delays the glasses one in the queue path. In the unqueued path (F-Droid), `phoneSpeak` would not wait for a ChatGPT/ElevenLabs reading and could overlap it (`Voice.java:728-729`).
- Cold engine: `TextToSpeech` is created on first use (`Voice.java:794-801`); with `voice_output=chatgpt` it has usually never been started, so the first Hi Memo reply pays its init. `phoneSpeak(c, null)` starts it without speaking (`:1102`). Init time unmeasured.
- "Offline" depends on the installed engine and voice; Buddy passes no network/offline option (`Voice.java:954,1117`). Which engine Nicholas's phone uses was not checked (unverified).

## Answers to open questions
- None: `plan.md` has none yet. The brief's streaming question: not possible without new text-delta plumbing (see Summary).

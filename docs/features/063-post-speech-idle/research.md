# Research: 063-post-speech-idle
<!-- Researcher writes here. Sources on every claim. -->

### 2026-12-20 · 2.9.0-fork.14

Snapshot `ecc6a647` over release `7e5dea9a` (`git log -2 --oneline`). Java paths below omit `app/src/main/java/app/buddy/assistant/`, tests omit `app/src/test/java/app/buddy/assistant/`.

## Summary

- Hi Memo forces queued phone-engine speech. Typed read-aloud uses the selected voice. Both tag only live public BUDDY messages in the saved Glasses chat with a paged pairing. Hi Memo can target another chat (GlassesLink.java:658–687,747–771, ChatHub.java:3114–3119, Glasses.java:243–247).
- Android audible `onDone(id)` confirms playback of **one utterance**. Submission, synthesis to file and range callbacks have different meanings ([Android listener](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener), Voice.java:1137–1145,1193–1206).
- Forced chunks share one Reading. The final chunk satisfies `base + text.length() == reading.clean.length()`. Even a rejected final chunk can reach `finish(null)` (WatchVoice.java:94–110, Voice.java:1055–1065,1122–1134,1206).
- Successful playback without usable ranges currently becomes a manual paging outcome. Neither `Reading.logged` nor `Shown.completed` proves successful playback (Voice.java:1127–1133, Glasses.java:471–499).
- The 60-second rule appears separately in expiry, approval coverage and view rendering. Both automatic and deliberate turns write `turnedAt` (Glasses.java:144–146,311–328,458–466,541–548,713–718).
- A same-turn append replaces Shown and can retain the earlier speaking message. A final chunk for that message need not end the displayed answer (Glasses.java:279–304,383–387, ChatHub.java:3116–3119).
- The queue watchdog covers one active item. Stop discards waiting items without callbacks. Cloud phone playback can outlast its queue item (ReadQueue.java:16,168–198,245–253).
- Plugin 0.1.2 already blanks explicit idle and refreshes on wake. A feature-branch push alone does not trigger Build (glasses/plugin/buddy.js:15–18,31–44,119–143, docs/GUIDE.md:132,153, .github/workflows/build.yml:3–8).

## Repo map

**Voice entry points and callbacks**

- Hi Memo `deliver` handles Core and spoken answers first. Turn sets `chat.watch` to suppress ordinary speech. Only the OpenClaw response is truncated to 3,000 characters. Plugin talk uses `sendTalk(text,true)` and matching `spokenRun`. Typed answers require read-aloud or a spoken run, outside live calls, helpers and watch runs. Speech dispatch precedes display listener notification (GlassesLink.java:652–687,747–771, Glasses.java:1016, ChatHub.java:398–413,3114–3119).
- `Voice.speak` skips listening and empty cleaned text. Forced, route-waiting, linked or already queued speech enters WatchVoice. Only forced voice disables both cloud choices and splits at the engine limit, retaining UTF-16 offsets. GitHub Gradle includes WatchLink, local build.sh omits it (Voice.java:720–746, WatchVoice.java:51–63,94–116, app/build.gradle.kts:52–58).
- `register` maps read IDs to Tap. TAPS only logs start. `end` removes the ID immediately, invalidating queued ranges, then posts generation-checked work to main. No completion timestamp crosses that handoff. `Req.failed` also ends a part. `dropRouted` invalidates the generation and skips queue completion (Voice.java:1061–1066,1094–1145,1210–1219).
- Quiet cloud calls `here` and ends immediately. Direct `say` uses unregistered buddy IDs. Watch synthesis closes a stream with no Reading attached. Separate played, refused and broken events end, retry on phone or abandon respectively (Voice.java:771–790,977–981,1047–1052, ReadQueue.java:106–135,227–273, app/src/watchlink/java/app/buddy/assistant/ReadStream.java:94,149, wear/src/main/java/app/buddy/assistant/wear/ReadAloud.java:181–187).

**Display and timing**

- `Real.look` installs a listener on first use. `heard` clears on a new ordinary USER message, matches live message identity and preserves manual takeover on live appends. Expired appends advance `earliest`. `fill` rejects changed history and hides private text (Glasses.java:123–152,279–304,332–359,905–935).
- `settle` defers pending replies through thinking/cards and shifts clocks on uncover. A matched multi-page range can reveal early. A card can disable following while speech continues. Manual turns require the current key and version. Automatic final pages retain a 1.5-second talk guard after echo (Glasses.java:311–329,424–467,687–718,841–845).
- View priority is listening, card, thinking unless revealed, 10-second note, reply, idle. `changed()` wakes polls. Unchanged versions wait up to the remaining poll or `expiresIn + 5` ms with 300 ms look spacing and 25 s polls. Logical expiry and a physical redraw can differ (Glasses.java:35–43,202–207,541–554,814–855, glasses/plugin/buddy.js:48–76).
- Guide timing and manual checks currently describe 60 seconds per reveal/turn (docs/GUIDE.md:149–153, glasses/README.md:30,105–111).

**Regression and build references**

- `GlassesTest.FakePhone.time` supports nonzero synthetic time. Existing cases exercise echoes, appends, manual takeover, expiry, cards and privacy (GlassesTest.java:60–79,890–897,1098–1259,1391–1513). SpeechEngineTest.java:44–186 drives register/range/end with inline and held executors. ReadQueueTest.java:182–246,552–603 covers watchdog, cancellation and chunk bases.
- Baseline `node --test glasses/test/*.test.mjs` → 46 passed, 0 failed. CI also runs `bash linux/test/run.sh`, `bash tools/upstream-sync-test.sh` and `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` (.github/workflows/build.yml:19–26,70). Java, CI and physical checks for 063 remain (unverified). Branch-only scope and live-device exclusion are in brief.md:15.

## Prior art

- `git log -3 --format='%h %cs %s' -- app/src/main/java/app/buddy/assistant/Voice.java` shows forced voice in b509791f (2026-12-17), queued ranges and abandonment in b786bd94, then live tags in 848592dd (2026-12-19).
- Android compile SDK 36, minimum 30 (app/build.gradle.kts:18–22). [TextToSpeech.speak](https://developer.android.com/reference/android/speech/tts/TextToSpeech#speak(java.lang.CharSequence,int,android.os.Bundle,java.lang.String)) queues asynchronously. [UtteranceProgressListener](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener) documents multithreaded callbacks, onDone for playback or file completion (API 15), onStop for interruption/flush (23) and optional engine range timing (26).

## Constraints and risks

- A busy main thread can delay callback processing. Late ranges can already be invalid when processed. `Reading.index` checks pairing generation, message order and membership, while expiry is checked separately in `range`, absent from `finished` (Voice.java:1103–1134, Glasses.java:383–387,424–441,486–499).
- Each dequeued item gets an 11-minute cap including route waits. Abandonment before engine registration can set only manual mode. Listening stops speech, and global speaking status includes unrelated work (ReadQueue.java:168–216, Voice.java:167,1238–1253).
- Production clocks use wall time. Pair token, Shown and notes are process state. Only the on/off preference here persists. Reset advances generation, clears display state and wakes polls (Glasses.java:93,109–120,185–225,919–934,948–959). Actual reboot, Bluetooth output latency and installed engine callback behavior remain (unverified) per brief.md:15.

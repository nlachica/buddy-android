# Research: 056-narration-paging
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-19

Snapshot `8e50d11c` (`git rev-parse --short HEAD`). Java references below are relative to `app/src/main/java/app/buddy/assistant/`, tests to `app/src/test/java/app/buddy/assistant/`. Plugin paths start at the repo root.

## Summary

- Plugin 0.1.1 already redraws any changed `v` from a long poll. The phone owns the page. No new wire field is required for a server-driven turn. 0.1.0 gets a 280-character preview (glasses/plugin/manifest.json:4, glasses/plugin/buddy.js:74–88, Glasses.java:35–43,290–305,550–580, glasses/README.md:8–11).
- Hi Memo, the plugin and bridged notifications are independent. Only the dedicated Glasses chat feeds plugin replies. Hi Memo defaults to last used, the plugin button uses the open chat, and neither guarantees that chat (Prefs.java:53–56, GlassesLink.java:658–677, Glasses.java:637–659,721–724, ChatHub.java:390–399, docs/GUIDE.md:120,131,195).
- Hi Memo speaks each eligible BUDDY message in the phone voice. Its 3,000-character cut applies only to the OpenClaw response. Plugin talk and already-enabled typed read-aloud use ordinary voice selection (GlassesLink.java:747–769, ChatHub.java:395–398,3056–3063, Voice.java:726–736).
- The plugin combines live turn messages including errors and keeps code. Speech cleans each message separately. Display pages also normalize whitespace. Page lengths cannot directly index TTS input (Glasses.java:183–211,235–254,321–349, Ui.java:1202–1227, Voice.java:740–748).
- Speech can start while the plugin still shows Thinking. Every eligible message replaces the display key, even within one turn. Ordinary speech dispatch precedes listener notification (ChatHub.java:3059–3063, Glasses.java:179–181,204–223,290–295).
- Android range timing is optional and per utterance. Only forced phone voice is chunked here. Watch synthesis and cloud playback have different timing paths (WatchVoice.java:94–123, Voice.java:1118–1132, [Android listener](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener#onRangeStart(java.lang.String,int,int,int))).
- A stale `p` click normally does nothing, but identical rendered pages reuse the same version. Every other version, including empty, means talk. The click snapshot and mutation are separate main-thread calls (Glasses.java:272–277,437–453,590–598,624–625,745–747).

## Repo map

**Display and pairing**

- McpServer.java:383–395 separates `/glasses/*` from GlassesLink. Glasses.java:504–543 checks loopback origin, switch and bearer, replacing the token on approved pairing. Off, bind and stop revoke it and wake polls. `forget()` leaves `shown` and the listener intact (Glasses.java:143–169,624–641, McpServer.java:193–210).
- First `Real.look()` installs the ChatHub listener on main. `heard` ignores other chats, clears on USER and keys by live message object. `fill` checks the latest eligible object, handles idle errors separately and caches `Ui.linkText` only when drawable. No history reconstruction on first connection (Glasses.java:204–211,235–254,624–659, GlassesLink.java:611–613).
- `view` prioritizes listening, card, thinking, 10-second note, reply, idle. Hidden cards and incognito replies use placeholders. `settle` delays initial visibility during thinking/cards and pauses a live clock for cards only. Expiry is 60 seconds from the later of start or last turn (Glasses.java:35,218–232,290–305,643–651).
- `pages` tries five rows of 30 columns, then four plus count. It iterates code points, counts ≥ U+1100 twice and can split long words. `changed()` wakes polls, which recheck at ≥300 ms within a 25-second poll and return only current `{v,state,text}` (Glasses.java:38–43,154–159,312–355,550–580).

**Speech**

- WebSocket `chat.send` and HTTP completions reach `Phone.deliver` via `ask`. Core and spoken answers intercept first. `sendGlasses` is followed by `Turn.listen`, which sets `chat.watch` to suppress ordinary speech and warms TTS via the caller. `Turn.onMessage` uses `Voice.spoken` then `Voice.speak(..., true)`, which cleans again. Questions, option acknowledgements and Core also use that flag (GlassesLink.java:251–252,316,385–387,648–688,715–719,742–769,790–796, CoreMode.java:423–425, Voice.java:726, ChatHub.java:3059–3061).
- Plugin `tap` → `Bubble.talk` → `sendTalk(text,true)` marks `spokenAsk` for the matching run or note. ChatHub reads nonempty top-level BUDDY text when read-aloud or `spokenRun` is on, outside live calls and watch runs. Listening suppresses new speech and stops ongoing speech (Glasses.java:377–395,678–685,713–724, ChatHub.java:390–435,3056–3063, Voice.java:167,723–727).
- `Voice.speak` routes forced voice, headset waits, linked builds and an active queue through WatchVoice. Otherwise `here` can use ElevenLabs, ChatGPT or direct `say` with a `buddy-` ID. `WatchVoice.chunks` preserves whitespace and surrogate pairs, queues each forced chunk separately, and sends ordinary text as one item (Voice.java:730–736,762–780,963–967, WatchVoice.java:94–123).
- ReadQueue serializes items, checks the audio route at start, waits for busy audio, and has an 11-minute per-item watchdog. A cloud player can outlive its queue item. A watch fallback notice has its own TTS request (ReadQueue.java:16,149–196,223–250, WatchVoice.java:159–187).
- `Voice.submitRouted` registers `read-` IDs in concurrent `taps`. Null sink calls `speak`, watch sink calls `synthesizeToFile`. TAPS logs start, unifies done/error/stop with submission failure via `end`, removes the ID and posts completion to main. No range handler. `dropRouted` invalidates pending work and clears taps without completion (Voice.java:1039–1096,1103–1143,1171–1177).

**Tests and build**

- Existing coverage includes capability negotiation, stale clicks, privacy, repeated answers, clocks and cards (GlassesTest.java:584–917), phone-only approvals and incognito including source assertions (GlassesLinkTest.java:543–655), queue waits, voice selection and chunking (ReadQueueTest.java:358–523). Focused command (unverified) `./gradlew :app:testGithubDebugUnitTest --tests '*Glasses*Test' --tests '*ReadQueueTest' --tests '*WatchVoiceTest'` (.github/workflows/build.yml:67–70, app/src/testGithub/java/app/buddy/assistant/WatchVoiceTest.java:10–16).
- `node --test glasses/test/*.test.mjs` baseline output on 2026-12-19 was `tests 30`, `pass 30`, `fail 0`. Redraw, failed writes and tap versions are covered in glasses/test/buddy.test.mjs:308–380. Plugin packaging uses `glasses/build.sh` with pinned SDK commit 72cf1d8 (glasses/README.md:13–21).
- CI uses Java 21, native and engine preparation, then `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` and F-Droid reproducibility checks (.github/workflows/build.yml:15–29,35–70,148–157). Android CI for 056 (unverified).

## Prior art

- Feature 051 added drawn-version clicks and the next-page status on 2026-12-18 (`git log -2 --format='%h %as %s' -- glasses/plugin`, b27d8bb3 and 4dde853a). Feature 055 marks only the ongoing work notice local. Completion forwarding is still possible (WorkNotice.java:93, docs/GUIDE.md:195).
- Android [UtteranceProgressListener](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener) and [TextToSpeech](https://developer.android.com/reference/android/speech/tts/TextToSpeech) checked 2026-12-19. API 26 `onRangeStart(id,start,end,frame)` reports expected speaker playback of an engine-supplied range, start inclusive and end exclusive within that request. No guaranteed word cadence. Callbacks may arrive on multiple threads. Audio availability can precede playback. API 23 `onStop` distinguishes interruption from flushing. Buddy compiles against 36, minimum 30 (app/build.gradle.kts:18–22).
- [Android speak and stop](https://developer.android.com/reference/android/speech/tts/TextToSpeech) give asynchronous queue acceptance and interrupt/discard semantics respectively. The per-request limit comes from `getMaxSpeechInputLength()` ([AOSP TextToSpeech.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/speech/tts/TextToSpeech.java), 4,000 on main). Successful file synthesis does not establish watch playback (Voice.java:1125–1129).

## Constraints and risks

- `v` hashes state and rendered text with a `p` prefix only for nonfinal pages. Identical first pages across replies can accept an old click. Between `look` and `press`, the same key can change page or become covered. The write uses the snapshot index and checks only key identity. An old non-page version still reaches `tap`, whose busy check excludes narration (Glasses.java:272–277,437–453,590–598,673–675).
- 0.1.1 serializes two display writes, retries twice, suppresses unknown-version taps and resends the last cached screen on reconnect/wake without first refreshing it. Local messages send empty versions. Polls wait for drawing, so rapid changes can skip intermediate pages. There is no display acknowledgement in state polling (glasses/plugin/buddy.js:29–49,74–92,112–123, glasses/plugin/plugin.js:19–33, Glasses.java:550–580).
- Speech IDs and queue items carry no chat/message identity. Equal text, subsequent chunks, timeout, stop, unrelated readings and overlays can therefore make text or global speaking state ambiguous (ReadQueue.java:72–81,158–176, Voice.java:1040–1055,1161–1176, GlassesLink.java:715–719,790–796).
- Guide and import references are docs/GUIDE.md:116–144,299 and glasses/README.md:8–34. Installed version, active pairing, engine timing, physical fit in the 580×260 body and locked-phone visibility alongside notifications remain (unverified) (glasses/plugin/plugin.js:19–23, docs/features/056-narration-paging/brief.md:13–23).

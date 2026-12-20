# Plan: 056-narration-paging

## Goal

Let Nicholas follow a long Glasses-chat reply on the MemoMind Buddy display as the phone reads it, including Hi Memo and plugin talk. Turn at actual speech boundaries when the engine reports them. Keep the whole reply readable by single taps when silent, when progress is unavailable or unreliable, or after a manual turn. Preserve privacy, the older plugin and intentional talk clicks through interruptions, overlays, expiry and reconnects. Prove this with focused regression tests, plugin tests and Android CI, document setup and fallback, and leave physical fit, visibility and timing pending until observed.

Non-goals

- No new narration, audio route, voice setting, wake detector, app, plugin release or notification changes.
- No change to chat selection, Core, approvals, spoken questions, OpenClaw responses or access to other chats.
- No remote work data, device actions, installation, publishing or pushes by stage agents.

## Design

### Follow only an existing reading

Keep the phone in charge of the page. Plugin 0.1.1 already asks for `pages=1`, draws a changed `v` and echoes the drawn version on a click. Keep the JSON, `p` prefix for “more”, page sizes, text and hints. No plugin source changes. Keep 0.1.0 on its 280-character preview and talk gesture.

- In `ChatHub.add`, take the just-added `Sessions.Msg` before the existing speech condition. Pass it and the session to the existing read only when eligible. This covers plugin talk in the open chat and already-enabled read-aloud. Leave every speech gate and listener order intact.
- In `GlassesLink.Phone.Turn.onMessage`, tag only the existing BUDDY read. Keep forced phone voice, both current cleanup passes and the 3,000-character cut confined to the OpenClaw reply. Hi Memo can target last-used. The plugin button can target another open chat. In both cases require the actual session to be the saved Glasses chat, non-incognito, with a non-direct, nonblank answer, an active pairing and a paged poll. All other reads carry no tag, including questions, picks, Core, samples and fallback notices.
- One optional, in-memory reading identity carries the live message object, pairing epoch and **exact final clean input** from `Voice.speak`. Attach it independently of `shown` because speech can be dispatched before the display listener runs. Resolve it against live display state only on main when playback reports progress. No lookup by words, “last spoken”, global speaking flag or saved history.

### Use the two Android playback paths

- Carry the tag with the item through `WatchVoice.speak`, `ReadQueue.Item` and `readHere` to `Voice.routed`/`Req`/`Tap` for audible `read-` requests, including an actual phone retry after watch refusal. Keep `WatchVoice.chunks` and voice selection unchanged. Record the sum of preceding chunk **UTF-16 lengths**, including whitespace, plus this part's length. An unchunked read starts at zero. Watch file synthesis, PCM, notice speech and successful cloud playback supply no phone playback ranges.
- Also carry it through the ordinary native `Voice.here → phoneSpeak → say` path (`buddy-`), including cold start, pending replacement, pinned-engine retry and async language detection. Keep pending text and tag together. Register the unique ID before `tts.speak`. Reuse `TAPS`, keeping direct tracking separate from routed completion and `dropRouted` semantics. Cloud-origin fallback text can combine several readings (`CodexSpeech.fail`) or use a shared worker callback (`ElevenLabs.speak`). Leave those untagged. Do not split, repeat or re-route audio to obtain events. An oversized ordinary request rejected by the engine stays manual.
- In `TAPS.onRangeStart`, capture the matching live request and post to main. Require the same registration and generation at execution, valid ordered bounds within the submitted part, and monotone positions within that reading. Use `base + start`, never the range end, frame count, synthesis time, enqueue, start or completion. Ignore duplicates, regressions, unknown IDs and late posts. A range spanning a boundary still belongs to its starting page.
- Unregister on done, stop, either error and failed submission. Invalidate on stop/listen, engine replacement, queue drop/watchdog and pending replacement, including already-posted work. Keep routed completion exactly once and cancellation without completion as today. Bound direct tracking if an engine never calls back (reuse the queue watchdog duration for metadata only). Distinguish normal chunk completion from interruption. A failed or abandoned part cannot let later parts skip unread text. Do not stop the audio for a paging failure.

### Map progress to the full reply

Use `Glasses.heard/fill/settle/view` as the sole display authority. Keep the live latest-key check, `turnAnswers`, idle-error/cut handling, `Ui.linkText` and `pages`. Cache the page bodies and offsets with the current rendered answer. No markdown parsing or full re-pagination on each word.

1. For the current turn, locate the tagged message by identity in the ordered answer objects. Compare the concatenated page bodies (no counters) to the ordered plain message bodies, ignoring whitespace only. Require an exact match and compare the tagged body's non-whitespace code points to its actual clean input the same way. Use the earlier bodies' counts as its base. Walk the clean string by code point, retaining original UTF-16 indices of page starts. This handles repeated words, normalized spaces, labeled links, emphasis, wide characters and words split across pages without substring searches. Cache until the answer changes. If code, URLs, math, list marks or cross-message formatting break alignment, keep the full display and use taps. Never substitute spoken placeholders for readable content.
2. Carry page, manual choice and reading across an append only when the previous live answer objects remain the same turn's unchanged prefix. Rebuild the map and issue a fresh version for the new last key. Preserve position by the first visible content offset if wrapping changes. An earlier queued message may move only within its own verified span. Once a later message starts, ignore earlier callbacks. Never cross an unspoken gap or skip an unseen page to reach a later message. A USER, replacement, detached key, deletion or change of the saved chat invalidates the old reading. Ignore traffic in other chats. Start a new answer on page one, even with identical words.
3. For a paged client, the first verified range of a multi-page answer may reveal page one while the run still says Thinking. Let `fill` prepare that live candidate for alignment before the normal Thinking check. Keep normal pending behavior for silent replies and legacy clients. Keep listening, cards and unexpired notes above narrated pages. Start the visible 60-second clock once on early reveal, otherwise at normal settle. Do not reset at run end after early reveal. A real page change refreshes it. Keep card pause/resume. Check expiry **before** any mutation, even without a poll. Late progress cannot revive a timed-out answer.
4. Advance exactly one page when the first usable range starts on the next page. Require the current page to have gone out and its `v` to have come back on a subsequent paged poll before automatic advance. This is a conservative sign the plugin finished its draw loop. Without it, hold and retry on a later range on that same next page. Never replay queued turns. If progress skips a page, a chunk ends without usable ranges, alignment fails, or a card, note or listening interrupts playback, leave the current page for taps for the rest of that turn. Missing callbacks alone cause no movement. Completion never forces the last page. Use `changed()` on visible transitions only. Log a bounded reason or page number under `BuddyGlasses` on handoff, missing progress or advance, without text, IDs, credentials or per-word logs.

### Make the drawn screen decide the click

- Extract the body of `Real.look` as a main-thread operation. Polls marshal once through `onMain`, and an event takes its fresh look **inside** its existing main block after checking switch, generation and token. Never nest the blocking `WebDevices.onMain`. Recheck authorization before returning state. Recompute at poll timeout instead of returning a cached, possibly covered or expired reply. On progress, check the current pairing, saved session, live key, privacy, overlays and clock on main before changing a page. Incognito revokes tracking for that answer and retains only the existing placeholder for display. Never render or log private text for alignment.
- Remember only the current pairing's last offered screen, including paging capability, answer identity, page, state and rendered content. Give it an opaque version with a monotonically changing serial on each distinct screen or new answer, stable across identical polls. Retain `p` only for nonfinal pages. Invalidate on cover/restore, expiry, replacement, accepted turn and re-pair, including identical-looking replies and returning to idle. A new token must start a new epoch even on successful pairing without `forget()`. Scope live display and progress to that epoch. Ignore messages while unpaired and keep the existing first-connection rule. Same-token reconnect gets only the current, unexpired state. Clear old poll evidence on a fresh empty-version poll.
- Require an exact, nonempty match to the last offered version **and** a still-current view in its original capability mode. Reject missing, unknown, superseded, expired and duplicate clicks before either action. Never reinterpret a failed page click as talk. A valid “more” click advances once and disables automatic turns for the rest of this answer, even across chunks and appends. If progress wins the race the old click is stale. If the click wins, progress cannot move it again. Keep the existing busy checks and open-chat destination for a current talk screen, including a quiet final page and a legacy preview. Suppress talk on a final page while narration is still playing. Issue a fresh version when that guard clears so a delayed click from playback cannot become talk. Consume a successful talk version so a second delivery cannot start another listen.

### Alternatives considered

- Timers or one TTS request per page would drift or change speech cadence and routing.
- Showing only the spoken string would lose code and links from the full reply.
- New plugin gestures or a display acknowledgement would require re-import. The existing poll and drawn version support conservative fallback.

## Steps

Java filenames below are under `app/src/main/java/app/buddy/assistant/`, JVM tests under `app/src/test/java/app/buddy/assistant/`.

1. Make screen versions, pairing lifetime, poll refresh and click validation atomic in `Glasses.java`. Update `GlassesTest.java` to use real issued versions instead of synthetic talk values and cover races and legacy previews.
2. Add the cached mapping and main-thread page transitions to `Glasses.java` with deterministic range, turn, visibility and clock cases in `GlassesTest.java`. Exercise the same methods the Android callbacks will call.
3. Carry optional reading metadata through `Voice.java`, `WatchVoice.java` and `ReadQueue.java`. Wire both Android submissions, range dispatch and cleanup. Extend `ReadQueueTest.java` and `SpeechEngineTest.java`, updating the fake output and request construction.
4. Tag the two existing reply calls in `ChatHub.java` and `GlassesLink.java`. Exercise their selection and cleanup inputs in `GlassesLinkTest.java` and `GlassesTest.java`. Add a poll-driven redraw regression in `glasses/test/buddy.test.mjs`.
5. Update `docs/GUIDE.md` and `glasses/README.md` with compatibility, pairing, route limits, tap takeover, expiry, reconnect and the locked-phone checks below.

## Test plan

1. **Narration.** Drive the production range handler with fake IDs, main dispatch, clock and queue output. Assert exact page text/index just before, across and at a boundary, repeated and out-of-order events, gaps, invalid bounds, no ranges, completion, and a blocked poll waking on an advance. Include a Hi Memo reply beyond 3,000 and the TTS limit, multiple real `chunks` with whitespace and a surrogate pair at the cut, ordinary queued and direct phone reads, delayed startup, watch refusal then phone, and notice/watch/cloud exclusions. Verify unchanged speech count, inputs and route flags. Test matched markdown, repeated text, split words, mismatched code/URL, several messages with later errors, and speech before listener delivery and before turn end.
2. **Safety and manual fallback.** Through `Glasses.handle` with the fake phone, assert page and microphone-start counts for silent typed text, manual takeover, both tap/range orders, stale first/final/idle versions, identical replacements, missing/empty versions, card cover and return, notes, listening, timeout, a slow draw, same-token reconnect, re-pair and off. Include a change just before the main block. Test stop/error/drop/watchdog with late callbacks, queued replacement, no resurrection, current final talk, legacy preview talk and unchanged busy handling. Assert no other-chat, historical, direct, incognito, hidden-card or Core content or log text escapes. Keep existing approval and chat-target tests.
3. **Plugin and CI.** Simulate successive server pages without a button, a delayed/failed draw and cached redraw. Check the echoed version and next-page status. Run from the repo root in a prepared build environment.

   ```sh
   node --test glasses/test/*.test.mjs
   ./gradlew :app:testGithubDebugUnitTest --tests '*Glasses*Test' --tests '*ReadQueueTest' --tests '*WatchVoiceTest' --tests '*SpeechEngineTest'
   ./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest
   ```

   Require the actual `.github/workflows/build.yml` helper and APK jobs, including native/engine preparation and F-Droid reproducibility. Record evidence in `verify.md`. A missing local toolchain or the research baseline is no evidence of a pass.
4. **Guide and device checks, pending.** Verify the guide distinguishes the Buddy display from a clipped forwarded notification and OpenClaw. Check the installed version, enabled switch, plugin open and matching pairing code. Already on 0.1.1 needs no re-import. For 0.1.0 follow Desktop Studio import and pair again. With Nicholas after release, lock the phone and use benign numbered lines in the dedicated chat via Hi Memo and plugin talk with that chat open and Phone voice selected. Check first/last lines, wide text, real fit, timing over multiple pages and a chunk boundary, and visibility alongside notifications. Try silent typed text, a tap mid-read, interrupted speech, a card, wake/reconnect and expiry. Compare content-free logs with what was heard and seen. Record these as pending in `verify.md` with `VERDICT: PARTIAL` until observed. They do not block unattended implementation or CI.

## Risks

- Engines may omit ranges or report only coarse ones. Polling and two display writes add latency. A returned version cannot prove physical visibility. Fall back to manual reading without changing audio.
- The installed plugin can briefly repaint its own cached screen on wake before polling. The phone can reject stale actions and withhold expired or unrelated content on refresh. It cannot erase pixels already cached by 0.1.1 while offline.
- Keep alignment work linear per rendered answer and out of per-word callbacks. Retain only live reading and display metadata. Clear it on invalidation.

## Open questions

None blocking. Installed version, pairing, engine timing and physical display behavior remain device checks.

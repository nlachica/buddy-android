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

### Follow queued phone playback

The GitHub release includes the watch link, so `Voice.speak` queues ordinary plugin talk and read-aloud even without a paired watch. Hi Memo sets `phoneVoice` and always queues on every build. Use the existing queue decision. On F-Droid and local `build.sh` builds, ordinary reads can go straight to `Voice.here`. Leave these `buddy-` reads and cloud fallbacks manual. Keep direct speech code unchanged.

- Carry the tag through `WatchVoice.speak` and `ReadQueue.Item`. Only `readHere` passes it through `Out.tts` to `Voice.routed`/`Req`/`Tap` for an audible `read-` request (null sink), including an actual phone retry after watch refusal. Keep `WatchVoice.chunks` and voice selection unchanged. Record the sum of preceding chunk **UTF-16 lengths**, including whitespace, plus this part's length. An unchunked read starts at zero. Watch file synthesis, PCM, notice speech and successful cloud playback supply no phone playback ranges.
- Reuse the existing `taps` map in `submitRouted`. Do not split, repeat or re-route audio to obtain events. An oversized ordinary request rejected by the engine stays manual.
- In `TAPS.onRangeStart`, capture the matching live request and post to main. Require the same registration and generation at execution, valid ordered bounds within the submitted part, and monotone positions within that reading. Use `base + start`, never the range end, frame count, synthesis time, enqueue, start or completion. Ignore duplicates, regressions, unknown IDs and late posts. A range spanning a boundary still belongs to its starting page.
- Unregister on done, stop, either error and failed submission. Invalidate on stop/listen, engine replacement and queue drop/watchdog, including already-posted work. Keep routed completion exactly once and cancellation without completion as today. Distinguish normal chunk completion from interruption. A failed or abandoned part cannot let later parts skip unread text. Do not stop the audio for a paging failure.

### Map progress to the full reply

Use `Glasses.heard/fill/settle/view` as the sole display authority. Keep the live latest-key check, `turnAnswers`, idle-error/cut handling, `Ui.linkText` and `pages`. Cache the page bodies and offsets with the current rendered answer. No markdown parsing or full re-pagination on each word.

1. Locate the tagged message by identity in the ordered turn answers. Walk page bodies (without counters) against the ordered plain message bodies, then the tagged body's span against its actual clean input. Compare only code points passing `Character.isLetterOrDigit` on both sides. Count earlier bodies in those same units. Keep the original UTF-16 offset of each page's first matching letter or digit in the speech. This tolerates bullets, rules, underscores, table separators and whitespace without changing the display or speech. At the first unequal or missing letter or digit, keep only fully matched pages before the divergence. Stop there for taps, even if later words match again. A page with no anchor also needs taps. Never jump over a URL, omitted code or other unmatched content.
2. On a same-turn append, keep the manual choice and page index if the prior live answer objects form an unchanged prefix. If the prior display expired, start the combined answer on page one and discard the expired reading. Rebuild the map for the new last key. An earlier queued message may move only within its own verified span. Once a later message starts, ignore earlier callbacks. Never cross an unspoken gap or skip an unseen page to reach a later message. A USER, replacement, detached key, deletion or change of the saved chat invalidates the old reading. Ignore traffic in other chats. Start a new answer on page one, even with identical words.
3. Give each new `Shown` key its own 60 seconds, including a same-turn append. Never copy the old key's clock, cover time or expiry. While Thinking, let `fill` prepare the live multi-page candidate for a paged client. Reveal it on the **new key's** first verified range, otherwise at normal settle when the run ends. Keep silent and legacy behavior and the priority of listening, cards and unexpired notes. Start the clock once at that key's reveal. Run end cannot reset it. Page changes refresh it and cards pause it as today. Check expiry before acting on that key, even without a poll. An expired interim message cannot suppress a later answer. Its late callbacks can neither revive it nor reveal the append.
4. Advance exactly one page when the first usable range starts on the next fully matched page. Require the current page to have gone out and its `v` to have come back on a subsequent paged poll before automatic advance. This is a conservative sign the plugin finished its draw loop. Without it, hold and retry on a later range on that same next page. Never replay queued turns. If progress skips a page, a chunk ends without usable ranges, the next page is unverified, or a card, note or listening interrupts playback, leave the current page for taps for the rest of that turn. Missing callbacks alone cause no movement. Completion never forces the last page. Use `changed()` on visible transitions only.

Log one `BuddyGlasses` summary per tagged phone reading at completion or abandonment. Capture `boundEngine` at submission (package or unknown), whether any `onRangeStart` arrived across its chunks, and the outcome or manual fallback reason. Distinguish absent ranges from unusable ones. No reply text, message IDs, credentials or per-word logs.

### Make the drawn screen decide the click

- Extract the body of `Real.look` as a main-thread operation. Polls marshal once through `onMain`, and an event takes its fresh look **inside** its existing main block after checking switch, generation and token. Never nest the blocking `WebDevices.onMain`. Recheck authorization before returning state. Recompute at poll timeout instead of returning a cached, possibly covered or expired reply. On progress, check the current pairing, saved session, live key, privacy, overlays and clock on main before changing a page. Incognito revokes tracking for that answer and retains only the existing placeholder for display. Never render or log private text for alignment.
- Reuse `View.v`'s state/text hash and `p` prefix. Include the pairing generation and an answer serial advanced by `heard` for each new `Shown`, including identical answers. Carry the serial into the idle view after expiry so a pre-answer idle click stays stale. The page counter already distinguishes pages. Keep the current poll mode and the version echoed on a later paged poll. Clear that pacing evidence on an empty poll, cover or mode change. Advance the existing generation on successful re-pair as well as `forget()`. Discard prior display, retry and progress state. Ignore messages while unpaired and keep the first-connection rule. Same-token reconnect gets only the current, unexpired state.
- Match the supplied version to the fresh view in the pairing's poll mode. Reject missing, malformed or mismatched versions. A stale `p` can never mean talk. A valid “more” click advances once and makes the rest of the answer manual across chunks and appends. If progress wins the race the old click is stale. If the click wins, progress cannot move it again.
- Keep `tap`'s busy checks and open-chat destination. Only an **automatic** turn to the final page guards talk. Block it immediately, even if the draw takes seconds. On main, record the first matching `pages=1` poll echo of that final `v` when the poll arrives, before the long wait. Block talk until 1,500 ms have elapsed since that echo. Later polls cannot restart the countdown. Scope it to that final version on the current answer. A click alone never counts as an echo. After the guard, allow a current click to interrupt speech. Single-page replies, manually reached ends and legacy previews keep immediate talk. No redraw on silence.
- On a paged client's failed talk start, remember the failed view's version. The plugin draws “Couldn't start” locally with `v=""`. Allow that explicit empty string to retry talk only while the same idle, note, single-page or final view is current and unguarded. Clear retry eligibility on use, view change, an empty-version poll or re-pair. A repeat failure permits another retry. Other local messages also send `""`, so an empty version alone never authorizes listening or paging.

### Alternatives considered

- Timers or one TTS request per page would drift or change speech cadence and routing.
- Showing only the spoken string would lose code and links from the full reply.
- New plugin gestures or a display acknowledgement would require re-import. The existing poll and drawn version support conservative fallback.

## Steps

Java filenames below are under `app/src/main/java/app/buddy/assistant/`, JVM tests under `app/src/test/java/app/buddy/assistant/`.

1. Add the answer serial, pairing reset, poll refresh and fresh main-thread click check in `Glasses.java`. Update `GlassesTest.java` to use real issued versions and cover failed-start retry, stale clicks and legacy previews.
2. Add the cached mapping, page transitions and final-page grace period to `Glasses.java`. Exercise the same methods the Android callbacks will call with deterministic range, turn, visibility and per-key clock cases in `GlassesTest.java`.
3. Carry optional reading metadata through `Voice.java`, `WatchVoice.java` and `ReadQueue.java`. Wire range dispatch, summary logging and cleanup only for queued phone TTS via `submitRouted`. Extend `ReadQueueTest.java` and `SpeechEngineTest.java`, updating the fake output and request construction.
4. Tag the two existing reply calls in `ChatHub.java` and `GlassesLink.java`. Exercise their selection and cleanup inputs in `GlassesLinkTest.java` and `GlassesTest.java`. Add a poll-driven redraw regression in `glasses/test/buddy.test.mjs`.
5. Update `docs/GUIDE.md` and `glasses/README.md` with compatibility, pairing, tap takeover, expiry, reconnect and the locked-phone checks below. Explain that automatic turns need queued phone TTS with useful ranges. Cover the GitHub release’s Phone voice for plugin talk and enabled read-aloud, Hi Memo’s forced queue on all builds, and manual paging for direct, cloud and watch playback.

## Test plan

1. **Narration.** Drive the production range handler with fake IDs, main dispatch, clock and queue output. Assert exact page text/index just before, across and at a boundary, repeated and out-of-order events, gaps, invalid bounds, no ranges, completion, and a blocked poll waking on an advance. Include a Hi Memo reply beyond 3,000 and the TTS limit, multiple real `chunks` with whitespace and a surrogate pair at the cut, ordinary queued Phone voice, delayed routed startup, watch refusal then phone, and notice/watch/cloud exclusions. Verify unchanged speech count, inputs and route flags. Assert one content-free summary with the submitted engine and range presence for a multi-chunk reading, a no-range engine and an interrupted read.
   - Compare rendered and spoken fixtures for `-` and `*` lists, `snake_case`, a rule, a table, labeled links, repeated words, wide characters and split words. Assert actual turns. Put a bare URL in the last third, verify turns through the last complete matching page, then taps through the intact URL and suffix. Repeat with omitted code and a page without letters or digits.
   - Cover speech dispatch before listener delivery, multiple messages and later errors. Reveal a multi-page interim Hi Memo reply, wait beyond `REPLY_MS` while still running, append the final message and deliver a late old range. At run end the whole combined reply must be pageable for a fresh 60 seconds. Repeat with early progress on the new key and verify run end gives no second reset. Check that a live append keeps the page and manual choice, and that an append after expiry starts on page one.
2. **Safety and manual fallback.** Through `Glasses.handle` with the fake phone, assert page and microphone-start counts for silent typed text, manual takeover, both tap/range orders, stale first/final/idle versions, identical replacements, card cover and return, notes, listening, timeout, a slow draw, same-token reconnect, re-pair and off. Include a change just before the main block. Test stop/error/drop/watchdog with late callbacks, queued replacement, no resurrection and unchanged busy handling. Assert no other-chat, historical, direct, incognito, hidden-card or Core content or log text escapes. Keep existing approval and chat-target tests.
   - Delay the final draw beyond 1,500 ms after an automatic turn. Ignore the stale `p` throughout and a current final click before the echo. While the matching paged poll waits, assert no start at echo +1,499 ms and one start interrupting speech at echo +1,500 ms. Verify a repeated echo cannot extend the guard. Check immediate talk on a narrated single page, a manual final page and a legacy preview.
   - After a failed start, retry with explicit `v=""` on the unchanged eligible screen. Assert zero page turns and zero starts for missing versions, unsolicited empty clicks, retries on a replacement, a covered or guarded page, and empty clicks on “more”.
3. **Plugin and CI.** Simulate successive server pages without a button, a delayed/failed draw and cached redraw. Check the next-page status and that the next poll echoes the final version only after a successful draw. Run from the repo root in a prepared build environment.

   ```sh
   node --test glasses/test/*.test.mjs
   ./gradlew :app:testGithubDebugUnitTest --tests '*Glasses*Test' --tests '*ReadQueueTest' --tests '*WatchVoiceTest' --tests '*SpeechEngineTest'
   ./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest
   ```

   Require the actual `.github/workflows/build.yml` helper and APK jobs, including native/engine preparation and F-Droid reproducibility. Record evidence in `verify.md`. A missing local toolchain or the research baseline is no evidence of a pass.
4. **Guide and device checks, pending.** Verify the guide distinguishes the Buddy display from a clipped forwarded notification and OpenClaw. Check the installed version, enabled switch, plugin open and matching pairing code. Already on 0.1.1 needs no re-import. For 0.1.0 follow Desktop Studio import and pair again. With Nicholas after release, lock the phone and use benign numbered lines in the dedicated chat via Hi Memo and plugin talk with that chat open and Phone voice selected. Check first/last lines, wide text, real fit, timing over multiple pages and a chunk boundary, and visibility alongside notifications. Try silent typed text, a tap mid-read, interrupted speech, a card, wake/reconnect and expiry. Compare the logged engine package, range presence and fallback reason with what was heard and seen. Record these as pending in `verify.md` with `VERDICT: PARTIAL` until observed. They do not block unattended implementation or CI.

## Risks

- Engines may omit ranges or report only coarse ones. Before coding, the orchestrator can flag any known limitation of the pinned or default engine to Nicholas. A package name alone cannot verify range delivery. Without useful ranges, paging stays manual and audio is unchanged.
- Polling and two display writes add latency. A returned version cannot prove physical visibility. Check the 1.5-second guard against actual display lag on the device.
- The installed plugin can briefly repaint its own cached screen on wake before polling. The phone can reject stale actions and withhold expired or unrelated content on refresh. It cannot erase pixels already cached by 0.1.1 while offline.
- Keep alignment work linear per rendered answer and out of per-word callbacks. Retain only live reading and display metadata. Clear it on invalidation.

## Open questions

None blocking. Installed version, pairing, engine timing and physical display behavior remain device checks.

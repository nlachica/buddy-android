# Plan: 063-post-speech-idle

## Goal

Keep the current Glasses answer available throughout narration, including long pauses between chunks and readings beyond 60 seconds. Blank it after 30 seconds of inactivity measured from the last confirmed playback completion for that answer. A successful manual page turn afterwards buys another 30 seconds. Preserve manual control, approval pauses, silent replies' 60 seconds, notes' 10 seconds, privacy, pairing and empty idle. Prove the timing and failure cases with deterministic Java tests, run the plugin regressions and branch CI, update the guide and leave physical checks pending in `verify.md`.

Non-goals

- No plugin change or reimport, new setting, service, persistent state or wire format.
- No change to chat selection, speech eligibility, voice, audio routing, chunking, automatic page alignment, microphone controls or approval policy.
- No live phone actions, main push, PR, merge, tag or release by workers.

## Design

### Which speech counts

Keep the two existing `Glasses.tag` callers. Hi Memo's `GlassesLink.Turn.onMessage` forces the phone engine for the full spoken text, even though the OpenClaw response is clipped. It can target another chat. Typed read-aloud and a plugin talk run use `ChatHub`'s selected voice when eligible. The GitHub build queues these through `WatchVoice`. Only the live, public BUDDY message in the saved Glasses chat with a paged pairing qualifies. Untagged notices, other chats, Core, card speech, skipped or empty speech and private placeholders cannot claim the timer.

Use the existing `Glasses.Reading` shared by all UTF-16 parts of a message. Keep its playback outcome independent of `reason`, `logged`, `Shown.speaking` and `completed`, which describe page following. A tap, an overlay, an unmatched link or an engine without ranges can end automatic paging while speech continues.

| Path | Evidence and action |
|---|---|
| Audible routed phone TTS, including a refused watch's phone retry | Only a live registered `read-` request with a tag, null sink and successful Android `onDone` confirms playback. Capture `Tap.phone.now()` on receipt before the main-thread post. Pass real success separately from the existing no-range/manual outcome in `Req.partEnded`. |
| Watch | Keep manual pages. The current stream's `Ev.played()` is the phone's confirmation of remote playback. Use the time of that acknowledgement at the queue. Synthesis, PCM delivery and closing the sink cannot complete a reading. Refusal keeps the same item alive for the retry. |
| Direct `buddy-` speech on builds without the link, phone cloud playback and its direct retries | No correlated playback end reaches the display. Keep the ordinary 60-second rule and manual pages. Release a provisional hold on final handoff to `here`. Never interpret queue drain, a transcript or global speaking state as completion. |

### Keep the answer and its reading together

Give `Shown` one optional reference to the latest outstanding tagged reading. Reserve the display while that reading waits or plays. Enqueue only prevents premature expiry. It grants no 30-second window, reveals no text and advances no page.

- Cover both listener orders on main. When the first part enters `ReadQueue.speak`, bind it if the matching answer is already present. When the listener in `Real.look` installs a new `Shown`, look up that exact message among the current and waiting queue items via `WatchVoice` and bind if present. Inspect the queue only on a new key. Use the same binding check and fakeable time in both paths. Skip terminal readings, including a synchronous final failure before the display listener ran.
- Require the same pairing generation, live paged pairing, non-private answer, matching message object and unexpired key. Bind only the new key. Preserve the existing turn/history checks in `heard` and `fill`. Once retired, a reading cannot bind again through a range, a later chunk, a retry or a late end.
- A verified live same-turn append carries page, manual choice and any outstanding hold. A newly tagged suffix supersedes that hold immediately, even when queued behind the first message. The older message may still follow its own pages. Its end cannot start, release or extend the newer reading's timer. A silent suffix gets its own ordinary deadline from reveal or turn. If earlier speech is still in progress, keep the combined answer through that speech and use the later of the silent deadline and its 30-second grace. Further turns on that silent suffix retain 60 seconds. Never inherit a finished countdown. Preserve 056's reveal rules and expired-append `earliest` cutoff.
- A new turn, removed history, privacy change, forget, re-pair or process restart severs ownership. Do not recreate a view from speech. Check ownership by reference again before changing timing. Keep pairing checks distinct from the voice queue's generation checks below. Keep all display writes on main.

### End once and fail safely

The last part satisfies `base + part.length() == reading.clean.length()`. Release the hold only on that part's outcome or when `ReadQueue.stop()` discards the remaining parts. Every intermediate outcome keeps the hold through the next route or engine wait, including error, drop, broken watch and timeout. A gap can make paging manual. Neither `Reading.finish` nor `logged` decides timing, since `abandon` and `dropRouted` can finish paging on any part.

Capture and safely publish the final audible phone receipt once while claiming its live utterance ID, before posting to main. Reconcile it on main before fallback, expiry, card changes, append or tap, and in the posted completion. A receipt captured first still counts at its original time if a later drop changes `routedGen`, provided the pairing and display owner still match. A drop that invalidates the request first wins over a late receipt. Keep immediate ID removal and generation checks for ranges and queue advancement. A stale completion post must never advance the queue or repeat the paging summary.

Only confirmed final playback earns 30 seconds. On final rejection, init failure, error, stop, drop, broken watch, unsupported handoff or timeout, restore the underlying 60-second clock. If exhausted, go idle immediately. On `stop()` apply the same fallback once per outstanding reading, including waiting tags before clearing the FIFO and an active tag before registration. Keep display bookkeeping separate from audio cleanup so a failed display update cannot strand the queue.

Wake polls via `changed()` when timing changes, even with identical text. Add a content-free timing outcome to the tagged reading diagnostics, including unsupported routes and watchdog expiry. Report the reason and selected clock once, without reply text, message IDs, tokens or card content.

### One clock for polls, cards and taps

Keep the ordinary reveal/turn clock as the fallback. Put the effective expiry calculation on `Shown` and snapshot the result in `Look` for `view`. Use it for `expired`, append eligibility, rendering, card admission, clicks and `View.expiresIn`. Retain ordinary timing for legacy and standalone looks. Use the existing `Phone.now()` time base throughout with explicit times in the queue tests. No periodic timer.

- During a hold, a visible reply has no scheduled expiry (`expiresIn = -1`). Continue normal view priority, echo checks, manual takeover and the automatic last-page talk guard.
- On success allow 30,000 ms from receipt. While still pending behind Thinking or a card, preserve the full budget until `settle` or a valid early range clears `pending`. This uses the later of completion and first reveal, independent of poll or draw time. If already revealed, ending the run never resets the clock. At or beyond the deadline return `idle` with empty text when no higher-priority view applies. A later run end, poll, wake or card cannot revive it.
- Only a current, accepted `press` page advance after completion resets that deadline to the tap time + 30,000 ms. Keep automatic `turnedAt` separate from deliberate input. Ignore pre-completion turns for this calculation, stale clicks, echoes and redraws.
- Pause only a live budget under an approval. If completion occurs under the card, preserve the full 30 seconds on uncover. If covered later, restore exactly the remainder. Shift each running deadline only for its overlap with coverage, once, including when the card was already present while pending. Keep the existing silent pending/reveal rule. Listening and notes keep their existing priority and timing.

Alternatives considered

- A shorter `REPLY_MS` or a timer from the last range clips slow, multi-part and range-free narration.
- A global busy check lets unrelated audio keep a reply visible and misses the true end between polls.
- Plugin timers or new cloud player callbacks add lifecycle and deployment work. The phone already owns the view and can report unsupported cases honestly.

## Steps

Java paths below use package `app/buddy/assistant/` under `app/src/main/java/` and `app/src/test/java/`.

1. In `Glasses.java` and `GlassesTest.java`, centralize expiry, add the reading hold and completion transition, and exercise cards, pending reveal, clicks, replacement and append rules through the live display fixture.
2. In `Voice.java`, `Glasses.java` and `SpeechEngineTest.java`, carry audible success and receipt time through the existing listener. Distinguish final parts, failures and drops. Test delayed dispatch, missing ranges and invalidation with a bound reading.
3. In `ReadQueue.java`, `WatchVoice.java`, `Glasses.java` and `ReadQueueTest.java`, connect both binding orders, watch acknowledgement, unsupported handoff, stop and watchdog cleanup. Time live `Ev.played()` with `ReadQueue.Out.now()`, implemented by `WatchVoice.Phone` with `System.currentTimeMillis()` and by `ReadQueueTest.Fake` with the display's test time. Exercise real split playback through the queue. Complete sanitized diagnostics and update exact log assertions in `SpeechEngineTest.java`.
4. Update `docs/GUIDE.md` under “Following a reply” and the timing and device checks in `glasses/README.md`. Explain supported routes, pending reveal, cards, taps, blank idle, re-pair after restart and unchanged 0.1.2 installation. Document that stopping speech, including to listen, can clear a long reply immediately if its original 60 seconds have elapsed. With missing signals, allow up to 11 minutes per part (`parts × READ_MAX_MS`, including route waits), plus time behind earlier queue items.

## Test plan

Use nonzero fake times, `GlassesTest.Display`, held executors from `SpeechEngineTest` and `ReadQueueTest.Fake`. Drive shipping callbacks and inspect the actual view, poll text, remaining milliseconds and click result. No sleeps for timing assertions.

| Case | Required evidence |
|---|---|
| Long Hi Memo and typed phone voice | Feed `WatchVoice.enqueue` real split text beyond 4,000 UTF-16 units through the queue fake into `Voice.register/range/end`. Exercise both listener orders and an unsplit typed reply. Stay visible past 60 seconds and more than 30 seconds after an intermediate end, including a delayed next start. Final success at T yields 1 ms left at T+29,999 and empty idle at T+30,000. Repeat with no start/ranges, unusable ranges and manual paging. |
| Delays and interaction | Hold main delivery for 12 seconds and expect 18 seconds left. Hold past 30 and expect idle even with a queued click. A mid-read tap takes over without starting the clock. A valid tap at +20 gives another 30. Test automatic turns, stale versions, duplicate ends, late ranges, poll echoes, final-page guard and no accidental microphone start. |
| Cards and pending | Cover before completion, at +10, and at expiry. Expect 30 seconds, 20 seconds and no revival respectively after a long card. Repeat settle and test multiple and hidden cards, including overlap with Thinking. Verify a timing-only change wakes the poll and the next expiry returns empty idle. |
| Pending reveal | Finish single-page A at T while Thinking continues. End the run at T+45 s and expect 30,000 ms left, then idle exactly 30 s later. Separately append B at T+45 s while pending, retain the live `earliest` cutoff and show A+B on reveal. For a range-revealed reply, ending the run after expiry must leave it idle. |
| Ordering and split failures | For an already visible long reply, capture final `onDone` at T, drop before main delivery and expect 18,000 ms left at T+12 s with no stale queue advancement. Reverse the order and expect immediate idle despite late success. Advance to `READ_MAX_MS` and fire a non-final watchdog including producer cleanup. Keep the reply through the next part, ignore the timed-out ID and count 30 s only from final success. |
| Ownership | Queue B behind A in one turn, append silently during A, append after expiry, replace with identical text in a new turn, remove history, go private, disconnect, reset and re-pair. Exercise old signals against each. Only a fresh message may create a new answer. Check fresh manual and page state where appropriate. |
| Interruptions and unsupported routes | Test rejected or failed final part, earlier failure then valid final part, stop while waiting and active (including an exhausted 60-second budget with no replacement question), missing final end through watchdog and late success after timeout. Verify queue advancement or cancellation exactly once. Watch synthesis alone cannot finish. A live final `played` starts 30 seconds at fake acknowledgement time, refusal retries and final breakage falls back. Cloud handoff, direct IDs, unrelated speech and silent replies retain 60 seconds. Check silent turn refresh, 10-second note, sanitized logs and legacy views. |

Run `./gradlew --no-daemon :app:testGithubDebugUnitTest` and `node --test glasses/test/*.test.mjs`, plus `git diff --check`. Include Glasses, GlassesLink, GlassesTarget, GlassesAudio, SpeechEngine, ReadQueue, WatchVoice and ReadStream tests. If the local SDK is unavailable, record the limitation and use the existing local JVM harness where available. Require the full GitHub test task in CI.

For CI push only `HEAD:refs/heads/feat/063-post-speech-idle` to origin. Build ignores feature pushes. Dispatch `gh workflow run build.yml -R nlachica/buddy-android --ref feat/063-post-speech-idle`, match the dispatch run to the pushed SHA and watch it with `gh run watch <id> -R nlachica/buddy-android --exit-status`. Record SHA, run URL and helper/plugin, Android, Wear and reproducibility results. Report any dispatch or build failure to the orchestrator.

**Pending device verification.** In `verify.md` leave `VERDICT: PARTIAL` until Nicholas checks paired 0.1.2 with the released app. With phone locked, compare the audible last word, sanitized outcome and physical blanking for a long Hi Memo reply and typed phone read-aloud. Check a mid-read takeover, post-read turn, approval, interruption, silent answer, wake/reconnect and restart/re-pair. Confirm no old text, header or outline. No device actions during this run.

## Risks

- Engine completion and watch acknowledgement can differ from the last audible Bluetooth sample. Poll spacing, bridge draw and sleep can delay physical clearing. Tests assert the phone deadline exactly.
- An unsupported player may still speak after its ordinary display expires. Missing callbacks can hold a page across multiple per-item watchdogs. Document both and use the timing outcome to diagnose the route.
- The existing wall clock can jump if the system time changes. Keep a single clock domain and process-local state. Reboot discards the old answer and token.

## Open questions

None blocking.

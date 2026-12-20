# Decisions: 056-narration-paging
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Keep paging on the phone
- Options include extending the plugin with a new event or using its existing changed-version poll.
- Choice is the 0.1.1 poll and drawn-version click. The phone already owns the pages. Require the current page version back on a later paged poll before advancing automatically so a slow plugin can hold its place. Keep the 0.1.0 preview and current talk action.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Identify the actual reading at both reply callers
- Options include matching text, tracking all forced speech or attaching the live reply identity at dispatch.
- Choice is an optional tag from ChatHub and the Hi Memo BUDDY branch only. Both can speak for other chats and forced speech includes questions and Core. A message object plus pairing lifetime survives dispatch before the display listener and distinguishes identical answers.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Drive turns from audible Android ranges
- Options include elapsed time, a new utterance per page or the existing TTS listener.
- Choice is range starts for both queued and direct native phone submissions, with exact chunk offsets and per-ID cancellation. This preserves voice selection, audio and queue order. Watch synthesis, cloud playback, ambiguous cloud retries and engines without useful ranges stay manual because they give no reliable reading-to-playback position.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Keep the complete rendered answer
- Options include displaying only the spoken string, estimating proportions or verifying an ordered character mapping.
- Choice is to compare the existing page bodies with the final clean speech per live message, ignoring whitespace. Map code points back to UTF-16 offsets. Unmatched text stays readable by tap. This preserves code and links and avoids guessing where repeated phrases belong.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Reveal a speaking reply while the run is still working
- Options include waiting for the run to end, showing all partial results immediately or revealing the matching reply on playback progress.
- Choice is early reveal on the first verified range for a paged client. Waiting can hide an entire reading. Keep overlays above it and start the existing visible clock once. Preserve page position and manual choice on verified same-turn appends so a second message cannot reset the reader.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Hand control to the reader on interaction or loss of sync
- Options include catching up automatically, resuming after a delay or staying on manual pages for this answer.
- Choice is manual through the rest of the answer after a valid next-page tap, interruption, overlay or unreliable progress. This prevents a late range from undoing the tap or jumping past unseen text. A new answer can follow narration again.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Validate every click against a fresh screen
- Options include retaining text hashes and treating non-page versions as talk, or issuing versions per screen transition and accepting only a current match.
- Choice is a pairing-scoped version checked with a fresh main-thread view in the same operation as the action. Keep the original capability mode for legacy clicks. Identical replies, covered pages and stale final or empty versions must never advance a replacement or open the microphone. A current final page talks once narration is quiet.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Follow the matching pages before a speech substitution (round 1, F1)
- Options were whitespace-only comparison, ordered letter and digit comparison, or searching for a match after a difference.
- Choice supersedes the whitespace rule above. Compare Unicode letters and digits and keep original speech offsets. Ordinary list and table formatting then works. Stop before the first incomplete page because a later repeated phrase could refer to different text.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Give appended messages a fresh clock (round 1, F2, F5)
- Options were carrying all display state, restarting at page one, or keeping the page index and manual choice with a new clock.
- Choice is the third option. A live append keeps the preceding pages in order. After a long tool wait expires the interim display, restart the combined answer on page one so all of it is reachable. Each new key starts its own clock at reveal. Run end does not extend an already revealed key.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Keep intentional interruptions and failed-start retries (round 1, F3, F4)
- Options were blocking talk throughout playback, allowing every non-page click, or guarding only the automatic turn to the last page. Empty clicks could be rejected, trusted generally or tied to a failed start.
- Choice supersedes the quiet-only and blanket empty-version rules above. Give an automatic final turn 1.5 seconds of protection so a near-simultaneous tap cannot start listening. Keep other current talk clicks. Allow an empty retry only for the same eligible failed view because 0.1.1 also sends empty versions for unrelated local notices.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Reuse the view hash (round 1, F5)
- Options were a serial for each screen transition or adding answer identity to the existing hash.
- Choice is the hash with pairing generation and answer serial, checked against a fresh view on main. The existing page counter distinguishes turns and the serial separates identical replies. Keep the poll echo for pacing. No screen registry is needed.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Observe engine support at playback (round 1, F6)
- Options were inferring support from the selected package or recording whether the actual reading received ranges.
- Choice is one content-free summary per tagged phone reading with the bound package and range presence. Callbacks are optional and a pinned engine can differ from the system default. Manual paging remains available while device verification is pending.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Track only queued phone TTS (round 2, F1)
- Options were tracking both Android speech paths or reusing the routed `read-` registrations alone.
- Choice supersedes the direct tracking decision. The GitHub release includes the watch link and queues ordinary readings. Hi Memo forces the queue on every build (`app/build.gradle.kts` lines 55–58, `Voice.java` lines 732–736). Tracking only audible `readHere` requests covers both without a second map or watchdog. Direct reads on builds without the link and cloud fallbacks stay manual.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Time the final-page guard from the first poll echo (round 2, F2)
- Options were starting the countdown at the phone’s automatic turn or at the plugin’s first matching paged poll.
- Choice is to block talk from the automatic turn through the first 1,500 ms after that echo. Plugin 0.1.1 waits for drawing and retries before polling again (`glasses/plugin/buddy.js` lines 35–47, 74–88). A slow write can consume the whole window on the phone. Reuse the poll echo and record it once so later polls cannot postpone intentional talk.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Keep the live portion of a turn within one pairing
- A new message can arrive in a turn that started before pairing. Keep only answer objects heard by this pairing and verify that they still end the live turn. This prevents an append from pulling older text onto a newly paired screen.
- If the chat becomes incognito, keep the placeholder for that answer and its appends even if the switch changes back. The next user turn starts fresh. This keeps private text out of rendering and speech alignment.
- By Coder (GPT-6.3 Astra)

## Review round 1 disposition
- F1 accepted as a known limitation. A follow-up within a running answer can briefly restore Thinking and require manual paging. Preserve per-message visibility checks to avoid revealing a newer message prematurely. Include this case in the device check.
- F2 retained. The two source checks complement the behavior tests and may need updating when the callers change.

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

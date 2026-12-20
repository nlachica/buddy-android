# Decisions: 063-post-speech-idle
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-20 - Time the last confirmed playback
- Options were queue submission or drain, the last page range, global voice activity, or a per-part playback result.
- Choice is the final tagged audible Android `onDone` or current watch stream's `played` acknowledgement. Use the existing UTF-16 offsets to identify the final part. Page following can fail while narration succeeds, and synthesis or queue handoff can finish before the audio plays.
- By Planner (GPT-6.3 Astra)

## 2026-12-20 - Bind one outstanding reading to the live answer
- Options were matching text, keeping a second registry, or using the current and waiting items already in ReadQueue.
- Choice is one `Glasses.Reading` reference on `Shown`, bound by message identity and pairing generation at enqueue or when the message is heard, whichever comes second. A hold protects delayed starts and gaps without starting the countdown. The existing queue watchdog bounds each item. No speech event can create or revive an answer.
- By Planner (GPT-6.3 Astra)

## 2026-12-20 - Give the newest narrated suffix control
- Options were resetting everything on append, accepting every earlier completion, or transferring the live hold and replacing it when newer narration is queued.
- Choice is transfer and replacement for verified same-turn appends. Older playback cannot shorten a newer reading. A silent suffix keeps its own 60 seconds and any remaining narration gets its full grace, whichever ends later. Expired predecessors transfer no timing authority.
- By Planner (GPT-6.3 Astra)

## 2026-12-20 - Start from callback receipt and share one deadline
- Options were starting a delayed job on main, counting from the next draw, or using the timestamp already available at the playback callback.
- Choice is to capture receipt time before posting phone completion, reconcile it on main before time-sensitive actions and use the same deadline for rendering, clicks, cards and polls. Only a deliberate page advance after completion refreshes 30 seconds. Exclude only the part of approval coverage that overlaps the running clock. This prevents delayed work, automatic turns or repeated polls from granting extra time.
- By Planner (GPT-6.3 Astra)

## 2026-12-20 - Keep a bounded fallback on the phone
- Options were estimating playback length, extending every player and the plugin, or using the existing silent clock when no reliable end is available.
- Choice is the original 60-second reveal/turn budget for direct and cloud phone speech, final failure, cancellation or timeout. Release active and discarded waiting holds, log the outcome without content and keep the existing per-item watchdog. This avoids a false success or an indefinite hold. The paired 0.1.2 plugin already blanks explicit idle and the phone already forgets pairing and display state on restart.
- By Planner (GPT-6.3 Astra)

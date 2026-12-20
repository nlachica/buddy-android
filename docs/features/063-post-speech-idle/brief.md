---
type: brief
feature: 063-post-speech-idle
created: 2026-12-20
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 063-post-speech-idle

## Ask (verbatim, never edit)
Clear glasses 30 seconds after narration ends

## Goal
Nicholas: "Maybe do 30 seconds of inactivity after the end of the message has been read instead."
Buddy fork.14 with MemoMind plugin 0.1.2 paired. Keep the displayed answer alive during actual narration, even past 60s, then clear it after 30 seconds of inactivity starting at completion of the final spoken chunk for that answer. Do not start from generation, enqueue, first draw, page turn during speech, or intermediate chunk completion. A deliberate page turn after completion gets a fresh 30 seconds. Preserve manual page control, approval pause/resume, and existing 60s for silent replies. Preserve note timing, pairing, empty idle and privacy. Prefer phone-only minimal change, no plugin reimport or new setting. Account for appended answers, delayed and stale callbacks, cancellation, errors, unsupported or missing playback signals and reboot. Avoid hanging forever, document any fallbacks. Check actual voice paths for Hi Memo and typed read-aloud, distinguish playback completion from queue submission.
Done when: deterministic clock tests for long multi-chunk playback and boundary before/at 30s, page interaction, stale events, interruptions, cards, new replies, silent and unsupported paths. Verify no clipping during ongoing speech or revival after expiry. Run relevant Java and plugin regression suites plus CI and update guide. Separate real glasses tests pending. Only 063 branch CI pushes approved. No live phone actions, new services, main push, PR, merge or release by workers.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

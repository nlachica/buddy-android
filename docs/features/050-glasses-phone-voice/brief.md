---
type: brief
feature: 050-glasses-phone-voice
created: 2026-12-17
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 050-glasses-phone-voice

## Ask (verbatim, never edit)
The actual audio was a bit slow though / Phone's own voice for glasses (instant)

## Goal

Nicholas (2026-12-17, after testing 2.9.0-fork.9): "Ok yeah that was faster. The actual audio was a bit slow though."
Question card answer: "Phone's own voice for glasses (instant)".

Measured on 18:58: question in at 36.06, first text 42.13, end 44.49, glasses audio route active 44.08, then a network
request at 44.32. Settings: voice_output = chatgpt (cloud voice, starts only after the whole reply), so Hi Memo
replies wait for the full reply plus a cloud speech round trip.

Make Hi Memo replies spoken on the glasses (GlassesLink -> Voice.speak, feature 046) use the phone's own speech
engine (phone_speech_engine setting, offline, instant), whatever voice_output is. Every other read-aloud keeps
voice_output as today. Keep it small. Start speaking as soon as possible: if the phone engine can start on the
first sentence while the rest streams, do that; otherwise speak the full reply right when it ends.
Done = glasses replies start speaking within ~0.5 s of the reply text being ready, on the phone engine, routed to
the glasses as today; other read-aloud paths unchanged; a unit test where possible.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

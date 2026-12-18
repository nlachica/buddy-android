# Decisions: 050-glasses-phone-voice
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-17 - A phone-voice flag on Voice.speak, read through ReadQueue in both builds
- Options: a flag on `Voice.speak` that queues the reading with `chatgpt=false, own=false`; a direct `phoneSpeak` call
  when nothing is queued; `GlassesLink` calling `WatchVoice` itself; changing `Voice.here()`.
- Choice: the flag, always through the queue, because the queue already reads such an item with the phone's engine (on the
  phone, or streamed to a picked Watch), keeps order, and waits for a cloud reading from another chat instead of talking
  over it (the direct call would overlap it in the F-Droid build). `Voice.speak`'s guards stay; only `GlassesLink` passes true.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - No first-sentence streaming; each reply block is spoken when it arrives
- Options: forward text deltas from `buddy-run` through `ChatHub` to the glasses listener; speak whole blocks.
- Choice: whole blocks, the brief's own fallback, because reply text does not stream today (research) and the plumbing
  is feature-sized against "keep it small".
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Start the phone's engine when the Hi Memo question arrives
- Options: leave it cold (the first reply after a restart pays the engine's start); `Voice.warm` in `GlassesLink.deliver`.
- Choice: warm it, only when no engine was started yet, because with a cloud `voice_output` the engine is otherwise never
  running and the first test after an update is the cold case. It is the call `Voice.routed` already uses.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The glasses switch is not started earlier in this feature
- Options: call `AudioRoute.waiting` at the question too; leave 047's switch at reply time.
- Choice: leave it, because a try begun at the question times out before the reply and marks the switch failed (also
  while Android's headset service is still pending in a fresh process), so it needs new `GlassesAudio` state, and the
  glasses normally stay the active headset between replies. Two log lines (`speak`, `voice start`) show on the phone
  whether the switch is what remains; if so it is a follow-up.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The glasses speak the same cut text they show (3000 characters)
- Options: speak the full reply; speak the cut string.
- Choice: the cut string, because Android's engines refuse more than 4000 characters and such a reading ends silently,
  which the ChatGPT voice did not do. Other read-aloud paths are untouched.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The glasses speak the full reply; only a reading over the engine's limit is split (replaces the entry above)
- Options: speak the 3000-character display cut; speak the full text and let one over 4000 characters end silently;
  speak the full text, split into ordered parts within `TextToSpeech.getMaxSpeechInputLength()`.
- Choice: the split, because the brief asks for the full reply and the cut dropped the end of a 3,500-character answer
  that fits in one request (plan review round 1, F1). A pure `WatchVoice.chunks(text, max)` cuts at whitespace and never
  inside a surrogate pair; the parts are queued in order. Only phone-voice (glasses) readings are split; the display
  cut and the other read-aloud paths stay as they are.
- By: Planner (claude-fable-5-2), on Plan Reviewer F1

## 2026-12-17 - The cloud bypass is proven in CI, the device check only times and listens
- Options: read it off logcat on the phone; prove it in the queue test from the production voice selection.
- Choice: CI, because the ChatGPT voice's requests carry neither log tag and a failed cloud attempt also ends in a phone
  voice start (plan review round 1, F2). The queue test is fed `WatchVoice.voices(true, ...)`, and the two call sites
  are grepped.
- By: Planner (claude-fable-5-2), on Plan Reviewer F2

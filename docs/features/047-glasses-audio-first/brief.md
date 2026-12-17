---
type: brief
feature: 047-glasses-audio-first
created: 2026-12-17
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 047-glasses-audio-first

## Ask (verbatim, never edit)
Add the MemoMind glasses to the auto audio priority list as priority 1 when on

## Goal

Nicholas (2026-12-17): "U know how we made that auto audio thing for buddy? With the priority list? Maybe adding the
memomind glasses as part of that too priority 1 when detected to be on would be good too"

Add the MemoMind glasses to Audio device = Auto's priority list (016-audio-auto-priority, 031, 033) as **priority 1**:
when the glasses are connected and on, Buddy's voice (read aloud, replies, live voice, and dictation input if the
glasses' Handsfree link works for it) goes to the glasses, ahead of any other headset (e.g. Arctis), the Galaxy
Watch and the speaker. When they're off or disconnected, Auto falls back to today's order unchanged.

## Facts known

- The glasses pair as classic Bluetooth "MemoMind One-DFB3" (BR/EDR, profiles AudioSink/A2DP, Avrcp, Handsfree, SPP).
  Name prefix "MemoMind" identifies them; don't hardcode the -DFB3 suffix.
- Earlier, with Auto, glasses audio went to the Arctis headset instead (Android's own routing picks the latest
  headset); that's what this fixes.
- 046 (this week) makes Hi Memo replies (GlassesLink) speak via Voice.speak; that should land on the glasses.
- "Detected to be on": connected over Bluetooth is the signal available. Research whether MemoMind/the glasses expose
  worn/awake state cheaply (the MemoMind SDK research in docs/features/039-glasses-app and 043 may cover it); if not,
  connected = on.
- Keep the pick working in the Settings → Voice → Audio device list and the GUIDE text (fork sentence about Auto's
  order). Watch rules (033 worn-only) stay.
- Media routing to a specific A2DP device can't be forced by setCommunicationDevice; the glasses' Handsfree (SCO)
  device can. Research which mechanism fits each path (read aloud = media stream, live voice = communication mode).

## Done when

- With glasses + another Bluetooth headset connected and Audio device = Auto, Buddy's read aloud and live voice
  play on the glasses.
- Glasses disconnected: behaviour identical to today (tests cover pick order).
- Unit tests for the new order; CI green.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

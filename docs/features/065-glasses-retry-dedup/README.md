# Glasses retries and speech echoes

## Retries

A repeat can join an open glasses chat reply up to and including 10 seconds
after the original request. The key must be nonempty and match after
lowercasing, removing straight and curly apostrophes, and treating other
non-letter and non-number characters as separators. Joining replays earlier
text and shares subsequent text and completion without another send or
readout. Retries never extend the window.

Pending question answers check their own chat first. Ordinary requests
check the latest turn before choosing a chat, then the selected chat's turn
if the request passes the echo filter. This handles a chat becoming busy
after the first send. Core mode uses echo filtering only.

## Echoes

Buddy compares incoming speech with recent glasses readouts in memory.
Each readout remains eligible for 60 seconds plus 400 milliseconds per word
up to 600 words, for a maximum of five minutes from registration. Playback
duration is estimated. Expired entries are pruned on the next add or check.

For an input of n words, at least three words are required and at least 70%
of the input must match within a single readout window of at most
`n + floor(n / 3) + 1` words. Order is ignored and each occurrence counts
once. A match ends the incoming reply silently.

Standalone option labels and positions are exempt from echo filtering.
For a recognized choice in a sentence, both texts must also contain a
localized question prompt or options marker outside the label. Free-form
and ambiguous answers use the ordinary overlap rule.

## Limitations and tests

An intentional repeat can join an earlier reply, even after a chat switch.
A genuine follow-up that reuses enough spoken words can be dropped.
Short echoes and heavily mistranscribed speech can pass through.

`GlassesLinkTest` and `CoreModeTest` cover timing boundaries, shared replies,
chat routing, word overlap, localized questions and Core state transitions.
Some checks inspect source order or simulate chat listeners. Hardware testing
of microphone pickup, playback timing and reconnects is pending.

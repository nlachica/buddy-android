# Decisions: 052-glasses-voice-answers
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - One matcher: extract `CodexLive.choice`, fix "the second one"
- Options: (a) reuse `Bubble.listenForCard`'s matching (no ordinals, inline in a listener); (b) a new matcher in `GlassesLink`; (c) extract the option loop of `CodexLive.answerCard` into a pure `choice(options, words)` used by both.
- Choice: (c), because the brief says reuse and wants "the second one", which only `CodexLive` has. Its bug (the "one" of "the second one" also matches option 1) is fixed there: cardinal words count only when no ordinal word was said. `listenForCard` is not touched (global behaviour, out of scope).
- By: Planner claude-fable-5-2

## 2026-12-19 - The reply ends once the question is read; the turn stays and a new one carries the answer
- Options: (a) keep the reply open until the card is answered; (b) end the reply at once; (c) end it when Buddy has finished reading the question (2 s to 30 s), keep the `Turn` with the question it said, and start a new `Turn` on the reply of the utterance that answers.
- Choice: (c). MemoMind listens again only after a reply ends (inferred, unverified), and its microphone should not open over Buddy's own voice. The turn is not marked handed, so an answer given on the phone still gets its reply read aloud.
- By: Planner claude-fable-5-2

## 2026-12-19 - What counts as an answer
- Options: free text only with 2+ words (as `CodexLive`); any unmatched utterance (as "Answer cards by voice" and the brief); a cancel word; an age limit.
- Choice: any unmatched utterance is the typed answer, but only when this glasses turn said that exact question and it is still the shown card (5 minutes at most by the card's own limit). No cancel word, no extra age limit: the agent reads an off-topic answer in context, as it would read today's note. Two or more options matched: asked again, twice at most, then text only.
- By: Planner claude-fable-5-2

## 2026-12-19 - Approvals, hands-on and queued questions stay on the phone
- Options: voice for every `ask`; voice only for a shown question without a step on the screen.
- Choice: the second. Approvals by the brief. A question with `highlight` needs the phone in hand and may be a password step, so a spoken "done" must not close it. A question queued behind another chat's card is said when it becomes the shown one.
- By: Planner claude-fable-5-2

## 2026-12-19 - The phone does not read a question the glasses turn says
- Options: leave `Bubble.speakCard` alone (the question is read twice with Read replies aloud on, and "Answer cards by voice" opens the phone's microphone); skip it for a question whose chat has a live Hi Memo turn.
- Choice: skip, for that case only. Approvals and other chats are read as before.
- By: Planner claude-fable-5-2

## 2026-12-19 - Scope: only while the glasses reply is live (pending Nicholas)
- Options: (A) questions raised during the live reply (first 2 minutes); (B) also after the handover, as long as the run goes on.
- Choice: A, as the brief says "during a glasses turn"; asked in plan.md "Questions for Nicholas".
- By: Planner claude-fable-5-2

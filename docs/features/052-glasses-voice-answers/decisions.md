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

## 2026-12-19 - A voice question is marked where it is raised, and known by its card, not its text (plan review F1, F3, F4)
- Options: (a) tell it by the shown card's shape (options, not hands-on) and compare the text at delivery; (b) mark it at the source and keep the card object as its identity.
- Choice: (b). Only the `ask` tool (new `BuddyService.askTool`, one caller) without a screen step marks a card `voice`, and only if its chat has a live Hi Memo turn when it is raised. Buddy's own questions (first use of an app, which stores "Trust"; the takeover reminder; the pairing code) and a question that was already waiting when a Hi Memo note arrives are never voice questions. The turn keeps the `Card` object it read; an utterance answers only that same object, so a replacement with the same words is not answered.
- By: Planner claude-fable-5-2

## 2026-12-19 - "Answer cards by voice" does not listen during a Hi Memo run (plan review F2)
- Options: leave the phone's card listening alone (with both voice switches on and the phone unlocked, a "yes" through the glasses' microphone approves); switch it off for the chat's cards while its Hi Memo turn is live; or for the whole run that Hi Memo started.
- Choice: the whole run (until the `Turn` is released), because the brief says approvals are never approved by voice and a late approval is the common case for longer work. The card is still read aloud. Other chats unchanged.
- By: Planner claude-fable-5-2

## 2026-12-19 - The matcher is local to the glasses; `CodexLive` is not touched (plan review F5; replaces the first decision)
- Options: (c) of the first decision, a shared `CodexLive.choice` with its number rule (a number anywhere in up to four words); a glasses-only pure `GlassesLink.choice`.
- Choice: glasses-only. Names as "Answer cards by voice" matches them; a position only when the whole utterance is a choice phrase ("two", "number two", "the second one"). "In two weeks" stays the user's own answer. Live keeps its behaviour, so nothing is shared but one line of normalising.
- By: Planner claude-fable-5-2

## 2026-12-19 - The "which one?" retry is text only (plan review F6; amends "What counts as an answer")
- Options: speak the retry and wait for the speech before ending the reply; text only.
- Choice: text only, in the glasses' text pane. Nothing of Buddy's is spoken for MemoMind to hear, so the limit of two retries is dropped.
- By: Planner claude-fable-5-2

## 2026-12-19 - A Live voice call does not approve a Hi Memo request either (plan review round 2 F1)
- Options: leave `CodexLive.answerCard` alone (a call started in that chat takes a spoken "yes" as the approval, as in any chat); for an approval of a chat with a Hi Memo run, have Live point to the phone's screen.
- Choice: the second, with the same `GlassesLink.runs` check as "Answer cards by voice", because the brief says these approvals are never given by voice. Two lines in `CodexLive`; questions in Live and other chats are as today.
- By: Planner claude-fable-5-2

## 2026-12-19 - Matcher order: whole name, then position, then names inside (round 2 F3; amends the glasses matcher)
- Options: names first (round 1: "the second one" picks an option named One); positions first (an option named Two in first place loses to its number); whole name, then a whole choice phrase, then names inside the utterance.
- Choice: the third. Names inside use `listenForCard`'s comparison, single characters included ("B please"). Two or more names are `UNCLEAR` on the glasses only.
- By: Planner claude-fable-5-2

## 2026-12-19 - Once the reply has ended for a question, the turn claims no further question (round 2 F4)
- Options: let the poll say a later question on the ended reply (spoken, never shown, yet answerable); stop being "live" at that reply end.
- Choice: the second: `RUNS` goes false there, as at the handover. A later question is read by the phone as any card. A voice answer starts a new turn and reply, where the next question is said.
- By: Planner claude-fable-5-2

## 2026-12-19 orchestrator: plan loop ended at round 3 (REVISE, one blocker)
Round 3 F1 is binding for the coder: the phone-only guard (confirm/approval/app-trust and first-use permission choices can never be answered by voice) must run **before** the options branch in CodexLive ask/answer handling, so a spoken "second" can never select Trust or any permission option. Add a test: a pending app-trust/first-use permission prompt in a Hi Memo turn plus a spoken option answer leaves the prompt unanswered and tells him to use the phone. Everything else in plan.md stands.

## 2026-12-19 - One Live guard, before the options branch (round 3 F1, as the orchestrator bound it)
- Options: keep the plan's check in the approval branch and add another for permission prompts; one pure `GlassesLink.phoneOnly(chat, voiceCard)` (a Hi Memo run and not a voice question) before both branches.
- Choice: the one guard. It replaces the approval-branch check, and also covers Buddy's own questions, screen steps and questions raised after the glasses reply ended. Chats without a Hi Memo run are as before.
- Test: `Bubble` and `CodexLive.answerCard` need Android, so `aSpokenOptionNeverAnswersAPermissionPrompt` checks the pure decisions and reads the source for the guard's place before the options branch. Behaviour on the device: P10 also says "second" to a first-use prompt and expects the card and the app setting unchanged.
- By: Coder claude-sonnet-5-5

## 2026-12-19 - A card keeps "phone only" after its Hi Memo run (code review 1, F1)
- Options: stamp each card when it is raised during a run, and again the ones already waiting when a run starts; stamp the chat's cards once, when its turn is released.
- Choice: at release (`Bubble.keepOnPhone`), shown and queued cards other than voice questions. One site covers cards raised before and during the run. A card a member raises after the release is not a Hi Memo run's card and is as before.
- By: Coder claude-sonnet-5-5

## 2026-12-19 - Incognito switched on during a Hi Memo run ends the glasses part (code review 2, F1)
- Options: release the turn (drops the approval guard for later cards); keep it, with its reply ended and marked handed over.
- Choice: the second. The read question is forgotten, `RUNS` stays (not live), and no run-end notification is sent for the incognito chat. Switching Incognito off again does not reopen the reply.
- By: Coder claude-sonnet-5-5

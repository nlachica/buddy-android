# Plan: 052-glasses-voice-answers

Planner claude-fable-5-2, 2026-12-19. J = `app/src/main/java/app/buddy/assistant`, T = `app/src/test/java/app/buddy/assistant`.

## Goal

When the chat that answers a Hi Memo request calls `ask` during that glasses turn, the glasses reply says the question
and its options (read aloud in the glasses and written in the reply text), instead of "Buddy needs your OK on the
phone." The next Hi Memo utterance (Continuous Conversation, or after "Hi Memo") answers that question: an option by
its words or number ("yes", "the second one") or anything else as the user's own answer. It resolves the card and is
not sent to the chat as a message. Approval cards stay on the phone: announced as today, never answered by voice. It
works with the phone locked.

Done-when:
- D1. A question raised in a live glasses turn is spoken and shown with its options.
- D2. The next utterance answers it (option by name, option by number, or free text), the card closes, no new turn starts, and the rest of the run is spoken on the glasses.
- D3. An approval card is only announced; no utterance approves, denies or changes it.
- D4. D1 and D2 work with the phone locked.

Non-goals:
- Answering approval cards by voice.
- Changing "Answer cards by voice" (`Bubble.listenForCard`) or read-aloud for other chats.
- Questions with a step on the phone's screen (`ask` with `highlight`, `browser_highlight`): the user holds the phone anyway, and a spoken "done" must not close a password step. They are announced as cards are today.
- Questions raised when no glasses turn is live: a typed turn, or after the 2-minute handover (see Questions for Nicholas).
- The glasses display plugin (039/051): it keeps showing the card's text without options.
- The click-to-talk path of the plugin (`Glasses.tap`).

## Design

All in the Hi Memo path (`J/GlassesLink.java`, `Phone` and `Turn`), plus one shared matcher and a three-line change in `Bubble`.

**1. Saying the question (`Turn.run`, the 1 s poll).** Each tick the turn looks at the bubble's shown card. It is a
*voice question* when `b.pendingChat() == chat`, `b.pendingOptions() != null` and it is not hands-on (new accessor
`Bubble.pendingHandsOn()`). A voice question whose text differs from `asked` (the one this turn already said) gives a new
`Phrase.QUESTION`, which outranks `CARD`. The turn then:
- builds the words with the existing string `voice_card_question` ("Buddy asks: %1$s Options: %2$s", options joined with ", ") through `Voice.spoken`,
- `reply.text(words)` and `Voice.speak(app, words, true)` (the same pair `onMessage` uses for a reply),
- sets `asked` = the card's text, `askedAt` = now, `said = true`.

Everything else keeps today's path: an approval, a hands-on question, or a question queued behind another chat's card
gives `CARD` ("Buddy needs your OK on the phone.") once. A queued question is said when it becomes the shown card.
`cardWaiting` counts as waiting only once the bubble shows some card, so the one tick between the tool thread's count
and the bubble's `showCard` can't say "on the phone" for a question.

**2. Ending the reply so MemoMind listens.** MemoMind listens again only after the reply ends (research: inferred from
its strings, not checked on the device). So the turn ends the reply once the question is read: on a later tick, when
`askOver(now - askedAt, Voice.isSpeaking())` holds (at least 2 s since it was said and nothing speaking, or 30 s at
most), it calls `reply.end()`. Waiting for the speech keeps MemoMind's microphone from opening over Buddy's own voice.
The turn is **not** released and not marked `handed`: it stays in `turns` with `asked` set, keeps its listener and wake
lock, and keeps polling. `Reply.end()` is idempotent and `text()` after it is a no-op (`GlassesLink.java:416-441`), so
the rest of `Turn` needs no change:
- answered on the phone instead: later BUDDY messages are still read aloud (`onMessage`), and since `reply.gone()` is now true the run's end notifies the phone (`notifyPhone`), which the glasses show;
- never answered: `ask` returns NO ANSWER after 5 minutes, the run ends, same notification;
- the 120 s handover applies as today.

**3. Taking the answer (`Phone.deliver`, before `target()`).** After the empty/Buddy-off check:
`cs = bubble.pendingChat()`, `t = turns.get(cs.id)`, then the pure
`answer(t.asked, b.pendingConfirmText(), b.pendingOptions(), text)`:
- `NOT_ASKED` when `asked` is null, the shown text is not `asked`, or options are null (an approval). The utterance takes today's path unchanged.
- an option index: `b.pickFromApp(option)`.
- `TYPED` (no option matched): `b.changeFromApp(text)`, which for a question is the typed answer ("ANSWER (typed by the user)"). Only reached with non-null options, so it can never answer an approval.
- `UNCLEAR` (two or more options matched): the card stays. `r.text` + speak "I didn't catch which one. Options: …" and `r.end()`. At most twice per question (as `listenForCard` asks twice); after that the reply is the text "Buddy needs your OK on the phone." without speech, so Buddy can never talk to itself in a loop.

After a pick or typed answer: `r.text` + speak "Got it: <option or the words, clipped at 80>." (so a mishearing is
noticed), `t.release()` (its reply has ended; nothing is notified), then a new `Turn(cs, r)` in `turns` with `listen(hub)`, exactly
as `deliver` does after `sendGlasses`. It carries the rest of the run on the new reply. Nothing is sent to the chat, so
no note and no new turn. Because the check is by the asking chat's own `Turn`, it also works with
`glasses_chat = last_used`, where `target()` would skip the running chat. All of this is on the main thread, as the
bubble calls and `Turn` already are, so card state can't change between the check and the answer.

An utterance answers a card only if this glasses turn said that exact question (`asked` equals the shown text) and the
card is still up (5 minutes at most). There is no cancel word: "never mind" or an unrelated sentence becomes the typed
answer, which the agent reads in context. Today the same words would reach it as a note after the question.

**4. The matcher.** The brief names "Answer cards by voice", but that matcher (`Bubble.listenForCard`) is inline in a
listener and has no ordinals; "the second one" exists only in `CodexLive.answerCard`, where it matches two options
("one" and "second") and re-asks. Extract the option loop of `CodexLive.answerCard` (`CodexLive.java:640-655`) into a
pure package-private `static int choice(List<String> options, String words)`: the option's index, `NONE` (-1) or
`UNCLEAR` (-2). Same normalising and same rules (an option's words contained, or its number when the utterance has
at most 4 words; exactly one option must match), with one fix: number words are two tiers, ordinals
(`first|1st`, `second|2nd`, …) and cardinals (`1|one`, `2|two`, …), and cardinals count only when no ordinal word was
said. "The second one" then picks option 2. `CodexLive.answerCard` calls `choice` and keeps its own rule that a single
unmatched word re-asks; the glasses take `NONE` as the typed answer whatever its length, as the brief and
`listenForCard` do. `listenForCard` is not touched.

**5. No second reading by the phone.** With "Read replies aloud" on, `Bubble.speakCard` would read the same card and,
with "Answer cards by voice", open the phone's microphone. `speakCard` returns early for a question
(`card.options != null && card.open`) whose chat has a live, not handed-over Hi Memo turn: `GlassesLink.says(chatId)`,
a plain static set of chat ids in `GlassesLink` (added in `Turn.listen`, removed in `release` and at handover; main
thread only), so `Bubble` never initialises `Phone`. Approvals and every other chat are read as today.

Alternatives considered:
- Keep the reply open until the answer comes: MemoMind would not listen again, so no hands-free answer.
- Listen with the phone's microphone (`listenForCard`): refuses on a locked phone, competes with MemoMind's microphone, and is the global behaviour the brief leaves alone.
- A second matcher written in `GlassesLink`: duplicates `CodexLive`'s, against "reuse that matcher".
- Move `listenForCard` to the shared matcher too: changes "Answer cards by voice" for other chats, out of scope.
- Send the utterance as a note and let the agent read it: that is today's behaviour; the card never closes.
- Add the options to the display plugin's waiting view: a different surface, not needed for the brief.

## Steps

1. **Matcher.** `J/CodexLive.java`: extract `choice(options, words)` with the two-tier number words; `answerCard` uses it. `T/CodexLiveTest.java`: tests (see Test plan).
2. **Pure decisions.** `J/GlassesLink.java`: `Phrase.QUESTION` and a `question` parameter on `phrase`; `askOver(long ms, boolean speaking)`; `answer(String asked, String shown, List<String> options, String words)` with `NOT_ASKED`, `TYPED` and `CodexLive.choice`'s values. `T/GlassesLinkTest.java`: update `progressCardAndHandover` for the new parameter and add tests.
3. **Bubble.** `J/Bubble.java`: `boolean pendingHandsOn()` (`pendingConfirm != null && handsOn`); the early return in `speakCard`. `J/GlassesLink.java`: the static set and `says(String chat)`.
4. **Wiring.** `J/GlassesLink.java` `Turn`: fields `asked`, `askedAt`, `unclear`; the question branch and the reply end in `run`; set upkeep in `listen`/`release`/handover. `Phone.deliver`: the answer path before `target()`. `app/src/main/res/values/strings.xml`: `memo_picked` ("Got it: %s."), `memo_unclear` ("I didn’t catch which one. Options: %s"), English only like the other `memo_*`. Log lines on tag `BuddyGlasses`, never the spoken words: `question`, `question reply end <ms> speaking=<bool>`, `answer option <i>/<n>`, `answer typed <k> words`, `answer unclear <try>`.
5. **Docs.** `docs/GUIDE.md` Hi Memo section (`:144`): replace "Answer cards on the phone." with: a question from the answering chat is read out with its options and the next thing you say answers it (an option, its number, or your own words), also with the phone locked; approvals and questions with a step on the screen are answered on the phone; anyone who can speak to your glasses can answer a question. One line in the 052 `decisions.md` for anything decided while coding.

## Test plan

CI is the gate (`./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease` and the other jobs of
`build.yml`, on the PR); `java` does not run in the phone's Linux (research), so the Coder pushes and reads the PR
checks. `Phone`/`Turn` need Android, so their decisions are the pure functions of step 2.

| Done-when | Proof |
|---|---|
| D1 | `GlassesLinkTest`: `phrase` gives `QUESTION` for a fresh voice question, also when `card` is already true (queued then shown), not again once said, `HANDOVER` still wins at 120 s, and every old assertion holds with `question=false`. `askOver`: false at 1.9 s; false at 5 s while speaking; true at 2 s silent; true at 30 s speaking. Device check P1. |
| D2 | `CodexLiveTest` `choice` on `[Yes, No]`, `[Monday, Tuesday, Friday]`: "yes" → 0; "the second one", "number two", "2", "second" → 1; "the first one" → 0; "one" → 0; "Tuesday please" → 1; "next Thursday" → `NONE`; "Buddy asks send it options yes no" → `UNCLEAR`; an ordinal in a sentence of 5+ words → `NONE`. `GlassesLinkTest` `answer`: index, `TYPED` for one unmatched word, `NOT_ASKED` when `asked` is null or differs from the shown text. Code review: the answer path returns before `sendGlasses`. Device checks P2, P3. |
| D3 | `GlassesLinkTest`: `answer(asked, shown, null, w)` is `NOT_ASKED` for "yes", "approve", "deny", "the first one" and a long sentence; `phrase` still gives `CARD` with `question=false`. Code review: `changeFromApp`/`pickFromApp` are called only behind non-null options; `answerFromApp` is not called. Device check P5. |
| D4 | No lock check in the path; `Bubble.answerFromNotice` already answers a question on the lock screen through the same `answerOption`. Device check P4. |
| Out of scope untouched | `git diff main -- J/Bubble.java` shows only `pendingHandsOn` and the `speakCard` early return. |

This is not a streaming audio detector (no threshold, no wake word): the negative-corpus rule does not apply.

**Device checks, pending for verify.md (`VERDICT: PARTIAL` until Nicholas has done them on the released build).** The run
can't speak to the glasses. Each is read off `logcat -s BuddyGlasses`:
- P1. "Hi Memo, ask me a question with two options" in the Glasses chat: the question and options are heard and shown; log `question`, then `question reply end`.
- P2. Without "Hi Memo" (Continuous Conversation): "the second one". Log `answer option 2/2`; "Got it: …" and the rest of the reply are heard; the chat shows "answered", no new user message.
- P3. A free answer ("next Tuesday"): log `answer typed`. Also once with "Hi Memo, …" after letting the listening lapse.
- P4. P1 and P2 with the phone locked.
- P5. A request that needs a `confirm`: the reply says "needs your OK on the phone"; saying "yes" does not approve it (the card is still up on the phone).
- P6. No self-answer: no `answer` line appears before he speaks (MemoMind did not hear Buddy reading the question).
- P7. With Read replies aloud on: the question is read once.

Run-time fallbacks if the device behaves otherwise: MemoMind does not listen again → he says "Hi Memo, <answer>"
within the card's 5 minutes, same path. It hears Buddy's own reading → a full echo names two or more options and is
`UNCLEAR`, asked again twice at most, then silent. Voice fails altogether → the card is still on the phone and in its
notification, as today.

## Risks

- **MemoMind's listening is unverified.** If it opens the microphone before the reply ends and hears only the tail of the options, that echo could pick the last option. The wait for the speech to end and the two-or-more-options rule cover the likely cases; P6 checks it. A wrong pick on a question is recoverable (the agent still needs `confirm` for anything outward-facing), but see the next point.
- **`ask` used as an approval.** An agent may ask "Send it? Yes / No" and act on "yes" in a Bypass chat. Anyone who can speak to the glasses, or holds the Hi Memo key, can then answer it. The key holder can already write to that chat; the GUIDE line says so plainly.
- **An unrelated next sentence becomes the answer.** Accepted: only right after the question was said on the glasses, and the agent reads it in context.
- **`CodexLive` behaviour changes** for "the second one"-style answers only (they now pick instead of re-asking). Covered by the `choice` tests.
- **A hands-on or queued question says "needs your OK on the phone"**, wording made for approvals. Today's wording, left alone.

## Open questions

None blocking.

## Questions for Nicholas

1. After two minutes Buddy ends the glasses reply and keeps working. If it then has a question, should it still speak up in the glasses?
   - **A (recommended, planned): no.** Only during the live reply, as agreed in the brief; a later question waits on the phone with its notification, as today. Simplest, and Buddy never talks unprompted minutes later.
   - B: yes, for as long as the run Hi Memo started is going. Small extra (the poll keeps watching for questions after the handover), but Buddy may start speaking in your glasses up to 15 minutes later.

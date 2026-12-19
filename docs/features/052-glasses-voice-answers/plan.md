# Plan: 052-glasses-voice-answers

Planner claude-fable-5-2, 2026-12-19 (revised after plan review rounds 1 and 2). J = `app/src/main/java/app/buddy/assistant`, T = `app/src/test/java/app/buddy/assistant`.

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
- Changing "Answer cards by voice" (`Bubble.listenForCard`) or read-aloud for chats without a Hi Memo run.
- Questions Buddy itself asks (first use of an app, the takeover reminder, the pairing code): they set permissions or hand the screen back, so they stay on the phone.
- Questions with a step on the phone's screen (`ask` with `highlight`, `browser_highlight`): the user holds the phone anyway, and a spoken "done" must not close a password step. They are announced as cards are today.
- Questions raised when no glasses turn is live: a typed turn (also when a Hi Memo note arrives while its question waits), or after the 2-minute handover (see Questions for Nicholas).
- The glasses display plugin (039/051): it keeps showing the card's text without options.
- The click-to-talk path of the plugin (`Glasses.tap`).

## Design

All in the Hi Memo path (`J/GlassesLink.java`, `Phone` and `Turn`), plus a mark on the card (`Tools`, `BuddyService`,
`Bubble`), two guards in `Bubble`'s cards-by-voice and one in `CodexLive`.

**1. Which card is a voice question (decided when it is raised).** Only the agent's own `ask` without a step on the
screen, raised while its chat has a live Hi Memo turn. Not decided from the card's shape: Buddy's own questions look
the same (first use of an app, `Tools.java:1256`, where "Trust" is kept as the app's permission; the takeover reminder,
`TakeOver.java:415`; the pairing code, `Background.java:1785`).
- `BuddyService.askTool(question, options, handsOn, stepDone)`: new, called only by `case "ask"` (`Tools.java:790`). `askQuestion` keeps its signature and its other callers. Both run today's body; `askTool` passes `!handsOn` on as `voice`, `askQuestion` passes false.
- `Bubble.askQuestion(…, boolean voice)` (one caller): sets `Card.voice = voice && GlassesLink.says(chat)` before `showFrom`, so before the card is shown or queued. A question that was already waiting when a Hi Memo note arrives is therefore not a voice question.
- `Bubble.voiceCard()`: the shown `Card` as an `Object` when it is still waiting (`pendingConfirm == shownCard.cb`) and `voice`, else null. This object is the question's identity for reading and for answering.
- `GlassesLink.RUNS`, a static `Map<String, Boolean>` (main thread only, so `Bubble` never initialises `Phone`): chat id → is the reply still live. `Turn.listen` puts true; the handover, and the reply end after a question (3), put false; `release` removes it. `says(chat)`: true (a live turn). `runs(chat)`: present (a Hi Memo run, handed over or not).

**2. Saying the question (`Turn.run`, the 1 s poll).** Each tick: `q = says(chat.id) && b.pendingChat() == chat ? b.voiceCard() : null`.
A `q` that is not `asked` (the one this turn already said) gives a new `Phrase.QUESTION`, which outranks `CARD`. The
turn then:
- builds the words with the existing string `voice_card_question` ("Buddy asks: %1$s Options: %2$s", options joined with ", ") through `Voice.spoken`,
- `reply.text(words)` and `Voice.speak(app, words, true)` (the same pair `onMessage` uses for a reply),
- sets `asked = q`, `askedAt` = now, `said = true`.

Everything else keeps today's path: an approval, any other question, or a voice question queued behind another chat's
card gives `CARD` ("Buddy needs your OK on the phone.") once. A queued voice question is said when it becomes the shown
card. `cardWaiting` counts as waiting only once the bubble shows some card, so the one tick between the tool thread's
count and the bubble's `showCard` can't say "on the phone" for a question.

**3. Ending the reply so MemoMind listens.** MemoMind listens again only after the reply ends (research: inferred from
its strings, not checked on the device). So the turn ends the reply once the question is read: on a later tick (which
looks for a new question first, so one raised in the same second is said before the reply can end), when
`askOver(now - askedAt, Voice.isSpeaking())` holds (at least 2 s since it was said and nothing speaking, or 30 s at
most), it calls `reply.end()` and puts `RUNS` false for the chat (the reply is no longer live). Waiting for the speech
keeps MemoMind's microphone from opening over Buddy's own voice.
The turn is **not** released and not marked `handed`: it stays in `turns` with `asked` set, keeps its listener and wake
lock, and keeps polling. `Reply.end()` is idempotent and `text()` after it is a no-op (`GlassesLink.java:416-441`), so
the rest of `Turn` needs no change:
- answered on the phone instead: later BUDDY messages are still read aloud (`onMessage`), and since `reply.gone()` is now true the run's end notifies the phone (`notifyPhone`), which the glasses show;
- never answered: `ask` returns NO ANSWER after 5 minutes, the run ends, same notification;
- answered on the phone and the agent asks again: that question is raised with no live reply, so it is not a voice question (1) and the poll does not look for one (2). The phone reads it as any card; the turn never marks a question it could not show. After a voice answer it is different: the new `Turn`'s `listen` makes the reply live again (4);
- the 120 s handover applies as today.

**4. Taking the answer (`Phone.deliver`, before `target()`).** After the empty/Buddy-off check, each lookup
null-checked in this order: `q = b.voiceCard()`; `cs = q == null ? null : b.pendingChat()`;
`t = cs == null ? null : turns.get(cs.id)`; `asked = t == null ? null : t.asked`. No card, a card of another session
(`pendingChat()` null) and a card whose chat has no turn (a typed chat) all give `asked == null`. Then the pure
`answer(asked, q, b.pendingOptions(), text)`:
- `NOT_ASKED` when `asked` is null or is not the very object `voiceCard()` returns now (answered, replaced by another card even with the same words, an approval, a question that is not a voice question), or options are null. The utterance takes today's path unchanged.
- an option index: `b.pickFromApp(option)`.
- `TYPED` (no option matched): `b.changeFromApp(text)`, which for a question is the typed answer ("ANSWER (typed by the user)").
- `UNCLEAR` (two or more options named): the card stays. `r.text` "I didn't catch which one. Options: …" and `r.end()`, **text only**: nothing is spoken, so MemoMind's microphone has nothing of Buddy's to hear and no retry count is needed.

After a pick or typed answer: `r.text` + speak "Got it: <option or the words, clipped at 80>." (so a mishearing is
noticed), `t.release()` (its reply has ended; nothing is notified), then a new `Turn(cs, r)` in `turns` with `listen(hub)`, exactly
as `deliver` does after `sendGlasses`. It carries the rest of the run on the new reply. Nothing is sent to the chat, so
no note and no new turn. Because the check is by the asking chat's own `Turn`, it also works with
`glasses_chat = last_used`, where `target()` would skip the running chat. All of this is on the main thread, as the
bubble calls and `Turn` already are, so the card can't change between the check and the answer.

An utterance answers a card only if this glasses turn said that very card and it is still up (5 minutes at most).
There is no cancel word: "never mind" or an unrelated sentence becomes the typed answer, which the agent reads in
context. Today the same words would reach it as a note after the question.

**5. The matcher.** Pure `static int choice(List<String> options, String words)` in `GlassesLink`: the option's index,
`NONE` (-1) or `UNCLEAR` (-2). `answer` turns `NONE` into `TYPED`. Text normalised as `Bubble.listenForCard` and
`CodexLive.answerCard` do (lower case, punctuation to spaces).
- The whole utterance is one option's words: that option ("yes"; "one" for [One, Two]; "2" for [2, 4, 6]).
- Else a position, only when the **whole** utterance is a choice phrase: `(the )?(first|1st|second|2nd|third|3rd|fourth|4th)( one| option)?` or `(number |option )?(1|one|2|two|3|three|4|four)`, and the card has that many options. So "the second one" for [One, Two] is Two, not the "one" in it.
- Else names, with `listenForCard`'s comparison (an option's normalised words inside the utterance, single characters included: "B please" for [A, B]). One: that option. Two or more: `UNCLEAR` (the phone's listener takes the first; that stays as it is).
- Else `NONE`: "in two weeks", "at 2 pm" and "I'd take the second one" are the user's own words, which the agent reads.

The matchers of `CodexLive` and `listenForCard` are not touched: both are inline in Android code, and `CodexLive`'s
number rule (a number anywhere in four words) is the one that turns "in two weeks" into option 2.

**6. Other voices during a Hi Memo run (`Bubble`, `CodexLive`).**
- `speakCard` returns early for `card.voice && GlassesLink.says(card.chat)`: the glasses turn reads it, so no second reading.
- For a chat with a Hi Memo run (`GlassesLink.runs(card.chat)`), "Answer cards by voice" does not listen: `speakCard` leaves out the "Say approve or deny" hint and schedules no listening, and `listenForCard` returns on entry and ignores `onFinal` (callbacks scheduled, or a microphone opened, before the Hi Memo note arrived). The phone's listening can use the glasses' microphone (`AudioRoute.java:430-444`), so without this a "yes" said to the glasses could approve. The card is still read aloud with "Read replies aloud" on. Other chats are as today.
- A Live voice call in that chat (`CodexLive.answerCard`, which today takes a spoken "yes" as the approval): for an approval (no options) of a chat with `GlassesLink.runs(s.id)`, it tells the caller "That needs your OK on the phone's screen." and returns true, before `answerFromApp` and the approval's `changeFromApp`. The card is untouched and the words are not sent to the chat as a note. `agentWaiting` says "Answer on the phone's screen." instead of "Say yes or no, or answer on the screen." for it. Questions in Live, and approvals in chats without a Hi Memo run, are as today.

Alternatives considered:
- Keep the reply open until the answer comes: MemoMind would not listen again, so no hands-free answer.
- Listen with the phone's microphone (`listenForCard`): refuses on a locked phone, competes with MemoMind's microphone, and is the global behaviour the brief leaves alone.
- Tell a voice question by its shape (options, not hands-on): Buddy's own questions have the same shape (review F1).
- Compare the question's text at delivery: a replacement card can have the same text (review F4).
- Share one matcher with `CodexLive` (round 1's plan): its number rule must stay for Live, so the shared part would be one line of normalising (review F5).
- Speak the retry and wait for the speech again: more state; the text pane is enough for a retry (review F6).
- Send the utterance as a note and let the agent read it: that is today's behaviour; the card never closes.
- Add the options to the display plugin's waiting view: a different surface, not needed for the brief.

## Steps

1. **Pure decisions.** `J/GlassesLink.java`: `choice(options, words)`; `answer(Object asked, Object shown, List<String> options, String words)` with `NOT_ASKED`, `TYPED` and `choice`'s values; `Phrase.QUESTION` and a `question` parameter on `phrase`; `askOver(long ms, boolean speaking)`; `RUNS` with `says(chat)`, `runs(chat)` and a package-private setter. `T/GlassesLinkTest.java`: update `progressCardAndHandover` for the new parameter and add tests.
2. **Mark at the source.** `J/BuddyService.java`: `askTool`; `askQuestion` and it share the body with a `voice` flag passed to the bubble. `J/Tools.java:790`: `case "ask"` calls `svc.askTool`. `J/Bubble.java`: `Card.voice` (a field set after construction, as `key` and `from` are), the `voice` parameter of `askQuestion`, `voiceCard()`. `T/GlassesLinkTest.java`: the source-read test (see Test plan).
3. **Other voices.** `J/Bubble.java`: the early return and the `runs` check in `speakCard`; the `runs` check in `listenForCard`'s entry guard and in its `onFinal` guard. `J/CodexLive.java`: the `runs` check in `answerCard` (after the options block, before `YES`/`NO`) and the wording in `agentWaiting`'s approval branch. `T/GlassesLinkTest.java`: the source-read test for `answerCard`.
4. **Wiring.** `J/GlassesLink.java` `Turn`: fields `asked` (Object), `askedAt`; the question branch and the reply end in `run`; `RUNS` upkeep in `listen`, at the handover, at the reply end after a question and in `release` (only when this turn is still the chat's, as `turns.remove(chat.id, this)`). `Phone.deliver`: the answer path before `target()`, behind the null-checked lookups of Design 4. `app/src/main/res/values/strings.xml`: `memo_picked` ("Got it: %s."), `memo_unclear` ("I didn’t catch which one. Options: %s"), English only like the other `memo_*`. Log lines on tag `BuddyGlasses`, never the spoken words: `question`, `question reply end <ms> speaking=<bool>`, `answer option <i>/<n>`, `answer typed <k> words`, `answer unclear`.
5. **Docs.** `docs/GUIDE.md` Hi Memo section (`:144`): replace "Answer cards on the phone." with: a question the agent asks is read out with its options and the next thing you say answers it (an option, its number, or your own words), also with the phone locked; approvals, Buddy's own questions and questions with a step on the screen are answered on the phone, and neither "Answer cards by voice" nor a Live voice call in that chat takes a spoken approval while a Hi Memo request runs; anyone who can speak to your glasses can answer a question. One line in the 052 `decisions.md` for anything decided while coding.

## Test plan

CI is the gate (`./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease` and the other jobs of
`build.yml`, on the PR); `java` does not run in the phone's Linux (research), so the Coder pushes and reads the PR
checks. `Phone`/`Turn`/`Bubble` need Android, so their decisions are the pure functions of step 1.

| Done-when | Proof |
|---|---|
| D1 | `GlassesLinkTest`: `phrase` gives `QUESTION` for a fresh voice question, also when `card` is already true (queued then shown), not again once said, `HANDOVER` still wins at 120 s, and every old assertion holds with `question=false`. `RUNS`: after the reply end for a question `says` is false and `runs` still true (so a later question on that turn is not claimed), and true again after a new turn's `listen`. `askOver`: false at 1.9 s; false at 5 s while speaking; true at 2 s silent; true at 30 s speaking. Device check P1. |
| D2 | `GlassesLinkTest` `choice` on `[Yes, No]`, `[Monday, Tuesday, Friday]`: "yes" → 0; "the second one", "number two", "option 2", "2", "second" → 1; "the first one", "one" → 0; "Tuesday please" → 1; "in two weeks", "at 2 pm", "next Thursday", "I'd take the second one", "the fourth one" (three options) → `NONE`; "Buddy asks send it options yes no", "yes or no" → `UNCLEAR`. On `[One, Two]`: "the second one" → 1, "one" → 0, "two" → 1; on `[Two, One]`: "two" → 0; on `[A, B]`: "B please" → 1, "b" → 1. `answer`: the index; `TYPED` for one unmatched word and for "in two weeks". Code review: the answer path returns before `sendGlasses`. With no card up, and with a card whose chat has no turn, `deliver` reaches `target()` as today: `answer` with `asked == null` → `NOT_ASKED`, and code review of the null checks in Design 4's order (P1 and P8 run both). Device checks P2, P3, P9. |
| D3 | `GlassesLinkTest` `answer`: `NOT_ASKED` for "yes", "approve", "deny", "the first one" and a long sentence when `shown` is null (an approval, Buddy's own question, a screen step, a question raised before the turn), when `asked` is null, when `shown` is another object than `asked` (a replacement card, same options or changed), and when options are null. `phrase` still gives `CARD` with `question=false`. Source-read test (as `ComputerBypassTest`): in `J/*.java`, `.askTool(` occurs once, in `Tools.java` between `case "ask":` and the next `case`; so first use, the takeover reminder, the pairing code and `askInBrowser` can't be marked. `RUNS`: nothing before a turn; `says` and `runs` after `listen`; only `runs` after the handover; nothing after `release`. Code review: `Card.voice` is set only in `Bubble.askQuestion` before `showFrom`; `pickFromApp`/`changeFromApp` are called only behind `answer`; `GlassesLink` never calls `answerFromApp`; the three `runs` checks in `Bubble`. Live: a source-read test that in `CodexLive.java`, between `private static boolean answerCard` and `b.answerFromApp(`, `GlassesLink.runs(s.id)` occurs; `runs` of another chat is false (the control). Device checks P5, P8, P10. |
| D4 | No lock check in the path; `Bubble.answerFromNotice` already answers a question on the lock screen through the same `answerOption`. Device check P4. |
| Out of scope untouched | `git diff main -- J/CodexLive.java` shows only the `runs` check in `answerCard` and the wording in `agentWaiting`; `git diff main -- J/Bubble.java` shows only `Card.voice`, the `askQuestion` parameter, `voiceCard()` and the lines of step 3. |

This is not a streaming audio detector (no threshold, no wake word): the negative-corpus rule does not apply.

**Device checks, pending for verify.md (`VERDICT: PARTIAL` until Nicholas has done them on the released build).** The run
can't speak to the glasses. Each is read off `logcat -s BuddyGlasses`:
- P1. "Hi Memo, ask me a question with two options" in the Glasses chat: the question and options are heard and shown; log `question`, then `question reply end`.
- P2. Without "Hi Memo" (Continuous Conversation): "the second one". Log `answer option 2/2`; "Got it: …" and the rest of the reply are heard; the chat shows "answered", no new user message.
- P3. A free answer ("in two weeks"): log `answer typed`. Also once with "Hi Memo, …" after letting the listening lapse.
- P4. P1 and P2 with the phone locked.
- P5. A request that needs a `confirm`, phone unlocked, "Read replies aloud" and "Answer cards by voice" both on: the reply says "needs your OK on the phone", no "Say approve or deny" is heard, and saying "yes" and "approve" leaves the card up on the phone. Once more with the phone locked.
- P6. No self-answer: no `answer` line appears before he speaks (MemoMind did not hear Buddy reading the question). Then an unclear reply ("yes or no") followed by silence: one `answer unclear`, the retry shows as text, nothing is spoken and no further `answer` line appears.
- P7. With Read replies aloud on: the question is read once.
- P8. Type a request in the Glasses chat that makes it ask a question; with that card up say "Hi Memo, yes": the reply says "needs your OK on the phone", the card stays, and the words arrive in the chat as a note.
- P9. A request that asks two questions in a row: answer the first by voice; the second is heard and shown on the new reply (a second `question` line) and a voice answer closes it too.
- P10. With an approval of a Hi Memo request waiting, start Live voice in that chat and say "yes": Live says it needs the phone's screen, the card stays, no note appears in the chat. Control: an approval in another chat is still approved by "yes" in its Live call.

Run-time fallbacks if the device behaves otherwise: MemoMind does not listen again → he says "Hi Memo, <answer>"
within the card's 5 minutes, same path. It hears Buddy's own reading → a full echo names two or more options and is
`UNCLEAR`, answered in text only, so nothing more is heard and it can't loop. Voice fails altogether → the card is
still on the phone and in its notification, as today.

## Risks

- **MemoMind's listening is unverified.** If it opens the microphone before the reply ends and hears only the tail of the options, that echo could pick the last option by its name. The wait for the speech to end and the two-or-more-options rule cover the likely cases; P6 checks it. A wrong pick on a question is recoverable (the agent still needs `confirm` for anything outward-facing), but see the next point.
- **`ask` used as an approval.** An agent may ask "Send it? Yes / No" and act on "yes" in a Bypass chat. Anyone who can speak to the glasses, or holds the Hi Memo key, can then answer it. The key holder can already write to that chat; the GUIDE line says so plainly.
- **An unrelated next sentence becomes the answer.** Accepted: only right after the question was said on the glasses, and the agent reads it in context.
- **"Answer cards by voice" and Live go quiet for approvals during a Hi Memo run.** Someone with both voice switches on, or in a Live call in that chat, can no longer say "approve" to an approval of a Hi Memo request on an unlocked phone. Wanted by the brief ("never approved by voice"); the GUIDE says it.
- **A position can differ from a name**: with options "2 pm" and "3 pm", "two" picks the second; with options named One and Two, "I'd take the second one" is not a whole choice phrase and picks One by its name. A one-letter option ("A") is matched by that word in a free answer, as the phone's listener does. "Got it: …" makes each heard.
- **A non-voice question says "needs your OK on the phone"**, wording made for approvals. Today's wording, left alone.

## Open questions

None blocking.

## Questions for Nicholas

1. After two minutes Buddy ends the glasses reply and keeps working. If it then has a question, should it still speak up in the glasses?
   - **A (recommended, planned): no.** Only during the live reply, as agreed in the brief; a later question waits on the phone with its notification, as today. Simplest, and Buddy never talks unprompted minutes later.
   - B: yes, for as long as the run Hi Memo started is going. Small extra (the poll keeps watching for questions after the handover), but Buddy may start speaking in your glasses up to 15 minutes later.

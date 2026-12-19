# Research: 052-glasses-voice-answers
<!-- Researcher writes here. Sources on every claim. -->

# Research (2026-12-19, Researcher claude-sonnet-5-5)

J = `app/src/main/java/app/buddy/assistant`

## Summary
- **Today:** any card in the turn's chat makes the Hi Memo reply say "Buddy needs your OK on the phone." once, question or approval alike (`J/GlassesLink.java:642-655`, string `memo_card`). The reply stays open until the run ends or 120 s (`GlassesLink.java:475-480,646-650`).
- **The next utterance today becomes a note, not an answer.** `deliver` → `ChatHub.sendGlasses` → `send` → `addNote` for a running chat (`ChatHub.java:~790`, `2512-2532`); the agent reads it only after `ask` returns. It also releases the first turn (`GlassesLink.java:582-592`). The answer check has to sit in `deliver` before the send, and before `target()`.
- **`target()` skips the asking chat.** With `glasses_chat = last_used` a running chat is not "last used", so the utterance goes to the Glasses chat (`GlassesLink.java:502-512,564-570`). This phone uses `glasses` (vault `devices/memomind-one-glasses.md`, 2026-12-18), but `last_used` is the default (`J/Prefs.java:39-41`).
- **The voice-card matcher named in the brief is two matchers.** "Answer cards by voice" is `Bubble.listenForCard` (`J/Bubble.java:3093-3150`): option words contained, else the text as typed answer; **no ordinals**. "The second one" exists only in `CodexLive.answerCard` (`J/CodexLive.java:627-668`), private and tied to `tell()`.
- **Bug in that ordinal matcher: "the second one" matches two options.** `one` is in the first option's pattern and `second` in the second's (`CodexLive.java:~615,645-655`; regex checked in Python: `[True, True]`), so `found == 2` and it re-asks. The brief's own example fails if reused as is.
- **MemoMind Continuous Conversation is on** on this phone (vault note above). The app's strings show it listens again only after its answer display/queue finishes (`/tmp/mm039/x/libapp.txt:22218,24106,25675`: `[kws] ... before auto listening`). So the Hi Memo reply must **end** when the question is sent, not wait 120 s (inferred, unverified on device).
- **Ending the reply ends the `Turn`** (`release()`, `GlassesLink.java:682-693`), which drops the listener, wake lock and `watch`. The run goes on blocked in `ask`, up to 5 min (`J/BuddyService.java:~1385`). Whatever answers the card needs a new `Turn` on the new `Reply` to carry the rest of the run.
- **The card is read by the phone too when "Read replies aloud" is on** (`Bubble.speakCard`, `Bubble.java:3067-3090`), and with `voice_cards` on and the phone unlocked it then opens the mic. That would double the glasses speech and compete with MemoMind. Current values on the phone: not checked.
- **Approvals are told apart by `Bubble.pendingOptions()`** (null = approval) (`Bubble.java:2763-2770`). Never call `answerFromApp`/`changeFromApp` when it is null: `changeFromApp` answers an approval too (`Bubble.java:2782-2785`).
- Nicholas saw "open Buddy to answer" wording; no such string exists. The nearest is `memo_card` (`res/values/strings.xml:3848`).

## Repo map
**Hi Memo path (`J/GlassesLink.java`, log tag `BuddyGlasses`)**
- `serve`/`gateway`/`post`: WS `chat.send` (`:297-316`) and SSE `/v1/chat/completions` (`:318-387`) both call `Asker.ask(text, Reply)`.
- `Reply{text,end,gone}` (`:45-49`); `text` streams a chunk, `end` closes the answer (`:390-452`).
- `Phone.deliver` (`:557-596`): chooses the chat, `hub.sendGlasses`, makes a `Turn`; `turns` is keyed by chat id (`:551`).
- `Turn` (`:599-693`): `onMessage` forwards BUDDY/ERROR text and reads BUDDY aloud with `Voice.speak(app, words, true)` (`:623-640`); 1 s poll `run()` uses `BuddyService.cardWaiting(chat.id)` (`:642-657`); `phrase()` is pure and tested (`:475-480`).

**Cards**
- `ask` tool: `J/Tools.java:762-796` (2 to 4 options; `highlight` marks a hand-on-screen step; `browser_highlight` goes through `askInBrowser`). Schema `:244-258`.
- `BuddyService.askQuestion` (`:~1335-1400`): 5 min wait, then "NO ANSWER"; `Bubble.askQuestion` (`Bubble.java:2953`).
- One card shows, others queue (`Bubble.java:3002-3009`). `pendingChat`, `pendingOptions`, `pendingConfirmText` describe **only the shown one**; `openCards()` gives queued ones without options (`:3189-3194`).
- Answering: `pickFromApp(option)` (`:2773`), `changeFromApp(text)` = typed answer for a question (`:2783`). Both on the main thread, as `deliver` is. `answerOption` notes "answered" in the chat (`:~3290`).
- Helpers/sub-agents are refused `ask` (`Tools.java:632,639`). Their approval cards show in the parent chat (`Helpers.java:33-36`).
- `WebDevices.hidden(b)`: phone-only or incognito card (`J/WebDevices.java:149-154`); the glasses display plugin then shows "Waiting on the phone" (`Glasses.java` `view`).

**Matchers**
- `Bubble.listenForCard` `onFinal` (`Bubble.java:3105-3131`): lowercase, strip punctuation; first option whose words are contained; else `answerOption(text)`.
- `CodexLive.answerCard` (`CodexLive.java:627-668`): for options, named or ordinal (ordinal only if at most 4 words); exactly one → pick; none and 2+ words → typed answer; else re-ask. A single unmatched word ("Tuesday") is **not** taken as free text, unlike the Bubble one and unlike the brief. `ORDINALS` is English plus digits (`:~615`).

**Glasses display plugin (051, `J/Glasses.java`)**: already shows the waiting card's text, clipped at 280, no options (`view`, `l.card`); card outranks reply. A click on the glasses starts a voice turn in the **open** chat via `sendTalk` (`Glasses.java` `tap`, `Real.talk`), so a click-answer also becomes a note today. The brief scopes Hi Memo only.

**Build and test**
- CI: `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:...`, plus `linux/test/run.sh`, `tools/upstream-sync-test.sh`, `node --test glasses/test/*.test.mjs` (`.github/workflows/build.yml`).
- JVM tests with `unitTests.isReturnDefaultValues = true` (`app/build.gradle.kts:99-103`). Relevant: `GlassesLinkTest` (`progressCardAndHandover` `:423`), `GlassesTargetTest`, `CodexLiveTest`. `Phone`/`Turn` need Android and have no direct test; the convention is pure static functions (`phrase`, `end`, `target`, `refuses`).
- Small pure-Java checks can run with `javac` (`tools/voice-test.sh`); `javac`/`java` are on the phone, but `java` failed here with "Failed to mark memory page as executable" on a trivial class, so plan on CI for tests (cause not looked into).
- Latest CI runs on `main` and `v2.9.0-fork.11` succeeded (`gh run list`, 2026-12-19); no open PRs listed.

## Prior art
- 043 (Hi Memo endpoint), 046/050 (reply spoken by the phone's TTS on the glasses), 049 (`last_used` target), 051 (display pages): `docs/features/04{3,9}-*`, `05{0,1}-*`.
- `CodexLive.answerCard` is the in-repo precedent for answering by transcript, and its doc comment states the safety rule (decide from the transcript).
- Web search on MemoMind Continuous Conversation (2026-12-19) found nothing official on follow-up behaviour.
- Upstream (`ghorbelhamdi/buddy-android`) history not searched: the glasses code is fork-only per features 039-051 (unverified).

## Constraints and risks
- **Mic timing.** Buddy speaks with the phone's TTS while MemoMind's own reply lifecycle drives when it listens again. If MemoMind re-listens as soon as the SSE/WS reply ends, it may hear Buddy reading the options, or the options themselves may match as an answer. Whether MemoMind speaks OpenClaw replies itself (the code comment says it "only shows" them, `GlassesLink.java:633`) and when it re-listens need a device check.
- **If MemoMind does not re-listen** (Continuous Conversation off, or timed out), the user says "Hi Memo" again; the card must still be up (5 min limit; a rule's run 1 min).
- **A stale or unrelated utterance answers the card.** With free text accepted, any next Hi Memo sentence ("what time is it") becomes the answer. Planner to decide the limit (age, only the chat that asked in a glasses turn, or a cancel word).
- **Scope of "during a glasses turn".** The brief's case is a card raised in a glasses turn. A question from a typed turn, or one raised after the 120 s handover (the `Turn` stops reporting at `handed`, `:629,646-650`), is not covered unless the Planner adds it. Long delegated work (the Orchestrator setup) makes a late `ask` likely (inferred).
- **Answer races:** the card may be answered on the phone, time out, or be replaced between the reply and the utterance. Check `pendingChat()` and options at delivery, and compare the question text so an utterance can't answer a different, later question.
- **Highlight questions** ("type your password, then tap Done", options Done / I can't) come through `ask` too. Saying "done" would close them; the brief keeps passwords on the phone, so decide whether these count as phone-only (`Bubble.handsOn`, `Bubble.java:2960`, is private).
- **Approvals mode:** Bypass skips approval cards but not `ask` (`BuddyService.java` `askQuestion` has no bypass check). The Glasses chat here runs Bypass (vault note).
- **Security:** the Hi Memo key holder can then answer questions as well as send messages. Questions are "not an approval" (`Tools.java:244-253`), but an agent may use `ask` as if it were one ("Send it? yes/no"); in a Bypass chat that answer can lead to an outward action.
- **Locked phone:** `deliver` needs only `BuddyService`; the card methods are bubble calls on the main thread. The voice-card lock rule (`Triggers.locked`) is in `listenForCard`, not in `pickFromApp`. Device behaviour locked: unverified.
- A `GUIDE.md` line needs updating: "Answer cards on the phone" (Hi Memo section, `docs/GUIDE.md:~140`).

## Answers to open questions
The plan has none yet.

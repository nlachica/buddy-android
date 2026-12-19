# Plan: 054-core-mode
<!-- Planner writes: Goal, Design, Steps, Test plan, Risks, Open questions -->

`J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.

## Goal

"Hi Memo, start core" puts Buddy's glasses route into **Core mode**. In Core mode every Hi Memo utterance is typed
into the Core thread of the Claude app (work account) by Buddy's own code, on the Glasses chat's hidden screen, with
no model of Buddy's in between; Core's newest reply is spoken in the glasses (phone voice) and returned as the
OpenClaw reply text. "Hi Memo, exit core" (also "stop core", "end core"), 10 minutes without a turn, or two failed
turns in a row leave Core mode. Buddy says "Core mode on." / "Core mode off." A failed turn speaks a short error
and stays in Core mode. Outside Core mode nothing changes.

Done when:
1. "start core" / "exit core" and their variants switch the mode, matched on the whole utterance, without a model.
2. In Core mode a turn goes to Core and comes back spoken and as text; target about 7-8 s (measured from the log).
3. Nothing a Core turn says or hears is written to a Buddy chat, the step log, memory, the vault or logcat.
4. The driver taps only "Projects", "Core", the message field and "Send". It never taps anything else.
5. Wrong account, Core not found, screen changed, 60 s timeout: short spoken error; two in a row end the mode.
6. Idle 10 min ends the mode. It works with the phone locked (hidden screen).
7. Unit tests cover phrases, routing, the failure and idle rules and the screen parsing; CI green. GUIDE.md says how
   to use it.

Non-goals: an API into Core; a new glasses app; changing the `work-core` skill or the normal Hi Memo route; feeding
the 039 display plugin (see Questions for Nicholas); seeing the glasses' long-press exit (Buddy gets no signal for
it, research "Constraints"); scrolling to read replies longer than one screen; translations (the `memo_*` strings
are English only too).

## Design

Two new classes, one branch in `GlassesLink.Phone.deliver`, one condition in `ChatHub`.

### `CoreMode` (new): the mode, on the main thread

Pure static parts (tested), then the Android glue, as `Glasses.java` is built.

- `Command command(String utterance)` gives `START`, `EXIT` or `NONE`. Normalise: lower case, everything that is not
  a letter or digit becomes a space, collapse spaces, drop a leading `hi memo` / `hey memo` and a leading or trailing
  `please`. Then the **whole** string must match:
  - START: `(start|open|enter|begin) CORE( mode)?` or `CORE mode( on)?`
  - EXIT: `(exit|stop|end|close|leave|quit) CORE( mode)?` or `CORE mode off`
  - `CORE` = `core|corps|cor|kor` (what speech-to-text may write for the same sound).
  So "stop core dumping on the server" is `NONE` and goes to Core as a question.
- `Route route(boolean on, Command c)`: off + START = `ENTER`; off + EXIT = `SAY_OFF`; off + NONE = `NORMAL`;
  on + EXIT = `EXIT`; on + START = `SAY_ON`; on + NONE = `TURN`.
- State (main thread only): `on`, `busy` (a turn or the start is in flight), `failures` (in a row), `lastAt`,
  `gen` (raised on every exit; a worker result with an older `gen` is dropped). `static volatile String held`: the
  Glasses chat id while the mode is on, else null. `static boolean holds(String chat)`.
- Pure rules: `boolean exitsAfter(int failures)` (true at 2); `boolean idle(long lastAt, long now, boolean busy)`
  (`IDLE_MS = 10 * 60_000`, never while busy).

Glue, called from `deliver` with the text and the `Reply`:

- **ENTER**: needs `Background.setUp`, the Glasses chat (found or made exactly as `deliver` does today; move those
  lines into one small helper both use) with `background` on, and that chat not running. If not: say why
  (`core_err_setup`, or `memo_busy`), mode stays off. Else `busy = true`, run `CoreApp.prepare()` on the worker
  (opens the screen, the app and the Core thread; types nothing). Success: `on = true`, `held = chat id`, say
  `core_on`. Failure: say its error, mode stays off. "Core mode on" therefore means the Core thread is really open.
- **TURN**: if `busy`: say `core_busy` (not a failure). If the Glasses chat is running: `memo_busy` (not a failure;
  its agent may be using the same screen). Else `busy = true`, `Voice.warm`, a partial wake lock (`buddy:core`,
  90 s), `CoreApp.ask(text)` on the worker. After 6 s without an answer: `reply.text(memo_working)`, as today's
  turns do (MemoMind's own answer timeout is unknown, 043). Result, back on the main thread, dropped if `gen`
  changed:
  - answer: `reply.text` (cut at 3000 characters as `Turn` does), `Voice.speak(app, words, true)`, `reply.end()`,
    `failures = 0`.
  - failure: `failures++`; say the error, and when `exitsAfter(failures)` add `core_off` to it and exit.
- **EXIT** (voice, idle, failures): `on = false`, `held = null`, `gen++`, interrupt the worker, end the in-flight
  `Reply` if there is one, `Background.rest` the screen, and 60 s later close it unless the mode is on again or the
  Glasses chat is running (the same minute a chat's screen gets after a run). A voice exit works while a turn is in
  flight because it is decided on the main thread, not on the worker.
- **Idle**: one `main.postDelayed` armed on enter and after each turn; when `idle(...)` holds it exits and speaks
  `core_off` with `Voice.speak(app, …, true)` (there is no `Reply` to carry it).
- **SAY_ON / SAY_OFF**: `core_on` / `core_off`, no change.
- Saying something = `reply.text`, `Voice.speak(app, words, true)`, `reply.end()`.
- Log tag `BuddyGlasses`, codes and times only: `core on 3100 ms`, `core turn ok 6400 ms read=anchor chars=212`,
  `core fail no-core`, `core off idle`. Never the utterance or the reply.

State is in memory: after a Buddy restart the mode is off and Hi Memo goes the normal way.

### `CoreApp` (new): the Claude app on the hidden screen, on one worker thread

It does not go through `Tools.call`: that path asks on a card for "Send", records typed text in the chat's step log
(work content), shows "Using your phone" and answers in text made for a model. It uses the same primitives directly:
`Background.display(app, key)`, `Background.call(app, "start\t" + key + "\t" + component)`,
`Background.gesture(app, key, point, 60)` (which also wakes a sleeping hidden screen),
`svc.getWindowsOnAllDisplays().get(d)` and `ACTION_SET_TEXT`. `key` is the Glasses chat id.

Android side (small): `look(d)` flattens the application windows of display `d` into `List<Node>` in reading order
(depth first, only `isVisibleToUser`, only package `com.anthropic.claude`): `text`, `desc`, `hint`, `editable`,
`password`, centre `x, y`, and the live node (null in tests).

Pure static functions over `List<Node>` (tested); labels are constants in one place (`PROJECTS = "Projects"`,
`CORE = "Core"`, `SEND = "Send"`, `TYPING = "Claude is typing"`):

- `composer(nodes)`: the last editable, non-password node.
- `inCore(nodes)`: a composer, and before it a node whose text is exactly `Core` (the header).
- `Step next(nodes)`: `READY` when `inCore`; else tap `Core` when a node says exactly that; else tap `Projects`; else
  `UNKNOWN`. These two and the composer and Send are the only things ever tapped.
- `typing(nodes)`: a text or description contains `Claude is typing`.
- `send(nodes)`: the node whose text or description is exactly `Send`.
- `reply(nodes, sent)`: the anchor is the last non-editable node whose text equals `sent` (spaces normalised): his
  own message as the thread shows it. The reply is the `text` (not `desc`) of the non-editable nodes between the
  anchor and the composer, joined by line breaks, without the labels above and without a text equal to the one
  before it. No anchor: null. An old or late reply sits above the anchor and is never read.
- `fresh(before, after, sent)`: fallback when no anchor is found: the texts in `after` that were not in `before`
  (counted, in order), minus `sent` and the labels.
- `shape(nodes)`: one line for the log with **no content**: per node its flags and text length, and the label's
  name only when it is one of the constants. Logged when a turn fails on the screen, so the labels can be fixed
  without anyone reading the thread.

`prepare()`: `svc.controlRevoked()` set: fail. `Background.display` (`Unavailable`: fail `setup`). Then for at most
10 s, every 300 ms: `look`; front app is not the Claude app: `start` it once (no launch intent: fail `no-app`);
`next()` says tap: tap it; `READY`: done. Out of time: `no-core` when the Claude app is in front, else `screen`.

`ask(text)`:
1. `prepare()` (a no-op when the thread is parked, which is the normal case).
2. `typing` already: fail `still-answering` (Core has not finished the last one; nothing is typed).
3. `before = look`. Tap the composer, `ACTION_SET_TEXT` with `sent = text + " Keep it short."` (as the skill says
   for voice turns). Field does not hold `sent`, or it is a password field: fail `screen`.
4. Tap `Send` once (not found: fail `not-sent`). Never a second tap: a doubled message is worse than an error.
5. Poll every 250 ms. First, up to 5 s, until the anchor shows or the composer no longer holds `sent` (else
   `not-sent`). This is the start race from the research: "typing is gone" is not trusted before the message is seen.
6. Then until `!typing` and the reply (by `reply`, else by `fresh`) is not empty and has not changed for
   `SETTLE_MS = 1000`. 60 s after the turn began: fail `timeout`.
7. Return the reply and which reader found it (`anchor` or `diff`), with the times, for the log line.

Failure codes and what is said: `setup`, `stopped` (`controlRevoked`: he pressed Stop), `asleep` (the helper
refuses a sleeping screen) -> `core_err_setup`;
`no-app`, `no-core` -> `core_err_app`; `screen`, `not-sent`, no reply read -> `core_err_screen`; `timeout`,
`still-answering` -> `core_err_timeout`. All count as failures.

### Wiring

- `J/GlassesLink.java` `Phone.deliver`: after the empty / service-off check, `route(core.on, command(text))`; anything
  but `NORMAL` goes to `CoreMode` and returns. Both transports end in `deliver`, so both are covered.
- `J/ChatHub.java` `runEnded`: the delayed close gets `&& !CoreMode.holds(ses.id)`. Without it, "start core" within
  a minute of a Glasses-chat answer loses its screen in the middle of a turn.
- Nothing changes in `Background`'s keeper or the helper: with the chat not running the keeper leaves its screen
  alone, the helper sleeps it after 5 min (a tap wakes it) and drops it after 10 min idle, which is when the mode ends
  anyway. A screen that did close is reopened by the next `prepare()` (one slower turn).
- Strings in `res/values/strings.xml` beside `memo_*`: `core_on` "Core mode on.", `core_off` "Core mode off.",
  `core_busy` "Core is still answering.", `core_err_setup` "Core mode can't use the Glasses chat's hidden screen.
  Check Work in the background.", `core_err_app` "I can't find Core in the Claude app. It needs your work account.",
  `core_err_screen` "The Claude app didn't do what I expected. Try again.", `core_err_timeout` "Core hasn't
  answered yet."

### Alternatives considered

- Drive it with `Tools.call` / `do_steps` / a saved routine: cards on Send, typed work text in the step log, no way
  to extract the reply (research "Driving the app"). Rejected.
- A hidden screen of its own (key `core`, or an `outside-…` key): free of the Glasses chat's runs, but it needs
  keeper changes, moves the one Claude app task between two screens when the skill runs, and the brief names the
  Glasses chat's screen. Rejected.
- Put Core's replies into the Glasses chat to get 051 paging for free: work content in chat history and in the
  model's context on the next turn. Rejected by the brief.
- Treat a hang-up as the exit gesture: a hang-up is not proof of an exit (research). Rejected.

## Steps

1. `J/CoreMode.java` pure part (`Command`, `command`, `Route`, `route`, `exitsAfter`, `idle`, constants) and
   `T/CoreModeTest.java`.
2. `J/CoreApp.java` pure part (`Node`, labels, `composer`, `inCore`, `next`, `typing`, `send`, `reply`, `fresh`,
   `shape`) and `T/CoreAppTest.java`.
3. `J/CoreApp.java` Android side: `look`, taps, `prepare`, `ask`, failure codes.
4. `J/CoreMode.java` glue (enter, turn, exit, idle timer, wake lock, log lines); the seven strings in
   `app/src/main/res/values/strings.xml`; the branch in `J/GlassesLink.java` `deliver` with the shared
   "Glasses chat, made if missing" helper; `holds` in `J/ChatHub.java` `runEnded`.
5. `docs/GUIDE.md`, "Hi Memo on MemoMind glasses": a short "Core mode" paragraph (start, exit, what it needs: the
   Claude app on the work account, Work in the background on in the Glasses chat; every question goes to Core while
   it is on; idle 10 min; text shows as any Hi Memo reply). Append what changed while building to `decisions.md`.

## Test plan

JUnit runs in CI only (`testGithubDebugUnitTest`); the same job compiles both flavours.

| Done-when | Proof |
|---|---|
| 1 phrases | `CoreModeTest`: table of utterances. START: "start core", "Hi Memo, start core.", "Start Core mode please", "core mode on", "start corps". EXIT: "exit core", "stop core", "end core", "Exit core mode.", "core mode off". NONE: "stop core dumping on the server", "what is core", "start", "exit", "". |
| 1, 2 routing | `CoreModeTest`: all six `route` cases; on + any other text is `TURN`. |
| 5 failures | `CoreModeTest`: one failure stays, two exit, a success between them resets. |
| 6 idle | `CoreModeTest`: `idle` false at 9 min 59 s, true at 10 min, false while busy. |
| 2, 4 screen | `CoreAppTest` on hand-made node lists: `next` on a thread, a project list, a home screen, an unknown screen (never a label outside the four); `composer` ignores a password field; `send`; `typing`. |
| 2 reply | `CoreAppTest`: reply after the anchor only; an older identical question higher up is not the anchor; a late reply above the anchor is not read; description-only nodes (buttons) and labels dropped; no anchor gives null and `fresh` returns only new texts; empty while only the typing indicator follows. |
| 3 no content in logs | `CoreAppTest`: `shape` of a list holding "secret" texts contains none of them. Code review: `grep -nE "send(Glasses|Talk)?\(|StepLog|Tools\.|Sessions\.Msg" J/CoreApp.java J/CoreMode.java` finds nothing, and every `Log.` call there prints codes and numbers only. |
| 7 | CI green on the PR; GUIDE.md paragraph present. |

Pending for verify.md (need Nicholas, the glasses and the released app; `VERDICT: PARTIAL` until done). Each has a
run-time fallback, so none blocks the build:

- A. Phone locked: "Hi Memo, start core", one question, "exit core". Fallback if the hidden screen or a label is
  not as assumed: the spoken error, and `core fail <code>` plus the `core shape` line in `adb logcat -s BuddyGlasses`.
- B. Time per turn from `core turn ok <ms>`; target 7-8 s.
- C. Labels and reply structure in the real app (Ask Claude field, Send, "Claude is typing", reply nodes, status
  cards read out or not). Fix-up is constants and `reply`'s filter, guided by the `shape` line.
- D. Continuous Conversation: does the next round start after Buddy's spoken reply, and does it hear the reply.
- E. Long-press exit: what logcat shows (`unknown method …`, `hang-up`). If MemoMind sends something, a follow-up
  can exit on it.
- F. What speech-to-text writes for "start core" / "exit core" (extend `CORE` if needed).

## Risks

- **The Claude app's node tree is unverified** (nobody may read the work thread in this run). The reply reader has
  two strategies and fails closed (an error, never old text); the first device run may still need label fixes.
- **Partial replies:** if "Claude is typing" goes away between Core's tool steps, a first sentence may be read as
  the answer. `SETTLE_MS` is the one knob.
- **Status cards / tool lines in Core's thread** may be read aloud as part of the reply until filtered (check C).
- **Continuous Conversation may not work with a Buddy-spoken reply**; then each turn needs "Hi Memo" (still Core
  mode, still no model).
- **Phones whose hidden screen sleeps with the real one**: a locked turn fails with `core_err_setup`. Unknown for
  this phone (check A).
- **The Glasses chat's agent and Core mode share one screen.** A message typed into the Glasses chat during Core
  mode can disturb a turn; turns are refused while that chat runs.
- **An app update that renames a label** breaks the mode with a spoken error; labels are four constants.
- "Hi Memo" questions that are not for work also go to Core while the mode is on (by design; GUIDE says so).

## Open questions

None that block the build.

## Questions for Nicholas

1. Where should Core's answer show on the glasses? (a) **Recommended:** as the Hi Memo reply text only, which
   MemoMind's own AI page shows, like every Hi Memo answer; nothing is stored. (b) Also in the Buddy display plugin
   with 051's paging, kept in memory only for a minute: about 50 more lines in `Glasses.java` and its tests, and it
   only shows when that plugin is open instead of the AI page. (c) As messages in the Glasses chat: free paging, but
   Core's words land in chat history and Buddy's model reads them later. I planned (a): it meets the brief with no
   stored work content, and (b) can follow once we see how long answers look on the AI page.

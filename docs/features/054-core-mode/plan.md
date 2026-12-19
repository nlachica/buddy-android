# Plan: 054-core-mode
<!-- Planner writes: Goal, Design, Steps, Test plan, Risks, Open questions -->

`J/` = `app/src/main/java/app/buddy/assistant/`, `T/` = `app/src/test/java/app/buddy/assistant/`.
Revised after plan review round 1 (see `plan-review.md`).

## Goal

"Hi Memo, start core" puts Buddy's glasses route into **Core mode**. In Core mode every Hi Memo utterance is typed
into the Core thread of the Claude app (work account) by Buddy's own code, on the Glasses chat's hidden screen, with
no model of Buddy's in between; Core's newest reply is spoken in the glasses (phone voice) and returned as the
OpenClaw reply text. "Hi Memo, exit core" (also "stop core", "end core"), 10 minutes without a turn, or two failures
in a row leave Core mode. Buddy says "Core mode on." / "Core mode off." A failure speaks a short error and stays in
Core mode. Outside Core mode nothing changes.

Done when:
1. "start core" / "exit core" and their variants switch the mode, matched on the whole utterance, without a model.
2. In Core mode a turn goes to Core and comes back spoken and as text; target about 7-8 s (measured from the log).
3. Nothing a Core turn says or hears is written to a Buddy chat, the step log, memory, the vault or logcat, and no
   Buddy model can read the Core thread off the hidden screen while the mode holds it or after it.
4. The driver taps only "Projects", "Core", the message field and "Send". It never taps anything else.
5. Wrong account, Core not found, screen changed, 60 s timeout: short spoken error; two in a row end the mode.
6. Idle 10 min ends the mode, also when the phone slept. It works with the phone locked (hidden screen).
7. Unit tests cover phrases, the mode's sequences, the failure and idle rules, the screen parsing and the driver's
   stop rules; CI green. GUIDE.md says how to use it.

Non-goals: an API into Core; a new glasses app; changing the `work-core` skill or the normal Hi Memo route; feeding
the 039 display plugin (see Questions for Nicholas); seeing the glasses' long-press exit (Buddy gets no signal for
it, research "Constraints"); scrolling the hidden screen to read replies longer than one screen (said as "too
long"); a check of the account other than "Core is found" (`brief.md:25`; device check C looks for a marker);
translations (the `memo_*` strings are English only too).

## Design

Two new classes, one branch in `GlassesLink.Phone.deliver`, and one-line `CoreMode.holds` conditions in `ChatHub`,
`Tools` and `StepLog`.

### `CoreMode` (new): the mode, on the main thread

Pure parts (tested), then the Android glue, as `Glasses.java` is built.

**`Command command(String utterance)`** gives `START`, `EXIT` or `NONE`. Normalise: lower case, everything that is
not a letter or digit becomes a space, collapse spaces, drop a leading `hi memo` / `hey memo` and a leading or
trailing `please`. Then the **whole** string must match:
- START: `(start|open|enter|begin) CORE( mode)?` or `CORE mode( on)?`
- EXIT: `(exit|stop|end|close|leave|quit) CORE( mode)?` or `CORE mode off`
- `CORE` = `core|corps|cor|kor` (what speech-to-text may write for the same sound).

So "stop core dumping on the server" is `NONE` and goes to Core as a question.

**`State`** (pure, no Android; times are passed in and are `SystemClock.elapsedRealtime()`, which counts deep sleep):
fields `on`, `busy` (a start or a turn is in flight), `failures` (in a row), `lastAt`, `gen`, `held` (the Glasses
chat id from an accepted start until its display is closed), `closing`, `expired`.

- `Route take(Command c, long now)`: first the idle rule: `on && !busy && now - lastAt >= IDLE_MS` (10 min) turns
  the mode off and sets `expired`. Then:
  - off: START = `ENTER` (`BUSY` while `closing`); EXIT = `SAY_OFF`; NONE = `NORMAL`.
  - on: EXIT = `EXIT` (also while busy); busy = `BUSY` (a second start or any other text); START = `SAY_ON`;
    NONE = `TURN`.
- `int begin(String chat, long now)`: `on = busy = true`, `held = chat`; returns the operation's id (`++gen`).
- `Outcome end(int op, boolean ok, long now)`: `STALE` when `op` is not the current operation (it already ended, or
  the mode was left). Else `busy = false`, `lastAt = now`, `gen++`; ok: `failures = 0`, `OK`; not ok: `++failures`,
  then `FAIL`, or `FAIL_EXIT` at 2 (which is `off()`).
- `off()`: `on = busy = false`, `failures = 0`, `gen++`. `boolean expire(long now)`: the idle rule, for the timer.
- `closing()` / `closed()` (`held = null`); `static boolean holds(String chat)` reads `held` (volatile).

So the mode is on from the moment "start core" is accepted, not from the end of the preparation: while it prepares,
"exit core" leaves and a late success is `STALE`, and anything else gets `BUSY`, never Buddy's model.

**Glue**, called from `deliver` with the text and the `Reply`:

- **Expired** (flag from `take`): unless the route is `ENTER`, close the display (see EXIT). On `NORMAL`, put
  `core_off` on this utterance's reply (text and voice) and let the normal route go on. Said once: the timer later
  finds the mode off.
- **ENTER**: needs `Background.setUp`, the Glasses chat (found or made exactly as `deliver` does today; move those
  lines into one small helper both use) with `background` on, and that chat not running. If not: say why
  (`core_err_setup`, or `memo_busy`), nothing begins. Else `begin`, and run `CoreApp.prepare` as an operation.
  Success: `core_on`. Failure: as any failure below. "Core mode on" therefore means the Core thread is really open.
- **TURN**: `begin`, `Voice.warm`, run `CoreApp.ask(text)` as an operation.
- **An operation**: a partial wake lock (`buddy:core`, 90 s), a new thread for the driver (not a queue: a stuck old
  one must not hold up the next), `main.postDelayed` at 6 s (`reply.text(memo_working)`, as today's turns do) and at
  60 s (`end(op, false)` with `timeout`). The wake lock keeps those timers running. The driver's result comes back
  on the main thread through the same `end(op, ...)`. Whoever gets a non-`STALE` outcome finishes it, once:
  release the wake lock, then
  - `OK`: `reply.text` (cut at 3000 characters as `Turn` does), `Voice.speak(app, words, true)`, `reply.end()`.
    A reply too long to read (`long`, see `ask`) is `OK` with `core_err_long` as its words.
  - `FAIL`: the error + `core_stays`. `FAIL_EXIT`: the error + `core_off`, then the EXIT clean-up.
- **EXIT** (voice, idle, second failure): `off()`, end the in-flight `Reply` if there is one and release its wake
  lock, `closing()`, and on a thread `Background.closeNow(app, key)`; back on the main thread `closed()`. The hold
  ends only when the display is gone, with the thread on it. A voice exit works while an operation is in flight
  because it is decided on the main thread.
- **Idle**: one `main.postDelayed` armed after each operation; when `expire(now)` holds it does the EXIT clean-up
  and speaks `core_off` with `Voice.speak(app, …, true)` (there is no `Reply` to carry it).
- **BUSY**: `core_busy`. **SAY_ON / SAY_OFF**: `core_on` / `core_off`. No change of state.
- Saying something = `reply.text`, `Voice.speak(app, words, true)`, `reply.end()`.
- Log tag `BuddyGlasses`, codes and times only: `core on 3100 ms`, `core turn ok 6400 ms chars=212`,
  `core fail no-core`, `core off idle`. Never the utterance or the reply.

State is in memory: after a Buddy restart the mode is off and Hi Memo goes the normal way.

### Reserving the screen

The Core thread sits on the Glasses chat's hidden screen, which that chat's own agent can otherwise read. While
`CoreMode.holds(chat)`:

- `J/Tools.java` `call`, where a background chat's hidden display is picked (`SCREEN.contains(name) && !userScreen
  && Background.onFor(...)`): return a refusal for the model ("Core mode is using this chat's hidden screen; the
  screen tools are off for this chat until the user says 'exit core'"). No screen tool of that chat reaches the
  display; its other tools and the user's real screen (`screen: "user"`) work as before.
- `J/StepLog.java` `shoot`: no picture for that chat (it shoots after every tool, also non-screen ones, from the
  chat's hidden display).
- `J/ChatHub.java` `runEnded`: the `ses.background` branch (rest now, close a minute later) is skipped, so a
  Glasses-chat run that ends during Core mode neither sleeps nor closes the screen under a turn.

Because EXIT closes the display before the hold ends, a run that starts right after exit gets a new, empty screen.
`Background.closeNow(c, chat)` is `close` with the helper call made on the calling thread (`close` keeps its own
thread and shares the rest).

The keeper and the helper are unchanged: an idle chat's screen is left alone, the helper sleeps it after 5 min (a
tap wakes it) and drops it after 10 min idle, when the mode ends anyway. A screen that did close is reopened by the
next `prepare` (one slower turn).

### `CoreApp` (new): the Claude app on the hidden screen

It does not go through `Tools.call`: that path asks on a card for "Send", records typed text in the chat's step log
(work content), shows "Using your phone" and answers in text made for a model.

**`interface Screen`** is all the driver touches, so the driver runs in tests against a scripted fake:
`look()`, `open()`, `start()`, `tap(Node)`, `type(Node, String)`, `sleep(ms)`, `now()`, `stop()`.
The Android implementation (thin, untested) uses the primitives `Tools` uses, with `key` = the Glasses chat id:

- `look()`: the **topmost application window** of the display (highest layer, as `Background.appOn` picks it), and
  only when its package is `com.anthropic.claude`; flattened to `List<Node>` in reading order (depth first, only
  `isVisibleToUser`). Anything else on top (a dialog or sheet in its own window, another app): an empty list.
  `Node`: `text`, `desc`, `editable`, `password`, `enabled`, `hint` (`isShowingHintText`), centre `x, y`, `top`,
  and the live node (null in tests).
- `open()`: `Background.display(app, key)`. `start()`: `Background.call(app, "start\t" + key + "\t" + component)`.
  `tap`: `Background.gesture(app, key, point, 60)` (also wakes a sleeping hidden screen). `type`: `ACTION_SET_TEXT`.
- `stop()`: null, or why the operation must not go on: it is no longer the current one (exit or the 60 s timer:
  `cancelled`), `svc.controlRevoked()` (`stopped`), `!Background.on(app, key)` (`setup`).

**Pure functions over `List<Node>`** (tested). Labels are constants in one place: `PROJECTS = "Projects"`,
`CORE = "Core"`, `SEND = "Send"`, `TYPING = "Claude is typing"`, `ASK = "Ask Claude"` (the empty field's hint; never
tapped by name).

- `composer(nodes)`: the last editable, non-password node. `empty(c, left)`: its text is blank, a hint, `ASK`, or
  `left` (text the driver itself typed and could not send).
- `inCore(nodes)`: a composer, and a node whose text is exactly `Core` with **no text node above it** (the header:
  the topmost text of the window). "Core" in a message or a list row is not the header.
- `Step next(nodes, viaProjects)`: `READY` when `inCore`; else tap `Core` when `viaProjects` and a node says exactly
  that; else tap `Projects`; else `UNKNOWN`.
- `typing(nodes)`: a text or description contains `Claude is typing`.
- `send(nodes)`: the node labelled exactly `Send` (text or description), only when there is **exactly one**, it is
  enabled and it is not above the composer (`y >= composer.top`). Otherwise null.
- `reply(nodes, sent)`: the anchor is the last non-editable node whose text equals `sent` (spaces normalised): his
  own message as the thread shows it. The reply is the `text` (not `desc`) of the non-editable nodes between the
  anchor and the composer, joined by line breaks, without the labels and without a text equal to the one before it.
  No anchor: null. Nothing after it: "". An old or late reply sits above the anchor and is never read.
- `shown(before, now, sent)`: is the message just sent on screen? True when `now` has more nodes equal to `sent`
  than `before`, or the last one has nothing after it (`reply` is ""). An earlier identical question with its
  answer under it is neither.
- `shape(nodes)`: one line for the log with **no content**: per node its flags, `y` and text length, and the
  label's name only when it is one of the constants. Logged when a turn fails on the screen, so the labels and
  positions can be fixed without anyone reading the thread.

**The driver.** `go()` = `stop()` is non-null: fail with that code. It is called after every `Screen` call returns
and before every `open`, `start`, `tap` and `type`, so an operation that was cancelled while it was blocked (a
helper read can take 70 s) does nothing more.

`prepare(Screen)`: `open()` (fails: `setup`). Then for at most 10 s, every 300 ms: `look`; empty: `start()` once (no
launch intent: `no-app`); `next(nodes, viaProjects)`: tap `Projects` (sets `viaProjects`), tap `Core` (only the step
after that), `READY`: done. Out of time: `no-core` when the Claude app is in front, else `screen`.

`ask(Screen, text)`:
1. `prepare` (a no-op when the thread is parked, which is the normal case).
2. `before = look`. Not `inCore`: `screen`. `typing`: `still-answering` (Core has not finished the last one). The
   composer is not `empty`: `screen` (a draft is never overwritten).
3. Tap the composer, `type` `sent = text + " Keep it short."` (as the skill says for voice turns).
4. `look` again. It must still be `inCore`, the composer must hold exactly `sent`, and `send(nodes)` must give a
   node: tap it, once. Otherwise remember `left = sent` and fail `screen` (or `not-sent` when only Send is missing).
   Never a second tap: a doubled message is worse than an error.
5. Poll every 250 ms; every look must be `inCore`, else `screen`. First, up to 5 s, until `shown(before, now, sent)`
   (else `not-sent`). This is the start race from the research, and it keeps an old answer to the same question
   from passing for the new one.
6. Then until `!typing` and `reply(now, sent)` is not empty and has not changed for `SETTLE_MS = 1000`. `reply` is
   null (his message scrolled off under a long answer): `long`. The 60 s limit is the mode's timer, seen here as
   `stop()`.
7. Return the reply, with the times, for the log line.

Codes and what is said: `setup`, `stopped`, `asleep` (the helper refuses a sleeping screen) -> `core_err_setup`;
`no-app`, `no-core` -> `core_err_app`; `screen`, `not-sent` -> `core_err_screen`; `timeout`, `still-answering` ->
`core_err_timeout`. All count as failures. `long` -> `core_err_long`, not a failure. `cancelled`: nothing is said
(its operation already ended).

### Wiring

- `J/GlassesLink.java` `Phone.deliver`: after the empty / service-off check, `state.take(command(text), now)`;
  anything but `NORMAL` goes to `CoreMode` and returns. Both transports end in `deliver`, so both are covered.
- The three `CoreMode.holds` lines and `Background.closeNow` ("Reserving the screen").
- Strings in `res/values/strings.xml` beside `memo_*`: `core_on` "Core mode on.", `core_off` "Core mode off.",
  `core_stays` "Still in Core mode.", `core_busy` "Core is busy. Try again in a moment.", `core_err_setup` "Core mode
  can't use the Glasses chat's hidden screen. Check Work in the background.", `core_err_app` "I can't find Core in
  the Claude app. It needs your work account.", `core_err_screen` "The Claude app didn't do what I expected.",
  `core_err_timeout` "Core hasn't answered yet.", `core_err_long` "Core's answer is too long to read here. Ask it
  for a shorter one."

### Alternatives considered

- Drive it with `Tools.call` / `do_steps` / a saved routine: cards on Send, typed work text in the step log, no way
  to extract the reply (research "Driving the app"). Rejected.
- A hidden screen of its own (key `core`, or an `outside-…` key): no reservation needed, but it needs keeper
  changes, moves the one Claude app task between two screens when the skill runs, and the brief names the Glasses
  chat's screen. Rejected.
- End Core mode when the Glasses chat starts a run, instead of refusing its screen tools: the close races the run's
  first tool call. Rejected.
- A before/after text difference as a second way to find the reply: it passes late answers and status lines for
  the reply (review F3). Removed.
- Put Core's replies into the Glasses chat to get 051 paging for free: work content in chat history and in the
  model's context on the next turn. Rejected by the brief.
- Treat a hang-up as the exit gesture: a hang-up is not proof of an exit (research). Rejected.

## Steps

1. `J/CoreMode.java` pure part (`Command`, `command`, `State`, constants) and `T/CoreModeTest.java`.
2. `J/CoreApp.java` pure part (`Node`, labels, `composer`, `empty`, `inCore`, `next`, `typing`, `send`, `reply`,
   `shown`, `shape`) and `T/CoreAppTest.java`.
3. `J/CoreApp.java` driver over `Screen` (`prepare`, `ask`, codes) and its scripted-fake tests in `CoreAppTest`.
4. The Android `Screen` in `J/CoreApp.java`; `closeNow` in `J/Background.java`.
5. `J/CoreMode.java` glue (enter, operation, exit, idle timer, wake lock, log lines); the nine strings in
   `app/src/main/res/values/strings.xml`; the branch in `J/GlassesLink.java` `deliver` with the shared "Glasses
   chat, made if missing" helper; `holds` in `J/ChatHub.java` `runEnded`, `J/Tools.java` `call`, `J/StepLog.java`
   `shoot`.
6. `docs/GUIDE.md`, "Hi Memo on MemoMind glasses": a short "Core mode" paragraph (start, exit, what it needs: the
   Claude app on the work account, Work in the background on in the Glasses chat; every question goes to Core while
   it is on; the Glasses chat can't use its hidden screen meanwhile; idle 10 min; text shows as any Hi Memo reply).
   Append what changed while building to `decisions.md`.

## Test plan

JUnit runs in CI only (`testGithubDebugUnitTest`); the same job compiles both flavours.

| Done-when | Proof |
|---|---|
| 1 phrases | `CoreModeTest`: table of utterances. START: "start core", "Hi Memo, start core.", "Start Core mode please", "core mode on", "start corps". EXIT: "exit core", "stop core", "end core", "Exit core mode.", "core mode off". NONE: "stop core dumping on the server", "what is core", "start", "exit", "". |
| 1, 2 sequences | `CoreModeTest` on `State`: every `take` case. While a start is in flight: other text and a second start are `BUSY` (never `NORMAL`); exit is `EXIT` and the start's late success is `STALE` with the mode off. A result after the timer already ended the operation is `STALE`. |
| 5 failures | `CoreModeTest`: a failed start is failure 1 and the mode stays on; a failed turn after it is `FAIL_EXIT`; a success between two failures resets. |
| 6 idle | `CoreModeTest`: not idle at 9 min 59 s or while busy; at 10 min `take` gives `NORMAL` with `expired` set once (a second `take` and a later `expire` do not set it again); "start core" after the deadline is `ENTER`. |
| 3 reservation | `CoreModeTest`: `holds` from `begin` until `closed()`, through exit, `FAIL_EXIT` and expiry; "start core" while `closing` is `BUSY`. Code review: `grep -n "CoreMode.holds" J/Tools.java J/StepLog.java J/ChatHub.java` shows the three sites (`Tools.call` has no unit seam). |
| 2, 4 screen | `CoreAppTest` on hand-made node lists: `inCore` true on a thread with the header; false for a chat with another title and a message that says "Core", and with no composer. `next`: thread, project list after the Projects tap, a list showing "Core" without it (taps `Projects`, not `Core`), unknown screen. `composer` ignores a password field; `empty` false for a draft, true for hint, `ASK` and `left`. `send`: one enabled below the field; null for two, for one above the field, for a disabled one. `typing`. |
| 2 reply | `CoreAppTest`: reply after the anchor only; a late reply above the anchor is not read; description-only nodes and labels dropped; no anchor gives null; "" while only the typing indicator follows. `shown`: false for an old identical question with its answer, true when a second copy appears, true when the only copy has nothing after it. |
| 2, 4, 5 driver | `CoreAppTest`, scripted fake `Screen`: a good turn taps the composer and Send once each, in that order; a repeated question whose new bubble comes late returns the new answer, never the old one; a draft, a dialog on top (a look without the thread, or an empty one), or the header changing after typing: no Send; the header changing while polling: `screen`; his message scrolled away: `long`; no new bubble in 5 s: `not-sent`. |
| 5 stop rules | `CoreAppTest`, same fake: `stop()` turns non-null during a blocked `look`, `open` or `tap` (exit, Stop, timeout): the driver returns that code and the fake records no later `tap`, `type`, `start` or `open`. |
| 3 no content | `CoreAppTest`: `shape` of a list holding "secret" texts contains none of them. Code review on `J/CoreApp.java J/CoreMode.java`: `grep -nE "sendGlasses\(|hub\.send\(|noteInChat\("` (chat dispatch) and `grep -nE "StepLog\.|Prefs\.set|FileOutputStream|Sessions\.Msg"` (persistence) find nothing; `grep -n "Log\."` lists every log call and each prints codes and numbers only. |
| 7 | CI green on the PR; GUIDE.md paragraph present. |

Pending for verify.md (need Nicholas, the glasses and the released app; `VERDICT: PARTIAL` until done). Each has a
run-time fallback (fail closed with a spoken error), so none blocks the build:

- A. Phone locked: "Hi Memo, start core", one question, "exit core". Fallback if the hidden screen or a label is
  not as assumed: the spoken error, and `core fail <code>` plus the `core shape` line in `adb logcat -s BuddyGlasses`.
- B. Time per turn from `core turn ok <ms>`; target 7-8 s.
- C. Labels and structure in the real app, from `shape` lines only: the header is the topmost text, the empty
  field (hint or `ASK`), one Send beside or below the field, "Claude is typing", reply nodes, status cards read out
  or not. Also: what on the Projects -> Core path tells the work account from a personal one (name and position of
  the marker, no content); if there is one, it becomes a constant the driver requires.
- D. Continuous Conversation: does the next round start after Buddy's spoken reply, and does it hear the reply.
- E. Long-press exit: what logcat shows (`unknown method …`, `hang-up`). If MemoMind sends something, a follow-up
  can exit on it.
- F. What speech-to-text writes for "start core" / "exit core" (extend `CORE` if needed).
- G. A long answer: ask Core for about ten lines ending with a known last word. On the glasses: does MemoMind's AI
  page show the end (scroll or pages)? On the phone side: `core turn ok` with all of it, or `long`. If the AI page
  cannot show the end, question 1's option (b) is the follow-up.
- H. Reservation: during Core mode type a message into the Glasses chat on the phone; its agent must report the
  screen is in use, and nothing of Core's thread may appear in that chat or its step pictures. Again right after
  "exit core": the agent sees an empty screen.

## Risks

- **The Claude app's node tree is unverified** (nobody may read the work thread in this run). Every rule fails
  closed (an error, never old text, never a tap on something else), so the first device run may need label or
  position fixes, guided by `shape`.
- **The account is not checked directly.** "Core is found under Projects, or the open thread's header is Core" is
  the brief's and the skill's test. If the app were switched to a personal account with its own chat or project
  titled exactly "Core", a turn would be typed there. Check C looks for a marker to close this.
- **Partial replies:** if "Claude is typing" goes away between Core's tool steps, a first sentence may be read as
  the answer. `SETTLE_MS` is the one knob.
- **Long replies:** if his message scrolls off, the turn says "too long"; if the app keeps his message on top, only
  the first screenful is read (check G). "Keep it short." makes both rare.
- **Status cards / tool lines in Core's thread** may be read aloud as part of the reply until filtered (check C),
  and a status line that appears together with a repeated question's new bubble can give `not-sent`.
- **Continuous Conversation may not work with a Buddy-spoken reply**; then each turn needs "Hi Memo" (still Core
  mode, still no model).
- **Phones whose hidden screen sleeps with the real one**: a locked turn fails with `core_err_setup`. Unknown for
  this phone (check A).
- **The idle timer stands still in deep sleep**: the mode is still off for the next utterance (checked when it
  arrives), but the spoken "Core mode off" and the closing of the screen can come late, when the phone next wakes.
- **The Glasses chat cannot use its hidden screen during Core mode**; its agent is told why. A typed request there
  that needs the screen waits for "exit core".
- **An app update that renames a label** breaks the mode with a spoken error; labels are five constants.
- "Hi Memo" questions that are not for work also go to Core while the mode is on (by design; GUIDE says so).

## Open questions

None that block the build.

## Questions for Nicholas

1. Where should Core's answer show on the glasses? (a) **Recommended:** as the Hi Memo reply text only, which
   MemoMind's own AI page shows, like every Hi Memo answer; nothing is stored. (b) Also in the Buddy display plugin
   with 051's paging, kept in memory only for a minute: about 50 more lines in `Glasses.java` and its tests, and it
   only shows when that plugin is open instead of the AI page. I planned (a): it meets the brief with no stored
   work content, answers are asked to be short, and device check G shows whether a long one can be read to its end
   on the AI page; if not, (b) follows.

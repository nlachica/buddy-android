# Decisions: 054-core-mode
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Core mode drives the Claude app with its own small driver, not through `Tools.call`
- Options: `Tools.call` / `do_steps` with a made-up caller (as Settings -> Routines does); a saved routine; a direct
  driver on `Background.display` / `gesture`, the accessibility window list and `ACTION_SET_TEXT`.
- Choice: the direct driver (`CoreApp`). `Tools.call` asks on a card for "Send", writes typed text into the step log
  (work content), shows "Using your phone" and answers in prose for a model; a routine cannot read the reply.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The screen is the Glasses chat's hidden screen (key = its chat id)
- Options: the Glasses chat's screen; a screen of its own (`core`); an `outside-...` screen.
- Choice: the Glasses chat's, as the brief says. No keeper or helper change: an idle chat's screen is left alone and
  the helper drops it after 10 min, the idle timeout. One condition in `ChatHub.runEnded` (`CoreMode.holds`) stops
  the minute-after-a-run close while the mode is on. Needs Work in the background on in that chat; turns are refused
  while that chat runs. A screen of its own would need keeper changes and would move the one Claude app task between
  two screens whenever the `work-core` skill runs.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - No approval card for Send; safety is a fixed list of four things the driver may tap
- Options: a card per turn; no card.
- Choice: no card. He entered the mode by voice and speaks each message himself; a card per turn defeats the fast
  lane. The driver taps only "Projects", "Core", the message field and "Send", types only into the thread whose
  header is "Core", never into a password field, and taps Send once. What Core asks is read back; his spoken answer
  is his own message.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Core's answer shows as the Hi Memo reply text only (assumed, asked in plan.md)
- Options: OpenClaw reply text only; also the 039 plugin with 051 paging from memory; messages in the Glasses chat.
- Choice: reply text only. The plugin shows chat history, and Core's words must stay out of it; a memory-only feed
  is extra code for a screen that is not in front during a Hi Memo conversation.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Exit: voice, 10 min idle (spoken), two failures; the long press is not built
- Options: also exit on a hang-up; on a MemoMind exit signal; silent idle exit.
- Choice: no gesture exit: Buddy gets no signal for it (research), and a hang-up is not proof. The idle exit says
  "Core mode off" aloud: a silent one would send his next work question to Buddy's model without him knowing.
  Device check E looks at logcat for a signal to use later.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - "Core mode on" is said after the Core thread is open; a failed start leaves the mode off
- Options: say it at once and fail on the first question; open first.
- Choice: open first (`prepare`, up to 10 s). The first question is then fast and "on" is true. The brief's
  "stays in Core mode" on failure is about turns.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The reply is what follows his own message; a before/after difference is the fallback
- Options: newest text on screen; anchor on the sent message; difference of the screen before and after.
- Choice: anchor first (a late reply to the last question sits above it and is never read), difference when the
  anchor is not found, an error when neither gives text. Done = message seen, "Claude is typing" gone, text
  unchanged for 1 s. The real node tree is unverified, so a content-free `shape` line is logged on failure.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - Phrases match the whole utterance; "Keep it short." is added to each message
- Options: substring match; whole utterance. With or without the skill's suffix.
- Choice: whole utterance after normalising ("stop core dumping on the server" goes to Core), with `corps|cor|kor`
  as spellings of "core". The suffix is the skill's rule for voice turns and keeps answers speakable.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - After exit the screen rests and closes a minute later
- Options: close at once; keep the thread parked; rest and close after 60 s.
- Choice: the same minute a chat's screen gets after a run, unless the mode is on again or the chat runs. Work
  content does not sit on a hidden screen for long.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The mode is on from an accepted "start core"; a failed start counts as failure 1 (replaces "a failed start leaves the mode off")
- Options: on only after the thread is open, a failed start leaves it off; on at once, the start is an operation
  like a turn.
- Choice: on at once (plan review F4). While it prepares, other speech gets "Core is busy" instead of going to
  Buddy's model, and "exit core" cancels the start. A failed start says the error and "Still in Core mode."; the next
  utterance retries; a second failure exits (`brief.md:28`). "Core mode on." is still said only once the thread is
  open. The rules live in a pure `CoreMode.State` so the sequences are tested.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 1

## 2026-12-19 - Core mode reserves the Glasses chat's hidden screen and closes it on exit (replaces "rests and closes a minute later")
- Options: only refuse Core turns while the chat runs; end the mode when the chat starts a run; reserve the screen.
- Choice: reserve (F2). While `CoreMode.holds` the chat's screen tools are refused in `Tools.call`, `StepLog` takes
  no picture and `runEnded` leaves the screen alone. Exit closes the display (`Background.closeNow`) before the hold
  ends, so no later run can read the thread. Live thumbnails Nicholas opens himself are not blocked: nothing is
  stored and no model reads them.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 1

## 2026-12-19 - The driver's screen rules fail closed; the account check stays "Core is found"
- Options: add a work-account marker now; tighten what is already read.
- Choice: tighten (F1). Top application window only and only the Claude app's; the header is the topmost text and
  says exactly "Core"; "Core" is tapped only right after the driver's own "Projects" tap; the field must be empty
  (a draft is not overwritten); exactly one enabled Send, not above the field, checked on a fresh look after typing.
  No account marker: how the app shows the account is unknown and may not be looked up in this run; `brief.md:25`
  accepts "Core can't be found" as the test. Device check C looks for a marker.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 1

## 2026-12-19 - The reply is read only under a newly shown copy of his message; the before/after difference is dropped (replaces the fallback in "The reply is what follows his own message")
- Options: keep the difference fallback; require proof of the new message.
- Choice: proof (F3): more copies of the sent text than before sending, or the last copy with nothing after it.
  Without an anchor nothing is read. A reply so long that his message scrolls off is said as "too long" and is not
  a failure.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 1

## 2026-12-19 - One 60 s timer on the main thread ends an operation; the driver checks `stop()` around every action
- Options: trust the worker's own deadline and an interrupt; a main-thread timer plus a stop check; shorter helper
  socket timeouts.
- Choice: timer plus check (F5). A helper call can block 70 s and cannot be interrupted, so the reply is ended by
  the timer and a late worker finds `stop()` set before it can tap. One thread per operation. The driver runs
  against a small `Screen` interface so this is tested with a fake. Idle time is `elapsedRealtime` and is checked
  when an utterance arrives, since the timer stands still in deep sleep (F6).
- By: Planner (claude-fable-5-2), after Plan Reviewer round 1

## 2026-12-19 - Send belongs to the field when the driver's own text switched it on
- Options: tie Send to the field by position (same row or the one below); by a shared parent node; by behaviour.
- Choice: behaviour (plan review 2, F2). With the field empty there must be no enabled Send (else nothing is
  typed); after typing, exactly one. No layout is guessed. Also: exactly one field, the Projects tab must be a
  clickable node in the bottom row, the Core row clickable and only beside that tab, a fresh look after the focus
  tap, and `Tools`' hit test before every tap. While Core shows a card with its own "Send", voice turns fail.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 2

## 2026-12-19 - The hold ends only on a confirmed close and is stored across restarts
- Options: trust `close`; close the Glasses chat's display at every Buddy start; store the held chat id.
- Choice: store it (F4): `Prefs` `core_held`, an id only. `Background.closeNow` reports whether the helper confirmed
  (or is not running). One rule, `settle()`, closes whenever the mode is off with a hold; it also covers a refused
  restart after the idle deadline (F9). A close at every start leaves nothing to retry from when it fails.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 2

## 2026-12-19 - An unchanged screen never proves a send (tightens "The reply is read only under a newly shown copy")
- Options: keep "the last copy has nothing after it"; require a change against the screen before sending.
- Choice: a change (F5): more copies than before, or an empty tail that was not there before. A retry of an
  unanswered question whose Send did nothing can no longer take the first one's late answer.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 2

## 2026-12-19 - A spoken Core reply ends when the speech is over; a voice exit answers on its own reply
- Options: end the reply as soon as speech is queued; wait for the speech as 052 does for questions.
- Choice: wait, with 052's `askOver` (2 s and silent, or 30 s) (F7), so Continuous Conversation does not hear
  Buddy's voice and send it to Core. The branch merges `main` first to have it. "Exit core" ends the cut-short
  request silently and says "Core mode off." on the exit request's own reply (F6).
- By: Planner (claude-fable-5-2), after Plan Reviewer round 2

## 2026-12-19 - The account check stays "by name" unless Nicholas picks otherwise (asked in plan.md, question 2)
- Options: require an account label now (none is known); hold sending back until both accounts were shown on the
  device; by name, with a device check for a label.
- Choice: by name (F1, second time). Telling the accounts apart needs the app on the other account, which only
  Nicholas can do, so it is a pending device check (C2), not a build gate. A sign-in screen fails closed and is tested.
- By: Planner (claude-fable-5-2), after Plan Reviewer round 2; open until Nicholas answers


## 2026-12-19 orchestrator: plan loop ended at round 3 (REVISE), binding for the coder
- Q1 (where answers show): (a), the Hi Memo reply text only; nothing stored. (b) only as a later follow-up if device check G fails.
- Q2 (work account): (a), by name, made strict per round 3 F1: READY only when the toolbar heading element (the heading node, not any top text) reads exactly "Core" AND the thread was reached through the Projects tab in this Core-mode session (re-verify after any re-open, never trust a parked screen alone).
- F2 binding: type only into the composer whose hint/desc is exactly "Ask Claude" and tap only the button with desc "Send" in the same composer row; any other field or button layout = stop with the spoken error.
- F3 binding: while Core mode holds the hidden screen, its live preview is not shown and screenshots/step pictures of that display are refused for every chat; read_screen text of Core content never goes to a model.
- F4 binding: collect the whole answer (scroll the reply to its end); if the end can't be reached, speak/show what was read plus "answer cut off, see the phone" — never present a partial answer as complete.
Everything else in plan.md stands.

## 2026-12-19 - F1: a parked thread is left with Back, then reached through Projects
- Options: close and reopen the display at each session (the app may restore the same thread); press Back.
- Choice: when the screen is a thread not yet reached in this session (field "Ask Claude", no Projects tab), the driver
  sends the Back key to the hidden screen, at most 3 times. Back is a key, not a tap. Reached = Projects tab, Core row,
  then a heading node outside what scrolls reading "Core" (this replaces the plan's "topmost text" rule). It is
  forgotten when the display id changes, the app had to be started, the screen stops being that thread, or the user
  had taken the app over.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - F2: "the same composer row" means the Send button overlaps the field vertically
- Options: overlap; also allow a row of buttons under the field.
- Choice: overlap only, the strict reading. RISK: if the real app puts Send in a row below the field, every turn fails
  closed with "didn't do what I expected"; the `core shape` log line shows the positions (device check C).
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - F4: the answer is read by scrolling the list; "long" is gone (replaces `core_err_long`)
- Options: gesture swipes; accessibility scroll actions.
- Choice: the list's own scroll actions (no pointer, nothing can be tapped). Back up to his message if the thread
  followed the answer down, then down until it cannot scroll further. Said as "Answer cut off, see the phone" after
  what was read when: the end is not reached by 50 s, his message cannot be got back, two looks share no line, the
  screen changes under it, or the text passes 3000 characters. None of these counts as a failure.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - F3: held screens give no frame to anyone
- Options: a check at each preview and picture; one in `Background.frame`.
- Choice: `Background.frame` (before and after the helper call), which every preview, paired device, screenshot and
  step picture goes through; `BackgroundPanel` also blanks its last picture. A thumbnail drawn before the mode began
  keeps its old picture. Not covered: an agent with phone commands running `screencap` on the hidden display itself.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 1, F1: the Projects view is known by its toolbar heading too
- Options: the tab's selected state; the same heading rule as the thread.
- Choice: one rule (`CoreApp.title`): the only heading outside what scrolls, with no text above it. The Core row is
  tapped only when it reads "Projects", the thread is Core only when it reads "Core". RISK: if the real app does not
  mark either as a heading, or shows text above it, "start core" fails closed; `core shape` shows it (check C).
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 1, F2 and F3: what proves a send, and repeated text
- Choice: a send needs the same field emptied, a change (as before) and, when something is under the newest copy,
  the line that was last before sending above it. A look joins what was read only by its end (no more "found anywhere
  in it"); a look after a scroll that joins in more than one way, or equals the one before it, is kept and the answer
  is said to be cut off. A false "cut off" is preferred to a silent gap.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 1, F6: while the hold lasts the Claude app is off limits to every chat, on any screen
- Options: protect only the held display; follow the Claude app wherever Android moves it.
- Choice: follow it (`CoreMode.hides`). `open_app` and a link that resolves to the app are refused; a screen tool
  whose screen shows the app is refused whole (so no blind tap either); no preview, screenshot or step picture of it.
  This also holds when it is the user's own look at the app on the real screen: agents wait until they leave it.
  Not covered: phone commands (`screencap`, `uiautomator`), the Claude app's own notifications, and paired devices
  viewing the real phone screen (the user's eyes, no model of Buddy's).
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 2, F5: every message row is kept, also an equal one right after another
- Options: drop equal neighbours when their bounds overlap; drop none.
- Choice: none. A control is told by its node (clickable and outside the list), not by its words. RISK: if the real
  app exposes one line twice (parent and child), it is read twice; device check G shows it.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 2, F3 and F4: refuse another composer; a smaller view never replaces what was read
- Choice: the composer must say "Ask Claude" before the thread counts as ready, so before a clear, a type or
  "Core mode on". RISK: if the real app drops that hint while a draft is in the field, an unsent draft is not cleared
  and turns fail until the screen is closed (exit). A view that is only the start of what was read is ignored, and an
  answer that does not contain what was seen is said to be cut off. A passing status line under the answer therefore
  gives a false "cut off".
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 orchestrator: code loop ended at round 3 (REVISE, F1 blocker + F2 major)
Both are real and small; one more loop with these binding:
- F1: re-check the Core hold right before a team member launches/takes com.anthropic.claude (after Team.takeApp returns, not only before the wait); while Core mode holds the Claude app, any other launch of it is refused with a short message. Add a test for the queued-launch case.
- F2: only clickable, enabled button nodes count as Send candidates; message text that reads "Send" is ignored, while a real competing button still stops the turn. Extend the fake with the review case.

## 2026-12-19 - Code review 3, F2: a "button node" is one that is clickable, itself or through a parent
- Options: require Android's Button class; clickable as everywhere else in the driver.
- Choice: clickable. The app's Send is not known to report a class. RISK: if a message row in the real app is itself
  clickable, a line that reads only "Send" still stops the turn (fails closed); `core shape` shows it (check C).
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 4 (round 1 of the second loop): answered although the loop was scoped to round 3
- Choice: the loop's "round 3 F1 and F2" were already in and passed review; the next round's three findings got the
  smallest fixes, one commit each.
- F2: Core is "typing" only for a line or description that is "Claude is typing" plus at most 3 characters. RISK: if the
  real indicator says more, a half-written answer that stands still for 1 s is read as complete (device check C).
- F3: the boundary is not pinned to the confirmed message (a message node has no identity that survives scrolling). A
  new copy of his words while reading marks the answer cut off; the lines above the quote may be missing.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Code review 5: a doubtful reading is said as cut off
- Choice: the reviewer's strict rules. While waiting only a straight extension replaces what was read; a last scroll
  down that reads nothing new means "cut off"; only dots or an ellipsis may follow the typing line. Device check G:
  RISK: a status line in the thread that the answer later replaces now gives "cut off", and if it is longer than the
  answer it is said instead of the answer. RISK: if the real list still scrolls when all its text is already read (only
  buttons below, or the rest of a paragraph partly on screen), long answers say "cut off" though complete.
- By: Coder (claude-sonnet-5-5)

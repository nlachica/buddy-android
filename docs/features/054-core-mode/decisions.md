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

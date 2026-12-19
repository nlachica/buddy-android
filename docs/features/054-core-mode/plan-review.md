# Plan review: 054-core-mode
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [blocker] The driver cannot identify the work account or the intended controls - `plan.md:89-101,112-121` accepts any “Core” before any non-password field and any “Send” across Claude windows. A personal chat mentioning Core passes, an existing draft gets overwritten, and a tool approval labelled Send can receive the tap. This violates `brief.md:19,25`. `Tools.java:2591-2618` already checks for covered or changed targets. -> Require a verified work-account signal and actual Core header, scope navigation to the tab and project list, and bind the empty Ask Claude field and its enabled Send button to the same foreground composer. Recheck before typing and sending. Fail closed on ambiguity, overlays, drafts or screen changes. Test those negative cases with synthetic nodes and verify the distinguishing markers on-device without recording work text.

F2 [blocker] A normal chat can read the parked work thread - `plan.md:55-70,135-141,212-213` checks for a run only when Core starts a turn. A Glasses run starting later can call `read_screen` on that same display (`Tools.java:661-669,715,1434-1449`) or save it in a step screenshot (`StepLog.java:108-129`). Resting the display for a minute after exit even retains its image (`Shell.java:409-414,520-529`). -> Reserve the display from preparation through cleanup. Refuse competing screen tools and skip step captures while reserved, recheck that background access is still enabled, and close the Core display before handing it back, including on failed entry. Test a chat starting during Core and immediately after exit. The grep in `plan.md:185` cannot detect this path.

F3 [major] An earlier answer can satisfy a new turn - `plan.md:102-107,122-126` accepts an already-visible identical question as the anchor before the new message appears. Its old answer can settle for a second. With no anchor, a cleared composer plus a late answer, status line or changed screen also passes the text difference test. -> Require evidence of a new outgoing message relative to the pre-send thread and a reply belonging to it in that same thread. Drop the unrestricted difference fallback. Test a repeated question whose new bubble is delayed, an anchorless late answer after timeout, and a screen change during polling.

F4 [major] Entry has no routing state - During preparation `busy` is true but `on` is false (`plan.md:45-59,135-136`). Exit says “off” without cancelling, a second start launches again, and a follow-up goes to `hub.sendGlasses` (`GlassesLink.java:584`). A late success can turn Core on after exit. -> Route pending entry explicitly. Let exit cancel and invalidate the start, reject other input as busy without invoking Buddy, and test these sequences through completion. Cover the first app-open failure too. The plan silently returns to normal routing on that failure despite the two-failure rule in `brief.md:28`. Keep the next turn on the protected retry path and announce the mode state.

F5 [major] Exit and timeout do not reliably stop the worker - `plan.md:63-71,112-126` drops stale results and checks Stop only at entry. A helper read can block for 70 seconds and `display` can retry (`Background.java:282-292,502-515`). The polling deadline cannot then finish the reply on time, and an old worker can resume and send after exit or Stop (`BuddyService.java:843-865`). -> Use a per-operation deadline and cancellation flag. Finish the reply once on timeout, release the wake lock, and check cancellation, deadline and revoked control after blocking calls and before each action. Test a delayed helper returning after exit, Stop and timeout with no subsequent Send.

F6 [major] Locked-phone sleep extends Core mode - The only expiry is `main.postDelayed` (`plan.md:72-73`). [Android Handler](https://developer.android.com/reference/android/os/Handler#postDelayed(java.lang.Runnable,long)) uses uptime, which pauses in deep sleep (also `WakeService.java:53-58`). A personal request after more than ten minutes can still go to the work account. -> Track elapsed real time and expire the mode before routing each incoming utterance as well as from the timer. Test a request after the deadline with the callback still pending and ensure the off announcement happens once.

F7 [major] The display check never proves a longer reply is readable - `brief.md:19,27` asks for paging and leaves the plugin optional. `plan.md:25-28,65,188-198,223-228` assumes the AI page suffices, clips at 3,000 characters and has no check for reading past the first screen. The existing 051 path only accepts chat messages (`Glasses.java:203-209,235-254`). -> Add a multi-screen reply with a known last line to device verification. Confirm native paging or provide a transient 051 path if needed, unless Nicholas explicitly narrows the requirement. Remove option (c), which contradicts the work-content constraint.

F8 [minor] The proposed privacy check rejects the planned parser - The grep in `plan.md:185` matches the required `send(nodes)` declaration at line 101. -> Match the actual chat dispatch calls, such as `hub.sendGlasses(`, and check logging and persistence sinks separately.

VERDICT: REVISE

### Planner response (round 1)

Code citations checked; all eight findings describe real gaps. Fixes are kept to conditions on what the driver already
reads, one pure state object and one small seam for tests. Section names below are in the revised `plan.md`.

F1: accepted in part - what changed ("CoreApp", "Safety rules"):
- `look` reads only the topmost application window of the display, and only when it is the Claude app's. A dialog,
  sheet or another app on top leaves no composer, so the turn fails `screen`; nothing is searched "across windows".
- Header: `inCore` needs the exact-`Core` node to be the topmost text of that window (no text above it), not any
  "Core" before the field. A personal chat that mentions Core does not pass.
- Navigation: `Core` is tapped only as the step after the driver's own `Projects` tap in the same `prepare`, never
  from a chat list or home screen.
- Field and Send: the composer must be empty (or hold the driver's own unsent text) before typing; a draft fails
  `screen` and is not overwritten. After typing, one fresh look must still be `inCore`, hold exactly the typed text,
  and show exactly one enabled `Send` that is not above the composer; that node is tapped once. Two Sends, a Send in
  a card above the field, a disabled Send: fail closed.
- Negative cases are tests on synthetic nodes (Test plan, "screen" and "driver" rows).
- Rejected part: a "verified work-account signal". Nobody has seen how the app shows the account (research
  "Constraints": unverified; opening the app in this run would pull work content in), and `brief.md:25` names the
  test itself: "not on the work account or Core can't be found", which is the skill's proxy too. Inventing a marker
  blind would be a guess. Device check C now records which marker (by name and position, no content) tells the
  accounts apart; if one sits on the Projects -> Core path it becomes one more constant. The remaining hole (the app
  switched to a personal account that has its own chat or project titled exactly "Core", left open) is in Risks.

F2: accepted - what changed ("Reserving the screen"):
- `CoreMode.holds(chat)` is true from an accepted "start core" until the display is closed. While it holds:
  `Tools.call` refuses the Glasses chat's screen tools (one condition where the hidden display is picked, so
  `read_screen`, `screenshot`, `do_steps` and the rest never reach that display); `StepLog.shoot` takes no picture
  for that chat (it shoots after every tool, also non-screen ones); `ChatHub.runEnded` neither rests nor closes it.
- Exit closes the display at once (`Background.closeNow`, the helper call made on the calling thread) and only then
  clears the hold. The rest-for-a-minute after exit is gone, so no image or thread is left for the next run. A failed
  start now keeps the mode on (F4), so its display is closed by the same exit.
- Background access is rechecked before every action (`Screen.stop()` returns `setup` when `Background.on` is false).
- "Turns are refused while the Glasses chat runs" is dropped (the reservation replaces it); "start core" is still
  refused while that chat is running, since its agent may be mid-step on the screen.
- Proof: `CoreModeTest` (hold from start to closed, through exit, failure exit and idle); the three one-line call
  sites by grep and review (`Tools.call` has no unit seam); device check H (a message typed into the Glasses chat
  during Core mode and right after exit).
- Not changed: the live thumbnails Nicholas can open himself (`Bubble`, `MonitorActivity`, paired devices) still
  show the screen. They are his own eyes, stored nowhere and read by no model; the brief's rule is about the model,
  chat history, memory and the vault.

F3: accepted - what changed ("ask"):
- The `fresh` before/after fallback is removed. No anchor means no reply.
- New pure `shown(before, now, sent)`: the sent message counts as seen only when the screen has more copies of it
  than before sending, or the last copy has nothing after it. An old identical question with its old answer under it
  is neither, so the driver waits for the new bubble (5 s, else `not-sent`).
- Every poll must still be `inCore` (same top window, same header); otherwise `screen` at once.
- Tests: repeated question with a delayed new bubble (old answer never returned); a late answer with no anchor
  (nothing read); the header changing mid-poll.
- Consequence, stated in the plan: a reply so long that his message scrolls off the hidden screen can no longer be
  read through the fallback. It is said as `core_err_long` and is not counted as a failure (Core did answer).

F4: accepted - what changed ("CoreMode", `State`):
- The mode is on from the moment "start core" is accepted (`on`, `busy`, hold set), not from the end of `prepare`.
  While it prepares: "exit core" exits and invalidates the start (a late success is `STALE`); a second "start core"
  and any other utterance get `core_busy` and never reach `hub.sendGlasses`.
- A failed start is failure 1 and the mode stays on (`brief.md:28`); the next utterance retries through `ask`'s own
  `prepare`; a second failure exits. Every first failure now ends with "Still in Core mode.", the second with "Core
  mode off.", so the state is always announced. This reverses my earlier decision "a failed start leaves the mode
  off" (new entry in `decisions.md`).
- The mode's rules move into a pure `CoreMode.State` (`take`, `begin`, `end`, `off`), so these sequences are tested
  through completion in `CoreModeTest`.

F5: accepted - what changed ("CoreMode" turn, "CoreApp" driver):
- Each start or turn is one operation with an id. A main-thread timer at 60 s ends it once (`end(op, false)`: the
  reply is finished, the wake lock released, the failure counted); `end` answers `STALE` to any second result.
- The driver calls `Screen.stop()` after every blocking call and before every action (open, start app, tap, type).
  It returns a reason when the operation is no longer current (exit, timeout), when `controlRevoked()` is set (Stop,
  now checked throughout, not only at entry) or when background access is off. A worker that comes back late from a
  70 s helper read therefore cannot tap Send.
- One thread per operation instead of one queue, so a stuck old operation does not hold up the next turn.
- To test this, `prepare`/`ask` run against a small `CoreApp.Screen` interface (look, open, start, tap, type, sleep,
  now, stop); the Android implementation is thin. `CoreAppTest` drives it with a scripted fake: stop, exit and
  timeout arriving during a blocked call, asserting no tap follows.
- Not done: a shorter socket timeout for helper calls. With the timer and the checks a long block is harmless.

F6: accepted - what changed ("CoreMode", idle):
- `lastAt` is `SystemClock.elapsedRealtime()` (counts deep sleep). `State.take` expires the mode before routing
  every utterance, so a request after the deadline goes the normal way even if the timer has not fired. The timer
  stays for the spoken "Core mode off" when nothing is said.
- The announcement happens once: `take` flags the expiry, the glue says `core_off` on that utterance's reply, and
  the late timer finds the mode off and does nothing. Tested in `CoreModeTest`.

F7: accepted in part - what changed (Test plan check G, Questions for Nicholas):
- Device check G: ask Core for a reply of about ten lines that ends with a known last word; note whether MemoMind's
  AI page shows the end (scrolls or pages), and what the driver read on the phone side.
- Option (c) (messages in the Glasses chat) is removed from the question; it contradicts the work-content rule.
- Rejected part: building the transient 051 path now. `brief.md:27` says the display plugin is "fine, but not
  required", each message carries "Keep it short.", and whether the AI page pages by itself is exactly what G
  finds out. The question to Nicholas stays, with the transient path as the follow-up if G fails.

F8: accepted - the check is now three greps: chat dispatch (`sendGlasses\(|hub\.send\(|noteInChat\(`), persistence
(`StepLog\.|Prefs\.set|FileOutputStream|Sessions\.Msg`) and a listing of every `Log.` call for review. None matches
`send(nodes)`.

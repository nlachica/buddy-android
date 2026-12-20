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

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [blocker] The driver ignores an explicit personal-account warning - A screen with “Core” at the top, “Personal” below it and an empty composer passes `inCore` (`plan.md:146-151,176-180`). Even if the app shows the wrong account, the driver types the work request. The skill explicitly stops in this case (`work-core/SKILL.md:27`, `brief.md:25`). Check C cannot discover an account label from `shape` alone, which names only five known labels and runs on failure (`plan.md:142-144,162-164,262-265`). -> Establish the account and project cues with a content-free device check before enabling work sends. Reject sign-in, personal or unverified identity before typing, including on the parked path. Test identical Core headers with different account states.

F2 [blocker] The tap rules still allow unrelated controls - `plan.md:132-154,170-181` accepts the last non-password editable and a sole enabled Send anywhere below its top. A second empty field and its own Send in an action sheet can pass. Even plain message text “Projects” can trigger navigation. The coordinate tap ignores covering windows, and the field is not rechecked after the focus tap. -> Require the actual Projects tab and project row, and bind the Ask Claude field and Send to the same composer. Recheck the focused field before typing and verify the hit target before gestures (`Guard.java:618-646`, `Tools.java:1577-1593`). Test an unrelated lower Send, a second field, a covered target and a changed field after focus. None may receive work text or an action.

F3 [blocker] A highlighted ask can move the reserved thread to the phone - The guard at `plan.md:106-109` covers only `SCREEN`, which excludes `ask` (`Tools.java:1122-1124`). An `ask` with `highlight` calls `toScreen` independently (`Tools.java:775-778,1408-1416`). That moves the task to the real screen and disables background mode (`Background.java:426-457`), where the next read or screenshot bypasses the hold. -> Refuse this transfer while the key is held, leaving ordinary questions alone. Extend check H to try a highlighted ask and verify no move, background change or readable thread.

F4 [blocker] Cleanup can hand the same work screen to a later run - `plan.md:88-90,99,115-117` treats a synchronous return as proof of closure. `Background.java:356-366` removes the local entry first, skips missing entries and swallows I/O errors. The helper lives in another process and reuses an existing screen by chat key (`Shell.java:41-44,520-529`). A failed close or Buddy process restart during Core mode can therefore leave the next `read_screen` on the work thread. -> Keep a content-free pending-cleanup marker for the key until the helper acknowledges close or confirms absence. Check it before normal reuse after restart. Test failed close and process recreation with a surviving helper.

F5 [major] An unchanged unanswered question counts as a new send - With the previous identical question still last and no reply, `shown(before, before, sent)` is true by the empty-tail rule (`plan.md:159-161,182-186,250`). After a timeout, a retry whose Send did nothing can read the first turn's late answer as its own. -> Require a new non-editable outgoing bubble or a demonstrable change from the previous tail. An unchanged list must never establish a send. Test an unanswered identical tail, ineffective Send and late answer, alongside the delayed successful retry.

F6 [major] Voice exit leaves its own request unfinished - The on-state command returns `EXIT`, not `SAY_OFF` (`plan.md:57-59`). The EXIT branch ends only the previous in-flight reply and closes the screen (`plan.md:88-95`). It never speaks “Core mode off” or ends the exit command's own reply. HTTP waits for the end marker and WebSocket needs the final event (`GlassesLink.java:143-158,432-450`). -> Acknowledge and end the exit request exactly once, separately from cancelling the old operation. Test idle and mid-turn voice exits with distinct fake replies and a late worker result.

F7 [major] Continuous Conversation can feed Buddy's speech back to Core - `plan.md:85,95,266` ends the reply as soon as speech is queued. The specified base `main` already delays the end for this exact listening handoff (`main:GlassesLink.java:485-488,796-801`, feature 052). Even “Core mode on” can be heard as a new START and spoken again. -> Reuse the bounded `askOver` check with `Voice.isSpeaking()` for spoken Core replies. Test the end timing with speech active, finished and stuck. On integration, keep Core routing ahead of 052's `takesAnswer` (`main:GlassesLink.java:640-647,683-704`) and test a pending question in another chat cannot consume Core speech.

F8 [major] A previously scheduled close can destroy an active turn - The guard in `plan.md:112-113` skips scheduling during Core mode only. Finish a normal Glasses run, enter Core within a minute, and the old callback still sees the same idle chat and run id (`ChatHub.java:2923-2933`). Core never starts a chat run. The callback can close the screen after Send and lose the answer. -> Check `!CoreMode.holds(ses.id)` inside the delayed callback too. Test a callback scheduled before entry and fired while Core is polling.

F9 [minor] A refused restart after expiry strands the hold - If the idle timer is late and “start core” arrives while the Glasses chat is running, `take` expires the mode but skips cleanup for ENTER, then ENTER refuses (`plan.md:55-65,72-78`). The mode is off with its screen tools still blocked until a later successful session. -> Skip expiry cleanup only when the same key is successfully reserved again. Test a refused re-entry after the deadline.

VERDICT: REVISE

### Planner response (round 2)

Citations checked against the code; all nine describe real gaps. The branch was cut before 052 and 053 were merged
(`git merge-base HEAD main` is `e93565be`), so the plan now starts with a merge of `main` (step 0). Section names
below are in the revised `plan.md`.

F1: accepted in part - what changed ("CoreApp", Test plan, check C2, question 2):
- A sign-in screen is a named, tested case: one field, no "Core" header, no Projects tab; `inCore` is false, `next`
  is `UNKNOWN`, the turn ends `no-core` and says the app needs the work account. Nothing is typed.
- Check C could not find an unknown label from `shape`; that is right. New check C2: Nicholas looks at the app
  himself and says whether the Core thread or the Projects tab shows the account, and where. If it does, the label
  becomes a constant required on every turn, the parked path included.
- The choice is now put to Nicholas (question 2): account by name as the brief and the skill do, or hold sending
  back until he has shown both accounts.
- Rejected part: a required account cue and a "Personal" test now. No one has seen such a label; a guessed constant
  either never matches or stops real turns (an exact "Personal" can be a line of Core's own answer). Telling the
  accounts apart needs the app signed in to the other account, which only Nicholas can do, so by the playbook rule
  (device-gates-become-fallbacks) it is a pending device check with a fail-closed run time, not a gate on the
  build. `brief.md:25` names two stops; "Core can't be found" is the one with a known shape on screen. The hole that
  remains needs a personal chat or project that he himself named exactly "Core" (Risks).

F2: accepted - what changed ("CoreApp" pure functions and `ask`, `Screen.tap`):
- Projects: `tab(nodes)` is the one clickable node labelled exactly `Projects` in the bottom row. Message text
  "Projects" is not clickable and not at the bottom, so it is never tapped.
- Core: `row(nodes)` is the one clickable node labelled exactly `Core`, only while the tab is on screen, and still
  only as the step after the driver's own tab tap.
- One field: `composer` needs exactly one editable, non-password node. A second field: no composer, `screen`.
- Send belongs to the field by behaviour, not position: before typing, with the field empty, there must be no
  enabled Send anywhere (else `screen`, nothing typed); after typing, exactly one enabled, clickable Send, not above
  the field. That Send was switched on by the driver's own text. An unrelated Send, lower or higher, is enabled
  before typing and stops the turn. Position and shared-parent rules were considered and dropped: both guess at an
  unseen layout (Alternatives).
- After the focus tap the driver looks again (still Core, still one empty field) and types into that look's node.
- Hit test: `Screen.tap` uses `Guard.nodeAt` over the display's windows, as `Tools` does; the topmost thing at the
  point must be the target (or inside it, or under the same clickable ancestor). Covered or moved: no gesture,
  `screen`.
- Tests added for each: a lower unrelated Send, a second field, a refused (covered) tap, a field changed after focus.
- Consequence, stated in Risks: while Core shows a card with its own "Send" button, voice turns fail on purpose.

F3: accepted - `Tools.toScreen` gets the same `CoreMode.holds` refusal on its first line, which covers `ask` with
`highlight` (and `point_out`, already refused earlier). An `ask` without `highlight` is untouched. Check H now
includes a highlighted ask: nothing moves, background mode stays on. Not changed: "Show on my screen" in the chat's
own panel (`BackgroundPanel.java:78`) is Nicholas's own tap, like opening the Claude app himself; the next turn then
fails `setup`.

F4: accepted - what changed ("Reserving the screen", `State`):
- `Background.closeNow` always asks the helper (also with no local entry) and returns whether the display is known
  to be gone: the helper answered, or nothing listens on its port (no helper, so no display). Otherwise false, and
  the hold stays.
- The held chat id is stored (`Prefs` `core_held`, an id only), written at an accepted start and cleared when the
  close is confirmed. After a restart `CoreMode` starts off but holding, so the chat's screen tools and step
  pictures stay refused, and `settle()` (run at service start, at each Hi Memo and after each refused call) closes
  the surviving display.
- Tests on `State`: a failed close keeps the hold and asks for another close; a state created from the marker holds
  until `closed(true)`. Check H adds a force stop of Buddy during Core mode.

F5: accepted - `shown` no longer accepts an unchanged screen. A send is proven by more copies of the message than
before, or by the last copy having nothing after it when that was not already so before sending. Tests: unchanged
unanswered tail (false), the Send that does nothing followed by the first turn's late answer (`not-sent`, answer not
returned), the retry that works (new answer). Cost, in Risks: a real send can read as `not-sent` when an old
identical question scrolls off as the new one appears.

F6: accepted - the voice EXIT now does two separate things: `off()` returns the reply of the request it cut short,
which is ended with no words, and `say(r, core_off)` speaks and ends the exit request's own reply. `State` carries
the in-flight reply (`pending`) so this is tested with two distinct fake replies, idle and mid-turn, with the
worker's late result `STALE`.

F7: accepted - every spoken Core reply goes through `say`, which ends the reply only when 052's
`askOver(ms, Voice.isSpeaking())` holds (2 s and silent, or 30 s), under a timed wake lock. `askOver` is already
tested for speaking, finished and stuck. In `deliver`, `take` is placed before `takesAnswer`, so a question pending
in another chat cannot take a Core utterance (`State` test: on means `TURN`; the order is a review check). Limit, in
Risks: speech longer than 30 s.

F8: accepted - the delayed close in `ChatHub.runEnded` checks the hold when it fires, through a small static
`screenGoes(running, sameRun, held)`, tested for a close scheduled before the start.

F9: accepted - the "unless the route is ENTER" exception is gone. One rule, `settle()`, runs after every route,
outcome and timer: off with a hold and no close under way means close now. A "start core" refused after the deadline
leaves exactly that state, so the display is closed and the hold ends. Tested: refused re-entry after the deadline
needs a close; an accepted one does not.


## Round 3 - Plan Reviewer (gpt-6.3-astra)
F1 [blocker] A parked screen bypasses both account and project identification - Question 2(a) promises a thread reached under Projects and assumes a personal chat would have to be named Core (`plan.md:389-395`). But `next` returns READY before checking `viaProjects`, and any topmost text qualifies as the header (`plan.md:167-171,185-194`). A personal chat with an icon-only toolbar, “Core” as its first visible message and an empty Ask Claude field passes without any such title. Neither account nor project provenance is checked. This violates `brief.md:25` and `work-core/SKILL.md:27`. -> Require a verified work-account and Core project cue before typing, including on the parked path. Use C2 to establish the cues without recording content, keeping sends disabled when identity is unknown. Test a first visible message of “Core” and identical headers under work, personal and unknown accounts.

F2 [blocker] An outward action form can pass the revised Send test - `plan.md:185-199,223-231` accepts any single non-password field with any hint. If an inline action replaces the composer with a blank “Message” field and a disabled Send below it, typing enables that Send. Every check passes, including the hit test, and the driver submits the action forbidden by `brief.md:25`. The fresh look also accepts a different empty field after focus despite the test promised at `plan.md:313`. -> Positively identify Ask Claude and its associated Send, verify the same composer survives focus and typing, and refuse ambiguous forms. Test a sole action field whose Send enables on input and a field swapped after focus. Neither may receive work text.

F3 [major] A live preview can still put Core text in a model request or step file - The reservation deliberately permits real-screen screenshots and only skips step pictures for the held chat (`plan.md:125-133`). Buddy renders the held display in a resizable preview (`BackgroundPanel.java:53-56,143-166`). While it is visible, `screenshot(screen="user")` captures that preview for the model (`main:Tools.java:655-661,3780-3809`), and another foreground chat's step capture can save it to disk (`StepLog.java:121-147`). -> Withhold frames for held keys at `Background.frame` (`Background.java:385-389`), including results returning after reservation starts. Extend H to check a real-screen screenshot and another chat's step picture with the preview open using synthetic work text.

F4 [major] The driver can discard the end of the answer before paging - `plan.md:93-94,235-237,335-337,360-361` treats a lost anchor as success with only an error, or reads the first visible screen as the full answer. Neither native paging nor the proposed plugin fallback can display words the driver never collected. This leaves `brief.md:19` unmet even if MemoMind pages perfectly. -> Separate speech limits from display text. Collect the rest of the same reply when it exceeds the hidden viewport, or get explicit agreement to limit replies to one phone screen. Test a reply spanning two phone views and require the known final word on the glasses in G.

VERDICT: REVISE

# Decisions: 041-no-blocked-screens
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - Three answers for Buddy's own screens: open, ask, never
- Options: relax `Guard.offLimits`; list the screens by activity; keep `Ui.protect` as "ask" and add `Ui.forbid` for "never".
- Choice: `protect` means ask, new `forbid` means never, decided in a new fork file `OwnScreens.java`. `protect` covers
  both settings and approval cards today, so relaxing it would let agents press Approve. Keeping its name leaves about 60
  upstream call sites alone. `Guard.offLimits` is deleted so an upstream change to it conflicts instead of being missed.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - What stays untouchable
- Options: cards only; cards plus the Waiting list; also the Team setup sheet (Researcher's suggestion).
- Choice: the bubble and its cards, the inline approval box and the Waiting list (replies waiting for approval). Team
  setup is carded: a carded tap on "Start the team" still needs Nicholas's yes, so nothing approves itself.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - With "Let agents tap Buddy's screens" off, Buddy cards instead of blocking
- Options: stay blocked when off; card.
- Choice: card, including opening Buddy. Nicholas's ask says "Nothing should be outright blocked". The switch now decides
  whether the ordinary parts (Chats list, a chat, main Settings) need a card.
- By: Planner (claude-fable-5-2), from the brief's verbatim ask

## 2026-12-16 - The own-screen card is never skipped
- Options: the normal tap path; a path of its own.
- Choice: its own path, also in Bypass, with Buddy on Trust, or after an earlier `confirm`. A tap can't tell which setting
  it changes, and 020 promises that approvals and safety settings keep their card in Bypass. `buddy_settings` keeps its
  finer rule, so it stays the quicker way in a Bypass chat.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Scrolling goes without a card, sliders ask
- Options: card every stroke; free except on sliders.
- Choice: free except on sliders, pending Nicholas's answer (plan, Questions). Scrolling changes nothing, and the
  brief's done-when is about taps.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - `computer/<name>` takes `user@address[:port]` and saves without an SSH test
- Options: JSON or `user@address[:port]`; test first or save first.
- Choice: the form Buddy already shows, saved first. The key line only exists for the agent after adding, so a test before
  saving would always fail. The card stays in Bypass, because it gives agents a new machine.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Split the `phone_shell` tripwire
- Options: keep it whole; card all of it; split it.
- Choice: touch commands stay refused, since a delayed `input tap` could press Approve on a later card. Commands that name
  Buddy or the accessibility settings always card.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Audit: what happens to each hard refusal
Starts from the table in `research.md`. The Coder corrects a row if the code ends up different.

| Refusal | Outcome | Why |
|---|---|---|
| Tap, long press, type on protected parts of Buddy | carded | brief |
| Scroll or swipe there | allowed; sliders carded | changes nothing (question to Nicholas) |
| Any Buddy screen, `open_app`, `open_url`, with the switch off | carded | brief's ask |
| Team setup sheet | carded | the card is the user's yes |
| `phone_commands_ask`, `chat/<id>/shell_ask` read-only | carded, also in Bypass | brief |
| `computer/<name>` couldn't add | carded, also in Bypass | brief |
| `phone_shell` naming Buddy or accessibility settings | always carded | shows the exact command |
| `phone_shell` touch commands | kept | could press Approve on a card; the phone tools do the same with checks |
| Bubble, approval and question cards, inline approval box, Waiting list | kept | non-goal: a card an agent can answer is no card |
| Any touch while a card waits | kept | same reason |
| Password, code and payment fields (`type_text`, `browser_type`) | kept | non-goal |
| `chat/<id>/allowed/<app>` for money, Settings, store and installer apps | kept | the app doesn't offer it to Nicholas either |
| Approvals of a notification rule's chat | kept | the app hides it too |
| `tool/confirm` and `tool/ask` off | kept | the app locks them; without them there are no cards or questions |
| Add or remove an API service, its address; change an MCP address | kept in the tool | reachable by carded taps; an MCP server can also be removed and added again, so its key doesn't follow to a new host |
| Not signed in, background mode not paired, no past team, no Linux, no picture saved | kept, reworded | a missing state, not a permission; the message says where to fix it |
| Phone commands off, a tool off, background browser off | kept, reworded | the user's switch; each is a carded setting |
| `install_apk` of Buddy | kept | `update_buddy` does it, with a card |
| Rules or replies on Buddy's own notifications | kept | would feed Buddy to itself |
| Sub-agent refusals | kept | the chat the user talks to can do it |
| Notification-rule runs: settings, computers, phone commands, installs, schedules, Buddy's own protected screens | kept | someone else's text drives the run, and the user may be away |
| Phone locked, paused, stopped, step cap, F-Droid build, site refuses the browser | kept | a state or the platform, not a permission |
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Swipes ask, scrolling uses the scroll action (replaces "Scrolling goes without a card, sliders ask")
- Options: free strokes except on sliders; card every scroll and swipe; card raw swipes and scroll by accessibility action.
- Choice: the last. A sideways swipe inside a switch row still clicks it, so a raw stroke is never safe without a card. The
  scroll action presses nothing, so it needs no card and no question to Nicholas.
- By: Planner (claude-fable-5-2), after plan review F4

## 2026-12-16 - Own-screen cards are answered on the phone only
- Options: phone only for the Add a computer sheet; phone only for every own-screen card.
- Choice: every one. A tap can't tell what it changes, and letting a computer or device in is reserved for the phone.
  `buddy_settings` adds a computer the same way; removing one keeps its old rule, also in Bypass. This replaces the Bypass
  sentence of the `computer/<name>` decision: the card stays because of `askOnPhone`, not `keepsCard`.
- By: Planner (claude-fable-5-2), after plan review F3

## 2026-12-16 - Sheets take over the mark of their screen
- Options: mark each dialog; protect every confirm dialog in Buddy; inherit in `Ui.bottomSheet`.
- Choice: inherit. One place, it covers dialogs upstream adds later, and it adds no cards on screens that are open today.
- By: Planner (claude-fable-5-2), after plan review F2

## 2026-12-16 - A saved key going to a new address is named on the card
- Options: leave the generic card; ask for the key again; name the address on the card.
- Choice: name it, and stop the tap if the address changes meanwhile. Asking for the key again would change the screens for
  Nicholas too, and agents don't type keys.
- By: Planner (claude-fable-5-2), after plan review F7

## 2026-12-16 - Keeping a target valid while its card is open
- Options: find the row again after the card; don't redraw for a card.
- Choice: don't redraw. Scheduled compares what it shows; the Chats list waits until the tap has ended. Finding a row
  again would need an identity on every row.
- By: Planner (claude-fable-5-2), after plan review F1

## 2026-12-16 - Audit: additions and changes after plan review round 1
Rows here replace the earlier row on the same subject.

| Refusal | Outcome | Why |
|---|---|---|
| Swipe on protected parts of Buddy | carded | see the swipe decision above |
| Scroll there | allowed, by scroll action | presses nothing |
| `share`, `save_to_downloads`: files outside the work folder or the chat's own files (`PhoneTools.java:235-264`) | kept | keeps Buddy's own data and other chats' files apart; the agent can hand out anything in its own folders |
| `install_apk` from outside Buddy's Linux | kept | same boundary |
| `chat/<id>/folder` while an agent works there (`SettingsTool.java:749-751, 779-781`) | kept | the app refuses Nicholas too |
| Background browser: only http and https (`BrowserTools.java:165`) | kept | other schemes reach local files and browser internals; `open_url` opens other links on the phone |
| `reply_notification`: a second reply, a newer message, or the user answered already | kept | prevents double or wrong replies; a later run can answer |
| Notification-rule runs: `clipboard_read`, `share`, `save_to_downloads`, `take_photo`, `location`, `notifications`, `calendar_events`, `call_log`, `sms_list` (`PhoneTools.java:49-51, 133-135`); `buddy_settings`, `update_buddy`, `install_apk`, `wait_for_install`, `phone_shell`, `run_on_computer`, saving routines, notification rules, schedules, teams; Buddy's protected screens | kept | someone else's text drives the run, and the user may be away |
| Tools that only work in Buddy's own chats, or for a team's leader | kept | there is no chat or team for them to act on |
| Limits: length of a value or command, number of scheduled messages, repeats of one action | kept | limits, not permissions |
| A covered element, an unknown app, setting, tab or file | kept | nothing there to act on |
- By: Planner (claude-fable-5-2), after plan review F5

## 2026-12-16 - The card names the control under the finger
- Options: the element the agent named; the control that will be pressed.
- Choice: the control that will be pressed, for the card, its note and the check after it. The centre of a list can lie on
  a Save button, and the list itself stays the same while that button changes.
- By: Planner (claude-fable-5-2), after plan review round 2, F2

## 2026-12-16 - Text search sees Buddy's screens, but not the chat's own messages
- Options: keep skipping Buddy; search all of it; search it without cards, the message list and the working line.
- Choice: the last. Skipping Buddy makes a text tap fail before any card. The message list repeats what the agent said, so
  `wait_for` would find its own words there.
- By: Planner (claude-fable-5-2), after plan review round 2, F1

## 2026-12-16 - The public key line is read from the private key
- Options: repair the cached line by making a new key; return an error; read the line from the private key.
- Choice: read it, and never overwrite an existing key. All computers share that key, so a new one would lock Buddy out of
  each of them. It also removes the cached copy, which was the part that could go bad.
- By: Planner (claude-fable-5-2), after plan review round 2, F4

## 2026-12-16 - Rows in a chat redraw by key (adds to "Keeping a target valid while its card is open")
- Options: hold every chat redraw while a card waits, as the Chats list does; a key per row.
- Choice: a key per row. A held chat would show a finished run as still working, for up to 5 minutes.
- By: Planner (claude-fable-5-2), after plan review round 2, F5

## 2026-12-16 - Audit: additions after plan review round 2

| Refusal | Outcome | Why |
|---|---|---|
| Text taps and steps, routine replay and `wait_for` don't see Buddy's windows (`Tools.java:1638, 1661, 2182, 2211`) | lifted; taps found this way are carded like others | brief |
| The same lookups in the bubble, approval cards and the Waiting list | kept | those stay untouchable |
| The same lookups in a chat's message list and working line | kept | they repeat the agent's own words; `read_screen` still shows them, and a tap by element or position works |
| `press` in background mode: only Back (`Tools.java:3085-3088`) | kept | Home, Recents and the shade act on the user's real screen; `open_app` switches apps |
- By: Planner (claude-fable-5-2)

- 2026-12-16 (orchestrator, plan loop exit 3): both round-3 findings accepted as written and folded into coding:
  F1 the Trust card names "All apps" or the specific app + package and is rechecked after approval (distinct cards
  tested); F2 "Check and add" card shows name, user, host, port and any existing destination it replaces, snapshot
  compared before dispatch (changed destination = no SSH check, no write; tested). No further plan round.

## 2026-12-16 - The card's label is the control's own first text
- Options: `Guard.buttonLabel(control)`; the first text or description inside the control, then `buttonLabel`.
- Choice: the latter. For a row (the control is a container) `buttonLabel` looks beside it and can name a neighbour; the
  row's title is inside it. `Guard.shortLabel` became package-visible for this.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - F1 and F2 card lines (how the orchestrator's two round-3 findings were built)
- F1: every mode button (not only Trust) carries the line "All apps" or "<label> (<package>)", since they all read the
  same on every row.
- F2: "Check and add" carries the existing `web_card_computer` text with `user@host:port` (port always written), plus
  `tools_card_replaces` when a saved computer has that name. The after-card check compares the whole line, so a changed
  field or saved list stops the tap before the SSH check and the write.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - Step 5 details the plan didn't settle
- `Computer.where()` now brackets an IPv6 address with a port (`user@[fd7a::1]:2222`), so the address shown can be typed
  back. Without brackets the port reads as part of the address, and "Already" could not be told from a change.
- Making the key holds its own lock, not the computer list's, which the main thread takes to list computers.
- The `buddy_settings` description now says computer addresses are the exception to "server addresses are never shown".
- The old test for a computer removal card expected "saved"; it now expects the address, as the plan's card says.
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - Steps 6 and 7 details the plan didn't settle
- `permissions.md` is now always written, since both switch positions have a paragraph (`Helper.ownScreens`).
- Texts that point to `buddy_settings` from code shared with F-Droid, which has no such tool, leave it out there or say
  "when you have it".
- Audit correction: the "a tool is off" and "background browser is off" answers already named where to switch it on and
  never said "only the user", so they are unchanged (the table says "reworded").
- By: Coder (claude-sonnet-5-5)

## 2026-12-16 - Code review round 1: card texts and checks that differ from the plan
- The swipe card names the control the stroke starts on ("Swipe from “Trust” in Buddy"), not just "Swipe in Buddy".
- The two "Ask before each command" switches add a line with the scope and which way the tap switches them.
- A tap, or a stroke short enough to be one, that was not cleared by an own-screen card is refused if the point under it
  asks by the time the finger comes down (`OwnScreens.mayLand`).
- The bracket form of an address is for IPv6 only.
- By: Coder (claude-sonnet-5-5), from review findings F2-F5

## 2026-12-16 - Code review round 2: how an IPv6 address is checked
- Options: count colons; `InetAddress.getByName`; `java.net.URI`.
- Choice: `java.net.URI`. It reads an IPv6 address strictly and never looks a name up, and `validHost` also runs on the
  main thread. The same check covers the Add a computer sheet and the web page. Zone ids (`%wlan0`) stay refused.
- By: Coder (claude-sonnet-5-5), from review finding F2

## 2026-12-21 — Buddy 2.9.1 sync review

Web settings inherited descriptions claiming guarded screens were off limits. The tap switch and app
permissions introduction now use `own_agents_tap_info` and `own_perms_modes_intro`, as on the phone.
The web demo also uses the fork’s tap description. No guards changed. `tools/web-permissions-test.cjs`
checks both resource bindings.

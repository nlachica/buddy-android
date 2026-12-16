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

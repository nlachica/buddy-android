---
type: brief
feature: 042-computer-bypass
created: 2026-12-16
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 042-computer-bypass

## Ask (verbatim, never edit)
I have bypass approvals on, how come it's still prompting so much / Yes (make Mac commands follow the chat's approval mode)

## Goal

`run_on_computer` shows an approval card for every command, even in a chat whose approvals are set to Bypass. Make
commands on the user's own computers follow the chat's approval mode like other phone actions: Bypass runs them
without a card; Ask, Routine allowed and Always ask keep the card as today (check what "Routine allowed" does for
similar actions and match it). Nicholas: "I have bypass approvals on, how come it's still prompting so much" → "Yes"
(to making Mac commands follow the chat's approval mode).

## Non-goals

- Adding a computer (`buddy_settings computer/<name>`) keeps its card in Bypass (deliberate, see AGENTS.md).
- No change to how other approval cards work; no change to SSH itself.

## Done-when

- In a Bypass chat, `run_on_computer` runs without a card and the chat notes it the way other bypassed actions are
  noted (look at how `confirm` reports "this chat is set to Bypass").
- In Ask / Routine allowed / Always ask chats it still cards; a deny still runs nothing.
- Notification-rule and team agents follow their own chat's mode, same as other actions (no new way around cards).
- Tool description, GUIDE and AGENTS.md text (the Bypass exceptions line) match the new behaviour.
- Unit tests for each mode; CI green.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

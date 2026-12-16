---
type: brief
feature: 041-no-blocked-screens
created: 2026-12-16
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 041-no-blocked-screens

## Ask (verbatim, never edit)
Just do fix then testfix by adding it. Also that fix seems kinda specific, I rather just grant buddy the ability to be able to do everything like that, INCLUDING adding computers. Nothing should be outright blocked or prevented. Things that are blocked should just come thru as approval card

## Goal
Agents in Buddy can do everything Nicholas can do in Buddy's own app, with an approval card instead of a hard block.
Today, with "Let agents tap Buddy's screens" on, taps on these Buddy screens answer BLOCKED: Add a connection, a
service's own screen (key, addresses, models), MCP servers, Notification rules, Scheduled, Skills, Background mode,
Backup, GitHub, sign-in, App permissions, a chat's Linux tools chip and Chat options (with its scheduled task), and
Settings > Other devices > Add a computer (found 2026-12-16: an agent couldn't add his Mac; the tap was refused and
the app snapped back to the chat). Every such BLOCKED path becomes an approval card for that one action (same card
machinery as other guarded taps), and the agent goes on after he approves. Also extend `buddy_settings` so it can ADD
a computer (name, address, user; returns the public key line to put in authorized_keys; private keys never shown), and
audit `buddy_settings` and the phone tools for any other setting or action that is refused outright rather than
carded, converting those to cards too.

## Non-goals
- Approval cards, the bubble and question cards themselves stay untouchable by agents: an agent tapping "Approve" on
  its own card would turn every card into a no-op. This is the one exception; the GUIDE says why.
- Agents still never type passwords, one-time codes or payment details (an agent rule, not a Buddy block).
- No change to how cards behave in trusted apps or Bypass chats beyond what already applies.

## Done when
- [ ] Every screen in the list above: an agent tap shows an approval card instead of BLOCKED; approve = the tap goes
      through, deny = nothing happens and the agent is told. Unit-tested.
- [ ] `buddy_settings` name `computer/<name>` with a value (address and user) adds a computer after one card and
      returns the key line; removing still works. Unit-tested and covered by SettingsCoverageTest.
- [ ] A written audit (research.md or decisions.md) lists every remaining hard refusal in agent-facing tools and what
      happened to each (carded, or kept with the reason).
- [ ] System prompt, tool descriptions and GUIDE no longer call these screens off limits; they say a card shows.
- [ ] CI green.
- [ ] Post-release check (orchestrator with Nicholas): add his Mac (N-MBP) as a computer through buddy_settings, put
      the key on the Mac, and `run_on_computer` works.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

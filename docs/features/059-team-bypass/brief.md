---
type: brief
feature: 059-team-bypass
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 059-team-bypass

## Ask (verbatim, never edit)
Ok make it so it doesn't do that then I don't want to have to approve every single little thing. also the macbook is open now go ahead

## Goal
Nicholas wants routine phone and Mac actions by working team members in a Bypass chat to receive the same Buddy approval behavior as the leader. Repeated prompts arose during Mac plugin setup. Check ChatHub.approvalsFor, Bypass.on, agentArg and actual team approval flows. Use the smallest safe native fix.
## Non-goals
No global Bypass. Never expand a worker's tools, access or permissions. Keep all existing protected approvals, including payment, secret, safety, pairing, always-ask and protected Buddy UI actions. Preserve read-only teams, subagents, notification rules, missing parent, other chats, and non-Bypass modes. No live device actions or publishing by stage agents.
## Done when
- [ ] Working members of a Bypass leader inherit routine Buddy approval skips for existing authorized actions including Mac and phone, with appropriate audit notes. Respect changes at action time.
- [ ] Negative tests cover exceptions and no privilege expansion, stale membership, non-working and unrelated sessions. Verify routing at actual approval sites. Document behavior in guide, run CI.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

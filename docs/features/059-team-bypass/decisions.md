# Decisions: 059-team-bypass
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Working members of a Bypass chat's team skip Buddy's cards like the leader
- Options: keep "members never" (020, 042); members follow the lead's Bypass; members follow the lead's whole mode.
- Choice: follow Bypass only, because the brief asks for it. This reverses 042's "members never inherit Bypass for any
  action". "Routine allowed" is still not inherited (not asked).
- By: Nicholas (brief), recorded by Planner (claude-fable-5-2)

## 2026-12-19 - One seam: `ChatHub.approvalsFor` delegates to a pure `Bypass.memberApprovals`
- Options: (a) `approvalsFor` returns the lead's "bypass" for a working member; (b) a lead check inside `askConfirm`
  only; (c) a member flag at every approval site.
- Choice: (a), because `askConfirm` and `Bypass.on` both read `approvalsFor`, each site's own opt-in (money, secrets,
  Buddy's own, remote) stays as it is, and the other readers only test strict/routine. The rule is in the fork's
  `Bypass.java` so the upstream file changes by one line and the rule is unit-testable on real `Session`/`Team` objects.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - What must hold at the moment of the card, all failing closed to a card
- Options: lead's mode only; plus `works`; plus live team checks.
- Choice: lead found, `works`, a member id, lead is top-level, lead's team now has that member, team is not look-only
  now (`works` goes stale until the member is next told), and no notification rule's run in the lead's chat (the
  leader itself gets cards then). The member's own `approvals` is never read. The lead's "strict" passes as before.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The audit note stays in the member's own chat
- Options: member's own chat (today's `noteBypassed`); the team's chat naming the member; both.
- Choice: member's own chat, pending Nicholas (plan Q1), because its steps and run-rule notes are already there, it
  needs no code, and a step in the team's chat ends the "Team round" fold (`ChatActivity.show`) and adds a line per
  command. Cost: the note goes when the member's chat is deleted.
- By: Planner (claude-fable-5-2)

## 2026-12-19 - The Bypass texts where the user chooses the mode say members follow
- Options: guide only; guide plus the sheet's info string and the settings card's effect line.
- Choice: all three, one sentence each, because Bypass now covers more and the place where it is turned on should
  say so. The member briefing's "comes to the user on a card first" becomes "may come", not mode-dependent.
- By: Planner (claude-fable-5-2)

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

## 2026-12-19 - A card Bypass skipped does not cover the page's dialog that follows (plan review F1)
- Options: (a) leave the browser as it is (a mode or team change within 500 ms of a skipped tap lets a "Pay?" dialog
  through); (b) the skipped card counts as not approved for the dialog (`approve` reports the skip, tap and Enter
  pass it on); (c) also a new parameter on `pendingDialog` so the full text is judged after Bypass ended.
- Choice: (b), because it keeps the payment card whatever changes in between, in about six lines, with no change
  while Bypass stays on. Not (c): five call sites for a risky word past character 300, which no non-Bypass chat
  catches either.
- By: Planner (claude-fable-5-2), on Plan Reviewer (gpt-6.3-astra) F1

## 2026-12-19 - The sheet's sentence goes in `chat_approvals_bypass_sum`, about Buddy's cards only (plan review F3)
- Options: `chat_approvals_bypass_info` (as first planned); `chat_approvals_bypass_sum` plus the settings card.
- Choice: `_sum` and the settings card, because `_info` has no reader and the sheet shows `_sum`. The sentence says
  "skip Buddy's cards", since the agents' own bypass mode follows the chat for look-only members too (053). This
  corrects the string named in the entry above; `_info` is left alone.
- By: Planner (claude-fable-5-2), on Plan Reviewer (gpt-6.3-astra) F3

## 2026-12-19 - Stage agents don't push; the PR's CI is the orchestrator's step (plan review F4)
- Options: Coder pushes; orchestrator pushes and opens the PR after its confirm.
- Choice: the orchestrator, because the brief and the Coder's role forbid a stage agent publishing, and `build.yml`
  runs on `pull_request`, not on a feature branch push.
- By: Planner (claude-fable-5-2), on Plan Reviewer (gpt-6.3-astra) F4

## 2026-12-19 - After a skipped opener the page's dialog is judged on its whole message (plan review round 2 F1)
- Options: (a) round 1's `approved = !skipped` at the call sites, dialog judged on the 300 shown characters once
  Bypass ended; (b) `pendingDialog` takes `skipped`: not approved, whole message for the risk words and for the
  phone-only routing, the mode read then decides a skip; (c) judge every dialog on its whole message.
- Choice: (b), because with (a) a "Pay" past character 300 got OK though nobody approved the opener or the dialog.
  Not (c): it changes non-Bypass chats. The three callers with no opener card keep a three-argument delegate. This
  replaces (b) of the round 1 entry above.
- By: Planner (claude-fable-5-2), on Plan Reviewer (gpt-6.3-astra) round 2 F1

## 2026-12-19 - orchestrator: plan loop (3 rounds REVISE, round 3 F1 and F2 both accepted, plan amended, go to code)
- Options: (a) take the plan as it is to code; (b) accept round 3's two findings as a short amendment and go to code;
  (c) another plan round.
- Choice: (b). Both findings are real and narrow, each closes a path where a payment or withdrawal dialog got OK with
  no one's approval, and the fix for each is a few lines on the design already reviewed. The design is otherwise
  settled after three rounds, so a fourth round costs more than it buys; the code reviewer checks the amendment.
  F1: phone-only routing reads `WebDevices.money(judged)` (whole text whenever Bypass is on or the opener was skipped).
  F2: the skipped flag survives in a per-tab set until that tab's dialog is answered, so a dialog that turns up during
  settle and is handled on a later call (`browser_read` etc.) is still judged as after a skipped opener.
- By: orchestrator (Team approvals, claude-opus-5-5)

## 2026-12-19 - "Per tab" is the tab's target id, and only an answered "Are you sure?" clears it
- Options: key the skipped set by `Browser.key(chat)` (one per chat) or by the tab's target id; clear it on any
  answered dialog (alerts and prompts too) or only on the risky-dialog path.
- Choice: the target id, as the amendment says "per tab"; `pendingDialog` also adds the current tab after a skipped
  opener, which covers a tab the tap itself opened. An alert or a prompt Buddy closes leaves the mark, so a "Pay?"
  that follows it is still judged on its whole text. A mark left behind only makes a later dialog stricter.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - Tests run on the phone with Java 17 and the stub android.jar
- Options: CI only; the local recipe earlier features used (`javac` + JUnit under `/usr/lib/jvm/java-17-openjdk`).
- Choice: run locally too; no Android SDK, so Gradle and the APK builds stay CI-only.
- By: Coder (claude-sonnet-5-5)

## 2026-12-19 - After a skipped opener, money or a secret asks without a risky word (code review round 1 F1)
- Options: add words to `RISKY_DIALOG` ("authorize", "withdraw", "share"); ask when either protection matches.
- Choice: ask when `WebDevices.money` or `Bypass.secretOrMoney` matches the whole message, only after a skipped opener,
  because a word list would miss the next phrasing and other chats keep upstream's behaviour.
- By: Coder (claude-sonnet-5-5), on Code Reviewer (gpt-6.3-astra) F1

## 2026-12-19 - Only a person's answer ends a tab's skipped sequence (code review round 2 F1)
- Options: clear the mark on any answered "Are you sure?" (the entry above and amendment 2); set it again when the
  dialog's own card was skipped, clear it only on a person's OK or Cancel.
- Choice: the second, because a skipped dialog card approved nothing either, so the page's next question ("Withdraw
  funds?") must still ask. An OK with no card leaves the mark. This replaces the clearing rule above.
- By: Coder (claude-sonnet-5-5), on Code Reviewer (gpt-6.3-astra) round 2 F1

## 2026-12-19 - orchestrator: code loop (3 rounds REVISE; round 3 F1 accepted, one more code loop)
- Options: (a) ship as is; (b) fix round 3 F1 in another code loop; (c) drop the per-tab mark design.
- Choice: (b). F1 is real (a skipped dialog's OK opens a child tab whose "Withdraw funds?" dialog then gets OK with no
  card) and narrow: when `Browser` follows a newly created target whose opener tab is marked, copy the mark to the
  child before assigning it to the chat; keep the opener's mark. Tests: the target event copies the mark, an unrelated
  tab stays unmarked, and the child's money/secret dialog keeps its card with Bypass on and after revocation. Rounds 1
  and 2 are fixed and CI passed on f0c77015, so nothing else is reopened.
- By: orchestrator (Team approvals, claude-opus-5-5)

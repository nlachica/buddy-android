# Plan: 059-team-bypass

Planner, claude-fable-5-2, 2026-12-19; revised after plan review rounds 1 and 2. Java paths are under `app/src/main/java/app/buddy/assistant/`, tests under
`app/src/test/java/app/buddy/assistant/`.

## Goal
In a chat set to Bypass, a working team member's routine Buddy approvals (phone and Mac: `run_on_computer`,
`phone_shell`, `confirm`, guarded taps and Enter, browser steps, location) are skipped and noted exactly as the
leader's are, decided at the moment of each action. Done when: working members of a Bypass leader skip those cards
with an audit note, a later change of the mode or the team applies to the next action, negative tests cover the kept
cards, no privilege expansion, stale membership, look-only members and unrelated sessions, the wiring at the real
approval sites is checked, the guide says so, and CI is green.

Non-goals: no global Bypass; no new tool, access or permission for a member; every card Bypass keeps today stays
(money, secrets, clipboard, always-ask buttons, Buddy's own screens, pairing, Safety settings, commands naming Buddy,
remote callers); look-only teams, old sub-agents, notification rules, a missing parent, other chats and the other
three modes behave as now ("Routine allowed" is still not inherited); no device actions or publishing by stage agents.

## Design
Root cause (research, confirmed in code): `ChatHub.approvalsFor` returns only `"strict"` or `""` for a chat with a
parent, so `Bypass.skips` in `BuddyService.askConfirm` is never true for a member.

One seam: `approvalsFor` returns the lead's `"bypass"` for a working member. Every skip already goes through
`askConfirm(summary, canAuto, bypass)` or `Bypass.on`, both built on `approvalsFor`, and each site's own opt-in
(`!Bypass.secretOrMoney(...)`, `!own && !remote`, `!money`) is untouched, so a member gets exactly the leader's skips
and exactly the leader's kept cards. The other readers of `approvalsFor` (`Guard.runRule`, `Tools.mode`,
`Tools.firstUse`, the Enter search test) only test `strict`/`routine` or return early for members: no change there.

The rule lives in the fork's `Bypass.java` as a pure function; the upstream file gets a one-line delegate:

```java
// Bypass.java
/** 059: what Buddy's cards go by for a chat under another (a team member's): ... */
static String memberApprovals(Sessions.Session s, Sessions.Session lead, boolean leadRuleRun) {
    if (lead == null || !s.works) return "";                    // missing parent; look-only member or old sub-agent
    if ("strict".equals(lead.approvals)) return "strict";       // as before, unchanged
    Team t = lead.team;                                          // volatile, replaced on the main thread: read once
    return MODE.equals(lead.approvals) && !leadRuleRun && lead.parent.isEmpty() && !s.member.isEmpty()
            && t != null && !Team.LOOK.equals(t.workspace) && t.byId(s.member) != null ? MODE : "";
}

// ChatHub.approvalsFor: the member branch becomes
if (s != null && !s.parent.isEmpty()) return Bypass.memberApprovals(s, byId(s.parent), Triggers.ruleRun(s.parent));
```

Why each condition (all fail closed to `""`, which is today's card):
- `s.works`: look-only members never skip (they are also denied before the Bypass test in `askConfirm`).
- `!s.member.isEmpty()`: only a team member, not an old sub-agent chat.
- `t != null && t.byId(s.member) != null`: still a member of the lead's team now (a removed member's chat is deleted,
  this covers the moment before that and a team turned off).
- `!LOOK.equals(t.workspace)`: `Session.works` is refreshed only when a member is next told (`Team.java:444`); a team
  changed to look-only stops the skips at once.
- `lead.parent.isEmpty()`: no nested inheritance.
- `!leadRuleRun`: while a notification rule's run is going in the lead's chat the leader itself gets cards
  (`Bypass.skips(..., ruleRun)`); the member gets no more than the leader.
- The member's own `approvals` value is never read.

Read at action time: `lead.approvals` (volatile) and `lead.team` are read inside each `approvalsFor` call, so a mode
or team change applies to the member's next card. Live `Team` objects are replaced through `setTeam` with copies,
never edited in place (checked: `Team.change`, `ChatActivity.teamChange`, `TeamUi.setup` all work on `copy()`), so
`byId` on a tool thread is safe without locking.

Audit note: unchanged code path. `BuddyService.noteBypassed(chat, summary)` already writes "✓ Approved by Bypass,
without asking: …" as a step into the calling chat, for a member its own chat (opened from its mark on the team
bar), where its steps and its run-rule notes (`Tools.noteInChat`) already are. See Questions for Nicholas Q1.

Browser dialog after a skipped card (review F1, both rounds). `BrowserTools` treats an approved tap or Enter as
covering the page's "Are you sure?" dialog 500 ms later, and a card Bypass skipped counts as approved there. While
Bypass is on that is harmless (`pendingDialog` judges the dialog on its own), but if the mode or the membership ends
inside that window, a "Pay $20?" dialog would get OK with no card, though nobody approved the tap either. Fix: a
skipped card approves nothing for the dialog, and such a dialog is judged on its whole message.

```java
// BrowserTools.approve(what, card, draft, send, money, boolean[] skipped): null still means go ahead
if (answer.startsWith("APPROVED")) { skipped[0] = BuddyService.BYPASSED.equals(answer); return null; }
// tap (first check and retry): pendingDialog(key, approved, money, skipped[0]);   Enter: pendingDialog(key, risky, money, skipped[0]);
// the three callers with no opener card keep: pendingDialog(key, approved, money) { return pendingDialog(key, approved, money, false); }

// pendingDialog(key, approved, money, skipped), its last part:
boolean bypass = Bypass.on(svc, McpServer.CALLER_CHAT.get());
String judged = skipped || bypass ? full : msg;                 // 059: nobody approved a skipped opener: the whole text
boolean ok = !dialogAsks(approved && !skipped, bypass, judged);
if (!ok) {
    String ask = svc.getString(R.string.browser_card_dialog, host(key), msg);
    String answer = WebDevices.money(skipped ? full : msg) ? WebDevices.askOnPhone(svc, ask)
            : svc.askConfirm(ask, false, !money && !moneySite(key) && !Bypass.secretOrMoney(full));
    ok = answer.startsWith("APPROVED");
}
Browser.answerDialog(key, ok);
```

`dialogAsks` stays as it is. After a skipped opener a risky dialog is always asked, whatever its length and whatever
the mode is by then: money words anywhere in it send it to the phone-only card (`askOnPhone` never skips), anything
else goes to `askConfirm`, which reads the mode at that moment (still Bypass and eligible: skipped and noted; Bypass
ended: a card), and a denial answers the page with Cancel. Openers a person approved, and taps that needed no card,
are judged exactly as today (`skipped` false). While Bypass stays on the only difference is that a money word past
character 300 now makes the card phone-only. This also closes the same window for a leader changing its own mode.

Texts that say members always card are corrected (guide, member briefing, the Bypass summary the sheet shows and the
settings card's effect line, two code comments). `BuddyService.BYPASSED` stays as is (it is compared with `equals`
in `Tools.java:768`).

Alternatives considered:
- Check the lead's mode inside `askConfirm` only: misses `Bypass.on` (browser dialog), two places to keep in step.
- Pass a "member" flag from every approval site: many edits in upstream files, easy to miss one.
- Give members the lead's whole mode (Routine too): beyond the brief.
- Note in the leader's chat: see Q1 (it breaks the Team round fold, `ChatActivity.show` sets `round = null` on a step).
- Browser dialog: `approved = !skipped` at the call sites only (round 1): after Bypass ended a risky word past
  character 300 got OK with no card; always judging the whole text: changes non-Bypass chats.

## Steps
1. **Tests first** (`TeamBypassTest.java`, new): the cases in the test plan. They fail to compile until step 2.
2. **The rule and its delegate.** `Bypass.java`: add `memberApprovals` as above; fix the comment at `:31` (it says
   `approvalsFor`/`on` leave out members). `ChatHub.java:2090-2101`: the member branch becomes the one-line delegate;
   Javadoc says a working member of a Bypass chat's team gets `"bypass"`, a look-only one and a sub-agent `""`.
   One commit with step 1.
3. **Browser dialog.** `BrowserTools.java`: `approve` gets the `skipped` out flag (`:470-477`); `pendingDialog` gets
   the `skipped` argument and the three lines in Design (`:509,536-543`), with the three-argument delegate for
   `:129,148,173`; the tap (`:249-267`, retry `:280`) and Enter (`:349-356`, the flag declared before the `if`) pass
   `skipped[0]`. Its tests in the same commit. No other Java logic changes.
4. **Texts.** One commit.
   - `Team.java:327-330` member briefing: "…comes to the user on a card first, in your name" becomes "…may come to
     the user on a card first, in your name: the chat's approvals setting decides". Not mode-dependent (the mode can
     change after the briefing).
   - `res/values/strings.xml` `chat_approvals_bypass_sum` (the text the sheet shows, `ChatActivity.java:2278`;
     `chat_approvals_bypass_info` has no reader and is left alone): after "…noted in the chat." add "This chat's
     working team members skip Buddy's cards the same way, each step noted in that member's chat; members that only
     look things up are still refused what sends or changes things." About Buddy's cards only: the sentence on Claude
     Code and Codex ("this chat's and its team's runs") stays as it is. English only, like the fork's strings.
   - `SettingsTool.java` `effect("bypass")` (`:1351-1358`): the same sentence before "In a run that has…", keeping
     the start "no approval cards" and the words `ChatApprovalsSettingTest` checks (Claude Code, Codex, Linux
     tools, the rules switch's name, next run).
   - `docs/GUIDE.md` (one file; `linux/GUIDE.md` is a symlink to it): the team **Approvals** bullet (`:233`), the
     sub-agents bullet (`:246`) and the **Bypass** bullet (`:329`, keep it one line and keep the words the test
     checks): in a chat set to Bypass a working member's steps go ahead without a card like the leader's, each noted
     in that member's own chat; what Bypass still asks comes up as the leader's card; members that only look things
     up are refused as before; a change of the chat's mode or of the team applies from the member's next step. The
     Bypass bullet uses the words "working team members" and "Buddy's cards" (the test looks for them).
5. **Decision record.** New `docs/decisions/2026-12-19-team-members-follow-bypass.md` (the rule in five lines, pointing
   here), and in `docs/decisions/2026-12-19-bypass-agent-permissions.md` change "and stay unchanged" to point at it.
   Coder appends any deviation to this feature's `decisions.md`.
6. **CI.** The Coder commits locally and never pushes; it runs
   `./gradlew --no-daemon testGithubDebugUnitTest --tests '*BypassTest*' --tests '*ChatApprovalsSettingTest*'` if an
   Android SDK is present (research: probably not) and says in its notes which tests did not run. The orchestrator,
   after its confirm step, pushes the branch and opens the PR: `build.yml` runs on `pull_request` (a branch push
   alone starts nothing) with `testGithubDebugUnitTest` and the release builds. The Verifier records the checks.

## Test plan
`TeamBypassTest` builds real `Sessions.Session` and `Team` objects (`new Sessions.Session(id, "claude")`,
`new Team().add(...)`; both are plain Java, as `AgentSwitchModelsTest` does).

| Done-when item | Proof |
|---|---|
| Working member of a Bypass leader skips routine cards (Mac and phone) | `memberApprovals(member, lead, false)` is `"bypass"` and `Bypass.skips(true, that, false)` is true; through `Tools.computerRun` with the card stood in (as `ComputerBypassTest`): `git status` runs with 0 cards |
| Respect changes at action time | same objects, lead's mode flipped bypass → `""` → routine → strict → bypass gives `"bypass"`, `""`, `""`, `"strict"`, `"bypass"`; team replaced by one without the member, by `null`, by a look-only one: `""` each time, then back |
| Always-ask buttons keep their card | `Bypass.skips(false, <a working member's "bypass">, false)` is false; source checks that the user's list reaches that opt-in on both paths: in `Tools.guard` the `money` flag contains `\|\| userAsks` and goes to `guardAction`, which passes `!money && !Bypass.secretOrMoney(summary)` to `ask`, which hands `bypass` to `svc.askConfirm(summary, canAuto, bypass)`; in `BrowserTools` the tap has `boolean money = userAsks \|\|` and `approve` passes `!money && !Bypass.secretOrMoney(summary)` to `askConfirm` |
| A skipped `confirm` approves nothing later | source check in `Tools` `case "confirm"`: `Guard.approved(` only under `answer.startsWith("APPROVED") && !BuddyService.BYPASSED.equals(answer)` |
| Skipped opener, then the mode changes (F1) | with `pad` = 301 neutral characters, `a = pad + " Pay $20?"`, `b = "Send " + a`: `BrowserTools.dialogAsks(false, false, a)` true and on `ChatHub.clip(a, 300)` false (why the whole text is judged); `WebDevices.money(b)` true and on `ChatHub.clip(b, 300)` false (why the routing reads it too); `dialogAsks(false, false, "Pay $20?")` and `(false, true, "Pay $20?")` true; `(true, false, "Pay $20?")` false (a person's approval outside Bypass still covers it). Source checks: `approve` sets `skipped[0] = BuddyService.BYPASSED.equals(answer)`; the tap's two calls and Enter's pass `skipped[0]` to `pendingDialog`, the three-argument form passes `false`; `pendingDialog` has `skipped \|\| bypass ? full : msg`, `dialogAsks(approved && !skipped, bypass, judged)` and `WebDevices.money(skipped ? full : msg)`; denial prevents OK: after the card `ok = answer.startsWith("APPROVED")` and the one `Browser.answerDialog(key, ok)` follows it |
| Exceptions keep their card | via the stand-in with a Bypass lead's member: `cat ~/.ssh/id_ed25519`, `gh auth token`, `cat .env`, `echo payment` each show 1 card; source checks that the kept sites still don't opt in: `PhoneTools.clipboardRead` and `Tools.openUrlChecked` and `Team.change` call the two-argument `askConfirm`, `askOwn` and money in `Tools.ask` go to `WebDevices.askOnPhone`, `phoneShell` passes `!own && !remote && !Bypass.secretOrMoney(cmd)` |
| No privilege expansion | `Tools.helperRefused(name, true)` is true for `buddy_settings`, `update_buddy`, `install_apk`, `wait_for_install`, `team`, `team_change`, `team_start`, `schedule_message`, `add_notification_rule`, `cancel_scheduled`, `take_photo`, `share`, `notify`, `point_out`, `reply_notification`; source checks on the body of `Tools.call0` (from its signature to the `"team".equals(name)` dispatch): the `Helpers.works` branch tests `helperRefused(name, true)` and refuses `ask`; the `Helpers.is` branch tests `helperRefused(name, false)` and denies `confirm`; `Tools.helperRefused("run_on_computer", false)` and `("phone_shell", false)` are true (a look-only member runs no Mac or phone command) |
| Location (F2) | source checks in `PhoneTools.location`: the card is `svc.askConfirm(svc.getString(R.string.tools_card_location), false, true)`; next comes `if (!answer.startsWith("APPROVED")) return`; the Android permission gate (`checkSelfPermission` for `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`, else `PhoneToolActivity.LOCATION_PERMISSION`) comes after that and before `getSystemService(Context.LOCATION_SERVICE)` |
| Stale membership | member id not in `lead.team`; `lead.team == null`; `works` still true with the team now look-only: all `""` |
| Non-working | `works == false` under a Bypass lead: `""` (and `"strict"` lead with `works == false`: `""`, as before) |
| Unrelated sessions | `lead == null` (missing parent); member of a lead in `""` whose own `approvals` is `"bypass"`: `""`; old sub-agent (`member` empty) under a Bypass lead: `""`; a lead that itself has a parent: `""`; lead in a rule's run: `""` |
| Other modes preserved | lead `"strict"` and `works`: `"strict"`; lead `"routine"`: `""` |
| Routing at the actual approval sites | source checks: `ChatHub.approvalsFor` contains `Bypass.memberApprovals(s, byId(s.parent), Triggers.ruleRun(s.parent))`; in `BuddyService.askConfirm` (three-argument) `Helpers.lookOnly(this, chat)` comes before `Bypass.skips(bypass, ChatHub.get(this).approvalsFor(chat), Triggers.ruleRun(chat))`, then `noteBypassed(chat, summary)`, all before `card(`; `Bypass.on` still reads `approvalsFor` |
| Guide and shown texts | the string `chat_approvals_bypass_sum`, the settings card for `bypass` (as `ChatApprovalsSettingTest.everyDescriptionOfBypassSaysWhatTheAgentsDo` gets it) and the guide's Bypass bullet each contain "working team members" and "Buddy's cards"; the guide's team Approvals bullet mentions Bypass; existing `ChatApprovalsSettingTest` still passes |
| CI | the PR's checks, all green |

Pending for `verify.md` (needs the released app and Nicholas, so `VERDICT: PARTIAL` until done). Set up first, or
the phone half proves nothing (`phone_shell` only reaches the card when the ask switch is in effect and no earlier
confirm covers the command, `Tools.java:907-915,943-948`): Settings → Background mode set up with Phone commands on,
Linux tools on in the chat, the chat's "ask before phone commands" in effect (the chat's option on Ask, or unset
with the Settings switch on), and a command the member did not `confirm` first. Then, in a Bypass chat with a
working team: a member runs one harmless command on the MacBook (`git status`) and one `phone_shell` command (`date`)
with no card, each with a "✓ Approved by Bypass" step in that member's chat; a command naming a key file still shows
the leader's card; with the chat set to Ask the member runs the same two commands again and each shows the leader's
card. No run-time fallback is needed beyond the rule
itself: any condition that doesn't hold gives `""`, which is today's card.

## Risks
- A member reads web pages and other outside text; with Bypass inherited its commands and taps go without a card, as
  the leader's already do. The kept cards (money, secrets, Buddy itself) are the same backstop. This is the ask.
- The audit note lives in the member's chat, which is deleted when the team is turned off or the leader removes a
  helper member (Q1).
- `approvalsFor` and `BrowserTools` are upstream files: one line in the first, about ten in the second (two
  parameters, a delegate, three uses); the rule itself is in `Bypass.java`.
- Source-reading wiring tests break on a harmless refactor of those lines; they are the only way to pin the sites
  without an Android runtime, as 042 and 053 did.

## Open questions
None.

## Questions for Nicholas
1. Where should the "✓ Approved by Bypass" note for a member's skipped card show?
   - **In that member's own chat (recommended, planned):** it sits with the member's other steps, the team's chat
     stays quiet, and no code changes. It goes away with the member's chat when the team is turned off.
   - In the team's chat, naming the member: visible without opening the member and kept after the team ends, but one
     line per command lands in the chat you read and it breaks the folded "Team round" cards.
   - Both.

## Amendment (orchestrator, after plan round 3) - implement these; they override the lines above where they differ
1. **Routing reads the judged text (round 3 F1).** In `pendingDialog`, `WebDevices.money(judged)` replaces
   `WebDevices.money(skipped ? full : msg)`, with `judged = skipped || bypass ? full : msg`. So while Bypass is on,
   a dialog with no opener (e.g. after `browser_open`) whose money word ("Withdraw") is past character 300 still goes
   to the phone-only card and never skips. Non-Bypass chats with a non-skipped opener are unchanged (`msg`).
2. **The skip outlives the 500 ms check, per tab (round 3 F2).** `BrowserTools` keeps a small synchronized set of tab
   keys whose last opener's card Bypass skipped. A skipped tap/Enter adds its tab's key; any later tap or Enter on that
   tab that is not skipped removes it first; when a dialog on that tab is answered (OK or Cancel) the key is removed.
   The three-argument `pendingDialog` (callers with no opener: `:129,148,173`) passes `skipped = set.contains(key)`
   instead of `false`. Other tabs and ordinary Ask flows are unchanged. Closing a tab drops its key.
3. **Tests.** (a) No opener, Bypass on: `"Send " + pad301 + " Withdraw funds?"`: `WebDevices.money` on the whole text
   true and on `ChatHub.clip(…, 300)` false, plus a source check that `pendingDialog` uses `WebDevices.money(judged)`.
   (b) Source/unit checks for the per-tab set: a skipped opener adds the key, the three-argument form reads it, answering
   the dialog removes it, a later non-skipped tap removes it, another tab's key is unaffected; a denial sends Cancel.

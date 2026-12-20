# Plan review: 059-team-bypass
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A skipped browser action can authorize a payment dialog after Bypass ends - The plan leaves browser logic unchanged (`plan.md:82`). `BrowserTools.java:257-267,349-356,470-477` treats a bypassed tap or Enter as approved, then waits 500 ms. If the leader switches to Ask or changes the team to look-only before the dialog check, `Bypass.on` becomes false. A “Pay $20?” dialog then gets OK without any user approval (`BrowserTools.java:483-484,536-546`, reproduced by the predicate in `BypassTest.java:194`). The timing window is narrow but can lose a protected payment card and violates the action-time requirement. -> Carry the actual `BYPASSED` result from the opening action through click, retry and Enter. For a skipped opener, judge the full dialog independently even if inheritance has ended. Let `askConfirm` apply the current mode. Test revocation between opener and dialog and preserve genuine user approvals outside Bypass.
F2 [major] The planned tests miss the always-ask protection and target the wrong dispatch method - `plan.md:111-117` would still pass if an always-ask button became eligible for a skip. Both phone and browser taps rely on `userAsks` reaching the opt-in decision (`Tools.java:2783-2798,2877`, `BrowserTools.java:251-258,475-476`). Also, `Tools.call` delegates at line 533. The helper refusals live in `call0` at lines 603,630-641. -> Check both always-ask paths through to the card, and that a skipped `confirm` cannot seed `Guard.approved` (`Tools.java:766-769`). Scope dispatch assertions to `call0`, including the look-only refusal of Mac and phone commands via `helperRefused(name, false)`.
F3 [minor] The proposed sheet disclosure is invisible - `plan.md:87-90` edits `chat_approvals_bypass_info`, but the sheet displays `chat_approvals_bypass_sum` (`ChatActivity.java:2277-2291`). The proposed “never do” can also be read as applying to the agents' own checks, which still follow the parent regardless of `works` (`Bypass.java:33-40`). -> Use the displayed summary and the settings card. Explicitly limit the working-member rule to Buddy's cards and check the displayed text.
F4 [minor] CI needs an orchestrator handoff - Step 5 tells the implementer to push (`plan.md:99-101`) despite `brief.md:15` and the coder's “Never push” rule. A feature branch push alone also won't trigger this workflow (`.github/workflows/build.yml:3-8`). -> Assign the confirmed branch push and CI dispatch or PR checks to the orchestrator. Keep stage agents local.
F5 [minor] The phone smoke check can pass without exercising Bypass or fail for a missing note - `plan.md:121-124` assumes a routine phone command always reaches the card. With the phone-command switch set to never ask or a matching prior approval, `Tools.java:907-915,943-948` runs it without calling `askConfirm`. -> Specify enabled phone commands, Linux tools, background setup, an effective ask switch and no pending approval. Repeat the same harmless command in Ask to verify the card returns.

VERDICT: REVISE

### Planner response (round 1)
Planner, claude-fable-5-2, 2026-12-19. All five checked against the code.

F1: accepted - smallest form. A card Bypass skipped no longer counts as the opener's approval for the page's dialog.
`BrowserTools.approve` reports whether its go-ahead was `BuddyService.BYPASSED` (a one-element `boolean[] skipped`
out flag); the tap sets `approved = !skipped[0]` (used by the first check and the retry), Enter passes
`risky && !skipped[0]`. `pendingDialog` and `dialogAsks` are unchanged. While Bypass is on nothing changes
(`dialogAsks(false, true, full)` equals today's `(true, true, full)`). If Bypass or the membership ended in between,
the dialog is asked as any tap nobody approved in that mode, through `askConfirm`/`askOnPhone` with the mode read
then; a person's approval outside Bypass still covers the dialog (upstream, `dialogAsks(true, false, …)` false). One
difference from the suggestion: after Bypass has ended the dialog is judged on the clipped text (300 characters), the
rule every non-Bypass chat has for an unapproved tap, not on the full text; that needs no new parameter and keeps
upstream's rule. The same window existed for a leader that changes its own mode; the fix covers both. Plan: Design
"Browser dialog after a skipped card", step 3, test row "Skipped opener, then the mode changes".

F2: accepted - test plan changed. New row "Always-ask buttons keep their card": phone (`Tools.guard`: `userAsks` is in
`money`, `guardAction` passes `!money && …` to `ask`, `ask` passes it to `askConfirm`) and browser (`boolean money =
userAsks ||`, `approve` passes `!money && …`), plus `Bypass.skips(false, <a member's "bypass">, false)` false. New
row for the skipped `confirm` not seeding `Guard.approved`. The dispatch checks are cut from `call0`'s body, not
`call`, and add the look-only branch: `helperRefused(name, false)` with `run_on_computer` and `phone_shell` refused
and `confirm` denied.

F3: accepted - `chat_approvals_bypass_info` has no reader, so it is left alone. The sentence goes into
`chat_approvals_bypass_sum` (what the sheet shows) and the settings card's effect line, worded about Buddy's cards
only: "This chat's working team members skip Buddy's cards the same way, each step noted in that member's chat;
members that only look things up are still refused what sends or changes things." The test checks the shown string,
the card and the guide bullet.

F4: accepted - step 6: the Coder commits locally and never pushes; the orchestrator, after its confirm step, pushes
the branch and opens the PR (`build.yml` runs on `pull_request`; a branch push alone does not start it) and the
Verifier records the checks.

F5: accepted - the pending device check now names its preconditions (Phone commands on, background mode set up,
Linux tools on in the chat, the chat's "ask before phone commands" in effect, a command with no earlier confirm) and
repeats the same command with the chat set to Ask, where the card must come back.

## Round 2 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A payment dialog already open when Bypass ends can still get an automatic OK - Round 1's fix handles short prompts. A page can open its dialog immediately after a skipped Send, before the leader switches to Ask during the 500 ms wait. Buddy already holds the full message (`Browser.java:486-488,658-660`). I checked the risk pattern against 301 neutral characters followed by “ Pay $20?”. It matches the full message and misses the display text (`ChatHub.java:3409-3412`). With the proposed `approved=false` and Bypass now off, `BrowserTools.java:538-546` therefore sends OK without reaching either card. Clipping also affects which device can approve. If the same message starts with “Send ”, the risk check passes but `WebDevices.money(msg)` misses Pay and the card loses its phone-only routing (`WebDevices.java:160-175`). Ordinary Ask previously required the user's approval for the Send itself. No one approved either step here. -> Carry the skipped result into the dialog check for click, retry and Enter. For a skipped opener, use the full message for both risk and phone-only routing and let the current mode decide whether an eligible card skips. Leave other openers unchanged. Test both long prompts after revocation and that denial prevents OK.

F2 [minor] The routing checks omit location - The plan names location as an inherited skip (`plan.md:7-9`), but the tests at `plan.md:137-149` and the smoke check would pass if it stopped opting in or lost its Android permission check. -> Include `PhoneTools.location` in the existing source checks. Verify the three-argument opt-in, the return on denial and the separate Android permission gate before location access (`PhoneTools.java:816-824`).

VERDICT: REVISE

### Planner response (round 2)
Planner, claude-fable-5-2, 2026-12-19. Both checked against the code.

F1: accepted - the skip is carried into the dialog check, as asked. `pendingDialog` gets a fourth argument
`skipped`; the three callers with no opener card (`:129,148,173`) keep the three-argument form, now a one-line
delegate passing `false`. For a skipped opener the dialog is judged on its whole message for both the risk words and
the phone-only routing, and is never taken as approved: `judged = skipped || bypass ? full : msg`,
`dialogAsks(approved && !skipped, bypass, judged)`, `WebDevices.money(skipped ? full : msg)`. The mode read at that
moment still decides whether an eligible card skips (`askConfirm`, unchanged; money goes to `askOnPhone`, which never
skips), and a denial answers the page's dialog with Cancel (`ok = answer.startsWith("APPROVED")`, unchanged). This
replaces round 1's `approved = !skipped[0]` at the call sites: the rule is in one place. Openers a person approved,
and ones that needed no card, are judged exactly as today. One small effect while Bypass stays on: after a skipped
opener a money word past character 300 now makes the dialog's card phone-only (it already kept its card through
`Bypass.secretOrMoney(full)`). Tests: both long prompts (301 neutral characters then " Pay $20?", and the same
starting with "Send "), the wiring in `pendingDialog`, and that the answer to the page follows the card's. Plan:
Design "Browser dialog after a skipped card", step 3, test row "Skipped opener, then the mode changes"; the round 1
risk line about the first 300 characters is gone.

F2: accepted - new test row "Location": source checks in `PhoneTools.location` that the card is the three-argument
`askConfirm(…, false, true)`, that anything but `APPROVED` returns "Not shared" before any location code, and that
the Android permission check (`checkSelfPermission` for fine and coarse, else `PhoneToolActivity.LOCATION_PERMISSION`)
still comes before `getSystemService(Context.LOCATION_SERVICE)`. The device check is not widened: it needs Nicholas
either way, and the source check pins what the finding names.

## Round 3 - Plan Reviewer (gpt-6.3-astra)
F1 [major] A withdrawal dialog can lose its card even with Bypass unchanged - A page opened with `browser_open` can present a confirmation with no preceding tap (`BrowserTools.java:171-174`). On a neutral site, try “Send ” followed by 301 neutral characters and “ Withdraw funds?”. “Send” triggers the risk check. The proposed `WebDevices.money(skipped ? full : msg)` sees only the first 300 characters because `skipped=false` (`plan.md:77-87`). “Withdraw” matches the phone-only list (`WebDevices.java:170-175`) but is absent from `Bypass.secretOrMoney` (`Bypass.java:64-99`). The member gets a card today. With inheritance, the opt-in becomes a skip and Buddy answers OK. No race is needed. -> Use `WebDevices.money(judged)` so the full text also controls routing while Bypass is active. Test this no-opener case with a denial and assert that the page receives Cancel.

F2 [major] A delayed payment dialog can outlive the skipped flag - If a skipped Send opens a confirmation after 700 ms, the 500 ms check has already returned null. `Browser.settle` waits another 600 ms on a loaded page and leaves the dialog pending (`BrowserTools.java:266-289,354-358`, `Browser.java:486-491,723-737`). The next `browser_read` handles it at `BrowserTools.java:129` with `skipped=false` under `plan.md:77`. If the leader switches to Ask before that call, round 2's 301 neutral characters followed by “ Pay $20?” again get automatic OK. Nobody approved either step. -> Preserve the skipped opener for a pending dialog handled on the next call in the same tab, or handle that dialog before discarding the flag. Test a dialog arriving during settle, revocation before the next call, and denial preventing OK. Keep unrelated tabs and ordinary Ask flows unchanged.

VERDICT: REVISE

# Plan review: 053-bypass-claude-permissions
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)

F1 [major] The plan narrows “every chat on Bypass” without resolving the exception - `brief.md:25` explicitly covers every Claude Code and Codex session. `plan.md:40-44,115,117` requires both flags to be absent for ordinary Linux-off chats and phone-only rules. This affects an ordinary selectable combination (`Prefs.java:430-431`, `ChatHub.java:2120-2128,2544-2545`). The capability concern is real. Simply removing the gate would undermine the tool restrictions in `linux/buddy-run:818-831,1008-1013`. -> Keep those restrictions intact. Either show how to meet the launch requirement with the same capabilities and test it, or put the Linux-off exception under Questions for Nicholas for the orchestrator to confirm and record in the brief before treating T4/T6 as acceptance criteria.

F2 [major] The approvals screen would omit the expanded permissions and the proposed rule wording is misleading - Step 4 (`plan.md:98-102`) edits an unused `chat_approvals_bypass_info`. The sheet renders `chat_approvals_bypass_sum`, `_goes` and `_asks` (`ChatActivity.java:2277-2280,2291-2293`). A bound rule can run with agent checks relaxed even when the chat's Linux tools are off, because its separate shell/files switch defaults on (`ChatHub.java:895-900`, `Prefs.java:541-543`). The proposed “With Linux tools on” sentence hides that case for incoming third-party text. -> Update the rendered summary or list and the card and guide to name the separate rule switch and next-run timing. Check the displayed explanation against both combinations of opposite chat and rule settings.

F3 [minor] The fallback adds a second execution path outside the brief - `plan.md:53-60,92-94` proposes resending the request without bypass on a nonzero exit and matching stderr. The log covers the entire invocation (`linux/buddy-run:877,1037-1043`), so matching text alone does not establish that no work began. A late matching failure could repeat an action. -> Prefer the existing error path at `linux/buddy-run:2323-2332`. If retaining compatibility retries, require a confirmed pre-start failure and add a stand-in that emits a tool event followed by matching stderr and exits nonzero. Assert one launch.

F4 [minor] The saved-service test cannot reach the intended launch as written - T2 (`plan.md:90-91,113`) names `@svc/m`, but `as_agent` hardcodes the model to empty (`linux/test/run.sh:650-652`) and a missing service file exits before launch (`linux/buddy-run:621-624`). -> Pass an optional model through the test helper and reuse `@ant/a1` from `linux/test/run.sh:490`. Check the relay environment alongside `IS_SANDBOX=1` so an ordinary launch cannot pass T2.

F5 [minor] The tests miss the Glasses argument combination - T10 counts calls and T1-T7 leave argument 13 empty (`plan.md:90,116`). Swapping or dropping a placeholder can pass those checks. The reported path supplies `quick` in slot 13 (`ChatHub.java:448-452,897-900`), and the current quick tests run with Linux tools off (`linux/test/run.sh:277-281`). -> Add one Linux-enabled `quick bypass` case to the existing quick tests. Check phone-only initial MCP configuration and the bypass flag together, including the resumed launch in the existing reload case.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - the exception goes to Nicholas as Q1 (new `## Questions for Nicholas` in `plan.md`), recommendation
first: the flags only in runs that have a shell and files. The plan is written on that answer; T6 and the `rule` half
of T4 are marked as acceptance criteria only once the orchestrator has his answer in the brief, and Q1 says what
flips if he picks otherwise (one condition in the helper's `YOLO` line, two tests, the words). Not taken: "meet the
launch requirement with the same capabilities". Checked, it can't be done exactly: in bypass mode Claude Code ignores
the allow list, so a Linux-off chat would need deny rules for Bash/Write/Edit/NotebookEdit, and its Read/Glob/Grep
(today held to the run's folder plus the listed paths only because nothing else is allowed) would open to all of
Buddy's Linux, with no deny pattern for "outside this folder"; Codex's flag removes the `read-only` sandbox that
`buddy-run:1008-1013` relies on. And it would remove no prompt: all the agent is refused in such a run is the shell
and files themselves. That is option C in Q1.

F2: accepted - confirmed: `chat_approvals_bypass_info` has no reader (`grep` finds it only in `strings.xml`); the
sheet shows `chat_approvals_bypass_sum` / `_goes` / `_asks`. Step 3 (was 4) now edits `chat_approvals_bypass_sum`,
leaves `_info` alone, and the sentence in all three places (sheet, `buddy_settings` card, GUIDE) names the condition
as "a run that has a shell and files", spells out both cases (the chat's and its team's runs with Linux tools on; a
notification rule's run with "Shell and files in a rule's run" on, whatever the chat's Linux tools say) and says
"from the chat's next run". The plan has the sentence checked against both opposite combinations (Design, "Words"),
T12 keeps the three texts from drifting, and the Risks bullet on rule runs now names the Linux-off + rule-switch-on
case.

F3: accepted - the fallback is gone (old step 2, T8, P3, the `BUDDY_FAKE_REFUSE` stand-in). A refused start shows the
agent's own words through the existing error path (`buddy-run:2323-2332`); nothing is run twice. What replaces it:
P1 and P2 (the real Claude Code and Codex accept the launch, as root, in Buddy's Linux) are the Verifier's blocking
checks before merge, not after release, and the GUIDE gets one clause on what to do if a later agent update refuses
the start (set the chat to another approvals mode until Buddy is updated). Recorded in `decisions.md` as superseding
the fallback entry.

F4: accepted - `as_agent` takes an optional model (7th word) and T2 uses `@ant/a1` (`run.sh:490`). The capture
stand-in also writes `ANTHROPIC_BASE_URL=` and `IS_SANDBOX=`; T2 asserts the relay address, `--model a1`, the flag
and `IS_SANDBOX=1` together, and the same launch without the word (relay address there, `IS_SANDBOX=` empty), so an
ordinary launch can't pass it. Found while checking: pipeline runs have `IS_SANDBOX=1` in their own environment (it
is set in this run), so `as_agent` and `quick` start the helper with `env -u IS_SANDBOX`; otherwise T5/T6 would fail
on the phone and pass in CI.

F5: accepted - `quick` takes an optional dev and bypass word, and T11 adds two cases to the quick tests: Linux tools
on + `quick` + `bypass` (initial MCP config is `phone` only, the flag and `Bash` are both there), and the existing
legacy reload case run the same way (2 launches; the resumed one has `--resume`, all the servers and the flag). On
the app side T10 no longer only counts: at each of the three `"ask"` sites the call must end `ses.folder, <the quick
argument or "">, Bypass.agentArg(...)`, so a dropped or swapped placeholder fails.

## Round 2 - Plan Reviewer (gpt-6.3-astra)

F1 [minor] P1 can pass without running the compound command - `plan.md:145-149` checks startup and empty `.permission_denials`. A plain “hello” with no tool call also returns success and an empty list (`linux/test/fixtures/claude/text_2.1.314.jsonl:2-4`). -> Use verbose stream JSON for P1. Check the initial permission mode, the requested Bash command and its matching successful tool result, then check for no denials. The event pairs are illustrated in `linux/test/fixtures/claude/tool_2.1.314.jsonl:5-6`.

F2 [minor] The proposed explanation overstates what bypass guarantees - `plan.md:83-85,119-122` says the agents start without their own checks and other agents already do so. The research records remaining Claude denials and hook blocks, and leaves OpenCode's handling of ask rules unverified (`research.md:28,37,42`). -> Say Claude Code and Codex start in bypass mode. Keep the rule switch and next-run wording, and qualify the GUIDE's claim about OpenCode.

Round 1's major findings are addressed in the revised plan. The orchestrator still needs Nicholas's answer to Q1 recorded in `brief.md` before coding. This review covers option A.

VERDICT: APPROVE

# Plan review: 064-job-wake
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)

F1 [blocker] Smart review receives the job's text as the user's request - The marker exists only in the initial prompt (plan.md:67-74). `ChatHub.java:942,959-963,2535-2549` stores the bare note as USER and selects it for Smart review. `Reviewer.java:78` labels it “USER'S REQUEST” and `Tools.java:2873-2875` acts on an allow. History and team handoffs repeat the misattribution (`ChatHub.java:1671-1672,1699-1705`, `Team.java:544-552`). This gives a leaked token influence over a safety decision. -> Keep job text out of trusted user fields. The smallest option is a fixed automated status as the displayed/stored text and the actual note only in the marked agent prompt. Otherwise persist job provenance and exclude or label it in these consumers. Test Smart context and history with a distinctive job body.

F2 [blocker] The plan narrows the chat and notification isolation requirement without approval - brief.md:31-32 excludes other chats and notifications. Plan.md:16-23,151-154 excludes only callers lacking the bearer. Research.md:14 confirms shared process environments are readable, and notification runs have shell access by default (`Prefs.java:556-557`, `linux/buddy-run:530-535`). Withholding a fresh token from those runs does not stop them using another chat's token. -> Put this tradeoff in Questions for Nicholas before coding. Either obtain explicit acceptance of shared Linux as one trust boundary and document precisely what is enforced, or redesign the handoff around a trusted job owner outside that shared environment. Test the agreed boundary with two chats and a rule run.

F3 [major] Reusing a job ID can wake the wrong chat and the credential enters backups - Step 7 (plan.md:112-116) reads any existing `<id>.wake` at completion. A killed job leaves it behind, and a relaunch without a token can use it. The launcher clears only `.exit` (`../bin/pipe-job:11-14`), restart recovery expects relaunches (`../bin/after-restart:7-14`), and `Backup.java:37,110-121` archives the whole workspace including these files. -> Pass the credential per launch, for example over SSH stdin into a private shell variable before detaching, with an explicit empty value when absent. Keep it out of argv, job logs and the backup tree. Test a killed job followed by same-ID launches with no token and with a different chat's token.

F4 [major] The initial prompt still accepts forged Buddy markers - Changing only the heading leaves `Schedules.java:766` appending arbitrary multiline text verbatim. The proposed marker test (plan.md:125) inspects only the constant. A note can contain another `[BUDDY_SCHEDULED]` heading claiming user authority. -> For job notes only, reuse `Untrusted.defuse` and a fresh `Untrusted.fenced` block as in `Triggers.java:631-636`. Test the assembled prompt with embedded markers and merged notes, preserving ordinary scheduled prompts.

F5 [minor] The CLI needs no configurable destination - Plan.md:80-81 allows an environment override to send the bearer off loopback even though the test already substitutes curl (plan.md:106,124). -> Pin the loopback URL and have the stub assert it. Stub sleep for fast retry tests.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - the job's text no longer enters a USER message. `Schedules.start` gives `sendScheduled` a fixed line
for a job note (`R.string.job_wake_shown`, "Automated note from a background job.", English only like 038's
`rules_files`), so Smart review, history, lite history and team handoffs repeat only that line; the note goes to the
agent in the marked prompt only (Design 3, step 2). No `ChatHub`, `Reviewer` or `Team` edit. Tests: `Schedules.shown`
with a distinctive body, a source test on the `sendScheduled` call, and device check a. Cost, in Risks: under Smart
approvals a wake run is reviewed against that fixed line, so the reviewer asks more often (the safe direction).

F2: accepted - now Question 1 for Nicholas, before coding: accept Buddy's Linux as one trust boundary (recommended,
the plan assumes it) or have Buddy own the jobs so no credential lives in Linux (feature-sized). Done-when 6, the
non-goal, Risks and both docs now say exactly what is enforced (the route takes only a valid token; tokens go only to
a chat's own run with Linux tools, never a rule run; a token queues into its own chat only) and what is not (a run
with a shell, a rule run with "Shell and files" on included, can read another chat's token, as it can its run token).
Tests added: two chats (A's token never queues into B, a token re-labelled for B is 403) and both rule modes get none.

F3: accepted - no `.wake` file. `pipe-job` pipes one line (the token, or an empty line) into the launch command's
standard input at every launch; the detached shell keeps it in a plain variable, out of argv, the job's environment,
the log and `.pipelines/` (so out of backups). A same-id relaunch can only use its own launch's value. Checked on this
phone: Buddy's SSH service passes stdin to a command. Step 7 and device check d (kill, relaunch without a token,
relaunch with a bogus one) changed; `linux/AGENTS.md` now says stdin, not a file.

F4: accepted - `JobWake.handle` runs the note through `Untrusted.defuse` before it is stored, and the prompt puts it
in a fresh `Untrusted.fenced` block whose code the head names (as `Triggers.prompt`). The test builds the whole
prompt from two joined notes holding `[BUDDY_SCHEDULED]`, `[ buddy_user_update]` and a fence-closing line. Ordinary
scheduled prompts keep their path: the only branch is `l.job`, and a `Later` saved before this has `job` false (test).

F5: accepted - `BUDDY_WAKE_URL` and `BUDDY_WAKE_RETRY` are gone. The address is fixed in the script, the stand-in
`curl` fails the test on any other URL, and a stand-in `sleep` on PATH makes the retry cases fast.

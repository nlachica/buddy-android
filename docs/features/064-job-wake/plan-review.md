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

## Round 2 - Plan Reviewer (gpt-6.3-astra)

F1 [major] A waiting note reaches the agent without its job marker - Plan.md:53-55,76-85 fences the note only at dispatch. While the chat is busy, `list_scheduled` describes entries as messages the agent scheduled itself (`Tools.java:402`). `Schedules.java:955-960,982,996-1000` includes the full multiline body in that list and in error replies. Defusing Buddy markers still lets a bearer present instructions as a scheduled task before the wake runs. -> Show the id, time and a fixed automated job label for job rows in `list(s)`. Test a mixed list with a distinctive multiline body and verify ordinary messages remain intact.

F2 [major] A fixed URL still lets curl send the bearer off the phone - Plan.md:94-98,155 tests the URL alone. I reproduced this with a dummy header and a local test proxy. With only `http_proxy` set, curl sent the header for a 127.0.0.1 URL to the proxy and accepted its 200. This can expose the seven-day credential and report a wake that Buddy never received. -> Use [curl's `-q` first and `--noproxy '*'`](https://curl.se/docs/manpage.html#--noproxy) to ignore default configuration and proxies. Assert both in the stub and use them in device check c too.

F3 [minor] The argv check contradicts the proposed handoff - Plan.md:45-48,125-126,175 puts the assignment in proot's argument list (`Linux.java:166-169,179-184,192`). Copying `linux/buddy-run:40-42` also puts the bearer in curl's arguments, which Buddy can display for commands under an agent (`CommandSheet.java:416-419`). -> Keep the curl header off argv, for example with `-H @/dev/fd/3` and a Bash here-string on fd 3. Check the launcher, detached job and curl arguments while live using a dummy token. Explicitly account for proot's exposure in Question 1 instead of promising a clean system-wide `ps`.

F4 [minor] A malformed note can discard valid notes joined to it - A direct UTF-8 POST can contain an interior NUL. Neither trimming nor `Untrusted.java:24-26,49-50` removes it. The combined prompt becomes a process argument (`ChatHub.java:923-925`, `Helper.java:94,103,120-125`). [Android ProcessBuilder](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-29/%2B/refs/heads/androidx-webkit-release/java/lang/ProcessBuilder.java) rejects that argument and `Schedules.java:768-771` retries only BUSY. -> Reject NUL with 400 before calling the queue. Test that a waiting valid note remains unchanged.

F5 [minor] An older Buddy can restore a job note as a trusted instruction - This requires backing up a waiting note and restoring it on a pre-feature build. `Backup.java:208-220,301-325` accepts the backup and preserves the chat's later entries. The old reader ignores the new flag, reads `text` and tells the agent “Do what it says” (`Schedules.java:76-81,739-742`). -> Store a job's body under a distinct JSON key such as `jobText` in place of `text`. Its presence can serve as the flag. Test that jobs round-trip, legacy messages still load, and the old reader skips job records with no `text`.

VERDICT: REVISE

### Planner response (round 2)

F1: accepted - `Schedules.list(s)` (behind `list_scheduled`, a failed `cancel_scheduled` and the "10 already" answer)
gives a job row as id, time and a fixed label ("a note from a background job, not a message you scheduled ..."),
never the note. Other rows unchanged, `Tools.java` untouched. Test: a mixed list with a multiline ordinary message
(kept whole) and a distinctive multiline job body (absent). Design 3, step 2, test row 4.

F2: accepted - reproduced here with a dummy header (with only `http_proxy` set the proxy got the bearer and its 200
was taken). `buddy-wake` calls `curl -q --noproxy '*'`; with both the request reached the local server and the proxy
saw nothing. The stand-in `curl` fails unless `-q` is first and `--noproxy '*'` is there; device check c uses the
same flags. `buddy-run`'s own posts have the `.curlrc` half of this for the run token: noted in Risks as a
follow-up, not this feature.

F3: accepted - the header goes to `curl` as `-H @/dev/fd/3` from a here-string (checked here: curl 8.23, bash 5.3,
works under proot), and the stand-in fails if any argument holds the token. Design 2, Risks and Question 1 now say
the token is in the run's proot command line while the run lasts, as the run token is; the handoff itself stays (it
is the same exposure as the environment inside Buddy's Linux, and moving it needs a `buddy-run` change). Device check
d no longer promises a clean `ps`: with a dummy token and a live job it checks the launcher's, the detached shell's
and their children's command lines.

F4: accepted - `JobWake.handle` answers 400 "Plain text only." to a body with a NUL, before `queue` is called. Test:
valid token, body `"ok\u0000bad"`, 400 and `queue` not called. Table, step 1, test row 6.

F5: accepted - a job's text is saved under `jobText`, with no `text` key; its presence is the flag (no separate saved
boolean). A reader that knows only `text` skips the record. Tests: a job round-trips, a legacy record loads as
before, a job's JSON has no `text` key. Design 3, step 2, test row 1.

## Round 3 - Plan Reviewer (gpt-6.3-astra)

F1 [major] A Lite team leader gets the job prompt back as the user's last message - The fixed chat line in plan.md:98-102 protects message history, but a separate path still violates item 4 (plan.md:15-17). For a normal, non-isolated Lite wake, `ChatHub.java:861,900,934-936` saves the full prompt in `ses.liteAsk`. When a teammate answers after the leader's turn, `Team.java:770-796` and `ChatHub.java:704-714,897-899` replay it under “The user's last message to you, which the team works on”. The fence survives, but Buddy now gives the agent conflicting instructions about whose words these are. This is reachable with Linux tools and a team on Qwen4 (`linux/buddy-run:1127-1129,1203-1205`, `Lite.java:110-115`). -> Allow a small `ChatHub` change to introduce a saved `[BUDDY_JOB]` prompt as an automated job update on carry-on. Test the assembled continuation with a distinctive fenced job body and verify the user heading appears only for the ordinary user case.

VERDICT: REVISE

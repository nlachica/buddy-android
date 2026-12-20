# Research: 064-job-wake
<!-- Researcher writes here. Sources on every claim. -->

## 2026-12-20 - Researcher (claude-sonnet-5-5)

Paths: `J/` = `app/src/main/java/app/buddy/assistant/`.

## Summary

- The delivery path already exists. A `Schedules.Later` in a chat is persisted, waits while the chat is busy, survives restarts and starts a run via `ChatHub.sendScheduled` (`J/Schedules.java:53-83,488-503,521-575,735-782`; `J/ChatHub.java:509`). A wake can be a `Later` with `at = now`.
- Do not call `ChatHub.send` directly: on a running chat it turns the text into a note to the running turn (`J/ChatHub.java:811-813`). `sendScheduled` refuses a running chat, and `Schedules.pump` does the waiting (`J/ChatHub.java:510`, `J/Schedules.java:577-598`).
- The current `Later` prompt is wrong for a job wake: it says "you scheduled the message below ... (schedule_message)" (`J/Schedules.java:739-742`). A kind field on `Later` (also in `toJson`/`of`, `J/Schedules.java:69-83`) would let it say a background job sent it.
- The credential cannot be a run token. Those are revoked when buddy-run exits and dropped after 24 h (`J/McpServer.java:62-121`, `J/Helper.java:91,124`). It must be a separate kind that `RUNS` never matches, so it opens no `/mcp`, `/mcpx`, `/llm`, `/file` or `/event` (`J/McpServer.java:404-413,459-470`).
- **Chat isolation cannot be enforced against a chat that has Linux tools.** All chats share one Linux filesystem and `/proc` (`J/Linux.java:167-175`). Measured today from this shell: 7 processes' command lines show a `buddy-run run-...` token and 2 other processes' `BUDDY_TOKEN` environments are readable (counts only). An env-var wake credential is as exposed. The achievable guarantee: not reachable from screen text, notifications or chats without a shell, and useless for anything but waking one chat.
- **A wake is a prompt to an agent with the chat's full powers**, including Bypass approvals (`J/ChatHub.java:923-926`). "A leak only posts a note" still means prompt injection into that chat. The marker should say it is an automated job note, not the user's words. Do not reuse "Do it as if they had just typed it" (`J/Schedules.java:743-748`).
- Jobs started by `pipe-job` over SSH do not inherit the chat's environment (`J/SshServer.java` `prepare`, `SetEnv` lines; `/root/.buddy/work/bin/pipe-job`). `pipe-job` must forward `BUDDY_WAKE` explicitly, as it does `PIPE_MODE`. Putting it in the `ssh` command string exposes it in argv.
- Rule runs must get no credential (`args[3]` starts with `rule`, `J/Helper.java:91`), and a wake should not land while a chat is an `outsideRun` (`J/Triggers.java:849-851`). `agentTool` already refuses scheduling there (`J/Schedules.java:946`).
- No prior art found upstream: `gh search issues --repo ghorbelhamdi/buddy-android` for "background job" and "wake chat" returned nothing. Latest upstream release is v2.9.0 (2026-12-15), `gh release list`.

## Repo map

**Token and server** (`J/McpServer.java`)
- Port 8765 on 127.0.0.1 (`:31,208`). Route and auth handling is in `handle()` (`:274-470`).
- `/ssh-key` is the existing pattern for a route with its own credential: it is "heard out" while not `known`, with the small `STRANGER_BODY` limit of 16 KB (`:429-452`). A `/wake` route fits the same place.
- The Tailscale branch returns before that and serves only `/mcp`, `/pair` and `/web/` (`:302-375`), so a route placed after it stays local.
- `grant`/`revoke`/`load` keep run tokens in prefs `runs` (`:84-121`). `load` is called at service start (`J/BuddyService.java:127`).
- Backup copies only the prefs `buddy`, `buddy_sessions`, `browser`, `routines` (`J/Backup.java:33`). A secret kept in another prefs file stays out of backups.

**Passing env to the agent**
- `Helper.runFor` passes the run token as argv to `buddy-run` (`J/Helper.java:87-103`).
- The process starts under `env -i` with a fixed list (`J/Linux.java:179-184`, `env()` at `:87-90`). A new variable must be added there or passed to `buddy-run` and exported.
- `buddy-run` sets `BUDDY_TOKEN=$TOKEN` per agent (`linux/buddy-run:1047,1052,1864,1989,2092`). One `export BUDDY_WAKE` near the top (`:36-42`) would cover all agents, provided each agent's shell inherits env (see risks).
- `Helper.runFor` callers for a chat's runs: `J/ChatHub.java:923` (normal, scheduled, rule), `:1508` (Auto), `:2763` (side answer while working).

**Scheduling** (`J/Schedules.java`)
- `agentTool`/`scheduleMessage` (`:944-994`): creates a `Later`, saves, `setLater`, `changed()`. Runs on the main thread. Cap `MAX_LATER = 10` per chat, at most 30 days ahead (`:937-938,982`).
- `fireLater` (`:488-503`) queues `chat/id` in `waiting`, then `pump`. After a restart `sync` re-arms every `Later`, and past ones fire at once (`:330-336`).
- `start` builds the `[BUDDY_SCHEDULED]` prompt (`:735-782`). The chat shows `text`; the agent gets `prompt`.
- The user sees pending `Later`s above the chat and on Settings → Scheduled and can cancel them (`:402-414`; `docs/GUIDE.md:101`).
- Chat deletion goes through `Schedules.cancelAll` (`J/ChatHub.java:303-364`, `J/Schedules.java:379-384`). This is the natural place to revoke a chat's wake credential.

**Agent instructions and docs**
- `linux/system-prompt.md:13` describes `schedule_message`; a `buddy-wake` line would go next to it.
- `linux/AGENTS.md` is merged into the workspace `AGENTS.md` between markers (`J/Helper.java:35,255-293`).
- `linux/GUIDE.md` is a symlink to `../docs/GUIDE.md` (`ls -l`): edit once. Scheduling text is at `docs/GUIDE.md:70,101,319`.
- A new CLI is one line in `Helper.FILES`, e.g. `{"linux/buddy-wake", "/root/bin/buddy-wake", "700"}` (`J/Helper.java:19-42`). Files are re-copied per `VERSION_CODE` (`:228-253`). `/root/bin` is on PATH via `profile.sh`, but not in `Linux.env`'s PATH (`J/Linux.java:89`; `buddy-run:30` adds `$HOME/bin`). The SSH service's PATH includes `/root/bin` (`SshServer.prepare`).

**Job runner** (`/root/.buddy/work/bin/pipe-job`, outside the repo)
- The notify step belongs inside the remote `bash -c`, after `echo \$? > '$d/$id.exit'`.
- The non-SSH fallback dies with the Codex turn (its header comment).

**Build and test**
- `bash linux/test/run.sh` (helper tests, `.github/workflows/build.yml` `helper-tests`).
- Java unit tests: `./gradlew testGithubDebugUnitTest` (CI `apk` job). The phone's Gradle lacks the Android SDK; feature 063 verified on branch CI (`docs/features/063-post-speech-idle/verify.md`).
- Useful existing tests: `app/src/test/java/app/buddy/assistant/SchedulesWaitTest.java`, `OutsideRunTest.java`, `SessionsCopyTest.java`.

## Prior art

- In-repo: `schedule_message` (delivery) and `/ssh-key` one-time code (`J/McpServer.java:444-452`, `J/SshServer.java` `newCode`/`addKey`: `SecureRandom`, constant-time compare).
- Upstream: nothing found (see Summary).
- Claude Code in Buddy already stays alive while its own background tasks run (`linux/buddy-run`, `stream` loop: `close_input` only when `bg = 0`). This feature covers detached jobs, and agents without that.

## Constraints and risks

- **Silent drops.** `pump` discards a due `Later` with only a notification if the service is off or the agent is signed out, or after 1 h paused, stopped or offline (`J/Schedules.java:538-566,609-620`).
- **Cap and pile-up.** Wakes added as `Later`s share the 10-per-chat cap, and nothing dedupes or rate-limits. A job → wake → job loop is unbounded. Several jobs ending during one turn cause several runs.
- **Server down.** 8765 listens only while Buddy's service runs, so the CLI should retry and exit non-zero with a message. A Buddy restart also kills SSH-started jobs (`linux/`-external: `pipe-job` header).
- **Lifetime.** A per-chat secret (or HMAC of chat id + expiry with an app-held key) has to survive app restarts, unlike `RUNS` entries older than 24 h. "Days" of validity means a job that outlives the expiry is lost silently unless the CLI reports it.
- **Other apps** on the phone can reach 127.0.0.1:8765, so the route must authenticate before acting and stay within `STRANGER_BODY`.
- **Env inheritance.** `BUDDY_TOKEN` reaches Codex's shell (brief). `BUDDY_WAKE` contains none of KEY/SECRET/TOKEN, so default env filters should pass it. Per-agent inheritance for OpenCode, Antigravity, Grok, Copilot, Pi, Vibe and Muse is (unverified).
- **Chat kinds to decide on:** team members and helpers (`s.parent` non-empty), incognito, lite, and chats with Linux tools off (no shell, so the credential is moot).
- A scheduled-style send unarchives nothing but does run an archived chat (`J/ChatHub.java`, `send`: `!scheduled` guard on `archived`; `docs/GUIDE.md:44`).
- Fork-only feature: keep edits small in upstream-heavy files (`McpServer`, `Schedules`, `Helper`, `buddy-run`) for future syncs (`AGENTS.md`, "Bringing in official Buddy").

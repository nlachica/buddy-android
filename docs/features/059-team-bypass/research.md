---
type: research
feature: 059-team-bypass
---
# Research: 059-team-bypass

Researcher, claude-sonnet-5-5, 2026-12-19. Java paths are under `app/src/main/java/app/buddy/assistant/`.

## Summary
- Root cause (from code): `ChatHub.approvalsFor` returns only `"strict"` or `""` for any chat with a parent, never `"bypass"` (`ChatHub.java:2094-2101`). So `askConfirm`'s `Bypass.skips` (`BuddyService.java:1254`) is false for members, and their routine cards appear in the leader's chat (`BuddyService.java:1276-1278`, `Helpers.java:33-55`).
- Smallest seam: `approvalsFor` returns the lead's `"bypass"` for a working member. Every skip goes through `askConfirm` or `Bypass.on`, both built on it. Sites that passed `bypass=false` keep their card.
- Claude Code/Codex's own bypass mode already follows the lead (`Bypass.java:33-40`, feature 053). No change needed there. Only Buddy's cards differ.
- Look-only members are denied before the Bypass test (`BuddyService.java:1253`; `confirm` at `Tools.java:638`). `works` is set when a member is told (`Team.java:444`).
- Working members are already refused `buddy_settings`, `update_buddy`, `team*`, schedules, rules, `install_apk`, `share`, `take_photo`, `notify` and others (`Tools.java:1141-1145`, enforced `Tools.java:630-635`), and `ask`. Bypass inheritance does not open these.
- Removed members and turned-off teams are stopped and deleted (`ChatHub.java:736-745`), so a stale caller id resolves to no session and gets `""` (`ChatHub.java:2095,2100`).
- The mode is read at card time, so a lead's mode change applies to the member's next card (`ChatHub.java:2096-2099`).
- The audit note goes to the calling chat (`BuddyService.java:1191-1196`), for a member its archived chat (`Team.java:431`), not the leader's chat. Planner must decide where it goes.
- Docs and code comments that say members always card must change (list below).

## Repo map

### Decision points
- `ChatHub.java:2090-2102` `approvalsFor(chat)`; `byId` at 2105 reads a copy (tool thread).
- `BuddyService.java:1250-1282` `askConfirm(summary, canAuto, bypass)`: look-only deny, then `Bypass.skips(bypass, approvalsFor(chat), Triggers.ruleRun(chat))`, then the card (in the lead chat, with member name and task).
- `Bypass.java:18-26` `skips`, `on`; `Bypass.java:157` `secretOrMoney`. `on`'s only outside caller is `BrowserTools.java:538`.

### Other readers of `approvalsFor` (effect of returning "bypass" for members)
| Site | Effect |
|---|---|
| `Guard.java:581-584` `runRule` | none: tests only strict/routine; a member has no own allowed list (unverified: no writer found for members) |
| `Tools.java:1214-1215` `mode`, `3058` Enter search | none: test only strict |
| `Tools.java:1265` `firstUse` | none: members return early on `Helpers.is` |
| `BrowserTools.java:538-539` | page dialog is judged on its full text and site again (parity with a Bypass leader) |

### Approval sites a working member can reach
Opted in to Bypass (would start skipping): `confirm` (`Tools.java:766`, via `ask` 2850-2853), guarded taps and Enter (`Tools.java:2877`), phone_shell (`945-946`), run_on_computer (`2011,2028`), browser tap/type (`BrowserTools.java:476`), browser dialog (`543`), location (`PhoneTools.java:817`).

Never opted in (keep card): clipboard read (`PhoneTools.java:163`), open_url (`Tools.java:1999`), notification rule (`3387`, tool refused to members anyway), install (`3720`, refused), team change (`Team.java:936`, refused), `askOwn` Buddy screens (`Tools.java:2912-2916`), money via `WebDevices.askOnPhone` (`WebDevices.java:160-166`, `Tools.java:2853`).

Kept card by content: `secretOrMoney`, `tapMoney`, money app, user's always-ask list (`Tools.java:2790-2791`, `946`, `2011`, `3069`; `BrowserTools.java:254,348,476,543`), commands naming Buddy (`Tools.java:941-946`), remote callers (`940,946`).

### Related member behaviour
- phone_shell ask switch already follows the lead (`Tools.java:907-917`); member `dev` = lead's (`Team.java:436`).
- `confirm` does not store a `BYPASSED` answer in `Guard.approved` (`Tools.java:767-768`); the later tap is judged and skipped on its own.
- `Guard.forget` on a mode change is keyed to the lead only (`ChatHub.java:2124-2129`), so a member's unused earlier approval survives the lead's change (existing behaviour).
- Member identity: `McpServer.java:412-415` sets `CALLER_CHAT` from the run.
- Sub-agents (parent set, `member` empty) are deleted at start (`ChatHub.java:106`, `Helpers.java:9-11`). The brief says preserve subagents: gate on `!member.isEmpty()`.
- Rule runs get no team (`ChatHub.java:879`); `askConfirm` tests `ruleRun` of the member's own id.

### Text to update
- `docs/GUIDE.md:233` (member actions come up as the leader's card), `:246` ("comes to you on a card first"), `:329-331` (Bypass bullet).
- `Team.java:327-330` member briefing ("comes to the user on a card first").
- Comments: `Bypass.java:31`, `ChatHub.java:2090-2093`.
- Strings: `values/strings.xml:547` (Bypass info; does not mention members), `583`.

### Build and tests
- CI (`.github/workflows/build.yml`): `bash linux/test/run.sh`, `bash tools/upstream-sync-test.sh`, `node --test glasses/test/*.test.mjs`, then `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`. Runs on PRs.
- `/root/.android` holds only adb files and `$ANDROID_HOME` is empty, so expect to rely on CI for Gradle (not tried).
- Tests in `app/src/test/java/app/buddy/assistant/`: `BypassTest.java` (pure `skips`/`agentArg`; source-reading wiring test at 95-106), `ComputerBypassTest.java` (stand-in card plus source wiring check). No test references `approvalsFor`. It needs a `ChatHub`, so a pure static helper like `agentArg(approvals, parent, parentApprovals)` is the testable shape.

## Prior art
- 042 decided "members never" skip (`docs/features/042-computer-bypass/decisions.md:17-19`); this brief reverses that, so record it.
- 053 made members follow the lead for the agents' own mode, look-only ones too, and said `approvalsFor` stays about cards (`docs/features/053-bypass-claude-permissions/decisions.md:10-36`, `docs/decisions/2026-12-19-bypass-agent-permissions.md`).
- 020 chose per-site opt-in in `askConfirm` so unknown cards stay (`docs/features/020-bypass-approvals/decisions.md`).
- Upstream `ghorbelhamdi/buddy-android`: latest release v2.9.0 (2026-12-15); an issue search for "team approval" showed no relevant issue (`gh issue list --search`, 2026-12-19). Bypass is a fork feature.

## Constraints and risks
- Widening: the change also removes cards for member phone_shell, computer commands, location and browser actions. That is the goal ("same as the leader"), and tool access is unchanged.
- `works` is updated only when a member is next told (`Team.java:444`). If the team changes to look-only while a member runs, it keeps `works=true` until then. "Respect changes at action time" may call for also checking the lead's `team.workspace`.
- Membership: deletion already covers removal, but also requiring `lead.team != null && lead.team.byId(member) != null` is a cheap guard. `lead.team` is replaced on the main thread and read from tool threads, so read the reference once.
- Missing parent: `byId` null must yield `""`; a nested parent (parent has a parent) should too.
- `approvalsFor` is in an upstream file; keep the edit small, with the logic in `Bypass.java` (fork file), for upstream syncs.

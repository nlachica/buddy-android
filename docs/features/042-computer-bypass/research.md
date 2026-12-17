# Research: 042-computer-bypass

## 2026-12-16 - Researcher (claude-sonnet-5-5)

Short names: `J/` = `app/src/main/java/app/buddy/assistant/`.

## Summary

- The whole card is one line: `svc.askConfirm(card, false)` in `runOnComputer` (`J/Tools.java:1970`). The 2-arg form never opts into Bypass (`J/BuddyService.java:1238-1239`). The 3-arg `askConfirm(summary, canAuto, bypass)` (`:1246-1253`) already does the skip, the chat note and the `BYPASSED` answer (which starts with `APPROVED`).
- "Routine allowed" skips nothing for command tools: `askConfirm` skips only when the mode is `"bypass"` (`J/Bypass.java:19-21`). Routine works on app taps/sends through `Guard.runRule` (`J/Guard.java:577-584`). `phone_shell`, the closest action, cards in Routine. Keeping the card in Ask/Routine/Always ask needs no code.
- **Conflict for the Planner:** every other Bypass site still cards on secrets or money via `!Bypass.secretOrMoney(text)`; `phone_shell` does so on the command line (`J/Tools.java:927-929`). GUIDE and the in-app Bypass text promise "passwords, codes and keys, money still ask". The brief says Bypass runs computer commands "without a card". Matching "other phone actions" implies the filter, so e.g. `cat ~/.ssh/config`, `gh auth token`, `cat .env` and `git commit -m "fix sort order"` would still card (patterns at `J/Bypass.java:30-76`).
- Team members and working sub-agents do **not** inherit Bypass: `approvalsFor` returns only `"strict"` or `""` for a session with a parent (`J/ChatHub.java:2067-2073`). So in a Bypass chat their `run_on_computer` still cards. This is 020's existing behaviour and `askConfirm` gives it automatically.
- Notification-rule runs never reach the card: `runOnComputer` refuses `outsideRun()` first (`J/Tools.java:1960`). Looking-only helpers are refused (`HELPER_NO`, `J/Tools.java:1131-1132`, and `askConfirm` itself).
- Sessions outside Buddy and paired computers have `CALLER_CHAT == null` (`J/McpServer.java:323-325, 359-361`), so `approvalsFor` gives `""` and they keep the card. `phone_shell` additionally forces the card for `CALLER_REMOTE` (`J/Tools.java:922, 929`).
- "Every command shows on a card" is also written in UI strings (19 locales), the web page, the guide and a code comment, beyond the three places the brief names (list below).

## Repo map

**Code path**
- Tool definition and description ("The user approves commands on a card first"): `J/Tools.java:178-188`.
- Dispatch: `run_on_computer` skips the "Using your phone"/pause handling, only Stop holds it: `J/Tools.java:696-699` (second `case` at `:726`).
- `runOnComputer`: `J/Tools.java:1958-1975` (outside-run refusal, find computer, empty check, card, `Computers.run`).
- Card and note: card text `tools_card_computer` = "Run on %1$s:\n%2$s" (`values/strings.xml:3009`); Bypass note `card_note_bypassed` = "✓ Approved by Bypass, without asking: %1$s" (`:480`), written by `noteBypassed` (`J/BuddyService.java:1187-1193`) into the caller's own chat. So the note would carry the full command; `runOnComputer` sets no length limit on it (`phone_shell` caps at 4000, `J/Tools.java:917`).
- Agent-facing result is the command output, not `BYPASSED` (`J/Tools.java:1971-1974`). "Noted the same way" = the chat step note. `confirm` returns the `BYPASSED` string to the agent (`J/BuddyService.java:1182-1184`).
- SSH: `Computers.run` (`J/Computers.java:218-264`); no change needed.
- `run_on_computer` can't be nested in `do_steps`/routines: their action enum has phone actions only (`J/Tools.java:165-175`).
- Working helpers may call it (`WORKER_NO` lacks it, `J/Tools.java:1124-1128`); team members are sessions with a `parent` and `works` unless the team is look-only (`J/Team.java:428-445`).

**Text that says a card always shows**
- Tool description: `J/Tools.java:182`.
- `mcp-bridge/tools.json:383-385`: a copy of Buddy's tool list (`mcp-bridge/README.md:46`) with the same sentence. It already differs from the Java (no `computer/<name>` wording). No sync test found (grep of `tools`, `.github`, `CONTRIBUTING.md`).
- `docs/GUIDE.md:114` ("Every command shows on a card first") and `:276` (Bypass "Still asks" list). `linux/GUIDE.md` is a symlink to it.
- `AGENTS.md:44` (Bypass exceptions for `buddy_settings`; the brief asks for this line). `linux/AGENTS.md:31-32` mentions computers but no card.
- `values*/strings.xml`: `web_card_computer` (`:2980`, "each command still shows on a card first"; the card shown when **adding** a computer, `J/OtherDevicesActivity.java:238`, `J/WebDevices.java:195`), `computers_intro` (`:2989`), `computers_mode_each` "Asks before each command" (`:2990`, shown under every saved computer, `J/OtherDevicesActivity.java:134`). Each of the three exists in 19 `strings.xml` files.
- `app/src/main/assets/web/index.html:2174` ("Every command shows on a card first").
- Bypass sheet text, English only: `chat_approvals_bypass_info` (`values/strings.xml:547`) and `chat_approvals_bypass_goes` (`:584-589`, lists "Phone commands", not computer commands).
- Comment: `J/Computers.java:26`.
- `Computer.mode` is always `"each"` (`J/Computers.java:301`, `J/OtherDevicesActivity.java:232`, `J/WebDevices.java:194`); grep found no code that branches on it.

**Tests, build, CI**
- JUnit 4 in `app/src/test/java/app/buddy/assistant/`; `unitTests.isReturnDefaultValues = true` (`app/build.gradle.kts:101`).
- CI: `./gradlew testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`, after `bash linux/test/run.sh` (`.github/workflows/build.yml`). Last `main` and tag runs were green (`gh run list`, 2026-12-17 UTC).
- Running Gradle tests locally is unverified: `java` exists, but no `gradle` on PATH and no SDK at `~/android-sdk`. Assume CI is the check.
- Reusable test patterns: `Bypass.skips` per mode (`BypassTest.java:76-82`); the `askConfirm` decision path simulated with a card counter, `bypassEdit` (`ChatApprovalsSettingTest.java:170-176`). `runOnComputer` is a private instance method needing the service, and no existing test calls it, so per-mode tests likely need a small pure static decision helper.

## Prior art

- 020 (`docs/features/020-bypass-approvals/`): the opt-in form every site uses is `askConfirm(card, false, !Bypass.secretOrMoney(card))` (`decisions.md`, upstream-sync entry). For `phone_shell` it chose the filter on the command line (plan, Q1a) and kept the card for commands from another computer (`decisions.md`, sync conflict entry).
- 020's table of carded sites does not list `run_on_computer` (`plan.md`, table around lines 143-148; grep of its plan and decisions for "computer" finds only the phone-command-from-another-computer entries). The missing opt-in looks like an omission when upstream added the tool, not a recorded decision (unverified).
- 041 kept the card for **adding** a computer (answered on the phone only); its GUIDE sentence "Every command shows on a card first" dates from before this feature (`docs/GUIDE.md:114`).
- Upstream repo: `gh issue list` / `gh search prs` on `ghorbelhamdi/buddy-android` for `run_on_computer` and "computer approval" returned nothing. No open PRs on the fork.

## Constraints and risks

- **Secrets/money filter is the key decision** (see Summary). Passing the whole card to `secretOrMoney` also scans the computer's name; passing only `command` matches `phone_shell`. The filter reads the command line only, so a script can still read secrets unnoticed (020 noted the same for `phone_shell`).
- Money words include common shell words: `order`, `confirm`, `submit`, `transfer`, `token(s)`, `secret(s)`; `FILES` matches `.ssh`, `.env`, `*.key`, `*.pem` (`J/Bypass.java:30-58`). Nicholas may still see some cards in Bypass. The `.ssh` and token cases are likely in Mac work.
- Blast radius: in Bypass, commands run as the user's account on their computer with no card. Screen text or web content can inject commands (`docs/GUIDE.md`, "Prompt injection is the main risk"). This is what the brief asks for; worth one sentence in the docs.
- "Team agents follow their own chat's mode": a member's own chat is never Bypass (above). If the Planner reads the done-when as "members of a Bypass team skip cards", that changes `approvalsFor` for every action, which the brief's non-goals and 020 rule out.
- `Guard.takeApproval` is not used by `runOnComputer`: an earlier `confirm` does not cover a computer command (unlike `phone_shell`, `J/Tools.java:927`). Leave as is unless wanted.
- Upstream sync: `J/Tools.java` and the strings are upstream files; keep the edit small. Changing upstream strings in `values/` leaves 18 translations saying "card first" unless they are edited too; the fork's own strings are English only (`values/strings.xml:582`).
- The tool description is static per tool list; it can't state the calling chat's mode without extra code. Wording like "approved on a card first, except in a Bypass chat" is enough.
- Release is not part of this change's code: `BuildInfo` is at `2.9.0-fork.2` / 498 (`J/BuildInfo.java:5-6`); follow AGENTS.md "Updating Buddy on the phone".

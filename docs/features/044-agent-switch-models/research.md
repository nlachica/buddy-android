# Research: 044-agent-switch-models
<!-- Researcher writes here. Sources on every claim. -->

# 2026-12-16 · Source trace at 46e8cab

Java references are relative to `app/src/main/java/app/buddy/assistant/`. Test references use the same package under `app/src/test/java/`.

## Summary

- Reproduction from code: start Claude working, tap the header agent, select Codex, reopen the agent picker, then open the composer model chip before work ends. The radio selects Codex via `nextAgent`, but the sheet asks for Claude via `ses.backend` and `Models.efforts(ses)`. A running team member also triggers this path. The reporter's exact run state and an idle reproduction are (unverified). ChatActivity.java:198–203,525–530,1235–1263,1312–1328, Team.java:382–386.
- The stale input is the active session. Each opening builds fresh rows. Claude and Codex have separate cache keys and separate initial and live feeds. ChatActivity.java:1272–1280,1327–1329, Models.java:105–115,341–352, BuddyService.java:96–105,770–781.
- Idle switches already clear model, effort, actual model and context, save and notify. Switching straight back before an answer restores the original conversation and choices. ChatHub.java:1049–1091.
- Busy switches save a target agent and optional model. The normal model and effort buttons write to the active session, so those selections can be lost when the switch applies. There is no queued effort field. ChatHub.java:1035–1041,1081–1086,1099–1111,1135–1142,1766–1770, Sessions.java:133–143,676–680.
- `buddy_settings` exposes global defaults and Auto controls. Its chat key dispatch has no direct agent, model or effort setter. SettingsTool.java:236–238,2144–2155,2179–2259.
- Upstream v2.9.0 and main share the same mismatch. See the comparison and source links below.

## Repo map

| Surface | Source and behavior |
|---|---|
| Chat | ChatActivity.java:3916–3920 refreshes chips from the active session. The sheet uses its name, context, Claude compact action, effort, details and custom ID hint at :1280–1376. Auto opens a separate sheet at :528–530,1528–1541. Chat options gate Lite on OpenCode at :2709–2714. |
| Team in “This chat” | ChatActivity.java:2715–2741,1626–1635,1688–1690 applies or queues leader choices. TeamUi.java:57–67,219–226,739–743 seeds from the active chat, clears the draft model on agent change and rebuilds rows for that draft. |
| Bubble and chat lists | Bubble.java:2243–2248,2276–2291,2333–2355 reads active effort/options and writes directly. Bubble.java:2476,2656 and MainActivity.java:411,444 show active agent/model. Models.java:434–455 includes Auto, service labels and actual-model fallback. |
| New chat and defaults | MainActivity.java:646–647,685,728 and Bubble.java:2213,2389 create chats via the chosen/default agent. Ui.java:851–878,1018 builds per-agent default sheets. Prefs.java:966–971 stores `agent_default_<agent>`. SettingsTool.java:2144–2155 builds `default_model/<agent>` from that agent's options. |
| Paired web UI | app/src/main/assets/web/index.html:1407–1419,1474–1500 reloads new drafts by agent and requests existing chat options. WebDevices.java:605–619,628–644,654–678 returns active chat choices, rejects agent switches during a run, validates models and clears incompatible effort. Chat and team labels use :838,861. |
| Persistence and dispatch | Sessions.java:676–680,754–757 saves/restores pending and handover fields. ChatHub.java:371–376,449,1131–1150,2910 checks pending work on send and 2.5 seconds after completion, subject to running/team guards. :871–874,2519–2527 sends backend, resolved model and effort to the helper, with an OpenCode free-model fallback. |

## Prior art

- On 2026-12-16, `gh repo view ghorbelhamdi/buddy-android --json defaultBranchRef,latestRelease -q '[.defaultBranchRef.name,.latestRelease.tagName]'` returned `["main","v2.9.0"]`. [GitHub comparison](https://api.github.com/repos/ghorbelhamdi/buddy-android/compare/v2.9.0...main) via `gh api` returned `identical`, 0 ahead, base `f2e4d02c`. [Upstream picker](https://github.com/ghorbelhamdi/buddy-android/blob/v2.9.0/app/src/main/java/app/buddy/assistant/ChatActivity.java#L1214-L1311) and [queue](https://github.com/ghorbelhamdi/buddy-android/blob/v2.9.0/app/src/main/java/app/buddy/assistant/ChatHub.java#L1029-L1080) reproduce the split. `git log -1 -SnextAgent v2.9.0 -- app/src/main/java/app/buddy/assistant/ChatHub.java` traces it to b6b1e9d (2.8.0, Dec 8).
- RulesActivity.java:314–329 clears the prior model and redraws agent-dependent controls. WebDevices.java:663–672 checks offered rows and effort compatibility. LeftoverTest.java:17 and SettingsCoverageTest.java:104–109,705 show JVM session fixtures and model option suppliers. JUnit 4.13.2 and org.json 20240303 are test dependencies (app/build.gradle.kts:109–110).
- CI runs `bash linux/test/run.sh`, `bash tools/upstream-sync-test.sh`, then after native/engine setup `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` (.github/workflows/build.yml:15–26,38–67). Research only, no build or tests run.

## Constraints and risks

- Empty model means resolve that agent's default. A nonempty explicit ID passes through unchanged. Own-model lists may initially contain only Default, service rows depend on sign-in and provider fit, and custom IDs are allowed. Missing from the list alone does not establish incompatibility. Models.java:111–119,144–161,271–298, ChatActivity.java:1359–1376.
- Effort depends on the effective model, provider capabilities and sometimes the last actual model. The active run's context and Auto state also affect labels. Models.java:365–389,434–455. A manual switch exits Auto when applied (ChatHub.java:1051–1053).
- Selecting the active agent again cancels a pending switch. A queued null model skips the post-switch setter, whereas an explicit empty string can override a restored model. A still-open sheet can outlive the delayed switch and submit its old row without backend validation (inferred risk, device behavior unverified). ChatHub.java:1099–1106,1131–1150,1035–1041, ChatActivity.java:1274–1278,1346–1351.

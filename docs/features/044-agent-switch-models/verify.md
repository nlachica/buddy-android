# Verification: 044-agent-switch-models

Verifier: claude-opus-5-5, 2026-12-16. Checked `git diff origin/main...HEAD` (docs/features excluded): Models, ChatActivity, Bubble, MainActivity, TeamUi, WebDevices, web/index.html, and the new AgentSwitchModelsTest. No files outside the plan were touched.

## Done-when

| Done-when item | Evidence | Result |
|---|---|---|
| Switching shows the new agent's models/options immediately, everywhere | `Models.forDisplay` (Models.java:295-303) builds a read-only session from `nextAgent`/`nextModel`, and `efforts`, `chip` and `shownModel` (Models.java:376, 446, 462) read it. ChatActivity uses the display session for the radio, title, hint, usage sheet, model sheet, Lite and `/compact` (`renderSlash(agent)`, plus a redraw when the displayed agent changes). Bubble, MainActivity and TeamUi labels use the same session. WebDevices exposes `pending` (WebDevices.java:619) and validates and labels against the displayed agent. | Pass |
| Per-chat model is reset to the new agent's default when the old one doesn't belong | Idle: the existing `ChatHub.switchAgent` clears model, effort, actual model and context (unchanged; covered by the `freshIdleSwitchReadsCodexDefaults` test). Queued: picks go through `switchLater` (ChatActivity `pickModel`, WebDevices.java:661-673), and `switchNow` applies them. Effort edits are disabled while a switch is pending (`disabledEfforts`, WebDevices.java:684, index.html `b.disabled = o.pending`). | Pass |
| A unit test reproduces the bug and passes after the fix | `AgentSwitchModelsTest.queuedModelReplacesRunningLabel` returned `claude-old` (expected `codex-new`) on the code before the fix (cd283f2). This was recorded by the Coder and confirmed by the Code Reviewer's harness. Three more tests cover agent-only queueing through the delay, replacement and cancellation, and effort levels. | Pass |
| CI green | Run 49972351534 (Build, workflow_dispatch) on 3df737a, the last code commit (ba0b95a only adds code-review.md): success. Jobs `helper-tests` and `apk` (`testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:...`) both passed. | Pass |

## Plan steps

| Step | Evidence | Result |
|---|---|---|
| 1. Test plus `Models` display helper | AgentSwitchModelsTest.java (4 tests) and `Models.forDisplay`; the live `effective`/`brainName` are unchanged | Done |
| 2. ChatActivity/Bubble/MainActivity/TeamUi readers and picker callbacks | Shared `pickerCurrent`/`pickModel`/`disabledEfforts` in ChatActivity, used by Bubble; stale-sheet taps are dropped | Done |
| 3. WebDevices and index.html | `pending` flag, queued model write, effort rejected while pending, disabled effort buttons | Done |

## Review findings

- Code review F1 (minor, display-only): a queued same-agent model change from team setup or edit while the team works hides effort and disables effort edits until the queue applies. The reviewer approved. This is not a done-when gap; left as a follow-up.
- F2 (nit, optional): not done, and doesn't need to be.

## Post-release (not failures)

Phone smoke checks: (1) while idle with `/compact` visible, switch to Codex and check that the suggestion disappears and the picker shows Codex models and effort. (2) During a Claude run, queue Codex, pick a model in the bubble or paired web, and check that the next send uses it.

VERDICT: PASS

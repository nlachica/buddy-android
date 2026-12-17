# Plan: 044-agent-switch-models

## Goal

When a chat switches from Claude to Codex or any other agent, immediately show that agent's models, effort levels and options everywhere the chat's selection appears. Let current work finish. The next user run must use the chosen agent and its own Default when the old model does not belong, or the model explicitly picked for the new agent. Prove the bug with a unit test that fails before the fix and passes after it, and require green CI.

Non-goals

- No picker redesign, new agents, global default changes or changes to features 039 and 043.
- No new queue fields, Auto policy, team scheduling or handover changes.

## Design

### What the code shows

**Idle, no pending choice.** `ChatActivity.chooseAgent` (1257–1263) clears any waiting pick, calls `ChatHub.switchAgent` and refreshes. A fresh switch leaves Auto, sets the backend and clears model, effort, actual model and context (1049–1091). Straight back before an answer restores that agent's own choices. `Session.brainName()`, `ChatUsage.key`, the chip and OpenCode Lite read the updated session. A reopened sheet builds new `Ui.Rows`. `Models.set`, `example`, options and efforts use separate Claude and Codex keys (105–144, 341–389). No stale Claude model list was found on that path. One idle exception is a visible `/compact` suggestion. Only the text watcher calls `renderSlash` (630, 1094–1103), so switching agents leaves that row until the next edit.

**Pending choice.** While the chat or a teammate works, the radio reads `nextAgent` but the sheet reads the running agent (1239, 1280–1366). Even the radio reverts during the 2.5 seconds before `switchSoon` applies the pick (ChatHub 1131–1150). This reproduces the mismatch from source. Nicholas's exact run state remains unknown.

### Show the queued choice without changing the run

Add one `Models.forDisplay(session)` helper. Return the session unchanged when `nextAgent` is empty. Otherwise use a temporary, read-only `Sessions.Session` with the same ID, title and Lite preference, the queued backend, and `nextModel` or `""`. Leave effort, actual model, context and Auto at their empty defaults. This lets the existing display methods resolve the target's preferences, providers and effort levels without copying their logic. Compute once per render. Never save the temporary session, pass it to the hub or use it for running status, tools or dispatch.

Use this helper in `Models.shownModel`, `chip` and `efforts` and at the picker and label call sites below. A display session has no queue, so repeat reads return it unchanged. Keep `Models.effective` and `Session.brainName` unchanged for live callers.

- **Chat.** Use the display fields for the radio, agent name, title fallback, next-message hint, usage key/sheet, model sheet title, options, selected rows, Default hints, custom ID and effort. Open the manual picker while queued and omit the active Auto controls and context actions there. Use the same display fields for OpenCode Lite and its on-phone explanation. Gate `/compact` on the displayed agent and redraw visible slash suggestions when that agent changes. Keep live progress tied to the real session.
- **Bubble, lists and team.** Use the same selection for bubble rows and chip, suppress the Auto row while queued, and update agent tiles and names beside model labels, and the leader's initial selection and card in “This chat”. Keep the team draft's own reset and redraw (TeamUi 219–226, 743).
- **Paired web.** Use the selected agent/model for options, model validation and labels alongside chat and leader chips. Keep CLI labels distinct from backend IDs. Keep the running-agent restriction. For an allowed idle web switch, clear any older pending pick as the header already does, so the timer cannot switch it back.

### Use existing writes

For a model row or custom ID, compare against the displayed choice. If a pick is still waiting, call `hub.switchLater(real, real.nextAgent, model)` including `""` for explicit Default. Otherwise use `hub.setModel` as today. Capture the displayed agent ID when building Android rows. If it changed before a tap, close the old sheet without writing. The existing web setter must check offered rows for the displayed agent and return after queuing so it cannot clear the running effort.

Show the target's effort levels immediately. While queued, dim and disable edits with the existing `Ui.segmented` disabled options and disabled web buttons. Reject a web effort write while pending. The queue has no effort slot. Reopening after application gives normal edits. Keep the existing `switchNow` reset, undo and model override rules, including the distinction between null and explicit Default.

Alternatives considered

- Cache invalidation still asks for Claude when the caller passes Claude.
- Mutating the live session risks rerouting the current run.
- Persisting queued effort would expand the saved format for an edit the brief does not require.

## Steps

Java files are in `app/src/main/java/app/buddy/assistant/`. Tests use the same package under `app/src/test/java/`.

1. Add the idle control and failing queued regression in `AgentSwitchModelsTest.java`. Record red before editing production files. Implement the display helper and display reads in `Models.java`, then add the agent-only and delay cases.
2. In `ChatActivity.java` and `Bubble.java` use the selection for controls, route model picks and disable queued effort edits. In `MainActivity.java` and `TeamUi.java` pair the displayed model with its agent. Limit edits to these readers and picker callbacks.
3. In `WebDevices.java` align the existing chat options, labels and setters. Expose a pending flag for effort buttons in `app/src/main/assets/web/index.html`. Run the checks below.

## Test plan

1. **Idle control.** Follow the fresh switch assignments above. Use a JVM session in that post-switch state with distinct Claude and Codex `Models.set` fixtures. Assert Codex via `Models.example`, `has` and `ChatUsage.key`, empty model/effort/actual model and no Claude fallback. This tests the readers. Verify the reset itself by source trace through `switchAgent`, saving and refresh. Avoid Android resources in the JVM test.
2. **Red then green.** On the original code, set a running Claude session's model to `claude-old`, `nextAgent` to `codex` and `nextModel` to `codex-new`. With plain IDs absent from fixtures, assert `Models.shownModel(s)` is `codex-new`. Record the actual `claude-old` failure, then the pass with `./gradlew --no-daemon :app:testGithubDebugUnitTest --tests 'app.buddy.assistant.AgentSwitchModelsTest'`. Isolate static catalogue fixtures.
3. **Header and next run.** With only `nextAgent` set, assert target catalogue, empty overrides, no old actual model/context and unchanged live fields. Repeat with `running=false` while pending, then replace with OpenCode and cancel. For effort, queue an explicit Codex fixture with no levels while Claude offers levels. Assert `Models.efforts(s)` returns null, which avoids localized labels on the JVM. Trace Android and web picks to `switchLater`, both send paths (ChatHub 375, 449) through `switchNow` and the saved reset or override to `Helper.runFor` (871–874, 2519–2527). Check that every reader above uses the same target and queued effort cannot write to the active session.
4. **CI.** Run `bash linux/test/run.sh` and `bash tools/upstream-sync-test.sh`. After the setup in `.github/workflows/build.yml`, run `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`. Require green PR checks.
5. **Two nonblocking smoke checks.** Idle, leave `/compact` visible, switch to Codex and check it disappears and the picker shows Codex models and effort. During a Claude run, queue Codex, pick a model in the bubble or paired web and confirm the next send uses it. Record unavailable checks in `verify.md` with `VERDICT: PARTIAL` until completed.

## Risks

- A cold catalogue may offer only Default. Keep that safe choice and existing custom IDs. Log a fallback or discarded stale tap with the agent ID only, never the prompt or model text.
- The queued view previews Default when no model was picked. A straight-back switch can restore the target's own saved choice on application. Refresh from the real session on the existing hub notification.

## Open questions

None blocking.

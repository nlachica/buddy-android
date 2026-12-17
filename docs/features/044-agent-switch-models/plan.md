# Plan: 044-agent-switch-models

## Goal

When Nicholas chooses Codex in a Claude chat, immediately show Codex's models, effort levels and agent-specific controls everywhere he can see or edit that chat's choices. Do the same for every supported agent, including while the chat or a team member works. Let that work finish safely. The next independent user run must use the chosen agent with its own Default in place of the previous agent's model, or the valid choice made for the new agent. Prove the regression with a failing-then-passing unit test and green CI.

Non-goals

- No picker redesign, new agent, new settings key or change to global defaults.
- No changes to features 039 or 043, agent discovery, helper protocols, team scheduling or live-note delivery.

## Design

### One choice for display and the next run

`ChatActivity.chooseAgent` checks `nextAgent` only while busy. The model sheet always reads the active session. Both can be wrong after work stops, during the 2.5-second delay in `ChatHub.switchSoon`. The rows are rebuilt each time and the catalogues are already separate. The idle switch already resets both fields. The original report's run state is unknown, so cover both paths.

Give `Models` one small, immutable selection value derived from a session on demand. Use it for display, validating edits and applying the queue. Capture strings by value so a callback can tell when its sheet has gone stale. No second mutable session or cache.

| Session state | Selection to show and apply |
|---|---|
| No `nextAgent` | Current agent, model, effort, actual model, context and existing Auto behavior. |
| Different queued agent | That agent, empty model and effort, no actual model or context from the old agent. Manual controls win over Auto. |
| Target is still `handover` | Use the saved choices and context that `switchAgent` would restore. Recompute if the current agent answers and clears the handover. |
| Same-agent model queued by team setup | Use that model and retain compatible effort. Never resurrect the prior model via the actual-model hint. |

Non-null queued fields override the table, including explicit `""` for Default or automatic effort. If Auto moves onto the queued agent, a pending agent-only pick still means that agent's Default. Suppress stale actual-model hints when overriding a model. Store Default as `""` so `Models.agentDefault` resolves the target's current preference at use time. Keep `Models.effective(Session)`, `Session.brainName()`, relay, running tools, progress, history and helper arguments on the actual session. Share the existing resolution and effort logic by passing the selected fields into it. Keep `Models.shownModel(Session)` and `chip` as display entry points.

### Edits and handover

- Keep one pending choice in `Sessions.Session`. Add nullable `nextEffort` beside `nextModel` with the same JSON null/empty distinction. Missing means no override. Ignore orphan overrides without an agent. Clear all three fields together on cancellation, replacement and consumption.
- Consolidate manual agent and leader picks in `ChatHub`. Check `Team.working` at commit time. Apply immediately when free, replacing any older queue, otherwise reuse `switchLater` and its notice. Choosing the active agent again cancels the waiting switch. Reaffirming the queued target or saving an unchanged leader preserves its edits. Switching to a third agent starts from its own choices.
- Route picker model and effort taps through the hub with the expected chat and target. While a choice waits, edit only its overrides, save and notify. Without a queue use the current setters. Recheck the target before writing, including custom IDs, and the selected model for an effort tap. A queue that just applied to the same selection can accept the tap. A mismatched row must refresh or close without writing. Keep internal active-session setters available for callers such as service removal.
- Check effort against the target model after edits and at application using the same raw levels as `Models.efforts`. Clear unsupported effort. Use the target's offered rows for list picks, including provider fit. Preserve deliberate custom IDs and dated aliases. An unloaded catalogue alone cannot invalidate a choice. If a queued service disappeared or no longer fits, fall back to Default and clear effort. Keep the existing disabled-service error for a deliberately selected, switched-off service.
- Keep `switchNow`'s running, membership, team and carry-on guards and both existing user-send hooks. Resolve once at consumption, clear the queue and notice, perform the existing handover/undo and install overrides before publishing the completed choice. Preserve the active run's Auto state until application. A manual pick must leave Auto even if a retry reached the target first. Explicitly choosing Auto again supersedes any waiting manual choice. Keep the existing OpenCode free-model fallback.
- Save a team leader edit through the same path when confirmed. Have `startTeamWhenFree` consume the latest choice once free before kickoff, instead of replaying captured agent/model arguments. A web setup with no leader edit leaves the choice alone. Keep the busy timeout and never force a switch then. Use the existing pending notice if the choice still waits.

### Readers

| Surface | Change |
|---|---|
| Chat header and composer | Use the selection for the radio even after work ends, chip, agent name, untitled fallback, next-message hints, usage ring/sheet and visible slash suggestions. Open the manual sheet for a queued manual choice even on a running Auto chat. |
| Model sheet and bubble | Use the same target for title, selected rows, service groups, detail/default text, custom example and prefill, effort and Auto state. Show context and Claude compact only where applicable. Keep real running guards. Re-read on hub and provider updates. Dismiss or rebuild an open picker when its target changes, without rebuilding on every progress tick. |
| This chat and team | Gate OpenCode Lite and its automatic/fixed explanation on the selected agent and model, including the existing settings tool's Lite check. Keep runtime Lite checks on the active agent. Seed team setup, presets, leader cards and recipient labels from the selection. Retain the draft's own reset and redraw when its agent changes. |
| Chat lists and paired web | Pair selected tiles/names with selected model text in main and bubble lists and web state, chat and team responses. Serve and validate web options against the selection. Keep web's running-agent restriction and signed-in checks. Bind web callbacks to the original chat and expected agent/model, reject stale submissions server-side and close stale sheets on poll. Preserve CLI names for display and backend IDs for options. |

New-chat drafts and `default_model/<agent>` already use the requested agent. Leave them alone. `buddy_settings` has no per-chat agent/model setter.

Alternatives considered

- Invalidate the catalogue on switch. A fresh Claude lookup still returns Claude rows.
- Change the live backend on tap. This would misroute in-flight tools, retries and team continuations.
- Fix just the activity's list argument. Effort, the bubble and the next run would still disagree.

## Steps

Java filenames below are under `app/src/main/java/app/buddy/assistant/`. Tests use the same package under `app/src/test/java/`.

1. Add the regression in `AgentSwitchModelsTest.java`, record the red result, then implement the selection and display/effort resolution in `Models.java` and queued effort storage in `Sessions.java`. Isolate just the pending fields' JSON read/write inside `Sessions` so the JVM test can exercise the real round-trip without loading Android preferences.
2. In `ChatHub.java` implement guarded picks, cancellation, Auto precedence and apply/restore through the existing switch path. Test the production state transitions in `AgentSwitchModelsTest.java`. Keep Android notices, saving and listener calls outside the field updates tested on the JVM.
3. Wire the header, model and Auto sheets, hints and agent-specific options in `ChatActivity.java`, `ChatUsage.java`, `Lite.java` and `SettingsTool.java`. Reuse provider refresh and existing hub listeners. Check stale callbacks.
4. Update `Bubble.java` and `MainActivity.java` for the same selection, picker writes and list labels.
5. Update `TeamUi.java`, `ChatActivity.java`, `ChatHub.java` and `WebDevices.java` together for leader edits and delayed kickoff. Cover a later pick replacing the setup choice.
6. Wire remaining web reads and validated writes in `WebDevices.java` and `app/src/main/assets/web/index.html`. Check stale rows and existing busy restrictions. Run the full checks.

## Test plan

1. **Reproduce before fixing.** With the existing `Sessions.Session` constructor create a running Claude chat with explicit `claude-old`, `nextAgent = "codex"` and `nextModel = "codex-new"`. Assert `Models.shownModel(s)` returns `codex-new`. These plain IDs avoid Android resources and preferences. Run `./gradlew --no-daemon :app:testGithubDebugUnitTest --tests 'app.buddy.assistant.AgentSwitchModelsTest'` before production edits and again after. Capture the wrong Claude value, then green, in verification. A missing method or environment failure is insufficient.
2. **Prove the header case and options.** Use distinct `Models.set` fixtures and the shipping selection, `Models.example`/`has` and unlocalized effort lookup. With only `nextAgent` set, assert Codex keys, empty stored overrides on application, no Claude actual/context/effort or Auto masking, and unchanged live fields while queued. Exercise a member-only run, delayed idle window, OpenCode, an empty catalogue, a shared ID with different labels/levels and a custom ID. Isolate static fixtures. Pass a resolved ID to the raw effort lookup to avoid `BuddyApp.str` and preferences. Check localized rows and configured defaults on the device.
3. **Prove the next run.** Exercise the same field updates the hub uses for idle and deferred application. Check explicit model then effort, incompatible model change, cancellation, replacement, stale writes, same-agent pending model, Auto retry, straight back with and without explicit Default, and JSON round-trip including absent effort. Assert final backend, model and effort and an empty queue on a second apply. Trace both user-send paths through `switchNow` to `Helper.runFor`.
4. **CI.** Run `bash linux/test/run.sh` and `bash tools/upstream-sync-test.sh`. With the native and engine setup in `.github/workflows/build.yml`, run `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest`. Require green PR checks including reproducibility.
5. **Device and paired web.** With distinct configured defaults, switch Claude → Codex → OpenCode while idle, while working and with only a teammate busy. Immediately inspect all surfaces above, including a sheet open across a switch. Pick model/effort from different surfaces. Check that the original run finishes undisturbed and the next fresh send, both before and after the delay, uses the displayed agent and model. Check undo, Auto, custom and service choices, and unchanged new-chat/global defaults. Record observations in `verify.md`. If unavailable unattended, leave these checks pending with `VERDICT: PARTIAL`. Do not block implementation. Keep Default available for missing rows, reject stale writes, and log fallback or rejection reasons with agent IDs only, never prompts, keys or custom values.

## Risks

- Auto retries and answers can change the active route or invalidate undo while a sheet is open. Recompute on change and recheck on commit. Keep running notes and existing work attached to their original run.
- The provider list may be incomplete. Test a cold start separately from a removed service. Avoid validating custom models by name prefixes or forcing a catalogue refresh on every tap.
- A delayed callback can undo a later edit. Both kickoff and the switch timer must consult the same queue, and consumption must be idempotent.

## Open questions

None blocking. The existing handover, defaults and busy-switch behavior settle the design.

# Plan review: 044-agent-switch-models
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (claude-sonnet-5-5)
F1 [major] Scope far beyond the bug; simpler path exists - The defect traced in research is one stale read: `ChatActivity.chooseModel` and `Models.efforts` use the active session (`ses.backend`) while `chooseAgent` shows `nextAgent` (ChatActivity.java:1239; ChatHub.java:1099-1106). The idle switch already resets model/effort (ChatHub.switchAgent, ~l.1049-1091). The plan adds a new persisted field (`nextEffort`), a rewrite of Auto precedence, a hub-guarded edit path with expected-target checks, team-kickoff consumption changes, web stale-row rejection, handover-aware selection recompute and bubble/list/web rewiring (steps 1-6). That is a redesign of the queue, not a fix, and brief non-goals say "no redesign of model pickers". -> Cut to: (a) one `Models` helper that yields the display agent/model/effort for a session (`nextAgent` non-empty wins; empty model/effort unless `nextModel` set); (b) read it in the places that list or show models (chip, sheet, effort rows, bubble, lists, web options); (c) route picker model taps while a switch waits through the existing `hub.switchLater(ses, nextAgent, model)`, and drop effort edits (or clear effort) while queued, with no new field. Drop the `Team.working`-at-commit re-architecture, startTeamWhenFree replay change and server-side stale-submission machinery unless a concrete failing case from the code is cited.

F2 [major] Unverified repro leaves the actual bug possibly unfixed - Research says the reporter's run state is "(unverified)", and the plan covers the busy path heavily but the idle path "already resets both fields". If Nicholas hit the idle path, the plan's fix is not shown to change what he saw. Done-when says "immediately ... every place". -> Before coding, find in code (or by a test on `Models.efforts/example/brainName` after `switchAgent` on an idle session) whether any reader still returns Claude data after an idle switch (e.g. `ChatUsage`, chip refresh, cached `Models.set` keyed by session, `Lite`). Add that as test case 1 alongside the busy one, and state the result in the plan.

F3 [minor] Test plan relies on a device/web verification that cannot run unattended; plan allows `VERDICT: PARTIAL`. Acceptable, but the done-when needs only the unit test and CI; keep device checks as a short list, not eleven surfaces.

F4 [minor] Risk of touching many files (ChatHub, ChatActivity, Bubble, MainActivity, TeamUi, WebDevices, index.html, SettingsTool, Lite, ChatUsage, Sessions) in worktrees where 039/043 are in progress; conflict probability on ChatActivity/ChatHub is high. Another reason to take F1's reduced route.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - Use one display helper and the existing `switchLater` model slot. Show target effort levels read-only while queued. Removed pending effort storage, Auto and handover changes, the new hub edit path, kickoff changes and web stale-request tracking.

F2: accepted - Traced the idle switch through reset, refresh, per-agent catalogues, usage and Lite. A freshly opened sheet reads Codex. Already visible Claude `/compact` suggestions can survive because only text edits redraw them. Added the idle case first, a redraw on agent change and coverage for the delay after work ends.

F3: accepted - Kept the red/green JVM regression and CI as gates. Reduced device verification to two short smoke checks, pending in `verify.md` if unavailable.

F4: accepted - Confined changes to display and picker call sites plus the regression test. No changes to `ChatHub`, `Sessions`, `SettingsTool`, `Lite`, `ChatUsage` or features 039/043.

## Round 2 - Plan Reviewer (claude-sonnet-5-5)
Checked against code: `Models.effective/efforts/chip/shownModel` all read `s.backend`/`s.model` (Models.java:296, 365, 434, 449); `switchLater(ses, backend, model)` exists with the null-vs-"" semantics the plan relies on (ChatHub.java:1099-1106). A display-only session fed through those readers is a sound, small fix, and round 1's F1/F2/F4 are resolved.
F1 [minor] Display session must copy every field the readers use - `shownModel`/`efforts` also read `actualModel`, `effort`, `Lite` preference and `Auto.applies(session)` (chip). The plan lists these; make the helper's unit test also assert `Auto.applies` is false for the display session, and that the helper never leaks into `sessions.save`/hub calls (grep-check in verify). -> Add to test plan item 3.
F2 [minor] JVM test risk - `shownModel` calls `label`/`BuddyApp.str` on some branches; the plan already restricts to plain IDs absent from fixtures. If `label()` touches Android resources, the red assertion may crash instead of failing on the value. -> Confirm in the red run that the failure is the assertion (`claude-old` vs `codex-new`), not an exception; the plan says to record it, keep that.
F3 [minor] Surface count (ChatActivity, Bubble, MainActivity, TeamUi, WebDevices, index.html) is still wide for a bug fix, but each edit is a reader swap and the non-goals are respected. Accept; keep the Coder to reader swaps only, and drop any surface where the swap is not a one-liner, noting it in decisions.md.
VERDICT: APPROVE

# Verification: 044-agent-switch-models

| Done-when item | Evidence | Result |
|---|---|---|
| Regression before the fix | JDK 17 local JUnit harness, original production code at cd283f2. The idle control passed. `queuedModelReplacesRunningLabel` expected `codex-new` and got `claude-old` (2 tests, 1 failure). | Red as expected |
| Regression after the display fix | Same JUnit harness. The original two tests passed, then all four passed with replacement, cancellation, delayed application and effort coverage. | Pass |
| Android pickers | A temporary JVM check exercised the shared picker callbacks during a run, during the delay and after cancellation. Stale taps and repeat picks made no writes. The chip showed the queued model and effort edits stayed disabled while pending. | Pass |
| Paired web picker | Node syntax check and a temporary test of the page's picker functions with stubbed options and DOM. Checked all four combinations of running and pending, including the selected agent, model and explicit Default writes, and disabled effort buttons. | Pass |
| Saved choice and next run | Traced both send paths through `ChatHub.switchNow` (375, 449, 1131–1142). Android and web queue model picks through `switchLater` on the live session. A fresh `switchAgent` clears model, effort, actual model and context before saving. A non-null queued model overrides the switch result. `Helper.runFor` gets the resulting backend, resolved model and effort (871–874, 2519–2527). Display sessions never go to hub writes or saves. | Source trace |
| Broader local checks | JDK 17 harness passed 476 GitHub and 444 F-Droid tests. It uses Android stubs and skips `OnnxWakeEngineTest` and `WakeIdleTest` without ONNX Runtime. `bash linux/test/run.sh` passed 166 fixtures and runs. `bash tools/upstream-sync-test.sh` passed. | Pass |
| Gradle and CI | Both the focused Gradle test and the full build command in the plan stopped at SDK discovery. No Android SDK or NDK was installed. No PR or dispatch run was available for the existing web checkpoint. | Pending CI |
| Phone smoke checks | No device appeared in `adb devices`. Check that switching to Codex while idle hides a visible `/compact` suggestion and shows Codex models and effort. During a Claude run, queue Codex and confirm the next send uses the model picked in the bubble or paired web. | Pending |

VERDICT: PARTIAL

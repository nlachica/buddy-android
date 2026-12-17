# Verification: 044-agent-switch-models

| Done-when item | Evidence | Result |
|---|---|---|
| Regression before the fix | JDK 17 local JUnit harness, original production code at cd283f2. The idle control passed. `queuedModelReplacesRunningLabel` expected `codex-new` and got `claude-old` (2 tests, 1 failure). | Red as expected |
| Regression after the display fix | Same JUnit harness. The original two tests passed, then all four passed with replacement, cancellation, delayed application and effort coverage. | Pass |

VERDICT: PARTIAL

# Code review: 058-screen-off-background
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [major] The unlocked baseline can expose the real screen - plan.md:174-175 leaves the baseline chat free to follow Buddy's default instructions. McpServer.java:35-37,544 tells the agent to call `read_screen` before and after actions, and a successful launch repeats that advice (Tools.java:3456). On a fresh Lite chat the hidden display is empty, so that first read selects the unlocked physical screen (Tools.java:654-660,1397-1411). Even a hidden read can include an unrelated toast (Tools.java:1519-1520). Choosing a safe test app does not protect either source. -> Give run 1 the same explicit restriction as run 2. Tell the chat to call only `open_app <app>` once, skip all screen reads before and after it, and stop on either result. Leave the run pending if that restriction cannot be honored.

F2 [minor] The stop rule conflicts with the expected samples - plan.md:169-175,181-185,198-201 treats an unattended lit or unlocked phone as a reason to halt and expects every sample to show darkness and lock. Run 1 and the pre-lock sample of run 3 deliberately show the opposite. “Run nothing further” can also end the sequence on run 2's expected refusal. -> Apply the dark and locked requirement from intentional locking until pickup. End just the current run on the expected shared-power refusal, then recheck prerequisites before a separate run. Keep a full stop for unexpected power, lock or helper changes.

Reviewed `main...0c201ffb`. Both power guards retain their truth table and ordering. Helper version 14, display flags, shared-power detection, chat isolation and cleanup are unchanged. All four ShellPowerTest cases passed locally on Java 17. [CI run 50575041931](https://github.com/nlachica/buddy-android/actions/runs/50575041931) passed for that commit, including Android tests, APK builds and F-Droid reproducibility. No device actions were run. The S21 FE screen-off blocker remains documented.

VERDICT: REVISE

### Coder response (round 1)

F1: fixed. Run 1's prompt is now "call `open_app <app>` once, then stop" with no other tool and no screen read
before or after; if the chat can't be held to that, the run stays pending (plan.md, Runs).

F2: fixed. Dark and locked is required only from the intentional lock until pickup; the expected shared-power
refusal ends just that run, with prerequisites checked again before the next; unexpected screen, lock or helper
changes still stop everything (plan.md, Device checks).

Both are edits to the device-check text only, so no tests were rerun. verify.md needs no change: all runs stay pending.

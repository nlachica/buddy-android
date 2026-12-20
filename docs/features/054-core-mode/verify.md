# Verification for Core mode

| Requirement | Evidence | Result |
|---|---|---|
| 1. Voice entry, exit and ordinary routing | CoreModeTest covers commands and state transitions. GlassesLink invokes CoreMode.take before ordinary answers. | Pass in tests |
| 2. Direct turns and reply handling | CoreAppTest exercises scripted screens, reply selection and cutoff warnings. GlassesLinkTest and GlassesTargetTest cover routing. | Pass in tests |
| 3. Keep work content outside Buddy chats | CoreApp and CoreMode have no hub.send or sendGlasses call. Diagnostics record timing, errors and screen structure. Verify display isolation on device. | Partial |
| 4. Project and action safeguards | Driver requires navigation through Projects, the Core heading and scoped composer controls. These checks cannot distinguish a same-named project on another account. Confirm the account manually before any work turn. | Partial |
| 5–6. Failures and idle exit | CoreModeTest covers stale turns, consecutive failures and ten-minute idle expiry. | Pass in tests |
| 7. Build and guide | [Branch CI](https://github.com/nlachica/buddy-android/actions/runs/50554125166) passed helper-tests and apk at a42608d6. GUIDE documents operation and limits. Check the PR build separately. | Branch passed |

I reran the four focused suites with Java 17 against the existing local build (85 passed) and the glasses plugin tests (30 passed). Round 6 approved the code. Only review and verification notes changed after the tested commit.

Follow [the device checklist](plan.md#test-plan) after installation. Use a harmless example after confirming the work account. Check locked operation, real Claude controls, screen isolation and cleanup, speech, continuous conversation, long replies and latency. The 7–8 second target has no device measurement yet. Use voice to exit. Long press is unverified.

VERDICT: PARTIAL

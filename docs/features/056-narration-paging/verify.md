# Verification: 056-narration-paging

Coder evidence for the verifier. Android CI and the locked-phone checks are pending.

| Done-when item | Evidence | Result |
|---|---|---|
| Follow an existing reading | `GlassesTest`, `SpeechEngineTest` and `ReadQueueTest` exercise actual range dispatch, ordered text mapping, a 4,000-character split, watch refusal, manual routes, cancellation and missing ranges. `GlassesLinkTest` also checks the two caller sites in source. | Local JVM pass. Engine support and timing pending. |
| Preserve silent pages and privacy | `GlassesTest` covers tap takeover, stale versions, slow final draws, overlays, appends, privacy, expiry and pairing. `GlassesTargetTest` and `GlassesLinkTest` cover chat selection and approvals. | Local JVM pass. Physical interaction pending. |
| Tests, CI and guide | 170 tests passed in the eight focused JVM suites below. `node --test glasses/test/*.test.mjs` passed 31 tests. Setup, fallbacks and device checks are in `docs/GUIDE.md` and `glasses/README.md`. | Android CI pending, including helper, APK, Wear and F-Droid reproducibility checks. |

The local Java 17 harness compiled the affected classes against Android and watch stubs and ran JUnit 4 for
GlassesTest, GlassesAudioTest, GlassesTargetTest, GlassesLinkTest, ReadQueueTest, WatchVoiceTest, WebSocketTest
and SpeechEngineTest. The requested focused and full Gradle commands could not start on the default Java 21 runtime
(executable memory error). Both reached dependency resolution under Java 17 and stopped because the Android SDK
was missing.

After release, check the installed version and pairing, locked-phone visibility alongside notifications, wide text,
first and last lines, real-time page turns across a speech chunk, tap takeover, interruption, a card, reconnect and
expiry. Compare the engine and range summary with what was heard and seen. No device actions were taken.

VERDICT: PARTIAL

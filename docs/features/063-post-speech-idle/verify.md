# Verification: 063-post-speech-idle

| Done-when item | Evidence | Result |
|---|---|---|
| Final playback and interaction | Fake-clock tests cover split Hi Memo, typed phone speech, watch acknowledgement, missing ranges, delayed posts, manual turns, cards, pending reveal and empty idle at exactly 30 seconds. | Local pass |
| Ownership and fallback | Tests cover both listener orders, appends, replacement, stale events, privacy, re-pairing, stop, failed startup, watchdogs, cloud handoff and silent timing. | Local pass |
| Java and plugin regressions | 210 tests passed in Glasses, GlassesAudio, GlassesLink, GlassesTarget, ReadQueue, WatchVoice, ReadStream, SpeechEngine and WebSocket. All 46 tests passed with `node --test glasses/test/*.test.mjs`. | Local pass |
| Android build and CI | Local Gradle lacked the Android SDK. [Branch CI](https://github.com/nlachica/buddy-android/actions/runs/50602860081) passed both jobs at a770c1b7. Only review and verification notes followed. The verifier reran all 46 plugin tests successfully. | Pass |
| Physical blanking and audible timing | See [locked-phone checks](../../../glasses/README.md#locked-phone-checks). No live device actions taken. | Pending |

The broader Java 17 harness passed 753 tests including the focused suites. It uses Android and watch stubs,
omits an API 36 call in its temporary copy and excludes OnnxWakeEngineTest and WakeIdleTest. The first broad
run needed the existing Build and Log stubs for two unrelated native calls. The full Gradle task still needs CI.

After release, use the installed 0.1.2 plugin and **Phone** voice output. With the phone locked during
playback, compare the last audible word, the timing log and blanking for a long Hi Memo reply and typed
read-aloud. Phone ChatGPT and ElevenLabs playback retains 60 seconds and may outlast the display.
Check takeover, post-read page advance, approvals, interruption, silent replies, notes, wake and reconnect.
Restart Buddy, pair again and confirm no stale text, header or outline at idle.

Review F1 deferred as diagnostic only. An unbound reading can log 30s even though it did not change the deadline. Verify actual blanking against audible completion on hardware.

VERDICT: PARTIAL

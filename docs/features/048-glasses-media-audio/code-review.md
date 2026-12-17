# Code review: 048-glasses-media-audio
<!-- Rounds: "## Round N - Code Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Coder response (round N)" -->

## Round 1 - Code Reviewer (gpt-6.3-astra)

F1 [minor] A switch suppressed during speech can block the next reading - `GlassesAudio.java:95-105`, `GlassesAudioTest.java:158-168`. Extend the BUSY-to-OTHER test past three seconds while speaking. No switch was attempted, yet the timeout sets `failed`. Once speech stops, the next queued reading sees OTHER and skips the switch. This takes a route change during delayed TTS startup and another reading before session reset. That reading can stay on the other headset. -> Keep the timeout, but leave a switch deferred by speech eligible on the next silent ask. Extend the test through timeout, silence and one start/stop pair.

F2 [minor] The tool tells users to tap a plain-text result - `SettingsTool.java:405-406` returns the same “Tap to allow it” string as the clickable Settings row (`SetupActivity.java:1200-1203`). The tool result has no permission action. -> Give the shared message a destination, such as “In Buddy, open Settings → Voice → Audio device and tap the Nearby devices notice.”

F3 [minor] New sessions query devices before an unconditional cleanup - `AudioRoute.java:401` evaluates both `choices(a)` and `want(a)` on the main thread, enumerating communication devices twice and outputs once. `CallMode.before` ignores the result when `on` is false. -> Pass `on && indexOf(choices(a), want(a)) > 0` so a new session withdraws the request immediately.

Reviewed `main...e79c5596`. [CI on that commit](https://github.com/nlachica/buddy-android/actions/runs/50117024127) passed the helper checks, Android unit tests and both APK builds. The strings XML parsed. [Android 16 AudioService](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/services/core/java/com/android/server/audio/AudioService.java#6680) removes the calling PID’s mode request even when idle. The six device checks remain pending, including actual Hi Memo output with and without the Watch and live voice routing from the first word.

VERDICT: APPROVE

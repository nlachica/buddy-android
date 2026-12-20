# Research: 055-local-work-notice

2026-12-19 · Buddy fork at `1545a71b` (git rev-parse --short HEAD). Java paths below are relative to `app/src/main/java/app/buddy/assistant/`.

## Summary

- The application label resolves to “Buddy” and the English title begins with “Buddy”. A bridge displaying both would explain the repetition. MemoMind’s rendering order is unverified. See `app/src/main/AndroidManifest.xml:59`, `app/src/main/res/values/strings.xml:4,493`, `WorkNotice.java:90` and `brief.md:23–24`.
- A change to the running chat list can repost the progress notification even while another job continues. See `WorkNotice.java:48–77,88–99`. The exact ordering on the glasses is unverified.
- Progress and finished replies use separate builders on the same control channel. Muting the channel affects both. See `WorkNotice.java:88`, `KeepAwake.java:125–144`, `ControlIndicator.java:21`.
- Android’s [setLocalOnly](https://developer.android.com/reference/android/app/Notification.Builder#setLocalOnly(boolean)) is a per-notification bridging hint, available since API 20. Buddy’s minimum is 30 and compile SDK is 36 (`app/build.gradle.kts:18,22`).
- All 19 definitions of `work_title` include Buddy. Editing only the default leaves 18 translated overrides untouched (`rg -n 'name="work_title"' app/src/main/res`). Portuguese includes an article and Korean attaches a particle, so literal substring removal would damage grammar (`values-pt/strings.xml:453`, `values-ko/strings.xml:327`).

## Repo map

- `BuddyService.java:65,120–121,499–500` registers and removes the listener. `WorkNotice.java:73–99` cancels when empty and otherwise retains names, ongoing state, one-alert behavior, progress category, tap destination and Stop. `HiddenNotice.java:79–85` handles Stop.
- Other builders include pause (`AutoPause.java:180`), on-screen control (`ControlIndicator.java:111`), waiting cards (`Waiting.java:68,185`) and completion (`KeepAwake.java:125–144`, called from `ChatHub.java:2952`). None depends on the progress builder. The old title appears in `docs/GUIDE.md:193`.
- CI runs `./gradlew --no-daemon testGithubDebugUnitTest assembleGithubRelease assembleFdroidRelease :wear:assembleRelease :wear:testDebugUnitTest` (`.github/workflows/build.yml:70`). App unit tests use JUnit and JSON (`app/build.gradle.kts:100–110`). No existing WorkNotice test or local-only call was found by `rg 'WorkNotice|setLocalOnly' app/src/test` and `rg 'setLocalOnly' app/src/main/java`.

## Prior art

Android documents [FLAG_LOCAL_ONLY](https://developer.android.com/reference/android/app/Notification#FLAG_LOCAL_ONLY) for local display and [setOnlyAlertOnce](https://developer.android.com/reference/android/app/Notification.Builder#setOnlyAlertOnce(boolean)) for repeated alerts. The latter is already set on this notice (`WorkNotice.java:93`) and does not express a forwarding preference.

## Constraints and risks

The [Android contract](https://developer.android.com/reference/android/app/Notification.Builder#setLocalOnly(boolean)) recommends against forwarding to other devices generally. It cannot select MemoMind alone or force a third-party listener to comply. A device test must distinguish the posted flag from actual forwarding. With the phone locked and a second chat still working, check that the reply remains visible on the glasses, the phone still shows the remaining chat and working Stop action, and the progress notice disappears after the last job ends (`brief.md:17–24`, `WorkNotice.java:65–99`). No device test was performed.

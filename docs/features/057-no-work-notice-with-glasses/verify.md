# Verification: 057-no-work-notice-with-glasses

| Done-when item | Evidence | Result |
|---|---|---|
| WorkNotice posts nothing while the glasses are connected, posts again after | The four `Gate` tests in `WorkNoticeTest` (all 7 tests of the class pass, on-phone JDK 17 + JUnit 4). They cover the decision, not `GlassesBt`'s pending flag, timeout or Bluetooth callbacks. | PASS (on the phone) |
| Builds, tests pass, reproducible APK | On the phone: javac of the app sources against the API-35 `android.jar` with stub `R` and Play services, at commit ad6667ea's sources: compiles. JUnit: 667 run, 665 pass; 2 fail with `UnsatisfiedLinkError` on native Android methods (`BypassTest`, `Log.isLoggable`; `SettingsCoverageTest`, `SystemProperties.native_get`). `OnnxWakeEngineTest` and `WakeIdleTest` left out. This is not the Gradle build: CI-only, not run (nothing pushed). | PENDING (CI) |
| The reply stays on the glasses | Device check by Nicholas, below. | PENDING |

VERDICT: PARTIAL

## Device check after the release is installed

1. Glasses on and connected, phone locked, one chat working in the background. Say a Hi Memo request. The reply appears on the glasses and stays; *Working in the background* never shows on the glasses.
2. Glasses still connected: the phone's shade shows no *Working in the background* while a chat works; the bubble and Sessions screen show it and can stop it.
3. Switch the glasses off (or disconnect them in Bluetooth settings) while a chat works: the notice appears on the phone within a few seconds. Switch them on: it goes. Then the same with the phone's Bluetooth switched off and on again.
4. Right after the update installs with the glasses connected, `adb logcat -d -s BuddyGlassesBt` shows "asked" and then "glasses connected (N ms after asking)"; *Working in the background* did not show on the glasses.
5. If a reply is overwritten: before toggling anything, note the title of what covered it and the latest `BuddyGlassesBt` line (`adb logcat -d -s BuddyGlassesBt`). No "glasses connected" means the HEADSET signal or the Nearby devices permission; *Working in the background* while connected means the gate or wiring; another title is another notification (see the plan's open questions).

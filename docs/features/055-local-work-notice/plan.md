# Plan for 055-local-work-notice

## Goal

Keep the ongoing work notice, chat names and Stop on the phone. Ask Android to keep that notice off paired displays and remove the repeated app name from its title. Preserve delivery of replies, approvals, pause and control alerts. No channel changes, new settings, polling, plugin work or release in this design stage.

## Design

A bridge showing the app label “Buddy” followed by the current title “Buddy is working in the background” would explain the repetition. When one chat finishes while another continues, the updated chat list can cause the progress notice to be posted again. The order on MemoMind remains unverified.

Add `.setLocalOnly(true)` to the builder in `app/src/main/java/app/buddy/assistant/WorkNotice.java` beside `.setOngoing(true)`. This covers each update. Keep the ID, channel, alert behavior, navigation, Stop and cancellation unchanged. The completion builder in `KeepAwake.notifyEnded` stays independent. Muting their shared channel would hide replies too. The existing `setOnlyAlertOnce` controls repeat alerts and says nothing about forwarding.

## Steps

1. Change the single builder and only the `work_title` entry in `app/src/main/res/values*/strings.xml`. Use “Working in the background” in English and natural app-name-free equivalents in the 18 overrides. Review articles and particles per language. Update the matching paragraph in `docs/GUIDE.md` to explain the new title and advisory forwarding behavior.
2. Add `app/src/test/java/app/buddy/assistant/WorkNoticeTest.java` using the existing source/resource checks in `ChatScrollTest` and `BypassTest` as examples. No new runtime code or test dependencies.

## Test plan

- Check the progress builder for the flag, chat list, ongoing state and Stop action. Check completion, approval, pause and phone-control builders in `KeepAwake`, `Waiting`, `AutoPause` and `ControlIndicator` remain free of the flag. Verify the English text and check each defined work title for a repeated brand. Review the scoped diff and run `./gradlew --no-daemon testGithubDebugUnitTest` on a supported build host.
- After an authorized install, verify normal reply forwarding with a short, identifiable reply from a non-Glasses chat to isolate Android mirroring. Keep another harmless background chat running. With the phone locked, let the short chat finish. Verify the glasses show the reply without an immediate replacement by progress. Confirm the phone shows the shorter title and remaining chat. Use Stop and check the notice clears. If the baseline reply never appears, the forwarding test is inconclusive.
- Record Android flag behavior separately from actual glasses behavior in `verify.md`. Keep the device check pending and the verdict PARTIAL until observed. No device action during design.

## Risks

[Android treats local-only as a hint](https://developer.android.com/reference/android/app/Notification.Builder#setLocalOnly(boolean)). Other bridges may also suppress the progress notice. MemoMind may ignore it. If so, retain phone controls and consider a dedicated progress channel only after confirming a usable filtering option. Changing channels alone cannot force a bridge to filter.

## Open questions

None blocking design.

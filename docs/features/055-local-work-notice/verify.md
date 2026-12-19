# Verification: 055-local-work-notice

| Done-when item | Evidence | Result |
|---|---|---|
| Only WorkNotice requests local delivery | `WorkNoticeTest.onlyWorkNoticeRequestsLocalDelivery` checks the flag and scans the rest of the assistant Java package, including completion, approval, pause and control notifications. | PASS (source) |
| Short title, chat list and Stop | `workTitlesLeaveTheAppNameToAndroid` and `ongoingNoticeStillListsChatsAndOffersStop` passed. All 19 XML titles matched the English target and the translations in decisions.md. | PASS (source and resources) |
| Locked phone and paired displays | Android's local-only flag is advisory. Actual forwarding, the posted notification and Stop need the device check below. | PENDING |

The coder ran all three WorkNoticeTest checks directly with JDK 17 and JUnit 4.13.2 from the app module. The previous WorkNotice and resources failed the flag and title checks as expected.

WorkNotice.java compiled in isolation against a cached Android jar and previously compiled Buddy classes. The full Gradle test and release build stopped before running tasks because this host lacks an Android SDK. Branch CI is pending.

## Device check after an authorized install

1. With MemoMind mirroring enabled, lock the phone before a regular chat finishes with a distinctive short reply. Use a chat outside Glasses mode. If the reply never appears on the glasses, record the forwarding test as inconclusive.
2. Leave a second harmless chat working in the background. Repeat with a new short reply and lock the phone before it finishes. Check that the reply stays visible on MemoMind when the list of working chats changes.
3. Confirm the phone still shows *Working in the background* and the remaining chat. With a Wear OS watch connected, record whether it mirrors the notice and its **Stop** button. The watch app's own working status is separate.
4. Tap **Stop** on the phone. Confirm the remaining work ends and the notice clears.

VERDICT: PARTIAL

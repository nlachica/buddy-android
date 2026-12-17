# Plan review: 047-glasses-audio-first
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (gpt-6.3-astra)

F1 [major] The two-headset fix depends on an unverified call device - `plan.md:28-29,110,119-122` assumes MemoMind is selectable when Arctis is active. The evidence in `../039-glasses-app/research.md:47-48` lists Bluetooth profiles only. [AOSP BtHelper](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/audio/BtHelper.java#969) removes the previous SCO device when the active one changes. [AudioManager](https://developer.android.com/reference/android/media/AudioManager#setCommunicationDevice(android.media.AudioDeviceInfo)) can select only listed communication devices. If only Arctis appears, both paths run today's order and all proposed tests can pass with the original bug intact. -> First reproduce with Arctis connected last and check Buddy's existing device list. If MemoMind appears, explicitly pick it and verify sustained read aloud and live playback, then repeat under Auto for acceptance in both connection orders. If absent or ineffective, investigate a supported route or flag the platform limit for a scope decision. Keep done-when 1 open until demonstrated.

F2 [major] Short readings bypass the hold without the watch link - `plan.md:48-52,136-137` acknowledges a whole reply can miss the glasses. `Voice.java:724-727` calls `here()` directly when the link is absent, while `AudioRoute.java:348-367` only posts the route change. A warm engine can speak before selection even starts. The brief at `brief.md:39-40` has no GitHub-only exception. -> Send forced Auto glasses readings through the existing quiet queue in either build. With no link, `AudioRoute.target()` cannot choose Watch (`AudioRoute.java:134-136`). Leave ordinary no-link readings alone and test a short no-link reading waiting, starting once, and being cancelled.

F3 [major] A failed route can be retried immediately yet suppress a later working connection - `plan.md:30-35,54-61,86-90` returns the saved Auto value during a five-minute failure window. During dictation `AudioRoute.java:380-389` then selects the first matching SCO again, including the failed MemoMind if its A2DP output is listed. Conversely, polling stops at session end (`AudioRoute.java:641-662`), so switching the glasses off and back on between readings can go unseen and the next reply goes to Arctis for up to five minutes. -> Keep the failed key excluded from Auto's dictation candidates for the current session, clear it on observed removal or `finish()`, and retry on a fresh session. Test refusal and timeout with MemoMind first, Arctis second, then a new session with both present. The clock-only tests at `plan.md:113` miss both outcomes.

F4 [minor] A missing pick can display “auto → Auto” without glasses - `plan.md:96-98` uses the label of a listed target different from the saved pick. The empty target is itself listed as Auto (`AudioRoute.java:55-58,101-104`) and is returned for an away pick with a media headset. The Watch key also has its own worn-state wording (`SettingsTool.java:445-450`). -> Use the new label branch only for a nonempty, non-Watch device key. Test an away LS2 with an empty target and Arctis as the Android label, preserving the missing-device suffix.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - you were right, and it is worse than "unverified". I checked Nicholas's phone (Android 16) with both
headsets connected and the Arctis active: `dumpsys bluetooth_manager` shows MemoMind connected (Handsfree and AudioSink),
but `dumpsys audio` "Connected devices" and Buddy's own list (`buddy_settings audio_device`) have only the Arctis. The
round 1 design would have done nothing in the one case the brief is about. The plan now has a different mechanism: make the
glasses the phone's active headset with `BluetoothHeadset.startVoiceRecognition(glasses)` and stop it at once, then let
Auto run as it does today. That is public API, already used in `HeadsetMic`. In AOSP 16 it calls `setActiveDevice(device)`
(`HeadsetService.startVoiceRecognition`), the device stays active after the stop, and media follows
(`ActiveDeviceManager.handleHfpActiveDeviceChanged`, "Activate A2DP if needed"). Not yet seen on this Samsung phone, so
done-when 1 stays open until device checks 1-3 pass, in both connection orders. If the switch fails, today's order runs.

F2: accepted - while Buddy waits for the glasses, a reading goes through the existing quiet queue in either build. Ordinary
readings without a watch link still call `here()` directly. The tests you asked for are in the test plan.

F3: accepted - the five-minute window is gone, and so is the forced call link that needed it. The switch is tried for at most
3 s once per voice session, and `finish()` clears that, so a fresh session tries again. No key needs excluding from
dictation: Android lists only the active headset, so after a failed switch today's rule sees the Arctis and not the glasses.
Glasses that were off and come back are made active by Android itself.

F4: accepted - the new label branch is dropped, and `audioNow` is unchanged. Only its `android` label changes: the glasses'
name when Auto would switch to them. Your away-LS2 case is added as a test.

## Round 2 - Plan Reviewer (gpt-6.3-astra)

F1 [major] A listed output can release a short reply onto the wrong device - `plan.md:49-52,62-66` ends the wait as soon as MemoMind is a media output with SCO down. On Android 13+, `AudioRoute.java:91-117,134-136` uses the route for assistant speech even when it disagrees with the connected outputs. `AudioRouteTest.java:37` already covers a speaker route with A2DP connected. During the switch, a stale Arctis route lets `ReadQueue.java:183-189` start the entire reply there, and a speaker route can send it to Watch. -> When Android supplies a route, wait for MemoMind on the relevant playback route before releasing the reading, within the same timeout. Keep the connected-output fallback when no route is available. Test MemoMind listed with Arctis or speaker still routed, then MemoMind routed, and assert one playback with no watch lookup.

F2 [major] A failed start can leave Bluetooth voice recognition running - `plan.md:23-25,51-52` stops only on a true return. In [Android 16 HeadsetService](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/android16-release/android/app/src/com/android/bluetooth/hfp/HeadsetService.java#803), the audio-managed SCO path changes the active device, sets `mVoiceRecognitionStarted` and queues START at lines 803-828, then returns false at 865-871 if the new SCO device isn't listed yet. Media can become READY before the retry, leaving recognition active. Blind retries can also stop an existing recognition session (746-757). -> Distinguish a partial switch from an idle refusal. Check for an occupied link before starting, account for cleanup after a partial start and a failed stop, and verify recognition ends on success, cancellation and timeout. Test false followed by READY. If ownership cannot be established safely, use the alternative transfer path for that case.

F3 [major] Switching back to Auto can skip the switch for the whole call - `plan.md:40-52,89` treats an explicit pick as terminal AWAY until `finish()`. Start a live call on Speaker with both headsets connected and Arctis active, then select Auto. `VoiceBar.java:108-112` calls `use()`, which reuses the session (`AudioRoute.java:344-372`). The poll cannot finish while the call is on (`AudioRoute.java:645-656`), so Auto keeps Arctis. The same happens with consecutive Settings samples before the quiet tail expires (`SetupActivity.java:1186-1190`). -> Bypass the attempt while a pick is in effect and rearm it on entry to Auto. Test pick → Auto without an intervening `finish()`, preserving the one-time timeout for repeated checks under Auto.

F4 [minor] The new permission dependency is invisible in the setup instructions - `plan.md:47,93-97` silently treats denied Nearby devices access as absent glasses. `SetupState.java:132,147,157` offers this permission for Bluetooth event users, so a voice-only user can follow the guide and still get Arctis every time. -> Mention Nearby devices access in the Auto help and GUIDE, give the Android app-permissions path, and check denied and granted behavior.

F5 [minor] Settings can report a failed switch as successful - `plan.md:71-74` reports MemoMind whenever connected, even after timeout or when another call prevented the switch. `SettingsTool.java:403-406` and `SetupActivity.java:156-172` present that label as the current output. -> Keep the current route for “now” and describe the preference in the help text. Test both devices connected with the switch timed out and Arctis still routed.

VERDICT: REVISE

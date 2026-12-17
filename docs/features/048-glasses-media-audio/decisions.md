# Decisions: 048-glasses-media-audio
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-17 - The cause is a call-mode request Buddy never withdrew, not 047's switch
- Options: 047's voice-recognition switch; the ChatGPT voice's WebView; the wake word's microphone alone; a leftover request.
- Choice: the leftover request. `dumpsys audio` shows Buddy's request from 01:51:31 still in the mode owner stack, and
  Android (package=android) making it count again 0.5 s after the wake microphone opened. 04:03 shows the same without any
  call link. `dropMode()` skips the withdrawal when `getMode()` reads NORMAL, which it does while a request is idle.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Withdraw call mode at every session edge, without asking getMode()
- Options: only remove the `getMode()` condition; a `CallMode` class that also clears at session start and end and while Auto
  wants nothing; a wake microphone without VOICE_COMMUNICATION.
- Choice: the class. The log no longer shows whether AudioRoute or the live call's WebView made the request, and both share one
  request per process. `setMode(NORMAL)` only withdraws Buddy's own. A class with a port lets CI reproduce the bug.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Read aloud stays on the glasses' media link; the call link is for live voice and dictation
- Options: media link; the glasses' call link, which Nicholas also accepts.
- Choice: media. The failing reply did start on the glasses that way, and it needs no connection wait. The call device is listed
  once the glasses are connected and active, so today's rules already pick it, with its mic, when Buddy is in call mode.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - 047's switch stays, but never starts while a reading plays
- Options: remove it; keep it as is; keep it and start it only between readings.
- Choice: the third. It is still the way past another active headset, and opening a call link mid-reply interrupts the media link.
  This narrows 047's round 3 F1 (recheck at every reading): the recheck stays, only a start during playback goes.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The missing-permission line shows only to people who use the glasses
- Options: always when the permission is missing; only with a sign of MemoMind glasses; ask at startup.
- Choice: the second, with a tap that opens Android's dialog. Without the permission Buddy can't see paired devices, so the signs
  are Buddy's glasses switch, a Hi Memo key, or a listed MemoMind device.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Call mode is withdrawn inside use(), before any voice starts (plan review round 1 F1)
- Options: at session start and end plus in `reconcile()` on seeing mode 3 (the first plan); once when a live call ends; directly in
  `use()` before every voice start.
- Choice: `use()`, plus the session end. The reading starts as soon as `use()` returns, so a posted or polled withdrawal can be too
  late, and a request left by the WebView is neither owned nor visible. Skipped in a live call and while a connected device needs
  call mode. Replaces "at every session edge" above.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - No mute or hold of live voice while the glasses' call link connects (plan review round 1 F2)
- Options: mute or hold the voice until Android reports the glasses; keep 031's bound (up to 5 s of earpiece, then the speaker).
- Choice: keep 031's. 030 dropped the same mechanism because Nicholas wants it simple, muted words are lost, and Hi Memo replies
  don't use that link. Device check 3 measures it on the glasses.
- By: Planner (claude-fable-5-2); Nicholas may overrule

## 2026-12-17 - Also guard port.start() while speaking (plan review round 2 F1)
- Options: guard only the start of a new try (plan step 3); also the `start()` call inside a try under way.
- Choice: both. A wait begun while the phone's voice warmed up could otherwise open the call link once speech started. The
  wait still ends at 3 s; stop retries and the timeout are unchanged.
- By: Coder (claude-sonnet-5-5), from the plan reviewer's round 2 note

## 2026-12-17 - CallMode.clear() in a live call also forgets ownership
- Options: leave `own` as it was; set it false.
- Choice: false (as the plan's table says): the WebView owns the mode in a live call, so Buddy's request is no longer Buddy's to withdraw.
- By: Coder (claude-sonnet-5-5)

# Decisions: 047-glasses-audio-first
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-17 - Auto resolves to the glasses' call device, as if it were picked
- Options: a `glasses` argument on `pick()`; glasses-first rules inside `want` and `liveDevice`; one resolver
  (`chosen`) in front of all paths; `setPreferredDevice` on the glasses' media output.
- Choice: the resolver. The picked-device path already covers read aloud, dictation and live voice, and MemoMind's SDK
  documents this route for speech. With no glasses listed it returns the saved value, so today's order runs untouched.
  `setPreferredDevice` isn't available for Android's text-to-speech or the WebView voices.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Connected = on
- Options: a worn or awake signal from the glasses; the Bluetooth connection.
- Choice: the connection, as the brief allows. Research found no worn event on the phone side. The call link failing to
  connect within 5 s is the only extra check.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Read aloud keeps the media link when Android already plays on the glasses
- Options: always force the call link; force it only when Android would play somewhere else.
- Choice: only when needed (API 33+ can tell; on API 31-32 it is always forced). Glasses alone work through Android's
  routing today, with better sound and no connection wait. If the media link turns out silent, delete this exception.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - A reading waits for the glasses' call link, at most 5 s (differs from 031's "no playback hold")
- Options: no hold, as 031 chose for a picked headset; a hold inside `Voice`; one more condition in ReadQueue's existing wait.
- Choice: ReadQueue's wait. Without it a short reply plays on the earpiece while the link connects and never reaches the
  glasses. 031 refused a hold because it needed code in four classes; this is one condition. Only for glasses that Auto
  forced; picked headsets and the F-Droid build are unchanged.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - A failed glasses link puts Auto back on today's order for 5 minutes
- Options: refuse for the session (each new reply waits 5 s again); refuse until the glasses disconnect (one hiccup
  disables them unseen); a time window, ended early when they leave the device list.
- Choice: the window, for read aloud and dictation. Live voice keeps 030/031's own refusal rule.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - An explicit pick still beats the glasses
- Options: glasses first always; glasses first only under Auto, or while the picked device is away.
- Choice: the second. The brief asks for Auto's list, and 016 makes an away pick behave as Auto.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Make the glasses the phone's active headset (replaces "Auto resolves to the glasses' call device")
- Options: resolve Auto to the glasses' call device; a short `startVoiceRecognition(glasses)` and stop, then today's Auto;
  `MediaRouter2` with the extra `BLUETOOTH_SCAN` permission; switching as soon as a headset connects.
- Choice: the short voice recognition. On Nicholas's phone, with the Arctis active, Android doesn't list the glasses to apps
  at all, so the first option can't work (plan review round 1, F1). The call is public and already used in `HeadsetMic`; AOSP
  16 keeps the device active afterwards and moves media to it. Not yet proven on this phone.
- This also drops three earlier decisions: "Read aloud keeps the media link when Android already plays on the glasses"
  (it now always uses it), "A failed glasses link puts Auto back on today's order for 5 minutes" (now one 3 s try per voice
  session, F3), and the 5 s hold (now 3 s).
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Readings wait for the switch in both builds
- Options: only with the watch link (github build); both, through the existing quiet queue.
- Choice: both. The brief has no exception for F-Droid, and it is one condition in `Voice.speak` (F2). Readings that don't
  wait for the glasses keep today's path.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The glasses stay the active headset after Buddy's voice (assumed, ask Nicholas)
- Options: stay; switch back to the previous headset after each voice session.
- Choice: stay, as the plan's assumption, because it is simplest and avoids two switches per reply. Music and calls move too.
- By: Planner (claude-fable-5-2), pending Nicholas

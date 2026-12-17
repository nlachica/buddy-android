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

## 2026-12-17 - Every start of voice recognition is stopped in the same check
- Options: stop only after a true start; always stop; use `MediaRouter2` when the result is unclear.
- Choice: always stop. In AOSP 16 a false start can still have begun, and stopping one that didn't begin does nothing. The
  stop's result also shows whether the switch was accepted. (Plan review round 2, F2.)
- By: Planner (claude-fable-5-2)

## 2026-12-17 - The wait ends on Android's route, not on the device list
- Options: the glasses are a connected output; Android's routed output for Buddy's voice is the glasses.
- Choice: the route, where Android gives one outside call mode (13+); else the connected outputs. A listed headset isn't yet
  the one that plays. (Round 2, F1.)
- By: Planner (claude-fable-5-2)

## 2026-12-17 - A pick resets the try, and Buddy gives up its own call link first
- Options: one try per voice session whatever is picked; a new try each time Auto comes back into effect.
- Choice: the second, so a live call switched to Auto reaches the glasses. If Buddy holds another headset's call link, the voice
  goes to the speaker during the switch, never the earpiece. (Round 2, F3.)
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Settings' "now" stays the current route
- Options: name the glasses whenever they are connected; leave "now" alone and put the preference in the help text.
- Choice: the second, so a failed switch isn't shown as working. (Round 2, F5.)
- By: Planner (claude-fable-5-2)

## 2026-12-17 orchestrator: plan loop ended without APPROVE (round 3, 3 majors)

Accepted the plan with round 3's three findings as binding changes for the coder:
- F1: never treat READY/AWAY as final for the session; recheck the glasses route at the start of every queued
  reading (a headset connected later must not take over while the glasses are connected).
- F2: never play a live call on the phone speaker as an intermediate step when switching to the glasses; keep the
  current device until the glasses route is ready, or mute local playback during the switch.
- F3: quiet=true whenever the watch link is absent (stale "watch" key); test that exact case.
Nicholas's question (stay on glasses vs go back after each reply): no answer in 5 min; went with the plan's
recommendation, **stay on the glasses**. He can change it later.

## 2026-12-17 - Round 3 changes as built (Coder, claude-sonnet-5-5)
- F1: `waiting()` asks `state()` on every call. READY and AWAY end the try and clear a failed one, so a headset that
  connects later is met by the next ask (each queued reading asks through `phoneBusy`). Only a timeout stays latched, until
  READY, AWAY, a pick or `reset()` (end of the voice session).
- F2: no speaker step. While a headset's call link is in use (`isAudioConnected`, Buddy's own included) the state is BUSY:
  nothing is touched and the current device keeps playing. If the link doesn't close within 3 s the try fails and today's
  order stays. So a live call already on the Arctis or Watch is not moved to the glasses by switching to Auto (device check 8
  now expects that; a call on the speaker does move). Plan text on "the gate first applies the speaker" is dropped.
- F3: `WatchVoice.quiet(link, saved)` = `!link || !"watch".equals(saved)`; `Voice.speak` uses it, so a stale watch key with no
  link is quiet and never reaches `find`.
- READY is checked before BUSY: if Android already plays on the glasses nothing waits, even with a call link up.
- Tests and the Android build are CI-only: `javac` doesn't start on this phone (PaX), and there is no Gradle here.

## 2026-12-17 - Code review round 1 (Coder, claude-sonnet-5-5)
- F1: the release of Buddy's old route sits in `reconcile`'s wait branch, not in `GlassesAudio`, because `applied`, `other` and
  the live rule are AudioRoute's. It runs only when Auto wants nothing, so a pick, a live call and another app's call are untouched.
- F2: `reset()` never keeps `dangling`; a stop that failed twice is given up, since a late stop can cut another session.
- F3: a rejected proxy request reads as AWAY (no wait), and is asked again on the next check.

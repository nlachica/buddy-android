# Plan: 047-glasses-audio-first

`J` = `app/src/main/java/app/buddy/assistant`. Line numbers are from `b743769`. Rewritten after plan review round 1.

## Goal

With **Audio device = Auto**, connected MemoMind glasses are first: read aloud (including 046's Hi Memo replies), live
voice and dictation go to them, ahead of any other headset, the Galaxy Watch and the speaker. Done when: (1) with the
glasses and another Bluetooth headset connected, read aloud and live voice play on the glasses; (2) with the glasses
disconnected, behaviour is identical to today, with tests on the pick order; (3) unit tests for the new order, CI green.

Non-goals: a worn or awake signal (none reaches the phone, so connected = on); a user-editable order; changes to a pick
that is in effect; moving a live call that already plays on the watch when the glasses connect mid-call (031 R3 F3);
Android 11 and older; a version bump or release.

## Design

**What the phone showed (2026-12-17, Android 16, both connected, Arctis active).** Android keeps one *active* Bluetooth
headset and tells apps only about that one. MemoMind is connected for calls and media, yet is missing from
`getAvailableCommunicationDevices()` and `getDevices()`. So Buddy can't pick the glasses until they are the active headset.

**So Buddy makes them the active headset, and the rest of Auto stays as it is.** When Buddy's voice starts under Auto and
the glasses are connected but not active, it calls `BluetoothHeadset.startVoiceRecognition(glasses)` and, when that returns
true, `stopVoiceRecognition(glasses)` at once. In AOSP 16 the first call runs `setActiveDevice(glasses)`, the stop doesn't
undo it, and Android then makes the same device active for media. Today's rules now see the glasses as the only Bluetooth headset:

| Path | What then happens, with today's code |
|---|---|
| Read aloud | `pick()` returns "" (a headset is connected); Android plays on the glasses' media link, not call quality |
| Live voice | `liveDevice()` finds the glasses' call link |
| Dictation | `want()` finds the glasses' call link while capturing |
| Galaxy Watch | not asked, as with any headset |

`pick()`, `livePick()`, `liveDevice()`, `liveAttempt()`, both `want()`s and 033's worn rule are unchanged.

**New file `J/GlassesAudio.java`**: the small state machine, with Android behind a `Port` (as in `Worn`), so it is
unit-tested. Main thread.

```java
/** Once per voice session: start the switch if the glasses need it. True while the voice should wait for it. */
boolean waiting()
void reset()          // AudioRoute.finish(): the next session may try again
interface Port { int state(); boolean activate(); long now(); void log(String line); }
```

- `state()` is one of:
  - `AWAY`: no MemoMind device connected, no Nearby devices permission, Bluetooth off, or a pick is in effect.
  - `PENDING`: Android's headset service hasn't answered yet.
  - `OTHER`: the glasses are connected but not among the media outputs, or their call link is still closing.
  - `READY`: they are a `headset()`-type output and their call link is down.
- `waiting()` ends the try on `AWAY` or `READY`, or after `SWITCH_MS` = 3 s (logged as failed). On `OTHER` it calls
  `activate()` until that returns true once. Android's own log text for a false return is "please try again".
- A session that began in a call or another app's call mode never switches: `activate()` would cut that app's audio. This is
  `AudioRoute`'s existing `other` latch, or `getMode()` when no session is on yet.
- Glasses are recognised by `BluetoothDevice.getName()` starting with `MemoMind`, ignoring case. Nothing is asked of the
  headset service unless such a device is paired, so other users see no change. The service connection is kept open, so
  later checks are instant, and "paired but off" doesn't delay a reading.
- "Auto is in effect": the saved device is empty or not in `choices()`. Picking the glasses by hand also starts working
  while another headset is active: the pick is away, so Auto switches, and then the pick is listed.

**Where it is asked**
- `AudioRoute.reconcile()` returns early while `waiting()`, after its `sawLive` line. So neither live voice nor dictation
  opens the Arctis' call link first, which would make the switch fail. `use()` and the 300 ms poll already call it.
- `ReadQueue`'s existing wait: `WatchVoice.Phone.phoneBusy()` becomes `Voice.phoneSpeaking() || AudioRoute.waiting(app)`.
- `Voice.speak()` takes the queue when there is a watch link (today), **or `AudioRoute.waiting(c)`, or the queue is already
  active**. With no watch link the queue can only end in the phone's own path, so F-Droid short replies wait too, in order.
- `HeadsetMic` (a headset button, or the glasses' button) starts the first connected headset's microphone, which can be the
  Arctis, and would collide with the switch. When Auto is in effect on Android 12+ and the glasses are in its connected
  list, it does nothing: `AudioRoute` brings up their microphone.

**Fallback.** If the switch isn't done in 3 s, the voice starts under today's order. The next voice session tries again.

**What Settings shows.** `androidNow()` returns the glasses' name when Auto is in effect and they are connected, so both
Settings and `buddy_settings` name them. `audioNow()` itself doesn't change.

Alternatives considered:
- Round 1's design (resolve Auto to the glasses' call device): that device isn't listed, so it can't work.
- `BluetoothHeadset.setActiveDevice` / `BluetoothA2dp.setActiveDevice`: not open to ordinary apps.
- `MediaRouter2` transfer to the glasses' route: needs one more permission (`BLUETOOTH_SCAN`). Next to try if the switch
  doesn't work on this phone.
- Switching when a headset connects instead of when Buddy speaks: takes music away when Buddy has nothing to say.

## Steps

1. **Merge `origin/main`** into the branch (046: `GlassesLink` speaks Hi Memo replies). No conflict expected.
2. **`J/GlassesAudio.java`** and `GlassesAudioTest.java`: `waiting()`, `reset()`, `Port`, and the pure name match
   `glasses(String name)`. No callers yet.
3. **Android side and routing** (`J/GlassesAudio.java` port, `J/AudioRoute.java`): `AudioRoute.auto(c)` and
   `AudioRoute.waiting(c)` (API 31+, else false), the gate in `reconcile()`, `reset()` in `finish()`, and
   `Log.i("BuddyAudio", ...)` for "glasses active after N ms" and "glasses switch failed". Update the class header's order.
4. **Hold readings** (`J/WatchVoice.java` `phoneBusy`, `J/Voice.java` `speak`, `ReadQueueTest.java`).
5. **`J/HeadsetMic.java`**: leave the glasses to `AudioRoute`, as above.
6. **Display**: `androidNow()`; `setup_audio_device_info` and `_watch` in `strings.xml`; the `auto` sentence in
   `SettingsTool`'s `allowed()`; `AudioRouteTest`.
7. **Docs**: README's "Audio device Auto" bullet (`README.md:127`): the new order, connected = on, the 3 s fallback, and that
   other apps' sound moves to the glasses too. `docs/GUIDE.md:125`: Auto now chooses the glasses; pick another device to keep
   the voice off them.

## Test plan

Unit tests run in CI only (no Gradle on the phone).

| Done-when | Proof |
|---|---|
| 1: the switch | `GlassesAudioTest`: `OTHER` activates and waits until `READY`; a refused `activate()` is tried again on the next check, an accepted one isn't repeated; `PENDING` waits without activating; 2999 ms still waits, 3000 ms gives up; after giving up, the same session doesn't try again, and after `reset()` it does |
| 1: order after the switch | `AudioRouteTest` with `MemoMind One-DFB3` as the only Bluetooth device, plus the Watch: `pick`/`livePick` give "", `liveDevice` and capturing `want` give the glasses' call link |
| 1: short readings, both builds | `ReadQueueTest`, quiet with `watchWins` false: a reading waits while busy, starts once, keeps order; Stop during the wait drops it (add only what isn't covered) |
| 2: identical without glasses | `GlassesAudioTest`: `AWAY` never waits or activates. Every existing `AudioRouteTest` and `ReadQueueTest` case passes unedited |
| 2: fallback | After a failed switch only the Arctis is listed: `liveDevice` and capturing `want` give the Arctis |
| Name match | `MemoMind One-DFB3`, another suffix and lower case match; `My MemoMind`, empty and null don't |
| Settings text | `audioNow` for an away LS2 with target "" and the Arctis as Android's label: `auto → Arctis Pro Wireless (LS2 isn't connected)` |
| 3 | `gh pr checks`: every check green, both flavors |

**Device checks, pending for verify.md** (need the released app and Nicholas's ears; `VERDICT: PARTIAL` until done). Done-when 1
is not met until 1-3 pass. Evidence: `logcat -s BuddyAudio`, `HFS-setActiveDevice` in `dumpsys bluetooth_manager`,
"Connected devices" in `dumpsys audio`, and the live call log.
1. Glasses connected first, Arctis last (the failing case), Auto: the Settings voice sample and a short Hi Memo reply play
   whole on the glasses. Note the switch time.
2. The same setup, with the Arctis made active again: a live voice call plays on the glasses, from start to end.
3. Arctis first, glasses last: 1 and 2 again.
4. The same setup as 1: dictate a phrase and note whether the glasses' microphone was used.
5. Music playing on the Arctis when a reply comes: where does it continue?
6. Glasses folded or in the case: do they stay connected?
7. Glasses off: Arctis, then the worn watch, then the speaker, as today.

## Risks

1. **Samsung may not follow AOSP here.** The switch is read from Android's source, not yet seen on this phone. If it fails,
   Auto behaves as today, after up to 3 s of waiting at the start of each voice session while glasses and another headset are
   both connected. Device check 1 decides; next to try is `MediaRouter2`.
2. **All sound moves, not only Buddy's.** Music and phone calls follow the active headset and stay on the glasses until
   another headset is chosen or reconnects. See the question below.
3. **Connected but not worn.** If the glasses stay connected in their case, speech plays there unheard. The way out is
   picking another device.
4. **The glasses' media link is unproven by ear.** Their call link is proven: Android opened it on 2026-12-16 at 18:58. If
   media is silent on them, read aloud needs the call link, which is a small follow-up once they are active.
5. **The glasses see a brief voice request** on each switch and might beep or show something. Only when they weren't active.
6. **A live call that connects in under 3 s while the switch is failing** can start on the earpiece until the wait ends.

## Open questions

None for the Researcher. The one unknown (risk 1) needs the device.

## Questions for Nicholas

1. When Buddy speaks on the glasses while another headset is connected, Android moves *all* sound to the glasses, music and
   phone calls too. What should happen when Buddy is done?
   - **Stay on the glasses (recommended):** simplest, and the next reply starts without a wait. To go back, choose the
     headset in Android's sound panel; Buddy's next reply moves it again.
   - **Go back to the other headset each time:** music returns to it, but every reply pays the switch twice, and the headset
     may beep each time.

---
type: brief
feature: 048-glasses-media-audio
created: 2026-12-17
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 048-glasses-media-audio

## Ask (verbatim, never edit)
It still spoke through earpiece I think. I just tested

## Goal

Nicholas (2026-12-17 10:23, on 2.9.0-fork.7): "It still spoke through earpiece I think. I just tested" (Hi Memo,
"what time is it", glasses on). Earlier (04:03) the same. Make Hi Memo replies (and Buddy's read aloud with Audio
device = Auto while MemoMind glasses are connected) play **on the glasses**, never on the phone earpiece.

## Diagnosis (orchestrator, from logcat on the phone)

- 046: GlassesLink$Phone.onMessage → Voice.speak → ReadQueue → WatchVoice$Phone.here → Voice.here →
  CodexSpeech.speak (ChatGPT voice in a WebView). Speaking does happen.
- 047 GlassesAudio makes the glasses the active headset with startVoiceRecognition/stopVoiceRecognition. Log tag
  BuddyAudio: "glasses active after 307/3454/1156/2406/883 ms", five times during one 17 s reply.
- Right then: AS.AudioService "mode successfully set to 3" (MODE_IN_COMMUNICATION), "callguard: mode(3),
  pid(<Buddy>)" every ~1.2 s, MicModeManager "setCommunicationDevice() deviceType: 1" (EARPIECE) repeatedly.
  APM: Buddy's stream 3 output started on BLUETOOTH_A2DP, then moved to EARPIECE (prev BLUETOOTH_SCO_HEADSET) when
  the SCO link closed. Mode back to 0 only at 10:23:29, after the reply.
- At 04:03 the first playback also began on A2DP and moved to EARPIECE ~0.5 s later, same pattern.
- Buddy lacked BLUETOOTH_CONNECT (Nearby devices) until 2026-12-17 ~10:20; granted with pm grant. Both tests
  failed anyway; the second with the permission granted.
- Bluetooth: glasses "MemoMind One-DFB3" BR/EDR, AudioSink(A2DP)+Handsfree; also connected Galaxy Watch4
  (AudioSource, Handsfree). Android's getAvailableCommunicationDevices offers only the phone's two (no glasses SCO).
- STREAM_MUSIC volume on bt_a2dp is 7/15; route for music is bt_a2dp.

## Wanted

- Read aloud on the glasses goes as media over A2DP; no MODE_IN_COMMUNICATION and no SCO/voice-recognition link for
  it. If the voice-recognition trick is the only way to make the glasses the active A2DP device, find another
  (e.g. BluetoothA2dp setActiveDevice is hidden; AudioTrack/MediaPlayer setPreferredDevice to the glasses' A2DP
  AudioDeviceInfo; AudioManager.setPreferredDeviceForStrategy is system-only) or drop the "beat Arctis" part and
  rely on Android's A2DP routing when only the glasses are a sink. Simplest working option wins.
- Whatever path is chosen must never leave the phone in communication mode with the earpiece after Buddy's link
  closes (a guard: if Buddy set the mode, restore MODE_NORMAL right after).
- The ChatGPT voice (CodexSpeech WebView): check it doesn't itself switch to communication mode for playback.
- Missing Nearby devices permission: say so in the audio_device setting text / ask for it, instead of silently
  skipping the glasses.

## Done when

- With glasses connected (and with/without the Watch), a Hi Memo reply plays in the glasses; logcat shows no
  mode 3 and no EARPIECE for Buddy's playback. Unit tests for the new rules; CI green.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

- 2026-12-17 (Nicholas): "Even in call mode it should've just used the glasses for audio and mic tho". So the
  call path is also acceptable, and wanted for the mic: when Buddy is in communication mode with the glasses
  connected, the communication device must be the glasses' Handsfree/SCO (voice and mic on the glasses), never the
  earpiece. Research why getAvailableCommunicationDevices didn't list the glasses (nor the Watch's Handsfree) even
  with BLUETOOTH_CONNECT granted, and how to get the glasses' SCO device (e.g. it appears only once HFP is the
  active headset or SCO is up; TYPE_BLUETOOTH_SCO in getDevices outputs). Pick whichever path (media A2DP or the
  glasses' call link) reliably puts the reply in the glasses; the mic on the glasses is a plus.

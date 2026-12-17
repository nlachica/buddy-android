---
type: brief
feature: 039-glasses-app
created: 2026-12-16
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 039-glasses-app

## Ask (verbatim, never edit)
Build a Buddy app on the MemoMind glasses: Buddy's replies and status on the glasses display, a tap or head gesture on the glasses starts talking to Buddy, later nod/shake to answer approval cards. Install it through the app's Developer Workbench from Buddy's Linux on the phone (no computer). Nicholas: 'Yeah start it.'

## Goal
Nicholas's MemoMind One glasses (app com.memomind.ai.aphrodite, Developer Workbench access granted 2026-12-16)
become a front end for Buddy. A MemoMind plugin (phone web plugin .mmpkg and/or glasses .gmp; SDK at
github.com/memomind-open/plugin-open-platform) shows Buddy's state (listening / thinking / waiting for approval) and
the short reply text on the glasses HUD, and a glasses input (tap or head gesture) starts a voice turn with Buddy
(same as saying the wake word). Buddy side: the smallest fork change that lets the plugin talk to Buddy locally
(e.g. a localhost endpoint/event stream), reusing existing voice/assistant paths. Install path without a computer:
a small server in Buddy's Linux speaking the documented MMAPP/1 LAN-install protocol
(PhoneSDK/docs/web-plugin/lan-install.md); the Workbench scan page accepts a manually entered IP:port.
Glasses already work as a Bluetooth headset for audio, so speech in/out stays on Buddy's existing voice stack.

## Non-goals
- Nod/shake to approve cards: phase 2, only design the event path so it can be added.
- Running speech recognition on the glasses or in the plugin.
- Replacing MemoMind's own Memo AI or the native Memo Agent (both stay as they are).
- The 'Hey Hub' wake word (feature 040).

## Done when
- [ ] A plugin package builds on the phone (Buddy's Linux, no computer) from sources in this repo, with a script.
- [ ] A script in Buddy's Linux serves it over MMAPP/1, and the steps to import it in Developer Workbench are written down.
- [ ] With the plugin running, Buddy's status and reply text appear on the HUD (tested in unit tests for the Buddy
      side and the plugin's logic; on-glasses check is a post-release check by Nicholas).
- [ ] A glasses tap or gesture starts a Buddy voice turn (unit-tested event path; on-glasses check post-release).
- [ ] The local endpoint accepts only local connections and needs a token; it is off unless a setting enables it,
      and the setting is reachable via buddy_settings.
- [ ] CI green; GUIDE has a short section on the glasses app.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->
- 2026-12-16 (orchestrator, see decisions.md): install goes through MemoMind Desktop Studio on the Mac (MemoMind ownership check); the phone-side MMAPP/1 server is dropped.

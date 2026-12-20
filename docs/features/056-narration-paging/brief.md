---
type: brief
feature: 056-narration-paging
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 056-narration-paging

## Ask (verbatim, never edit)
Ok so it goes until "hopefully, you..." then the rest is all cut off. What’s the best simplest way to have it display way more? Or even maybe have it scroll down as it narrates or something?

Ok yeah do that

## Goal
Nicholas accepted automatic page turns synced to narration and manual taps for silent reading. Use the existing MemoMind Buddy display plugin and the dedicated Glasses chat (typed replies too). A locked-phone notification only showed the first few words even after 055 prevented interruption. Prefer the smallest native change, with the installed 0.1.1 protocol if possible. Buddy glasses switch is on. Actual plugin version and pairing unverified.

## Non-goals
No notification spam, new app, extra audio, automatic narration of silent typed text, expanded chat access or changes to Core, approvals or phone notification behavior. No remote work data, phone manipulation, publishing or installs by stage agents.

## Done when
- [ ] Narrated long Glasses replies advance at speech boundaries using real playback progress where supported. Check actual Hi Memo and plugin voice paths, differences between spoken and displayed text, TTS chunking, long replies and missing progress events. Preserve manual paging without progress.
- [ ] Silent/typed replies stay tap-to-page. Manual interaction, stale taps, overlays, interrupted/replaced speech, timeout and reconnect cannot expose unrelated replies, jump pages incorrectly or open the mic accidentally. Maintain legacy compatibility and privacy.
- [ ] Focused regression tests, plugin tests and Android CI pass. Guide documents pairing/version, supported routes, fallback and locked-phone device checks. Real fit, narration timing and display visibility remain pending until observed.

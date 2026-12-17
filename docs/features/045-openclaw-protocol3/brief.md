---
type: brief
feature: 045-openclaw-protocol3
created: 2026-12-16
skipped_stages: [research, plan-review]   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 045-openclaw-protocol3

## Ask (verbatim, never edit)
Follow-up to 043 (Nicholas: 'Could I do hi memo, then say something else to use buddy' / 'Yeah let's do it'): the real MemoMind app's OpenClaw handshake is refused by Buddy.

## Goal
On the real phone (2026-12-16 21:35) MemoMind's OpenClaw "Test Connection" fails: Buddy's log shows
`connect token=true deviceToken=false password=false device=true role=node range=3-3 refused protocol`. The key is
right; the app speaks OpenClaw protocol 3 only, as role `node`. Buddy's gateway (GlassesLink.connect) accepts only
protocol 4. Make the handshake succeed for this app, and keep everything else 043 does.

## Non-goals
Node commands (`node.invoke`), pairing/device tokens, any other 043 behaviour change.

## Done when
- [ ] A connect with minProtocol=maxProtocol=3 (role node, valid key) gets hello-ok with `protocol: 3`; 4-4 still gets 4;
  a range that includes both gets the highest (4); a range with neither (e.g. 5-5 or 1-2) is still refused.
- [ ] Wrong key still refused as before.
- [ ] Unit tests in GlassesLinkTest cover these; CI green.

## Clarifications
<!-- Nicholas's later answers, dated, appended -->

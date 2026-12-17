# Plan: 045-openclaw-protocol3
<!-- Planner writes: Goal, Design, Steps, Test plan, Risks, Open questions -->

## Plan (orchestrator, small fix; research and plan review skipped)
1. `GlassesLink.connect`: supported protocols are 3 and 4. Pick `chosen = highest of {4,3} within [min,max]`; refuse
   with "protocol mismatch" only when neither is in range. Send `"protocol", chosen` in hello-ok. Keep the log line
   (it prints the range and accepted/refused). No other changes.
2. `GlassesLinkTest`: a connect with range 3-3, role node, valid key → hello-ok protocol 3; 3-4 → 4; 5-5 → refused;
   existing tests unchanged.
3. `decisions.md`: one line with the phone log above as the evidence.

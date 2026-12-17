# Decisions: 045-openclaw-protocol3
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - Accept OpenClaw protocol 3 as well as 4
- Options: keep 4 only; accept 3 and 4 and answer with the highest in the client's range.
- Choice: accept both, answer with the highest in range, refuse only when neither is in range. Evidence, phone log
  2026-12-16 21:35 from MemoMind "Test Connection": `connect token=true deviceToken=false password=false device=true
  role=node range=3-3 refused protocol`. Existing test case 3-3 (expected refused) now expects hello-ok protocol 3; the
  refused cases are 5-5 and 1-2.
- By: orchestrator plan, Coder (sonnet-5-5)

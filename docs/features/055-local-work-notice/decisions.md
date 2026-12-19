# Decisions: 055-local-work-notice
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Limit the forwarding hint to progress
- Options considered were a per-notification hint, a separate channel and muting the existing channel.
- The planner chose the native hint on WorkNotice. It preserves the phone Stop action and existing reply channel with no migration. MemoMind support needs a device check.

## 2026-12-19 - Keep the app name in the label
- Options considered were an English-only change, editing each title and stripping the name at runtime.
- The planner chose to update only work_title in each locale. All 19 definitions contain Buddy and some need different grammar when the subject is removed.

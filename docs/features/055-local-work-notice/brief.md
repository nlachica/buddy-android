---
type: brief
feature: 055-local-work-notice
created: 2026-12-19
skipped_stages: []   # e.g. [research, plan-review] for small tasks; never code-review or verify
---
# Brief: 055-local-work-notice

## Ask (verbatim, never edit)
Too be specific it says "buddy buddy is working in the background". And yeah devise the best yagni simple solution for this. Also why does it say buddy buddy

## Goal
MemoMind briefly shows a reply then shows the ongoing background status again as other chats keep working. Keep that status and its Stop action on Android while asking bridges to leave it on the phone. Avoid repeating the app name in the title. Use the smallest native change.

## Non-goals
No new settings, polling, scheduling, notification suppression on the phone, plugin changes or channel migration. No pushes, installs or releases in the design stage.

## Done when
- [ ] Only WorkNotice opts out of bridging using Android setLocalOnly(true). Completion, approvals, pause and phone control alerts are unaffected.
- [ ] The English status title reads "Working in the background" with the chat list and Stop retained. Check localized resources and avoid unrelated translation churn.
- [ ] Verify with focused regression coverage and provide a locked-phone test with another chat still working. Document that Android offers a hint and MemoMind behavior must be verified. Consider separate channel only if the device ignores it.

## Clarifications
Nicholas reported "buddy buddy is working in the background". Android app label Buddy and the existing work_title explain the likely duplication. The working and completion messages currently share the control channel. Source https://developer.android.com/reference/android/app/Notification.Builder#setLocalOnly(boolean)

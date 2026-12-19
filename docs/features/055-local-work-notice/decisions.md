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

## 2026-12-19 - Localized work titles (plan review F3)
- The coder chose standalone status text for each override. This removes the Portuguese article and the Japanese and Korean subject particles along with the app name.

| Resource suffix | `work_title` |
|---|---|
| ar | يعمل في الخلفية |
| de | Arbeitet im Hintergrund |
| es | Trabajando en segundo plano |
| fr | Travail en arrière-plan |
| hi | बैकग्राउंड में काम जारी है |
| in | Sedang bekerja di latar belakang |
| it | Attività in background |
| ja | バックグラウンドで作業中です |
| ko | 백그라운드에서 작업 중이에요 |
| ne | ब्याकग्राउन्डमा काम हुँदैछ |
| nl | Werkt op de achtergrond |
| pl | Pracuje w tle |
| pt | Trabalhando em segundo plano |
| ru | Работа в фоновом режиме |
| tr | Arka planda çalışıyor |
| uk | Робота у фоновому режимі |
| vi | Đang làm việc trong nền |
| zh-rCN | 正在后台工作 |

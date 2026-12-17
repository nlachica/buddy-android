# 046 Glasses replies spoken

Nicholas, 2026-12-16: "it didn't answer on audio. It answered via text."

Found: MemoMind shows OpenClaw replies on the glasses display but does not speak them, even with Memo AI Voice
Replies on. The glasses are paired to the phone as a Bluetooth A2DP sink (MemoMind One), and ChatHub skips
Voice.speak for chats with `watch` set, which GlassesLink sets for its turns. Fix: GlassesLink's listener speaks
each Buddy reply with Voice.speak (one line). Errors and Buddy's own status phrases stay text only.

skipped_stages: research, plan, plan-review (one-line fix; orchestrator wrote it, CI + phone test verify).

Also fixed outside the repo: "wrong time" came from Buddy's Linux lacking tzdata (TZ=America/... fell back to
UTC). `apk add tzdata`, and added to .carry/restore.sh.

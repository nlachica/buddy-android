# Decisions: 049-hi-memo-fast-last-chat
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-17 - Remember app names instead of looking them up for every run
- Options: keep an agent process alive between turns; write permissions.md only when it changed; remember the names in memory.
- Choice: remember the names, because 243 lookups per run are the likeliest cause of the 9.6 s before launch and this is a few lines that speed up every chat. A live process would only help a second question soon after the first, and `running` drives too much to change here. A log line per run confirms or refutes the cause.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Glasses turns start without the user's own MCP servers (pending Nicholas's answer)
- Options: keep all servers; MCP_CONNECTION_NONBLOCKING; cache Tasker's answers in the relay; leave the servers out.
- Choice: leave them out, because Claude Code was ready after 1.0-1.7 s with `phone` only and 4.2-4.8 s with Tasker. The nonblocking switch made no difference in three runs, and the relay doesn't hold full tool definitions. The message tells the agent what is missing.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - "Last used" is a time per chat, set only by the user's own messages
- Options: the chat list's order; `Session.updated`; one saved chat id; a time per chat.
- Choice: a time per chat, because list order and `updated` also move with agent replies and rule runs, and a single id can't skip a chat that became archived or was deleted.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Hi Memo questions don't count as using a chat
- Options: count them; don't count them.
- Choice: don't count them, because a question that fell back to the Glasses chat would otherwise keep Hi Memo there after the busy chat was free.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - Incognito and archived chats are never chosen; a chat with an Auto wait or a working team counts as busy
- Options: only the brief's exclusions; these too.
- Choice: these too, because an incognito reply would be shown and spoken, an archived chat was put away, and a new message cancels an Auto wait.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - A question during a running glasses turn stays in that chat until the 2-minute handover
- Options: always choose anew; stay while it runs; stay until the handover.
- Choice: until the handover, because a quick follow-up needs its context, while after two minutes the task is the long job the brief wants to avoid. Each chat's turn gets its own object so the promised notification still comes.
- By: Planner (claude-fable-5-2)

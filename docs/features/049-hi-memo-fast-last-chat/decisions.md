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

## 2026-12-17 - Every Hi Memo question picks its chat again (replaces "A question during a running glasses turn stays in that chat")
- Options: stay in the running turn's chat until the handover; pick again for every question.
- Choice: pick again, because the brief sends a question to the Glasses chat whenever the last used chat is busy, and staying would also ignore a chat the user wrote in meanwhile. The cost is that a follow-up during a running answer lacks its context.
- By: Planner (claude-fable-5-2), plan review F1

## 2026-12-17 - Hi Memo never joins or reads out a rule's or scheduled run
- Options: only check the chosen chat; also refuse a Glasses chat in such a run, and end a glasses turn when one takes over its chat.
- Choice: both checks, because a rule can be bound to any chat and can start in the same moment a glasses turn ends, and its output is about someone else's message.
- By: Planner (claude-fable-5-2), plan review F2

## 2026-12-17 - A Glasses chat with a queued Auto request refuses a new question
- Options: send anyway, which drops the queued request; refuse with a short reply.
- Choice: refuse, because the first request was answered with "queued" and would vanish without a word.
- By: Planner (claude-fable-5-2), plan review F3

## 2026-12-17 - Changing glasses_chat keeps its card in a Bypass chat
- Options: ordinary card; a card that stays in Bypass.
- Choice: it stays, because the setting decides which chats, and whose approvals, a Hi Memo key holder reaches. The key card says the same.
- By: Planner (claude-fable-5-2), plan review F5

## 2026-12-17 - Leaving out MCP servers covers a question's first launch only
- Options: save the choice with Auto's pending prompt; limit it to the first launch.
- Choice: first launch only, because a retry by Auto is already late and gets the full set of tools, and the note about missing servers isn't part of the text it retries.
- By: Planner (claude-fable-5-2), plan review F7

## 2026-12-17 - Hi Memo treats a rule's chat as taken until its helper is gone
- Options: check the active rule run only (`ruleRun`); check `outsideRun`, which also covers "Check again" and a run that was given up on but may still answer.
- Choice: `outsideRun`, whether or not the chat shows as running, because a late answer about someone else's message could otherwise be read aloud. The cost is a rare refusal after Buddy was killed mid-rule, until the user writes in that chat.
- By: Planner (claude-fable-5-2), plan review round 2 F1

## 2026-12-17 - A typed message that starts a new turn ends the glasses reply
- Options: listen until the run ends; stop when the user types a message that starts a new turn.
- Choice: stop, because the answer to a typed message is not part of the spoken question. Notes typed while the agent is still answering stay part of it.
- By: Planner (claude-fable-5-2), plan review round 2 F2

## 2026-12-17 - An incognito Glasses chat is replaced, an archived one comes back
- Options: refuse both; make a new chat for both; new chat for incognito only.
- Choice: new chat for incognito only, because its history must not be spoken, while a message to an archived chat brings it back everywhere in Buddy. "Archived chats are never chosen" (above) is about the last used chat.
- By: Planner (claude-fable-5-2), plan review round 2 F3

## 2026-12-17 - Composio and Tasker load when a glasses question needs them
- Options: leave them out and tell the user to ask on the phone; the agent asks with a word and the script starts Claude Code again with all servers in the same run; a new phone tool as the signal; hand the question to a team member that has them; call the servers from the shell through Buddy's relay.
- Choice: the word and a second launch, because Nicholas said "it starts without those tools. But then if needed it will do so", and this is a few lines in `stream_claude` next to a restart the script already has. A new tool touches the tool lists and their tests, a team member turns the last used chat into a team chat, and the shell needs Linux tools on. Replaces the pending part of "Glasses turns start without the user's own MCP servers".
- By: Nicholas (the answer), Planner (claude-fable-5-2) (the mechanism)

## 2026-12-17 - Leaving out MCP servers is for Claude Code only
- Options: every agent, as planned before; Claude Code only.
- Choice: Claude Code only, because the start-up times were measured there, and loading on demand needs code in each agent's own stream reader. Other agents keep all servers, so nothing is ever missing for them.
- By: Planner (claude-fable-5-2)

## 2026-12-17 - A chat whose helper process is still alive counts as busy
- Options: trust `running`; treat any run token as busy; read the run's `pid` file and look for the process.
- Choice: the `pid` file, because it is the test `buddy-run` makes before it refuses a message as BUSY, and a token read back after a restart can be stale. A run that was given up on can still answer later, and that answer must not go to the glasses.
- By: Planner (claude-fable-5-2), plan review round 3 F1

## 2026-12-17 - Only the user's own sends count as using a chat
- Options: the guard that un-archives a chat (`!scheduled && !rule && !sendingOwn`); that plus `userSend`.
- Choice: plus `userSend`, because Buddy sends a team's kickoff itself, possibly half an hour after the user moved on to another chat.
- By: Planner (claude-fable-5-2), plan review round 3 F2

## 2026-12-17 - The line about left-out servers has checked tool names, not signatures
- Options: the signatures Buddy keeps; tool names that match a pattern, with a limit; server names only.
- Choice: checked names, at most 40 per server, because the line is sent as the user's message and a signature's argument names come from the server unchecked. Server names alone tell the agent too little to decide.
- By: Planner (claude-fable-5-2), plan review round 4 F2

## 2026-12-17 - A request for the servers counts only with a successful result, and its mark is removed before every launch
- Options: act on the mark whenever it is there; write it only after a successful result and remove it in `fifo_reset`.
- Choice: the second, because the chat's folder is reused, so a mark left by a stopped run would start Claude Code again on a later question, and a failure after the word must still show.
- By: Planner (claude-fable-5-2), plan review round 4 F3

## 2026-12-17 - Whether other agents also start without the servers is put to Nicholas
- Options: Claude Code only; every agent.
- Choice: plan assumes Claude Code only (see above), because other agents miss nothing and all six chats that have run on the phone are Claude Code chats. Open until Nicholas or the orchestrator confirms it in the brief.
- By: Planner (claude-fable-5-2), plan review round 4 F1


## 2026-12-17 orchestrator: plan loop ended without APPROVE (round 3)

- Round 3 F1 (on-demand loading only for Claude): decided, Claude only. Nicholas runs his chats on Claude Code; other
  agents keep loading Composio and Tasker from the start, so nothing is missing for them, only the speed-up. Not
  worth widening this change; recorded, not asked.
- Round 3 F2 (a second question to a still-live Claude process without the servers): binding for the coder. The
  load request must be honoured on every result of that process, not only the first; or, simpler, a glasses
  question sent to a live process that was started without the servers restarts it with them when it asks. Test it.

## 2026-12-17 - A request for the servers is honoured on every turn, and waits for the process to end
- Options: (round 3 F2) honour it on every result of the reduced process; restart a live reduced process at once.
- Choice: every result, and the second launch only after the process has ended by itself, because restarting at once would kill the background job that keeps it alive. A follow-up that needs a server is then answered when that job ends; a job that never ends (a server left running) holds it until the user taps Stop, after which it is not answered.
- By: Coder (claude-sonnet-5-5)

## 2026-12-17 - The second launch's message names the message that needed the servers
- Options: "Answer the user's last message" (plan); "Answer the message you asked for them for".
- Choice: the second, because with a background job the user may have written again before the servers load.
- By: Coder (claude-sonnet-5-5)

## 2026-12-17 - A new Hi Memo question in a chat stops that chat's earlier turn from listening before it is sent
- Options: replace the turn after the send, as before; take its listener off first.
- Choice: first, because the send adds a user message that the earlier turn would read as a typed one and end with "no reply". A refused send puts the listener back.
- By: Coder (claude-sonnet-5-5)

## 2026-12-17 - Left-out servers are loaded into the running Claude Code (replaces the second launch and "waits for the process to end")
- Options: (code review F3) a second worker with tools next to the live one; restart and lose the background job; `mcp_set_servers` on the running process's input.
- Choice: `mcp_set_servers`, then the "servers are loaded" message, on the same input. The job goes on, the follow-up is answered at once, and the second launch and the `more` mark are gone. The launch now allows the left-out servers' tools up front. Checked with Claude Code 2.1.352 and `--strict-mcp-config`, also against an HTTP server with an auth header that took 8 s to connect: the next message waited for it and called its tool.
- By: Coder (claude-sonnet-5-5)

## 2026-12-17 - A team member's direct reply is never part of a glasses answer
- Options: forward every reply in the chat; skip `Msg.direct` ones.
- Choice: skip them, because they answer something the user typed to that member.
- By: Coder (claude-sonnet-5-5), code review F1

## 2026-12-17 - Servers are called loaded only on Claude Code's answer; an older Claude Code is started again
- Options: (code review round 2 F1, F2) no quick start on a Claude Code without the state events; start it again; write the "loaded" message with the request, as before, or after the answer.
- Choice: the message follows the answer and names what failed, so a background job goes on. Where the input is already closed, the second launch of the earlier design comes back for that case only, because the version isn't known before launch.
- By: Coder (claude-sonnet-5-5)

## Orchestrator decision after code round 3 (2026-12-17)
Round 3's only finding (F1) was missing green CI for the reviewed commit. GitHub had paused Actions on the fork;
re-enabled, and run 50197929116 on 128cd282 (round-3 code + reviewer notes) is green. F1 resolved; shipping.

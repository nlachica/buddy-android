# Plan: 049-hi-memo-fast-last-chat

`J` = `app/src/main/java/app/buddy/assistant`, `A` = `app/src/main/assets/linux`. Line numbers are from `8deeb46d`.

## Goal

A short Hi Memo question is answered in a few seconds instead of 21, and Hi Memo answers in the chat Nicholas used last
instead of always the "Glasses" chat. If that chat is busy, the Glasses chat answers. A `buddy_settings` choice (default
"last used") can put it back to the Glasses chat. It never picks a helper's chat or a notification rule's chat. Done when:
both parts work on the phone, the choice of chat has unit tests, CI is green, and verify.md gives the startup time of a
"what time is it" turn before and after.

Non-goals: keeping an agent process alive between turns; changing a chat's model or effort; making Tasker's server faster;
a Settings screen for the new choice; naming the chat in the spoken reply; the glasses plugin (039) and "hey buddy"; a
version bump or release.

## Design

### Where the 18 s go

Times are from the 14:59 turn. The causes come from the code and from tests on the phone on 2026-12-17.

| Stage | Before | Cause | Change |
|---|---|---|---|
| Buddy's app, before the helper script starts | about 9.3 s | **Most likely** `Helper.writePermissions` (J:Helper.java:126). On every run it asks Android for the name of each trusted app, and Nicholas has 243 | Remember the names |
| Helper script, up to `run_claude` | about 0.3 s | Four test runs with a stand-in agent took 0.27-0.30 s | None |
| `run_claude`, up to starting `claude` | 1.9 s | `link_skills` starts a `basename` process for each of 57 skills. That loop alone took 1.64 s; without the process, 0.01 s | Plain bash |
| `claude` starting, up to the user message | 6.4 s | It waits for every MCP server. Ready after 1.0-1.7 s with `phone` only, 1.6-2.4 s with Composio added, 4.2-4.8 s with Tasker added | Glasses turns start with `phone` only |
| The agent's turn | 2.8 s | Model and one tool call | None |

**The first row is an inference, not a measurement.** What supports it:
- The script's own part is only 0.3 s, and the names are the only per-item work between the two timestamps.
- Runs started while Buddy was in the background took 6.5 to 10 s here (03:30, 12:09, 14:59, 15:00). The one started from
  the open app at 15:00:05 took 1.2 s.
- Android keeps app names only in a cache that memory cleanup empties, which fits slow background runs.

Step 1 therefore also logs the time of each part, so the first turn after the release confirms it or names the real cause.

Expected after the change (an estimate): the agent gets the question about 4-5 s after the request instead of 18 s, and the
answer is complete after about 7-8 s instead of 21 s.

### Part 1: faster turns

1. **App names are remembered** in a static `ConcurrentHashMap` in `Helper.appName`. Only names that were found are kept, so
   an app installed later still gets its name. A name that goes stale (app update, language change) is harmless because the
   package id is written next to it. The `ping` Buddy already sends 8 s after its service starts (J:BuddyService.java:161)
   goes through the same code and fills the map, so no extra warm-up is needed. Every chat gets this gain.
2. **`link_skills` uses `${d%/}` and `${n##*/}`** instead of `basename`. Every Claude Code chat gets this gain.
3. **A glasses turn starts without the user's own MCP servers** (Composio, Tasker). `buddy-run ask` takes a 13th argument,
   `quick`; `mcp_extra` then returns `[]`, as it does for a rule's run, for every agent. Phone tools, Linux tools, web and
   skills stay, so home scenes (`./bin/scene`) still work. When servers were left out, the script adds one line to the
   message: which ones are missing in this turn, and that the user can ask again in the chat on the phone. It goes in the
   message because a resumed Claude conversation can keep the system prompt it began with.

Alternatives:
- Keep `claude` running between turns: the saving only comes when a second question follows soon, the first one stays slow,
  and `running` drives busy checks, Stop, schedules and notifications, so it is a feature of its own.
- `MCP_CONNECTION_NONBLOCKING`: tried in three runs; `claude` still waited for all three servers.
- `--bare`: drops CLAUDE.md, memory and skills.
- Cache Tasker's answers in Buddy's relay: Buddy stores only tool names and short signatures, not what an agent needs.
- A faster model: the model is about 2 s of the 21, and the chat is now one Nicholas chose a model for.

### Part 2: the chat used last

- **`Session.usedAt`** (saved as `used`) is when the user last sent something in that chat. `ChatHub` sets it through one
  small helper, just before the message is added (that add saves it):
  - in `send`, under the guard that un-archives a chat (`!scheduled && !rule && !sendingOwn`);
  - in the branch where Auto queues the message;
  - in `addNote`, for a message to a working chat;
  - in `sendTeam`, when only members were ticked.
- **Hi Memo questions don't set it.** Otherwise one question that fell back to the Glasses chat would make that the last used
  chat, and Hi Memo would stay there after the other chat was free again.
- **`GlassesLink.lastUsed(all, ruleChat, busy)`** is a pure function. It takes the newest `usedAt` above 0 among chats that
  are not a helper's or team member's (`parent`), archived, incognito, or a rule's chat (`Triggers.ruleChat`). If that chat is
  busy, or there is none, it returns null and the Glasses chat answers, created if missing as today. It does not try the
  second most recent chat: the brief names the Glasses chat as the fallback.
- **Busy** means `Team.working` (the chat or one of its team members is running) or `autoWaitAt != 0`. The second is a
  message Auto has queued; a new message would cancel that wait.
- **A follow-up stays in the same chat.** While the latest glasses turn is still running and hasn't been handed over (under
  2 minutes), a new question goes to that chat as a note, as today.
- **A handed-over turn keeps its promise.** After 2 minutes Buddy says "I'll notify you when it's done". Now the next question
  can go to another chat, and the single state in `GlassesLink.Phone` would forget the first one. So that state moves into a
  `Turn` object, one per chat. A new question replaces only a turn in the same chat.
- **Setting `glasses_chat`** = `last_used` (default) or `glasses`, a `Scalar` next to `glasses`. The preference key is
  `glasses_target`, because `glasses_chat` already holds the Glasses chat's id. It asks with the ordinary card.
- **Texts:** `memo_queued` and `memo_no_reply` name the chat that was used instead of "the Glasses chat".

After the update no chat has `usedAt` yet, so the Glasses chat answers until Nicholas writes in any chat once.

## Steps

1. **Remember app names and log the stages.** `J/Helper.java`: the map in `appName`; in `runFor`, one line per run, tag
   `BuddyRun`, with the milliseconds for `sync`, `writePermissions` and starting the process. Numbers only.
2. **Skill links without `basename`.** `A/buddy-run` `link_skills`.
3. **Quick runs.** `A/buddy-run`: the 13th argument, `mcp_extra`, the line in the message, the usage comment,
   `HELPER_VERSION=51`. `A/test/run.sh`: cases for it (see Test plan).
4. **When a chat was last used.** `J/Sessions.java` (field, save, load) and `J/ChatHub.java` (the helper and its four places;
   `sendGlasses(ses, text)`, which sets a main-thread flag like `sendingOwn` around `send`. The flag skips `usedAt` and
   passes `quick` to `Helper.runFor`).
5. **The setting.** `J/Prefs.java`, `J/SettingsTool.java` (`added`), `SettingsCoverageTest`.
6. **Choose the chat.** `J/GlassesLink.java`: `lastUsed`, `busy`, `Turn`, `deliver` through `sendGlasses`, and a `BuddyGlasses`
   log line saying `last used`, `same chat` or `Glasses chat`, never a title. `res/values/strings.xml`: the two texts. New
   `GlassesTargetTest`.
7. **Guide.** `A/GUIDE.md`, "Hi Memo on MemoMind glasses": which chat answers, the setting, that Composio and Tasker are left
   out, and that the chosen chat's Linux tools and approvals apply. The key's warning must say that whoever has the key can
   write to the last used chat, also one on Bypass.

## Test plan

| Done when | Proof |
|---|---|
| Choice of chat | `GlassesTargetTest`: newest `usedAt` wins whatever the list order; helper, member, archived, incognito and rule chats are skipped; `usedAt` 0 is skipped; running, a working team member, or an Auto wait gives null, not the next chat; an empty list gives null |
| Setting | `SettingsCoverageTest`: default `last_used`, change, refusal of other values, a denied card changes nothing |
| Quick runs | `A/test/run.sh` with a `mcp-servers.json` of two servers. With `quick`: only `phone` in `--mcp-config` and `--allowedTools`, and the message names both servers. Without: all three, message unchanged. `quick` with no servers: message unchanged |
| Skill links | `A/test/run.sh`: a skill gets a link with the right name, a dead link goes, a folder of the same name stays |
| CI | `bash app/src/main/assets/linux/test/run.sh` locally, then all checks on the PR |

**On the phone, after the release (pending in verify.md, `VERDICT: PARTIAL` until done).** These need Nicholas to speak:
1. With Buddy in the background and the screen off, ask "Hi Memo, what time is it?" three times, a few minutes apart. For
   each, record the same file times research.md used (`update-code`, `in.sent`, `last-error.log`, the user message in the
   transcript, `in.done`) and the `BuddyRun` line. Compare with the 14:59 turn (17.9 s to the user message, 21.5 s to the end).
2. Write in some chat, then ask Hi Memo: the answer is in that chat.
3. Start a long task there, then ask: the answer is in Glasses. When the task has ended, ask again: back in that chat.

If the `BuddyRun` line shows the time is not in `writePermissions`, it says which part to fix next. Nothing breaks meanwhile.

## Risks

- **The biggest saving rests on an inference** (see above). The log line settles it on the first turn.
- **The last used chat can be slow by itself:** a long history, a slow model or high effort. `glasses_chat glasses` is the way
  out.
- **Leaving out MCP servers changes what is sent to the model**, so in a long chat a glasses turn may re-read more of the
  history uncached. Compare `cache_read_input_tokens` of a glasses turn and a normal one in check 2.
- **Spoken questions now run with the chosen chat's permissions**, including Bypass, and don't run home scenes if its Linux
  tools are off. This follows from the ask; the guide says it.
- **The `Turn` change touches working code** (reply, wake lock, notification). Keep `phrase`, `end` and `notifyPhone` as they
  are, with their tests.

## Questions for Nicholas

1. Should Hi Memo questions run without Composio and Tasker?
   - **Yes, leave both out (recommended):** saves about 3 s on every question, nearly all of it Tasker's slow start. A question
     that needs one gets "ask me in the chat on the phone". Lights and home scenes still work.
   - **Keep both:** everything works from the glasses, about 3 s slower each time.

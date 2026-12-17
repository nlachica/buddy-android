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
   This holds for the turn's first launch only. When Auto retries on another agent, or a late note starts a run of its own,
   all servers load as usual. The line is added by the script, so the text Auto keeps for a retry doesn't have it.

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
- **`GlassesLink.target(lastUsed, all, kept, busy)`** is a pure function, asked again for every new request. With the setting
  on `glasses` it returns null. Otherwise it takes the newest `usedAt` above 0 among chats that are not a helper's or team
  member's (`parent`), archived, incognito, or kept for a notification rule's conversation. If that chat is busy, or there is
  none, it returns null. Null means the Glasses chat answers, created if missing as today. It does not try the second most
  recent chat: the brief names the Glasses chat as the fallback.
- **Kept for a rule** is the saved-map half of `Triggers.ruleChat`, split out as `Triggers.keptChat`. A user's chat that a
  rule is bound to stays a candidate; while the rule runs there it is busy, so the Glasses chat answers.
- **Outside run**, `GlassesLink.outside(ses)`, is `Triggers.outsideRun(ses.id) || ses.scheduledRun`: the chat works for a rule, a
  "Check again" or a schedule. It doesn't look at `running`, because the helper of a rule's run that was given up on can still
  send replies while the chat looks idle.
- **Busy** means `Team.working` (the chat or one of its team members is running, also on an earlier Hi Memo question),
  `autoWaitAt != 0` (a message Auto has queued; a new one would cancel that wait), or `outside`.
- **An incognito Glasses chat counts as missing.** `GlassesLink.saved(ses)` returns null for it, so a new Glasses chat is made
  and saved, as when the old one was deleted. An archived one is used and comes back to the list, as today.
- **The Glasses chat can refuse.** `GlassesLink.refuses(ses)` is true when it has an Auto wait or is `outside`. Then Hi
  Memo says the new text `memo_busy` and nothing is sent. If it is running on the user's own message, the question joins that run as a note, as today.
- **One `Turn` per chat.** Two chats can now be answering Hi Memo at once, and after 2 minutes Buddy has promised "I'll notify
  you when it's done". The single state in `GlassesLink.Phone` would forget the first turn, so it moves into a `Turn` object.
  A new question replaces only a turn in the same chat. Replies read aloud queue up as they do now.
- **A turn never speaks another turn's words.** `GlassesLink.taken(ses, msg)` is true in two cases, and the `Turn` then ends
  itself as if the chat had stopped running. `onMessage` asks it first, before the `handed` check; `onChatsChanged` and
  `checkEnd` ask only about the first case.
  - The chat is `outside`: a queued rule can start in the moment the glasses turn ends, and the listener then only sees
    "still running".
  - `msg` is a user message and `ChatHub.liveInput(ses)` holds: the agent has finished its turn, only a background job keeps
    it alive, and this message starts a new turn. `sendLive` adds the message before it clears `turnOver`, so the check sees
    it in time. A note typed while the agent is still answering doesn't end the turn, as today.

  The rule's own line arrives there before its run starts, so the turn's
  reply and its notification are still right.
- **Setting `glasses_chat`** = `last_used` (default) or `glasses`, a `Scalar` next to `glasses`. The preference key is
  `glasses_target`, because `glasses_chat` already holds the Glasses chat's id. It is in `keepsCard`, so a change asks on a
  card also in a Bypass chat, as `glasses` does: it decides what a key holder can reach.
- **Key card:** `glasses/key new` says that whoever has the key can write to the chat used last, with its history, tools and
  approvals setting, also Bypass.
- **Forks:** `Sessions.copy` drops `used` next to `said`, so a fork counts only once the user writes in it.
- **Texts:** `memo_queued` and `memo_no_reply` name the chat that was used instead of "the Glasses chat". New: `memo_busy`,
  "The Glasses chat is busy with something else. Please try again later."

After the update no chat has `usedAt` yet, so the Glasses chat answers until Nicholas writes in any chat once.

## Steps

1. **Remember app names and log the stages.** `J/Helper.java`: the map in `appName`; in `runFor`, one line per run, tag
   `BuddyRun`, with the milliseconds for `sync`, `writePermissions` and starting the process. Numbers only.
2. **Skill links without `basename`.** `A/buddy-run` `link_skills`.
3. **Quick runs.** `A/buddy-run`: the 13th argument, `mcp_extra`, the line in the message, the usage comment,
   `HELPER_VERSION=51`. `A/test/run.sh`: cases for it (see Test plan).
4. **When a chat was last used.** `J/Sessions.java` (field, save, load, dropped in `copy`), `SessionsCopyTest`, and
   `J/ChatHub.java` (the helper and its four places; `sendGlasses(ses, text)`, which sets a main-thread flag like
   `sendingOwn` around `send`. The flag skips `usedAt` and passes `quick` to `Helper.runFor`).
5. **The setting.** `J/Prefs.java`, `J/SettingsTool.java` (`added`, `keepsCard`, the key card's text), `SettingsCoverageTest`,
   `SettingsKeysTest`.
6. **Choose the chat.** `J/Triggers.java`: `keptChat`. `J/GlassesLink.java`: `target`, `saved`, `outside`, `refuses`,
   `taken`, `Turn`, `deliver` through `sendGlasses` (the refusal comes before it), and a `BuddyGlasses` log line saying `last used`, `Glasses chat` or
   `refused`, never a title. `res/values/strings.xml`: the three texts. New `GlassesTargetTest`.
7. **Guide.** `A/GUIDE.md`, "Hi Memo on MemoMind glasses": which chat answers, the setting, that Composio and Tasker are left
   out of a question's first launch, and that the chosen chat's Linux tools and approvals apply. Also that writing in the
   Glasses chat once clears a "busy" that stays. The key's warning must say
   that whoever has the key can write to the last used chat, also one on Bypass. The PR description and the guide say that a key made
   before this version now reaches that chat too, and how to go back (`glasses_chat glasses`).

## Test plan

| Done when | Proof |
|---|---|
| Choice of chat | `GlassesTargetTest`: newest `usedAt` wins whatever the list order; helper, member, archived, incognito and kept rule chats are skipped; `usedAt` 0 is skipped; running, a working team member, an Auto wait, or an outside run gives null, not the next chat; an empty list gives null; the fixed setting always gives null. Two questions in a row: A runs the first and nothing was sent since gives null; A runs it and the user wrote in B gives B. A user's chat running its bound rule gives null, not an older chat |
| Refusal | `GlassesTargetTest`: `refuses` is true with an Auto wait and in an outside run, false when idle or running on the user's message. With a limited token (`McpServer.grant(id, true)`, as in `LeftoverTest`), no active job and `running` false: `outside` and `refuses` are true and `target` gives null; after `revoke` all three are back to normal. The same for a token read back after a restart, until a new run's agent connects |
| Saved Glasses chat | `GlassesTargetTest`: `saved` gives null for a missing and an incognito chat, and the chat itself when it is archived. `deliver` uses it wherever `target` gives null, so the fixed setting and the busy fallback share it |
| A rule takes over | `GlassesTargetTest`: `taken` is true for an outside run, also when `running` is false. The code reviewer checks that `onMessage` asks it before forwarding and that a refusal comes before `sendGlasses` (`ChatHub` can't send in these JUnit tests) |
| A typed message takes over | `GlassesTargetTest`: after `trackTurn(ses, "result", "success")` in a running chat, `taken` is true for a user message and false for a reply; before the result, a user message gives false |
| Forks | New `SessionsCopyTest`, on `Sessions` with `FakePrefs` given a temporary `getFilesDir`: after `copy` the copy's `usedAt` is 0 and the original keeps its own; a chat with `usedAt` reads back the same from its file. `save` writes on another thread, so the test first waits, at most 5 s, until the file holds the expected `used` |
| Setting | `SettingsCoverageTest`: default `last_used`, change, refusal of other values, a denied card changes nothing, `keepsCard` is true. `SettingsKeysTest`: the new-key card names the last used chat and Bypass |
| Quick runs | `A/test/run.sh` with a `mcp-servers.json` of two servers. With `quick`: only `phone` in `--mcp-config` and `--allowedTools`, and the message names both servers. Without: all three, message unchanged. `quick` with no servers: message unchanged |
| Skill links | `A/test/run.sh`: a skill gets a link with the right name, a dead link goes, a folder of the same name stays |
| CI | `bash app/src/main/assets/linux/test/run.sh` locally, then all checks on the PR |

**On the phone, after the release (pending in verify.md, `VERDICT: PARTIAL` until done).** These need Nicholas to speak:
1. Set `glasses_chat glasses`, so the questions go to the same Glasses chat as the 14:59 turn, on Claude Code with the same
   model and effort. With Buddy in the background and the screen off, ask "Hi Memo, what time is it?" three times, a few
   minutes apart. After each one, before the next, write down the file times research.md used (`update-code`, `in.sent`,
   `last-error.log`, the user message in the transcript, `in.done`) and the `BuddyRun` line. Compare with the 14:59 turn
   (17.9 s to the user message, 21.5 s to the end). Then set `glasses_chat last_used`.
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
- **A follow-up asked while the last used chat is still answering goes to the Glasses chat**, which doesn't know what the
  first question was about. This follows from the brief's busy rule. Waiting for the answer keeps both in one chat.
- **Glasses can refuse for up to a day in one rare case:** a rule was running in the Glasses chat when Buddy was killed. Buddy
  can't tell whether that run is over until a new run starts there, so writing in that chat once on the phone clears it. The
  guide says so. A last used chat in that state only means that Glasses answers.
- **The `Turn` change touches working code** (reply, wake lock, notification). Keep `phrase`, `end` and `notifyPhone` as they
  are, with their tests.

## Questions for Nicholas

1. Should Hi Memo questions run without Composio and Tasker?
   - **Yes, leave both out (recommended):** saves about 3 s on every question, nearly all of it Tasker's slow start. A question
     that needs one gets "ask me in the chat on the phone". Lights and home scenes still work.
   - **Keep both:** everything works from the glasses, about 3 s slower each time.

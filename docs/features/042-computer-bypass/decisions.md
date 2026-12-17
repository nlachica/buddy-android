# Decisions: 042-computer-bypass
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-16 - run_on_computer opts into Bypass through askConfirm, with phone_shell's secret/money check
- Options: (a) `askConfirm(card, false, !Bypass.secretOrMoney(command))`; (b) opt in always, no card ever in Bypass;
  (c) a mode check of its own in `runOnComputer`; (d) secrets only, not money words.
- Choice: (a), pending Nicholas (plan Q1), because it matches `phone_shell` and the documented "passwords, codes and
  keys, money still ask", and reuses `askConfirm`'s skip and chat note. Only the command is checked, not the card, so a
  computer's name can't force a card.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - Routine allowed, rules, team members and outside sessions: no code change
- Options: leave them to `askConfirm`/`approvalsFor`; or let members of a Bypass chat's team skip cards too.
- Choice: leave. Routine doesn't cover commands (`phone_shell` cards there), rule runs are refused earlier, members never
  inherit Bypass for any action (020), and sessions without a chat have no mode. Changing inheritance is a non-goal.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - The ask-then-run step becomes a static `Tools.computerRun`
- Options: a static core with the card and the run passed in; test only `Bypass.skips`; a source-reading test alone.
- Choice: the static core, because "a deny runs nothing" per mode can then be tested on the shipping logic.
- By: Planner (claude-fable-5-2)

## 2026-12-16 - UI text: English edited in place, translations and mcp-bridge/tools.json left
- Options: English only; all 19 locales; new fork-only strings.
- Choice: English only, like the fork's other strings. The translations stay true for every mode but Bypass, whose own
  sheet (English in every language) will list computer commands. `mcp-bridge/tools.json` serves sessions outside Buddy,
  which always card, so its sentence is still right.
- By: Planner (claude-fable-5-2)

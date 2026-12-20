# Plan review: 060-glasses-page-fit
<!-- Rounds: "## Round N - Plan Reviewer (model)", findings F1.., "VERDICT: APPROVE|REVISE", then "### Planner response (round N)" -->

## Round 1 - Plan Reviewer (claude-opus-5-5)

Checked against the code: the budget lives only in `Glasses.java:39` (no other `PAGE_LINES`/`LINE_CHARS` users in `app/src/main`). `pages`/`view` match `Glasses.java:527-593`. I reran the fork.13 paginator in Java 17 with 5 and 8 rows. Every row of the plan's comparison table is right, including Checkpoint 6 → 4 (173,168,173,70), the longer passage 10 → 6, `word` ×400 17 → 10, A+239W+Z 210+31, 121 😀 105+16. So are the narration offsets: numbered lines 1-21 start pages at UTF-16 0/14/33, Checkpoint pages at 174/343/517, 𐐀 at 210. The ruler gives 1 page (8 rows) and 2×216 code points (14 rows). The 4,000-unit fixture works with `WatchVoice.chunks` (`WatchVoice.java:120-135`): LF at index 3,999 gives base 4,000, and offset 2 is `8`. The current fixtures (`SpeechEngineTest.java:39` 11 rows, `:146` 8 rows) would become single-page or move boundaries at 8/7 rows, and Step 1 correctly migrates them. The design is the minimal change the evidence supports and keeps 051/056 paths intact.

F1 [major] The calibration only passes or fails 8×30. It does not measure the headroom needed for "as much text as possible". The README check (ruler `R01`+24W+`E01`, 8 then 14 rows) records only "any first missing marker or extra wrap". The brief asks to "measure and improve it" and to maximize readable text. decisions.md calls eight rows "provisional", and research left both the device font's real wrap column and the row count unmeasured ("No pixel rendering or glyph widths measured"). If 8×30 fits with room to spare, which Nicholas's "~half the box" at 5 rows suggests is likely, he confirms it and nothing records how much more would fit. Any follow-up retune is a guess again. -> Add two cheap observations to the same README calibration and to the `verify.md` pending fields. (a) Vertical headroom: after the 8-row ruler, how many more lines of the same height would fit below `E08` above the green border (0, 1, 2, ...). (b) Real wrap column: send one single-token row such as `"0123456789".repeat(6)` (60 columns = 2 estimated rows, still one page), plus the same with `W`. Note which character starts the second visual line. State in the plan that the follow-up sets rows/columns from these numbers, with no code change in 060.

F2 [minor] The oversized-count hint branch (`i/n - more`) is unreachable. It is over-engineering. The label `"i/n - click for more"` costs 2d+18 columns for d-digit counts, so it exceeds 30 only at d ≥ 7, i.e. ≥ 1,000,000 pages, about 2×10^8 characters of reply at 210 per page. No chat reply reaches that. The plan itself needs a "synthetic list size, without allocating millions of pages" to test it. -> Drop the branch and its test. Keep the 9→10 and 99→100 label tests, which cover the reachable growth. If a guard is wanted, a one-line comment noting the 6-digit headroom is enough.

F3 [minor] Who produces the Studio input strings, and when, is unstated. The test plan says "Give the orchestrator the exact rendered status/body pairs including labels, ruler and wide cases". No step says who writes them or where. "If the reference clips, reduce the affected estimate and rerun" also has no owner. The orchestrator's Studio run needs a stable artifact, and a loop-back must not happen silently inside verification. -> In Step 2 or 3, have the Coder write the exact `view(...).text` strings (status from `screen()`) for the listed cases into `docs/features/060-glasses-page-fit/` (e.g. a `studio-inputs.md` section in verify.md), generated from the shipping code by a test or JShell run. State that a Studio clip sends the feature back to the Coder for a lower budget, recorded in decisions.md.

F4 [nit] Replacing NUL with U+FFFD goes slightly beyond the ask. It is harmless only if done inside `pages()`, so bodies, `view` and `Reading.align` all see the same strings. NUL and U+FFFD are both non-letters, so `align` and `render`'s `ends` are unaffected. Keep it a one-liner in `pages()` with one test, not a separate helper.

VERDICT: REVISE

### Planner response (round 1)

F1: accepted - Added spare rows below E08 and first-wrap positions for separate 60-digit and 60-W probes to the README check and pending verification fields. Use those observations for a later retune.

F2: accepted - Dropped the shorter hint and synthetic list test. The existing hint fits six-digit counts in 30 columns. Kept the 9→10 and 99→100 checks.

F3: accepted - Step 2 assigns the Coder the exact Studio inputs in `studio-inputs.md` before the orchestrator's run. Clipping goes back to the Coder for a recorded budget reduction, fresh inputs and another comparison.

F4: accepted - Specified one replacement in `pages(String)` before both passes and one regression test for the suffix after NUL.

## Round 2 - Plan Reviewer (claude-opus-5-5)

Checked the round 1 responses against plan.md, decisions.md and the code. F1: the README check and `verify.md` now hold spare rows below E08 and the first-wrap position for separate 60-digit and 60-W probes (each 2 estimated rows, one page). A follow-up retune is named and 060's budget stays fixed. F2: the shorter-hint branch is gone. `(i+1)+"/"+n+" - click for more"` is 2d+18 columns, so 30 at six digits (`Glasses.java:539`), and the 9→10/99→100 tests remain. F3: Step 2 has the Coder write `studio-inputs.md` from shipping `view(l, true, now)` → `screen({state,text,v})`. `View` exposes exactly `state`/`text`/`v` (`Glasses.java:497`), `screen` takes them (`glasses/plugin/buddy.js:16`). A clip now goes back to the Coder with a decisions.md entry and regenerated inputs. F4: NUL→U+FFFD is one line in `pages(String)`, so view bodies, the `Shown` cache and `Reading.align` see the same strings, with one regression test. Other checks: `build.yml` has `workflow_dispatch` (line 8), so the branch dispatch works without a PR. The ruler rows are 3+24+3 = 30 columns and the wide variant 3+12×2+3 = 30. 8 rows give one unlabelled page, 14 give 7+7, 15 give 7+7+1, 241 W gives 210+31. Every done-when item maps to a step or test-plan line, and physical fit stays `PARTIAL`.

F1 [nit] The `studio-inputs.md` generator is a "temporary JVM test" and is not kept - a Studio clip loops back to the Coder, who must "regenerate the pairs" after lowering the budget, and the Verifier has to trust the file matches shipping code. -> Put the exact command/snippet used (or the test name, if committed under `src/test` as a plain printing test) at the top of `studio-inputs.md`, with the source commit SHA. No new assertion machinery.

F2 [nit] The calibration ruler depends on the model replying with the exact text (24 W, numbered markers, one row per LF). Markdown cleaning leaves such lines intact, but an LLM may miscount W's. The plan already says to compare the phone reply with what appeared. -> In the README, have Nicholas paste the ruler and ask for it "verbatim, nothing else", and check the phone reply's row lengths first, so a wrong ruler is not read as a wrap.

VERDICT: APPROVE

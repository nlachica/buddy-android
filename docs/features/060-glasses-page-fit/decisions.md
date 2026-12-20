# Decisions: 060-glasses-page-fit
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Keep the 0.1.1 display geometry and protocol
- Options were to fill the outer margins, move the count into status, or keep both boxes and change the phone.
- Choice is phone-only. Even the edge-to-edge body below the existing status gained only one Studio row start and lost all clearance. No measured readable gain warrants re-import or a second layout negotiation. Existing 0.1.1 installs keep paging and 0.1.0 keeps preview and talk.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Budget eight rows, including the count, at the existing 30 columns
- Options were to keep five rows, raise the row count conservatively, or also widen lines or target the full Studio height.
- Choice is eight for one page and seven body rows plus the hint for multiple pages. In a JShell sweep the Checkpoint sample fell from six pages to four and the longer sample from ten to six. Seven took seven pages for the latter. Eight leaves four reference line pitches in reserve for font and wrapping differences. Nine would double the old body allowance before any physical calibration. This revises the 051 estimate and remains provisional.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Keep one source of page breaks for taps and narration
- Options were to force line breaks, build a second font-based paginator, or keep the existing word and code-point packing.
- Choice is to reuse `Glasses.pages` and the cached bodies for both paths. The renderer can wrap naturally, and 056 can still find each page's first spoken letter or digit in the original UTF-16 text. Keep labels out of that mapping. Neither Android nor Studio provides the host label's metrics.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Preserve the last visible text at known format limits
- Options were to pass every string through unchanged or handle the bridge terminator and overlong count line locally.
- Choice is to replace NUL with U+FFFD in paged display text before sizing and use a shorter `i/n - more` only if the ordinary hint exceeds 30 columns. Embedded NUL cuts the C label short and an extra hint row would take space reserved for the body. The separate plugin status retains the full click instruction.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Calibrate with marked pages and preserve manual fallback
- Options were to treat the draw echo as evidence of fit, wait for hardware, or verify each layer separately.
- Choice is to test page content, Studio rendering and physical visibility separately. Keep 056's draw retries, tap fallback and text-free outcome log. A draw echo carries no clipping signal, so avoid live repagination. The full phone reply remains available if an edge is missing. Leave the hardware verdict partial until Nicholas checks the ruler.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Round 1 supersedes the shorter hint
- Options were to add a short hint for extreme counts or keep the existing label.
- Keep the label. Two six-digit numbers, the slash and the click instruction fit in 30 columns. A separate branch for million-page replies adds no practical benefit. Retain only the one-line NUL replacement in `pages(String)` so both passes and narration share the same bodies.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Measure spare capacity as well as visible markers
- Options were to record pass/fail alone or also estimate spare rows and measure where digits and W wrap.
- Record all three observations even on a pass. They guide a later adjustment without assuming that a half-empty box doubles capacity or that all glyphs have the same width.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Hand Studio the actual display strings
- Options were to reconstruct examples in Studio or save the shipping `view` and `screen` output once per candidate.
- The Coder saves the exact pairs in `studio-inputs.md` so both geometries use identical labels, status and line breaks. If the current box clips, return to the Coder for a documented reduction and regenerated inputs before repeating the comparison.
- By Planner (GPT-6.3 Astra)

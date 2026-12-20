# Decisions: 062-glasses-clear-idle
<!-- Append-only. One entry each:
## YYYY-MM-DD - <decision>
- Options: ...
- Choice: ... because ...
- By: <role/model or Nicholas>
-->

## 2026-12-19 - Only the phone declares idle
- Options were a local timeout, an empty-body check or the explicit idle state.
- Choice is an internal null label pair for explicit idle, keeping the real version in the serialized draw path. Listening and thinking also have empty text. The phone owns expiry, approval priority, clicks and narration acknowledgements.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Replace Buddy's two labels in place
- Options were skipping the draw, empty text, page close or rebuild, and targeted space writes.
- Choice is one ASCII space with zero border and radius on IDs 2 then 1. The pinned Studio probe found zero green pixels and preserved a third label. Empty text failed and both page operations erased unrelated content. Body first removes private text before the header. Restore the original active styling on every visible draw.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Fail safely on a bridge that rejects spaces
- Options were indefinite rejected writes, a global clear or substituting generic text only for a rejected label.
- Choice is borderless generic text only on an explicit idle validation refusal. A visible fallback is a physical blanking failure, but replaces private text and keeps talk available. Log without content. Other failures retain bounded retries and unknown-version click suppression.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Revalidate phone content on wake
- Options were cached replay, waiting for the long poll, a parallel request or refreshing the existing poll immediately.
- Choice is an empty-cursor refresh in the single poll loop for phone views, forcing even an unchanged version to draw. A pre-wake reply may have expired or become private. The loop already handles token changes, retries and version echoes. Keep local pairing and error redraws independent.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Verify the actual display writes
- Options were asserting only screen labels, mocking the whole runtime or passing a recording display into the same draw function used by the plugin.
- Choice is the shared draw function beside sdkStore plus a pinned Studio pixel check. The current fake draw cannot detect a surviving outline, wrong ID or failure between writes.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - One 0.1.2 import
- Options were retaining 0.1.1, separate plugin imports or a single patch bump.
- Choice is 0.1.2 for 062. The reviewed 060 measurements and current plan leave both rectangles unchanged and paging on the phone. One Desktop Studio import can carry idle clearing alongside the phone update without coupling branches.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Stop unfinished pre-wake draws
- Options were letting every queued write finish or checking the state request's identity through its draw.
- Choice is to reuse the request identity. A disconnected draw may be sleeping before a retry when the glasses reconnect. Allow a call already sent to settle, skip further stale payloads and withhold acknowledgement until the fresh view is drawn.
- By Planner (GPT-6.3 Astra)

## 2026-12-19 - Wake requests a refresh and leaves completion to the poll loop
- Options were waiting for the new phone draw in `redraw()` or letting the existing loop finish it.
- Choice is to return immediately after requesting a phone refresh. Local replay still returns the queued draw promise. Both event hooks already ignore the return value. Tests answer the fresh GET explicitly.
- The GET forwards the existing 40-second timeout to its controller until the response is read. This works without `AbortSignal.any` or a second timeout path. Wake also aborts the draw's signal so clicks stop immediately on an interrupted write.
- By Coder (GPT-6.3 Astra)

# Buddy on MemoMind glasses

The plugin (`plugin/`) runs in the MemoMind app and talks to Buddy at `http://127.0.0.1:8765/glasses/*`. Buddy's side is
`Glasses.java`; the switch is Settings → Other devices → MemoMind glasses (`buddy_settings glasses on`).

## Versions

**Pages for long replies need plugin 0.1.1, so a re-import is required for them**: build, "Import" (below), then pair
again. With 0.1.0 left on the glasses everything else works, and a long reply is cut at 280 characters as before. Why
Buddy pages only for 0.1.1: 0.1.0 can send a click for a screen it has not drawn yet (after a reconnect, or a failed
write), which Buddy would take for a talk click on a page.

## Build (on the phone, in Buddy's Linux)

```
glasses/build.sh
```

Needs bash, curl, Node and sha256sum. It fetches three MemoMind SDK files at commit `72cf1d8` (checked against pinned
SHA-256, cached in `glasses/.sdk/`, so a second build is offline) and writes `glasses/out/buddy-glasses/` (the plugin
folder) and `glasses/out/buddy-glasses.mmpkg`. Tests of the plugin's logic: `node --test glasses/test/*.test.mjs`.

## Import

The spike (decisions.md, 2026-12-16) found that MemoMind's Developer Workbench accepts a plugin only from **Desktop
Studio signed in with your developer account** (ownership is checked on MemoMind's server by the manifest id). A package
served from the phone over MMAPP/1 is refused ("only accessible to its developer"), so there is no `serve.py`.

1. Copy `glasses/out/buddy-glasses/` to the Studio workspace on your computer, next to the other examples
   (`PhoneSDK/examples/buddy-glasses`, with `manifest.json` at its top level).
2. In Desktop Studio pick it as the web plugin, with the GM Web Bridge v2 glasses plugin, and show the QR code.
3. In the MemoMind app: Settings → Memo Lab → Developer Workbench → Scan to open app. Scan the QR, or type the
   computer's address and port 18765.
4. Open the plugin, click the glasses (or tap **Pair**), and allow the card on the phone when its code matches.

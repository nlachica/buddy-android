// Wires buddy.js to MemoMind's web SDK and the glasses. The logic is in buddy.js.
import { createGMPlugin } from './vendor/gm-plugin-web-sdk.esm.js';
import { createBuddy, sdkDraw, sdkStore } from './buddy.js';

const $ = (id) => document.getElementById(id);
const say = (s) => { $('status').textContent = s; };
let dead = false;

try {
  const gm = createGMPlugin({ timeoutMs: 12000 });
  await gm.ready();
  const buddy = createBuddy({
    base: 'http://127.0.0.1:8765',
    fetch: (...a) => fetch(...a),
    sleep: (ms) => new Promise((r) => setTimeout(r, ms)), // backoff only; the loop is clocked by Buddy's long poll
    store: sdkStore(gm.storage),
    alive: () => !dead,
    onCode: (c) => { $('code').textContent = c; },
    draw: async (...args) => {
      try {
        await sdkDraw(gm.display, say, ...args);
      } catch (e) {
        if (e && (e.code === 'RUNTIME_CLOSED' || e.code === 'RUNTIME_REPLACED')) dead = true;
        throw e;
      }
    },
  });
  gm.device.onButton((e) => { void buddy.press(e); });
  gm.device.onConnection((e) => { if (e.connected) void buddy.redraw(); });
  gm.on('runtime.lifecycleChanged', (e) => { if (e && e.state === 'running') void buddy.redraw(); });
  await gm.device.subscribeEvents(['button', 'connection']);
  $('pair').addEventListener('click', () => { void buddy.pair(); });
  void buddy.run();
} catch (e) {
  say('Glasses bridge not available: ' + (e && e.message ? e.message : e));
}

// Wires buddy.js to MemoMind's web SDK and the glasses. The logic is in buddy.js.
import { createGMPlugin } from './vendor/gm-plugin-web-sdk.esm.js';
import { createBuddy } from './buddy.js';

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
    store: {
      get: (k) => gm.storage.get(k),
      set: (k, v) => gm.storage.set(k, v),
      remove: (k) => gm.storage.remove(k),
    },
    alive: () => !dead,
    onCode: (c) => { $('code').textContent = c; },
    draw: async (status, body) => {
      try {
        await gm.display.updateText({ id: 1, x: 10, y: 10, width: 580, height: 60, border: 0, radius: 0, text: status });
        await gm.display.updateText({ id: 2, x: 10, y: 80, width: 580, height: 260, border: 1, radius: 8, text: body });
        say(status + ': ' + body);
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

// Pure logic of the Buddy glasses plugin. Everything the outside world offers comes in as an argument, so
// test/buddy.test.mjs runs it in Node.
export const TALK = { button: 'primary', action: 'single' }; // the click that starts a turn; Buddy has the same constant
const BACKOFF = [2000, 5000, 15000, 30000];
const OFF = 'The glasses switch is off.\nTurn it on in Buddy: Settings > Other devices.';
const LABEL = {
  listening: ['Listening', 'Speak now'],
  thinking: ['Thinking', '...'],
  waiting: ['Approval needed', '...'],
  reply: ['Buddy', '...'],
  note: ['Buddy', '...'],
  idle: ['Buddy', 'Click to talk'],
};

// Only the phone can declare idle. Listening and thinking also have empty text.
export function screen({ state, text, v = '' }) {
  if (state === 'idle') return [null, null];
  const [status, body] = LABEL[state] || LABEL.idle;
  // A v starting with 'p' is a page a click turns: the status line says so, which no reply's own words can.
  return [v.startsWith('p') ? 'Buddy: click for next page' : status, text || body];
}

// The SDK's storage.get answers {value} (value null when the key is missing), not the bare value.
export const sdkStore = (s) => ({
  get: async (k) => ((await s.get(k)) || {}).value ?? null,
  set: (k, v) => s.set(k, v),
  remove: (k) => s.remove(k),
});

export async function sdkDraw(display, say, status, body, signal) {
  const idle = status === null;
  const header = { id: 1, x: 10, y: 10, width: 580, height: 60, border: 0, radius: 0, text: status ?? ' ' };
  const box = { id: 2, x: 10, y: 80, width: 580, height: 260, border: idle ? 0 : 1, radius: idle ? 0 : 8, text: body ?? ' ' };
  // The SDK rejects empty strings. Replace private text first, without clearing other labels.
  if (idle) say('');
  for (const label of idle ? [box, header] : [header, box]) {
    if (signal?.aborted) return;
    try { await display.updateText(label); } catch (e) {
      if (signal?.aborted || !idle || e?.code !== 'INVALID_REQUEST') throw e;
      console.warn('Buddy: blank label refused, using generic text');
      await display.updateText({ ...label, text: LABEL.idle[label.id - 1] });
    }
  }
  if (!idle && !signal?.aborted) say(status + ': ' + body);
}

export function createBuddy({ base, fetch, draw, sleep, store, alive = () => true, onCode = () => {} }) {
  // drawnV is what the display holds: a state's v, '' for a message of our own, null when unknown (a failed write).
  let token = null, v = '', drawnV = null, local = null, msg = null, tries = 0, wake = null, pairing = false;
  let poll = null;
  let chain = Promise.resolve();

  // Both boxes, repeated up to twice (BUSY, RATE_LIMITED). True once both were written.
  const write = async (status, body, signal) => {
    for (let i = 0; ; i++) {
      if (signal?.aborted) return false;
      try { await draw(status, body, signal); return true; } catch {
        if (signal?.aborted || !alive()) return false;
        if (i === 2) {
          if (status === null) console.warn('Buddy: idle display write failed');
          return false;
        }
        await sleep(1000);
      }
    }
  };
  const show = (status, body, ver = '', signal) => {
    local = ver === '' ? [status, body] : null;
    return (chain = chain.then(async () => {
      if (signal?.aborted) return false;
      // A wake during this draw leaves a partial screen, even while the SDK call is still pending.
      signal?.addEventListener('abort', () => { drawnV = null; });
      // The next-page status line may show before the write ends: a click made on it must not start a turn.
      if (ver.startsWith('p') && !drawnV?.startsWith('p')) drawnV = null;
      const ok = await write(status, body, signal) && !signal?.aborted;
      drawnV = ok ? ver : null; // only here, when the write ends: until then the display holds the old one
      return ok;
    }));
  };
  // A message of our own; the same message twice is drawn once.
  const says = async (body) => {
    if (msg === body) return;
    if (await show('Buddy', body)) msg = body; // cached only once drawn, so an identical answer retries a failed draw
  };
  const api = async (path, init = {}) => {
    const r = await fetch(base + path, {
      ...init,
      headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      signal: init.signal ?? AbortSignal.timeout(40000),
    });
    return { status: r.status, body: await r.json().catch(() => ({})) };
  };
  // Storage may time out; the in-memory state is what matters, so a failed removal is ignored (a stale token 401s again).
  const lose = async () => { token = null; v = ''; try { await store.remove('token'); } catch {} };

  async function run() {
    token = (await store.get('token').catch(() => null)) || null; // a failed read is an unpaired start
    while (alive()) {
      if (!token) {
        await says('Click to pair');
        if (!token) await new Promise((r) => { wake = r; }); // pair() wakes it
        continue;
      }
      let res;
      const t = token, fresh = v === '';
      const request = poll = new AbortController();
      // Wake can also interrupt the draw. The 40 s network timeout ends with the GET.
      const timeout = AbortSignal.timeout(40000);
      const abort = () => request.abort();
      timeout.addEventListener('abort', abort);
      try {
        res = await api('/glasses/state?v=' + encodeURIComponent(v) + '&pages=1', { signal: request.signal });
      } catch { res = null; } finally { timeout.removeEventListener('abort', abort); }
      if (poll !== request || token !== t) continue; // wake or new pairing superseded this poll
      if (request.signal.aborted) res = null;
      if (res && res.status === 401) { await lose(); continue; }
      if (res && res.status === 403 && res.body.error === 'off') { await says(OFF); await sleep(30000); continue; }
      if (!res || res.status !== 200) {
        await says('Buddy not reachable');
        await sleep(BACKOFF[Math.min(tries++, BACKOFF.length - 1)]);
        continue;
      }
      tries = 0; msg = null; v = res.body.v;
      // A failed write: forget v, so Buddy answers the next poll at once and the write is tried again.
      if ((fresh || v !== drawnV) && !(await show(...screen(res.body), v, request.signal))) v = '';
    }
  }

  // Replay only local messages. A phone view may have expired, so request a fresh one in run().
  const redraw = () => {
    if (local) return show(...local);
    const old = poll;
    poll = null;
    v = '';
    old?.abort();
  };

  async function pair() {
    if (pairing) return;
    pairing = true; msg = null;
    try {
      const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1e6).padStart(6, '0');
      onCode(code);
      await show('Pairing', `Code ${code}\nApprove it on the phone.`);
      const res = await api('/glasses/pair', { method: 'POST', body: JSON.stringify({ code }) });
      if (res.status === 200 && res.body.token) {
        token = res.body.token; msg = null;
        try { await store.set('token', token); } catch {} // unsaved, it lasts until the page reloads
        if (wake) wake();
      } else {
        await says(res.body.error === 'off' ? OFF : 'Pairing failed: ' + (res.body.error || res.status));
      }
    } catch { await says('Buddy not reachable'); } finally { pairing = false; onCode(''); }
  }

  async function press(e) {
    if (!e || e.button !== TALK.button || e.action !== TALK.action) return;
    if (!token) return pair();
    if (drawnV === null) return; // a click is only about what the display holds (Buddy pages by it)
    let res;
    const t = token;
    try {
      res = await api('/glasses/event', { method: 'POST', body: JSON.stringify({ event: 'button', action: TALK.action, v: drawnV }) });
    } catch { return; }
    if (token !== t) return;
    if (res.status === 401) await lose();
    else if (res.body.result === 'failed') await says("Couldn't start: " + (res.body.reason || 'unknown'));
  }

  return { run, press, pair, redraw };
}

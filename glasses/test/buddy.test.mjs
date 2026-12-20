import test from 'node:test';
import assert from 'node:assert/strict';
import { createBuddy, sdkDraw, sdkStore, screen, TALK } from '../plugin/buddy.js';

const reply = (status, body) => ({ status, json: async () => body });

// A scripted Buddy: `answers` are consumed by state polls in order; when they run out the poll ends the run.
function rig({ answers = [], token = 'tok', drawFails = 0, onPost } = {}) {
  const drawn = [], posts = [], sleeps = [], urls = [], saved = { token };
  let polls = 0, fails = drawFails, alive = true;
  const fetch = async (url, init = {}) => {
    if (init.method === 'POST') {
      posts.push({ url, body: JSON.parse(init.body), auth: init.headers.Authorization });
      return (onPost ? onPost(url) : reply(200, { result: 'listening' }));
    }
    urls.push(url);
    const a = answers[polls++];
    if (!a) { alive = false; return reply(200, { v: 'end', state: 'idle', text: '' }); }
    if (a instanceof Error) throw a;
    return a;
  };
  const draw = async (status, body) => { if (fails > 0) { fails--; throw new Error('BUSY'); } drawn.push([status, body]); };
  const store = {
    get: async (k) => saved[k], set: async (k, x) => { saved[k] = x; }, remove: async (k) => { delete saved[k]; },
  };
  const buddy = createBuddy({ base: 'http://x', fetch, draw, sleep: async (ms) => { sleeps.push(ms); }, store, alive: () => alive });
  return { buddy, drawn, posts, sleeps, urls, saved };
}
const st = (v, state, text = '') => reply(200, { v, state, text });

test('screen: only explicit idle clears both labels', () => {
  assert.deepEqual(screen({ state: 'listening', text: '' }), ['Listening', 'Speak now']);
  assert.deepEqual(screen({ state: 'thinking', text: '' }), ['Thinking', '...']);
  assert.deepEqual(screen({ state: 'waiting', text: 'Send the mail?' }), ['Approval needed', 'Send the mail?']);
  assert.deepEqual(screen({ state: 'reply', text: 'It is 3 pm.' }), ['Buddy', 'It is 3 pm.']);
  assert.deepEqual(screen({ state: 'idle', text: 'stray', v: 'p1' }), [null, null]);
  assert.deepEqual(screen({ state: 'nonsense', text: '' }), ['Buddy', 'Click to talk']);
});

test('draws only when v changes', async () => {
  const r = rig({ answers: [st('a', 'idle'), st('a', 'idle'), st('b', 'reply', 'Hi')] });
  await r.buddy.run();
  assert.deepEqual(r.drawn, [[null, null], ['Buddy', 'Hi'], [null, null]]); // last: the end marker
});

test('a refused write is repeated, then tried again with the next poll', async () => {
  const once = rig({ answers: [st('a', 'reply', 'Hi')], drawFails: 1 });
  await once.buddy.run();
  assert.deepEqual(once.drawn[0], ['Buddy', 'Hi']); // second try worked
  assert.deepEqual(once.sleeps, [1000]);

  const never = rig({ answers: [st('a', 'reply', 'Hi'), st('a', 'reply', 'Hi')], drawFails: 3 });
  await never.buddy.run();
  assert.deepEqual(never.sleeps, [1000, 1000]); // 3 tries, then no more
  assert.equal(never.urls[1], 'http://x/glasses/state?v=&pages=1'); // v forgotten: Buddy answers at once
  assert.deepEqual(never.drawn[0], ['Buddy', 'Hi']); // the next answer, same v, draws again
});

test('backs off 2, 5, 15, 30, 30 s and says so once', async () => {
  const down = new Error('net');
  const r = rig({ answers: [down, down, down, down, down, st('a', 'idle')] });
  await r.buddy.run();
  assert.deepEqual(r.sleeps, [2000, 5000, 15000, 30000, 30000]);
  assert.equal(r.drawn.filter(([, b]) => b === 'Buddy not reachable').length, 1);
});

test('401 drops the token and asks to pair', async () => {
  const r = rig({ answers: [reply(401, { error: 'token' })] });
  const run = r.buddy.run();
  await new Promise((s) => setTimeout(s, 10));
  assert.equal(r.saved.token, undefined);
  assert.deepEqual(r.drawn.at(-1), ['Buddy', 'Click to pair']);
  await r.buddy.redraw();
  assert.deepEqual(r.drawn, Array(2).fill(['Buddy', 'Click to pair']));
  void run; // waits for a pairing, like the page does
});

test('403 off says where the switch is, then looks again in 30 s', async () => {
  const r = rig({ answers: [reply(403, { error: 'off' }), st('a', 'idle')] });
  await r.buddy.run();
  assert.match(r.drawn[0][1], /Settings > Other devices/);
  assert.deepEqual(r.sleeps, [30000]);
});

test('only the talk click posts, with the v on screen and the token', async () => {
  const r = rig({ answers: [st('a', 'idle')] });
  await r.buddy.run();
  await r.buddy.press({ button: 'primary', action: 'double' });
  await r.buddy.press({ button: 'primary', action: 'release' });
  await r.buddy.press({ button: 'secondary', action: TALK.action });
  assert.equal(r.posts.length, 0);
  await r.buddy.press({ button: TALK.button, action: TALK.action });
  assert.deepEqual(r.posts, [{ url: 'http://x/glasses/event', body: { event: 'button', action: 'single', v: 'end' }, auth: 'Bearer tok' }]);
});

test('a failed start is shown with its reason', async () => {
  const r = rig({ answers: [st('a', 'idle')], onPost: () => reply(200, { result: 'failed', reason: 'no microphone permission' }) });
  await r.buddy.run();
  await r.buddy.press({ button: TALK.button, action: TALK.action });
  assert.deepEqual(r.drawn.at(-1), ['Buddy', "Couldn't start: no microphone permission"]);
});

test('unpaired click pairs: code shown, token stored, loop wakes', async () => {
  const codes = [];
  const drawn = [], saved = {};
  let polls = 0, alive = true;
  const buddy = createBuddy({
    base: 'http://x', alive: () => alive, sleep: async () => {}, onCode: (c) => codes.push(c),
    draw: async (s, b) => { drawn.push([s, b]); },
    store: { get: async (k) => saved[k], set: async (k, x) => { saved[k] = x; }, remove: async (k) => { delete saved[k]; } },
    fetch: async (url, init = {}) => {
      if (init.method === 'POST') { assert.match(JSON.parse(init.body).code, /^[0-9]{6}$/); return reply(200, { token: 'new' }); }
      assert.equal(init.headers.Authorization, 'Bearer new');
      if (polls++) alive = false;
      return st('a', 'reply', 'Hi');
    },
  });
  const run = buddy.run();
  await new Promise((s) => setTimeout(s, 10));
  assert.deepEqual(drawn.at(-1), ['Buddy', 'Click to pair']);
  await buddy.press({ button: TALK.button, action: TALK.action });
  await run;
  assert.equal(saved.token, 'new');
  assert.match(drawn.find(([s]) => s === 'Pairing')[1], /Code [0-9]{6}/);
  assert.equal(codes[0], codes[0].match(/^[0-9]{6}$/)[0]);
  assert.equal(codes.at(-1), '');
  assert.deepEqual(drawn.at(-1), ['Buddy', 'Hi']);
});

test('pairing refused is shown and nothing is stored', async () => {
  const saved = {}, drawn = [];
  const buddy = createBuddy({
    base: 'http://x', sleep: async () => {}, draw: async (s, b) => { drawn.push([s, b]); },
    store: { get: async () => null, set: async (k, x) => { saved[k] = x; }, remove: async () => {} },
    fetch: async () => reply(403, { error: 'denied' }),
  });
  await buddy.pair();
  assert.deepEqual(drawn.at(-1), ['Buddy', 'Pairing failed: denied']);
  assert.equal(saved.token, undefined);
});

test('the SDK store: a saved token is read from {value}, a missing key gives null', async () => {
  const data = { token: 'saved' };
  const s = sdkStore({ get: async (k) => ({ value: k in data ? data[k] : null }), set: async (k, v) => { data[k] = v; }, remove: async (k) => { delete data[k]; } });
  assert.equal(await s.get('token'), 'saved');
  await s.remove('token');
  assert.equal(await s.get('token'), null);
  // a reload with the saved token sends it as the bearer, not "[object Object]"
  const auths = [];
  const sdk = { get: async () => ({ value: 'saved' }), set: async () => {}, remove: async () => {} };
  const buddy = createBuddy({
    base: 'http://x', draw: async () => {}, sleep: async () => {}, store: sdkStore(sdk), alive: () => auths.length === 0,
    fetch: async (u, init) => { auths.push(init.headers.Authorization); return reply(200, { v: 'a', state: 'idle', text: '' }); },
  });
  await buddy.run();
  assert.deepEqual(auths, ['Bearer saved']);
});

test('a first launch with {value: null} asks to pair', async () => {
  const drawn = [];
  const sdk = { get: async () => ({ value: null }), set: async () => {}, remove: async () => {} };
  let alive = true;
  const buddy = createBuddy({
    base: 'http://x', draw: async (a, b) => { drawn.push([a, b]); alive = false; }, sleep: async () => {}, store: sdkStore(sdk),
    alive: () => alive, fetch: async () => { throw new Error('no request without a token'); },
  });
  void buddy.run(); // waits for a click to pair, so it is not awaited
  await new Promise((r) => setTimeout(r, 20));
  assert.deepEqual(drawn, [['Buddy', 'Click to pair']]);
});

test('an identical message is drawn again after the bounded attempts failed', async () => {
  const r = rig({ answers: [reply(403, { error: 'off' }), reply(403, { error: 'off' }), reply(403, { error: 'off' }), reply(403, { error: 'off' })], drawFails: 3 });
  await r.buddy.run();
  assert.ok(r.drawn.some(([, b]) => b.startsWith('The glasses switch is off')));
});

const tick = (ms = 10) => new Promise((r) => setTimeout(r, ms));
const press = (b) => b.press({ button: TALK.button, action: TALK.action });

test('a failed storage read starts unpaired', async () => {
  const drawn = [];
  const buddy = createBuddy({
    base: 'http://x', draw: async (a, b) => { drawn.push([a, b]); }, sleep: async () => {},
    store: { get: async () => { throw new Error('timeout'); }, set: async () => {}, remove: async () => {} },
    fetch: async () => { throw new Error('no request without a token'); },
  });
  void buddy.run();
  await tick();
  assert.deepEqual(drawn, [['Buddy', 'Click to pair']]);
});

test('a failed storage removal on 401 still asks to pair', async () => {
  const drawn = [];
  const buddy = createBuddy({
    base: 'http://x', draw: async (a, b) => { drawn.push([a, b]); }, sleep: async () => {},
    store: { get: async () => 'old', set: async () => {}, remove: async () => { throw new Error('timeout'); } },
    fetch: async () => reply(401, { error: 'token' }),
  });
  void buddy.run();
  await tick();
  assert.deepEqual(drawn.at(-1), ['Buddy', 'Click to pair']);
});

test('a failed save after approval still polls with the approved token', async () => {
  const auths = [];
  let alive = true;
  const buddy = createBuddy({
    base: 'http://x', draw: async () => {}, sleep: async () => {}, alive: () => alive,
    store: { get: async () => null, set: async () => { throw new Error('timeout'); }, remove: async () => {} },
    fetch: async (url, init = {}) => {
      if (init.method === 'POST') return reply(200, { token: 'new' });
      auths.push(init.headers.Authorization); alive = false;
      return st('a', 'idle');
    },
  });
  const run = buddy.run();
  await tick();
  await press(buddy);
  await run;
  assert.deepEqual(auths, ['Bearer new']);
});

test('a late 401 for a superseded token does not erase the new pairing', async () => {
  const saved = { token: 'old' }, auths = [];
  let release, polls = 0, alive = true;
  const late = new Promise((r) => { release = r; });
  const buddy = createBuddy({
    base: 'http://x', draw: async () => {}, sleep: async () => {}, alive: () => alive,
    store: { get: async (k) => saved[k], set: async (k, x) => { saved[k] = x; }, remove: async (k) => { delete saved[k]; } },
    fetch: async (url, init = {}) => {
      if (init.method === 'POST') return reply(200, { token: 'new' });
      auths.push(init.headers.Authorization);
      if (polls++ === 0) { await late; return reply(401, { error: 'token' }); }
      alive = false;
      return st('a', 'idle');
    },
  });
  const run = buddy.run();
  await tick();
  await buddy.pair(); // approved while the old poll is still out
  release(); // the old poll answers 401 last
  await run;
  assert.equal(saved.token, 'new');
  assert.deepEqual(auths, ['Bearer old', 'Bearer new']);
});

test('a late 401 on a click for a superseded token does not erase the new pairing', async () => {
  const saved = { token: 'old' };
  let release, alive = true;
  const late = new Promise((r) => { release = r; });
  const buddy = createBuddy({
    base: 'http://x', draw: async () => {}, sleep: async () => {}, alive: () => alive,
    store: { get: async (k) => saved[k], set: async (k, x) => { saved[k] = x; }, remove: async (k) => { delete saved[k]; } },
    fetch: async (url, init = {}) => {
      if (url.endsWith('/glasses/pair')) return reply(200, { token: 'new' });
      if (init.method === 'POST') { await late; return reply(401, { error: 'token' }); }
      alive = false;
      return st('a', 'idle');
    },
  });
  await buddy.run(); // one poll with the old token, then the loop ends
  const click = press(buddy);
  await tick();
  await buddy.pair();
  release();
  await click;
  assert.equal(saved.token, 'new');
});

// ---------------------------------------------------------------- pages: a click is about what the display holds

const header = (text) => ({ id: 1, x: 10, y: 10, width: 580, height: 60, border: 0, radius: 0, text });
const box = (text, border = 1) => ({ id: 2, x: 10, y: 80, width: 580, height: 260, border, radius: border ? 8 : 0, text });
const blank = [box(' ', 0), header(' ')];
const other = { id: 3, text: 'Other' };
const poll = (v) => 'http://x/glasses/state?v=' + v + '&pages=1';

// A Buddy whose state polls wait for answer(); draws can fail (fails) or be held open (hold() gives the release).
async function live() {
  const drawn = [], posts = [], urls = [], calls = [], sleeps = [];
  const labels = new Map([[1, header('Buddy')], [2, box('old secret')], [3, other]]);
  const h = { drawn, posts, urls, calls, sleeps, labels, mirror: 'old secret', fails: 0, held: null, onPost: () => ({ result: 'page' }) };
  const display = {
    async updateText(label) {
      calls.push(label);
      if (h.fails > 0) { h.fails--; throw new Error('BUSY'); }
      if (h.held) await h.held;
      if (h.beforeWrite) await h.beforeWrite(label);
      labels.set(label.id, label);
    },
  };
  let next;
  h.buddy = createBuddy({
    base: 'http://x', sleep: async (ms) => { sleeps.push(ms); await h.sleeping; },
    store: { get: async () => 'tok', set: async () => {}, remove: async () => {} },
    draw: async (s, b, signal) => {
      await sdkDraw(display, (text) => { h.mirror = text; }, s, b, signal);
      if (!signal?.aborted) drawn.push([s, b]);
    },
    fetch: async (url, init = {}) => {
      if (init.method === 'POST') {
        h.auth = init.headers.Authorization;
        h.postSignal = init.signal;
        posts.push(JSON.parse(init.body));
        return reply(200, h.onPost());
      }
      urls.push(url);
      h.signal = init.signal;
      return new Promise((resolve, reject) => {
        next = resolve;
        init.signal.addEventListener('abort', () => {
          if (!h.ignoreAbort) reject(init.signal.reason);
        });
      });
    },
  });
  h.answer = async (res) => { next(res); await tick(); };
  h.wake = async () => { await h.buddy.redraw(); await tick(); };
  h.hold = () => { let release; h.held = new Promise((r) => { release = r; }); return async () => { h.held = null; release(); await tick(); }; };
  h.clickV = async () => { const n = posts.length; await press(h.buddy); return posts.length > n ? posts.at(-1).v : null; };
  void h.buddy.run(); // the last poll is never answered
  await tick();
  return h;
}
const page1 = () => st('p1', 'reply', '1/3 - click for more\none');
const nexts = { middle: st('p2', 'reply', '2/3 - click for more\ntwo'), last: st('l', 'reply', '3/3 - end\nthree'), idle: st('i', 'idle') };

function assertBlank(h) {
  assert.deepEqual([...h.labels.values()], [header(' '), box(' ', 0), other]);
  assert.equal(h.mirror, '');
}

test('paired startup clears just Buddy once, echoes idle and listens on a single click', async () => {
  const h = await live();
  await h.answer(nexts.idle);
  assertBlank(h);
  assert.deepEqual(h.urls, [poll(''), poll('i')]);
  await h.answer(nexts.idle);
  assert.deepEqual(h.calls, blank);
  await h.buddy.press({ ...TALK, action: 'double' });
  await h.buddy.press({ ...TALK, button: 'secondary' });
  await press(h.buddy);
  assert.equal(h.auth, 'Bearer tok');
  assert.deepEqual(h.posts, [{ event: 'button', action: 'single', v: 'i' }]);
  await h.answer(st('l', 'listening'));
  assert.deepEqual(h.calls.slice(2), [header('Listening'), box('Speak now')]);
  assert.equal(h.mirror, 'Listening: Speak now');
  assert.equal(h.urls.at(-1), poll('l'));
});

test('reply and note expiry clear the body first and only acknowledge a complete clear', async () => {
  const h = await live();
  for (const [answer, v, status, text] of [
    [page1(), 'p1', 'Buddy: click for next page', '1/3 - click for more\none'],
    [st('n', 'note', 'Done'), 'n', 'Buddy', 'Done'],
  ]) {
    await h.answer(answer);
    assert.deepEqual(h.calls.slice(-2), [header(status), box(text)]);
    let release;
    h.beforeWrite = ({ id }) => id === 1 && new Promise((r) => { release = r; });
    await h.answer(nexts.idle);
    assert.deepEqual(h.calls.slice(-2), blank);
    assert.equal(h.mirror, '');
    assert.deepEqual(h.labels.get(2), box(' ', 0));
    assert.equal(h.urls.at(-1), poll(v));
    assert.equal(await h.clickV(), v);
    h.beforeWrite = null;
    release();
    await tick();
    assertBlank(h);
    assert.equal(await h.clickV(), 'i');
    assert.equal(h.urls.at(-1), poll('i'));
  }
});

test('incoming views restore the outline from idle and preserve phone privacy placeholders', async () => {
  const h = await live();
  for (const [state, text, status] of [
    ['reply', 'Hi', 'Buddy'], ['waiting', 'Approve?', 'Approval needed'],
    ['reply', 'The reply is on the phone', 'Buddy'], ['waiting', 'Waiting on the phone', 'Approval needed'],
    ['thinking', '', 'Thinking'],
  ]) {
    await h.answer(nexts.idle);
    await h.answer(st('a', state, text));
    assert.deepEqual(h.calls.slice(-2), [header(status), box(text || '...')]);
    assert.equal(h.mirror, status + ': ' + (text || '...'));
    assert.equal(h.urls.at(-1), poll('a'));
  }
  assert.deepEqual(h.posts, []);
});

for (const id of [2, 1]) {
  test(`idle failure on ID ${id} retries the pair twice, suppresses clicks and recovers`, async (t) => {
    const warn = t.mock.method(console, 'warn', () => {});
    const h = await live();
    await h.answer(page1());
    h.beforeWrite = (label) => { if (label.id === id) throw new Error('secret'); };
    await h.answer(nexts.idle);
    assert.deepEqual(h.calls.slice(2), Array(3).fill(id === 2 ? [blank[0]] : blank).flat());
    assert.deepEqual(h.sleeps, [1000, 1000]);
    assert.deepEqual(warn.mock.calls.map((c) => c.arguments), [['Buddy: idle display write failed']]);
    assert.equal(h.mirror, '');
    assert.equal(await h.clickV(), null);
    assert.deepEqual(h.urls, [poll(''), poll('p1'), poll('')]);
    h.beforeWrite = null;
    await h.answer(nexts.idle);
    assertBlank(h);
    assert.equal(await h.clickV(), 'i');
  });

  test(`only the rejected idle label ${id} gets generic borderless text`, async (t) => {
    const warn = t.mock.method(console, 'warn', () => {});
    const h = await live();
    h.beforeWrite = (label) => {
      if (label.id === id && label.text === ' ') throw { code: 'INVALID_REQUEST', message: 'secret' };
    };
    await h.answer(nexts.idle);
    const fallback = id === 2 ? box('Click to talk', 0) : header('Buddy');
    assert.deepEqual(h.calls, id === 2 ? [blank[0], fallback, blank[1]] : [...blank, fallback]);
    assert.deepEqual(h.labels.get(id), fallback);
    assert.equal(h.mirror, '');
    assert.equal(await h.clickV(), 'i');
    assert.deepEqual(warn.mock.calls.map((c) => c.arguments), [['Buddy: blank label refused, using generic text']]);
    h.beforeWrite = null;
    await h.answer(page1());
    await h.answer(nexts.idle);
    assertBlank(h);
  });
}

test('a rejected generic fallback uses the same bounded retry path', async (t) => {
  t.mock.method(console, 'warn', () => {});
  const h = await live();
  h.beforeWrite = () => { throw { code: 'INVALID_REQUEST' }; };
  await h.answer(nexts.idle);
  assert.deepEqual(h.calls, Array(3).fill([blank[0], box('Click to talk', 0)]).flat());
  assert.deepEqual(h.sleeps, [1000, 1000]);
  assert.equal(await h.clickV(), null);
  assert.equal(h.urls.at(-1), poll(''));
});

test('every state poll asks for pages', async () => {
  const h = await live();
  await h.answer(page1());
  assert.deepEqual(h.urls, ['http://x/glasses/state?v=&pages=1', 'http://x/glasses/state?v=p1&pages=1']);
});

test('a click on a page carries its v, and the answer "page" draws nothing', async () => {
  const h = await live();
  await h.answer(page1());
  await press(h.buddy);
  assert.deepEqual(h.posts, [{ event: 'button', action: 'single', v: 'p1' }]);
  assert.equal(h.drawn.length, 1);
  await h.answer(nexts.middle);
  assert.deepEqual(h.drawn.at(-1), ['Buddy: click for next page', '2/3 - click for more\ntwo']);
});

for (const [name, v] of [['idle', 'i'], ['last', 'l']]) {
  test(`after a redraw a click carries the page up until the ${name} screen is drawn`, async () => {
    const h = await live();
    await h.answer(page1());
    await h.wake();
    await h.answer(page1());
    const release = h.hold();
    await h.answer(nexts[name]);
    assert.equal(await h.clickV(), 'p1');
    await release();
    assert.equal(await h.clickV(), v);
  });
}

test('a click while a redraw is still writing carries the page up', async () => {
  const h = await live();
  await h.answer(page1());
  await h.wake();
  assert.equal(await h.clickV(), 'p1');
  const release = h.hold();
  await h.answer(page1());
  assert.equal(await h.clickV(), 'p1');
  await release();
  assert.deepEqual(h.calls.slice(2), h.calls.slice(0, 2));
});

for (const [name, v] of [['middle', 'p2'], ['last', 'l'], ['idle', 'i']]) {
  test(`after a failed write of the ${name} screen a click posts nothing; the next poll draws it again`, async () => {
    const h = await live();
    await h.answer(page1());
    h.fails = 3;
    await h.answer(nexts[name]);
    assert.equal(await h.clickV(), null);
    assert.equal(h.urls.at(-1), 'http://x/glasses/state?v=&pages=1');
    await h.answer(nexts[name]);
    assert.equal(h.drawn.length, 2);
    assert.equal(await h.clickV(), v);
  });
}

test('after a failed redraw a click posts nothing until the next answer is drawn', async () => {
  const h = await live();
  await h.answer(page1());
  h.fails = 3;
  await h.wake();
  await h.answer(page1());
  assert.equal(await h.clickV(), null);
  assert.equal(h.urls.at(-1), poll(''));
  await h.answer(page1());
  assert.equal(await h.clickV(), 'p1');
});

test('a click on a message of our own carries an empty v', async () => {
  const h = await live();
  await h.answer(page1());
  h.onPost = () => ({ result: 'failed', reason: 'busy mic' });
  await press(h.buddy);
  assert.deepEqual(h.drawn.at(-1), ['Buddy', "Couldn't start: busy mic"]);
  assert.equal(await h.clickV(), '');
});

test('a reply that reads like a page is not drawn like one, and a next-page line never starts a turn', async () => {
  const text = '1/2 - click for more\none';
  assert.notDeepEqual(screen({ state: 'reply', text, v: 'pab' }), screen({ state: 'reply', text, v: 'ab' }));
  const h = await live();
  await h.answer(st('pab', 'reply', text));
  await h.answer(st('ab', 'reply', text)); // the same words as a short reply of their own
  assert.deepEqual(h.drawn.map(([s]) => s), ['Buddy: click for next page', 'Buddy']);
  assert.equal(await h.clickV(), 'ab');
  const release = h.hold();
  await h.answer(st('pab', 'reply', text));
  assert.equal(await h.clickV(), null); // the line may be up while the body is still being written
  await release();
  assert.equal(await h.clickV(), 'pab');
});

test('narration redraws without clicks and echoes the final version only after a successful draw', async () => {
  const h = await live();
  await h.answer(page1());
  const rows = Array.from({ length: 7 }, (_, i) => {
    const n = String(i + 8).padStart(2, '0');
    return 'R' + n + 'W'.repeat(24) + 'E' + n;
  });
  const body = '2/3 - click for more\n' + rows.join('\n');
  await h.answer(st('p2', 'reply', body));
  assert.deepEqual(h.drawn.at(-1), ['Buddy: click for next page', body]);
  assert.equal(h.urls.at(-1), 'http://x/glasses/state?v=p2&pages=1');
  h.fails = 3;
  await h.answer(nexts.last);
  assert.equal(h.urls.at(-1), 'http://x/glasses/state?v=&pages=1');
  const release = h.hold();
  await h.answer(nexts.last);
  assert.equal(h.urls.length, 4);
  await release();
  assert.equal(h.urls.at(-1), 'http://x/glasses/state?v=l&pages=1');
  await h.wake();
  let finish;
  h.beforeWrite = ({ id }) => id === 2 && new Promise((r) => { finish = r; });
  await h.answer(nexts.last);
  assert.equal(h.urls.at(-1), poll(''));
  finish();
  await tick();
  assert.equal(h.urls.at(-1), poll('l'));
  assert.deepEqual(h.drawn.slice(-2), Array(2).fill(['Buddy', '3/3 - end\nthree']));
  assert.deepEqual(h.posts, []);
});

test('simultaneous wakes cancel one long poll and restore even unchanged idle', async () => {
  const h = await live();
  await h.answer(nexts.idle);
  const old = h.signal;
  h.labels.set(2, box('stale'));
  h.buddy.redraw();
  await h.wake();
  assert.equal(old.aborted, true);
  assert.deepEqual(h.urls, [poll(''), poll('i'), poll('')]);
  assert.deepEqual(h.sleeps, []);
  assert.deepEqual(h.calls, blank);
  await h.answer(nexts.idle);
  assertBlank(h);
  assert.deepEqual(h.calls, [...blank, ...blank]);
  assert.equal(h.urls.at(-1), poll('i'));
});

test('a late pre-wake answer cannot restore an expired page or overwrite the fresh cursor', async () => {
  const h = await live();
  await h.answer(page1());
  h.ignoreAbort = true;
  await h.wake();
  await h.answer(nexts.middle);
  assert.deepEqual(h.urls, [poll(''), poll('p1'), poll('')]);
  assert.equal(h.calls.length, 2);
  await h.answer(nexts.idle);
  assert.deepEqual(h.calls.slice(2), blank);
  assertBlank(h);
  assert.equal(h.urls.at(-1), poll('i'));
});

for (const phase of ['header', 'body', 'retry']) {
  test(`wake during a reply ${phase} skips stale writes, mirror and echo`, async () => {
    const h = await live();
    await h.answer(nexts.idle);
    let release;
    const held = new Promise((r) => { release = r; });
    if (phase === 'retry') {
      h.fails = 1;
      h.sleeping = held;
    } else {
      h.beforeWrite = ({ id }) => id === (phase === 'header' ? 1 : 2) && held;
    }
    await h.answer(st('a', 'reply', 'expired'));
    await h.wake();
    assert.equal(await h.clickV(), null);
    release();
    await tick();
    assert.deepEqual(h.sleeps, phase === 'retry' ? [1000] : []);
    assert.deepEqual(h.calls.slice(2), phase === 'body' ? [header('Buddy'), box('expired')] : [header('Buddy')]);
    assert.equal(h.mirror, '');
    assert.equal(await h.clickV(), null);
    assert.deepEqual(h.urls, [poll(''), poll('i'), poll('')]);
    await h.answer(nexts.idle);
    assertBlank(h);
    assert.equal(await h.clickV(), 'i');
  });
}

test('a failed idle refresh retries with an empty cursor and restores clicks after both writes', async (t) => {
  t.mock.method(console, 'warn', () => {});
  const h = await live();
  await h.answer(nexts.idle);
  await h.wake();
  h.fails = 3;
  await h.answer(nexts.idle);
  assert.equal(await h.clickV(), null);
  assert.deepEqual(h.sleeps, [1000, 1000]);
  assert.deepEqual(h.urls, [poll(''), poll('i'), poll(''), poll('')]);
  await h.answer(nexts.idle);
  assertBlank(h);
  assert.equal(await h.clickV(), 'i');
});

test('a real poll timeout backs off, and a local warning replays only until a phone view is selected', async (t) => {
  let timeout;
  t.mock.method(AbortSignal, 'timeout', (ms) => {
    assert.equal(ms, 40000);
    timeout = new AbortController();
    return timeout.signal;
  });
  const h = await live();
  timeout.abort();
  await tick();
  assert.deepEqual(h.sleeps, [2000]);
  const pending = h.signal;
  await h.wake();
  assert.equal(pending.aborted, false);
  assert.deepEqual(h.drawn, Array(2).fill(['Buddy', 'Buddy not reachable']));
  h.fails = 3;
  await h.answer(page1());
  await h.wake();
  assert.equal(h.drawn.length, 2);
  await h.answer(nexts.idle);
  assertBlank(h);
});

test('wake leaves a pending talk POST alone and cancels a late idle fallback', async () => {
  const h = await live();
  await h.answer(nexts.idle);
  let finish;
  h.onPost = () => new Promise((resolve) => { finish = resolve; });
  const click = press(h.buddy);
  await h.wake();
  assert.equal(h.postSignal.aborted, false);
  finish({ result: 'listening' });
  await click;
  await h.answer(st('l', 'listening'));
  let reject;
  h.beforeWrite = () => new Promise((_, fail) => { reject = fail; });
  await h.answer(nexts.idle);
  await h.wake();
  reject({ code: 'INVALID_REQUEST' });
  await tick();
  assert.deepEqual(h.calls.slice(4), [blank[0]]);
  assert.deepEqual(h.sleeps, []);
  assert.equal(h.urls.at(-1), poll(''));
  h.beforeWrite = null;
  await h.answer(nexts.idle);
  assertBlank(h);
});

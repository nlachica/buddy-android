// Run with playwright-core on NODE_PATH and Chromium installed.
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {pathToFileURL} = require('node:url');
const {chromium} = require('playwright-core');
const {test} = require('node:test');

const main = __dirname + '/../app/src/main/';
const java = name => readFileSync(main + 'java/app/buddy/assistant/' + name + '.java', 'utf8');

test('Bypass is visible but cannot be granted from the web', async t => {
  const browser = await chromium.launch({executablePath: process.env.CHROMIUM || '/usr/bin/chromium'});
  t.after(() => browser.close());
  const page = await browser.newPage();
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto(pathToFileURL(main + 'assets/web/index.html') + '?demo=1#notes');
  const chip = page.locator('#approvals');
  await chip.waitFor();
  await page.evaluate(() => { chatData.approvals = 'bypass'; drawChat(); });
  assert.equal(await chip.textContent(), 'Approvals · Bypass');
  await chip.click();
  const dialog = page.locator('dialog[open]');
  assert.match(await dialog.innerText(), /Bypass/);
  assert.deepEqual(await dialog.locator('button').allTextContents(), ['Ask', 'Routine allowed', 'Always ask']);
  assert.equal(await dialog.locator('[aria-pressed=true]').count(), 0);
  await page.evaluate(() => { change = body => { window.requested = body; }; });
  await dialog.getByRole('button', {name: 'Ask', exact: true}).click();
  assert.deepEqual(await page.evaluate(() => window.requested), {approvals: ''});
  assert.deepEqual(errors, []);
});

test('phone supplies the label and keeps the existing web grant boundary', () => {
  const devices = java('WebDevices');
  assert.match(devices.split('int[] LABELS =')[1], /R\.string\.chat_approvals_bypass\b/);
  const setter = devices.split('if (in.has("approvals"))')[1].split('hub.setApprovals')[0];
  assert.ok(setter.includes('!java.util.Arrays.asList("", "strict", "routine").contains(mode)'));
  assert.ok(setter.includes('boolean ask = WebPolicy.weaker(old, mode, "strict", "", "routine")'));
  assert.ok(setter.includes('if (ask && !confirm('));
});

test('web settings describe guarded taps using the fork resources', () => {
  const settings = java('WebSettings');
  assert.ok(settings.includes('toggle("tap", R.string.setup_agents_tap, R.string.own_agents_tap_info,'));
  assert.ok(settings.includes('row(t(R.string.perms_title), t(R.string.own_perms_modes_intro))'));
});

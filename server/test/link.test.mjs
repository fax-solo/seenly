import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { afterEach, beforeEach, test } from 'node:test';
import worker from '../src/index.js';
import { localDatabase } from '../local.mjs';

const key = (text) => createHash('sha256').update(text).digest('base64url');
let db, sam;

async function call(method, path, { token, body, from = '1.1.1.1' } = {}) {
  const answer = await worker.fetch(new Request(`https://seenly.test/v1/${path}`, {
    method,
    headers: { 'cf-connecting-ip': from, ...(token && { authorization: `Bearer ${token}` }) },
    body: body && JSON.stringify(body),
  }), { DB: db });
  return { status: answer.status, ...(await answer.json()) };
}
const post = (path, token, body = {}, from) => call('POST', path, { token, body, from });
const signUp = async (name) => (await post('accounts', undefined, { name, login: key(`${name}-pw`), recovery: key(`${name}-code`) }, name)).token;
const startBrowser = (from, device = 'Firefox') => post('browser-codes', undefined, { device }, from);
const claim = (code, { token = sam, from } = {}) => post('link-browser', token, { code }, from);
const linked = async (token = sam, from) => {
  const pending = await startBrowser(from);
  assert.equal((await claim(pending.code, { token, from })).status, 200);
  return pending.token;
};
const statusOf = (pending) => call('POST', 'browser-codes/status', { body: { code: pending.code, token: pending.token } });
const seen = (n, more) => ({ id: `watched-${n}`, title: 'Dark', season: 1, episode: n, minutes: 45, at: Date.now() - 1000 + n, ...more });
const watched = (token = sam) => call('GET', 'watched', { token });
const waits = async (token = sam) => (await call('GET', 'items?since=0', { token })).watched;
const browsers = async (token = sam) => (await call('GET', 'account', { token })).browsers;

beforeEach(async () => { db = localDatabase(); sam = await signUp('sam'); });
afterEach(() => db.close());

test('the browser shows a code, the phone types it, and a finished episode goes to the phone once', async () => {
  const pending = await startBrowser('1.1.1.1', 'Firefox on Windows');
  assert.match(pending.code, /^[2-9A-HJKMNP-Z]{8}$/);
  assert.match(pending.token, /^[A-Za-z0-9_-]{43}$/);
  assert.deepEqual(await statusOf(pending), { status: 200, linked: false, expired: false });

  const answer = await claim(pending.code);
  assert.deepEqual([answer.status, answer.name, answer.device], [200, 'sam', 'Firefox on Windows']);
  assert.deepEqual((await browsers()).map((b) => b.device), ['Firefox on Windows']);
  assert.deepEqual(await statusOf(pending), { status: 200, linked: true, name: 'sam' });
  assert.equal(await waits(), false);

  const browser = pending.token;
  assert.equal((await post('watched', browser, { items: [seen(1), seen(2, { season: null, anime: true, site: 'secret.example' })] })).status, 200);
  assert.equal(await waits(), true);
  const { items } = await watched();
  assert.deepEqual(items.map(({ id, title, season, episode, minutes, anime }) => [id, title, season, episode, minutes, anime]),
    [['watched-1', 'Dark', 1, 1, 45, false], ['watched-2', 'Dark', null, 2, 45, true]]);
  assert.ok(!JSON.stringify(await db.prepare('SELECT * FROM watched').all()).includes('secret'), 'only what is needed is kept');
  assert.equal((await watched()).items.length, 2, 'they stay until the phone kept them');

  // A third arrives while the phone is busy with the first two.
  await post('watched', browser, { items: [seen(3)] });
  await post('watched-kept', sam, { seq: items[1].seq });
  assert.deepEqual((await watched()).items.map((i) => i.id), ['watched-3']);

  // The browser did not hear the answer and hands the same ones in again.
  await post('watched', browser, { items: [seen(1), seen(2), seen(3)] });
  assert.deepEqual((await watched()).items.map((i) => i.id), ['watched-3']);
  await post('watched-kept', sam, { seq: 1e9 });
  assert.equal(await waits(), false);
  assert.ok(!JSON.stringify(await db.prepare('SELECT * FROM watched').all()).includes('Dark'), 'what a phone has is not kept online');
});

test('a code works once, for ten minutes, and is not case or dash sensitive', async () => {
  const pending = await startBrowser();
  const typed = ` ${pending.code.slice(0, 4).toLowerCase()}-${pending.code.slice(4)} `;
  assert.equal((await claim(typed)).status, 200);
  assert.equal((await claim(pending.code)).error, 'wrong_code');
  assert.equal((await statusOf(pending)).linked, true, 'the browser still hears that it linked');

  const late = await startBrowser();
  await db.prepare('UPDATE browser_code SET until = ?').bind(Date.now() - 1).run();
  assert.deepEqual(await statusOf(late), { status: 200, linked: false, expired: true });
  assert.equal((await claim(late.code)).error, 'wrong_code');
  for (const odd of [undefined, '', 7, 'x'.repeat(5000)]) assert.equal((await claim(odd, { from: 'odd' })).status, 401);
  for (const odd of [{}, { code: late.code }, { code: late.code, token: 'x' }]) {
    assert.equal((await call('POST', 'browser-codes/status', { body: odd })).status, 401);
  }

  const both = await startBrowser(), other = await signUp('eve');
  const answers = await Promise.all([claim(both.code, { token: sam }), claim(both.code, { token: other })]);
  assert.deepEqual(answers.map((a) => a.status).sort(), [200, 401]);
});

test('guessing codes is stopped, for the guesser only', async () => {
  const pending = await startBrowser();
  for (let i = 0; i < 10; i++) assert.equal((await claim('22222222', { from: 'thief' })).status, 401);
  assert.equal((await claim(pending.code, { from: 'thief' })).error, 'too_many_tries');
  assert.equal((await claim(pending.code, { from: 'home' })).status, 200);
});

test('a browser can only hand in; a phone token and a browser token are not the same', async () => {
  const browser = await linked();
  for (const [method, path] of [['GET', 'account'], ['GET', 'items'], ['POST', 'items'], ['GET', 'watched'], ['POST', 'watched-kept'],
    ['POST', 'link-browser'], ['POST', 'remove-browser'], ['POST', 'password'], ['POST', 'sign-out'], ['POST', 'delete-account'], ['GET', 'tmdb/movie/1']]) {
    assert.equal((await call(method, path, { token: browser, body: method === 'POST' ? {} : undefined })).error, 'signed_out', path);
  }
  for (const token of [undefined, sam, randomBytes(32).toString('base64url')]) {
    assert.equal((await post('watched', token, { items: [seen(1)] })).status, 401);
    assert.equal((await post('unlink', token)).status, 401);
  }
});

test("nobody gets or removes someone else's", async () => {
  const eve = await signUp('eve'), browser = await linked();
  await post('watched', browser, { items: [seen(1)] });
  assert.deepEqual([(await watched(eve)).items, await waits(eve), await browsers(eve)], [[], false, []]);
  await post('watched-kept', eve, { seq: 1e9 });
  await post('remove-browser', eve, { id: (await browsers())[0].id });
  assert.deepEqual([(await watched()).items.length, (await browsers()).length], [1, 1]);
  // The same id from two people is two episodes.
  await post('watched', await linked(eve), { items: [seen(1)] });
  assert.equal((await watched(eve)).items.length, 1);
});

test('unlinking, from either side', async () => {
  const one = await linked(), two = await linked();
  await post('watched', one, { items: [seen(1)] });
  assert.equal((await post('unlink', one)).status, 200);
  assert.equal((await post('watched', one, { items: [seen(2)] })).error, 'unlinked');
  const [left] = await browsers();
  await post('remove-browser', sam, { id: left.id });
  assert.equal((await post('watched', two, { items: [seen(2)] })).error, 'unlinked');
  assert.equal((await watched()).items.length, 1, 'what was handed in before still arrives');
});

test('a new password, recovery and signing out everywhere end the links; signing out here does not', async () => {
  const ends = [
    () => post('password', sam, { login: key('sam-pw'), newLogin: key('sam-pw') }),
    async () => { sam = (await post('recover', undefined, { name: 'sam', recovery: key('sam-code'), login: key('sam-pw'), newRecovery: key('sam-code') })).token; },
    () => post('sign-out', sam, { everywhere: true }),
  ];
  for (const end of ends) {
    const browser = await linked();
    await end();
    assert.equal((await post('watched', browser, { items: [seen(1)] })).error, 'unlinked');
  }
  sam = (await post('sessions', undefined, { name: 'sam', login: key('sam-pw') })).token;
  const browser = await linked();
  await post('sign-out', sam);
  assert.equal((await post('watched', browser, { items: [seen(1)] })).status, 200);
});

test('deleting the account deletes the links and what waits', async () => {
  const browser = await linked();
  await post('watched', browser, { items: [seen(1)] });
  assert.equal((await post('delete-account', sam, { login: key('sam-pw') })).status, 200);
  for (const table of ['browser', 'watched']) assert.equal((await db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0, table);
  assert.equal((await post('watched', browser, { items: [seen(1)] })).status, 401);
});

test('odd and endless things are refused, and strange numbers left out', async () => {
  const browser = await linked();
  const bad = [undefined, [], [null], [{}], [seen(1, { id: 'x' })], [seen(1, { title: ' ' })], [seen(1, { title: 5 })], [seen(1, { at: 'now' })],
    [seen(1, { at: Date.now() + 1e10 })], Array.from({ length: 101 }, (_, i) => seen(i))];
  for (const items of bad) assert.equal((await post('watched', browser, { items })).status, 400, JSON.stringify(items)?.slice(0, 60));
  await post('watched', browser, { items: [seen(1, { title: `\u0000${'x'.repeat(500)}`, season: -1, episode: 1.5, minutes: 'x' })] });
  const [{ title, season, episode, minutes }] = (await watched()).items;
  assert.deepEqual([title.length, season, episode, minutes], [200, null, null, null]);
  for (let i = 0; i < 9; i++) await linked();
  const extra = await startBrowser();
  assert.equal((await claim(extra.code)).error, 'too_many_browsers');
  assert.equal((await browsers()).length, 10);
  // The refused code still works after making room.
  assert.deepEqual(await statusOf(extra), { status: 200, linked: false, expired: false });
  await post('remove-browser', sam, { id: (await browsers())[0].id });
  assert.equal((await claim(extra.code)).status, 200);
  assert.deepEqual(await statusOf(extra), { status: 200, linked: true, name: 'sam' });
});

test('a long list goes in parts, and a full account says so', async () => {
  const browser = await linked();
  for (let part = 0; part < 3; part++) await post('watched', browser, { items: Array.from({ length: 100 }, (_, i) => seen(part * 100 + i)) });
  let got = 0;
  for (;;) {
    const { items } = await watched();
    if (!items.length) break;
    got += items.length;
    await post('watched-kept', sam, { seq: items.at(-1).seq });
  }
  assert.equal(got, 300);
  const { account } = await db.prepare('SELECT account FROM browser LIMIT 1').first();
  await db.prepare(`WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 10000)
    INSERT INTO watched (account, id, body) SELECT ?, 'filler-' || i, '{}' FROM n`).bind(account).run();
  assert.equal((await post('watched', browser, { items: [seen(900)] })).error, 'account_full');
  assert.equal((await post('watched', browser, { items: [{ ...seen(1), id: 'filler-77' }] })).status, 200, 'known ones are no trouble');
});

test('nothing stored gives away a code or a token', async () => {
  const pending = await startBrowser(), browser = pending.token;
  await claim(pending.code);
  const another = await startBrowser();
  const stored = JSON.stringify([await db.prepare('SELECT * FROM browser_code').all(), await db.prepare('SELECT * FROM browser').all()]);
  for (const secret of [browser, pending.code, another.code, another.token]) assert.ok(!stored.includes(secret), 'raw secret kept');
});

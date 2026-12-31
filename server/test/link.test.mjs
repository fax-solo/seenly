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
const newCode = async (token = sam) => (await post('link-code', token)).code;
const link = (code, from) => post('link', undefined, { code, device: 'Firefox' }, from);
const linked = async (token = sam) => (await link(await newCode(token))).token;
const seen = (n, more) => ({ id: `watched-${n}`, title: 'Dark', season: 1, episode: n, minutes: 45, at: Date.now() - 1000 + n, ...more });
const watched = (token = sam) => call('GET', 'watched', { token });
const waits = async (token = sam) => (await call('GET', 'items?since=0', { token })).watched;
const browsers = async (token = sam) => (await call('GET', 'account', { token })).browsers;

beforeEach(async () => { db = localDatabase(); sam = await signUp('sam'); });
afterEach(() => db.close());

test('a finished episode goes from the browser to the phone, once', async () => {
  const answer = await link(await newCode());
  assert.deepEqual([answer.status, answer.name], [200, 'sam']);
  assert.deepEqual((await browsers()).map((b) => b.device), ['Firefox']);
  assert.equal(await waits(), false);

  assert.equal((await post('watched', answer.token, { items: [seen(1), seen(2, { season: null, anime: true, site: 'secret.example' })] })).status, 200);
  assert.equal(await waits(), true);
  const { items } = await watched();
  assert.deepEqual(items.map(({ id, title, season, episode, minutes, anime }) => [id, title, season, episode, minutes, anime]),
    [['watched-1', 'Dark', 1, 1, 45, false], ['watched-2', 'Dark', null, 2, 45, true]]);
  assert.ok(!JSON.stringify(await db.prepare('SELECT * FROM watched').all()).includes('secret'), 'only what is needed is kept');
  assert.equal((await watched()).items.length, 2, 'they stay until the phone kept them');

  // A third arrives while the phone is busy with the first two.
  await post('watched', answer.token, { items: [seen(3)] });
  await post('watched-kept', sam, { seq: items[1].seq });
  assert.deepEqual((await watched()).items.map((i) => i.id), ['watched-3']);

  // The browser did not hear the answer and hands the same ones in again.
  await post('watched', answer.token, { items: [seen(1), seen(2), seen(3)] });
  assert.deepEqual((await watched()).items.map((i) => i.id), ['watched-3']);
  await post('watched-kept', sam, { seq: 1e9 });
  assert.equal(await waits(), false);
  assert.ok(!JSON.stringify(await db.prepare('SELECT * FROM watched').all()).includes('Dark'), 'what a phone has is not kept online');
});

test('a code works once, for ten minutes, and only the newest', async () => {
  const first = await newCode(), second = await newCode();
  assert.match(second, /^[2-9A-HJKMNP-Z]{8}$/);
  assert.equal((await link(first)).error, 'wrong_code');
  assert.equal((await link(` ${second.slice(0, 4).toLowerCase()}-${second.slice(4)} `)).status, 200);
  assert.equal((await link(second)).error, 'wrong_code');
  const late = await newCode();
  await db.prepare('UPDATE link_code SET until = ?').bind(Date.now() - 1).run();
  assert.equal((await link(late)).error, 'wrong_code');
  for (const odd of [undefined, '', 7, 'x'.repeat(5000)]) assert.equal((await link(odd, 'odd')).status, 401);
  const both = await newCode();
  assert.deepEqual((await Promise.all([link(both), link(both)])).map((a) => a.status).sort(), [200, 401]);
});

test('guessing codes is stopped, for the guesser only', async () => {
  const code = await newCode();
  for (let i = 0; i < 10; i++) assert.equal((await link('22222222', 'thief')).status, 401);
  assert.equal((await link(code, 'thief')).error, 'too_many_tries');
  assert.equal((await link(code, 'home')).status, 200);
});

test('a browser can only hand in; a phone token and a browser token are not the same', async () => {
  const browser = await linked();
  for (const [method, path] of [['GET', 'account'], ['GET', 'items'], ['POST', 'items'], ['GET', 'watched'], ['POST', 'watched-kept'],
    ['POST', 'link-code'], ['POST', 'remove-browser'], ['POST', 'password'], ['POST', 'sign-out'], ['POST', 'delete-account'], ['GET', 'tmdb/movie/1']]) {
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
    const browser = await linked(), code = await newCode();
    await end();
    assert.equal((await post('watched', browser, { items: [seen(1)] })).error, 'unlinked');
    assert.equal((await link(code)).error, 'wrong_code');
  }
  sam = (await post('sessions', undefined, { name: 'sam', login: key('sam-pw') })).token;
  const browser = await linked();
  await post('sign-out', sam);
  assert.equal((await post('watched', browser, { items: [seen(1)] })).status, 200);
});

test('deleting the account deletes the links and what waits', async () => {
  const browser = await linked();
  await post('watched', browser, { items: [seen(1)] });
  await newCode();
  assert.equal((await post('delete-account', sam, { login: key('sam-pw') })).status, 200);
  for (const table of ['link_code', 'browser', 'watched']) assert.equal((await db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0, table);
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
  for (let i = 0; i < 10; i++) await linked();
  assert.equal((await link(await newCode())).error, 'too_many_browsers');
  assert.equal((await browsers()).length, 10);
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
  const browser = await linked(), code = await newCode();
  const stored = JSON.stringify([await db.prepare('SELECT * FROM link_code').all(), await db.prepare('SELECT * FROM browser').all()]);
  for (const secret of [browser, code]) assert.ok(!stored.includes(secret));
});

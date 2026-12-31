import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { afterEach, beforeEach, test } from 'node:test';
import worker from '../src/index.js';
import { localDatabase } from '../local.mjs';

const key = (text) => createHash('sha256').update(text).digest('base64url');
let db;
beforeEach(() => { db = localDatabase(); });
afterEach(() => db.close());

async function call(method, path, { token, body, from = '1.1.1.1', vars } = {}) {
  const answer = await worker.fetch(new Request(`https://seenly.test/v1/${path}`, {
    method,
    headers: { 'cf-connecting-ip': from, ...(token && { authorization: `Bearer ${token}` }) },
    body: body && JSON.stringify(body),
  }), { DB: db, ...vars });
  return { status: answer.status, ...(await answer.json()) };
}
const signUp = (name, more) => call('POST', 'accounts', { body: { name, login: key(`${name}-pw`), recovery: key(`${name}-code`), device: 'Phone A' }, from: key(name), ...more });
const signIn = (name, password = `${name}-pw`, from = '2.2.2.2') => call('POST', 'sessions', { body: { name, login: key(password), device: 'Phone B' }, from });
const title = (id, body = '{}') => ({ kind: 'title', key: id, body });
const push = (token, base, ...items) => call('POST', 'items', { token, body: { base, items } });
const pull = (token, since = 0) => call('GET', `items?since=${since}`, { token });

test('sign up, sign in on a second phone, and get everything back', async () => {
  const a = await signUp('sam');
  assert.equal((await push(a.token, 0, title('t1', '{"a":1}'), title('t2'))).seq, 2);
  const b = await signIn('sam');
  const { items, seq, more } = await pull(b.token);
  assert.deepEqual([items.map((i) => i.key), items[0].body, seq, more], [['t1', 't2'], '{"a":1}', 2, false]);
  const { phones } = await call('GET', 'account', { token: b.token });
  assert.deepEqual(phones.map((p) => p.device).sort(), ['Phone A', 'Phone B']);
  assert.equal(phones.filter((p) => p.here).length, 1);
});

test('every way in names the same account', async () => {
  const a = await signUp('sam');
  const b = await signIn('sam');
  const c = await call('POST', 'recover', { body: { name: 'sam', recovery: key('sam-code'), login: key('new'), newRecovery: key('code2') } });
  assert.ok(Number.isInteger(a.created));
  assert.deepEqual([b.created, c.created], [a.created, a.created]);
  assert.deepEqual([a.name, b.name, c.name], ['sam', 'sam', 'sam']);
});

test('names: taken, invalid, not in the kept form, and Arabic', async () => {
  await signUp('sam');
  assert.equal((await signUp('sam')).error, 'name_taken');
  for (const bad of ['ab', 'Sam', 'a b c', 'x'.repeat(31), 'a:b:c', 7]) {
    const { status, error } = await call('POST', 'accounts', { body: { name: bad, login: key('1'), recovery: key('2') }, from: `n${bad}` });
    assert.deepEqual([status, error], [400, 'invalid_name'], String(bad));
  }
  assert.ok((await signUp('سينلي')).token);
});

test('a wrong password and an unknown name give the same answer', async () => {
  await signUp('sam');
  const wrong = await signIn('sam', 'nope'), unknown = await signIn('nobody');
  assert.deepEqual(wrong, unknown);
  assert.deepEqual([wrong.status, wrong.error], [401, 'wrong_login']);
});

test('guessing is stopped, but the owner elsewhere still gets in', async () => {
  await signUp('sam');
  for (let i = 0; i < 10; i++) assert.equal((await signIn('sam', `guess${i}`, 'thief')).status, 401);
  assert.equal((await signIn('sam', 'sam-pw', 'thief')).status, 429);
  assert.equal((await signIn('sam', 'sam-pw', 'home')).status, 200);
});

test('sign-ups are limited per visitor and in total', async () => {
  for (let i = 0; i < 5; i++) assert.equal((await signUp(`one${i}`, { from: 'same' })).status, 200);
  assert.equal((await signUp('one5', { from: 'same' })).status, 429);
  assert.equal((await signUp('late', { vars: { MAX_ACCOUNTS: '5' } })).error, 'signups_closed');
});

test("nobody reads, changes or deletes someone else's things", async () => {
  const sam = await signUp('sam'), eve = await signUp('eve');
  await push(sam.token, 0, title('t1', 'secret'));
  assert.deepEqual((await pull(eve.token)).items, []);
  await push(eve.token, 0, title('t1', 'mine'));
  assert.equal((await pull(sam.token)).items[0].body, 'secret');
  assert.equal((await call('POST', 'delete-account', { token: eve.token, body: { login: key('sam-pw') } })).status, 401);
  assert.equal((await call('POST', 'password', { token: eve.token, body: { login: key('sam-pw'), newLogin: key('x') } })).status, 401);
  await call('POST', 'sign-out', { token: eve.token, body: { everywhere: true } });
  assert.equal((await pull(sam.token)).status, 200);
  for (const token of [undefined, 'x', randomBytes(32).toString('base64url')]) {
    for (const [method, path] of [['GET', 'account'], ['GET', 'items'], ['POST', 'items'], ['POST', 'password'], ['POST', 'sign-out'], ['POST', 'delete-account']]) {
      assert.equal((await call(method, path, { token, body: method === 'POST' ? {} : undefined })).status, 401, path);
    }
  }
});

test('only an up-to-date phone may upload, and of two at once only one wins', async () => {
  const { token } = await signUp('sam');
  const both = await Promise.all([push(token, 0, title('t1', 'a')), push(token, 0, title('t1', 'b'), title('t2'))]);
  assert.deepEqual(both.map((r) => r.status).sort(), [200, 409]);
  const winner = both.find((r) => r.status === 200);
  const { items, seq } = await pull(token);
  assert.equal(seq, winner.seq);
  assert.equal(items.length, winner.seq);
  assert.equal((await push(token, 0, title('t3'))).error, 'behind');
  assert.equal((await push(token, seq, title('t3'))).status, 200);
});

test('a deletion reaches the other phone', async () => {
  const { token } = await signUp('sam');
  await push(token, 0, title('t1'), title('t2'));
  await push(token, 2, title('t1', null));
  assert.deepEqual((await pull(token, 2)).items, [{ kind: 'title', key: 't1', body: null }]);
});

test('a large library arrives whole, page by page', async () => {
  const { token } = await signUp('sam');
  let seq = 0;
  for (let part = 0; part < 5; part++) seq = (await push(token, seq, ...Array.from({ length: 100 }, (_, i) => title(`t${part}-${i}`, 'x'.repeat(4000))))).seq;
  const got = new Set(); let at = 0, pages = 0;
  for (let more = true; more; pages++) {
    const page = await pull(token, at);
    page.items.forEach((i) => got.add(i.key)); ({ seq: at, more } = page);
  }
  assert.deepEqual([got.size, at], [500, 500]);
  assert.ok(pages > 2);
  const { items, bytes } = await call('GET', 'account', { token });
  assert.deepEqual([items, bytes], [500, 2_000_000]);
});

test('sizes are counted right when items are replaced or deleted', async () => {
  const { token } = await signUp('sam');
  await push(token, 0, title('t1', 'x'.repeat(100)), title('t2', 'x'.repeat(50)));
  await push(token, 2, title('t1', 'x'.repeat(10)), title('t2', null), title('t3', 'سين'), title('t4', '😀'));
  await push(token, 6, title('t4', '😀😀'));
  const { items, bytes } = await call('GET', 'account', { token });
  assert.deepEqual([items, bytes], [4, 15]);
});

test('odd uploads are refused', async () => {
  const { token } = await signUp('sam');
  const bad = [[], [{ kind: 'x', key: 'a', body: '' }], [title('')], [title('a'.repeat(201))], [title('a'), title('a')],
    [{ kind: 'title', key: 'a', body: {} }], [{ kind: 'title', key: 'a' }], Array.from({ length: 201 }, (_, i) => title(`${i}`)), [null]];
  for (const items of bad) assert.equal((await push(token, 0, ...items)).status, 400);
  assert.equal((await push(token, 0, title('a', 'x'.repeat(400_001)))).status, 413);
  assert.equal((await pull(token, 5)).error, 'start_over');
  assert.equal((await pull(token, -1)).status, 400);
  assert.equal((await call('GET', 'nowhere')).status, 404);
});

test('a new password ends the other sessions; the recovery code works once', async () => {
  const a = await signUp('sam'), b = await signIn('sam');
  assert.equal((await call('POST', 'password', { token: a.token, body: { login: key('sam-pw'), newLogin: key('new') } })).status, 200);
  assert.deepEqual([(await pull(a.token)).status, (await pull(b.token)).status], [200, 401]);
  assert.equal((await signIn('sam')).status, 401);

  const recover = (code) => call('POST', 'recover', { body: { name: 'sam', recovery: key(code), login: key('third'), newRecovery: key('code2') } });
  assert.equal((await recover('wrong')).error, 'wrong_recovery');
  assert.ok((await recover('sam-code')).token);
  assert.equal((await pull(a.token)).status, 401);
  assert.equal((await recover('sam-code')).status, 401);
  assert.equal((await signIn('sam', 'third')).status, 200);
});

test('deleting the account removes everything and frees the name', async () => {
  const { token } = await signUp('sam');
  await push(token, 0, title('t1'));
  assert.equal((await call('POST', 'delete-account', { token, body: { login: key('nope') } })).status, 401);
  assert.equal((await call('POST', 'delete-account', { token, body: { login: key('sam-pw') } })).status, 200);
  assert.equal((await pull(token)).status, 401);
  for (const table of ['account', 'session', 'item']) assert.equal((await db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0);
  assert.deepEqual((await pull((await signUp('sam', { from: 'again' })).token)).items, []);
});

test('nothing stored gives away a password, a code or a token', async () => {
  const { token } = await signUp('sam');
  const stored = JSON.stringify([await db.prepare('SELECT * FROM account').all(), await db.prepare('SELECT * FROM session').all(), await db.prepare('SELECT * FROM attempt').all()]);
  for (const secret of [token, key('sam-pw'), key('sam-code')]) assert.ok(!stored.includes(secret));
});

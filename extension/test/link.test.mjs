import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { afterEach, beforeEach, test } from 'node:test';
import worker from '../../server/src/index.js';
import { localDatabase } from '../../server/local.mjs';
import { CONSENT, linker, parcel, serverAddress } from '../link.js';

// The real account server, in memory, with a pretend browser in front of it.
const key = (text) => createHash('sha256').update(text).digest('base64url');
let db, phoneToken, stored, given, online, asked, clock, link, during;

const server = async (url, options) => {
  asked.push({ url, body: options.body });
  if (!online) throw new TypeError('offline');
  await during?.();
  return worker.fetch(new Request(url, options), { DB: db });
};
const phone = async (method, path, body) => {
  const answer = await worker.fetch(new Request(`https://seenly.test/v1/${path}`, {
    method, headers: { authorization: `Bearer ${phoneToken}` }, body: body && JSON.stringify(body),
  }), { DB: db });
  return { status: answer.status, ...(await answer.json()) };
};
const claim = (code) => phone('POST', 'link-browser', { code });

let chain = Promise.resolve();
const serial = (work) => { const run = chain.then(work, work); chain = run.catch(() => {}); return run; };
const api = {
  storage: { local: {
    get: async (start) => structuredClone({ ...start, ...Object.fromEntries(Object.keys(start).filter((k) => k in stored).map((k) => [k, stored[k]])) }),
    set: async (next) => { stored = { ...stored, ...structuredClone(next) }; },
  } },
  permissions: { getAll: async () => (given ? { origins: [], data_collection: given } : { origins: [] }) },
  runtime: { getURL: (path) => `moz-extension://x/${path}` },
};
const entry = (n, more) => ({ id: `entry-no-${n}`, key: `dark|1|${n}`, title: 'Dark', season: 1, episode: n, film: false, host: 'site.example', minutes: 45, at: Date.now() - 100_000 + n, ...more });
const finish = (...numbers) => serial(async () => { stored.seen = [...stored.seen, ...numbers.map((n) => entry(n))]; });
const paired = async () => {
  const pending = await link.startLink();
  assert.equal((await claim(pending.code)).status, 200);
  assert.deepEqual(await link.checkLink(), { linked: true, name: 'sam' });
  return pending;
};
const arrived = async () => (await phone('GET', 'watched')).items.map((i) => i.episode);
const left = () => stored.seen.filter((i) => !i.sent).length;

beforeEach(async () => {
  db = localDatabase(); stored = { seen: [] }; given = null; online = true; asked = []; clock = 1e6; during = null;
  const answer = await worker.fetch(new Request('https://seenly.test/v1/accounts', { method: 'POST', body: JSON.stringify({ name: 'sam', login: key('a'), recovery: key('b') }) }), { DB: db });
  phoneToken = (await answer.json()).token;
  link = linker({ api, serial, get: server, address: async () => 'https://seenly.test', now: () => clock, device: async () => 'Firefox (Windows)' });
});
afterEach(() => db.close());

test('nothing is sent before a browser is linked', async () => {
  await finish(1);
  await link.send();
  assert.deepEqual([asked, left(), await link.checkLink()], [[], 1, { pending: false }]);
});

test('linking sends what was seen before, and then each new one, once', async () => {
  await finish(1, 2);
  await paired();
  await link.send();
  assert.deepEqual([await arrived(), left(), stored.link.name], [[1, 2], 0, 'sam']);
  assert.deepEqual((await phone('GET', 'account')).browsers.map((b) => b.device), ['Firefox (Windows)']);
  await finish(3);
  await Promise.all([link.send(), link.send()]);
  assert.deepEqual(await arrived(), [1, 2, 3]);
  const before = asked.length;
  await link.send();
  assert.equal(asked.length, before, 'nothing new, nothing sent');
});

test('the browser shows one code until it runs out', async () => {
  const first = await link.startLink();
  assert.match(first.code, /^[2-9A-HJKMNP-Z]{8}$/);
  const again = await link.startLink();
  assert.deepEqual([again.code, again.until], [first.code, first.until]);
  clock += 10 * 60_000 + 1;
  assert.deepEqual(await link.checkLink(), { expired: true });
  assert.equal(stored.pairing.code, first.code, 'the ran-out code stays for the popup to show');
  assert.ok(stored.pairing.until <= clock);
  const asks = asked.length;
  assert.deepEqual(await link.checkLink(), { expired: true });
  assert.equal(asked.length, asks, 'already checked after expiry, no repeated requests');
  const next = await link.startLink();
  assert.notEqual(next.code, first.code);
  assert.equal(stored.pairing.code, next.code);
});

test('a code linked right before expiry is still accepted on the next check', async () => {
  const pending = await link.startLink();
  assert.equal((await claim(pending.code)).status, 200);
  clock += 10 * 60_000 + 1;
  assert.deepEqual(await link.checkLink(), { linked: true, name: 'sam' });
  assert.equal(stored.link.name, 'sam');
});

test('linking requests do not block storage updates while waiting on the network', async () => {
  const pending = await link.startLink();
  let release, entered;
  const started = new Promise((resolve) => { entered = resolve; });
  during = () => new Promise((resolve) => { release = resolve; entered(); });
  const checking = link.checkLink();
  await started;
  // Must complete while checkLink's network request is still suspended.
  await finish(1);
  assert.equal(stored.seen.length, 1);
  release();
  during = null;
  assert.deepEqual(await checking, { pending: true });
  assert.equal((await claim(pending.code)).status, 200);
});

test('the site is not sent, only whether it is an anime site', async () => {
  const { at } = entry(1);
  assert.deepEqual(parcel(entry(1, { host: 'witanime.com', at })), { id: 'entry-no-1', title: 'Dark', season: 1, episode: 1, minutes: 45, at, anime: true });
  assert.equal(parcel(entry(1)).anime, false);
  await finish(1);
  await paired();
  await link.send();
  assert.ok(!asked.some(({ body }) => body.includes('site.example')));
});

test('a wrong code links nothing, and the browser waits until the phone gets it right', async () => {
  const pending = await link.startLink();
  assert.deepEqual(await claim('AAAA-AAAA'), { status: 401, error: 'wrong_code' });
  assert.deepEqual([stored.link, stored.pairing.code], [null, pending.code]);
  online = false;
  assert.deepEqual(await link.checkLink(), { error: 'offline' });
  online = true;
  assert.deepEqual(await link.checkLink(), { pending: true });
  assert.equal((await claim(pending.code)).status, 200);
  assert.deepEqual(await link.checkLink(), { linked: true, name: 'sam' });
  assert.deepEqual([stored.link.name, stored.link.problem], ['sam', null]);
});

test('Firefox asks for consent first; without it no code is shown', async () => {
  given = [];
  assert.deepEqual(await link.refused(), { error: 'consent' });
  assert.deepEqual([stored.link.problem, stored.pairing], ['consent', null]);
  given = [...CONSENT];
  const pending = await link.startLink();
  assert.equal(stored.link, null);
  assert.match(pending.code, /^[2-9A-HJKMNP-Z]{8}$/);
  assert.equal((await claim(pending.code)).status, 200);
  assert.deepEqual(await link.checkLink(), { linked: true, name: 'sam' });
  assert.equal(stored.link.name, 'sam');
  await link.refused(); // Another permission change must not drop a link that exists.
  assert.equal(stored.link.name, 'sam');
});

test('without a connection it keeps everything and tries again, but not all the time', async () => {
  await paired();
  online = false;
  await finish(1);
  await link.send();
  assert.deepEqual([left(), stored.link.problem], [1, 'offline']);
  const tries = asked.length;
  await link.retry();
  assert.equal(asked.length, tries);
  online = true; clock += 61_000;
  await link.retry();
  assert.deepEqual([await arrived(), left(), stored.link.problem], [[1], 0, null]);
});

test('one finished while sending is neither lost nor marked', async () => {
  await paired();
  await link.send();
  await finish(1);
  let first = true;
  during = async () => { if (first) { first = false; await finish(2); } };
  await link.send();
  assert.deepEqual([await arrived(), left()], [[1, 2], 0]);
});

test('a long list goes in parts, and one odd entry holds nothing up', async () => {
  await finish(...Array.from({ length: 230 }, (_, i) => i + 1));
  stored.seen[120] = { ...stored.seen[120], at: Date.now() + 1e11 }; // The clock was wrong that day.
  await paired();
  await link.send();
  assert.equal(left(), 0);
  const { n } = await db.prepare('SELECT COUNT(*) AS n FROM watched').first();
  assert.equal(n, 229);
});

test('ended on the phone: it stops, says so, and a new code starts afresh', async () => {
  await finish(1);
  await paired();
  await link.send();
  const [{ id }] = (await phone('GET', 'account')).browsers;
  await phone('POST', 'remove-browser', { id });
  await finish(2);
  await link.send();
  assert.deepEqual([stored.link, left()], [{ token: null, name: null, problem: 'ended' }, 2]);
  await paired();
  await link.send();
  assert.deepEqual([await arrived(), stored.link.problem], [[1, 2], null]);
});

test('unlinking here ends it on both sides, also offline here', async () => {
  await paired();
  await link.leave();
  assert.deepEqual([stored.link, (await phone('GET', 'account')).browsers], [null, []]);
  await paired();
  online = false;
  await link.leave();
  assert.equal(stored.link, null);
});

test('nothing leaves when the consent was taken back in Firefox', async () => {
  given = [...CONSENT];
  await paired();
  await link.send();
  given = [];
  await finish(1);
  const before = asked.length;
  await link.send();
  assert.deepEqual([asked.length, left(), stored.link.problem], [before, 1, 'consent']);
  given = [...CONSENT];
  await link.send();
  assert.deepEqual([left(), stored.link.problem], [0, null]);
});

test('without the server file, linking is not offered', async () => {
  assert.equal(await serverAddress(api, async () => { throw new TypeError('no such file'); }), null);
  assert.equal(await serverAddress(api, async () => new Response('', { status: 404 })), null);
  assert.equal(await serverAddress(api, async () => new Response('{"url":"https://a.example"}')), 'https://a.example');
});

import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { afterEach, beforeEach, test } from 'node:test';
import worker from '../src/index.js';
import { localDatabase } from '../local.mjs';

const key = (text) => createHash('sha256').update(text).digest('base64url');
const LONG = 'eyJ.pretend.token';
const realFetch = globalThis.fetch;
let db, token, asked, reply;

beforeEach(async () => {
  db = localDatabase();
  asked = [];
  reply = () => new Response('{"id":1}', { status: 200 });
  globalThis.fetch = async (url, options) => { asked.push({ url: String(url), headers: options.headers }); return reply(); };
  token = (await call('accounts', { body: { name: 'sam', login: key('a'), recovery: key('b') } })).token;
});
afterEach(() => { db.close(); globalThis.fetch = realFetch; delete globalThis.caches; });

async function call(path, { body, as = token, TMDB_TOKEN = LONG } = {}) {
  const answer = await worker.fetch(new Request(`https://seenly.test/v1/${path}`, {
    method: body ? 'POST' : 'GET', headers: as ? { authorization: `Bearer ${as}` } : {}, body: body && JSON.stringify(body),
  }), { DB: db, TMDB_TOKEN });
  return { status: answer.status, ...(await answer.json()) };
}

test('a signed-in phone gets the answer, and never the key', async () => {
  const answer = await call('tmdb/search/movie?query=Heat&page=1');
  assert.deepEqual(answer, { status: 200, id: 1 });
  assert.equal(asked[0].url, 'https://api.themoviedb.org/3/search/movie?page=1&query=Heat');
  assert.equal(asked[0].headers.authorization, `Bearer ${LONG}`);
});

test('nobody else can use it', async () => {
  assert.equal((await call('tmdb/movie/1', { as: null })).error, 'signed_out');
  assert.equal((await call('tmdb/movie/1', { as: key('guess') })).error, 'signed_out');
  assert.equal(asked.length, 0);
});

test('only the questions the app asks are passed on', async () => {
  for (const path of ['account', 'movie/1/rating', 'movie/abc', 'authentication/token/new', 'list/1', 'movie/1%2Frating', 'find/nm0000001']) {
    assert.equal((await call(`tmdb/${path}`)).status, 404, path);
  }
  for (const query of ['api_key=x', 'session_id=x', `query=${'x'.repeat(401)}`]) {
    assert.equal((await call(`tmdb/search/tv?${query}`)).status, 400, query);
  }
  assert.equal(asked.length, 0);
});

test('the short key works too, and does not come back in an answer', async () => {
  const short = 'a'.repeat(32);
  const answer = await call('tmdb/tv/5?append_to_response=external_ids,season/1', { TMDB_TOKEN: ` ${short}\n` });
  assert.ok(asked[0].url.includes(`api_key=${short}`));
  assert.equal(asked[0].headers.authorization, undefined);
  assert.ok(!JSON.stringify(answer).includes(short));
});

test('without a key, or when TMDB refuses it, the phone stays signed in', async () => {
  assert.deepEqual(await call('tmdb/movie/1', { TMDB_TOKEN: '' }), { status: 503, error: 'no_key' });
  for (const [theirs, status, error] of [[401, 502, 'bad_key'], [404, 404, 'not_found'], [429, 429, 'source_busy'], [500, 502, 'source_down']]) {
    reply = () => new Response('{}', { status: theirs });
    assert.deepEqual(await call('tmdb/movie/1'), { status, error });
  }
  reply = () => { throw new TypeError('no connection'); };
  assert.deepEqual(await call('tmdb/movie/1'), { status: 502, error: 'source_down' });
});

test('answers are kept, but not mistakes, and the key is not part of the address', async () => {
  const kept = new Map();
  globalThis.caches = { default: { match: async (url) => kept.get(url)?.clone(), put: async (url, answer) => { kept.set(url, answer); } } };
  reply = () => new Response('{}', { status: 500 });
  await call('tmdb/movie/1', { TMDB_TOKEN: 'b'.repeat(32) });
  assert.equal(kept.size, 0);
  reply = () => new Response('{"id":7}');
  await call('tmdb/movie/1', { TMDB_TOKEN: 'b'.repeat(32) });
  assert.equal((await call('tmdb/movie/1', { TMDB_TOKEN: 'b'.repeat(32) })).id, 7);
  assert.equal(asked.length, 2);
  assert.deepEqual([...kept.keys()], ['https://api.themoviedb.org/3/movie/1']);
});

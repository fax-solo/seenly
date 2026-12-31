// Seenly accounts and library saving, for Cloudflare Workers with a D1 database.
//
// The phone turns the password into a long key with slow computing and sends only that key.
// Library items are opaque texts: what they mean, and how two phones' changes are combined,
// is decided on the phone. The server only keeps every upload in one unbroken order.

import { tmdb } from './tmdb.js';

const MINUTE = 60_000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
const SESSION_LIFE = 400 * DAY;
const MAX_REQUEST = 1_000_000, MAX_BODY = 400_000, MAX_PUSH = 200;
const MAX_ITEMS = 20_000, MAX_BYTES = 32_000_000;
const PAGE = 200, PAGE_BYTES = 500_000;
const KINDS = new Set(['title', 'list', 'goal', 'name', 'setting']);
const KEY = /^[A-Za-z0-9_-]{43}$/; // 32 bytes
const NAME = /^[\p{L}\p{M}\p{N}._-]{3,30}$/u;

class Refusal extends Error {
  constructor(status, code) { super(code); this.status = status; this.code = code; }
}
const refuse = (status, code) => { throw new Refusal(status, code); };

export default {
  async fetch(request, env) {
    try {
      const answer = await route(request, env);
      return answer instanceof Response ? answer : json(200, answer);
    } catch (error) {
      if (error instanceof Refusal) return json(error.status, { error: error.code });
      console.error(error?.message); // Never the request: it holds keys and library data.
      return json(500, { error: 'server' });
    }
  },
};

const json = (status, body) => new Response(JSON.stringify(body), {
  status,
  headers: { 'content-type': 'application/json', 'cache-control': 'no-store' },
});

async function route(request, env) {
  const url = new URL(request.url), db = env.DB;
  if (request.method === 'GET' && url.pathname.startsWith('/v1/tmdb/')) {
    // Only for people with an account: TMDB does not allow passing its access on to everyone.
    await owner(request, db);
    const answer = await tmdb(url, env);
    return answer instanceof Response ? answer : refuse(answer.status, answer.code);
  }
  switch (`${request.method} ${url.pathname}`) {
    case 'POST /v1/accounts': return signUp(await read(request), request, env);
    case 'POST /v1/sessions': return signIn(await read(request), request, db);
    case 'POST /v1/recover': return recover(await read(request), request, db);
    case 'GET /v1/account': return overview(await owner(request, db), db);
    case 'POST /v1/password': return changePassword(await owner(request, db), await read(request), request, db);
    case 'POST /v1/sign-out': return signOut(await owner(request, db), await read(request), db);
    case 'POST /v1/delete-account': return deleteAccount(await owner(request, db), await read(request), request, db);
    case 'GET /v1/items': return pull(await owner(request, db), url, db);
    case 'POST /v1/items': return push(await owner(request, db), await read(request), db);
    default: return refuse(404, 'not_found');
  }
}

async function read(request) {
  if (Number(request.headers.get('content-length')) > MAX_REQUEST) refuse(413, 'too_large');
  const text = await request.text();
  if (text.length > MAX_REQUEST) refuse(413, 'too_large');
  try {
    const body = JSON.parse(text);
    if (body && typeof body === 'object' && !Array.isArray(body)) return body;
  } catch {}
  return refuse(400, 'invalid');
}

// --- Accounts ---

async function signUp(body, request, env) {
  const db = env.DB, name = validName(body.name);
  const login = validKey(body.login), recovery = validKey(body.recovery);
  await count(db, `signup:${await visitor(request)}`, 5, DAY);
  const max = Number(env.MAX_ACCOUNTS ?? 25);
  const salt = random(16), now = Date.now();
  // One statement, so two sign-ups at the same moment cannot pass the limit or share a name.
  const made = await db.prepare(
    `INSERT INTO account (name, salt, login, recovery, created)
     SELECT ?1, ?2, ?3, ?4, ?5 WHERE (SELECT COUNT(*) FROM account) < ?6
     ON CONFLICT(name) DO NOTHING RETURNING id`,
  ).bind(name, salt, await scramble(salt, login), await scramble(salt, recovery), now, max).first();
  if (!made) {
    const taken = await db.prepare('SELECT 1 FROM account WHERE name = ?').bind(name).first();
    refuse(taken ? 409 : 403, taken ? 'name_taken' : 'signups_closed');
  }
  return { token: await startSession(db, made.id, body.device), name, created: now };
}

async function signIn(body, request, db) {
  const name = validName(body.name);
  const account = await checked(db, request, name, 'login', validKey(body.login));
  return { token: await startSession(db, account.id, body.device), name, created: account.created };
}

/** A new password with the recovery code. Every phone has to sign in again. */
async function recover(body, request, db) {
  const name = validName(body.name), login = validKey(body.login), next = validKey(body.newRecovery);
  const account = await checked(db, request, name, 'recovery', validKey(body.recovery));
  await db.batch([
    db.prepare('UPDATE account SET login = ?, recovery = ? WHERE id = ?')
      .bind(await scramble(account.salt, login), await scramble(account.salt, next), account.id),
    db.prepare('DELETE FROM session WHERE account = ?').bind(account.id),
  ]);
  return { token: await startSession(db, account.id, body.device), name, created: account.created };
}

async function changePassword(me, body, request, db) {
  const next = validKey(body.newLogin);
  const account = await checked(db, request, me.name, 'login', validKey(body.login));
  await db.batch([
    db.prepare('UPDATE account SET login = ? WHERE id = ?').bind(await scramble(account.salt, next), me.id),
    db.prepare('DELETE FROM session WHERE account = ? AND token <> ?').bind(me.id, me.token),
  ]);
  return {};
}

async function signOut(me, body, db) {
  await (body.everywhere === true
    ? db.prepare('DELETE FROM session WHERE account = ?').bind(me.id)
    : db.prepare('DELETE FROM session WHERE token = ?').bind(me.token)).run();
  return {};
}

async function deleteAccount(me, body, request, db) {
  await checked(db, request, me.name, 'login', validKey(body.login));
  await db.batch(['item', 'session'].map((table) => db.prepare(`DELETE FROM ${table} WHERE account = ?`).bind(me.id))
    .concat(db.prepare('DELETE FROM account WHERE id = ?').bind(me.id)));
  return {};
}

async function overview(me, db) {
  const { results } = await db.prepare('SELECT device, used, token FROM session WHERE account = ? ORDER BY used DESC LIMIT 50').bind(me.id).all();
  return { name: me.name, created: me.created, items: me.items, bytes: me.bytes,
    phones: results.map((s) => ({ device: s.device, used: s.used, here: s.token === me.token })) };
}

/** The account when [key] is right. Unknown names cost the same time and give the same answer. */
async function checked(db, request, name, field, key) {
  const from = await visitor(request);
  await count(db, `try:${name}:${from}`, 10, 15 * MINUTE);
  await count(db, `try:${name}`, 100, HOUR);
  await count(db, `from:${from}`, 100, HOUR);
  const account = await db.prepare('SELECT * FROM account WHERE name = ?').bind(name).first();
  const given = await scramble(account?.salt ?? 'nobody', key);
  if (!account || !same(given, account[field])) refuse(401, field === 'login' ? 'wrong_login' : 'wrong_recovery');
  await db.prepare('DELETE FROM attempt WHERE who = ?').bind(`try:${name}:${from}`).run();
  return account;
}

async function startSession(db, account, device) {
  const token = random(32), now = Date.now();
  const label = typeof device === 'string' ? device.replace(/\p{C}/gu, '').trim().slice(0, 60) : '';
  await db.batch([
    db.prepare('DELETE FROM session WHERE used < ?').bind(now - SESSION_LIFE),
    db.prepare('INSERT INTO session (token, account, device, created, used) VALUES (?, ?, ?, ?, ?)')
      .bind(await sha(token), account, label || 'Phone', now, now),
  ]);
  return token;
}

/** Whoever holds the token. Every other query is limited to this account's id. */
async function owner(request, db) {
  const token = /^Bearer ([A-Za-z0-9_-]{43})$/.exec(request.headers.get('authorization') ?? '')?.[1];
  if (!token) refuse(401, 'signed_out');
  const hash = await sha(token), now = Date.now();
  const me = await db.prepare(
    `SELECT a.id, a.name, a.created, a.seq, a.items, a.bytes, s.token, s.used
     FROM session s JOIN account a ON a.id = s.account WHERE s.token = ?`,
  ).bind(hash).first();
  if (!me || me.used < now - SESSION_LIFE) refuse(401, 'signed_out');
  if (me.used < now - DAY) await db.prepare('UPDATE session SET used = ? WHERE token = ?').bind(now, hash).run();
  return me;
}

/** Slows down guessing. Addresses are kept only scrambled, and only until the limit ends. */
async function count(db, who, max, span) {
  const now = Date.now();
  await db.prepare('DELETE FROM attempt WHERE until < ?').bind(now).run();
  const row = await db.prepare(
    'INSERT INTO attempt (who, count, until) VALUES (?, 1, ?) ON CONFLICT(who) DO UPDATE SET count = count + 1 RETURNING count',
  ).bind(who, now + span).first();
  if (row.count > max) refuse(429, 'too_many_tries');
}

// --- Library ---

async function pull(me, url, db) {
  const since = Number(url.searchParams.get('since') ?? 0);
  if (!Number.isSafeInteger(since) || since < 0) refuse(400, 'invalid');
  // A phone that knows more than the server was signed in to something that is gone.
  if (since > me.seq) refuse(409, 'start_over');
  const { results } = await db.prepare(
    `SELECT kind, key, seq, body, total FROM (
       SELECT kind, key, seq, body, SUM(COALESCE(LENGTH(body), 0)) OVER (ORDER BY seq) AS total
       FROM (SELECT * FROM item WHERE account = ?1 AND seq > ?2 ORDER BY seq LIMIT ${PAGE}))
     WHERE total - COALESCE(LENGTH(body), 0) < ${PAGE_BYTES} ORDER BY seq`,
  ).bind(me.id, since).all();
  const last = results.at(-1)?.seq ?? me.seq;
  const more = last < me.seq && (await db.prepare('SELECT 1 FROM item WHERE account = ? AND seq > ? LIMIT 1').bind(me.id, last).first()) !== null;
  return { seq: more ? last : me.seq, more, items: results.map(({ kind, key, body }) => ({ kind, key, body })) };
}

/** Accepted only from a phone that has seen everything so far; otherwise it pulls first. */
async function push(me, body, db) {
  const { base, items } = body;
  if (!Number.isSafeInteger(base) || !Array.isArray(items) || !items.length || items.length > MAX_PUSH) refuse(400, 'invalid');
  const seen = new Set();
  for (const item of items) {
    const ok = item && KINDS.has(item.kind) && typeof item.key === 'string' && item.key.length > 0 && item.key.length <= 200
      && (item.body === null || typeof item.body === 'string');
    if (!ok || seen.has(`${item.kind}:${item.key}`)) refuse(400, 'invalid');
    if (item.body?.length > MAX_BODY) refuse(413, 'too_large');
    seen.add(`${item.kind}:${item.key}`);
  }
  if (base !== me.seq) refuse(409, 'behind');

  const rows = JSON.stringify(items.map(({ kind, key, body }) => ({ kind, key, body })));
  const before = await db.prepare(
    `SELECT COUNT(i.key) AS items, COALESCE(SUM(COALESCE(LENGTH(j.value ->> 'body'), 0) - COALESCE(LENGTH(i.body), 0)), 0) AS bytes
     FROM json_each(?2) j LEFT JOIN item i ON i.account = ?1 AND i.kind = j.value ->> 'kind' AND i.key = j.value ->> 'key'`,
  ).bind(me.id, rows).first();
  const moreItems = items.length - before.items, moreBytes = before.bytes;
  if (me.items + moreItems > MAX_ITEMS || me.bytes + moreBytes > MAX_BYTES) refuse(413, 'account_full');

  const id = random(16), seq = base + items.length;
  const [moved] = await db.batch([
    db.prepare('UPDATE account SET seq = ?1, push = ?2, items = items + ?3, bytes = bytes + ?4 WHERE id = ?5 AND seq = ?6')
      .bind(seq, id, moreItems, moreBytes, me.id, base),
    db.prepare(
      `INSERT INTO item (account, kind, key, seq, body)
       SELECT ?1, j.value ->> 'kind', j.value ->> 'key', ?2 + j.key + 1, j.value ->> 'body' FROM json_each(?3) j
       WHERE EXISTS (SELECT 1 FROM account WHERE id = ?1 AND push = ?4)
       ON CONFLICT(account, kind, key) DO UPDATE SET seq = excluded.seq, body = excluded.body`,
    ).bind(me.id, base, rows, id),
  ]);
  if (!moved.meta.changes) refuse(409, 'behind'); // Another phone was a moment faster.
  return { seq };
}

// --- Helpers ---

/** The phone sends the name the way it is kept, because the name is part of the key. */
function validName(name) {
  if (typeof name !== 'string' || !NAME.test(name) || name !== name.normalize('NFKC').toLowerCase()) refuse(400, 'invalid_name');
  return name;
}
const validKey = (key) => (typeof key === 'string' && KEY.test(key) ? key : refuse(400, 'invalid'));

const encode = (bytes) => btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
const random = (size) => encode(crypto.getRandomValues(new Uint8Array(size)));
const sha = async (text) => encode(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text))));
const scramble = (salt, key) => sha(`${salt}:${key}`);
const visitor = async (request) => (await sha(`seenly:${request.headers.get('cf-connecting-ip') ?? 'local'}`)).slice(0, 22);

function same(a, b) {
  let different = a.length ^ b.length;
  for (let i = 0; i < a.length; i++) different |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return different === 0;
}

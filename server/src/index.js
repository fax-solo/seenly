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
const CODE_LIFE = 10 * MINUTE, CODE_LETTERS = '23456789ABCDEFGHJKMNPQRSTUVWXYZ'; // None that look alike.
const MAX_BROWSERS = 10, MAX_WATCHED = 100, MAX_WAITING = 10_000, MAX_REMEMBERED = 100_000;
const KINDS = new Set(['title', 'list', 'goal', 'name', 'setting']);
const KEY = /^[A-Za-z0-9_-]{43}$/; // 32 bytes
const CODE = new RegExp(`^[${CODE_LETTERS}]{8}$`);
const WATCHED_ID = /^[A-Za-z0-9-]{8,64}$/;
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
    case 'POST /v1/browser-codes': return browserCode(await read(request), request, db);
    case 'POST /v1/browser-codes/status': return browserCodeStatus(await read(request), request, db);
    case 'POST /v1/link-browser': return linkBrowser(await owner(request, db), await read(request), request, db);
    case 'POST /v1/unlink': return unlink(await browser(request, db), db);
    case 'POST /v1/remove-browser': return removeBrowser(await owner(request, db), await read(request), db);
    case 'POST /v1/watched': return handIn(await browser(request, db), await read(request), db);
    case 'GET /v1/watched': return waiting(await owner(request, db), db);
    case 'POST /v1/watched-kept': return kept(await owner(request, db), await read(request), db);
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

/** A new password with the recovery code. Every phone has to sign in again, and browsers link again. */
async function recover(body, request, db) {
  const name = validName(body.name), login = validKey(body.login), next = validKey(body.newRecovery);
  const account = await checked(db, request, name, 'recovery', validKey(body.recovery));
  await db.batch([
    db.prepare('UPDATE account SET login = ?, recovery = ? WHERE id = ?')
      .bind(await scramble(account.salt, login), await scramble(account.salt, next), account.id),
    db.prepare('DELETE FROM session WHERE account = ?').bind(account.id),
    ...unlinkAll(db, account.id),
  ]);
  return { token: await startSession(db, account.id, body.device), name, created: account.created };
}

async function changePassword(me, body, request, db) {
  const next = validKey(body.newLogin);
  const account = await checked(db, request, me.name, 'login', validKey(body.login));
  await db.batch([
    db.prepare('UPDATE account SET login = ? WHERE id = ?').bind(await scramble(account.salt, next), me.id),
    db.prepare('DELETE FROM session WHERE account = ? AND token <> ?').bind(me.id, me.token),
    ...unlinkAll(db, me.id),
  ]);
  return {};
}

async function signOut(me, body, db) {
  await db.batch(body.everywhere === true
    ? [db.prepare('DELETE FROM session WHERE account = ?').bind(me.id), ...unlinkAll(db, me.id)]
    : [db.prepare('DELETE FROM session WHERE token = ?').bind(me.token)]);
  return {};
}

async function deleteAccount(me, body, request, db) {
  await checked(db, request, me.name, 'login', validKey(body.login));
  await db.batch(['item', 'session', 'browser', 'watched'].map((table) => db.prepare(`DELETE FROM ${table} WHERE account = ?`).bind(me.id))
    .concat(db.prepare('DELETE FROM account WHERE id = ?').bind(me.id)));
  return {};
}

async function overview(me, db) {
  const { results } = await db.prepare('SELECT device, used, token FROM session WHERE account = ? ORDER BY used DESC LIMIT 50').bind(me.id).all();
  const browsers = await db.prepare('SELECT id, device, used FROM browser WHERE account = ? ORDER BY id').bind(me.id).all();
  return { name: me.name, created: me.created, items: me.items, bytes: me.bytes, browsers: browsers.results,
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
  await db.batch([
    db.prepare('DELETE FROM session WHERE used < ?').bind(now - SESSION_LIFE),
    db.prepare('INSERT INTO session (token, account, device, created, used) VALUES (?, ?, ?, ?, ?)')
      .bind(await sha(token), account, label(device) || 'Phone', now, now),
  ]);
  return token;
}

const label = (device) => (typeof device === 'string' ? device.replace(/\p{C}/gu, '').trim().slice(0, 60) : '');

/** The scrambled token of whoever is asking. */
async function bearer(request) {
  const token = /^Bearer ([A-Za-z0-9_-]{43})$/.exec(request.headers.get('authorization') ?? '')?.[1];
  return token ? sha(token) : refuse(401, 'signed_out');
}

/** Whoever holds the token. Every other query is limited to this account's id. */
async function owner(request, db) {
  const hash = await bearer(request), now = Date.now();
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
  // Saves the phone a question of its own nearly every time.
  const watched = !more && (await db.prepare('SELECT 1 FROM watched WHERE account = ? AND body IS NOT NULL LIMIT 1').bind(me.id).first()) !== null;
  return { seq: more ? last : me.seq, more, watched, items: results.map(({ kind, key, body }) => ({ kind, key, body })) };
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

// --- Linked browsers ---

const unlinkAll = (db, account) => [db.prepare('DELETE FROM browser WHERE account = ?').bind(account)];

/** Letters without look-alikes, so a code read from one screen and typed on another is unambiguous. */
function makeCode() {
  let code = '';
  while (code.length < 8) {
    for (const byte of crypto.getRandomValues(new Uint8Array(16))) {
      if (byte < 256 - (256 % CODE_LETTERS.length) && code.length < 8) code += CODE_LETTERS[byte % CODE_LETTERS.length];
    }
  }
  return code;
}
const codeHash = (code) => sha(`link:${code}`);
const normalizeCode = (value) => (typeof value === 'string' ? value.toUpperCase().replace(/[\s-]/g, '') : '');
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

/** The browser asks for a code to show; the phone types it in to approve this browser. */
async function browserCode(body, request, db) {
  const from = await visitor(request);
  await count(db, `browser-code:${from}`, 60, HOUR);
  const now = Date.now(), until = now + CODE_LIFE, code = makeCode(), token = random(32);
  await db.batch([
    db.prepare('DELETE FROM browser_code WHERE until < ?').bind(now),
    db.prepare('INSERT INTO browser_code (code, token, device, until) VALUES (?, ?, ?, ?)')
      .bind(await codeHash(code), await sha(token), label(body?.device) || 'Browser', until),
  ]);
  return { code, token, seconds: CODE_LIFE / 1000 };
}

/** The browser asks whether the phone has typed in its code yet. */
async function browserCodeStatus(body, request, db) {
  const from = await visitor(request);
  await count(db, `browser-code-status:${from}`, 900, 15 * MINUTE);
  const code = normalizeCode(body?.code), token = typeof body?.token === 'string' && TOKEN.test(body.token) ? body.token : '';
  if (!CODE.test(code) || !token) refuse(401, 'wrong_code');
  const linked = await db.prepare(
    'SELECT a.name FROM browser b JOIN account a ON a.id = b.account WHERE b.token = ?',
  ).bind(await sha(token)).first();
  if (linked) return { linked: true, name: linked.name };
  const pending = await db.prepare('SELECT until FROM browser_code WHERE code = ? AND token = ?')
    .bind(await codeHash(code), await sha(token)).first();
  if (!pending) refuse(401, 'wrong_code');
  return { linked: false, expired: pending.until <= Date.now() };
}

/** The phone types in the code the browser shows; the browser is linked to this account. */
async function linkBrowser(me, body, request, db) {
  const from = await visitor(request);
  await count(db, `link-browser:${from}`, 10, 15 * MINUTE);
  const code = normalizeCode(body?.code);
  const now = Date.now(), hash = CODE.test(code) ? await codeHash(code) : null;
  // Taken out in the same step only when the account has room, so a full account does not burn the code.
  const found = hash && await db.prepare(
    `DELETE FROM browser_code WHERE code = ?1 AND until > ?2
       AND (SELECT COUNT(*) FROM browser WHERE account = ?3) < ${MAX_BROWSERS}
     RETURNING token, device`,
  ).bind(hash, now, me.id).first();
  if (!found) {
    const waiting = hash && await db.prepare('SELECT 1 FROM browser_code WHERE code = ? AND until > ?').bind(hash, now).first();
    refuse(waiting ? 403 : 401, waiting ? 'too_many_browsers' : 'wrong_code');
  }
  const made = await db.prepare(
    `INSERT INTO browser (token, account, device, created, used)
     SELECT ?1, ?2, ?3, ?4, ?4 WHERE (SELECT COUNT(*) FROM browser WHERE account = ?2) < ${MAX_BROWSERS} RETURNING id`,
  ).bind(found.token, me.id, found.device, now).first();
  if (!made) refuse(403, 'too_many_browsers');
  await db.prepare('DELETE FROM attempt WHERE who = ?').bind(`link-browser:${from}`).run();
  return { id: made.id, device: found.device, used: now, name: me.name };
}

/** The linked browser that is asking. A phone's token does not work here, nor this one there. */
async function browser(request, db) {
  const hash = await bearer(request), now = Date.now();
  const me = await db.prepare('SELECT id, account, used FROM browser WHERE token = ?').bind(hash).first();
  if (!me) refuse(401, 'unlinked');
  if (me.used < now - DAY) await db.prepare('UPDATE browser SET used = ? WHERE id = ?').bind(now, me.id).run();
  return me;
}

async function unlink(me, db) {
  await db.prepare('DELETE FROM browser WHERE id = ?').bind(me.id).run();
  return {};
}

async function removeBrowser(me, body, db) {
  if (!Number.isSafeInteger(body.id)) refuse(400, 'invalid');
  await db.prepare('DELETE FROM browser WHERE id = ? AND account = ?').bind(body.id, me.id).run();
  return {};
}

const number = (value, max) => (Number.isSafeInteger(value) && value >= 0 && value <= max ? value : null);

/** Finished episodes and films. Handing the same one in again changes nothing. */
async function handIn(me, body, db) {
  const { items } = body, now = Date.now();
  if (!Array.isArray(items) || !items.length || items.length > MAX_WATCHED) refuse(400, 'invalid');
  const rows = items.map((item) => {
    const title = typeof item?.title === 'string' ? item.title.replace(/\p{C}/gu, ' ').trim().slice(0, 200) : '';
    const at = number(item?.at, now + DAY);
    if (!title || at === null || typeof item.id !== 'string' || !WATCHED_ID.test(item.id)) refuse(400, 'invalid');
    const about = { title, season: number(item.season, 999), episode: number(item.episode, 99_999), minutes: number(item.minutes, 1440), anime: item.anime === true, at };
    return { id: item.id, body: JSON.stringify(about) };
  });
  const text = JSON.stringify(rows);
  const { waiting, all, fresh } = await db.prepare(
    `SELECT COUNT(body) AS waiting, COUNT(*) AS "all",
       (SELECT COUNT(*) FROM json_each(?2) j WHERE NOT EXISTS (SELECT 1 FROM watched w WHERE w.account = ?1 AND w.id = j.value ->> 'id')) AS fresh
     FROM watched WHERE account = ?1`,
  ).bind(me.account, text).first();
  if (waiting + fresh > MAX_WAITING || all + fresh > MAX_REMEMBERED) refuse(413, 'account_full');
  await db.prepare(
    `INSERT INTO watched (account, id, body) SELECT ?1, j.value ->> 'id', j.value ->> 'body' FROM json_each(?2) j WHERE true
     ON CONFLICT(account, id) DO NOTHING`,
  ).bind(me.account, text).run();
  return {};
}

/** The oldest that no phone has yet. They stay until the phone says it kept them. */
async function waiting(me, db) {
  const { results } = await db.prepare(
    `SELECT seq, id, body FROM watched WHERE account = ? AND body IS NOT NULL ORDER BY seq LIMIT ${MAX_WATCHED}`,
  ).bind(me.id).all();
  return { items: results.map(({ seq, id, body }) => ({ seq, id, ...JSON.parse(body) })) };
}

async function kept(me, body, db) {
  if (!Number.isSafeInteger(body.seq)) refuse(400, 'invalid');
  await db.prepare('UPDATE watched SET body = NULL WHERE account = ? AND seq <= ? AND body IS NOT NULL').bind(me.id, body.seq).run();
  return {};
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

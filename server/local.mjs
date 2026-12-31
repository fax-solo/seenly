// Runs the account server on this computer only, for development. Nothing goes to Cloudflare.
//   node server/local.mjs [database file]
import http from 'node:http';
import { mkdirSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { homedir } from 'node:os';
import { DatabaseSync } from 'node:sqlite';
import { fileURLToPath } from 'node:url';
import worker from './src/index.js';

const here = dirname(fileURLToPath(import.meta.url));

/** The part of Cloudflare's D1 interface that the server uses, on plain SQLite. */
export function localDatabase(file = ':memory:') {
  const sqlite = new DatabaseSync(file);
  sqlite.exec('PRAGMA foreign_keys = ON;');
  sqlite.exec(readFileSync(join(here, 'schema.sql'), 'utf8'));
  const prepare = (sql) => {
    const statement = (values) => ({
      bind: (...next) => statement(next),
      run: async () => run(values),
      first: async () => sqlite.prepare(sql).get(...values) ?? null,
      all: async () => ({ results: sqlite.prepare(sql).all(...values) }),
      now: () => run(values),
    });
    const run = (values) => ({ meta: { changes: Number(sqlite.prepare(sql).run(...values).changes) } });
    return statement([]);
  };
  const batch = async (statements) => {
    sqlite.exec('BEGIN IMMEDIATE');
    try {
      const results = statements.map((s) => s.now());
      sqlite.exec('COMMIT');
      return results;
    } catch (error) { sqlite.exec('ROLLBACK'); throw error; }
  };
  return { prepare, batch, close: () => sqlite.close() };
}

/** The TMDB key, kept outside the project. Read again each time, so saving the file is enough. */
export const localKeys = {
  get TMDB_TOKEN() {
    if (process.env.TMDB_TOKEN) return process.env.TMDB_TOKEN;
    // Notepad may add a mark at the start.
    try { return readFileSync(join(homedir(), 'Seenly-signing', 'tmdb.txt'), 'utf8').replace(/^\uFEFF/, '').trim(); } catch { return undefined; }
  },
};

export function serve({ db, port = 0, vars = localKeys }) {
  const server = http.createServer(async (incoming, outgoing) => {
    const parts = [];
    for await (const part of incoming) parts.push(part);
    const body = Buffer.concat(parts);
    const request = new Request(`http://localhost${incoming.url}`, {
      method: incoming.method, headers: incoming.headers, body: body.length ? body : undefined,
    });
    const answer = await worker.fetch(request, { DB: db, ...vars });
    outgoing.writeHead(answer.status, Object.fromEntries(answer.headers)).end(Buffer.from(await answer.arrayBuffer()));
  });
  return new Promise((done) => server.listen(port, '127.0.0.1', () => done(server)));
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const file = process.argv[2] ?? join(here, '..', 'build', 'server', 'accounts.db');
  mkdirSync(dirname(file), { recursive: true });
  const server = await serve({ db: localDatabase(file), port: Number(process.env.SEENLY_SERVER_PORT || 4760) });
  console.log(`Seenly accounts, on this computer only: http://127.0.0.1:${server.address().port}`);
}

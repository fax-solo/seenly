import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { dirname, extname, join, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { openDb } from './lib/db.js';
import { InputError, createLibrary } from './lib/library.js';
import { ProviderError, createProviders } from './lib/providers.js';
import { createScrobbler } from './lib/scrobble.js';
import { statistics } from './lib/stats.js';
import { recommendations } from './lib/recommend.js';
import { exportBackup, importBackup } from './lib/backup.js';
import { createSync } from './lib/sync.js';

const ROOT = dirname(fileURLToPath(import.meta.url));
const PUBLIC = join(ROOT, 'public');
const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.svg': 'image/svg+xml', '.ttf': 'font/ttf', '.txt': 'text/plain; charset=utf-8' };
const EXTENSION = /^(?:chrome|moz)-extension:\/\//;
const EXTENSION_PATHS = new Set(['/api/scrobble', '/api/status']);

export function createApp({ dbPath, providers: givenProviders, syncPort, log = console.error }) {
  const db = openDb(dbPath);
  const providers = givenProviders ?? createProviders(db);
  const library = createLibrary(db);
  let revision = Date.now();
  const touch = () => { revision += 1; };
  const scrobbler = createScrobbler(db, library, providers, { onChange: touch, log });
  const sync = createSync(db, { port: syncPort, log });
  sync.start();
  const int = (value) => { const n = Number(value); if (!Number.isInteger(n) || n <= 0) throw new InputError('Bad id'); return n; };
  const settings = () => ({ autoAdd: db.setting('autoAdd', true), threshold: db.setting('threshold', 0.8) });
  const annotate = (items) => {
    const known = new Map(db.all('SELECT provider, externalId, mediaId FROM provider_ids').map((row) => [`${row.provider}:${row.externalId}`, row.mediaId]));
    return items.map((item) => ({ ...item, mediaId: known.get(`${item.provider}:${item.externalId}`) ?? null }));
  };
  const settle = async (jobs) => {
    const results = await Promise.allSettled(jobs);
    if (results.every((result) => result.status === 'rejected')) throw results[0].reason;
    return results.map((result) => (result.status === 'fulfilled' ? result.value : []));
  };
  const interleave = (lists) => Array.from({ length: Math.max(0, ...lists.map((list) => list.length)) }, (_, i) => lists.map((list) => list[i])).flat().filter(Boolean);

  const get = {
    '/api/status': () => ({ app: 'seenly', version: '0.1.0', last: scrobbler.recent(), review: scrobbler.review().length }),
    '/api/now': () => ({ revision, now: scrobbler.now(), review: scrobbler.review().length, connected: Boolean(scrobbler.recent()) }),
    '/api/home': () => library.home(),
    '/api/library': () => library.list(),
    '/api/title': (query) => library.detail(int(query.get('id'))),
    '/api/calendar': () => library.calendar(),
    '/api/activity': () => ({ history: library.history(150), detections: scrobbler.activity(150), review: scrobbler.review() }),
    '/api/stats': (query) => statistics(db, library, [7, 30, 90, 365].includes(Number(query.get('days'))) ? Number(query.get('days')) : 30),
    '/api/settings': settings,
    '/api/phone': () => sync.status(),
    '/api/recommendations': () => recommendations(db, library, providers),
    '/api/discover': async (query) => {
      const q = (query.get('q') ?? '').trim().slice(0, 100);
      const kind = query.get('kind') ?? 'all';
      const jobs = [];
      if (kind !== 'movie' && kind !== 'series') jobs.push(q ? providers.searchAnime(q) : providers.trendingAnime());
      for (const type of ['series', 'movie']) if (kind === 'all' || kind === type) jobs.push(q ? providers.searchCinemeta(type, q) : providers.topCinemeta(type));
      return annotate(interleave(await settle(jobs)).slice(0, 72));
    },
  };
  const post = {
    '/api/scrobble': (body) => {
      const { result, done } = scrobbler.beat(body);
      done.catch(() => {});
      return { ok: true, playback: result };
    },
    '/api/add': async (body) => {
      const id = library.save(await providers.details(String(body.provider), String(body.externalId)));
      if (body.status) library.setStatus(id, body.status);
      return { id };
    },
    '/api/refresh': async (body) => {
      const id = int(body.id);
      const link = library.detail(id).links.find((entry) => ['ANILIST', 'CINEMETA'].includes(entry.provider));
      if (!link) throw new InputError('This title has no online source to refresh from');
      library.save(await providers.details(link.provider, link.externalId));
    },
    '/api/manual': (body) => ({ id: library.addManual(body) }),
    '/api/watch': (body) => library.watch(int(body.id), body.episodeId == null ? null : int(body.episodeId)),
    '/api/watch-up-to': (body) => library.watchUpTo(int(body.id), int(body.episodeId)),
    '/api/unwatch': (body) => library.unwatch(int(body.id), body.episodeId == null ? null : int(body.episodeId)),
    '/api/set-status': (body) => library.setStatus(int(body.id), body.status),
    '/api/edit': (body) => library.edit(int(body.id), body),
    '/api/remove': (body) => library.remove(int(body.id)),
    '/api/dismiss': (body) => { db.run('INSERT OR IGNORE INTO dismissed VALUES (?, ?)', String(body.provider), String(body.externalId)); },
    '/api/match': (body) => scrobbler.match(int(body.id), body),
    '/api/ignore': (body) => scrobbler.ignore(int(body.id)),
    '/api/forget': (body) => scrobbler.forget(int(body.id)),
    '/api/settings': (body) => {
      if (typeof body.autoAdd === 'boolean') db.setSetting('autoAdd', body.autoAdd);
      if (body.threshold >= 0.5 && body.threshold <= 0.95) db.setSetting('threshold', Number(body.threshold));
      return settings();
    },
    '/api/phone': (body) => { if (body.on) sync.pair(); else sync.unpair(); return sync.status(); },
    '/api/import': (body) => importBackup(db, body),
  };

  /** Only this app and the extension may talk to the server; other sites get a 403. */
  function allowed(request, path) {
    const host = request.headers.host ?? '';
    if (!/^(?:localhost|127\.0\.0\.1):\d+$/.test(host)) return false; // DNS rebinding
    const origin = request.headers.origin;
    if (origin && EXTENSION.test(origin)) return EXTENSION_PATHS.has(path);
    if (origin && origin !== `http://${host}`) return false;
    const site = request.headers['sec-fetch-site'];
    if (path.startsWith('/api/') && site && !['same-origin', 'none'].includes(site)) return path === '/api/status' && !origin;
    return true;
  }

  async function readJson(request, limit) {
    if (!/^application\/json\b/.test(request.headers['content-type'] ?? '')) throw new InputError('Expected JSON');
    const chunks = [];
    let size = 0;
    for await (const chunk of request) {
      size += chunk.length;
      if (size > limit) throw new InputError('That file is too large');
      chunks.push(chunk);
    }
    let body;
    try { body = JSON.parse(Buffer.concat(chunks).toString('utf8')); } catch { throw new InputError('That is not valid JSON'); }
    if (!body || typeof body !== 'object' || Array.isArray(body)) throw new InputError('Expected an object');
    return body;
  }

  const server = createServer(async (request, response) => {
    const send = (status, body, headers = {}) => {
      response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff', ...headers });
      response.end(typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body ?? { ok: true }));
    };
    try {
      const url = new URL(request.url, 'http://localhost');
      const path = url.pathname;
      if (!allowed(request, path)) return send(403, { error: 'Not allowed from here' });
      if (request.method === 'GET' && path === '/api/export') {
        return send(200, exportBackup(db), { 'content-disposition': `attachment; filename="seenly-backup-${new Date().toISOString().slice(0, 10)}.json"` });
      }
      if (request.method === 'GET' && Object.hasOwn(get, path)) return send(200, await get[path](url.searchParams));
      if (request.method === 'POST' && Object.hasOwn(post, path)) {
        const result = await post[path](await readJson(request, path === '/api/import' ? 64 * 1024 * 1024 : 256 * 1024));
        touch();
        return send(200, result ?? { ok: true });
      }
      if (path.startsWith('/api/') || request.method !== 'GET') return send(404, { error: 'Not found' });
      const file = normalize(join(PUBLIC, path === '/' ? 'index.html' : decodeURIComponent(path)));
      if (!file.startsWith(PUBLIC + sep) || !MIME[extname(file)]) return send(404, { error: 'Not found' });
      const content = await readFile(file).catch(() => null);
      if (!content) return send(404, { error: 'Not found' });
      return send(200, content, {
        'content-type': MIME[extname(file)], 'cache-control': 'no-cache', 'referrer-policy': 'no-referrer',
        'content-security-policy': "default-src 'self'; img-src 'self' https: data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'",
      });
    } catch (error) {
      if (error instanceof InputError || error instanceof URIError) return send(400, { error: error.message });
      if (error instanceof ProviderError) return send(502, { error: `${error.message}. Your library still works offline.` });
      log(error);
      return send(500, { error: 'Something went wrong. Check the terminal for details.' });
    }
  });
  const retry = setInterval(() => scrobbler.retryPending(), 120_000);
  retry.unref();
  server.on('close', () => { clearInterval(retry); sync.stop(); db.close(); });
  return { server, db, library, scrobbler, sync };
}

if (process.argv[1] && fileURLToPath(import.meta.url) === normalize(process.argv[1])) {
  const port = Number(process.env.SEENLY_PORT) || 4747;
  const { server } = createApp({ dbPath: process.env.SEENLY_DB || join(ROOT, 'data', 'seenly.db'), syncPort: Number(process.env.SEENLY_SYNC_PORT) || 4748 });
  server.on('error', (error) => {
    console.error(error.code === 'EADDRINUSE' ? `Port ${port} is busy. Seenly may already be running: http://localhost:${port}` : error);
    process.exit(1);
  });
  server.listen(port, '127.0.0.1', () => console.log(`Seenly is running at http://localhost:${port}  (Ctrl+C to stop)`));
}

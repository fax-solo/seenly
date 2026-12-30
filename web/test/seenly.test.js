import assert from 'node:assert/strict';
import test from 'node:test';
import { openDb, localDay, addDays } from '../lib/db.js';
import { createLibrary } from '../lib/library.js';
import { cleanTitle, interpret, parseText, parseUrl, similarity } from '../lib/parse.js';
import { franchise, mapCinemeta, runtime } from '../lib/providers.js';
import { coverageOf, createScrobbler, mergeRanges } from '../lib/scrobble.js';
import { exportBackup, importBackup, validateBackup } from '../lib/backup.js';
import { rank, tasteOf } from '../lib/recommend.js';
import { statistics, streaks } from '../lib/stats.js';
import { connect } from 'node:net';
import { createSocket } from 'node:dgram';
import { randomBytes } from 'node:crypto';
import { createApp } from '../server.js';
import { createSync, findPacket, foundProof, keyOf, open, requestAad, responseAad, seal } from '../lib/sync.js';

const entry = (id, title, episodes, start, extra = {}) => ({
  id, title: { english: title, romaji: title, native: null }, synonyms: [], format: 'TV', episodes, duration: 24, genres: ['Action'],
  averageScore: 75, startDate: start, endDate: null, coverImage: {}, studios: { nodes: [] }, tags: [], ...extra });
const S1 = entry(177474, 'TOUGEN ANKI', 24, { year: 2025, month: 7, day: 11 });
const S2 = entry(204650, 'TOUGEN ANKI: Nikko Kegon Falls Arc', 12, { year: 2026, month: 1, day: 9 });
const tougen = () => franchise(S1, [S1, S2]);
const movieDetails = (id, name, minutes) => mapCinemeta({ id, name, runtime: `${minutes} min`, genres: ['Drama'], released: '2010-07-16T00:00:00Z' }, 'movie');

function setup(overrides = {}) {
  const db = openDb(':memory:');
  const library = createLibrary(db);
  const calls = [];
  const providers = {
    searchAnime: async (q) => { calls.push(q); return /tougen/i.test(q) ? [{ ...tougen().media, title: 'TOUGEN ANKI', alternateTitles: [] }] : []; },
    searchCinemeta: async () => [], details: async () => tougen(), ...overrides };
  const scrobbler = createScrobbler(db, library, providers, { log: () => {} });
  let n = 0;
  const beat = async (over = {}) => {
    n += 1;
    const { result, done } = scrobbler.beat({ id: `b${n}`, instance: 'tab1', host: 'www.crunchyroll.com', path: '/watch/x', duration: 1440, position: 100, playing: true, seconds: 15,
      ranges: [[0, 3]], candidates: [{ source: 'document', title: 'TOUGEN ANKI | E2 - Oni - Watch on Crunchyroll' }], ...over });
    await done;
    return db.get('SELECT * FROM playback WHERE id = ?', result.id);
  };
  return { db, library, scrobbler, beat, calls };
}

test('reads series, season and episode out of real-world page titles', () => {
  const cases = [
    ['TOUGEN ANKI | E2 - The Truth - Watch on Crunchyroll', 'crunchyroll.com', 'TOUGEN ANKI', null, 2],
    ['Watch Tougen Anki Episode 2 English Subbed Online Free - HiAnime', 'hianime.to', 'Tougen Anki', null, 2],
    ['Breaking Bad S02E05 - Breakage', 'x.com', 'Breaking Bad', 2, 5],
    ['Dark: Season 1 Episode 3 | Netflix', 'netflix.com', 'Dark', 1, 3],
    ['Severance 2x04 Woe’s Hollow', 'site.tv', 'Severance', 2, 4],
    ['مسلسل Dark الموسم الثاني الحلقة ٥ مترجمة', 'site.com', 'Dark', 2, 5],
    ['انمي Tougen Anki الحلقة 2 مترجمة اون لاين', 'site.com', 'Tougen Anki', null, 2],
    ['Mushoku Tensei 2nd Season - Episode 7', 'site.com', 'Mushoku Tensei', 2, 7],
    ['Episode 4 - Frieren - AnimeSite', 'animesite.com', 'Frieren', null, 4],
    ['Mob Psycho 100 Episode 3', 'a.com', 'Mob Psycho 100', null, 3],
    ['One Piece Episode 1122', 'a.com', 'One Piece', null, 1122],
  ];
  for (const [text, host, title, season, episode] of cases) assert.deepEqual(parseText(text, host), { title, season, episode }, text);
});

test('films and ordinary videos carry no episode number', () => {
  assert.deepEqual(parseText('Free Guy - Disney+', 'disneyplus.com').episode, null);
  assert.equal(cleanTitle('Free Guy | SomeSite', 'somesite.com'), 'Free Guy');
  assert.equal(cleanTitle('Watch Inception Full Movie Online Free - 123site', '123site.com'), 'Inception');
  assert.equal(parseText('Recorded at 1920x1080').episode, null);
  assert.equal(parseText('Blade Runner 2049').episode, null);
});

test('structured data wins and the URL is a fallback', () => {
  assert.deepEqual(parseUrl('/watch/tougen-anki-episode-2'), { title: 'tougen anki', season: null, episode: 2 });
  const structured = interpret({ host: 'x.tv', candidates: [{ source: 'jsonld', series: 'Dark', season: 1, episode: '3', title: 'Past and Present' }, { source: 'document', title: 'Past and Present - X' }] });
  assert.deepEqual([structured.title, structured.season, structured.episode], ['Dark', 1, 3]);
  const url = interpret({ host: 'x.tv', path: '/watch/tougen-anki-episode-2', candidates: [{ source: 'document', title: 'Player' }] });
  assert.deepEqual([url.title, url.episode], ['tougen anki', 2]);
  assert.equal(similarity('The Office', 'office'), 1);
  assert.ok(similarity('Dark', 'Dark Matter') < 0.9);
});

test('coverage counts what was really watched, not the position', () => {
  assert.deepEqual(mergeRanges([[0, 10]], [[5, 20], [30, 31], ['x', 2]]), [[0, 20], [30, 31]]);
  assert.equal(coverageOf([[0, 144]], 1440), 0.5);
  assert.equal(runtime('2h 28min'), 148);
  assert.equal(runtime('45 min'), 45);
});

test('watching an episode adds the anime, joins its seasons and ticks the episode once', async () => {
  const { db, library, beat } = setup();
  let row = await beat();
  assert.equal(row.state, 'matched');
  const item = library.list()[0];
  assert.deepEqual([item.title, item.status, item.watched, item.total], ['TOUGEN ANKI', 'WATCHING', 0, 36]);
  row = await beat({ ranges: [[0, 200]] });
  assert.equal(library.list()[0].watched, 0, '69% is not finished');
  row = await beat({ ranges: [[0, 240]] });
  assert.ok(row.completedAt);
  await beat({ ranges: [[0, 288]] });
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 1);
  assert.equal(library.list()[0].watched, 1);
  const time = db.get('SELECT SUM(seconds) AS s FROM watch_time').s;
  assert.equal(time, 60);
});

test('skipping to the end does not complete an episode', async () => {
  const { db, beat } = setup();
  await beat({ ranges: [[0, 6], [270, 288]], position: 1440 });
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 0);
});

test('two sittings add up, and a retried report counts once', async () => {
  const { db, scrobbler, beat } = setup();
  await beat({ ranges: [[0, 140]] });
  await beat({ instance: 'tab2', ranges: [[140, 260]] });
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 1);
  const same = { id: 'same', instance: 'z', host: 'a.com', path: '/', duration: 600, seconds: 15, playing: true, ranges: [], candidates: [{ title: 'Cats' }] };
  scrobbler.beat(same); scrobbler.beat(same);
  assert.equal(db.get("SELECT SUM(seconds) AS s FROM watch_time t JOIN playback p ON p.id = t.playbackId WHERE host = 'a.com'").s, 15);
});

test('a later visit is a rewatch; the same tab left open is not', async () => {
  const { db, beat } = setup();
  const day = 86_400_000;
  await beat({ at: Date.now() - 2 * day, ranges: [[0, 288]] });
  await beat({ at: Date.now() - day, ranges: [[0, 288]] });
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 1);
  await beat({ instance: 'tab9', ranges: [[0, 288]] });
  assert.deepEqual(db.all('SELECT eventType FROM events ORDER BY id').map((e) => e.eventType), ['FIRST_WATCH', 'REWATCH']);
});

test('season names and running numbers land on the right season', async () => {
  const { library, beat } = setup();
  const at = async (title) => {
    const row = await beat({ candidates: [{ source: 'document', title }] });
    const episode = library.orderedEpisodes(row.mediaId).find((e) => e.id === row.episodeId);
    return [episode.seasonNumber, episode.number];
  };
  assert.deepEqual(await at('Tougen Anki Episode 3'), [1, 3]);
  assert.deepEqual(await at('Tougen Anki Episode 25'), [2, 1]);
  assert.deepEqual(await at('Tougen Anki: Nikko Kegon Falls Arc Episode 2'), [2, 2]);
  assert.deepEqual(await at('Tougen Anki S2 E4'), [2, 4]);
});

test('a season split into parts follows the numbering sites use', async () => {
  const names = ['Titan', 'Titan Season 2', 'Titan Season 3', 'Titan Season 3 Part 2', 'Titan Final Season'];
  const chain = names.map((name, i) => entry(i + 1, name, i === 0 ? 25 : 12, { year: 2013 + i, month: 4, day: 1 }));
  const root = franchise(chain[0], chain);
  const { library, beat } = setup({ searchAnime: async () => [root.media], details: async () => root });
  const at = async (title) => {
    const row = await beat({ candidates: [{ title }] });
    const episode = library.orderedEpisodes(row.mediaId).find((e) => e.id === row.episodeId);
    return [episode.seasonNumber, episode.number];
  };
  assert.deepEqual(await at('Titan Season 3 Episode 14'), [4, 2]);
  assert.deepEqual(await at('Titan S4 E1'), [5, 1]);
  assert.deepEqual(await at('Titan Season 3 Part 2 Episode 5'), [4, 5]);
  assert.deepEqual(await at('Titan Season 2 Episode 3'), [2, 3]);
});

test('anime and live action with one name are told apart by length', async () => {
  const live = mapCinemeta({ id: 'tt1', name: 'TOUGEN ANKI', runtime: '60 min', genres: ['Drama'], videos: [{ season: 1, number: 2 }] }, 'series');
  const options = { searchCinemeta: async () => [live.media], details: async (provider) => (provider === 'CINEMETA' ? live : tougen()) };
  const run = async (minutes) => { const { library, beat } = setup(options); await beat({ host: 'site.tv', duration: minutes * 60 }); return library.list()[0].type; };
  assert.equal(await run(24), 'ANIME_SERIES');
  assert.equal(await run(58), 'TV_SERIES');
  const { library, beat } = setup(options);
  await beat({ host: 'site.tv' });
  await beat({ host: 'other.tv', duration: 3480 });
  assert.deepEqual(library.list().map((item) => item.type).sort(), ['ANIME_SERIES', 'TV_SERIES']);
});

test('trailers never complete an episode and YouTube only counts time', async () => {
  const { db, library, beat, calls } = setup();
  await beat({ duration: 150, ranges: [[0, 30]] });
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 0);
  const before = calls.length;
  const row = await beat({ host: 'www.youtube.com', duration: 5400, candidates: [{ source: 'document', title: 'Long documentary - YouTube' }] });
  assert.equal(row.state, 'other');
  assert.equal(calls.length, before);
  assert.equal(library.list().length, 1);
});

test('unknown titles wait for review, and the answer is remembered', async () => {
  const { db, library, scrobbler, beat } = setup();
  const row = await beat({ candidates: [{ title: 'TGNK Episode 1' }], ranges: [[0, 288]] });
  assert.equal(row.state, 'review');
  await scrobbler.match(row.id, { provider: 'ANILIST', externalId: '177474' });
  assert.equal(library.list()[0].watched, 1);
  const next = await beat({ candidates: [{ title: 'TGNK Episode 2' }], ranges: [[0, 288]] });
  assert.equal(next.state, 'matched');
  assert.equal(library.list()[0].watched, 2);
  scrobbler.ignore(next.id);
  assert.equal(library.list()[0].watched, 1, 'a wrong detection can be undone');
  assert.equal(db.get('SELECT state FROM playback WHERE id = ?', next.id).state, 'other');
});

test('offline matching stays pending and is retried', async () => {
  let online = false;
  const { db, scrobbler, beat } = setup({ searchAnime: async () => { if (!online) throw new Error('offline'); return [tougen().media]; }, searchCinemeta: async () => { if (!online) throw new Error('offline'); return []; } });
  const row = await beat({ ranges: [[0, 288]] });
  assert.equal(row.state, 'pending');
  online = true;
  await scrobbler.retryPending();
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 1);
});

test('status follows history like the phone app', () => {
  const { db, library } = setup();
  const id = library.save(tougen());
  const rows = library.orderedEpisodes(id);
  library.watch(id, rows[0].id); library.watch(id, rows[0].id);
  assert.equal(db.get('SELECT COUNT(*) AS n FROM events').n, 1);
  assert.equal(library.nextEpisode(id).number, 2);
  library.watchUpTo(id, rows[35].id);
  assert.equal(library.detail(id).status, 'COMPLETED');
  library.unwatch(id, rows[35].id);
  assert.equal(library.detail(id).status, 'WATCHING');
  library.edit(id, { personalRating: 8.5, favorite: true });
  library.save(tougen());
  const item = library.list()[0];
  assert.deepEqual([item.personalRating, item.favorite, item.watched, library.list().length], [8.5, true, 35, 1]);
  assert.throws(() => library.edit(id, { personalRating: 8.3 }));
});

test('backup round-trips, merges once and rejects damage', () => {
  const { db, library } = setup();
  const id = library.save(tougen());
  library.watch(id, library.orderedEpisodes(id)[0].id);
  library.edit(id, { personalRating: 9, favorite: true });
  library.watch(library.save(movieDetails('tt1375666', 'Inception', 148)));
  const file = JSON.parse(JSON.stringify(exportBackup(db)));
  assert.equal(validateBackup(file), null);
  const other = openDb(':memory:');
  assert.deepEqual(importBackup(other, file), { titles: 2, episodes: 36, events: 2 });
  assert.deepEqual(importBackup(other, file), { titles: 0, episodes: 0, events: 0 });
  assert.deepEqual(createLibrary(other).list().map((i) => [i.title, i.watched, i.status, i.favorite]).sort(), library.list().map((i) => [i.title, i.watched, i.status, i.favorite]).sort());
  file.episodes[0].seasonId = 999;
  assert.throws(() => importBackup(openDb(':memory:'), file), /episodes/);
});

test('statistics separate runtime hours from measured screen time', async () => {
  const { db, library, beat } = setup();
  await beat({ ranges: [[0, 288]], seconds: 90 });
  await beat({ host: 'youtube.com', candidates: [{ title: 'Cats' }], seconds: 30 });
  const stats = statistics(db, library, 7);
  assert.equal(stats.totals.minutes, 24);
  assert.equal(stats.totals.automatic, 1);
  assert.equal(stats.screen.seconds, 120);
  assert.deepEqual([stats.screen.daily.at(-1).ANIME, stats.screen.daily.at(-1).OTHER], [90, 30]);
  const today = localDay();
  assert.deepEqual(streaks([today, addDays(today, -1), addDays(today, -5)], today), { current: 2, longest: 2 });
});

test('recommendations follow taste and skip known titles', () => {
  const lib = [{ personalRating: 9, status: 'COMPLETED', favorite: false, watched: 1, genres: ['Action'], lastWatchedAt: 1 }, { personalRating: 2, status: 'DROPPED', favorite: false, watched: 1, genres: ['Romance'], lastWatchedAt: 1 }];
  const { genres, seeds } = tasteOf(lib);
  assert.equal(seeds.length, 1);
  const item = (title, genre) => ({ item: { provider: 'ANILIST', externalId: title, title, genres: [genre], score: 7 }, boost: 1, reason: 'r' });
  assert.deepEqual(rank([item('Soft', 'Romance'), item('Known', 'Action'), item('Fight', 'Action')], genres, (i) => i.title === 'Known').map((i) => i.title), ['Fight', 'Soft']);
});

test('other websites cannot read or write the library', async () => {
  const { server } = createApp({ dbPath: ':memory:', providers: {}, log: () => {} });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const base = `http://127.0.0.1:${server.address().port}`;
  const call = (path, headers, body) => fetch(base + path, { method: body ? 'POST' : 'GET', headers: { 'content-type': 'application/json', ...headers }, body }).then((r) => r.status);
  assert.equal(await call('/api/library', {}), 200);
  assert.equal(await call('/api/library', { origin: 'https://evil.example' }), 403);
  assert.equal(await call('/api/remove', { origin: 'https://evil.example' }, '{"id":1}'), 403);
  assert.equal(await call('/api/status', { origin: 'chrome-extension://abc' }), 200);
  assert.equal(await call('/api/export', { origin: 'chrome-extension://abc' }), 403);
  assert.equal(await call('/..%2fserver.js', {}), 404);
  server.close(); server.closeAllConnections();
});

test('phone sync sends each finished episode once and follows the cursor', async () => {
  const { db, library } = setup();
  const sync = createSync(db, {});
  const id = library.save(tougen());
  const [one, two] = db.all('SELECT id FROM episodes ORDER BY id LIMIT 2');
  library.watch(id, one.id);
  library.addManual({ title: 'Not watched', type: 'MOVIE' });
  const first = sync.changes({ pc: null, after: 0 });
  assert.equal(first.backup.events.length, 1);
  assert.deepEqual(first.backup.media.map((m) => m.title), ['TOUGEN ANKI']);
  assert.equal(validateBackup(first.backup), null);
  assert.deepEqual(first.played, []);
  assert.equal(sync.changes({ pc: first.pc, after: first.seq }).backup.media.length, 0);
  // Undo reuses the event id, which must still count as news.
  library.unwatch(id, one.id);
  library.watch(id, two.id);
  const next = sync.changes({ pc: first.pc, after: first.seq });
  assert.deepEqual(next.backup.events.map((e) => e.episodeId), [two.id]);
  assert.equal(sync.changes({ pc: 'another computer', after: 99 }).backup.events.length, 1);
  importBackup(db, exportBackup(db));
  assert.equal(sync.status().waiting, 1);
});

test('only a phone with the pairing code gets an answer', async () => {
  const port = 20_000 + Math.floor(Math.random() * 20_000);
  const { server, sync } = createApp({ dbPath: ':memory:', providers: {}, syncPort: port, log: () => {} });
  const ask = (key) => new Promise((resolve, reject) => {
    const socket = connect(port, '127.0.0.1');
    const frame = seal(key, requestAad, { v: 1, pc: null, after: 0, name: 'Test phone' });
    const chunks = [];
    socket.on('connect', () => socket.write(frame)).on('data', (chunk) => chunks.push(chunk)).on('error', reject);
    socket.on('close', () => { const all = Buffer.concat(chunks); resolve(all.length ? open(key, responseAad(frame.subarray(4, 16)), all.subarray(4)) : null); });
  });
  const find = (key) => new Promise((resolve) => {
    const socket = createSocket('udp4');
    const nonce = randomBytes(16);
    const timer = setTimeout(() => { socket.close(); resolve(false); }, 400);
    socket.on('message', (answer) => { clearTimeout(timer); socket.close(); resolve(answer.equals(foundProof(key, nonce))); });
    socket.send(findPacket(key, nonce), port, '127.0.0.1');
  });
  await assert.rejects(ask(keyOf('AAAA')), /ECONNREFUSED/); // closed until paired
  sync.pair();
  const code = sync.status().code;
  assert.match(code, /^(?:[0-9A-Z]{4}-){3}[0-9A-Z]{4}$/);
  await new Promise((resolve) => setTimeout(resolve, 100));
  assert.equal((await ask(keyOf(code.toLowerCase().replaceAll('-', ' ')))).v, 1);
  assert.equal(sync.status().last.phone, 'Test phone');
  assert.equal(await ask(keyOf('WRON-GCOD-E000-0000')), null);
  assert.deepEqual([await find(keyOf(code)), await find(keyOf('WRON-GCOD-E000-0000'))], [true, false]);
  sync.unpair();
  await assert.rejects(ask(keyOf(code)), /ECONNREFUSED/);
  server.emit('close');
});

test('the encryption matches the phone app', () => {
  // PcSyncProtocolTest.kt checks the same values.
  assert.equal(keyOf('ABCD-EFGH-JKMN-PQRS').toString('hex'), '9ca7e2b7d0a1a441b79d43a76c473b49692cdcc15887398ed87a2f253d931d88');
  assert.equal(findPacket(keyOf('ABCD-EFGH-JKMN-PQRS'), Buffer.alloc(16, 7)).toString('hex'), '5345454e4c5931070707070707070707070707070707076488aaa780313af3b68e89f5b917ea9a');
});

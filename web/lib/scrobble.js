import { localDay } from './db.js';
import { InputError, TYPES, isSeries } from './library.js';
import { interpret, normalize, similarity } from './parse.js';

/** Sites where almost nothing is a trackable title: only time is counted. */
const SOCIAL = /(?:^|\.)(?:youtube\.com|youtube-nocookie\.com|twitch\.tv|kick\.com|tiktok\.com|instagram\.com|facebook\.com|x\.com|twitter\.com|reddit\.com|vimeo\.com|dailymotion\.com|udemy\.com|coursera\.org|linkedin\.com)$/;
const ANIME_HOST = /anime|crunchyroll|hidive|aniwatch|hianime|gogo|zoro|anilist|wakanim|adn/i;
const BUCKET = 5;
const REWATCH_AFTER = 6 * 3_600_000;
const LIVE_WINDOW = 50_000;

/** Union of [start, end) bucket ranges. */
export function mergeRanges(a, b) {
  const sorted = [...a, ...b].filter((r) => Array.isArray(r) && r.length === 2 && r.every(Number.isInteger) && r[0] >= 0 && r[1] > r[0] && r[1] < 100_000)
    .sort((x, y) => x[0] - y[0]);
  const out = [];
  for (const [start, end] of sorted) {
    const last = out.at(-1);
    if (last && start <= last[1]) last[1] = Math.max(last[1], end);
    else out.push([start, end]);
  }
  return out;
}

export function coverageOf(ranges, duration) {
  if (!(duration > 0)) return 0;
  return Math.min(1, (ranges.reduce((sum, [start, end]) => sum + end - start, 0) * BUCKET) / duration);
}

export function createScrobbler(db, library, providers, { onChange = () => {}, log = console.error } = {}) {
  const resolving = new Map();
  const threshold = () => db.setting('threshold', 0.8);

  function locate(mediaId, seasonNumber, detected) {
    const item = library.media(mediaId);
    if (!item) return null;
    if (!isSeries(item.type)) return { mediaId, episodeId: null, runtime: item.runtimeMinutes };
    if (detected.episode === null) return null;
    const rows = library.orderedEpisodes(mediaId);
    const inSeason = (season) => rows.find((row) => row.seasonNumber === season && row.number === detected.episode);
    // AniList splits a season into parts; sites count straight through them.
    const groups = siteSeasons(mediaId);
    const onSite = (season) => (groups ? rows.filter((row) => groups[season - 1]?.includes(row.seasonNumber))[detected.episode - 1] : inSeason(season));
    let row = null;
    // A season-specific name ("... Nikko Kegon Falls Arc") beats a site's own numbering.
    if (seasonNumber && seasonNumber > 1) row = inSeason(seasonNumber);
    row ??= detected.season !== null ? onSite(detected.season) ?? null : null;
    if (!row && detected.season === null) row = inSeason(seasonNumber ?? 1);
    // Sites that never restart numbering: episode 25 of a 24-episode season one.
    if (!row && (detected.season ?? 1) <= 1) row = rows.find((candidate) => candidate.absoluteNumber === detected.episode && candidate.seasonNumber);
    return row ? { mediaId, episodeId: row.id, runtime: row.runtimeMinutes ?? item.runtimeMinutes } : null;
  }

  /** [[1], [2], [3, 4]] when season four is "Season 3 Part 2"; null when nothing is split. */
  function siteSeasons(mediaId) {
    const seasons = db.all('SELECT number, title FROM seasons WHERE mediaId = ? AND number > 0 ORDER BY number', mediaId);
    const names = db.all('SELECT name, seasonNumber FROM season_names WHERE mediaId = ?', mediaId);
    const groups = [];
    for (const { number, title } of seasons) {
      const later = [normalize(title), ...names.filter((entry) => entry.seasonNumber === number).map((entry) => entry.name)]
        .some((name) => /(?:part|cour) (?:[2-9]|ii|iii)$|(?:2nd|3rd|second|third) (?:part|cour)$/.test(name));
      if (later && groups.length) groups.at(-1).push(number); else groups.push([number]);
    }
    return groups.length === seasons.length ? null : groups;
  }

  function fromLibrary(detected) {
    const key = normalize(detected.title);
    const wantsSeries = detected.episode !== null;
    const alias = db.get('SELECT * FROM aliases WHERE name = ?', key);
    if (alias?.ignored) return { ignored: true };
    if (alias) return { mediaId: alias.mediaId, seasonNumber: alias.seasonNumber, chosen: true };
    const season = db.get('SELECT * FROM season_names WHERE name = ? ORDER BY seasonNumber', key);
    if (season && wantsSeries) return season;
    const hit = library.list().find((item) => item.series === wantsSeries
      && [item.title, item.originalTitle, ...item.alternateTitles].some((name) => name && normalize(name) === key));
    return hit ? { mediaId: hit.id, seasonNumber: null } : null;
  }

  async function search(detected, host) {
    const wantsSeries = detected.episode !== null;
    const results = await Promise.allSettled([
      providers.searchAnime(detected.title),
      providers.searchCinemeta(wantsSeries ? 'series' : 'movie', detected.title),
    ]);
    if (results.every((result) => result.status === 'rejected')) throw results[0].reason;
    const pool = results.flatMap((result) => (result.status === 'fulfilled' ? result.value : []));
    return pool.filter((item) => isSeries(item.type) === wantsSeries).map((item) => ({
      item, score: Math.max(...[item.title, item.originalTitle, ...item.alternateTitles].filter(Boolean).map((name) => similarity(name, detected.title))),
    })).filter((entry) => entry.score >= 0.45)
      .sort((a, b) => b.score - a.score || Number(ANIME_HOST.test(host) && b.item.provider === 'ANILIST') - Number(ANIME_HOST.test(host) && a.item.provider === 'ANILIST'));
  }

  /** Picks one search result, or null when a human should decide. */
  async function choose(ranked, host, duration) {
    const exact = ranked.filter((entry) => entry.score === 1).map((entry) => entry.item);
    if (!exact.length) return ranked[0]?.score >= 0.93 && (ranked[1]?.score ?? 0) < ranked[0].score - 0.1 ? ranked[0].item : null;
    const anime = exact.find((item) => item.provider === 'ANILIST');
    const others = exact.filter((item) => item.provider === 'CINEMETA');
    if (anime && (ANIME_HOST.test(host) || !others.length)) return anime;
    if (others.length === 1 && !anime) return others[0];
    // Same name twice (anime and IMDb, or remakes): let genre and runtime decide.
    const details = (await Promise.all(others.slice(0, 5).map((item) => providers.details('CINEMETA', item.externalId).catch(() => null))))
      .map((detail, index) => ({ detail, item: others[index] })).filter((entry) => entry.detail);
    const minutes = duration / 60;
    const close = (runtime) => Boolean(runtime) && Math.abs(runtime - minutes) <= Math.max(4, minutes * 0.06);
    // An animated IMDb entry next to an anime of the same name is that same anime.
    const rivals = anime ? details.filter(({ detail }) => !detail.media.genres.includes('Animation')) : details;
    const fits = rivals.filter(({ detail }) => close(detail.media.runtimeMinutes));
    if (anime && (!rivals.length || (close(anime.runtimeMinutes) && !fits.length))) return anime;
    if (rivals.length === 1) return rivals[0].item;
    if (fits.length === 1) return fits[0].item;
    return isSeries(others[0].type) ? others[0] : null;
  }

  async function resolve(id) {
    const row = db.get('SELECT * FROM playback WHERE id = ?', id);
    if (!row || row.state !== 'pending') return;
    const detected = { title: row.title, season: row.season, episode: row.episode };
    const local = fromLibrary(detected);
    if (local?.ignored) return setState(id, 'other');
    // Far too long for the title we know: probably another work with the same name.
    const known = local && library.media(local.mediaId).runtimeMinutes;
    if (local && (local.chosen || !known || row.duration <= known * 60 * 1.6)) {
      const place = locate(local.mediaId, local.seasonNumber, detected);
      return place ? attach(id, place) : setState(id, 'review');
    }
    const ranked = await search(detected, row.host);
    const social = SOCIAL.test(row.host);
    if (!ranked.length) return setState(id, social ? 'other' : detected.episode !== null || row.duration >= 3600 ? 'review' : 'other');
    const suggestions = ranked.slice(0, 5).map(({ item }) => ({ provider: item.provider, externalId: item.externalId, title: item.title, type: item.type,
      year: item.releaseDate?.slice(0, 4) ?? null, posterUrl: item.posterUrl }));
    if (social) return ranked[0].score === 1 && row.duration >= 900 ? setState(id, 'review', suggestions) : setState(id, 'other');
    const pick = db.setting('autoAdd', true) ? await choose(ranked, row.host, row.duration) : null;
    if (!pick) {
      const plausible = detected.episode !== null || row.duration >= 3600 || ranked[0].score === 1;
      return setState(id, plausible ? 'review' : 'other', suggestions);
    }
    const details = await providers.details(pick.provider, pick.externalId);
    // Someone may have dismissed or matched it while the network was busy.
    if (db.get('SELECT state FROM playback WHERE id = ?', id)?.state !== 'pending') return;
    const mediaId = library.save(details);
    const place = locate(mediaId, details.selectedSeason, detected);
    return place ? attach(id, place) : setState(id, 'review', suggestions);
  }

  function setState(id, state, suggestions) {
    db.update('playback', id, { state, ...(suggestions ? { suggestions } : {}) });
    onChange();
  }

  function attach(id, place) {
    db.update('playback', id, { mediaId: place.mediaId, episodeId: place.episodeId, state: 'matched' });
    const status = db.get('SELECT status FROM progress WHERE mediaId = ?', place.mediaId)?.status;
    if (status !== 'COMPLETED' && status !== 'WATCHING' && !library.hasWatched(place.mediaId, place.episodeId)) library.setStatus(place.mediaId, 'WATCHING');
    completeIfDone(id);
    onChange();
  }

  function completeIfDone(id) {
    const row = db.get('SELECT * FROM playback WHERE id = ?', id);
    if (row.state !== 'matched' || row.completedAt || row.coverage < threshold()) return false;
    const item = library.media(row.mediaId);
    const runtime = (row.episodeId ? db.get('SELECT runtimeMinutes FROM episodes WHERE id = ?', row.episodeId)?.runtimeMinutes : null) ?? item.runtimeMinutes;
    // A two-minute "Episode 5" clip is a trailer, not the episode.
    if (row.duration < 120 || (runtime && row.duration < runtime * 60 * 0.4)) return false;
    const last = db.get('SELECT MAX(completedAt) AS at FROM events WHERE mediaId = ? AND episodeId IS ?', row.mediaId, row.episodeId).at;
    let eventId = null;
    const options = { at: row.lastAt, source: `auto:${row.host}` };
    db.tx(() => {
      if (last === null) eventId = library.watch(row.mediaId, row.episodeId, options);
      else if (row.lastAt - last > REWATCH_AFTER) eventId = library.addEvent(row.mediaId, row.episodeId, { ...options, type: 'REWATCH' });
      db.update('playback', id, { completedAt: row.lastAt, eventId });
    });
    return true;
  }

  function startResolve(id) {
    if (!resolving.has(id)) {
      const job = resolve(id).catch((error) => log(`Could not match playback ${id}: ${error.message}`)).finally(() => resolving.delete(id));
      resolving.set(id, job);
    }
    return resolving.get(id);
  }

  const view = (row) => row && ({
    id: row.id, host: row.host, title: row.title, rawTitle: row.rawTitle, season: row.season, episode: row.episode, state: row.state,
    coverage: row.coverage, position: row.position, duration: row.duration, mediaId: row.mediaId, episodeId: row.episodeId,
    completedAt: row.completedAt, lastAt: row.lastAt, playing: Boolean(row.playing) && Date.now() - row.lastAt < LIVE_WINDOW,
    mediaTitle: row.mediaTitle ?? null, posterUrl: row.posterUrl ?? null, matchedSeason: row.matchedSeason ?? null, matchedEpisode: row.matchedEpisode ?? null,
    seconds: row.seconds ?? 0, suggestions: JSON.parse(row.suggestions ?? '[]'), auto: Boolean(row.eventId),
  });
  const SELECT = `SELECT p.*, m.title AS mediaTitle, m.posterUrl, s.number AS matchedSeason, e.number AS matchedEpisode,
      (SELECT SUM(seconds) FROM watch_time t WHERE t.playbackId = p.id) AS seconds
    FROM playback p LEFT JOIN media m ON m.id = p.mediaId LEFT JOIN episodes e ON e.id = p.episodeId LEFT JOIN seasons s ON s.id = e.seasonId`;

  const api = {
    /** Handles one report from the extension. Safe to retry: `id` is remembered. */
    beat(input) {
      const host = String(input.host ?? '').toLowerCase().replace(/^www\./, '').slice(0, 200);
      const beatId = String(input.id ?? '').slice(0, 80);
      if (!host || !beatId || !Array.isArray(input.candidates)) throw new InputError('Malformed report');
      const now = Date.now();
      const at = Math.min(now, Math.max(now - 14 * 86_400_000, Number(input.at) || now));
      const seconds = Math.min(120, Math.max(0, Number(input.seconds) || 0));
      const duration = Number.isFinite(input.duration) && input.duration > 0 ? Math.min(input.duration, 86_400) : null;
      const seen = interpret({ candidates: input.candidates, host, path: input.path });
      const title = (seen.title || seen.raw).slice(0, 300);
      const key = [host, normalize(title) || title, seen.season ?? '', seen.episode ?? ''].join('|');
      const instance = String(input.instance ?? '').slice(0, 80);

      const id = db.tx(() => {
        if (db.run('INSERT OR IGNORE INTO beats VALUES (?, ?)', beatId, now).changes === 0) return db.get('SELECT id FROM playback WHERE key = ?', key)?.id ?? null;
        db.run('DELETE FROM beats WHERE at < ?', now - 15 * 86_400_000);
        let row = db.get('SELECT * FROM playback WHERE key = ?', key);
        if (!row) {
          // With no episode number, only something film-length or labelled as a film is worth looking up.
          const candidate = duration !== null && duration >= 120 && normalize(title) && (seen.episode !== null || seen.kind === 'movie' || (duration >= 3000 && !SOCIAL.test(host)));
          const newId = db.insert('playback', { key, host, rawTitle: seen.raw, title, season: seen.season, episode: seen.episode, duration,
            state: candidate ? 'pending' : 'other', firstAt: at, lastAt: at, instance });
          row = db.get('SELECT * FROM playback WHERE id = ?', newId);
        }
        const fields = { lastAt: Math.max(at, row.lastAt), position: Math.max(0, Number(input.position) || 0), playing: input.playing ? 1 : 0, duration: duration ?? row.duration, instance };
        let ranges = JSON.parse(row.ranges);
        if (row.completedAt) {
          // Finished: the same tab only adds time; a later visit starts a possible rewatch.
          if (row.instance !== instance && at - row.lastAt > REWATCH_AFTER) { ranges = []; fields.completedAt = null; fields.eventId = null; } else ranges = null;
          if (ranges === null) fields.instance = row.instance;
        }
        if (ranges) {
          ranges = mergeRanges(ranges, input.ranges ?? []);
          fields.ranges = ranges;
          fields.coverage = coverageOf(ranges, fields.duration);
        }
        db.update('playback', row.id, fields);
        if (seconds > 0) {
          db.run('INSERT INTO watch_time VALUES (?, ?, ?, ?) ON CONFLICT DO UPDATE SET seconds = seconds + excluded.seconds',
            row.id, localDay(at), new Date(at).getHours(), seconds);
        }
        return row.id;
      });
      if (id === null) return { result: null, done: Promise.resolve() };
      const row = db.get('SELECT state FROM playback WHERE id = ?', id);
      let done = Promise.resolve();
      if (row.state === 'pending') done = startResolve(id);
      else completeIfDone(id);
      onChange();
      return { result: view(db.get(`${SELECT} WHERE p.id = ?`, id)), done };
    },

    now: () => db.all(`${SELECT} WHERE p.lastAt > ? AND p.playing = 1 ORDER BY p.lastAt DESC`, Date.now() - LIVE_WINDOW).map(view),
    review: () => db.all(`${SELECT} WHERE p.state = 'review' ORDER BY p.lastAt DESC LIMIT 100`).map(view).filter((row) => row.seconds >= 60),
    activity: (limit = 100) => db.all(`${SELECT} ORDER BY p.lastAt DESC LIMIT ?`, limit).map(view),
    recent: () => view(db.get(`${SELECT} ORDER BY p.lastAt DESC LIMIT 1`)),

    /** The user says what a detection really is; the answer is remembered for that title. */
    async match(id, { provider, externalId, mediaId, season, episode }) {
      const row = db.get('SELECT * FROM playback WHERE id = ?', id) ?? (() => { throw new InputError('That detection is gone'); })();
      let selected = null;
      if (!mediaId) {
        const details = await providers.details(provider, externalId);
        mediaId = library.save(details);
        selected = details.selectedSeason;
      }
      const item = library.media(mediaId) ?? (() => { throw new InputError('That title is not in your library'); })();
      const detected = { season: Number(season) || row.season, episode: Number(episode) || row.episode };
      const place = locate(mediaId, season ? null : selected, detected);
      if (!place) throw new InputError(`Which episode of ${item.title} was it?`);
      db.tx(() => {
        undoEvent(row);
        db.run('INSERT OR REPLACE INTO aliases VALUES (?, ?, ?, 0)', normalize(row.title), mediaId, season ? Number(season) : selected);
        db.update('playback', id, { completedAt: null, eventId: null });
        attach(id, place);
      });
      // Other episodes waiting under the same name can now be placed too.
      for (const other of db.all("SELECT id, title FROM playback WHERE state = 'review' AND id <> ?", id)) {
        if (normalize(other.title) === normalize(row.title)) { db.update('playback', other.id, { state: 'pending' }); await startResolve(other.id); }
      }
    },
    /** "Not a title": keep the time, stop asking. */
    ignore(id) {
      const row = db.get('SELECT * FROM playback WHERE id = ?', id);
      if (!row) return;
      db.tx(() => {
        undoEvent(row);
        db.run('INSERT OR REPLACE INTO aliases VALUES (?, NULL, NULL, 1)', normalize(row.title));
        db.update('playback', id, { state: 'other', mediaId: null, episodeId: null, eventId: null, completedAt: null });
      });
      onChange();
    },
    forget(id) { db.run('DELETE FROM playback WHERE id = ?', id); onChange(); },
    /** Retry detections that failed while offline. */
    async retryPending() {
      for (const row of db.all("SELECT id FROM playback WHERE state = 'pending' ORDER BY lastAt DESC LIMIT 10")) await startResolve(row.id);
    },
  };

  function undoEvent(row) {
    if (!row.eventId || !row.mediaId) return;
    db.run('DELETE FROM events WHERE id = ?', row.eventId);
    if (library.media(row.mediaId)) library.refreshProgress(row.mediaId);
  }
  return api;
}

export { TYPES };

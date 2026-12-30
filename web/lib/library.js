import { addDays, localDay } from './db.js';
import { normalize } from './parse.js';

export const TYPES = {
  ANIME_SERIES: 'ANIME', ANIME_MOVIE: 'ANIME', CARTOON_SERIES: 'CARTOONS', CARTOON_MOVIE: 'CARTOONS',
  TV_SERIES: 'SERIES', DOCUMENTARY_SERIES: 'SERIES', MOVIE: 'MOVIES', DOCUMENTARY_MOVIE: 'MOVIES',
};
export const STATUSES = ['PLAN_TO_WATCH', 'WATCHING', 'COMPLETED', 'ON_HOLD', 'DROPPED'];
export const isSeries = (type) => type.endsWith('SERIES');

export class InputError extends Error {}

const json = (value) => { try { return JSON.parse(value) ?? []; } catch { return []; } };

export function createLibrary(db) {
  const media = (id) => db.get('SELECT * FROM media WHERE id = ?', id);
  const requireMedia = (id) => media(id) ?? fail('That title is not in your library');
  function fail(message) { throw new InputError(message); }

  const watchedIds = (mediaId) => new Set(
    db.all('SELECT DISTINCT episodeId FROM events WHERE mediaId = ? AND completedAt IS NOT NULL AND episodeId IS NOT NULL', mediaId)
      .map((row) => row.episodeId));

  /** Regular seasons in order, specials last. */
  const orderedEpisodes = (mediaId) => db.all(
    `SELECT e.*, s.number AS seasonNumber FROM episodes e JOIN seasons s ON s.id = e.seasonId
     WHERE e.mediaId = ? ORDER BY COALESCE(NULLIF(s.number, 0), 9999), s.sortOrder, e.number, e.id`, mediaId);

  function nextEpisode(mediaId) {
    const watched = watchedIds(mediaId);
    const today = localDay();
    const open = orderedEpisodes(mediaId).filter((row) => !watched.has(row.id) && row.seasonNumber);
    return open.find((row) => !row.airDate || row.airDate <= today) ?? null;
  }

  /** Same rule as the phone app: status follows the watch history. */
  function refreshProgress(mediaId) {
    const item = requireMedia(mediaId);
    const current = db.get('SELECT * FROM progress WHERE mediaId = ?', mediaId);
    const events = db.all('SELECT * FROM events WHERE mediaId = ? AND completedAt IS NOT NULL', mediaId);
    const dates = events.map((event) => event.localDate).sort();
    let status = current?.status ?? 'PLAN_TO_WATCH';
    if (isSeries(item.type)) {
      const regular = db.get(`SELECT COUNT(DISTINCT v.episodeId) AS n FROM events v JOIN episodes e ON e.id = v.episodeId
        JOIN seasons s ON s.id = e.seasonId WHERE v.mediaId = ? AND v.completedAt IS NOT NULL AND s.number > 0`, mediaId).n;
      const known = db.get(`SELECT COUNT(*) AS n FROM episodes e JOIN seasons s ON s.id = e.seasonId WHERE e.mediaId = ? AND s.number > 0`, mediaId).n;
      const total = item.totalEpisodes || known;
      if (total > 0 && regular >= total) status = 'COMPLETED';
      else if (events.length || status === 'COMPLETED') status = 'WATCHING';
    } else if (events.length) status = 'COMPLETED';
    else if (status === 'COMPLETED') status = 'PLAN_TO_WATCH';
    saveProgress(mediaId, {
      status, startDate: dates[0] ?? current?.startDate ?? null,
      completionDate: status === 'COMPLETED' ? dates.at(-1) ?? localDay() : null, pausedAt: null,
    });
    return status;
  }

  function saveProgress(mediaId, fields) {
    if (db.get('SELECT 1 FROM progress WHERE mediaId = ?', mediaId)) {
      db.update('progress', mediaId, { ...fields, updatedAt: Date.now() }, 'mediaId');
    } else db.insert('progress', { mediaId, status: 'PLAN_TO_WATCH', ...fields, updatedAt: Date.now() });
  }

  function addEvent(mediaId, episodeId, { at = Date.now(), type = 'FIRST_WATCH', source = 'manual' } = {}) {
    return db.insert('events', { mediaId, episodeId, eventType: type, startedAt: at, completedAt: at, localDate: localDay(at), source });
  }

  const hasWatched = (mediaId, episodeId) => Boolean(db.get(
    'SELECT 1 FROM events WHERE mediaId = ? AND episodeId IS ? AND completedAt IS NOT NULL', mediaId, episodeId));

  function setGenres(mediaId, names) {
    for (const name of names ?? []) {
      if (!name?.trim()) continue;
      db.run('INSERT OR IGNORE INTO genres (name) VALUES (?)', name.trim());
      db.run('INSERT OR IGNORE INTO media_genres SELECT ?, id FROM genres WHERE name = ?', mediaId, name.trim());
    }
  }

  const CORE = ['title', 'originalTitle', 'synopsis', 'posterUrl', 'backdropUrl', 'releaseDate', 'endDate', 'runtimeMinutes',
    'totalSeasons', 'totalEpisodes', 'studio', 'imdbId', 'imdbRating'];

  /** Inserts or refreshes a provider title. Personal data and history are never touched. */
  function save(details) {
    return db.tx(() => {
      const now = Date.now();
      const source = details.media;
      const linked = details.links
        .map((link) => db.get('SELECT mediaId FROM provider_ids WHERE provider = ? AND externalId = ?', link.provider, link.externalId))
        .find(Boolean);
      const twin = linked ? null : db.all('SELECT * FROM media WHERE title = ? COLLATE NOCASE AND type = ?', source.title, source.type)
        .find((row) => !row.releaseDate || !source.releaseDate || row.releaseDate.slice(0, 4) === source.releaseDate.slice(0, 4));
      let id = linked?.mediaId ?? twin?.id;
      const existing = id ? media(id) : null;
      const fields = { metadataSource: source.provider, metadataUpdatedAt: now, lastModifiedAt: now, providerScore: source.score,
        tags: source.tags ?? [], alternateTitles: source.alternateTitles ?? [] };
      for (const key of CORE) if (source[key] != null && !(existing?.locallyEdited)) fields[key] = source[key];
      if (source.castNames?.length) fields.castNames = source.castNames;
      if (source.directorNames?.length) fields.directorNames = source.directorNames;
      if (existing) db.update('media', id, fields);
      else {
        id = db.insert('media', { type: source.type, addedAt: now, ...fields });
        saveProgress(id, { status: 'PLAN_TO_WATCH' });
      }
      setGenres(id, source.genres);
      for (const link of details.links) {
        db.run('INSERT OR IGNORE INTO provider_ids (mediaId, provider, externalId, linkedAt) VALUES (?, ?, ?, ?)', id, link.provider, link.externalId, now);
      }
      details.seasons.forEach((season, index) => {
        let row = season.number
          ? db.get('SELECT id FROM seasons WHERE mediaId = ? AND number = ?', id, season.number)
          : db.get('SELECT id FROM seasons WHERE mediaId = ? AND COALESCE(number, 0) = 0', id);
        const data = { title: season.title, episodeCount: season.episodeCount, airDate: season.airDate, endDate: season.endDate,
          posterUrl: season.posterUrl, metadataSource: source.provider, sortOrder: index };
        if (row) db.update('seasons', row.id, data);
        else row = { id: db.insert('seasons', { mediaId: id, number: season.number, ...data }) };
        const known = new Map(db.all('SELECT * FROM episodes WHERE seasonId = ?', row.id).map((episode) => [episode.number, episode]));
        for (const episode of season.episodes) {
          const old = known.get(episode.number);
          const { number, ...rest } = episode;
          if (old) db.update('episodes', old.id, Object.fromEntries(Object.entries(rest).filter(([, value]) => value != null)));
          else db.insert('episodes', { mediaId: id, seasonId: row.id, number, ...rest, metadataSource: source.provider });
        }
        for (const name of season.names ?? []) {
          const key = normalize(name);
          if (key && season.number) db.run('INSERT OR IGNORE INTO season_names VALUES (?, ?, ?)', key, id, season.number);
        }
      });
      if (existing && isSeries(existing.type) && db.get('SELECT 1 FROM events WHERE mediaId = ?', id)) {
        const { status } = db.get('SELECT status FROM progress WHERE mediaId = ?', id) ?? {};
        // New episodes reopen a finished title; an explicit hold or drop is respected.
        if (status === 'COMPLETED' || status === 'WATCHING') refreshProgress(id);
      }
      return id;
    });
  }

  function addManual(input) {
    const title = String(input.title ?? '').trim().slice(0, 300);
    if (!title) fail('A title is required');
    if (!TYPES[input.type]) fail('Pick a type');
    const count = Math.min(5000, Math.max(0, Math.trunc(Number(input.totalEpisodes) || 0)));
    const runtimeMinutes = Math.min(1000, Math.max(0, Math.trunc(Number(input.runtimeMinutes) || 0))) || null;
    if (db.get('SELECT 1 FROM media WHERE title = ? COLLATE NOCASE AND type = ?', title, input.type)) fail('That title is already in your library');
    return db.tx(() => {
      const now = Date.now();
      const id = db.insert('media', { title, type: input.type, runtimeMinutes, totalEpisodes: isSeries(input.type) && count ? count : null,
        metadataSource: 'MANUAL', addedAt: now, lastModifiedAt: now });
      saveProgress(id, { status: 'PLAN_TO_WATCH' });
      if (isSeries(input.type)) {
        const seasonId = db.insert('seasons', { mediaId: id, number: 1, episodeCount: count || null, metadataSource: 'MANUAL' });
        for (let number = 1; number <= count; number += 1) {
          db.insert('episodes', { mediaId: id, seasonId, number, absoluteNumber: number, runtimeMinutes, metadataSource: 'MANUAL' });
        }
      }
      return id;
    });
  }

  const LIST_SQL = `SELECT m.id, m.type, m.title, m.originalTitle, m.alternateTitles, m.posterUrl, m.backdropUrl, m.releaseDate, m.runtimeMinutes,
      m.totalEpisodes, m.providerScore, m.imdbRating, m.personalRating, m.addedAt, COALESCE(p.status, 'PLAN_TO_WATCH') AS status,
      (SELECT GROUP_CONCAT(g.name, '|') FROM media_genres mg JOIN genres g ON g.id = mg.genreId WHERE mg.mediaId = m.id) AS genres,
      (SELECT COUNT(DISTINCT v.episodeId) FROM events v WHERE v.mediaId = m.id AND v.completedAt IS NOT NULL) AS watched,
      (SELECT COUNT(*) FROM episodes e JOIN seasons s ON s.id = e.seasonId WHERE e.mediaId = m.id AND s.number > 0) AS known,
      (SELECT MAX(v.completedAt) FROM events v WHERE v.mediaId = m.id) AS lastWatchedAt,
      EXISTS (SELECT 1 FROM list_items i JOIN lists l ON l.id = i.listId WHERE i.mediaId = m.id AND l.smartFilter = 'FAVORITES') AS favorite
    FROM media m LEFT JOIN progress p ON p.mediaId = m.id`;
  const shape = (row) => ({ ...row, category: TYPES[row.type], series: isSeries(row.type), genres: row.genres ? row.genres.split('|') : [],
    alternateTitles: json(row.alternateTitles), favorite: Boolean(row.favorite), total: row.totalEpisodes || row.known });

  const brief = (row) => (row ? { id: row.id, season: row.seasonNumber, number: row.number, title: row.title, airDate: row.airDate } : null);

  const api = {
    media, save, addManual, addEvent, hasWatched, refreshProgress, nextEpisode, orderedEpisodes,
    list: () => db.all(`${LIST_SQL} ORDER BY m.addedAt DESC, m.id DESC`).map(shape),

    detail(id) {
      const item = requireMedia(id);
      const row = shape(db.get(`${LIST_SQL} WHERE m.id = ?`, id));
      const watches = new Map();
      for (const event of db.all('SELECT * FROM events WHERE mediaId = ? AND completedAt IS NOT NULL ORDER BY completedAt', id)) {
        const key = event.episodeId ?? 0;
        const seen = watches.get(key) ?? { count: 0 };
        watches.set(key, { count: seen.count + 1, at: event.completedAt, source: event.source });
      }
      const episodes = orderedEpisodes(id).map((episode) => ({ ...brief(episode), absolute: episode.absoluteNumber, seasonId: episode.seasonId,
        runtime: episode.runtimeMinutes, watched: watches.get(episode.id) ?? null }));
      return {
        ...item, ...row, castNames: json(item.castNames), directorNames: json(item.directorNames), tags: json(item.tags),
        progress: db.get('SELECT * FROM progress WHERE mediaId = ?', id), next: brief(nextEpisode(id)), movieWatch: watches.get(0) ?? null,
        seasons: db.all('SELECT * FROM seasons WHERE mediaId = ? ORDER BY COALESCE(NULLIF(number, 0), 9999), sortOrder', id)
          .map((season) => ({ ...season, episodes: episodes.filter((episode) => episode.seasonId === season.id) })),
        links: db.all('SELECT provider, externalId FROM provider_ids WHERE mediaId = ?', id),
        browserSeconds: db.get('SELECT COALESCE(SUM(t.seconds), 0) AS s FROM watch_time t JOIN playback p ON p.id = t.playbackId WHERE p.mediaId = ?', id).s,
      };
    },

    /** Idempotent: an already watched episode or film is left alone. */
    watch(mediaId, episodeId = null, options = {}) {
      return db.tx(() => {
        const item = requireMedia(mediaId);
        if (isSeries(item.type)) {
          const episode = db.get('SELECT * FROM episodes WHERE id = ? AND mediaId = ?', episodeId, mediaId);
          if (!episode) fail('That episode does not exist');
        } else if (episodeId !== null) fail('Movies have no episodes');
        if (hasWatched(mediaId, episodeId)) return null;
        const eventId = addEvent(mediaId, episodeId, options);
        refreshProgress(mediaId);
        return eventId;
      });
    },
    watchUpTo(mediaId, episodeId) {
      db.tx(() => {
        const rows = orderedEpisodes(mediaId).filter((row) => row.seasonNumber);
        const index = rows.findIndex((row) => row.id === episodeId);
        if (index < 0) fail('That episode does not exist');
        for (const row of rows.slice(0, index + 1)) if (!hasWatched(mediaId, row.id)) addEvent(mediaId, row.id);
        refreshProgress(mediaId);
      });
    },
    unwatch(mediaId, episodeId = null) {
      db.tx(() => {
        db.run('DELETE FROM events WHERE mediaId = ? AND episodeId IS ?', mediaId, episodeId);
        refreshProgress(mediaId);
      });
    },
    setStatus(mediaId, status) {
      if (!STATUSES.includes(status)) fail('Unknown status');
      requireMedia(mediaId);
      db.tx(() => {
        const item = media(mediaId);
        if (status === 'COMPLETED') {
          const today = localDay();
          if (isSeries(item.type)) {
            for (const row of orderedEpisodes(mediaId)) {
              if (row.seasonNumber && (!row.airDate || row.airDate <= today) && !hasWatched(mediaId, row.id)) addEvent(mediaId, row.id);
            }
          } else if (!hasWatched(mediaId, null)) addEvent(mediaId, null);
        }
        const current = db.get('SELECT * FROM progress WHERE mediaId = ?', mediaId);
        saveProgress(mediaId, {
          status, completionDate: status === 'COMPLETED' ? current?.completionDate ?? localDay() : null,
          startDate: current?.startDate ?? (status === 'WATCHING' || status === 'COMPLETED' ? localDay() : null),
          pausedAt: ['ON_HOLD', 'DROPPED'].includes(status) ? Date.now() : null,
        });
      });
    },
    edit(mediaId, input) {
      requireMedia(mediaId);
      const fields = {};
      if ('personalRating' in input) {
        const rating = input.personalRating;
        if (rating !== null && !(typeof rating === 'number' && rating >= 0 && rating <= 10 && Number.isInteger(rating * 2))) fail('Ratings go from 0 to 10 in half steps');
        fields.personalRating = rating;
      }
      if ('review' in input) {
        fields.review = String(input.review ?? '').trim().slice(0, 20000) || null;
        fields.reviewUpdatedAt = Date.now();
        fields.reviewCreatedAt = media(mediaId).reviewCreatedAt ?? Date.now();
      }
      if (Object.keys(fields).length) db.update('media', mediaId, { ...fields, lastModifiedAt: Date.now() });
      if ('favorite' in input) {
        const list = favorites();
        if (input.favorite) {
          db.run('INSERT OR IGNORE INTO list_items SELECT ?, ?, COALESCE(MAX(position), -1) + 1, ? FROM list_items WHERE listId = ?', list, mediaId, Date.now(), list);
        } else db.run('DELETE FROM list_items WHERE listId = ? AND mediaId = ?', list, mediaId);
      }
    },
    remove(mediaId) {
      requireMedia(mediaId);
      db.tx(() => {
        db.run("UPDATE playback SET state = 'other', mediaId = NULL, episodeId = NULL, eventId = NULL WHERE mediaId = ?", mediaId);
        db.run('DELETE FROM media WHERE id = ?', mediaId);
      });
    },

    home() {
      const items = api.list();
      const watching = items.filter((item) => item.status === 'WATCHING')
        .sort((a, b) => (b.lastWatchedAt ?? b.addedAt) - (a.lastWatchedAt ?? a.addedAt))
        .map((item) => ({ ...item, next: brief(nextEpisode(item.id)) }));
      return { continueWatching: watching.filter((item) => item.next || !item.series), caughtUp: watching.filter((item) => item.series && !item.next),
        watchlist: items.filter((item) => item.status === 'PLAN_TO_WATCH').slice(0, 18), recent: api.history(12), upcoming: api.calendar(0, 14).slice(0, 8),
        empty: items.length === 0 };
    },
    history: (limit = 100) => db.all(`SELECT v.id, v.mediaId, v.episodeId, v.eventType, v.completedAt, v.localDate, v.source, m.title, m.type, m.posterUrl,
        e.number, e.title AS episodeTitle, s.number AS season FROM events v JOIN media m ON m.id = v.mediaId
        LEFT JOIN episodes e ON e.id = v.episodeId LEFT JOIN seasons s ON s.id = e.seasonId
        WHERE v.completedAt IS NOT NULL ORDER BY v.completedAt DESC, v.id DESC LIMIT ?`, limit),
    calendar(back = 7, ahead = 45) {
      const today = localDay();
      return db.all(`SELECT e.id, e.mediaId, e.number, e.title AS episodeTitle, e.airDate, s.number AS season, m.title, m.type, m.posterUrl,
          EXISTS (SELECT 1 FROM events v WHERE v.episodeId = e.id) AS watched
        FROM episodes e JOIN seasons s ON s.id = e.seasonId JOIN media m ON m.id = e.mediaId LEFT JOIN progress p ON p.mediaId = m.id
        WHERE e.airDate BETWEEN ? AND ? AND s.number > 0 AND COALESCE(p.status, '') NOT IN ('DROPPED')
        ORDER BY e.airDate, m.title, e.number`, addDays(today, -back), addDays(today, ahead));
    },
  };

  function favorites() {
    const row = db.get("SELECT id FROM lists WHERE smartFilter = 'FAVORITES'");
    return row?.id ?? db.insert('lists', { name: 'Favorites', createdAt: Date.now(), isBuiltin: 1, smartFilter: 'FAVORITES' });
  }
  return api;
}

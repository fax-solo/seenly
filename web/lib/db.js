import { DatabaseSync } from 'node:sqlite';
import { mkdirSync } from 'node:fs';
import { dirname } from 'node:path';

/**
 * The library tables mirror the Android app's Room schema and backup file, so a
 * phone backup can be imported and a web export can be merged on the phone.
 * playback / watch_time / aliases only exist here: they hold what the browser
 * extension reports.
 */
const SCHEMA = `
CREATE TABLE IF NOT EXISTS media (
  id INTEGER PRIMARY KEY, type TEXT NOT NULL, title TEXT NOT NULL, originalTitle TEXT,
  alternateTitles TEXT NOT NULL DEFAULT '[]', synopsis TEXT, posterUrl TEXT, backdropUrl TEXT,
  releaseDate TEXT, endDate TEXT, runtimeMinutes INTEGER, totalSeasons INTEGER, totalEpisodes INTEGER,
  studio TEXT, tags TEXT NOT NULL DEFAULT '[]', directorNames TEXT NOT NULL DEFAULT '[]',
  castNames TEXT NOT NULL DEFAULT '[]', providerScore REAL, imdbId TEXT, imdbRating REAL,
  rottenTomatoesRating INTEGER, malRating REAL, ratingsUpdatedAt INTEGER, metadataSource TEXT,
  metadataUpdatedAt INTEGER, locallyEdited INTEGER NOT NULL DEFAULT 0, addedAt INTEGER NOT NULL DEFAULT 0,
  lastModifiedAt INTEGER NOT NULL DEFAULT 0, personalRating REAL, review TEXT,
  reviewIsSpoiler INTEGER NOT NULL DEFAULT 0, reviewCreatedAt INTEGER, reviewUpdatedAt INTEGER,
  personalNotes TEXT
);
CREATE TABLE IF NOT EXISTS genres (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE);
CREATE TABLE IF NOT EXISTS media_genres (
  mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  genreId INTEGER NOT NULL REFERENCES genres(id) ON DELETE CASCADE, PRIMARY KEY (mediaId, genreId));
CREATE TABLE IF NOT EXISTS provider_ids (
  id INTEGER PRIMARY KEY, mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  provider TEXT NOT NULL, externalId TEXT NOT NULL, linkedAt INTEGER NOT NULL DEFAULT 0,
  UNIQUE (provider, externalId));
CREATE TABLE IF NOT EXISTS seasons (
  id INTEGER PRIMARY KEY, mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  number INTEGER, title TEXT, synopsis TEXT, episodeCount INTEGER, airDate TEXT, endDate TEXT,
  posterUrl TEXT, metadataSource TEXT, sortOrder INTEGER NOT NULL DEFAULT 0, UNIQUE (mediaId, number));
CREATE TABLE IF NOT EXISTS episodes (
  id INTEGER PRIMARY KEY, mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  seasonId INTEGER NOT NULL REFERENCES seasons(id) ON DELETE CASCADE,
  number INTEGER, absoluteNumber INTEGER, title TEXT, synopsis TEXT, runtimeMinutes INTEGER,
  airDate TEXT, stillUrl TEXT, metadataSource TEXT, UNIQUE (seasonId, number));
CREATE INDEX IF NOT EXISTS idx_episodes_media ON episodes(mediaId);
CREATE TABLE IF NOT EXISTS progress (
  mediaId INTEGER PRIMARY KEY REFERENCES media(id) ON DELETE CASCADE, status TEXT NOT NULL,
  startDate TEXT, completionDate TEXT, pausedAt INTEGER, notes TEXT, updatedAt INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS events (
  id INTEGER PRIMARY KEY, mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  episodeId INTEGER REFERENCES episodes(id) ON DELETE CASCADE, eventType TEXT NOT NULL,
  startedAt INTEGER NOT NULL, completedAt INTEGER, localDate TEXT NOT NULL, notes TEXT,
  source TEXT NOT NULL DEFAULT 'manual');
CREATE INDEX IF NOT EXISTS idx_events_media ON events(mediaId, episodeId);
CREATE TABLE IF NOT EXISTS lists (
  id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE, description TEXT,
  createdAt INTEGER NOT NULL DEFAULT 0, sortOrder INTEGER NOT NULL DEFAULT 0,
  isBuiltin INTEGER NOT NULL DEFAULT 0, smartFilter TEXT, coverUrl TEXT);
CREATE TABLE IF NOT EXISTS list_items (
  listId INTEGER NOT NULL REFERENCES lists(id) ON DELETE CASCADE,
  mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  position INTEGER NOT NULL DEFAULT 0, addedAt INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (listId, mediaId));
CREATE TABLE IF NOT EXISTS goals (
  id INTEGER PRIMARY KEY, type TEXT NOT NULL, metric TEXT NOT NULL, target INTEGER NOT NULL,
  active INTEGER NOT NULL DEFAULT 1, createdAt INTEGER NOT NULL DEFAULT 0);

-- One row per distinct thing played in the browser.
CREATE TABLE IF NOT EXISTS playback (
  id INTEGER PRIMARY KEY, key TEXT NOT NULL UNIQUE, host TEXT NOT NULL, rawTitle TEXT NOT NULL,
  title TEXT NOT NULL, season INTEGER, episode INTEGER, duration REAL, position REAL NOT NULL DEFAULT 0,
  ranges TEXT NOT NULL DEFAULT '[]', coverage REAL NOT NULL DEFAULT 0, instance TEXT,
  mediaId INTEGER REFERENCES media(id) ON DELETE SET NULL,
  episodeId INTEGER REFERENCES episodes(id) ON DELETE SET NULL,
  state TEXT NOT NULL, suggestions TEXT NOT NULL DEFAULT '[]',
  firstAt INTEGER NOT NULL, lastAt INTEGER NOT NULL, completedAt INTEGER, eventId INTEGER, playing INTEGER NOT NULL DEFAULT 0);
CREATE INDEX IF NOT EXISTS idx_playback_last ON playback(lastAt);
CREATE TABLE IF NOT EXISTS watch_time (
  playbackId INTEGER NOT NULL REFERENCES playback(id) ON DELETE CASCADE,
  day TEXT NOT NULL, hour INTEGER NOT NULL, seconds REAL NOT NULL, PRIMARY KEY (playbackId, day, hour));
CREATE INDEX IF NOT EXISTS idx_watch_time_day ON watch_time(day);
CREATE TABLE IF NOT EXISTS beats (id TEXT PRIMARY KEY, at INTEGER NOT NULL);
-- What the user (or an exact match) decided a page title means.
CREATE TABLE IF NOT EXISTS aliases (
  name TEXT PRIMARY KEY, mediaId INTEGER REFERENCES media(id) ON DELETE CASCADE, seasonNumber INTEGER,
  ignored INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS season_names (
  name TEXT NOT NULL, mediaId INTEGER NOT NULL REFERENCES media(id) ON DELETE CASCADE,
  seasonNumber INTEGER NOT NULL, PRIMARY KEY (mediaId, name));
CREATE TABLE IF NOT EXISTS dismissed (provider TEXT NOT NULL, externalId TEXT NOT NULL, PRIMARY KEY (provider, externalId));
CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS cache (key TEXT PRIMARY KEY, value TEXT NOT NULL, expires INTEGER NOT NULL);
-- What the phone still has to hear about. seq only grows, so it works as the phone's cursor.
CREATE TABLE IF NOT EXISTS outbox (seq INTEGER PRIMARY KEY AUTOINCREMENT, eventId INTEGER NOT NULL UNIQUE);
CREATE TRIGGER IF NOT EXISTS outbox_add AFTER INSERT ON events WHEN NEW.source <> 'phone'
  BEGIN INSERT OR IGNORE INTO outbox (eventId) VALUES (NEW.id); END;
CREATE TRIGGER IF NOT EXISTS outbox_drop AFTER DELETE ON events BEGIN DELETE FROM outbox WHERE eventId = OLD.id; END;
INSERT INTO outbox (eventId) SELECT id FROM events WHERE source <> 'phone' AND NOT EXISTS (SELECT 1 FROM outbox) ORDER BY id;
`;

export function openDb(path) {
  if (path !== ':memory:') mkdirSync(dirname(path), { recursive: true });
  const raw = new DatabaseSync(path);
  raw.exec('PRAGMA foreign_keys = ON; PRAGMA journal_mode = WAL; PRAGMA busy_timeout = 3000;');
  raw.exec(SCHEMA);
  const statements = new Map();
  const prep = (sql) => {
    if (!statements.has(sql)) statements.set(sql, raw.prepare(sql));
    return statements.get(sql);
  };
  let depth = 0;
  const db = {
    all: (sql, ...args) => prep(sql).all(...args).map((row) => ({ ...row })),
    get: (sql, ...args) => { const row = prep(sql).get(...args); return row ? { ...row } : null; },
    run: (sql, ...args) => prep(sql).run(...args),
    insert(table, row) {
      const keys = Object.keys(row);
      const result = db.run(
        `INSERT INTO ${table} (${keys.join(',')}) VALUES (${keys.map(() => '?').join(',')})`,
        ...keys.map((key) => toSql(row[key])),
      );
      return Number(result.lastInsertRowid);
    },
    update(table, id, row, idColumn = 'id') {
      const keys = Object.keys(row);
      if (keys.length) {
        db.run(`UPDATE ${table} SET ${keys.map((key) => `${key} = ?`).join(',')} WHERE ${idColumn} = ?`,
          ...keys.map((key) => toSql(row[key])), id);
      }
    },
    /** Synchronous transaction; nested calls join the outer one. */
    tx(work) {
      if (depth > 0) return work();
      raw.exec('BEGIN IMMEDIATE');
      depth += 1;
      try {
        const result = work();
        raw.exec('COMMIT');
        return result;
      } catch (error) {
        raw.exec('ROLLBACK');
        throw error;
      } finally {
        depth -= 1;
      }
    },
    setting(key, fallback) {
      const row = db.get('SELECT value FROM settings WHERE key = ?', key);
      return row ? JSON.parse(row.value) : fallback;
    },
    setSetting(key, value) {
      db.run('INSERT INTO settings VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value', key, JSON.stringify(value));
    },
    close: () => raw.close(),
  };
  return db;
}

function toSql(value) {
  if (value === undefined || value === null) return null;
  if (typeof value === 'boolean') return value ? 1 : 0;
  if (typeof value === 'object') return JSON.stringify(value);
  return value;
}

export function localDay(ms = Date.now()) {
  const date = new Date(ms);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

export function addDays(day, count) {
  const [y, m, d] = day.split('-').map(Number);
  return localDay(new Date(y, m - 1, d + count, 12).getTime());
}

import { InputError, STATUSES, TYPES } from './library.js';

/** Reads and writes the Android app's backup file (schemaVersion 2). */
const COLUMNS = {
  media: 'id type title originalTitle alternateTitles synopsis posterUrl backdropUrl releaseDate endDate runtimeMinutes totalSeasons totalEpisodes studio tags directorNames castNames providerScore imdbId imdbRating rottenTomatoesRating malRating ratingsUpdatedAt metadataSource metadataUpdatedAt locallyEdited addedAt lastModifiedAt personalRating review reviewIsSpoiler reviewCreatedAt reviewUpdatedAt personalNotes',
  genres: 'id name', mediaGenres: 'mediaId genreId', providerIds: 'id mediaId provider externalId linkedAt',
  seasons: 'id mediaId number title synopsis episodeCount airDate endDate posterUrl metadataSource sortOrder',
  episodes: 'id mediaId seasonId number absoluteNumber title synopsis runtimeMinutes airDate stillUrl metadataSource',
  progress: 'mediaId status startDate completionDate pausedAt notes updatedAt',
  events: 'id mediaId episodeId eventType startedAt completedAt localDate notes',
  lists: 'id name description createdAt sortOrder isBuiltin smartFilter coverUrl', listItems: 'listId mediaId position addedAt',
  goals: 'id type metric target active createdAt',
};
const TABLES = { mediaGenres: 'media_genres', providerIds: 'provider_ids', listItems: 'list_items' };
const JSON_FIELDS = new Set(['alternateTitles', 'tags', 'directorNames', 'castNames']);
const BOOLEANS = new Set(['locallyEdited', 'reviewIsSpoiler', 'isBuiltin', 'active']);
const names = (section) => COLUMNS[section].split(' ');

/** The whole library, or with [only] just those titles and viewings (for phone sync). */
export function exportBackup(db, only = null) {
  const file = { schemaVersion: 2, appVersion: 'web-0.1.0', exportedAt: Date.now() };
  for (const section of Object.keys(COLUMNS)) {
    file[section] = db.all(`SELECT ${names(section).join(',')} FROM ${TABLES[section] ?? section}`).map((row) => {
      const out = {};
      for (const [key, value] of Object.entries(row)) {
        if (value === null) continue; // the phone app leaves nulls out as well
        out[key] = JSON_FIELDS.has(key) ? JSON.parse(value) : BOOLEANS.has(key) ? Boolean(value) : value;
      }
      return out;
    });
  }
  if (only) {
    file.media = file.media.filter((row) => only.media.has(row.id));
    file.events = file.events.filter((row) => only.events.has(row.id));
    for (const section of ['mediaGenres', 'providerIds', 'seasons', 'episodes']) file[section] = file[section].filter((row) => only.media.has(row.mediaId));
    const used = new Set(file.mediaGenres.map((row) => row.genreId));
    file.genres = file.genres.filter((row) => used.has(row.id));
    for (const section of ['progress', 'lists', 'listItems', 'goals']) file[section] = [];
  }
  return file;
}

const DAY = /^\d{4}-\d{2}-\d{2}$/;

/** Same checks as BackupValidator.kt; returns a reason or null. */
export function validateBackup(file) {
  if (!file || typeof file !== 'object' || !Array.isArray(file.media)) return 'This is not a Seenly backup file';
  if (![1, 2].includes(file.schemaVersion)) return 'This backup was made by a newer version of Seenly';
  const get = (key) => file[key] ?? [];
  for (const section of Object.keys(COLUMNS)) if (!Array.isArray(get(section)) || get(section).some((row) => !row || typeof row !== 'object')) return `Damaged section: ${section}`;
  const unique = (rows, key) => new Set(rows.map(key)).size === rows.length;
  const ids = (section) => new Map(get(section).map((row) => [row.id, row]));
  const media = ids('media');
  const genres = ids('genres');
  const seasons = ids('seasons');
  const episodes = ids('episodes');
  const lists = ids('lists');
  const day = (value) => value == null || DAY.test(value);
  const rating = (value) => value == null || (value >= 0 && value <= 10 && Number.isInteger(value * 2));
  const checks = [
    [media.size === file.media.length && file.media.every((m) => Number.isInteger(m.id) && m.id > 0 && String(m.title ?? '').trim() && TYPES[m.type] && rating(m.personalRating) && day(m.releaseDate)
      && [null, undefined, 'ANILIST', 'CINEMETA', 'TVMAZE', 'JIKAN', 'MANUAL'].includes(m.metadataSource)), 'titles'],
    [genres.size === get('genres').length && get('genres').every((g) => String(g.name ?? '').trim()), 'genres'],
    [get('mediaGenres').every((r) => media.has(r.mediaId) && genres.has(r.genreId)) && unique(get('mediaGenres'), (r) => `${r.mediaId}|${r.genreId}`), 'genre links'],
    [get('providerIds').every((r) => media.has(r.mediaId) && r.externalId && ['ANILIST', 'CINEMETA', 'TVMAZE', 'JIKAN', 'TMDB'].includes(r.provider)) && unique(get('providerIds'), (r) => `${r.provider}|${r.externalId}`), 'provider links'],
    [seasons.size === get('seasons').length && get('seasons').every((s) => media.has(s.mediaId) && day(s.airDate)) && unique(get('seasons').filter((s) => s.number != null), (s) => `${s.mediaId}|${s.number}`), 'seasons'],
    [episodes.size === get('episodes').length && get('episodes').every((e) => seasons.get(e.seasonId)?.mediaId === e.mediaId && day(e.airDate)) && unique(get('episodes').filter((e) => e.number != null), (e) => `${e.seasonId}|${e.number}`), 'episodes'],
    [get('progress').every((p) => media.has(p.mediaId) && STATUSES.includes(p.status) && day(p.startDate) && day(p.completionDate)) && unique(get('progress'), (p) => p.mediaId), 'progress'],
    [get('events').every((e) => media.has(e.mediaId) && ['FIRST_WATCH', 'REWATCH'].includes(e.eventType) && DAY.test(e.localDate) && Number.isFinite(e.startedAt) && (e.episodeId == null || episodes.get(e.episodeId)?.mediaId === e.mediaId)), 'watch history'],
    [lists.size === get('lists').length && get('lists').every((l) => l.id > 0 && String(l.name ?? '').trim() && [null, undefined, 'FAVORITES', 'PLAN_TO_WATCH'].includes(l.smartFilter)), 'lists'],
    [get('listItems').every((i) => lists.has(i.listId) && media.has(i.mediaId)) && unique(get('listItems'), (i) => `${i.listId}|${i.mediaId}`), 'list items'],
    [get('goals').every((g) => g.target >= 1 && ['WEEKLY', 'MONTHLY', 'YEARLY'].includes(g.type) && ['EPISODES', 'MOVIES', 'TITLES', 'MINUTES'].includes(g.metric)), 'goals'],
  ];
  const bad = checks.find(([ok]) => !ok);
  return bad ? `The backup has invalid ${bad[1]}; nothing was imported` : null;
}

/** Merge only: adds what is missing, never deletes. Running it twice adds nothing. */
export function importBackup(db, file) {
  const problem = validateBackup(file);
  if (problem) throw new InputError(problem);
  const get = (key) => file[key] ?? [];
  const row = (section, source, overrides) => {
    const out = {};
    for (const key of names(section)) if (key !== 'id' && source[key] != null) out[key] = source[key];
    return { ...out, ...overrides };
  };
  return db.tx(() => {
    const added = { titles: 0, episodes: 0, events: 0 };
    const mediaIds = new Map();
    const linksOf = Map.groupBy(get('providerIds'), (link) => link.mediaId);
    for (const media of file.media) {
      const linked = (linksOf.get(media.id) ?? []).map((link) => db.get('SELECT mediaId FROM provider_ids WHERE provider = ? AND externalId = ?', link.provider, link.externalId)).find(Boolean);
      const twin = linked ?? db.all('SELECT id AS mediaId, releaseDate FROM media WHERE title = ? COLLATE NOCASE AND type = ?', media.title, media.type)
        .find((local) => !local.releaseDate || !media.releaseDate || local.releaseDate === media.releaseDate);
      if (twin) {
        mediaIds.set(media.id, twin.mediaId);
        // Fill in a rating or review the web copy does not have yet.
        const local = db.get('SELECT personalRating, review FROM media WHERE id = ?', twin.mediaId);
        if (local.personalRating === null && media.personalRating != null) db.update('media', twin.mediaId, { personalRating: media.personalRating });
        if (local.review === null && media.review) db.update('media', twin.mediaId, { review: media.review });
      } else { mediaIds.set(media.id, db.insert('media', row('media', media))); added.titles += 1; }
    }
    const genreNames = new Map(get('genres').map((genre) => [genre.id, genre.name.trim()]));
    for (const link of get('mediaGenres')) {
      const name = genreNames.get(link.genreId);
      db.run('INSERT OR IGNORE INTO genres (name) VALUES (?)', name);
      db.run('INSERT OR IGNORE INTO media_genres SELECT ?, id FROM genres WHERE name = ?', mediaIds.get(link.mediaId), name);
    }
    for (const link of get('providerIds')) db.run('INSERT OR IGNORE INTO provider_ids (mediaId, provider, externalId, linkedAt) VALUES (?, ?, ?, ?)', mediaIds.get(link.mediaId), link.provider, link.externalId, link.linkedAt ?? 0);
    const seasonIds = new Map();
    for (const season of get('seasons')) {
      const mediaId = mediaIds.get(season.mediaId);
      const local = season.number != null ? db.get('SELECT id FROM seasons WHERE mediaId = ? AND number = ?', mediaId, season.number) : db.get('SELECT id FROM seasons WHERE mediaId = ? AND number IS NULL', mediaId);
      seasonIds.set(season.id, local?.id ?? db.insert('seasons', row('seasons', season, { mediaId })));
    }
    const episodeIds = new Map();
    for (const episode of get('episodes')) {
      const seasonId = seasonIds.get(episode.seasonId);
      const local = episode.number != null ? db.get('SELECT id FROM episodes WHERE seasonId = ? AND number = ?', seasonId, episode.number) : null;
      if (!local) added.episodes += 1;
      episodeIds.set(episode.id, local?.id ?? db.insert('episodes', row('episodes', episode, { seasonId, mediaId: mediaIds.get(episode.mediaId) })));
    }
    for (const event of get('events')) {
      const mediaId = mediaIds.get(event.mediaId);
      const episodeId = event.episodeId == null ? null : episodeIds.get(event.episodeId);
      const same = db.get('SELECT 1 FROM events WHERE mediaId = ? AND episodeId IS ? AND eventType = ? AND (startedAt = ? OR eventType = \'FIRST_WATCH\')', mediaId, episodeId, event.eventType, event.startedAt);
      if (same) continue;
      db.insert('events', row('events', event, { mediaId, episodeId, source: 'phone' }));
      added.events += 1;
    }
    const order = ['PLAN_TO_WATCH', 'DROPPED', 'ON_HOLD', 'WATCHING', 'COMPLETED'];
    for (const progress of get('progress')) {
      const mediaId = mediaIds.get(progress.mediaId);
      const local = db.get('SELECT * FROM progress WHERE mediaId = ?', mediaId);
      if (!local) db.insert('progress', row('progress', progress, { mediaId }));
      else if (order.indexOf(progress.status) > order.indexOf(local.status)) db.update('progress', mediaId, { status: progress.status, startDate: progress.startDate, completionDate: progress.completionDate }, 'mediaId');
    }
    const listIds = new Map();
    for (const list of get('lists')) {
      const local = (list.smartFilter && db.get('SELECT id FROM lists WHERE smartFilter = ?', list.smartFilter)) ?? db.get('SELECT id FROM lists WHERE name = ?', list.name.trim());
      listIds.set(list.id, local?.id ?? db.insert('lists', row('lists', list, { name: list.name.trim() })));
    }
    for (const item of get('listItems')) db.run('INSERT OR IGNORE INTO list_items VALUES (?, ?, ?, ?)', listIds.get(item.listId), mediaIds.get(item.mediaId), item.position ?? 0, item.addedAt ?? 0);
    for (const goal of get('goals')) if (!db.get('SELECT 1 FROM goals WHERE type = ? AND metric = ?', goal.type, goal.metric)) db.insert('goals', row('goals', goal));
    return added;
  });
}

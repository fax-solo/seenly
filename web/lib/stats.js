import { addDays, localDay } from './db.js';
import { TYPES } from './library.js';

/** Port of the phone app's StreakCalculator. */
export function streaks(days, today) {
  const sorted = [...new Set(days)].filter((day) => day <= today).sort();
  if (!sorted.length) return { current: 0, longest: 0 };
  let longest = 1;
  let run = 1;
  for (let i = 1; i < sorted.length; i += 1) {
    run = sorted[i] === addDays(sorted[i - 1], 1) ? run + 1 : 1;
    longest = Math.max(longest, run);
  }
  const set = new Set(sorted);
  let cursor = set.has(today) ? today : addDays(today, -1);
  let current = 0;
  while (set.has(cursor)) { current += 1; cursor = addDays(cursor, -1); }
  return { current, longest };
}

export const CATEGORIES = ['ANIME', 'SERIES', 'MOVIES', 'CARTOONS', 'OTHER'];

export function statistics(db, library, rangeDays = 30) {
  const today = localDay();
  const from = addDays(today, -(rangeDays - 1));

  // From the watch history: known runtimes only, unknown ones are counted apart.
  const viewings = db.all(`SELECT v.mediaId, v.episodeId, v.localDate, v.source, m.type, COALESCE(e.runtimeMinutes, m.runtimeMinutes) AS minutes
    FROM events v JOIN media m ON m.id = v.mediaId LEFT JOIN episodes e ON e.id = v.episodeId
    WHERE v.completedAt IS NOT NULL AND v.localDate <= ?`, today);
  const items = library.list();
  const completed = items.filter((item) => item.status === 'COMPLETED');
  const activity = {};
  const months = new Map();
  for (const view of viewings) {
    activity[view.localDate] = (activity[view.localDate] ?? 0) + 1;
    const month = months.get(view.localDate.slice(0, 7)) ?? { episodes: 0, movies: 0, minutes: 0 };
    month[view.episodeId ? 'episodes' : 'movies'] += 1;
    month.minutes += view.minutes ?? 0;
    months.set(view.localDate.slice(0, 7), month);
  }
  const monthly = Array.from({ length: 12 }, (_, i) => {
    const date = new Date();
    const key = localDay(new Date(date.getFullYear(), date.getMonth() - 11 + i, 1, 12).getTime()).slice(0, 7);
    return { month: key, ...(months.get(key) ?? { episodes: 0, movies: 0, minutes: 0 }) };
  });
  const genres = new Map();
  const seen = new Set(viewings.map((view) => view.mediaId));
  for (const item of items) if (seen.has(item.id)) for (const genre of item.genres) genres.set(genre, (genres.get(genre) ?? 0) + 1);
  const rated = items.filter((item) => item.personalRating !== null);

  // From the extension: seconds a video was really playing.
  const time = db.all(`SELECT t.day, t.hour, t.seconds, p.host, p.mediaId, p.title, m.title AS mediaTitle, m.type
    FROM watch_time t JOIN playback p ON p.id = t.playbackId LEFT JOIN media m ON m.id = p.mediaId`);
  const daily = new Map();
  for (let i = 0; i < rangeDays; i += 1) daily.set(addDays(from, i), Object.fromEntries(CATEGORIES.map((name) => [name, 0])));
  const hours = Array(24).fill(0);
  const sites = new Map();
  const titles = new Map();
  let allSeconds = 0;
  let rangeSeconds = 0;
  let previousSeconds = 0;
  const previousFrom = addDays(from, -rangeDays);
  for (const row of time) {
    allSeconds += row.seconds;
    if (row.day >= previousFrom && row.day < from) previousSeconds += row.seconds;
    if (row.day < from || row.day > today) continue;
    rangeSeconds += row.seconds;
    daily.get(row.day)[row.type ? TYPES[row.type] : 'OTHER'] += row.seconds;
    hours[row.hour] += row.seconds;
    sites.set(row.host, (sites.get(row.host) ?? 0) + row.seconds);
    const key = row.mediaId ? `m${row.mediaId}` : `${row.host}|${row.title}`;
    const entry = titles.get(key) ?? { name: row.mediaTitle ?? row.title, mediaId: row.mediaId, seconds: 0 };
    entry.seconds += row.seconds;
    titles.set(key, entry);
  }
  const { current, longest } = streaks(Object.keys(activity), today);
  const top = (map, size) => [...map].map(([name, value]) => ({ name, value })).sort((a, b) => b.value - a.value || a.name.localeCompare(b.name)).slice(0, size);
  return {
    range: rangeDays, from, today,
    totals: {
      minutes: viewings.reduce((sum, view) => sum + (view.minutes ?? 0), 0), unknownRuntime: viewings.filter((view) => !view.minutes).length,
      episodes: new Set(viewings.filter((view) => view.episodeId).map((view) => view.episodeId)).size,
      movies: new Set(viewings.filter((view) => !view.episodeId).map((view) => view.mediaId)).size,
      viewings: viewings.length, automatic: viewings.filter((view) => view.source.startsWith('auto:')).length,
      titles: items.length, completed: completed.length, currentStreak: current, longestStreak: longest,
      averageRating: rated.length ? rated.reduce((sum, item) => sum + item.personalRating, 0) / rated.length : null,
    },
    screen: {
      seconds: rangeSeconds, previousSeconds, allSeconds, daily: [...daily].map(([day, values]) => ({ day, ...values })), hours,
      sites: top(sites, 8), titles: [...titles.values()].sort((a, b) => b.seconds - a.seconds).slice(0, 8),
    },
    activity, monthly, genres: top(genres, 8),
  };
}

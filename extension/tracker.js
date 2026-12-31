/**
 * Decides what counts as a watched episode or film. Pure functions: no browser, no network.
 *
 * state = {
 *   videos:  { [key]: what was played of a video so far },
 *   seen:    [{ id, key, title, season, episode, film, host, minutes, at }], newest last
 *   ignored: names the user does not want to see again
 * }
 */
import { interpret, normalize } from './parse.js';

/** Sites where almost nothing is a series or film. */
const SOCIAL = /(?:^|\.)(?:youtube\.com|youtube-nocookie\.com|twitch\.tv|kick\.com|tiktok\.com|instagram\.com|facebook\.com|x\.com|twitter\.com|reddit\.com|vimeo\.com|dailymotion\.com|udemy\.com|coursera\.org|linkedin\.com)$/;
const MINUTE = 60;
const DAY = 24 * 3_600_000;
const BUCKET = 5; // seconds, as content.js counts them
const SEEN_AT = 0.8;
const SHORTEST_EPISODE = 4 * MINUTE; // Anything shorter is an advert, a trailer or a clip.
const SHORTEST_FILM = 40 * MINUTE;
const UNNAMED_FILM = 50 * MINUTE; // Without the site saying "film", only this length suggests one.
const REWATCH_AFTER = 6 * 3_600_000;
const KEEP_UNFINISHED = 60 * DAY;
const KEEP_SEEN = 5000;

export const emptyState = () => ({ videos: {}, seen: [], ignored: [] });

/** Union of [start, end) ranges. */
export function mergeRanges(a, b) {
  const sorted = [...a, ...b].filter((r) => Array.isArray(r) && r.length === 2 && r.every(Number.isInteger) && r[0] >= 0 && r[1] > r[0])
    .sort((x, y) => x[0] - y[0]);
  const out = [];
  for (const [start, end] of sorted) {
    const last = out.at(-1);
    if (last && start <= last[1]) last[1] = Math.max(last[1], end);
    else out.push([start, end]);
  }
  return out;
}

export function coverageOf({ ranges, duration }) {
  return Math.min(1, (ranges.reduce((sum, [start, end]) => sum + end - start, 0) * BUCKET) / duration);
}

/** What the page shows, or null when it is not an episode or a film. */
export function recognise({ host, path, candidates, duration }) {
  if (!host || SOCIAL.test(host) || !(duration > 0)) return null;
  const { title, season, episode, kind } = interpret({ host, path, candidates });
  const name = normalize(title);
  if (!name) return null;
  if (duration < (episode !== null ? SHORTEST_EPISODE : kind === 'movie' ? SHORTEST_FILM : UNNAMED_FILM)) return null;
  return { key: `${name}|${season ?? ''}|${episode ?? ''}`, name, title: title.slice(0, 200), season, episode, film: episode === null };
}

/**
 * Adds one report from a page. A report holds every part played since its video was opened
 * (`instance`), so losing one loses nothing. Returns the new state, the video, and the entry
 * when this report finished it.
 */
export function record(state, beat, newId = () => crypto.randomUUID()) {
  const found = recognise(beat);
  if (!found || state.ignored.some((item) => item.name === found.name)) return { state, video: null, finished: null };
  const { name, ...about } = found;
  const videos = { ...state.videos };
  let known = videos[found.key];
  if (known) {
    // An advert in the same player, or the same page's trailer: the longer one is the real thing.
    if (beat.duration < known.duration * 0.6) return { state, video: known, finished: null };
    if (beat.duration > known.duration * 1.7 && !known.finishedAt) known = null;
  }
  const later = known && known.instance !== beat.instance && beat.at - known.lastAt > REWATCH_AFTER;
  if (known?.finishedAt && later) known = null; // Watched again.
  const video = {
    ...about,
    host: beat.host,
    duration: beat.duration,
    ranges: mergeRanges(known?.ranges ?? [], beat.ranges),
    // Left running after the end, the same stay never counts as a second viewing.
    instance: known?.finishedAt ? known.instance : beat.instance,
    lastAt: Math.max(beat.at, known?.lastAt ?? 0),
    playing: Boolean(beat.playing),
    finishedAt: known?.finishedAt ?? null,
  };
  // The page named its video late: the first guess is not a video of its own.
  for (const [key, other] of Object.entries(videos)) {
    if (key !== found.key && !other.finishedAt && other.instance === beat.instance) delete videos[key];
  }
  let finished = null;
  if (!video.finishedAt && coverageOf(video) >= SEEN_AT) {
    video.finishedAt = beat.at;
    finished = { id: newId(), ...about, host: beat.host, minutes: Math.round(beat.duration / MINUTE), at: beat.at };
  }
  videos[found.key] = video;
  const seen = finished ? [...state.seen, finished].slice(-KEEP_SEEN) : state.seen;
  return { state: { ...state, videos: tidy(videos, beat.at), seen }, video, finished };
}

function tidy(videos, now) {
  return Object.fromEntries(Object.entries(videos).filter(([, video]) => now - video.lastAt < KEEP_UNFINISHED));
}

/** The user says it is seen, however much was really played. */
export function finish(state, key, at, newId = () => crypto.randomUUID()) {
  const video = state.videos[key];
  if (!video || video.finishedAt) return state;
  const { title, season, episode, film, host, duration } = video;
  const entry = { id: newId(), key, title, season, episode, film, host, minutes: Math.round(duration / MINUTE), at };
  return { ...state, videos: { ...state.videos, [key]: { ...video, finishedAt: at } }, seen: [...state.seen, entry].slice(-KEEP_SEEN) };
}

/** Takes a wrong entry back. The video does not count again until it is played anew. */
export const removeSeen = (state, id) => ({ ...state, seen: state.seen.filter((item) => item.id !== id) });

/** "Not a series or film": forgets everything under that name, now and later. */
export function ignore(state, title) {
  const name = normalize(title);
  const other = (item) => normalize(item.title) !== name;
  return {
    videos: Object.fromEntries(Object.entries(state.videos).filter(([, video]) => other(video))),
    seen: state.seen.filter(other),
    ignored: [...state.ignored.filter((item) => item.name !== name), { name, title }],
  };
}
export const stopIgnoring = (state, name) => ({ ...state, ignored: state.ignored.filter((item) => item.name !== name) });

/** The video of the last half hour, or null. A closed tab stops reporting without saying so. */
export function current(state, now) {
  const last = Object.values(state.videos).reduce((a, b) => (a && a.lastAt >= b.lastAt ? a : b), null);
  if (!last || now - last.lastAt > 30 * MINUTE * 1000) return null;
  return { ...last, playing: last.playing && now - last.lastAt < 50_000, share: coverageOf(last) };
}

export const label = ({ title, season, episode }) =>
  [title, [season !== null && `S${season}`, episode !== null && `E${episode}`].filter(Boolean).join(' ')].filter(Boolean).join(' · ');

const TAPES = [['#ff7468', '#ffc9c4'], ['#ff9a3c', '#ffdbb8'], ['#ffc931', '#ffedb5'], ['#c4e04a', '#e9f4b8'], ['#4fcb8a', '#bfefd5'],
  ['#7adbd0', '#ccf3ee'], ['#6fb7ff', '#cbe5ff'], ['#b9a2ff', '#e2d9ff'], ['#ff8fb8', '#ffd3e3']];
/** The colour the phone gives a title without artwork: the same name has the same colour in both. */
export function colors(title) {
  const name = title.trim().toLowerCase();
  let hash = 0;
  for (let at = 0; at < name.length; at++) hash = (Math.imul(hash, 31) + name.charCodeAt(at)) | 0;
  const [strong, pale] = TAPES[((hash % TAPES.length) + TAPES.length) % TAPES.length];
  return { strong, pale };
}

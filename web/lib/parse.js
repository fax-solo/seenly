/**
 * Turns whatever a video page says about itself into { title, season, episode }.
 * Pure functions: no network, no database.
 */

const ARABIC_ORDINALS = ['الأول', 'الثاني', 'الثالث', 'الرابع', 'الخامس', 'السادس', 'السابع', 'الثامن', 'التاسع', 'العاشر'];
const SEP = '[\\s,:|·•.\\-–—]*';
const NUM = '(\\d{1,4})(?![\\d]|\\.\\d)';

const BOTH = [
  new RegExp(`\\bS(\\d{1,2})${SEP}E(?:p(?:isode)?\\.?)?\\s*${NUM}`, 'iu'),
  new RegExp(`\\bSeason\\s*(\\d{1,2})${SEP}(?:Episode|Ep\\.?|E)\\s*${NUM}`, 'iu'),
  new RegExp(`(?<![\\d])(\\d{1,2})x(\\d{2,3})(?!\\d)`, 'iu'),
  new RegExp(`(?:الموسم|موسم)\\s*(\\d{1,2})${SEP}(?:الحلقة|حلقة|الحلقه|حلقه)\\s*${NUM}`, 'u'),
];
const EPISODE = [
  new RegExp(`\\b(?:Episode|Epis[oó]dio|Episodio|[ÉE]pisode|Folge|Ep\\.?)\\s*#?\\s*${NUM}`, 'iu'),
  new RegExp(`(?:الحلقة|حلقة|الحلقه|حلقه)\\s*${NUM}`, 'u'),
  /第\s*(\d{1,4})\s*[話话集]/u,
  new RegExp(`(?<![\\p{L}\\d])E${NUM}`, 'u'),
];
const SEASON = [
  /\bSeason\s*(\d{1,2})\b/iu,
  /\b(\d{1,2})(?:st|nd|rd|th)\s+Season\b/iu,
  /(?:الموسم|موسم)\s*(\d{1,2})/u,
  /(?<![\p{L}\d])S(\d{1,2})(?![\p{L}\d])/u,
];
const NOISE = /\b(?:watch(?:ing)?|online|free|full (?:movie|episode)|in hd|hd|1080p|720p|english|eng|subbed|dubbed|sub(?:title)?s?|dub|streaming|stream|official|anime)\b/giu;
const NOISE_ARABIC = /(?:مشاهدة|مسلسل|انمي|أنمي|فيلم|مترجمة|مترجم|مدبلجة|مدبلج|اون لاين|أون لاين|كاملة|كامل|بجودة عالية)/gu;

export function normalize(text) {
  return String(text ?? '')
    .normalize('NFKD').replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/&/g, ' and ')
    .replace(/['’`]/g, '')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim()
    .replace(/^the /, '');
}

/** 0..1: 1 means the same words, otherwise character-bigram overlap. */
export function similarity(a, b) {
  const x = normalize(a).replace(/ /g, '');
  const y = normalize(b).replace(/ /g, '');
  if (!x || !y) return 0;
  if (x === y) return 1;
  if (x.length < 2 || y.length < 2) return 0;
  const grams = new Map();
  for (let i = 0; i < x.length - 1; i += 1) grams.set(x.slice(i, i + 2), (grams.get(x.slice(i, i + 2)) ?? 0) + 1);
  let hits = 0;
  for (let i = 0; i < y.length - 1; i += 1) {
    const left = grams.get(y.slice(i, i + 2)) ?? 0;
    if (left > 0) { hits += 1; grams.set(y.slice(i, i + 2), left - 1); }
  }
  return Math.min(0.99, (2 * hits) / (x.length + y.length - 2));
}

function prepare(text) {
  let value = String(text ?? '').normalize('NFC')
    .replace(/[٠-٩]/g, (digit) => String(digit.charCodeAt(0) - 0x660))
    .replace(/[\u200e\u200f\u202a-\u202e]/g, '')
    .replace(/^\(\d+\)\s*/, '')
    .replace(/\s+/g, ' ').trim();
  ARABIC_ORDINALS.forEach((word, index) => { value = value.replace(`الموسم ${word}`, `الموسم ${index + 1}`); });
  return value.slice(0, 300);
}

function siteWords(host) {
  const labels = String(host ?? '').replace(/^www\./, '').split('.');
  return labels.length > 1 ? labels.slice(0, -1) : labels;
}

/** Drops "- SiteName" style segments and generic streaming words. */
export function cleanTitle(text, host = '') {
  const site = siteWords(host).map((word) => normalize(word).replace(/ /g, '')).filter((word) => word.length > 2);
  const segments = String(text).split(/\s+[|·•–—-]\s+|\s*\|\s*/u);
  const kept = segments
    .map((segment) => {
      const bare = segment.replace(NOISE, ' ').replace(NOISE_ARABIC, ' ').replace(/\(\s*\)|\[\s*\]/g, ' ').replace(/\s+/g, ' ').trim();
      const words = normalize(bare).split(' ').filter((word) => word && !['on', 'at', 'in', 'and', 'with'].includes(word));
      return { segment, bare, isSite: words.length === 0 || site.includes(words.join('')) || /^(?:on|at) /i.test(bare) };
    })
    .filter((part) => !part.isSite);
  if (!kept.length) return '';
  // Keep the original wording when removing noise would eat a real title ("Free Guy").
  const first = kept[0];
  const stripped = first.segment
    .replace(/^\s*(?:watch(?:ing)?|مشاهدة(?:\s+(?:مسلسل|انمي|أنمي|فيلم))?|انمي|أنمي|مسلسل|فيلم)\s+/iu, '')
    .replace(/[\s(\[]*(?:(?:english|eng)\s+)?(?:subbed|dubbed|sub|dub|online(?:\s+free)?|(?:watch\s+)?full movie|in hd|مترجمة?|مدبلجة?|اون لاين|أون لاين)[\s)\]]*(?:online(?:\s+free)?)?\s*$/iu, '');
  return stripped.replace(/^[\s:|,.\-–—]+|[\s:|,\-–—(\[]+$/gu, '').trim() || first.bare;
}

export function parseText(text, host = '') {
  const value = prepare(text);
  if (!value) return null;
  let season = null;
  let episode = null;
  let match = null;
  for (const pattern of BOTH) {
    match = value.match(pattern);
    if (match) { season = Number(match[1]); episode = Number(match[2]); break; }
  }
  if (!match) {
    for (const pattern of EPISODE) {
      match = value.match(pattern);
      if (match) { episode = Number(match[1]); break; }
    }
  }
  let before = match ? value.slice(0, match.index) : value;
  const after = match ? value.slice(match.index + match[0].length) : '';
  // "Season 3 Part 2" is the name of one AniList entry, so it stays in the title.
  const split = /(?:Season\s*\d+|\d(?:st|nd|rd|th) Season)\s*[:,-]?\s*(?:Part|Cour)\s*\d/iu.test(before);
  if (season === null && !split) {
    for (const pattern of SEASON) {
      const found = before.match(pattern);
      // "Season 2" on its own is a season marker; a title that *is* the marker is not.
      if (found && (found.index > 0 || match)) {
        season = Number(found[1]);
        before = `${before.slice(0, found.index)} ${before.slice(found.index + found[0].length)}`;
        break;
      }
    }
  }
  let title = cleanTitle(before, host);
  if (!title && after) title = cleanTitle(after.replace(/^[\s:|,.\-–—]+/u, ''), host);
  return { title, season, episode };
}

/** /watch/tougen-anki-episode-2 or /show/dark/season-1/episode-3 */
export function parseUrl(path) {
  let decoded;
  try { decoded = decodeURIComponent(String(path ?? '')); } catch { return null; }
  const text = decoded.split('/').filter((part) => part && !/^(?:watch|video|videos|play|episodes?|series|anime|show|tv|movies?|[a-z]{2}(?:-[a-z]{2})?)$/i.test(part))
    .join(' ').replace(/\.(?:html?|php)$/i, '').replace(/[-_+]+/g, ' ');
  const parsed = parseText(text);
  return parsed?.episode != null ? parsed : null;
}

const toInt = (value) => {
  const match = String(value ?? '').match(/\d+/);
  return match ? Number(match[0]) : null;
};

/**
 * candidates: [{ source, title?, series?, season?, episode?, kind? }] ordered from
 * most to least trustworthy by the extension.
 */
export function interpret({ candidates = [], host = '', path = '' }) {
  const list = candidates.filter((item) => item && typeof item === 'object').slice(0, 12);
  const parsed = list.map((item) => ({ item, ...(parseText(item.title, host) ?? { title: '', season: null, episode: null }) }));
  const fromUrl = parseUrl(path);
  const pickNumber = (field) => {
    for (const entry of parsed) {
      const structured = toInt(entry.item[field]);
      if (structured !== null) return structured;
    }
    return parsed.find((entry) => entry[field] !== null)?.[field] ?? fromUrl?.[field] ?? null;
  };
  const episode = pickNumber('episode');
  const season = pickNumber('season');
  const structured = list.find((item) => item.series);
  const kind = list.find((item) => item.kind)?.kind ?? null;
  let title = '';
  let certain = false;
  if (structured) {
    const inner = parseText(structured.series, host);
    title = inner?.title || prepare(structured.series);
    certain = true;
    return { title, season: season ?? inner?.season ?? null, episode, kind: kind ?? 'episode', certain, raw: rawTitle(list, title) };
  }
  if (episode !== null) {
    title = parsed.find((entry) => entry.episode !== null && entry.title)?.title
      || fromUrl?.title || parsed.find((entry) => entry.title)?.title || '';
  } else {
    title = parsed.find((entry) => entry.title)?.title ?? '';
  }
  return { title, season, episode, kind: kind ?? (episode !== null ? 'episode' : null), certain: kind !== null, raw: rawTitle(list, title) };
}

function rawTitle(list, fallback) {
  const page = list.find((item) => item.source === 'document') ?? list[0];
  return prepare(page?.title || page?.series || fallback) || 'Untitled video';
}

/**
 * Metadata from the same credential-free sources as the Android app:
 * AniList for anime, Cinemeta (IMDb mirror) for series and movies.
 */
const ANIME_FORMATS = new Set(['TV', 'TV_SHORT', 'ONA']);
const FIELDS = `id idMal title { romaji english native } synonyms description(asHtml: false) format status
  seasonYear episodes duration genres averageScore isAdult startDate { year month day } endDate { year month day }
  coverImage { extraLarge large } bannerImage studios(isMain: true) { nodes { name } }
  tags { name rank isGeneralSpoiler }`;

export class ProviderError extends Error {}

const https = (url) => (typeof url === 'string' && url.startsWith('https://') ? url : null);
const text = (html) => (html ? html.replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]+>/g, '')
  .replace(/&quot;/g, '"').replace(/&#0?39;/g, "'").replace(/&mdash;/g, '—').replace(/&ndash;/g, '–').replace(/&amp;/g, '&')
  .replace(/\n{3,}/g, '\n\n').trim() || null : null);
const fuzzy = (date) => (date?.year ? `${date.year}-${String(date.month ?? 1).padStart(2, '0')}-${String(date.day ?? 1).padStart(2, '0')}` : null);
const uniq = (values) => [...new Set(values.filter(Boolean))];
const isoDay = (value) => (/^\d{4}-\d{2}-\d{2}/.test(value ?? '') ? value.slice(0, 10) : null);

export function createProviders(db, { fetchImpl = fetch } = {}) {
  let anilistNext = 0;

  async function request(url, options) {
    let response;
    try {
      response = await fetchImpl(url, { ...options, signal: AbortSignal.timeout(15000) });
    } catch (error) {
      throw new ProviderError(`Could not reach ${new URL(url).host}`, { cause: error });
    }
    return response;
  }

  async function cached(key, ttlMs, load) {
    const row = db.get('SELECT value, expires FROM cache WHERE key = ?', key);
    if (row && row.expires > Date.now()) return JSON.parse(row.value);
    try {
      const value = await load();
      db.run('INSERT INTO cache VALUES (?, ?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value, expires = excluded.expires',
        key, JSON.stringify(value ?? null), Date.now() + ttlMs);
      return value;
    } catch (error) {
      if (row) return JSON.parse(row.value); // stale beats nothing
      throw error;
    }
  }

  async function anilist(query, variables, attempt = 0) {
    // AniList allows a limited number of calls a minute; space them out.
    const wait = Math.max(0, anilistNext - Date.now());
    anilistNext = Date.now() + wait + 700;
    if (wait) await new Promise((resolve) => setTimeout(resolve, wait));
    const response = await request('https://graphql.anilist.co', {
      method: 'POST',
      headers: { 'content-type': 'application/json', accept: 'application/json' },
      body: JSON.stringify({ query, variables }),
    });
    if (response.status === 429 && attempt < 2) {
      const seconds = Math.min(60, Number(response.headers.get('retry-after')) || 20);
      anilistNext = Date.now() + seconds * 1000;
      return anilist(query, variables, attempt + 1);
    }
    const body = await response.json().catch(() => null);
    if (!response.ok || !body?.data) throw new ProviderError(`AniList answered ${response.status}`);
    return body.data;
  }

  async function cinemeta(path) {
    const response = await request(`https://v3-cinemeta.strem.io/${path}`);
    if (!response.ok) throw new ProviderError(`Cinemeta answered ${response.status}`);
    return response.json();
  }

  const DAY = 86_400_000;
  const animePage = (key, query, variables) => cached(key, DAY / 4, async () =>
    (await anilist(query, variables)).Page.media.filter((item) => !item.isAdult).map(animeSummary));
  const rows = (type, key, path) => cached(key, DAY / 2, async () =>
    ((await cinemeta(path)).metas ?? []).map((meta) => cinemetaSummary({ type, ...meta })).filter(Boolean));

  const api = {
    searchAnime: (query) => animePage(`al:s:${query.toLowerCase()}`,
      `query($q:String){Page(perPage:20){media(search:$q,type:ANIME,isAdult:false,sort:SEARCH_MATCH){${FIELDS}}}}`, { q: query }),
    trendingAnime: () => animePage('al:trending',
      `query{Page(perPage:24){media(type:ANIME,isAdult:false,sort:TRENDING_DESC){${FIELDS}}}}`, {}),
    searchCinemeta: (type, query) => rows(type, `cm:s:${type}:${query.toLowerCase()}`,
      `catalog/${type}/top/search=${encodeURIComponent(query)}.json`),
    topCinemeta: (type, genre) => rows(type, `cm:t:${type}:${genre ?? ''}`,
      `catalog/${type}/top${genre ? `/genre=${encodeURIComponent(genre)}` : ''}.json`),

    animeRecommendations: (id) => cached(`al:r:${id}`, 3 * DAY, async () =>
      (await anilist(`query($id:Int){Media(id:$id){recommendations(perPage:12,sort:RATING_DESC){nodes{rating mediaRecommendation{${FIELDS}}}}}}`, { id: Number(id) }))
        .Media.recommendations.nodes.map((node) => node.mediaRecommendation).filter((item) => item && !item.isAdult).map(animeSummary)),

    async details(provider, externalId) {
      if (provider === 'ANILIST') return animeDetails(Number(externalId));
      if (provider === 'CINEMETA') return cinemetaDetails(externalId);
      throw new ProviderError(`Unknown provider ${provider}`);
    },
  };

  const animeEntry = (id) => cached(`al:d:${id}`, DAY / 2, async () =>
    (await anilist(`query($id:Int){Media(id:$id,type:ANIME){${FIELDS} nextAiringEpisode{episode} airingSchedule(perPage:100){nodes{episode airingAt}}
      relations{edges{relationType node{id type format isAdult}}}}}`, { id })).Media);

  /** Follows prequel/sequel links so every TV season becomes one title, like the phone app. */
  async function animeDetails(id) {
    const root = await animeEntry(id);
    let chain = [root];
    if (ANIME_FORMATS.has(root.format)) {
      const seen = new Set([id]);
      const queue = [root];
      let fetches = 0;
      const found = new Map([[id, root]]);
      while (queue.length) {
        const current = queue.shift();
        for (const { relationType, node } of current.relations?.edges ?? []) {
          if (!['PREQUEL', 'SEQUEL'].includes(relationType) || node.type !== 'ANIME' || node.isAdult || seen.has(node.id)) continue;
          if (fetches >= 10) continue;
          seen.add(node.id);
          fetches += 1;
          const entry = await animeEntry(node.id).catch(() => null);
          if (!entry) continue;
          queue.push(entry); // OVAs and films are walked through but are not seasons
          if (ANIME_FORMATS.has(entry.format)) found.set(entry.id, entry);
        }
      }
      chain = [...found.values()].sort((a, b) =>
        (fuzzy(a.startDate) ?? '9999').localeCompare(fuzzy(b.startDate) ?? '9999') || a.id - b.id);
    }
    return franchise(root, chain);
  }

  async function cinemetaDetails(externalId) {
    const [type, imdb] = externalId.split('/');
    if (!['movie', 'series'].includes(type) || !/^tt\d+$/.test(imdb ?? '')) throw new ProviderError('Bad title id');
    const meta = await cached(`cm:d:${externalId}`, DAY / 2, async () => (await cinemeta(`meta/${type}/${imdb}.json`)).meta);
    if (!meta?.name) throw new ProviderError('Title not found');
    return mapCinemeta(meta, type);
  }

  return api;
}

export function animeSummary(item) {
  const title = item.title.english || item.title.romaji || item.title.native;
  return {
    provider: 'ANILIST', externalId: String(item.id), type: item.format === 'MOVIE' ? 'ANIME_MOVIE' : 'ANIME_SERIES',
    title, originalTitle: item.title.native ?? item.title.romaji,
    alternateTitles: uniq([item.title.romaji, item.title.native, ...(item.synonyms ?? [])]).filter((name) => name !== title),
    synopsis: text(item.description), posterUrl: https(item.coverImage?.extraLarge) ?? https(item.coverImage?.large),
    backdropUrl: https(item.bannerImage), releaseDate: fuzzy(item.startDate), endDate: fuzzy(item.endDate),
    runtimeMinutes: item.duration || null, totalEpisodes: item.episodes || null, studio: item.studios?.nodes?.[0]?.name ?? null,
    genres: uniq(item.genres ?? []), score: item.averageScore ? item.averageScore / 10 : null,
    tags: (item.tags ?? []).filter((tag) => !tag.isGeneralSpoiler).sort((a, b) => (b.rank ?? 0) - (a.rank ?? 0)).slice(0, 8).map((tag) => tag.name),
  };
}

const allNames = (item) => uniq([item.title.english, item.title.romaji, item.title.native, ...(item.synonyms ?? [])]);

export function franchise(selected, chain) {
  const first = animeSummary(chain[0] ?? selected);
  const base = chain.length > 1 ? {
    ...first,
    alternateTitles: uniq(chain.flatMap(allNames)).filter((name) => name !== first.title),
    endDate: fuzzy(chain.at(-1).endDate) ?? null,
    genres: uniq(chain.flatMap((item) => item.genres ?? [])),
    totalEpisodes: chain.reduce((sum, item) => sum + (item.episodes ?? 0), 0) || null,
  } : animeSummary(selected);
  let absolute = 0;
  const seasons = selected.format === 'MOVIE' ? [] : chain.map((entry, index) => {
    const airing = new Map((entry.airingSchedule?.nodes ?? []).map((node) => [node.episode, localIso(node.airingAt * 1000)]));
    const exactStart = entry.startDate?.month && entry.startDate?.day ? fuzzy(entry.startDate) : null;
    const end = fuzzy(entry.endDate);
    // Currently airing shows may not announce a total yet; use what has a date.
    const count = entry.episodes ?? Math.max(0, entry.nextAiringEpisode?.episode ?? 0, ...airing.keys());
    const episodes = Array.from({ length: count }, (_, i) => {
      absolute += 1;
      const projected = exactStart ? localIso(new Date(`${exactStart}T12:00:00`).getTime() + i * 7 * 86_400_000) : null;
      return {
        number: i + 1, absoluteNumber: absolute, title: null, runtimeMinutes: entry.duration || null,
        airDate: airing.get(i + 1) ?? (projected && (!end || projected <= end) ? projected : null),
      };
    });
    return {
      number: index + 1, title: entry.title.english || entry.title.romaji, episodeCount: entry.episodes ?? null,
      airDate: fuzzy(entry.startDate), endDate: end, posterUrl: https(entry.coverImage?.large), names: allNames(entry), episodes,
    };
  });
  return {
    media: { ...base, externalId: String(selected.id), totalSeasons: seasons.length > 1 ? seasons.length : null },
    seasons,
    links: chain.map((entry) => ({ provider: 'ANILIST', externalId: String(entry.id) })),
    selectedSeason: seasons.length ? chain.findIndex((entry) => entry.id === selected.id) + 1 : null,
  };
}

function localIso(ms) {
  const d = new Date(ms);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function cinemetaType(type, genres) {
  const animated = genres.some((genre) => /^animation$/i.test(genre));
  const documentary = genres.some((genre) => /^documentary$/i.test(genre));
  if (type === 'series') return documentary ? 'DOCUMENTARY_SERIES' : animated ? 'CARTOON_SERIES' : 'TV_SERIES';
  return documentary ? 'DOCUMENTARY_MOVIE' : animated ? 'CARTOON_MOVIE' : 'MOVIE';
}

export function cinemetaSummary(meta) {
  const imdb = meta.imdb_id ?? meta.id;
  if (!meta.name || !/^tt\d+$/.test(imdb ?? '')) return null;
  const genres = uniq([...(meta.genres ?? []), ...(meta.genre ?? [])]);
  const year = String(meta.releaseInfo ?? meta.year ?? '').match(/\d{4}/)?.[0];
  const rating = Number(meta.imdbRating) || null;
  return {
    provider: 'CINEMETA', externalId: `${meta.type}/${imdb}`, type: cinemetaType(meta.type, genres), title: meta.name,
    originalTitle: null, alternateTitles: [], synopsis: meta.description ?? null, posterUrl: https(meta.poster),
    backdropUrl: https(meta.background), releaseDate: isoDay(meta.released) ?? (year ? `${year}-01-01` : null), endDate: null,
    runtimeMinutes: runtime(meta.runtime), totalEpisodes: null, studio: null, genres, score: rating, tags: [],
    imdbId: imdb, imdbRating: rating,
  };
}

/** "148 min", "2h 28min", "1h" */
export function runtime(value) {
  const hours = String(value ?? '').match(/(\d+)\s*h/i);
  const minutes = String(value ?? '').match(/(\d+)\s*(?:m|$)/i);
  return (hours ? Number(hours[1]) * 60 : 0) + (minutes ? Number(minutes[1]) : 0) || null;
}

export function mapCinemeta(meta, type) {
  const media = { ...cinemetaSummary({ ...meta, type }), castNames: meta.cast ?? [], directorNames: meta.director ?? [] };
  const groups = new Map();
  if (type === 'series') {
    for (const video of meta.videos ?? []) {
      const number = video.number ?? video.episode;
      if (!number) continue;
      const season = video.season || 0;
      if (!groups.has(season)) groups.set(season, new Map());
      if (!groups.get(season).has(number)) groups.get(season).set(number, video);
    }
  }
  let absolute = 0;
  // Regular seasons first so specials never shift absolute numbering.
  const seasons = [...groups].sort(([a], [b]) => (a || 9999) - (b || 9999)).map(([season, videos]) => {
    const episodes = [...videos].sort(([a], [b]) => a - b).map(([number, video]) => ({
      number, absoluteNumber: season ? (absolute += 1) : null, title: video.name || video.title || null,
      synopsis: video.overview || video.description || null, runtimeMinutes: media.runtimeMinutes,
      airDate: isoDay(video.firstAired ?? video.released), stillUrl: https(video.thumbnail),
    }));
    return { number: season || null, title: season ? null : 'Specials', episodeCount: episodes.length, airDate: episodes[0]?.airDate ?? null,
      endDate: episodes.at(-1)?.airDate ?? null, names: [], episodes };
  });
  const regular = seasons.filter((season) => season.number);
  media.totalSeasons = regular.length || null;
  media.totalEpisodes = regular.reduce((sum, season) => sum + season.episodes.length, 0) || null;
  return { media, seasons, links: [{ provider: 'CINEMETA', externalId: media.externalId }], selectedSeason: null };
}

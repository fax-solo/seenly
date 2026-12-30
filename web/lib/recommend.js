/**
 * Everything is computed on this machine. Taste starts from the phone app's genre weights
 * (rating - 5, completed +3, favourite +4) and adds "people who liked X" links from
 * AniList plus popular titles in your strongest genres from Cinemeta.
 */
export function tasteOf(items) {
  const genres = new Map();
  const seeds = [];
  for (const item of items) {
    const base = item.personalRating !== null ? item.personalRating - 5
      : item.status === 'COMPLETED' ? 3 : item.status === 'WATCHING' && item.watched > 0 ? 1.5 : item.status === 'DROPPED' ? -2 : 0;
    const weight = base + (item.favorite ? 4 : 0);
    if (!weight) continue;
    for (const genre of item.genres) genres.set(genre, (genres.get(genre) ?? 0) + weight);
    if (weight > 0) seeds.push({ item, weight });
  }
  seeds.sort((a, b) => b.weight - a.weight || (b.item.lastWatchedAt ?? 0) - (a.item.lastWatchedAt ?? 0));
  return { genres, seeds };
}

/** candidates: [{ item, boost, reason }] */
export function rank(candidates, genres, isKnown) {
  const strongest = Math.max(1, ...[...genres.values()].map(Math.abs));
  const merged = new Map();
  for (const { item, boost, reason } of candidates) {
    if (isKnown(item)) continue;
    const key = `${item.provider}:${item.externalId}`;
    const entry = merged.get(key) ?? { item, boost: 0, reasons: [] };
    entry.boost += boost;
    if (reason && !entry.reasons.includes(reason)) entry.reasons.push(reason);
    merged.set(key, entry);
  }
  return [...merged.values()].map(({ item, boost, reasons }) => {
    const affinity = item.genres.length ? item.genres.reduce((sum, genre) => sum + (genres.get(genre) ?? 0), 0) / strongest / Math.sqrt(item.genres.length) : 0;
    return { ...item, matchScore: boost + affinity * 2 + ((item.score ?? 6) - 6) * 0.35, reason: reasons[0] ?? null };
  }).sort((a, b) => b.matchScore - a.matchScore || a.title.localeCompare(b.title));
}

export async function recommendations(db, library, providers) {
  const items = library.list();
  const { genres, seeds } = tasteOf(items);
  const linked = new Set(db.all('SELECT provider, externalId FROM provider_ids UNION SELECT provider, externalId FROM dismissed').map((row) => `${row.provider}:${row.externalId}`));
  const names = new Set(items.flatMap((item) => [item.title, item.originalTitle, ...item.alternateTitles]).filter(Boolean).map((name) => name.toLowerCase()));
  const isKnown = (item) => linked.has(`${item.provider}:${item.externalId}`) || names.has(item.title.toLowerCase());
  const candidates = [];
  const jobs = [];
  const add = (load, each) => jobs.push(load.then((list) => list.forEach((item, index) => candidates.push(each(item, index)))));

  if (!seeds.length) {
    add(providers.trendingAnime(), (item, index) => ({ item, boost: 2 - index * 0.05, reason: 'Trending now' }));
    add(providers.topCinemeta('series'), (item, index) => ({ item, boost: 2 - index * 0.05, reason: 'Popular now' }));
    add(providers.topCinemeta('movie'), (item, index) => ({ item, boost: 2 - index * 0.05, reason: 'Popular now' }));
  } else {
    for (const { item, weight } of seeds.filter((seed) => seed.item.category === 'ANIME').slice(0, 5)) {
      const link = db.get("SELECT externalId FROM provider_ids WHERE mediaId = ? AND provider = 'ANILIST' ORDER BY id", item.id);
      if (link) add(providers.animeRecommendations(link.externalId), (found, index) => ({ item: found, boost: Math.min(3, weight * 0.6) * (1 - index * 0.06), reason: `Because you watched ${item.title}` }));
    }
    const screen = seeds.filter((seed) => seed.item.category !== 'ANIME');
    for (const type of ['series', 'movie']) {
      const taste = tasteOf(screen.map((seed) => seed.item)).genres;
      const top = [...taste].filter(([, weight]) => weight > 0).sort((a, b) => b[1] - a[1]).slice(0, 2);
      for (const [genre] of top) add(providers.topCinemeta(type, genre), (item, index) => ({ item, boost: 1.4 - index * 0.03, reason: `You like ${genre}` }));
    }
  }
  const results = await Promise.allSettled(jobs);
  if (jobs.length && results.every((result) => result.status === 'rejected')) throw results[0].reason;
  return { personal: seeds.length > 0, items: rank(candidates, genres, isKnown).slice(0, 40) };
}

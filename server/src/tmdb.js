// Films and series from TMDB (themoviedb.org), for people signed in to Seenly.
// The key stays here, and only the questions the app asks are passed on.

const SOURCE = 'https://api.themoviedb.org/3/';
const KEEP = 24 * 60 * 60; // Seconds. TMDB allows at most 6 months.

const PATHS = [
  /^search\/(movie|tv|multi)$/,
  /^trending\/(movie|tv|all)\/week$/,
  /^discover\/(movie|tv)$/,
  /^find\/tt\d{5,10}$/,
  /^(movie|tv)\/\d{1,9}$/,
  /^tv\/\d{1,9}\/season\/\d{1,4}$/,
];
const QUESTIONS = new Set(['query', 'page', 'append_to_response', 'external_source', 'with_genres', 'sort_by', 'vote_count.gte']);

/** Throws nothing: a refusal is { status, code }, an answer is a Response. */
export async function tmdb(url, env) {
  const path = url.pathname.slice('/v1/tmdb/'.length);
  if (!PATHS.some((known) => known.test(path))) return { status: 404, code: 'not_found' };
  const token = env.TMDB_TOKEN?.trim();
  if (!token) return { status: 503, code: 'no_key' };

  const asked = new URL(SOURCE + path);
  for (const [name, value] of [...url.searchParams].sort()) {
    if (!QUESTIONS.has(name) || value.length > 400) return { status: 400, code: 'invalid' };
    asked.searchParams.append(name, value);
  }

  // Cloudflare's cache; the address holds no key. Not there when running locally.
  const cache = globalThis.caches?.default;
  const kept = await cache?.match(asked.href);
  if (kept) return forPhone(kept);

  // TMDB gives out a long token and a short key. Either works.
  const headers = { accept: 'application/json' };
  const real = new URL(asked);
  if (/^[0-9a-f]{32}$/i.test(token)) real.searchParams.set('api_key', token);
  else headers.authorization = `Bearer ${token}`;

  let answer;
  try {
    answer = await fetch(real, { headers, signal: AbortSignal.timeout(10_000) });
  } catch {
    return { status: 502, code: 'source_down' };
  }
  if (answer.status === 404) return { status: 404, code: 'not_found' };
  if (answer.status === 429) return { status: 429, code: 'source_busy' };
  // Never 401: to the phone that means it was signed out of Seenly.
  if (!answer.ok) return { status: 502, code: answer.status === 401 ? 'bad_key' : 'source_down' };

  const fresh = new Response(answer.body, {
    headers: { 'content-type': 'application/json', 'cache-control': `public, max-age=${KEEP}` },
  });
  if (cache) await cache.put(asked.href, fresh.clone());
  return forPhone(fresh);
}

const forPhone = (answer) => new Response(answer.body, {
  headers: { 'content-type': 'application/json', 'cache-control': 'no-store' },
});

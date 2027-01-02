/**
 * The link to the Seenly phone app: hands finished episodes and films to the user's account,
 * where the phone picks them up. The browser shows a code; nothing is sent until the phone types it in.
 *
 * storage.local: link = { token, name, problem, at }, pairing = { code, token, until },
 * and seen entries that arrived have sent: true.
 */
export const CONSENT = ['websiteContent', 'websiteActivity'];
const AT_ONCE = 100;
const TRY_AGAIN = 60_000;
const ANIME = /anime|crunchyroll|hidive|hianime|aniwatch|gogo|zoro|wakanim|adn/i;

/** What the phone needs to find the title and date it. The site itself stays here. */
export const parcel = ({ id, title, season, episode, minutes, host, at }) =>
  ({ id, title, season, episode, minutes, at, anime: ANIME.test(host ?? '') });

export const unsent = (seen) => seen.filter((item) => !item.sent);

/** Where accounts live. The file is not in the public code; without it linking is not offered. */
export async function serverAddress(api, get = fetch) {
  try { return (await (await get(api.runtime.getURL('server.json'))).json()).url || null; } catch { return null; }
}

/** Firefox keeps this consent itself, and the user can take it back in its settings. */
export async function consented(api) {
  const { data_collection: given } = await api.permissions.getAll();
  return !given || CONSENT.every((kind) => given.includes(kind));
}

/** [serial] runs storage changes one after another, together with those of the reports. */
export function linker({ api, serial, address = () => serverAddress(api), get = fetch, now = Date.now, device = () => browserName(api) }) {
  const read = () => api.storage.local.get({ link: null, seen: [], pairing: null });
  let sending = null, more = false, triedAt = -Infinity, starting = null;

  async function post(path, body, token) {
    const url = await address();
    if (!url) return { status: 0, error: 'no_server' };
    try {
      const answer = await get(`${url}/v1/${path}`, {
        method: 'POST', body: JSON.stringify(body), credentials: 'omit', signal: AbortSignal.timeout(15_000),
        headers: { 'content-type': 'application/json', ...(token && { authorization: `Bearer ${token}` }) },
      });
      return { status: answer.status, ...(await answer.json().catch(() => ({}))) };
    } catch { return { status: 0, error: 'offline' }; }
  }

  const problemFor = (answer) => (answer.error === 'no_server' ? 'no_server'
    : answer.error === 'too_many_tries' ? 'too_many_tries'
      : answer.status === 0 ? 'offline' : 'server');

  const startOver = (seen) => seen.map(({ sent, ...item }) => item);
  /** Changes the link only while it is still the same one. */
  const change = (token, next) => serial(async () => {
    const { link, seen } = await read();
    if (link?.token === token) await api.storage.local.set(next(link, seen));
  });

  /**
   * A code for the phone to type in. The same one is shown again until it runs out.
   * The browser keeps its own token until the phone approves the code.
   */
  function startLink() {
    starting ??= (async () => {
      const existing = await serial(async () => {
        const { link, pairing } = await read();
        if (link?.token) return { linked: true, name: link.name };
        if (pairing && pairing.until > now() + 1000) {
          if (link?.problem) await api.storage.local.set({ link: null });
          return { code: pairing.code, until: pairing.until };
        }
        return null;
      });
      if (existing) return existing;

      // Keep the network call outside serial() so tracking beats and popup edits never wait on it.
      const answer = await post('browser-codes', { device: await device() });
      return serial(async () => {
        const { link, pairing } = await read();
        if (link?.token) return { linked: true, name: link.name };
        if (pairing && pairing.until > now() + 1000) return { code: pairing.code, until: pairing.until };
        if (!answer.code || !answer.token) {
          const problem = problemFor(answer);
          await api.storage.local.set({ pairing: null, link: { token: null, name: null, problem, at: now() } });
          return { error: problem };
        }
        const next = { code: answer.code, token: answer.token, until: now() + (answer.seconds ?? 600) * 1000 };
        await api.storage.local.set({ pairing: next, link: null });
        return { code: next.code, until: next.until };
      });
    })().finally(() => { starting = null; });
    return starting;
  }

  /** Has the phone typed the code in? Then keep the link and send what the browser already saw. */
  async function checkLink() {
    const current = await serial(async () => {
      const { link, pairing } = await read();
      if (link?.token) return { linked: true, name: link.name };
      if (!pairing) return { pending: false };
      if (pairing.until <= now() && pairing.checkedExpired) return { expired: true };
      return { pairing };
    });
    if (!current.pairing) return current;

    const { pairing } = current;
    const past = pairing.until <= now();
    const answer = await post('browser-codes/status', { code: pairing.code, token: pairing.token });
    const result = await serial(async () => {
      const { link, pairing: latest, seen } = await read();
      if (link?.token) return { linked: true, name: link.name };
      if (latest?.token !== pairing.token) return { pending: false };
      if (answer.linked) {
        await api.storage.local.set({
          link: { token: latest.token, name: answer.name, problem: null },
          pairing: null,
          seen: startOver(seen),
        });
        triedAt = -Infinity;
        return { linked: true, name: answer.name };
      }
      if (answer.status === 401 || answer.expired || (past && answer.status === 200)) {
        // Kept as expired, so the popup can still show the code ran out and offer a new one.
        await api.storage.local.set({ pairing: { ...latest, until: Math.min(latest.until, now()), checkedExpired: true } });
        return { expired: true };
      }
      if (answer.status === 0 || answer.error) return { error: problemFor(answer) };
      return { pending: true };
    });
    if (result?.linked) send();
    return result;
  }

  /** Firefox needs permission before anything may be sent. Without it, the code is not shown. */
  async function refused() {
    await serial(async () => {
      const { link } = await read();
      if (link?.token) return;
      await api.storage.local.set({ pairing: null, link: { token: null, name: null, problem: 'consent', at: now() } });
    });
    return { error: 'consent' };
  }

  async function leave() {
    const { link } = await read();
    if (!link?.token) return;
    await change(link.token, (_, seen) => ({ link: null, pairing: null, seen: startOver(seen) }));
    await post('unlink', {}, link.token);
  }

  async function sendAll() {
    let atOnce = AT_ONCE;
    for (;;) {
      const { link, seen } = await read();
      const items = unsent(seen).slice(0, atOnce);
      if (!link?.token || !items.length) return;
      const { token } = link;
      const trouble = (problem) => change(token, (old) => ({ link: { ...old, problem } }));
      if (!(await consented(api))) return trouble('consent');
      triedAt = now();
      const answer = await post('watched', { items: items.map(parcel) }, token);
      if (answer.status === 401) return change(token, (_, all) => ({ link: { token: null, name: null, problem: 'ended' }, seen: startOver(all) }));
      // One odd entry must not hold up the rest: find it, and leave it out.
      if (answer.status === 400 && items.length > 1) { atOnce = 1; continue; }
      if (answer.status !== 200 && answer.status !== 400) return trouble(answer.error === 'account_full' ? 'full' : 'offline');
      if (answer.status === 400) atOnce = AT_ONCE;
      const done = new Set(items.map((item) => item.id));
      await change(token, (old, all) => ({ link: { ...old, problem: null }, seen: all.map((item) => (done.has(item.id) ? { ...item, sent: true } : item)) }));
    }
  }

  /** Asked while it is already sending, it looks once more, so nothing that came in between is missed. */
  function send() {
    more = true;
    sending ??= (async () => {
      while (more) { more = false; await sendAll().catch(() => {}); }
      sending = null;
    })();
    return sending;
  }

  return {
    startLink, checkLink, refused, leave, send,
    /** After a failure, not at every report. */
    retry: () => (now() - triedAt >= TRY_AGAIN ? send() : undefined),
  };
}

async function browserName(api) {
  const agent = navigator.userAgent;
  const name = api.runtime.getBrowserInfo ? (await api.runtime.getBrowserInfo()).name : /Edg\//.test(agent) ? 'Edge' : 'Chrome';
  const system = ['Windows', 'Mac', 'Android', 'CrOS', 'Linux'].find((one) => agent.includes(one));
  return system ? `${name} (${system === 'CrOS' ? 'ChromeOS' : system})` : name;
}

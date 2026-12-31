/**
 * The link to the Seenly phone app: hands finished episodes and films to the user's account,
 * where the phone picks them up. Nothing here runs until the user typed a code from the phone.
 *
 * storage.local: link = { token, name, problem, at }, and seen entries that arrived have sent: true.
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
  const read = () => api.storage.local.get({ link: null, seen: [] });
  let sending = null, more = false, triedAt = -Infinity;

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

  const startOver = (seen) => seen.map(({ sent, ...item }) => item);
  /** Changes the link only while it is still the same one. */
  const change = (token, next) => serial(async () => {
    const { link, seen } = await read();
    if (link?.token === token) await api.storage.local.set(next(link, seen));
  });

  /** Firefox may close the popup while it asks for consent, so the code waits here for the answer. */
  async function join(code) {
    await serial(async () => { if ((await read()).link?.problem) await api.storage.local.set({ link: null }); });
    if (await consented(api)) return use(code);
    await api.storage.session.set({ joining: String(code) });
    return { waiting: true };
  }
  async function decided(allowed) {
    const { joining } = await api.storage.session.get({ joining: null });
    if (!joining) return;
    await api.storage.session.remove('joining');
    if (allowed && await consented(api)) await use(joining);
    else await failed('consent');
  }
  const failed = async (problem) => {
    await serial(() => api.storage.local.set({ link: { token: null, name: null, problem, at: now() } }));
    return { error: problem };
  };

  async function use(code) {
    const answer = await post('link', { code: String(code), device: await device() });
    if (!answer.token) return failed(answer.error ?? 'server');
    await serial(async () => {
      const { seen } = await read();
      await api.storage.local.set({ link: { token: answer.token, name: answer.name, problem: null }, seen: startOver(seen) });
    });
    triedAt = -Infinity;
    send(); // The popup shows how far it is.
    return { name: answer.name };
  }

  async function leave() {
    const { link } = await read();
    if (!link?.token) return;
    await change(link.token, (_, seen) => ({ link: null, seen: startOver(seen) }));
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
    join, decided, leave, send,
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

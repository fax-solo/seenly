/** Joins playback with the page description, queues it and hands it to the local app. */
const api = globalThis.browser ?? globalThis.chrome;
const SERVER = 'http://127.0.0.1:4747';
const MAX_QUEUE = 3000;

const cleanHost = (host) => host.toLowerCase().replace(/^www\./, '');
const settings = () => api.storage.local.get({ paused: false, ignored: [], queue: [] });

/** Storage reads and writes happen one after another so no report is lost. */
let chain = Promise.resolve();
const serial = (work) => { const run = chain.then(work, work); chain = run.catch(() => {}); return run; };

async function describe(message, sender) {
  const key = `meta:${message.instance}`;
  const cached = (await api.storage.session.get(key))[key];
  // "stale": the address changed while the same video kept playing (mini player).
  if ((message.stale || !message.playing) && cached) return cached;
  let page = null;
  try { page = await api.tabs.sendMessage(sender.tab.id, { type: 'describe' }, { frameId: 0 }); } catch { /* top frame not reachable */ }
  if (!page) {
    if (cached) return cached;
    const url = new URL(sender.tab.url ?? sender.url);
    page = { host: url.hostname, path: url.pathname, candidates: [{ source: 'document', title: sender.tab.title }] };
  }
  if (message.frameTitle) page.candidates.push({ source: 'frame', title: message.frameTitle });
  await api.storage.session.set({ [key]: page });
  return page;
}

async function onBeat(message, sender) {
  const page = await describe(message, sender);
  const { paused, ignored } = await settings();
  const host = cleanHost(page.host);
  if (!host || paused || ignored.includes(host)) return;
  const { type, stale, frameTitle, ...beat } = message;
  await serial(async () => {
    const { queue } = await api.storage.local.get({ queue: [] });
    queue.push({ ...beat, host, path: page.path, candidates: page.candidates, tabId: sender.tab.id });
    await api.storage.local.set({ queue: queue.slice(-MAX_QUEUE) });
  });
  await flush();
}

let flushing = null;
const flush = () => (flushing ??= drain().finally(() => { flushing = null; }));
async function drain() {
  for (;;) {
    const { queue } = await api.storage.local.get({ queue: [] });
    if (!queue.length) return;
    const { tabId, tries = 0, ...beat } = queue[0];
    let response;
    try {
      response = await fetch(`${SERVER}/api/scrobble`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(beat) });
    } catch { return badge('!', '#ba1a1a', 'Seenly app is not running. Your playback is saved and will be sent later.'); }
    // Drop what the app refuses; keep retrying what it could not handle right now.
    const done = response.ok || (response.status >= 400 && response.status < 500) || tries >= 10;
    await serial(async () => {
      const { queue: latest } = await api.storage.local.get({ queue: [] });
      const index = latest.findIndex((item) => item.id === beat.id);
      if (index >= 0) { if (done) latest.splice(index, 1); else latest[index].tries = tries + 1; }
      await api.storage.local.set({ queue: latest });
    });
    if (!done) return;
    if (response.ok) show((await response.json()).playback, tabId);
  }
}

function badge(text, color, title, tabId) {
  const scope = tabId ? { tabId } : {};
  Promise.allSettled([api.action.setBadgeText({ text, ...scope }), api.action.setBadgeBackgroundColor({ color, ...scope }), api.action.setTitle({ title, ...scope })]);
}
function show(playback, tabId) {
  badge('', '#63576a', 'Seenly');
  if (!playback) return;
  const name = playback.mediaTitle ? `${playback.mediaTitle}${playback.matchedEpisode ? ` E${playback.matchedEpisode}` : ''}` : playback.title;
  if (playback.completedAt) badge('✓', '#1c7a4c', `${name}: seen`, tabId);
  else if (playback.state === 'matched') badge(`${Math.round(playback.coverage * 100)}%`, '#b8310f', `${name}: tracking`, tabId);
  else if (playback.state === 'review') badge('?', '#b8310f', 'Seenly is not sure what this is. Open the app to choose.', tabId);
  else badge('', '#63576a', 'Counting time only', tabId);
}

api.runtime.onMessage.addListener((message, sender, reply) => {
  if (message?.type === 'beat' && sender.tab) { onBeat(message, sender).then(() => reply(true), () => reply(false)); return true; }
  if (message?.type === 'flush') { flush().then(() => reply(true), () => reply(false)); return true; }
  return false;
});
api.runtime.onInstalled.addListener(() => api.alarms.create('flush', { periodInMinutes: 1 }));
api.runtime.onStartup.addListener(() => api.alarms.create('flush', { periodInMinutes: 1 }));
api.alarms.onAlarm.addListener(() => { flush(); });

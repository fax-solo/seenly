/** Joins playback with the page description and keeps the result, all inside this browser. */
import { linker } from './link.js';
import { current, emptyState, finish, ignore, label, recognise, record, removeSeen, stopIgnoring } from './tracker.js';

const api = globalThis.browser ?? globalThis.chrome;
const cleanHost = (host) => host.toLowerCase().replace(/^www\./, '');

/** Storage reads and writes happen one after another so no report is lost. */
let chain = Promise.resolve();
const serial = (work) => { const run = chain.then(work, work); chain = run.catch(() => {}); return run; };
const load = () => api.storage.local.get(emptyState());
const phone = linker({ api, serial });

/** Stands for a page whose video is not tracked, so that its address and title are not kept. */
const NOT_TRACKED = { host: '', path: '', candidates: [] };

async function describe(message, sender, sites) {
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
  const host = cleanHost(page.host);
  const tracked = !sites.includes(host) && recognise({ ...page, host, duration: message.duration });
  if (!tracked) page = NOT_TRACKED;
  await api.storage.session.set({ [key]: page });
  return page;
}

async function onBeat(message, sender) {
  const { paused, sites } = await api.storage.local.get({ paused: false, sites: [] });
  if (paused) return;
  const page = await describe(message, sender, sites);
  const host = cleanHost(page.host);
  if (!host || sites.includes(host)) { show(null, sender.tab.id); return; }
  const { video, finished } = await store({ ...message, host, path: page.path, candidates: page.candidates });
  show(video, sender.tab.id);
  await (finished ? phone.send() : phone.retry());
}

const store = (beat) => serial(async () => {
  const before = await load();
  const { state, video, finished } = record(before, beat);
  if (state !== before) await api.storage.local.set(state);
  return { video, finished };
});

function show(video, tabId) {
  let [text, color, title] = ['', '#63576a', 'Seenly'];
  if (video?.finishedAt) [text, color, title] = ['✓', '#1c7a4c', `${label(video)}: seen`];
  else if (video) {
    const { share } = current({ videos: { video } }, video.lastAt);
    [text, color, title] = [`${Math.round(share * 100)}%`, '#b8310f', `${label(video)}: tracking`];
  }
  Promise.allSettled([api.action.setBadgeText({ text, tabId }), api.action.setBadgeBackgroundColor({ color, tabId }), api.action.setTitle({ title, tabId })]);
}

/** What the popup asks for. It never writes the lists itself, so it cannot undo a report. */
const CHANGES = {
  finish: (state, { key }) => finish(state, key, Date.now()),
  remove: (state, { id }) => removeSeen(state, id),
  ignore: (state, { title }) => ignore(state, title),
  notice: (state, { name }) => stopIgnoring(state, name),
};

const FROM_POPUP = {
  change: (message) => (Object.hasOwn(CHANGES, message.change)
    ? serial(async () => api.storage.local.set(CHANGES[message.change](await load(), message)))
      .then(() => (message.change === 'finish' ? phone.send() : null)) : null),
  link: ({ code }) => phone.join(code),
  refused: () => phone.decided(false),
  unlink: () => phone.leave(),
  send: () => phone.send(),
};

api.runtime.onMessage.addListener((message, sender, reply) => {
  const work = message?.type === 'beat' && sender.tab ? onBeat(message, sender)
    : sender.url?.startsWith(api.runtime.getURL('')) && Object.hasOwn(FROM_POPUP, message?.type) ? FROM_POPUP[message.type](message) : null;
  if (!work) return false;
  work.then((answer) => reply(answer ?? true), () => reply(false));
  return true;
});

api.permissions.onAdded.addListener(() => phone.decided(true).then(phone.send));
/** What could not be sent before the browser closed. */
api.runtime.onStartup.addListener(() => phone.send());

/** Up to 0.2 this kept reports for a program on the PC, and "ignored" was the list of sites. */
api.runtime.onInstalled.addListener(() => serial(async () => {
  const { queue, ignored, sites } = await api.storage.local.get({ queue: null, ignored: [], sites: [] });
  const hosts = ignored.filter((item) => typeof item === 'string');
  if (hosts.length) await api.storage.local.set({ sites: [...new Set([...sites, ...hosts])], ignored: ignored.filter((item) => typeof item !== 'string') });
  if (!queue) return;
  await api.storage.local.set(queue.reduce((state, beat) => record(state, { ...beat, playing: false }).state, await load()));
  await api.storage.local.remove('queue');
}));

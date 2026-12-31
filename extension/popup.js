import { current, emptyState, label } from './tracker.js';

const api = globalThis.browser ?? globalThis.chrome;
const $ = (id) => document.getElementById(id);
const AT_ONCE = 20;
let shown = AT_ONCE;

function make(tag, { text, className, ...rest } = {}, ...children) {
  const node = Object.assign(document.createElement(tag), rest);
  if (text !== undefined) node.textContent = text;
  if (className) node.className = className;
  node.append(...children);
  return node;
}
const change = (kind, data) => api.runtime.sendMessage({ type: 'change', change: kind, ...data });

function ago(at) {
  const minutes = Math.round((Date.now() - at) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 24 * 60) return `${Math.round(minutes / 60)} h ago`;
  return new Date(at).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
}

function drawNow(state) {
  const video = current(state, Date.now());
  if (!video) {
    $('now').replaceChildren(make('p', { text: 'Nothing playing' }),
      make('p', { className: 'muted', text: 'Play an episode or a film and it shows up here. Clips and YouTube are left out.' }));
    return;
  }
  const percent = `${Math.round(video.share * 100)}% watched`;
  const fill = make('i');
  fill.style.width = `${video.share * 100}%`;
  $('now').replaceChildren(
    make('p', { className: 'name', text: label(video) }),
    make('div', { className: 'meter' }, fill),
    make('p', { className: 'muted', text: video.finishedAt ? 'Seen' : video.playing ? percent : `Paused. ${percent}` }),
    ...(video.finishedAt ? [] : [make('button', { className: 'quiet', text: 'Not a series or film', onclick: () => change('ignore', { title: video.title }) })]),
  );
}

function drawSeen({ seen, ignored }) {
  $('seen-title').textContent = seen.length ? `Seen (${seen.length.toLocaleString()})` : 'Seen';
  const newest = seen.slice(-shown).reverse();
  $('seen').replaceChildren(...newest.map((item) => make('li', {},
    make('details', {},
      make('summary', {}, make('span', { className: 'name', text: label(item) }), make('span', { className: 'muted', text: `${ago(item.at)} · ${item.minutes} min · ${item.host}` })),
      make('div', { className: 'actions' },
        make('button', { className: 'quiet', text: 'Remove', onclick: () => change('remove', { id: item.id }) }),
        make('button', { className: 'quiet', text: 'Not a series or film', onclick: () => change('ignore', { title: item.title }) })),
    ))));
  $('none').hidden = seen.length > 0;
  $('more').hidden = seen.length <= shown;
  $('ignored-box').hidden = !ignored.length;
  $('ignored').replaceChildren(...ignored.map((item) => make('li', { className: 'row' }, make('span', { text: item.title }),
    make('button', { className: 'quiet', text: 'Notice again', onclick: () => change('notice', { name: item.name }) }))));
}

let drawn = '';
async function refresh() {
  const state = await api.storage.local.get(emptyState());
  drawNow(state);
  // Drawn again only when it changed, so an opened entry stays open.
  const lists = JSON.stringify([state.seen.length, state.seen.at(-1)?.id, state.ignored.length, shown]);
  if (lists !== drawn) { drawn = lists; drawSeen(state); }
}

$('more').addEventListener('click', () => { shown += 100; refresh(); });
const { paused, sites } = await api.storage.local.get({ paused: false, sites: [] });
$('tracking').checked = !paused;
$('tracking').addEventListener('change', (event) => api.storage.local.set({ paused: !event.target.checked }));
const everywhere = { origins: ['<all_urls>'] };
$('access').hidden = await api.permissions.contains(everywhere);
$('grant').addEventListener('click', async () => { $('access').hidden = await api.permissions.request(everywhere); });
const [tab] = await api.tabs.query({ active: true, currentWindow: true });
if (/^https?:/.test(tab?.url ?? '')) {
  const host = new URL(tab.url).hostname.toLowerCase().replace(/^www\./, '');
  $('site-row').hidden = false;
  $('host').textContent = host;
  $('site').checked = !sites.includes(host);
  $('site').addEventListener('change', async (event) => {
    const { sites: latest } = await api.storage.local.get({ sites: [] });
    await api.storage.local.set({ sites: event.target.checked ? latest.filter((item) => item !== host) : [...new Set([...latest, host])] });
  });
}
api.storage.onChanged.addListener(refresh);
await refresh();
setInterval(refresh, 5000);

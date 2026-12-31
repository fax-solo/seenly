import { CONSENT, serverAddress, unsent } from './link.js';
import { colors, current, emptyState } from './tracker.js';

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

const place = ({ season, episode }) => [season !== null && `S${season}`, episode !== null && `E${episode}`].filter(Boolean).join(' ');
const inWords = ({ season, episode }) => [season !== null && `season ${season}`, episode !== null && `episode ${episode}`].filter(Boolean).join(', ').replace(/^./, (first) => first.toUpperCase());

/** A strip in the colour of its title, filled as far as [share]. */
function tape(tag, { title, share = 1 }, ...children) {
  const node = make(tag, { className: 'tape' }, ...children);
  const { strong, pale } = colors(title);
  node.style.setProperty('--strong', strong);
  node.style.setProperty('--pale', pale);
  node.style.setProperty('--share', `${share * 100}%`);
  return node;
}

function drawNow(state) {
  const video = current(state, Date.now());
  // Its buttons keep the keyboard's place while the numbers on the tape go on.
  const pressed = $('now').contains(document.activeElement) ? document.activeElement.textContent : null;
  if (!video) {
    const none = make('div', { className: 'card' }, make('p', { className: 'name', text: 'Nothing playing' }),
      make('p', { className: 'quiet', text: 'Play an episode or a film and it shows up here. Clips and YouTube are left out.' }));
    $('now').replaceChildren(none);
    return;
  }
  const percent = video.finishedAt ? 'Seen' : `${Math.round(video.share * 100)}% watched`;
  $('now').replaceChildren(
    tape('div', video, make('span', { text: video.playing ? 'Playing now' : 'Paused' }), make('b', { text: video.title }),
      make('span', { text: [inWords(video), percent].filter(Boolean).join('. ') })),
    ...(video.finishedAt ? [] : [make('div', { className: 'pair' },
      make('button', { text: 'Seen', title: 'Mark as seen now', onclick: () => change('finish', { key: video.key }) }),
      make('button', { className: 'dark', text: 'Ignore it', title: 'Not a series or film', onclick: () => change('ignore', { title: video.title }) }))]),
  );
  if (pressed) [...$('now').querySelectorAll('button')].find((button) => button.textContent === pressed)?.focus();
}

function drawSeen({ seen, ignored, link }) {
  const linked = Boolean(link?.token);
  const sent = seen.length - unsent(seen).length;
  $('count').textContent = !seen.length ? '' : linked ? `${sent.toLocaleString()} on your phone` : seen.length.toLocaleString();
  const newest = seen.slice(-shown).reverse();
  $('seen').replaceChildren(...newest.map((item) => make('li', {},
    make('details', {},
      tape('summary', item, make('b', { text: item.title }), make('span', { text: [place(item), linked && item.sent && 'sent'].filter(Boolean).join(', ') })),
      make('div', { className: 'about' },
        make('p', { className: 'quiet', text: `${ago(item.at)} · ${item.minutes} min · ${item.host}` }),
        make('button', { className: 'text', text: 'Remove', onclick: () => change('remove', { id: item.id }) }),
        make('button', { className: 'text', text: 'Ignore it', title: 'Not a series or film', onclick: () => change('ignore', { title: item.title }) })),
    ))));
  $('none').hidden = seen.length > 0;
  $('more').hidden = seen.length <= shown;
  $('ignored-box').hidden = !ignored.length;
  $('ignored').replaceChildren(...ignored.map((item) => make('li', { className: 'line' }, make('span', { text: item.title }),
    make('button', { className: 'text', text: 'Notice again', onclick: () => change('notice', { name: item.name }) }))));
}

const PROBLEMS = {
  wrong_code: 'That code is not right, or it is older than ten minutes. Ask the phone for a new one.',
  too_many_tries: 'Too many tries. Wait a quarter of an hour and try again.',
  too_many_browsers: 'Ten browsers are linked already. Unlink one on the phone first.',
  offline: 'No connection to Seenly. Try again in a moment.',
  consent: 'Firefox needs your permission to send this. Without it, nothing can be linked.',
  ended: 'The link was ended on the phone. To start again, type a new code.',
};
const WAITING = {
  offline: 'No connection to Seenly. It tries again by itself.',
  full: 'Your account is full. Open Seenly on the phone, so it can collect what is waiting.',
  consent: 'Sending is switched off in Firefox’s settings for Seenly.',
};
const server = await serverAddress(api);

function drawPhone({ link, seen }) {
  const linked = Boolean(link?.token), left = unsent(seen).length;
  $('join').hidden = linked || !server;
  $('linked').hidden = !linked;
  if (!linked) {
    // A wrong code from yesterday is of no interest any more.
    const recent = link?.problem === 'ended' || Date.now() - (link?.at ?? 0) < 120_000;
    $('join-error').hidden = !(link?.problem && recent);
    $('join-error').textContent = PROBLEMS[link?.problem] ?? 'That did not work. Try again in a moment.';
    return;
  }
  $('code').value = '';
  $('linked-name').textContent = `Linked to ${link.name}`;
  $('linked-state').textContent = left ? `${left.toLocaleString()} waiting to be sent. ${WAITING[link.problem] ?? ''}`.trim()
    : 'What you finish here goes to your phone.';
  $('again').hidden = !left || !link.problem;
}

let drawn = '';
async function refresh() {
  const state = await api.storage.local.get({ ...emptyState(), link: null });
  drawNow(state);
  drawPhone(state);
  // Drawn again only when it changed, so an opened entry stays open.
  const lists = JSON.stringify([state.seen.length, state.seen.at(-1)?.id, unsent(state.seen).length, state.ignored.length, Boolean(state.link?.token), shown]);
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

// Older Firefox versions and Chrome do not know this consent; the text above the button stands for it.
const asksConsent = 'data_collection' in await api.permissions.getAll();
const consent = async () => !asksConsent || api.permissions.request({ data_collection: CONSENT });
$('join-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const code = $('code').value;
  if (!code.trim()) return $('code').focus();
  const allowed = consent(); // Asked first: Firefox allows it only straight after a click.
  $('join-button').disabled = true;
  $('join-error').hidden = true;
  await api.runtime.sendMessage({ type: 'link', code });
  if (!(await allowed.catch(() => false))) await api.runtime.sendMessage({ type: 'refused' });
  $('join-button').disabled = false;
  refresh();
});
$('again').addEventListener('click', async () => { if (await consent()) await api.runtime.sendMessage({ type: 'send' }); });
$('unlink').addEventListener('click', () => api.runtime.sendMessage({ type: 'unlink' }));

api.storage.onChanged.addListener(refresh);
await refresh();
api.runtime.sendMessage({ type: 'send' });
setInterval(refresh, 5000);

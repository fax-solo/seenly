import { CONSENT, serverAddress, unsent } from './link.js';
import { colors, current, emptyState } from './tracker.js';

const api = globalThis.browser ?? globalThis.chrome;
const $ = (id) => document.getElementById(id);
const AT_ONCE = 20;
const PAIR_LIFE = 10 * 60_000;
let shown = AT_ONCE;
let joinOpen = false;
let isLinked = false;
let pairing = null;
let pairProblem = null;
let pollTrouble = null;
let busy = false;
let checking = false;
let drawnCode = '';
let ticks = 0;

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
  wrong_code: 'That code is not right, or it is older than ten minutes. Get a new code and try again.',
  too_many_tries: 'Too many tries. Wait a quarter of an hour and try again.',
  too_many_browsers: 'Ten browsers are linked already. Unlink one on the phone first.',
  offline: 'No connection to Seenly. Check your internet and try again.',
  no_server: 'No account server is set for this extension.',
  server: 'That did not work. Try again in a moment.',
  consent: 'Firefox needs your permission to send this. Without it, nothing can be linked.',
  ended: 'The link was ended on the phone. To link again, get a new code.',
};
const WAITING = {
  offline: 'No connection to Seenly. It tries again by itself.',
  full: 'Your account is full. Open Seenly on the phone, so it can collect what is waiting.',
  consent: 'Sending is switched off in Firefox’s settings for Seenly.',
};
const server = await serverAddress(api);

/** The code in its own dark boxes, popping in one letter after another. */
function drawCode(code) {
  const clean = (code ?? '').replace(/-/g, '');
  if (clean === drawnCode) return;
  drawnCode = clean;
  if (!clean) {
    $('join-code').replaceChildren();
    $('join-code').removeAttribute('aria-label');
    return;
  }
  const nodes = [];
  clean.split('').forEach((letter, index) => {
    if (index === 4) nodes.push(make('span', { className: 'code-dash', text: '-', 'aria-hidden': 'true' }));
    const tile = make('span', { className: 'code-letter', text: letter, 'aria-hidden': 'true' });
    tile.style.setProperty('--i', String(index));
    nodes.push(tile);
  });
  $('join-code').replaceChildren(...nodes);
  $('join-code').setAttribute('aria-label', `Code ${clean.slice(0, 4)} ${clean.slice(4)}`);
}

function setJoinOpen(open) {
  joinOpen = open;
  const card = $('join');
  card.dataset.open = open ? 'true' : 'false';
  $('join-toggle').setAttribute('aria-expanded', String(open));
  $('join-body').inert = !open;
  $('join-body').setAttribute('aria-hidden', String(!open));
}

function updateJoinClock() {
  const now = Date.now();
  const live = Boolean(pairing && pairing.until > now);
  const left = live ? pairing.until - now : 0;
  const minutes = Math.max(1, Math.ceil(left / 60_000));
  if (live) $('join-expiry').textContent = `Works for ${minutes} more ${minutes === 1 ? 'minute' : 'minutes'}, once`;
  else $('join-expiry').textContent = pairing ? 'This code ran out.' : '';
  $('join-code').hidden = !pairing && Boolean(pairProblem) && !busy;
  $('join-code').dataset.expired = pairing && !live ? 'true' : 'false';
  $('join-bar-fill').style.width = `${live ? Math.max(0, Math.min(100, (left / PAIR_LIFE) * 100)) : 0}%`;
  $('join-wait').hidden = !live || Boolean(pairProblem);
  $('join-wait-text').textContent = pollTrouble === 'too_many_tries' ? 'Too many tries. Waiting…'
    : pollTrouble ? 'No connection. Trying again…' : 'Waiting for your phone';
  $('pair-again').disabled = busy;
  if (pairProblem) {
    $('pair-again').hidden = false;
    $('pair-again').textContent = 'Try again';
  } else if (pairing && !live) {
    $('pair-again').hidden = false;
    $('pair-again').textContent = 'New code';
  } else {
    $('pair-again').hidden = true;
  }
}

function drawJoin(link, pair) {
  pairing = pair;
  const now = Date.now();
  const recent = link?.problem === 'ended' || now - (link?.at ?? 0) < 120_000;
  pairProblem = link?.problem && recent ? link.problem : null;
  drawCode(pair?.code);
  $('join-error').hidden = !pairProblem;
  $('join-error').textContent = pairProblem ? (PROBLEMS[pairProblem] ?? PROBLEMS.server) : '';
  if (!pairing) $('join-expiry').textContent = '';
  updateJoinClock();
}

function drawPhone({ link, seen, pairing: pair }) {
  isLinked = Boolean(link?.token);
  const linked = isLinked, left = unsent(seen).length;
  $('join').hidden = linked || !server;
  $('linked').hidden = !linked;
  if (linked) {
    if (joinOpen) setJoinOpen(false);
    $('linked-name').textContent = `Linked to ${link.name}`;
    $('linked-state').textContent = left ? `${left.toLocaleString()} waiting to be sent. ${WAITING[link.problem] ?? ''}`.trim()
      : 'What you finish here goes to your phone.';
    $('again').hidden = !left || !link.problem;
    return;
  }
  if (server) {
    if ($('join').dataset.open !== (joinOpen ? 'true' : 'false')) setJoinOpen(joinOpen);
    drawJoin(link, pair);
  }
}

let drawn = '';
async function refresh() {
  const state = await api.storage.local.get({ ...emptyState(), link: null, pairing: null });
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

async function startPairing() {
  if (busy) return;
  busy = true;
  pollTrouble = null;
  $('pair-again').disabled = true;
  $('join-error').hidden = true;
  if (!pairing) $('join-code').hidden = false;
  try {
    await api.runtime.sendMessage({ type: 'link-start' });
  } catch { /* the background worker closed; the next refresh shows the state */ }
  busy = false;
  await refresh();
  if (joinOpen) checkPair();
}

async function checkPair() {
  if (checking || !joinOpen) return;
  const { link, pairing: current } = await api.storage.local.get({ link: null, pairing: null });
  if (link?.token || !current || current.until <= Date.now()) return;
  checking = true;
  try {
    const answer = await api.runtime.sendMessage({ type: 'link-check' });
    pollTrouble = answer?.error ? answer.error : answer === false ? 'offline' : null;
    await refresh();
  } catch {
    pollTrouble = 'offline';
    updateJoinClock();
  } finally {
    checking = false;
  }
}

function requestNewCode() {
  if (busy) return;
  // Called before any await: Firefox allows permissions.request only straight after a click.
  const allowed = consent();
  busy = true;
  $('pair-again').disabled = true;
  allowed.catch(() => false).then(async (ok) => {
    if (!ok) {
      await api.runtime.sendMessage({ type: 'refused' });
      busy = false;
      await refresh();
      return;
    }
    busy = false;
    await startPairing();
  });
}

$('join-toggle').addEventListener('click', () => {
  if (joinOpen) { setJoinOpen(false); return; }
  setJoinOpen(true);
  if (isLinked) return;
  if (pairing && pairing.until > Date.now() + 1000) {
    // This browser already has a code; show it and ask if the phone typed it.
    checkPair();
    return;
  }
  requestNewCode();
});

$('pair-again').addEventListener('click', requestNewCode);

$('again').addEventListener('click', async () => { if (await consent()) await api.runtime.sendMessage({ type: 'send' }); });
$('unlink').addEventListener('click', () => api.runtime.sendMessage({ type: 'unlink' }));

api.storage.onChanged.addListener(refresh);
await refresh();
const waiting = await api.storage.local.get({ link: null, pairing: null });
if (!waiting.link?.token && server) {
  if ((waiting.pairing && waiting.pairing.until > Date.now()) || waiting.link?.problem === 'ended') {
    setJoinOpen(true);
  }
  if (waiting.pairing) api.runtime.sendMessage({ type: 'link-check' }).then(refresh, () => {});
}
api.runtime.sendMessage({ type: 'send' });
setInterval(refresh, 5000);
setInterval(() => {
  if (!joinOpen) return;
  ticks += 1;
  updateJoinClock();
  if (ticks % 2 === 0) checkPair();
}, 1000);

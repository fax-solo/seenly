import { bars, dailyChart, heatmap, hoursChart, monthsChart, tooltips } from './charts.js';
import { CATS, STATUS, TYPE, ago, dayName, duration, episodeCode, esc, plural } from './format.js';

const $ = (selector, root = document) => root.querySelector(selector);
const main = $('#main');
const dialog = $('#dialog');
const state = { library: { q: '', status: '', category: '', sort: 'recent' }, discover: { q: '', kind: 'all' }, days: 30, tab: 'review' };
let revision = 0;
let renderId = 0;
let picks = [];

async function api(path, body) {
  let response;
  try {
    response = await fetch(`/api/${path}`, body === undefined ? {} : { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
  } catch { throw new Error('Seenly is not running. Start it again in the terminal.'); }
  const data = await response.json();
  if (!response.ok) throw new Error(data.error ?? 'Something went wrong');
  return data;
}
let toastTimer;
function toast(message) {
  const node = $('#toast');
  node.textContent = message;
  node.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => node.classList.remove('show'), 3500);
}

const ICONS = {
  home: 'M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1Z', library: 'M5 4h4v16H5zM11 4h4v16h-4zM17 5l3.500-.800L22 19l-3.500.800z',
  discover: 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14ZM16.200 16.200 21 21', stats: 'M5 20V10M12 20V4M19 20v-7', activity: 'M12 7v5l3.500 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z',
  calendar: 'M4 6h16v14H4zM4 10h16M8 3v4M16 3v4', settings: 'M4 7h10M18 7h2M4 17h2M10 17h10M16 5v4M8 15v4',
};
const NAV = [['', 'home', 'Home'], ['library', 'library', 'Library'], ['discover', 'discover', 'Discover'], ['stats', 'stats', 'You'], ['activity', 'activity', 'Activity'], ['calendar', 'calendar', 'Calendar'], ['settings', 'settings', 'Settings']];
let reviewCount = 0;
function drawNav() {
  const route = location.hash.slice(2).split('/')[0];
  $('#nav').innerHTML = NAV.map(([path, icon, name]) => `<a href="#/${path}" ${route === path ? 'aria-current="page"' : ''}><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.800" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true"><path d="${ICONS[icon]}"/></svg>${name}${path === 'activity' && reviewCount ? `<span class="badge" title="Waiting for you">${reviewCount}</span>` : ''}</a>`).join('');
}

const image = (item, extra = '') => `<span class="blank">${esc(item.title)}</span>${item.posterUrl ? `<img src="${esc(item.posterUrl)}" alt="" loading="lazy" style="position:relative" ${extra}>` : ''}`;
const thumb = (url) => (url ? `<img class="thumb" src="${esc(url)}" alt="" loading="lazy">` : '<span class="thumb"></span>');
const year = (item) => item.releaseDate?.slice(0, 4) ?? '';
const empty = (title, text, action = '') => `<div class="empty"><h2>${title}</h2><p>${text}</p>${action}</div>`;

function card(item) {
  const progress = item.series && item.total ? Math.min(1, item.watched / item.total) : 0;
  return `<article class="card"><a class="poster" href="#/title/${item.id}" aria-label="${esc(item.title)}">${image(item)}${item.personalRating !== null ? `<span class="tag">★ ${item.personalRating}</span>` : ''}${progress ? `<span class="bar"><i style="width:${progress * 100}%"></i></span>` : ''}</a>
    <div><a class="name" href="#/title/${item.id}">${esc(item.title)}</a><span class="muted small">${item.series && item.watched ? `${item.watched} of ${item.total || '?'} episodes` : [TYPE[item.type], year(item)].filter(Boolean).join(', ')}</span></div></article>`;
}
/** The next thing to watch, as on the phone: its picture and one button. */
function leadCard(item) {
  const next = item.next;
  return `<section class="lead">${item.backdropUrl || item.posterUrl ? `<img src="${esc(item.backdropUrl || item.posterUrl)}" alt="">` : ''}<div class="body"><h2><a href="#/title/${item.id}">${esc(item.title)}</a></h2>
    <p class="muted">${next ? `${next.season ? `Season ${next.season}, episode ${next.number}` : `Episode ${next.number}`}${next.title ? `: ${esc(next.title)}` : ''}` : TYPE[item.type]}</p>
    ${item.series ? `<div class="meter" role="img" aria-label="${item.watched} of ${item.total || '?'} episodes seen"><i style="width:${item.total ? (item.watched / item.total) * 100 : 0}%"></i></div>` : ''}
    <button class="btn primary" data-do="watch" data-id="${item.id}" ${next ? `data-episode="${next.id}"` : ''}>Mark as seen</button></div></section>`;
}
function externalCard(item, dismiss) {
  picks.push(item);
  const index = picks.length - 1;
  return `<article class="card"><div class="poster">${image(item)}${item.score ? `<span class="tag">★ ${item.score.toFixed(1)}</span>` : ''}</div>
    <div><span class="name" title="${esc(item.title)}">${esc(item.title)}</span><span class="muted small">${item.reason ? esc(item.reason) : [TYPE[item.type], year(item)].filter(Boolean).join(', ')}</span></div>
    <div class="foot">${item.mediaId ? `<a class="btn sm" href="#/title/${item.mediaId}">In library</a>` : `<button class="btn sm" data-do="add" data-i="${index}">Add</button>${dismiss ? `<button class="btn sm quiet icon" data-do="dismiss" data-i="${index}" aria-label="Not for me: ${esc(item.title)}">✕</button>` : ''}`}</div></article>`;
}

const pages = {
  async ''() {
    const home = await api('home');
    if (home.empty) {
      return `<div class="head"><h1>Welcome to Seenly</h1></div>${empty('Your library is empty', 'Install the browser extension and just watch something: Seenly recognises the title, adds it and ticks the episode when you finish it. Or add titles yourself, or bring your library over from the phone app.',
        '<div class="btns"><a class="btn primary" href="#/settings">Set up the extension</a><a class="btn" href="#/discover">Find a title</a></div>')}<section style="margin-top:40px" id="recs"></section>`;
    }
    const upcoming = home.upcoming.length ? `<section><div class="row-head"><h2>Coming up</h2><a href="#/calendar">Calendar</a></div><div class="list">${home.upcoming.map((e) => `<a class="item" href="#/title/${e.mediaId}">${thumb(e.posterUrl)}<span class="grow"><b>${esc(e.title)}</b><br><span class="muted small">${episodeCode(e.season, e.number)}</span></span><span class="muted">${dayName(e.airDate)}</span></a>`).join('')}</div></section>` : '';
    const [lead, ...others] = home.continueWatching;
    return `${lead ? `<h1 class="skip">Home</h1>${leadCard(lead)}` : `<div class="head"><h1>Home</h1></div><section><p class="muted">Nothing in progress. Start something, or pick from what you planned.</p></section>`}
      ${others.length ? `<section><div class="row-head"><h2>Also watching</h2></div><div class="resume">${others.slice(0, 9).map((item) => `<article><a class="poster" href="#/title/${item.id}" aria-label="${esc(item.title)}">${image(item)}</a><div class="body"><a href="#/title/${item.id}"><b>${esc(item.title)}</b></a>${item.next ? `<span class="muted small">Next: ${episodeCode(item.next.season, item.next.number)}${item.next.title ? `, ${esc(item.next.title)}` : ''}</span><div class="meter"><i style="width:${item.total ? (item.watched / item.total) * 100 : 0}%"></i></div><button class="btn sm" data-do="watch" data-id="${item.id}" data-episode="${item.next.id}">Mark ${episodeCode(item.next.season, item.next.number)} as seen</button>` : `<span class="muted small">Started</span><button class="btn sm" data-do="watch" data-id="${item.id}">Mark as seen</button>`}</div></article>`).join('')}</div></section>` : ''}
      <section id="recs"></section>${upcoming}
      ${home.watchlist.length ? `<section><div class="row-head"><h2>Planned</h2><a href="#/library">Library</a></div><div class="strip">${home.watchlist.map(card).join('')}</div></section>` : ''}
      ${home.recent.length ? `<section><div class="row-head"><h2>Recently seen</h2><a href="#/activity">All activity</a></div><div class="list">${home.recent.slice(0, 6).map(historyRow).join('')}</div></section>` : ''}`;
  },

  async library() {
    const items = await api('library');
    pages.libraryItems = items;
    if (!items.length) return `<div class="head"><h1>Library</h1></div>${empty('Nothing here yet', 'Titles you add or watch with the extension show up here.', '<div class="btns"><a class="btn primary" href="#/discover">Find a title</a><button class="btn" data-do="manual">Add by hand</button></div>')}`;
    const f = state.library;
    const option = (value, name, current) => `<option value="${value}" ${current === value ? 'selected' : ''}>${name}</option>`;
    return `<div class="head"><h1>Library</h1><button class="btn" data-do="manual">Add by hand</button></div>
      <div class="head"><div class="tabs">${[['', 'All'], ...Object.entries(STATUS)].map(([key, name]) => `<button data-do="lib-status" data-value="${key}" aria-pressed="${f.status === key}">${name} <span class="num">${key ? items.filter((i) => i.status === key).length : items.length}</span></button>`).join('')}</div>
      <div class="btns"><input type="search" id="lib-q" placeholder="Search your library" aria-label="Search your library" value="${esc(f.q)}"><select id="lib-category" aria-label="Category">${option('', 'All categories', f.category)}${Object.entries(CATS).filter(([k]) => k !== 'OTHER').map(([k, n]) => option(k, n, f.category)).join('')}${option('FAV', 'Favourites', f.category)}</select>
      <select id="lib-sort" aria-label="Sort">${option('recent', 'Recently watched', f.sort)}${option('added', 'Recently added', f.sort)}${option('title', 'Title', f.sort)}${option('rating', 'Your rating', f.sort)}${option('year', 'Release date', f.sort)}</select></div></div><div id="lib-grid">${libraryGrid()}</div>`;
  },

  async discover() {
    const f = state.discover;
    return `<div class="head"><h1>Discover</h1><form id="search" class="btns" role="search"><input type="search" name="q" placeholder="Search anime, series, films" aria-label="Search titles" value="${esc(f.q)}"><button class="btn primary">Search</button></form></div>
      <div class="head"><div class="tabs">${[['all', 'Everything'], ['anime', 'Anime'], ['series', 'Series'], ['movie', 'Films']].map(([key, name]) => `<button data-do="kind" data-value="${key}" aria-pressed="${f.kind === key}">${name}</button>`).join('')}</div>${f.q ? `<button class="btn quiet" data-do="clear-search">Clear search</button>` : ''}</div>
      ${f.q ? '' : '<section id="recs"></section>'}<section><div class="row-head"><h2>${f.q ? `Results for “${esc(f.q)}”` : 'Popular now'}</h2></div><div id="results"><p class="muted">Loading titles…</p></div></section>`;
  },

  async title(id) {
    const item = await api(`title?id=${encodeURIComponent(id)}`);
    document.title = `${item.title} · Seenly`;
    const active = item.next?.season ?? item.seasons.filter((s) => s.number).at(-1)?.number;
    const facts = [TYPE[item.type], year(item), item.runtimeMinutes && `${item.runtimeMinutes} min${item.series ? ' per episode' : ''}`, item.studio, item.imdbRating && `IMDb ${item.imdbRating}`, !item.imdbRating && item.providerScore && `AniList ${item.providerScore.toFixed(1)}`, item.genres.join(', ')].filter(Boolean);
    const seasons = item.seasons.map((season) => {
      const watched = season.episodes.filter((e) => e.watched).length;
      return `<details class="season" data-season="${season.id}" ${season.number === active ? 'open' : ''}><summary>${season.number ? `Season ${season.number}` : 'Specials'}${season.title && season.number && season.title !== item.title ? `: ${esc(season.title)}` : ''} <span class="muted small num">${season.episodes.length ? `${watched} of ${season.episodes.length}` : 'No episodes announced yet'}</span></summary>
        <div class="eps">${season.episodes.map((e) => `<div class="ep"><button class="check" data-do="${e.watched ? 'unwatch' : 'watch'}" data-id="${item.id}" data-episode="${e.id}" aria-pressed="${Boolean(e.watched)}" aria-label="Episode ${e.number} seen"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3.500"><path d="m5 12 5 5 9-10"/></svg></button><div class="t"><span title="${esc(e.title ?? '')}">${e.number}. ${esc(e.title ?? `Episode ${e.number}`)}</span><span class="muted small">${e.watched ? `${ago(e.watched.at)}${e.watched.count > 1 ? `, ${e.watched.count} times` : ''}${e.watched.source.startsWith('auto:') ? ', automatic' : ''}` : e.airDate ? dayName(e.airDate) : ''}</span></div>${e.watched || !season.number ? '' : `<button class="btn sm quiet upto" data-do="up-to" data-id="${item.id}" data-episode="${e.id}">Up to here</button>`}</div>`).join('')}</div></details>`;
    }).join('');
    return `${item.backdropUrl ? `<div class="hero" style="background-image:url('${encodeURI(item.backdropUrl).replace(/['()]/g, encodeURIComponent)}')"></div>` : ''}
      <div class="title-head ${item.backdropUrl ? '' : 'flat'}"><div><div class="poster">${image(item)}</div></div><div class="info"><h1>${esc(item.title)}</h1><div class="facts">${facts.map((fact) => `<span>${esc(fact)}</span>`).join('')}</div>
        <div class="btns">${item.series ? (item.next ? `<button class="btn primary" data-do="watch" data-id="${item.id}" data-episode="${item.next.id}">Mark ${episodeCode(item.next.season, item.next.number)} as seen</button>` : '') : item.movieWatch ? `<button class="btn" data-do="unwatch" data-id="${item.id}">Mark as not seen</button>` : `<button class="btn primary" data-do="watch" data-id="${item.id}">Mark as seen</button>`}
          <select data-change="status" data-id="${item.id}" aria-label="Status">${Object.entries(STATUS).map(([k, n]) => `<option value="${k}" ${item.status === k ? 'selected' : ''}>${n}</option>`).join('')}</select>
          <select data-change="rating" data-id="${item.id}" aria-label="Your rating"><option value="">Not rated</option>${Array.from({ length: 21 }, (_, i) => 10 - i / 2).map((r) => `<option value="${r}" ${item.personalRating === r ? 'selected' : ''}>★ ${r}</option>`).join('')}</select>
          <button class="btn" data-do="favorite" data-id="${item.id}" data-on="${item.favorite}" aria-pressed="${item.favorite}">${item.favorite ? '♥ Favourite' : '♡ Favourite'}</button></div>
        ${item.series ? `<p class="muted">${item.watched} of ${item.total || '?'} episodes seen${item.browserSeconds ? `, ${duration(item.browserSeconds)} measured in the browser` : ''}</p>` : item.movieWatch ? `<p class="muted">Seen ${ago(item.movieWatch.at)}</p>` : ''}
        <p class="syn">${esc(item.synopsis ?? '')}</p></div></div>
      ${seasons ? `<section>${seasons}</section>` : ''}
      <section><h2 style="margin-bottom:10px">Your review</h2><textarea id="review" aria-label="Your review" placeholder="What did you think?">${esc(item.review ?? '')}</textarea><div class="btns" style="margin-top:10px"><button class="btn" data-do="review" data-id="${item.id}">Save review</button></div></section>
      <div class="btns">${item.links.length ? `<button class="btn quiet" data-do="refresh" data-id="${item.id}">Refresh details</button>` : ''}<button class="btn quiet danger" data-do="remove" data-id="${item.id}" data-title="${esc(item.title)}">Remove from library</button></div>`;
  },

  async stats() {
    const s = await api(`stats?days=${state.days}`);
    const t = s.totals;
    const daily = dailyChart(s.screen.daily);
    const hours = Math.round(t.minutes / 6) / 10;
    const none = '<p class="muted">No browser playback in this period.</p>';
    const change = s.screen.previousSeconds > 0 ? `, ${duration(Math.abs(s.screen.seconds - s.screen.previousSeconds))} ${s.screen.seconds >= s.screen.previousSeconds ? 'more' : 'less'} than the ${s.range} days before` : '';
    const figure = (value, label, big) => `<div class="figure ${big ? 'big' : ''}"><div class="v">${value}</div><div class="l">${label}</div></div>`;
    return `<div class="head"><h1>You</h1></div>
      <div class="figures">${figure(`${hours.toLocaleString()}h`, `finished in total${t.unknownRuntime ? `, plus ${t.unknownRuntime} with unknown length` : ''}`, true)}${figure(t.episodes.toLocaleString(), 'episodes')}${figure(t.movies.toLocaleString(), 'films')}${figure(t.completed.toLocaleString(), 'titles completed')}${figure(plural(t.currentStreak, 'day'), `streak, best is ${t.longestStreak}`)}${figure(t.averageRating === null ? '–' : t.averageRating.toFixed(1), 'average rating')}</div>
      <div class="head" style="margin-bottom:14px"><div><h2>Screen time in the browser</h2><p class="muted small">Measured by the extension while a video was really playing</p></div><div class="tabs">${[[7, '7 days'], [30, '30 days'], [90, '90 days'], [365, 'Year']].map(([days, name]) => `<button data-do="days" data-value="${days}" aria-pressed="${state.days === days}">${name}</button>`).join('')}</div></div>
      <div class="panels" style="margin-bottom:40px"><div class="panel wide"><header><div><h3>${duration(s.screen.seconds)} watched</h3><span class="muted small">Last ${s.range} days${change}</span></div>${daily.legend}</header>${s.screen.seconds ? daily.html : none}</div>
        <div class="panel"><header><h3>Most watched</h3></header>${s.screen.titles.length ? bars(s.screen.titles.map((x) => ({ ...x, value: x.seconds })), duration, (x) => x.mediaId && `#/title/${x.mediaId}`) : none}</div>
        <div class="panel"><header><h3>Where you watch</h3></header>${s.screen.sites.length ? bars(s.screen.sites, duration) : none}</div>
        <div class="panel"><header><h3>Time of day</h3></header>${s.screen.seconds ? hoursChart(s.screen.hours) : none}</div>
        <div class="panel"><header><h3>Hours finished per month</h3></header>${monthsChart(s.monthly)}</div></div>
      <div class="panels"><div class="panel wide"><header><h3>Episodes and films finished, last year</h3><div class="legend"><span>Less</span>${[0, 1, 2, 3, 4].map((i) => `<i style="background:var(--heat${i});width:13px;height:13px"></i>`).join('')}<span>More</span></div></header>${heatmap(s.activity, s.today)}</div>
        ${s.genres.length ? `<div class="panel wide"><header><h3>Genres you have watched</h3></header>${bars(s.genres, (n) => plural(n, 'title'))}</div>` : ''}</div>`;
  },

  async activity() {
    const data = await api('activity');
    pages.detections = new Map([...data.detections, ...data.review].map((d) => [d.id, d]));
    const tab = state.tab;
    let body;
    if (tab === 'review') body = data.review.length ? `<div class="list">${data.review.map(detectionRow).join('')}</div>` : empty('Nothing needs you', 'When Seenly is unsure what you watched, it asks here once and remembers the answer.');
    else if (tab === 'browser') body = data.detections.length ? `<div class="list">${data.detections.map(detectionRow).join('')}</div>` : empty('No playback seen yet', 'Install the extension and play a video for a few seconds.', '<a class="btn primary" href="#/settings">Set up the extension</a>');
    else body = data.history.length ? [...Map.groupBy(data.history, (e) => e.localDate)].map(([day, events]) => `<div class="day">${dayName(day)}</div><div class="list">${events.map(historyRow).join('')}</div>`).join('') : empty('No history yet', 'Finished episodes and films are listed here.');
    return `<div class="head"><h1>Activity</h1></div><div class="tabs" style="margin-bottom:18px">${[['review', `Needs you ${data.review.length || ''}`], ['history', 'Finished'], ['browser', 'Seen in the browser']].map(([key, name]) => `<button data-do="tab" data-value="${key}" aria-pressed="${tab === key}">${name}</button>`).join('')}</div>${body}`;
  },

  async calendar() {
    const rows = await api('calendar');
    const groups = Map.groupBy(rows, (row) => row.airDate);
    return `<div class="head"><h1>Calendar</h1></div>${rows.length ? [...groups].map(([day, list]) => `<div class="day">${dayName(day)}</div><div class="list">${list.map((e) => `<a class="item" href="#/title/${e.mediaId}">${thumb(e.posterUrl)}<span class="grow"><b>${esc(e.title)}</b><br><span class="muted small">${episodeCode(e.season, e.number)}${e.episodeTitle ? `, ${esc(e.episodeTitle)}` : ''}</span></span>${e.watched ? '<span class="pill">Seen</span>' : ''}</a>`).join('')}</div>`).join('') : empty('No episodes around now', 'Episodes of titles in your library appear here from a week back to six weeks ahead.')}`;
  },

  async settings() {
    const [s, status, phone] = await Promise.all([api('settings'), api('status'), api('phone')]);
    const last = status.last;
    return `<div class="head"><h1>Settings</h1></div><div class="settings">
      <section><h2>Browser extension</h2><p class="muted">${last ? `Connected. Last report ${ago(last.lastAt)} from ${esc(last.host)}.` : 'No report received yet.'}</p>
        <h3>Chrome, Edge, Brave, Opera</h3><ol><li>Open <code>chrome://extensions</code> and turn on Developer mode.</li><li>Choose “Load unpacked” and pick the <code>extension</code> folder inside the Seenly project.</li><li>Play a video. The Seenly button shows what it recognised.</li></ol>
        <h3>Firefox</h3><ol><li>Open <code>about:debugging#/runtime/this-firefox</code>.</li><li>Choose “Load Temporary Add-on” and pick <code>extension/manifest.json</code>.</li><li>If the Seenly button asks for access to websites, allow it. Firefox removes temporary add-ons when it closes, so load it again after a restart.</li></ol></section>
      <section><h2>Automatic tracking</h2><label class="check-field"><input type="checkbox" data-change="autoAdd" ${s.autoAdd ? 'checked' : ''}><span>Add recognised titles to the library<br><span class="muted small">When off, new titles wait under Activity until you confirm them.</span></span></label>
        <label class="field">Count as seen after<select data-change="threshold" style="width:fit-content">${[0.6, 0.7, 0.8, 0.9].map((v) => `<option value="${v}" ${s.threshold === v ? 'selected' : ''}>${v * 100}% actually played</option>`).join('')}</select><span class="muted small">Skipped parts do not count, so jumping to the end never finishes an episode.</span></label></section>
      ${phoneSection(phone)}
      <section><h2>Backup</h2><p class="muted">Uses the Android app’s backup format. Importing merges: it adds what is missing and never deletes.</p><div class="btns"><a class="btn" href="/api/export" download>Export library</a><label class="btn">Import backup<input type="file" id="import" accept=".json,application/json" hidden></label></div></section>
      <section><h2>Appearance</h2><div class="tabs">${['dark', 'light'].map((t) => `<button data-do="theme" data-value="${t}" aria-pressed="${document.documentElement.dataset.theme === t}">${t === 'dark' ? 'Dark' : 'Light'}</button>`).join('')}</div></section>
      <section><h2>Privacy</h2><p class="muted">Your library stays in <code>web/data/seenly.db</code> on this computer. Only title searches go out, to AniList and Cinemeta. While a phone is paired, finished titles also go to it, encrypted, over your own network. Private windows are not tracked.</p></section></div>`;
  },
};

function phoneSection(phone) {
  const intro = '<p class="muted">What you finish on this computer shows up in the Seenly app on your phone when both are on the same Wi-Fi.</p>';
  if (!phone.code) return `<section><h2>Phone</h2>${intro}<div class="btns"><button class="btn primary" data-do="pair">Pair my phone</button></div><p class="muted small">Windows may ask whether Node.js may use your network. Allow it on private networks.</p></section>`;
  return `<section><h2>Phone</h2>${intro}${phone.problem ? `<p class="error">${esc(phone.problem)}. Restart Seenly to try again.</p>` : ''}
    <p>${phone.last ? `Last synced ${ago(phone.last.at)} with ${esc(phone.last.phone)}.` : 'Waiting for your phone.'}</p>
    <ol><li>In the phone app, open You, then Sync with PC.</li><li>Type this code: <code style="font-size:18px;direction:ltr">${esc(phone.code)}</code></li></ol>
    <p class="muted small">Only share the code with your own phone. If the phone cannot find this computer, enter this address there: ${phone.addresses.map((a) => `<code>${esc(a)}</code>`).join(' or ') || 'no network found'}.</p>
    <div class="btns"><button class="btn quiet" data-do="unpair">Unpair</button></div></section>`;
}
const historyRow = (e) => `<a class="item" href="#/title/${e.mediaId}">${thumb(e.posterUrl)}<span class="grow"><b>${esc(e.title)}</b><br><span class="muted small">${[episodeCode(e.season, e.number), e.episodeTitle && esc(e.episodeTitle), e.eventType === 'REWATCH' && 'Rewatch'].filter(Boolean).join(', ') || TYPE[e.type]}</span></span>${e.source.startsWith('auto:') ? `<span class="pill auto" title="Tracked on ${esc(e.source.slice(5))}">Automatic</span>` : ''}<span class="muted small">${ago(e.completedAt)}</span></a>`;
function detectionRow(d) {
  const label = d.state === 'matched' ? `${esc(d.mediaTitle)} ${episodeCode(d.matchedSeason, d.matchedEpisode)}` : `${esc(d.title)} ${episodeCode(d.season, d.episode)}`;
  const status = d.playing ? 'Playing now' : d.completedAt ? 'Finished' : d.state === 'matched' ? `${Math.round(d.coverage * 100)}% watched` : { pending: 'Looking it up', review: 'Not sure what this is', other: 'Time only' }[d.state];
  return `<div class="item">${thumb(d.posterUrl)}<div class="grow"><b>${label}</b><br><span class="muted small">${esc(d.host)}, ${duration(d.seconds)}, ${ago(d.lastAt)}. ${status}</span></div><div class="btns">${d.state === 'other' ? '' : `<button class="btn sm ${d.state === 'review' ? 'primary' : ''}" data-do="match" data-id="${d.id}">${d.state === 'review' ? 'Choose title' : 'Wrong title?'}</button><button class="btn sm quiet" data-do="ignore" data-id="${d.id}">Not a title</button>`}${d.state === 'other' ? `<button class="btn sm quiet" data-do="match" data-id="${d.id}">Choose title</button><button class="btn sm quiet" data-do="forget" data-id="${d.id}">Delete</button>` : ''}</div></div>`;
}

function libraryGrid() {
  const f = state.library;
  const q = f.q.trim().toLowerCase();
  const list = pages.libraryItems.filter((i) => (!f.status || i.status === f.status) && (!f.category || (f.category === 'FAV' ? i.favorite : i.category === f.category))
    && (!q || [i.title, i.originalTitle, ...i.alternateTitles].some((name) => name?.toLowerCase().includes(q))));
  const by = { recent: (a, b) => (b.lastWatchedAt ?? 0) - (a.lastWatchedAt ?? 0) || b.addedAt - a.addedAt, added: (a, b) => b.addedAt - a.addedAt, title: (a, b) => a.title.localeCompare(b.title), rating: (a, b) => (b.personalRating ?? -1) - (a.personalRating ?? -1), year: (a, b) => (b.releaseDate ?? '').localeCompare(a.releaseDate ?? '') };
  list.sort(by[f.sort]);
  return list.length ? `<div class="grid">${list.map(card).join('')}</div>` : '<p class="muted">No titles match these filters.</p>';
}

async function loadRecommendations(id) {
  const slot = $('#recs');
  if (!slot) return;
  slot.innerHTML = '<div class="row-head"><h2>For you</h2></div><p class="muted">Finding titles…</p>';
  try {
    const data = await api('recommendations');
    if (id !== renderId || !slot.isConnected) return;
    slot.innerHTML = data.items.length ? `<div class="row-head"><h2>${data.personal ? 'For you' : 'Good places to start'}</h2></div><div class="strip">${data.items.slice(0, 24).map((item) => externalCard(item, true)).join('')}</div>` : '';
  } catch (error) { if (slot.isConnected) slot.innerHTML = `<div class="row-head"><h2>For you</h2></div><p class="muted">${esc(error.message)}</p>`; }
}
async function loadResults(id) {
  const slot = $('#results');
  if (!slot) return;
  try {
    const items = await api(`discover?kind=${state.discover.kind}&q=${encodeURIComponent(state.discover.q)}`);
    if (id !== renderId || !slot.isConnected) return;
    slot.innerHTML = items.length ? `<div class="grid">${items.map((item) => externalCard(item)).join('')}</div>` : empty('No results', 'Try the original title, or add it by hand.', '<button class="btn" data-do="manual">Add by hand</button>');
  } catch (error) { slot.innerHTML = `<p class="error">${esc(error.message)}</p>`; }
}

async function render({ keep = false } = {}) {
  const id = (renderId += 1);
  const [route, arg] = location.hash.slice(2).split('/').map(decodeURIComponent);
  const scroll = scrollY;
  const recs = keep ? $('#recs') : null;
  const results = keep ? $('#results') : null;
  const open = keep ? new Map([...main.querySelectorAll('details[data-season]')].map((d) => [d.dataset.season, d.open])) : null;
  drawNav();
  document.title = `${NAV.find(([path]) => path === route)?.[2] ?? 'Title'} · Seenly`;
  try {
    const page = ['', 'library', 'discover', 'title', 'stats', 'activity', 'calendar', 'settings'].includes(route) ? pages[route] : null;
    const html = page ? await page(arg) : empty('Page not found', 'That address does not exist.', '<a class="btn" href="#/">Go home</a>');
    if (id !== renderId) return;
    if (!keep) picks = [];
    main.innerHTML = html;
    open?.forEach((value, key) => { const node = main.querySelector(`details[data-season="${key}"]`); if (node) node.open = value; });
    if (recs?.childElementCount && $('#recs')) $('#recs').replaceWith(recs); else loadRecommendations(id);
    if (results?.childElementCount && $('#results')) $('#results').replaceWith(results); else loadResults(id);
    scrollTo(0, keep ? scroll : 0);
  } catch (error) {
    if (id === renderId) main.innerHTML = `<div class="empty"><h2>Could not load this page</h2><p>${esc(error.message)}</p><button class="btn" data-do="reload">Try again</button></div>`;
  }
}

function openDialog(html) { dialog.innerHTML = html; if (!dialog.open) dialog.showModal(); }
function manualDialog() {
  openDialog(`<h2>Add by hand</h2><form id="manual" class="fields"><label class="field">Title<input name="title" required maxlength="300"></label><label class="field">Type<select name="type">${Object.entries(TYPE).map(([k, n]) => `<option value="${k}">${n}</option>`).join('')}</select></label><label class="field">Episodes<input name="totalEpisodes" type="number" min="0" max="5000" placeholder="Leave empty for a film"></label><label class="field">Minutes per episode or film<input name="runtimeMinutes" type="number" min="0" max="1000"></label><div class="btns"><button class="btn primary">Add title</button><button type="button" class="btn quiet" data-do="close">Cancel</button></div></form>`);
}
function matchDialog(d) {
  openDialog(`<h2>What was this?</h2><p class="muted small">The page said “${esc(d.rawTitle)}”</p><form id="match-search" data-id="${d.id}" class="fields" style="margin-top:14px"><div class="btns"><input type="search" name="q" value="${esc(d.title)}" aria-label="Search titles"><button class="btn">Search</button></div><div class="btns"><label>Season <input type="number" id="m-season" min="1" style="width:80px" value="${d.season ?? ''}"></label><label>Episode <input type="number" id="m-episode" min="1" style="width:90px" value="${d.episode ?? ''}"></label></div></form><div id="match-list" style="margin-top:12px">${matchList(d.suggestions, d.id)}</div><p id="match-error" class="error" role="alert"></p><button class="btn quiet" data-do="close">Cancel</button>`);
}
const matchList = (items, id) => { pages.matchItems = items; return items.map((item, i) => `<button class="pick" data-do="pick" data-id="${id}" data-i="${i}">${item.posterUrl ? `<img src="${esc(item.posterUrl)}" alt="">` : ''}<span><b>${esc(item.title)}</b><br><span class="muted small">${[TYPE[item.type], item.year ?? year(item)].filter(Boolean).join(', ')}</span></span></button>`).join('') || '<p class="muted">Search for the right title above.</p>'; };

const actions = {
  reload: () => render(), manual: manualDialog, close: () => dialog.close(),
  async watch(d) { await api('watch', { id: +d.id, episodeId: d.episode ? +d.episode : null }); toast('Marked as seen'); },
  async unwatch(d) { await api('unwatch', { id: +d.id, episodeId: d.episode ? +d.episode : null }); toast('Marked as not seen'); },
  async 'up-to'(d) { await api('watch-up-to', { id: +d.id, episodeId: +d.episode }); toast('Marked everything up to here'); },
  async favorite(d) { await api('edit', { id: +d.id, favorite: d.on !== 'true' }); },
  async review(d) { await api('edit', { id: +d.id, review: $('#review').value }); toast('Review saved'); },
  async refresh(d) { await api('refresh', { id: +d.id }); toast('Details refreshed'); },
  remove(d) { openDialog(`<h2>Remove ${esc(d.title)}?</h2><p class="muted">This deletes its watch history, rating and review. It cannot be undone.</p><div class="btns" style="margin-top:18px"><button class="btn danger" data-do="remove-yes" data-id="${d.id}">Remove</button><button class="btn quiet" data-do="close">Keep it</button></div>`); return false; },
  async 'remove-yes'(d) { await api('remove', { id: +d.id }); dialog.close(); toast('Removed'); location.hash = '#/library'; },
  async add(d, button) {
    const item = picks[d.i];
    const { id } = await api('add', { provider: item.provider, externalId: item.externalId });
    item.mediaId = id;
    button.closest('.foot').innerHTML = `<a class="btn sm" href="#/title/${id}">In library</a>`;
    toast(`${item.title} is in Planned`);
    return false;
  },
  async dismiss(d, button) { const item = picks[d.i]; await api('dismiss', { provider: item.provider, externalId: item.externalId }); button.closest('.card').remove(); return false; },
  'lib-status'(d) { state.library.status = d.value; }, kind(d) { state.discover.kind = d.value; render(); return false; }, 'clear-search'() { state.discover.q = ''; render(); return false; },
  days(d) { state.days = +d.value; }, tab(d) { state.tab = d.value; },
  theme(d) { document.documentElement.dataset.theme = d.value; localStorage.setItem('theme', d.value); },
  match(d) { matchDialog(pages.detections.get(+d.id)); return false; },
  async pick(d) {
    const item = pages.matchItems[d.i];
    try { await api('match', { id: +d.id, provider: item.provider, externalId: item.externalId, season: $('#m-season').value, episode: $('#m-episode').value }); } catch (error) { $('#match-error').textContent = error.message; return false; }
    dialog.close(); toast(`Got it. Seenly will remember ${item.title}`);
  },
  async ignore(d) { await api('ignore', { id: +d.id }); toast('Only the time is kept'); },
  async pair() { await api('phone', { on: true }); },
  async unpair() { await api('phone', { on: false }); toast('Phone unpaired'); },
  async forget(d) { await api('forget', { id: +d.id }); },
};
document.addEventListener('click', async (event) => {
  const button = event.target.closest('[data-do]');
  if (!button) return;
  event.preventDefault();
  button.disabled = true;
  try { if (await actions[button.dataset.do](button.dataset, button) !== false) await render({ keep: true }); } catch (error) { toast(error.message); } finally { button.disabled = false; }
});
document.addEventListener('change', async (event) => {
  const node = event.target;
  try {
    if (node.id === 'lib-category' || node.id === 'lib-sort') { state.library[node.id.slice(4)] = node.value; $('#lib-grid').innerHTML = libraryGrid(); return; }
    if (node.id === 'import') { const added = await api('import', JSON.parse(await node.files[0].text())); toast(`Imported ${plural(added.titles, 'title')} and ${plural(added.events, 'viewing')}`); await render(); return; }
    const kind = node.dataset.change;
    if (!kind) return;
    if (kind === 'status') await api('set-status', { id: +node.dataset.id, status: node.value });
    if (kind === 'rating') await api('edit', { id: +node.dataset.id, personalRating: node.value === '' ? null : +node.value });
    if (kind === 'autoAdd') await api('settings', { autoAdd: node.checked });
    if (kind === 'threshold') await api('settings', { threshold: +node.value });
    toast('Saved');
    if (kind === 'status') await render({ keep: true });
  } catch (error) { toast(error instanceof SyntaxError ? 'That file is not a Seenly backup' : error.message); }
});
document.addEventListener('input', (event) => { if (event.target.id === 'lib-q') { state.library.q = event.target.value; $('#lib-grid').innerHTML = libraryGrid(); } });
document.addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = event.target;
  const data = Object.fromEntries(new FormData(form));
  try {
    if (form.id === 'search') { state.discover.q = data.q.trim(); await render(); }
    if (form.id === 'manual') { const { id } = await api('manual', data); dialog.close(); location.hash = `#/title/${id}`; }
    if (form.id === 'match-search') { $('#match-list').innerHTML = '<p class="muted">Searching…</p>'; $('#match-list').innerHTML = matchList((await api(`discover?kind=all&q=${encodeURIComponent(data.q)}`)).slice(0, 12), form.dataset.id); }
  } catch (error) { toast(error.message); }
});
document.addEventListener('error', (event) => { if (event.target.matches?.('.poster img')) event.target.remove(); }, true);

/** Sidebar "now watching" and quiet refresh when the extension changes something. */
async function poll() {
  if (document.hidden) return;
  let data;
  try { data = await api('now'); } catch { $('#live').innerHTML = '<div class="now"><span class="state"><i class="dot"></i>Seenly is not running</span></div>'; return; }
  if (reviewCount !== data.review) { reviewCount = data.review; drawNav(); }
  const now = data.now[0];
  $('#live').innerHTML = now ? `<div class="now"><span class="state"><i class="dot on"></i>Watching now</span><b>${esc(now.mediaTitle ?? now.title)} ${now.mediaTitle ? episodeCode(now.matchedSeason, now.matchedEpisode) : episodeCode(now.season, now.episode)}</b>${now.duration ? `<div class="meter" style="margin:0"><i style="width:${now.coverage * 100}%"></i></div>` : ''}<span class="muted">${now.completedAt ? 'Finished' : now.duration ? `${Math.round(now.coverage * 100)}% watched` : 'Live'} on ${esc(now.host)}</span></div>`
    : `<div class="now"><span class="state"><i class="dot"></i>${data.connected ? 'Nothing playing' : '<a href="#/settings">Set up the extension</a>'}</span></div>`;
  const changed = revision && data.revision !== revision;
  revision = data.revision;
  const busy = dialog.open || ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName) || $('details.table[open]');
  if (changed && !busy && /^#?\/?(?:$|activity|stats|title)/.test(location.hash.replace('#/', '')) && !location.hash.includes('settings')) render({ keep: true });
}
addEventListener('hashchange', () => { dialog.close(); render(); main.focus({ preventScroll: true }); });
addEventListener('visibilitychange', poll);
document.documentElement.dataset.theme = localStorage.getItem('theme') ?? 'dark';
tooltips();
render();
poll();
setInterval(poll, 5000);

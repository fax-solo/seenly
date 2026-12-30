/**
 * Runs in every frame. The frame that holds the video measures playback; the top
 * frame describes the page (players often sit in an iframe that knows no title).
 */
(() => {
  const api = globalThis.browser ?? globalThis.chrome;
  const TICK = 1000;
  const REPORT_EVERY = 15;
  const BUCKET = 5;
  const text = (selector, root = document) => root.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim() || null;

  // ---- Page description (top frame) ----

  const ADAPTERS = [
    [/(^|\.)netflix\.com$/, () => {
      const box = document.querySelector('[data-uia="video-title"]');
      if (!box) return null;
      const series = text('h4', box);
      if (!series) return { title: box.textContent.trim(), kind: 'movie' };
      const rest = [...box.querySelectorAll('span')].map((span) => span.textContent.trim()).join(' ');
      return { series, title: rest, season: rest.match(/S(\d+)/)?.[1], episode: rest.match(/E(?:p\.?\s*)?(\d+)/)?.[1], kind: 'episode' };
    }],
    [/(^|\.)(primevideo\.com|amazon\.[a-z.]+)$/, () => titled('.atvwebplayersdk-title-text', '.atvwebplayersdk-subtitle-text')],
    [/(^|\.)disneyplus\.com$/, () => titled('.title-field', '.subtitle-field')],
    [/(^|\.)crunchyroll\.com$/, () => titled('.show-title-link', 'h1.title, h1')],
  ];
  function titled(main, sub) {
    const name = text(main);
    const detail = text(sub) ?? '';
    if (!name) return null;
    const episode = detail.match(/(?:\bE|Ep(?:isode|\.)?\s*)(\d+)/i)?.[1];
    return episode ? { series: name, title: detail, season: detail.match(/(?:\bS|Season\s*)(\d+)/i)?.[1], episode, kind: 'episode' } : { title: name };
  }

  function structuredData() {
    const found = [];
    const walk = (node, depth) => {
      if (!node || typeof node !== 'object' || depth > 4) return;
      if (Array.isArray(node)) { node.forEach((child) => walk(child, depth + 1)); return; }
      const types = [node['@type']].flat();
      const name = typeof node.name === 'string' ? node.name : null;
      if (types.includes('TVEpisode') || types.includes('Episode')) {
        found.push({ source: 'jsonld', kind: 'episode', title: name, url: node.url ?? node['@id'], episode: node.episodeNumber,
          series: node.partOfSeries?.name ?? node.partOfSeason?.partOfSeries?.name ?? node.partOfSeason?.name ?? null, season: node.partOfSeason?.seasonNumber });
      } else if (types.includes('Movie') && name) found.push({ source: 'jsonld', kind: 'movie', title: name, url: node.url ?? node['@id'] });
      for (const key of ['@graph', 'mainEntity', 'video']) walk(node[key], depth + 1);
    };
    for (const script of document.querySelectorAll('script[type="application/ld+json"]')) {
      try { walk(JSON.parse(script.textContent), 0); } catch { /* malformed on the site's side */ }
    }
    if (found.length === 1) return found[0];
    return found.find((item) => { try { return new URL(item.url, location.href).pathname === location.pathname; } catch { return false; } }) ?? null;
  }

  // Single-page apps change the address but often leave old tags behind.
  let pageUrl = location.href;
  let staleTags = null;
  let adapterCache = null;
  const tags = () => JSON.stringify([structuredData(), document.querySelector('meta[property="og:title"]')?.content ?? null]);
  let lastTags = window === top ? tags() : null;
  function describe() {
    if (location.href !== pageUrl) { pageUrl = location.href; staleTags = lastTags; adapterCache = null; }
    const current = tags();
    lastTags = current;
    const fresh = current !== staleTags;
    const out = [];
    const host = location.hostname;
    const adapter = ADAPTERS.find(([pattern]) => pattern.test(host))?.[1]();
    if (adapter) adapterCache = { source: 'adapter', ...adapter }; // player titles vanish with the controls
    if (adapterCache) out.push(adapterCache);
    if (fresh) { const item = structuredData(); if (item) out.push(item); }
    out.push({ source: 'document', title: document.title });
    const og = document.querySelector('meta[property="og:title"]')?.content;
    if (og && fresh) out.push({ source: 'og', title: og });
    const session = navigator.mediaSession?.metadata?.title;
    if (session) out.push({ source: 'mediaSession', title: session });
    const heading = text('h1');
    if (heading && heading.length < 200) out.push({ source: 'h1', title: heading });
    return { host, path: location.pathname, candidates: out.map(({ url, ...item }) => item) };
  }

  if (window === top) {
    api.runtime.onMessage.addListener((message, sender, reply) => {
      if (message?.type === 'describe') reply(describe());
    });
  }

  // ---- Playback measurement (whichever frame has the video) ----

  let current = null;
  let shadowRoots = [];
  let ticks = 0;

  function videos() {
    const list = [...document.querySelectorAll('video')];
    if (list.length || document.readyState === 'loading') return list;
    if (ticks % 5 === 0) {
      const open = (node) => node.shadowRoot ?? globalThis.chrome?.dom?.openOrClosedShadowRoot?.(node) ?? node.openOrClosedShadowRoot ?? null;
      shadowRoots = [...document.querySelectorAll('*')].filter((node) => node.localName.includes('-')).map(open).filter(Boolean);
    }
    return shadowRoots.flatMap((root) => [...root.querySelectorAll('video')]);
  }

  /** Leaves out previews, looping backgrounds and short ads. */
  function counts(video) {
    if (video.readyState < 1 || !(video.duration >= 60)) return false;
    if (document.pictureInPictureElement === video) return true;
    const box = video.getBoundingClientRect();
    if (box.width < 200 || box.height < 110) return false;
    if (video.muted && (video.loop || document.hidden || box.width * box.height < innerWidth * innerHeight * 0.3)) return false;
    return true;
  }

  function begin(video) {
    current = { video, instance: crypto.randomUUID(), url: location.href, duration: video.duration, buckets: new Set(), seconds: 0,
      time: video.currentTime, clock: performance.now(), sinceReport: 0, playing: false };
  }

  function sample() {
    const { video } = current;
    const clock = performance.now();
    const elapsed = (clock - current.clock) / 1000;
    const moved = video.currentTime - current.time;
    const rate = video.playbackRate || 1;
    // Only smooth forward playback counts; a seek moves further than time allows.
    if (moved > 0 && moved <= elapsed * rate * 1.25 + 1.5) {
      current.seconds += Math.min(elapsed, moved / rate);
      for (let b = Math.floor(current.time / BUCKET); b <= Math.floor(video.currentTime / BUCKET); b += 1) current.buckets.add(b);
    }
    current.time = video.currentTime;
    current.clock = clock;
  }

  function ranges(set) {
    const out = [];
    for (const b of [...set].sort((a, c) => a - c)) {
      if (out.length && out.at(-1)[1] === b) out.at(-1)[1] = b + 1; else out.push([b, b + 1]);
    }
    return out;
  }

  function report(playing) {
    if (!current || (current.seconds < 0.5 && playing === current.playing)) return;
    const message = {
      type: 'beat', id: crypto.randomUUID(), instance: current.instance, at: Date.now(), seconds: Math.round(current.seconds * 10) / 10,
      duration: Number.isFinite(current.duration) ? current.duration : null, position: current.time, playing, ranges: ranges(current.buckets),
      stale: location.href !== current.url, frameTitle: window === top ? null : document.title,
    };
    current.seconds = 0;
    current.sinceReport = 0;
    current.playing = playing;
    try { api.runtime.sendMessage(message)?.catch?.(() => {}); } catch { clearInterval(timer); } // extension was reloaded
  }
  const finish = () => { if (current) { report(false); current = null; } };

  function tick() {
    ticks += 1;
    const list = videos();
    if (current) {
      const { video } = current;
      const swapped = Math.abs((video.duration || 0) - current.duration) > 2 && Number.isFinite(current.duration);
      const restarted = location.href !== current.url && video.currentTime < current.time - 30;
      if (!video.isConnected || swapped || restarted) finish();
    }
    const active = list.filter((video) => !video.paused && !video.ended && counts(video))
      .sort((a, b) => b.clientWidth * b.clientHeight - a.clientWidth * a.clientHeight)[0];
    if (active && current?.video !== active) { finish(); begin(active); }
    if (!current) return;
    sample();
    current.sinceReport += 1;
    const playing = current.video === active;
    // Say so quickly when playback starts, resumes or stops; then every 15 seconds.
    const changed = playing !== current.playing && (!playing || current.sinceReport >= 2);
    if (changed || current.sinceReport >= REPORT_EVERY) report(playing);
  }

  // A new source in the same element is a new episode or an ad break.
  document.addEventListener('emptied', (event) => { if (event.target === current?.video) finish(); }, true);
  document.addEventListener('seeking', (event) => { if (event.target === current?.video) { current.time = event.target.currentTime; current.clock = performance.now(); } }, true);
  for (const name of ['pause', 'ended']) document.addEventListener(name, (event) => { if (event.target === current?.video) { sample(); report(false); } }, true);
  addEventListener('pagehide', () => { if (current) sample(); finish(); });
  const timer = setInterval(tick, TICK);
})();

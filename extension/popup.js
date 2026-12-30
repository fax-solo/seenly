const api = globalThis.browser ?? globalThis.chrome;
const SERVER = 'http://127.0.0.1:4747';
const $ = (id) => document.getElementById(id);
const line = (text, className) => { const p = document.createElement('p'); p.textContent = text; if (className) p.className = className; return p; };

async function refresh() {
  const box = $('now');
  try {
    const { last, review } = await (await fetch(`${SERVER}/api/status`)).json();
    const paused = last && !last.playing && Date.now() - last.lastAt < 30 * 60_000;
    if (!last?.playing && !paused) {
      box.replaceChildren(line('Nothing playing'), line(review ? `${review} waiting for you in Activity` : 'Play a video and it shows up here.', 'muted'));
      return;
    }
    const part = last.mediaTitle ? [last.matchedSeason && `S${last.matchedSeason}`, last.matchedEpisode && `E${last.matchedEpisode}`] : [last.season && `S${last.season}`, last.episode && `E${last.episode}`];
    const name = line([last.mediaTitle ?? last.title, ...part].filter(Boolean).join(' '));
    name.style.fontWeight = '600';
    const status = last.completedAt ? 'Marked as seen' : { matched: `${Math.round(last.coverage * 100)}% watched`, pending: 'Looking it up', review: 'Not sure what this is. Choose it in the app.', other: 'Counting time only' }[last.state];
    const meter = document.createElement('div'); meter.className = 'meter';
    const fill = document.createElement('i'); fill.style.width = `${last.coverage * 100}%`; meter.append(fill);
    box.replaceChildren(name, ...(last.duration ? [meter] : []), line(paused ? `Paused. ${status}` : status, 'muted'));
  } catch {
    const { queue } = await api.storage.local.get({ queue: [] });
    box.replaceChildren(line('The Seenly app is not running'), line(queue.length ? 'What you watch is saved here and sent once it starts.' : 'Start it with “node server.js” in the web folder.', 'muted'));
  }
}

(async () => {
  const stored = await api.storage.local.get({ paused: false, ignored: [] });
  $('tracking').checked = !stored.paused;
  $('tracking').addEventListener('change', (event) => api.storage.local.set({ paused: !event.target.checked }));
  $('open').addEventListener('click', () => { api.tabs.create({ url: 'http://localhost:4747/' }); window.close(); });
  const everywhere = { origins: ['<all_urls>'] };
  $('access').hidden = await api.permissions.contains(everywhere);
  $('grant').addEventListener('click', async () => { $('access').hidden = await api.permissions.request(everywhere); });
  const [tab] = await api.tabs.query({ active: true, currentWindow: true });
  if (/^https?:/.test(tab?.url ?? '')) {
    const host = new URL(tab.url).hostname.toLowerCase().replace(/^www\./, '');
    $('site-row').hidden = false;
    $('host').textContent = host;
    $('site').checked = !stored.ignored.includes(host);
    $('site').addEventListener('change', async (event) => {
      const { ignored } = await api.storage.local.get({ ignored: [] });
      await api.storage.local.set({ ignored: event.target.checked ? ignored.filter((item) => item !== host) : [...new Set([...ignored, host])] });
    });
  }
  api.runtime.sendMessage({ type: 'flush' }).catch(() => {});
  await refresh();
  setInterval(refresh, 3000);
})();

import { CATS, duration, esc } from './format.js';

const niceMax = (value, steps) => steps.find((step) => step >= value) ?? Math.ceil(value / steps.at(-1)) * steps.at(-1);
/** Drawn close to its real size so labels stay readable on phones. */
const wide = () => (innerWidth < 860 ? Math.max(300, innerWidth - 70) : 960);
const half = () => (innerWidth < 860 ? wide() : 470);
const HOURS = [0.25, 0.5, 1, 2, 4, 6, 8, 12, 16, 24, 40, 80, 160];
const axis = (hours) => (hours === 0 ? '0' : hours < 1 ? `${Math.round(hours * 60)}m` : `${Number(hours.toFixed(1))}h`);

function frame({ width = 960, height = 250, max, format }) {
  const left = 42;
  const bottom = 26;
  const plot = height - bottom - 8;
  const y = (value) => 8 + plot - (value / max) * plot;
  const grid = [0, 0.5, 1].map((part) => `<line class="grid-line" x1="${left}" x2="${width}" y1="${y(max * part)}" y2="${y(max * part)}"/><text x="${left - 8}" y="${y(max * part) + 4}" text-anchor="end">${format(max * part)}</text>`).join('');
  return { left, width, height, plot, y, grid };
}
/** Square at the baseline, rounded at the data end. */
const column = (x, y, w, h, color, round) => {
  const r = round ? Math.min(4, w / 2, h) : 0;
  return `<path d="M${x} ${y + h}V${y + r}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}V${y + h}Z" fill="${color}"/>`;
};

export function columns({ rows, max, format = axis, label, name, every = 1, width = 960, height }) {
  const f = frame({ width, height, max, format });
  const band = (f.width - f.left) / rows.length;
  const w = Math.max(2, Math.min(24, band * 0.7));
  const body = rows.map((row, index) => {
    const x = f.left + band * index + (band - w) / 2;
    let base = f.y(0);
    const parts = row.parts.filter((part) => part.value > 0);
    const marks = parts.map((part, i) => {
      const h = (part.value / max) * f.plot;
      base -= h;
      const gap = i ? 2 : 0; // surface gap between stacked segments
      return h > gap ? column(x, base, w, Math.max(1, h - gap), part.color, i === parts.length - 1) : '';
    }).join('');
    return `<g tabindex="0" role="img" aria-label="${esc(row.tip.replace(/\n/g, ', '))}" data-tip="${esc(row.tip)}"><rect class="hit" x="${f.left + band * index}" y="8" width="${band}" height="${f.plot}"/>${marks}</g>${index % every === 0 ? `<text x="${x + w / 2}" y="${f.height - 7}" text-anchor="middle">${esc(row.label)}</text>` : ''}`;
  }).join('');
  return `<svg class="chart" viewBox="0 0 ${f.width} ${f.height}" role="group" aria-label="${esc(name)}">${f.grid}${body}</svg>`;
}

export const table = (head, rows) => `<details class="table"><summary>Show as table</summary><div class="scroll"><table><thead><tr>${head.map((cell) => `<th>${esc(cell)}</th>`).join('')}</tr></thead><tbody>${rows.map((row) => `<tr>${row.map((cell) => `<td>${esc(cell)}</td>`).join('')}</tr>`).join('')}</tbody></table></div></details>`;

const day = (iso, options) => new Date(`${iso}T12:00:00`).toLocaleDateString(undefined, options);

export function dailyChart(daily) {
  // A year of single days is unreadable; show weeks instead.
  const weekly = daily.length > 100;
  const groups = weekly ? daily.reduce((out, row, i) => { (out[Math.floor(i / 7)] ??= []).push(row); return out; }, []) : daily.map((row) => [row]);
  const used = Object.keys(CATS).filter((cat) => daily.some((row) => row[cat] > 0));
  const rows = groups.map((group) => {
    const parts = used.map((cat) => ({ cat, value: group.reduce((sum, row) => sum + row[cat], 0) / 3600, color: `var(--${cat})` }));
    const total = parts.reduce((sum, part) => sum + part.value, 0);
    const title = weekly ? `Week of ${day(group[0].day, { day: 'numeric', month: 'short' })}` : day(group[0].day, { weekday: 'long', day: 'numeric', month: 'short' });
    return { parts, total, label: day(group[0].day, daily.length <= 7 ? { weekday: 'short' } : { day: 'numeric', month: 'short' }), title,
      tip: `${title}\n${duration(total * 3600)}${parts.filter((p) => p.value > 0).map((p) => `\n${CATS[p.cat]}: ${duration(p.value * 3600)}`).join('')}` };
  });
  const max = niceMax(Math.max(0.25, ...rows.map((row) => row.total)), HOURS);
  const legend = used.length > 1 ? `<div class="legend">${used.map((cat) => `<span><i style="background:var(--${cat})"></i>${CATS[cat]}</span>`).join('')}</div>` : '';
  return { legend, html: columns({ rows, max, name: 'Time watched', width: wide(), height: 250, every: Math.ceil(rows.length / (innerWidth < 860 ? 5 : 10)) })
    + table([weekly ? 'Week' : 'Day', ...used.map((cat) => CATS[cat]), 'Total'], rows.filter((row) => row.total > 0).map((row) => [row.title, ...row.parts.map((p) => duration(p.value * 3600)), duration(row.total * 3600)])) };
}

export function hoursChart(hours) {
  const clock = (hour) => new Date(2020, 0, 1, hour).toLocaleTimeString(undefined, { hour: 'numeric' });
  const rows = hours.map((seconds, hour) => ({ label: clock(hour), parts: [{ value: seconds / 3600, color: 'var(--ANIME)' }], tip: `${clock(hour)}\n${duration(seconds)}` }));
  return columns({ rows, max: niceMax(Math.max(0.25, ...hours.map((s) => s / 3600)), HOURS), name: 'Time watched by hour of day', width: half(), height: 210, every: 4 })
    + table(['Hour', 'Watched'], hours.map((s, h) => [clock(h), duration(s)]).filter((_, h) => hours[h] > 0));
}

export function monthsChart(monthly) {
  const name = (key, long) => day(`${key}-01`, long ? { month: 'long', year: 'numeric' } : { month: 'short' });
  const rows = monthly.map((m) => ({ label: name(m.month), parts: [{ value: m.minutes / 60, color: 'var(--ANIME)' }], tip: `${name(m.month, true)}\n${duration(m.minutes * 60)}\n${m.episodes} episodes, ${m.movies} films` }));
  return columns({ rows, max: niceMax(Math.max(1, ...monthly.map((m) => m.minutes / 60)), HOURS), name: 'Hours finished per month', width: half(), height: 210, every: innerWidth < 860 ? 2 : 1 })
    + table(['Month', 'Hours', 'Episodes', 'Films'], monthly.map((m) => [name(m.month, true), duration(m.minutes * 60), m.episodes, m.movies]));
}

export const bars = (items, format, link) => {
  const max = Math.max(1, ...items.map((item) => item.value));
  return `<div class="hbars">${items.map((item) => `<div class="hbar"><span class="n" title="${esc(item.name)}">${link?.(item) ? `<a href="${link(item)}">${esc(item.name)}</a>` : esc(item.name)}</span><span><div class="b" style="width:${(item.value / max) * 100}%"></div></span><span class="num muted">${esc(format(item.value))}</span></div>`).join('')}</div>`;
};

export function heatmap(activity, today) {
  const size = 13;
  const step = 16;
  const end = new Date(`${today}T12:00:00`);
  const start = new Date(end);
  start.setDate(start.getDate() - 364 - ((end.getDay() + 6) % 7)); // Monday start, like the phone app
  start.setDate(start.getDate() - ((start.getDay() + 6) % 7));
  let cells = '';
  let months = '';
  let last = -1;
  let labelled = -9;
  let column = 0;
  for (const date = new Date(start); date <= end; date.setDate(date.getDate() + 1)) {
    const row = (date.getDay() + 6) % 7;
    const key = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
    const count = activity[key] ?? 0;
    if (row === 0 && date.getMonth() !== last) {
      last = date.getMonth();
      if (column - labelled >= 3) { months += `<text x="${column * step + 30}" y="10">${date.toLocaleDateString(undefined, { month: 'short' })}</text>`; labelled = column; }
    }
    const level = count === 0 ? 0 : count < 2 ? 1 : count < 4 ? 2 : count < 7 ? 3 : 4;
    cells += `<rect x="${column * step + 30}" y="${row * step + 18}" width="${size}" height="${size}" rx="3" fill="var(--heat${level})" data-tip="${esc(day(key, { weekday: 'long', day: 'numeric', month: 'long' }))}\n${count === 0 ? 'Nothing finished' : `${count} finished`}"/>`;
    if (row === 6) column += 1;
  }
  const names = [0, 2, 4].map((i) => `<text x="0" y="${i * step + 29}">${new Date(2024, 0, 1 + i).toLocaleDateString(undefined, { weekday: 'short' })}</text>`).join('');
  const w = 54 * step + 34;
  return `<div class="scroll"><svg class="chart" style="min-width:760px" viewBox="0 0 ${w} ${7 * step + 18}" role="img" aria-label="Episodes and films finished per day over the last year">${months}${names}${cells}</svg></div>`
    + table(['Day', 'Finished'], Object.entries(activity).sort(([a], [b]) => b.localeCompare(a)).slice(0, 60));
}

export function tooltips() {
  let tip = null;
  const hide = () => { tip?.remove(); tip = null; };
  const show = (target, x, y) => {
    if (!tip) { tip = document.createElement('div'); tip.className = 'tip'; document.body.append(tip); }
    tip.textContent = target.dataset.tip;
    const box = tip.getBoundingClientRect();
    tip.style.left = `${Math.max(8, Math.min(innerWidth - box.width - 8, x + 14))}px`;
    tip.style.top = `${Math.max(8, y - box.height - 12)}px`;
  };
  addEventListener('pointermove', (event) => { const target = event.target.closest?.('[data-tip]'); if (target) show(target, event.clientX, event.clientY); else hide(); });
  addEventListener('focusin', (event) => { const target = event.target.closest?.('[data-tip]'); if (target) { const box = target.getBoundingClientRect(); show(target, box.left, box.top + 40); } else hide(); });
  addEventListener('hashchange', hide);
}

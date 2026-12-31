// Shows the real Seenly app, running in simulated Android, at http://localhost:4750.
//   node livephone/start.mjs
// It rebuilds and swaps in the new version whenever the app's code changes.
import { spawn } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { copyFileSync, cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, utimesSync, watch, writeFileSync } from 'node:fs';
import { readdir } from 'node:fs/promises';
import http from 'node:http';
import net from 'node:net';
import { homedir } from 'node:os';
import { delimiter, dirname, isAbsolute, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { localDatabase, serve } from '../server/local.mjs';

const here = dirname(fileURLToPath(import.meta.url)), root = dirname(here);
const PORT = Number(process.env.LIVEPHONE_PORT || 4750);
const DENSITY = process.env.LIVEPHONE_DENSITY || '1';
const work = join(root, 'build', 'livephone');
const windows = process.platform === 'win32';
const exe = (dir) => join(dir, 'bin', windows ? 'java.exe' : 'java');
const token = randomBytes(16).toString('hex');

// Accounts made on the live phone stay on this computer. The address stays the same, so that a copy
// of the browser extension with {"url":"http://127.0.0.1:4760"} in server.json can link to this phone.
const accountsFile = join(root, 'build', 'server', 'accounts.db');
mkdirSync(dirname(accountsFile), { recursive: true });
const accounts = await serve({ db: localDatabase(accountsFile), port: Number(process.env.SEENLY_SERVER_PORT || 4760) });

function findJava() {
  if (process.env.JAVA_HOME && existsSync(exe(process.env.JAVA_HOME))) return process.env.JAVA_HOME;
  const jdks = join(homedir(), '.jdks');
  const found = existsSync(jdks) && readdirSync(jdks).map((d) => join(jdks, d)).find((d) => d.includes('17') && existsSync(exe(d)));
  if (!found) { console.error('Java 17 was not found. Set JAVA_HOME to it.'); process.exit(1); }
  return found;
}
const javaHome = findJava();

const viewers = new Set();
let soon, phone = null, next = null, standby = null, status = 'Starting. The first start takes a minute or two.';

const packet = (kind, body) => { const head = Buffer.alloc(5); head[0] = kind; head.writeUInt32BE(body.length, 1); return Buffer.concat([head, body]); };
const tellViewers = (kind, text) => { for (const v of viewers) v.write(packet(kind, Buffer.from(text))); };
function setStatus(text, log = text) { status = text; if (log) console.log(log); tellViewers(4, text); }

// The simulated phone connects here. Its token keeps other programs out.
const link = net.createServer((socket) => {
  socket.setNoDelay(true);
  let parts = [], have = 0, who = null;
  socket.on('error', () => {});
  // Pieces are joined only once a whole message is here: pictures are megabytes.
  const take = (n) => { const all = parts.length === 1 ? parts[0] : Buffer.concat(parts); parts = [all.subarray(n)]; have -= n; return all.subarray(0, n); };
  let need = 34;
  socket.on('data', (data) => {
    parts.push(data); have += data.length;
    while (have >= need) {
      if (!who) {
        if (take(34).toString('latin1', 2) !== token || !next || next.socket) return socket.destroy();
        who = next; who.socket = socket; need = 5;
        continue;
      }
      if (need === 5) {
        if (parts[0].length < 5) parts = [Buffer.concat(parts)];
        need = 5 + parts[0].readUInt32BE(1);
        if (have < need) break;
      }
      const whole = take(need); need = 5;
      if (whole[0] === 2) { swapIn(who); continue; }
      const seen = who === phone ? [...viewers] : [];
      let left = seen.length;
      const done = () => { if (whole[0] === 1) socket.write('ack\n'); };
      if (!left) done();
      for (const v of seen) v.write(whole, () => { if (!--left) done(); });
    }
  });
});

function swapIn(fresh) {
  const old = phone; phone = fresh; next = null;
  old?.process.kill();
  phone.socket.write('0 full\n');
  setStatus('', `Ready ${((Date.now() - fresh.began) / 1000).toFixed(1)} s after the build: http://localhost:${PORT}`);
  // A little later, so it does not slow down the first clicks.
  clearTimeout(soon);
  soon = setTimeout(() => { if (!standby && !next) prepare(); }, 8000);
}

const configFile = join('com', 'android', 'tools', 'test_config.properties');
const built = join(work, 'app');

/** Starts simulated Android in a folder of its own. It waits there for the app's classes. */
function prepare() {
  const mine = { log: '', folder: join(work, `run-${Date.now()}`) };
  mkdirSync(mine.folder, { recursive: true });
  for (const part of [join('com', 'seenly', 'app', 'live'), 'com/android', 'robolectric.properties']) cpSync(join(built, part), join(mine.folder, part), { recursive: true });
  // The app's pictures and texts are one file, which a running app also keeps locked.
  const config = readFileSync(join(built, configFile), 'utf8');
  const packed = config.match(/^android_resource_apk=(.*)$/m)[1].replace(/\\(.)/g, '$1');
  mine.packed = isAbsolute(packed) ? packed : join(root, 'app', packed);
  copyFileSync(mine.packed, join(mine.folder, 'resources.ap_'));
  writeFileSync(join(mine.folder, configFile), config.replace(/^android_resource_apk=.*$/m, () => `android_resource_apk=${join(mine.folder, 'resources.ap_').replace(/[\\:]/g, '\\$&')}`));

  // The list of libraries is too long for a command line, so Java reads it from a file.
  const classpath = [...readFileSync(join(work, 'libraries.txt'), 'utf8').split('\n'), mine.folder].join(delimiter);
  writeFileSync(join(mine.folder, 'java.args'), `-cp "${classpath.replaceAll('\\', '\\\\')}"`);
  mine.process = spawn(exe(javaHome), [`@${join(mine.folder, 'java.args')}`,
    '-Xmx900m', '-Dfile.encoding=UTF-8', '-Djava.awt.headless=true',
    '--add-opens=java.base/java.lang=ALL-UNNAMED', '--add-opens=java.base/java.util=ALL-UNNAMED',
    `-Dlive.port=${link.address().port}`, `-Dlive.token=${token}`, `-Dlive.density=${DENSITY}`,
    `-Dlive.accounts=http://127.0.0.1:${accounts.address().port}`,
    `-Dlive.folder=${work}`, `-Dlive.tracking=${process.env.LIVEPHONE_TRACKING ?? false}`, `-Dlive.samples=${join(here, 'samples')}`, 'com.seenly.app.live.Standby',
  ], { cwd: join(root, 'app'), stdio: ['pipe', 'pipe', 'pipe'] });
  const keep = (d) => { mine.log = (mine.log + d).slice(-20000); };
  mine.process.stdout.on('data', keep); mine.process.stderr.on('data', keep); mine.process.stdin.on('error', () => {});
  mine.process.on('exit', () => {
    try { rmSync(mine.folder, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }); } catch {}
    if (standby === mine) standby = null;
    if (mine !== phone && mine !== next) return;
    const why = mine.log.split('\n').filter((l) => /Exception|Error|at com\.seenly/.test(l)).slice(0, 12).join('\n') || mine.log.slice(-1500);
    if (mine === phone) phone = null; else next = null;
    setStatus(`The app stopped with an error:\n${why}`);
  });
  standby = mine;
  mine.filled = fill(mine);
  return mine;
}

/** Copies what differs from the last build: nearly all of it ahead of time, the rest at the end. */
async function fill(mine) {
  for (const f of await readdir(built, { recursive: true, withFileTypes: true })) {
    if (!f.isFile() || f.name === 'test_config.properties') continue;
    const from = join(f.parentPath, f.name), to = join(mine.folder, relative(built, from));
    const a = statSync(from), b = statSync(to, { throwIfNoEntry: false });
    if (b && a.size === b.size && Math.abs(a.mtimeMs - b.mtimeMs) < 2) continue;
    mkdirSync(dirname(to), { recursive: true });
    copyFileSync(from, to); utimesSync(to, a.atime, a.mtime);
  }
}

async function launch({ ready = true } = {}) {
  // The standby has already read the texts and pictures, so it is of no use once they change.
  if (standby && !readFileSync(standby.packed).equals(readFileSync(join(standby.folder, 'resources.ap_')))) ready = false;
  next?.process.kill();
  if (!ready) standby?.process.kill();
  const mine = (ready && standby) || prepare();
  standby = null;
  mine.began = Date.now();
  next = mine;
  await mine.filled;
  await fill(mine);
  copyFileSync(mine.packed, join(mine.folder, 'resources.ap_'));
  mine.process.stdin.write('go\n');
}

let building = false, again = false, ownCode = false, buildBegan = 0;
async function rebuild() {
  if (building) { again = true; return; }
  building = true;
  buildBegan ||= Date.now();
  setStatus(phone ? 'Updating…' : status);
  const run = spawn(exe(javaHome), ['-cp', join(root, 'gradle', 'wrapper', 'gradle-wrapper.jar'), 'org.gradle.wrapper.GradleWrapperMain', '-q', '--max-workers=2', '-I', join(here, 'live.init.gradle'), ':app:livePhone'],
    { cwd: root, env: { ...process.env, JAVA_HOME: javaHome }, stdio: ['ignore', 'pipe', 'pipe'] });
  let log = ''; run.stdout.on('data', (d) => { log += d; }); run.stderr.on('data', (d) => { log += d; });
  const code = await new Promise((r) => run.on('exit', r));
  building = false;
  if (again) { again = false; return rebuild(); }
  if (code) {
    buildBegan = 0;
    const errors = log.split('\n').filter((l) => /^e: /.test(l)).map((l) => l.replace(/^e: file:\/\/\/.*\/(\w+\.\w+:\d+)/, '$1')).slice(0, 6).join('\n');
    return setStatus(`The code does not compile, so this is still the old version:\n${errors || log.slice(-1200)}`);
  }
  console.log(`Built in ${((Date.now() - buildBegan) / 1000).toFixed(1)} s`);
  buildBegan = 0;
  launch({ ready: !ownCode });
  ownCode = false;
}

const server = http.createServer((req, res) => {
  // Only pages opened from this computer, at this address, may use it.
  const hosts = [`localhost:${PORT}`, `127.0.0.1:${PORT}`];
  if (!hosts.includes(req.headers.host) || (req.headers.origin && !hosts.includes(req.headers.origin.replace('http://', ''))) || req.headers['sec-fetch-site'] === 'cross-site') return res.writeHead(403).end();
  if (req.method === 'GET' && req.url === '/') return res.writeHead(200, { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store', 'x-frame-options': 'DENY' }).end(readFileSync(join(here, 'page.html')));
  if (req.method === 'GET' && req.url === '/screen') {
    res.writeHead(200, { 'content-type': 'application/octet-stream', 'cache-control': 'no-store' });
    viewers.add(res); res.on('close', () => viewers.delete(res));
    res.write(packet(4, Buffer.from(status))); phone?.socket.write('0 full\n');
    return;
  }
  if (req.method === 'POST' && req.url === '/input') {
    let body = ''; req.on('data', (d) => { body += d; if (body.length > 1e6) req.destroy(); });
    req.on('end', () => { if (body && /^(\d+ [a-z]+[^\n]*\n?)+$/.test(body)) phone?.socket.write(body + '\n'); res.writeHead(204).end(); });
    return;
  }
  if (req.method === 'POST' && req.url === '/fresh') { if (existsSync(join(work, 'libraries.txt')) && !building) { setStatus('Starting again…'); launch(); } return res.writeHead(204).end(); }
  res.writeHead(404).end();
});

// Windows also reports a change when a file is only read, so what counts is what is in them.
const watchedFolders = [join(root, 'app', 'src', 'main'), join(here, 'src')];
const contents = (folder) => {
  const hash = createHash('sha1');
  for (const f of readdirSync(folder, { recursive: true, withFileTypes: true })) {
    if (!f.isFile() || /~$|\.tmp$/.test(f.name)) continue;
    const path = join(f.parentPath, f.name);
    try { hash.update(path).update(readFileSync(path)); } catch {}
  }
  return hash.digest('hex');
};
let known = watchedFolders.map(contents), timer;
function onChange() {
  clearTimeout(timer);
  timer = setTimeout(() => {
    const now = watchedFolders.map(contents);
    const changed = now.map((c, k) => c !== known[k]);
    known = now;
    if (changed.includes(true)) { ownCode ||= changed[1]; rebuild(); }
  }, 120);
}
const stop = () => { for (const p of [phone, next, standby]) p?.process.kill(); process.exit(0); };
process.on('SIGINT', stop); process.on('SIGTERM', stop);

mkdirSync(work, { recursive: true });
// Folders of runs that were cut short.
for (const d of readdirSync(work)) if (/^run-\d+$/.test(d)) try { rmSync(join(work, d), { recursive: true, force: true }); } catch {}
link.listen(0, '127.0.0.1', () => server.listen(PORT, '127.0.0.1', () => {
  console.log(`Seenly live phone: http://localhost:${PORT}  (stop it with Ctrl+C)`);
  for (const folder of watchedFolders) watch(folder, { recursive: true }, onChange);
  rebuild();
}));
server.on('error', (e) => { console.error(e.code === 'EADDRINUSE' ? `Port ${PORT} is already in use. Is the live phone already running?` : e.message); process.exit(1); });

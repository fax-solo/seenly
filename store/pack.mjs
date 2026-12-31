// Makes the two packages for the stores, in dist/. Nothing to install:  node store/pack.mjs
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { crc32, deflateRawSync } from 'node:zlib';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const from = (file) => readFileSync(join(root, 'extension', file));
const FILES = ['background.js', 'content.js', 'link.js', 'parse.js', 'tracker.js', 'popup.html', 'popup.css', 'popup.js',
  'changa.ttf', 'changa_OFL.txt', 'icons/16.png', 'icons/48.png', 'icons/128.png'];

/** One manifest serves both while developing; each store gets only what its browser knows. */
function manifests() {
  const { browser_specific_settings, minimum_chrome_version, background, short_name, ...shared } = JSON.parse(from('manifest.json'));
  const { service_worker, scripts, type } = background;
  return {
    firefox: { ...shared, background: { scripts, type }, browser_specific_settings },
    chrome: { ...shared, short_name, background: { service_worker, type }, minimum_chrome_version },
  };
}

function zip(entries) {
  const parts = [], index = [];
  let at = 0;
  for (const [name, data] of entries) {
    const title = Buffer.from(name), packed = deflateRawSync(data, { level: 9 });
    // Version, flags, method, time, date (always 1 January 2026, so equal input gives an equal file).
    const about = Buffer.alloc(26);
    [20, 0, 8, 0, 0x5c21].forEach((value, i) => about.writeUInt16LE(value, i * 2));
    [crc32(data), packed.length, data.length].forEach((value, i) => about.writeUInt32LE(value, 10 + i * 4));
    about.writeUInt16LE(title.length, 22);
    const local = Buffer.concat([Buffer.from('PK\x03\x04', 'latin1'), about, title, packed]);
    const tail = Buffer.alloc(14);
    tail.writeUInt32LE(at, 10);
    index.push(Buffer.concat([Buffer.from('PK\x01\x02\x14\x00', 'latin1'), about, tail, title]));
    parts.push(local);
    at += local.length;
  }
  const list = Buffer.concat(index), end = Buffer.alloc(22);
  end.write('PK\x05\x06', 'latin1');
  end.writeUInt16LE(entries.length, 8);
  end.writeUInt16LE(entries.length, 10);
  end.writeUInt32LE(list.length, 12);
  end.writeUInt32LE(at, 16);
  return Buffer.concat([...parts, list, end]);
}

// Where accounts live. Not in the public code; without it the packages cannot link to a phone.
if (existsSync(join(root, 'extension', 'server.json'))) FILES.push('server.json');
else console.log('extension/server.json is missing: these packages cannot link to a phone.');

mkdirSync(join(root, 'dist'), { recursive: true });
for (const [store, manifest] of Object.entries(manifests())) {
  const files = FILES.map((file) => [file, from(file)]);
  // Google wants empty space around the icon.
  if (store === 'chrome') files.find(([file]) => file === 'icons/128.png')[1] = readFileSync(join(root, 'store', 'pictures', 'icon-128.png'));
  const file = `seenly-${store}-${manifest.version}.zip`;
  const data = zip([['manifest.json', Buffer.from(JSON.stringify(manifest, null, 2))], ...files]);
  writeFileSync(join(root, 'dist', file), data);
  console.log(`dist/${file}  ${Math.round(data.length / 1024)} KB`);
}

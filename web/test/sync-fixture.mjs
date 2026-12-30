// A real PC app with a small library, driven by PcSyncRepositoryTest.kt over stdin.
import { createInterface } from 'node:readline';
import { franchise } from '../lib/providers.js';
import { createApp } from '../server.js';

const entry = (id, title, episodes, month) => ({
  id, title: { english: title, romaji: title, native: null }, synonyms: [], format: 'TV', episodes, duration: 24, genres: ['Action'],
  averageScore: 75, startDate: { year: 2025, month, day: 11 }, endDate: null, coverImage: {}, studios: { nodes: [] }, tags: [] });
const one = entry(177474, 'TOUGEN ANKI', 24, 7);
const { db, library, sync } = createApp({ dbPath: ':memory:', providers: {}, syncPort: Number(process.argv[2]) });
const anime = library.save(franchise(one, [one]));
const episodes = () => db.all('SELECT id FROM episodes WHERE mediaId = ? ORDER BY id', anime);
library.watch(anime, episodes()[0].id);
sync.pair();

const commands = {
  watch: (n) => library.watch(anime, episodes()[n - 1].id),
  pair: () => sync.pair(),
  many() {
    const long = library.addManual({ title: 'Long show', type: 'TV_SERIES', totalEpisodes: 250, runtimeMinutes: 24 });
    library.watchUpTo(long, db.get('SELECT id FROM episodes WHERE mediaId = ? ORDER BY id DESC LIMIT 1', long).id);
    library.watch(library.addManual({ title: 'A film', type: 'MOVIE', runtimeMinutes: 100 }), null);
  },
};
setTimeout(() => console.log(sync.status().code), 200);
createInterface({ input: process.stdin }).on('line', (line) => {
  const [name, value] = line.trim().split(' ');
  commands[name](Number(value));
  setTimeout(() => console.log(sync.status().code), 100);
}).on('close', () => process.exit(0));

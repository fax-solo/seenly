import assert from 'node:assert/strict';
import { test } from 'node:test';
import { colors, current, emptyState, finish, ignore, label, record, recognise, removeSeen, stopIgnoring } from '../tracker.js';

const HOUR = 3_600_000;
const START = Date.parse('2026-05-20T18:00:00Z');
let state, now, stays;
const fresh = () => { state = emptyState(); now = START; stays = 0; };

/** Plays [from]..[to] (shares of the video) of one stay on a page. */
function play(title, { minutes = 24, from = 0, to = 1, host = 'witanime.com', path = '/', instance = `stay ${stays++}`, candidates, playing = true } = {}) {
  now += 60_000;
  const duration = minutes * 60;
  const ranges = [[Math.floor((duration * from) / 5), Math.floor((duration * to) / 5)]];
  const result = record(state, { host, path, candidates: candidates ?? [{ source: 'document', title }], duration, ranges, instance, at: now, playing });
  state = result.state;
  return result;
}
const seen = () => state.seen.map(label);

test('an episode counts once, when 80 percent was really played, over several sittings', () => {
  fresh();
  play('Dark S2 E1 - Site', { to: 0.5 });
  play('Dark S2 E1 - Site', { from: 0.3, to: 0.6 });
  assert.deepEqual(seen(), [], 'the same part twice counts once');
  const { finished } = play('Dark S2 E1 - Site', { from: 0.6, to: 0.85 });
  assert.deepEqual([finished.title, finished.season, finished.episode, finished.film, finished.minutes, finished.host], ['Dark', 2, 1, false, 24, 'witanime.com']);
  play('Dark S2 E1 - Site', { from: 0.85 });
  assert.deepEqual(seen(), ['Dark · S2 E1']);
});

test('skipping to the end completes nothing', () => {
  fresh();
  play('Dark S1 E1', { from: 0.9 });
  assert.deepEqual(seen(), []);
  assert.ok(current(state, now).share < 0.11);
});

test('Arabic and English pages of the same site style', () => {
  fresh();
  play('مشاهدة انمي Tougen Anki الحلقة 2 مترجمة - WitAnime');
  play('Watch Frieren Episode 5 English Subbed');
  assert.deepEqual(seen(), ['Tougen Anki · E2', 'Frieren · E5']);
});

test('adverts, trailers, clips and social sites are left out', () => {
  fresh();
  play('Dark S1 E1', { minutes: 2 });
  assert.deepEqual(Object.keys(state.videos), [], 'an advert before the episode');
  play('Dark S1 E1', { to: 0.5 });
  play('Dark S1 E1', { minutes: 10 });
  assert.deepEqual(seen(), [], 'a long advert in the middle does not finish it');
  assert.equal(current(state, now).duration, 24 * 60);
  play('My holiday', { minutes: 30 });
  play('Dark S1 E2', { host: 'youtube.com' });
  play('Three hours of rain', { minutes: 180, host: 'youtube.com' });
  assert.deepEqual(seen(), []);
});

test('a short trailer first, then the real episode', () => {
  fresh();
  play('Dark S1 E1', { minutes: 5, to: 0.7 });
  play('Dark S1 E1', { minutes: 50, to: 0.5 });
  assert.equal(current(state, now).duration, 3000);
  assert.deepEqual(seen(), []);
});

test('films: by length, or by what the site says', () => {
  fresh();
  play('Arrival', { minutes: 116 });
  play('', { minutes: 45, candidates: [{ source: 'jsonld', kind: 'movie', title: 'A Short Film' }] });
  assert.deepEqual(seen(), ['Arrival', 'A Short Film']);
  assert.equal(state.seen[0].film, true);
});

test('left running is one viewing; another evening is a second one', () => {
  fresh();
  play('Dark S1 E1', { instance: 'left open' });
  now += 8 * HOUR;
  play('Dark S1 E1', { instance: 'left open' });
  play('Dark S1 E1');
  assert.equal(seen().length, 1, 'a reload soon after the last report');
  now += 7 * HOUR;
  play('Dark S1 E1', { to: 0.5 });
  assert.equal(seen().length, 1);
  play('Dark S1 E1', { from: 0.5 });
  assert.equal(seen().length, 2);
});

test('a page that names its video late leaves no half video behind', () => {
  fresh();
  play('Loading Episode 1', { instance: 'one', to: 0.1 });
  play('Tougen Anki Episode 1', { instance: 'one', to: 0.2 });
  assert.deepEqual(Object.values(state.videos).map(label), ['Tougen Anki · E1']);
});

test('the next episode in the same player is its own video', () => {
  fresh();
  play('Tougen Anki Episode 1', { instance: 'one' });
  play('Tougen Anki Episode 2', { instance: 'two', to: 0.3 });
  assert.deepEqual(seen(), ['Tougen Anki · E1']);
  assert.equal(label(current(state, now)), 'Tougen Anki · E2');
});

test('not a series: forgotten, not noticed again, until asked to', () => {
  fresh();
  play('Company Meeting Episode 3');
  state = ignore(state, 'Company Meeting');
  assert.deepEqual([state.seen, state.videos], [[], {}]);
  assert.equal(play('Company Meeting Episode 4').video, null);
  state = stopIgnoring(state, state.ignored[0].name);
  assert.ok(play('Company Meeting Episode 5').finished);
});

test('a removed entry stays removed while the video goes on', () => {
  fresh();
  const { finished } = play('Dark S1 E1', { to: 0.85, instance: 'one' });
  state = removeSeen(state, finished.id);
  play('Dark S1 E1', { instance: 'one' });
  assert.deepEqual(seen(), []);
});

test('playing now ends when the tab goes quiet', () => {
  fresh();
  play('Dark S1 E1', { to: 0.5 });
  assert.equal(current(state, now + 10_000).playing, true);
  assert.equal(current(state, now + 120_000).playing, false);
  assert.equal(current(state, now + HOUR), null);
});

test('old unfinished videos are dropped, seen ones stay in the list', () => {
  fresh();
  play('Dark S1 E1');
  play('Dark S1 E2', { to: 0.4 });
  now += 61 * 24 * HOUR;
  play('Silo S1 E1', { to: 0.1 });
  assert.deepEqual(Object.values(state.videos).map(label), ['Silo · S1 E1']);
  assert.deepEqual(seen(), ['Dark · S1 E1']);
});

test('a page without a usable title is not a video', () => {
  for (const candidates of [[], [{ source: 'document', title: '' }], [null]]) assert.equal(recognise({ host: 'a.com', path: '/', candidates, duration: 7200 }), null);
});

test('marked by hand, it is seen once and does not count again at the end', () => {
  fresh();
  const { video } = play('Dark S1 E3', { to: 0.4, instance: 'one' });
  state = finish(state, video.key, now, () => 'by hand');
  assert.deepEqual(seen(), ['Dark · S1 E3']);
  assert.deepEqual([state.seen[0].id, state.seen[0].minutes, state.seen[0].host], ['by hand', 24, 'witanime.com']);
  assert.equal(finish(state, video.key, now), state);
  assert.equal(finish(state, 'not there', now), state);
  play('Dark S1 E3', { from: 0.4, instance: 'one' });
  assert.equal(state.seen.length, 1);
});

test('a title has the colour it has on the phone', () => {
  assert.deepEqual(colors(' DARK '), colors('dark'));
  assert.deepEqual(colors('Blue Box').strong, '#7adbd0');
});

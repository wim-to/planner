import { test } from 'node:test';
import assert from 'node:assert/strict';
import { KEEP_MS, categoryHasWeather, createWeather, eventHasWeather, momentItem, weatherQuery } from './weather.js';
import { normalizeSettings } from './settings.js';

const now = new Date(2026, 11, 27, 9, 30);
const at = (d, h = 0, m = 0) => new Date(2026, 11, d, h, m);

test('eventHasWeather: not birthdays, holidays, status events or routines', () => {
  assert.equal(eventHasWeather({ calId: 'me@x', eventType: 'default' }), true);
  assert.equal(eventHasWeather({ calId: 'me@x', eventType: 'fromGmail' }), true);
  for (const eventType of ['birthday', 'outOfOffice', 'focusTime', 'workingLocation']) assert.equal(eventHasWeather({ calId: 'me@x', eventType }), false, eventType);
  assert.equal(eventHasWeather({ calId: 'nl.be#holiday@group.v.calendar.google.com' }), false);
  assert.equal(eventHasWeather({ calId: 'me@x', routineId: 'r1' }), false);
  assert.equal(eventHasWeather(null), false);
});

test('weatherQuery: the location and home go along, the server chooses', () => {
  const item = { start: at(28, 10), end: at(28, 11), location: ' Gent ' };
  assert.deepEqual(weatherQuery(item, ' Brugge ', now), { location: 'Gent', home: 'Brugge', start: at(28, 10).getTime(), end: at(28, 11).getTime() });
  assert.deepEqual(weatherQuery({ ...item, location: '' }, 'Brugge', now), { home: 'Brugge', start: at(28, 10).getTime(), end: at(28, 11).getTime() });
  assert.equal(weatherQuery({ ...item, location: '' }, undefined, now), null);
});

test('weatherQuery: from now up to a week ahead', () => {
  const q = (start, end, allDay) => weatherQuery({ start, end, allDay }, 'Gent', now);
  assert.equal(q(at(27, 8), at(27, 9)), null);
  assert.ok(q(at(27, 9), at(27, 10)));
  assert.ok(q(at(34, 23), at(35, 1)));
  assert.equal(q(at(35, 0), at(35, 1)), null);
  assert.equal(q(at(28, 11), at(28, 10)), null);
});

test('weatherQuery: whole days by date, the first still to come', () => {
  const q = (start, end) => weatherQuery({ start, end, allDay: true }, 'Gent', now);
  assert.deepEqual(q(at(29), at(30)), { home: 'Gent', date: '2026-12-29' });
  assert.deepEqual(q(at(25), at(30)), { home: 'Gent', date: '2026-12-27' });
  assert.deepEqual(q(at(27), at(28)), { home: 'Gent', date: '2026-12-27' });
  assert.equal(q(at(26), at(27)), null);
});

test('momentItem: a planned moment of a routine as an item', () => {
  assert.deepEqual(momentItem({ day: '2026-12-28', start: '18:00', end: '18:45' }), { start: at(28, 18), end: at(28, 18, 45) });
  assert.deepEqual(momentItem({ day: '2026-12-28', start: '18:00', end: '' }, 20), { start: at(28, 18), end: at(28, 18, 20) });
  assert.deepEqual(momentItem({ day: '2026-12-28', start: '23:30', end: '00:00' }), { start: at(28, 23, 30), end: at(29) });
  assert.deepEqual(momentItem({ day: '2026-12-28', start: '', end: '' }), { start: at(28), end: at(29), allDay: true });
  assert.equal(momentItem({ day: '' }), null);
  assert.equal(momentItem(), null);
});

test('the settings keep the home location and a category’s weather', () => {
  const s = normalizeSettings({ home: ' Gent ', routines: { cats: { Lopen: { weather: true, minutes: 30 }, Pillen: { weather: 'x' } } } });
  assert.equal(s.home, 'Gent');
  assert.equal(categoryHasWeather(s, 'Lopen'), true);
  assert.equal(categoryHasWeather(s, 'Pillen'), false);
  assert.equal(categoryHasWeather(s, null), false);
  assert.equal('weather' in s.routines.cats.Pillen, false);
  assert.equal('home' in normalizeSettings({}), false);
});

test('createWeather: an answer is kept for half an hour, a failure is asked again', async () => {
  let clock = 0;
  let answer = { status: 0, data: null };
  const seen = [];
  const w = createWeather(async (service, req) => (seen.push([service, req]), answer), { where: () => ({ language: 'nl' }), now: () => clock });
  const q = { home: 'Gent', date: '2026-12-28' };
  assert.equal(await w.get(q), null);
  const weather = { kind: 'rain', temp: 8, rain: 70, day: true, place: 'Gent' };
  answer = { status: 200, data: { weather } };
  assert.deepEqual(await w.get(q), weather);
  assert.deepEqual(await w.get(q), weather);
  assert.equal(seen.length, 2);
  assert.deepEqual(seen[1], ['places', { method: 'POST', path: 'weather', body: { ...q, language: 'nl' } }]);
  clock = KEEP_MS;
  answer = { status: 200, data: { weather: null } };
  assert.equal(await w.get(q), null);
  assert.equal(await w.get(q), null);
  assert.equal(seen.length, 3);
});

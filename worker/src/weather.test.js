import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { askedTime, isNamedIn, kindOf, pickWeather, placeText, townOf } from './weather.js';

const HOUR = 3600 * 1000;
const T0 = Date.parse('2026-12-27T00:00:00Z');
const at = (h) => T0 + h * HOUR;
const NOW = at(8);

const part = (longText, ...types) => ({ longText, shortText: longText, types });
const CAFE = { location: { latitude: 51.05432, longitude: 3.72567 }, types: ['cafe', 'establishment'], addressComponents: [part('Kerkstraat', 'route'), part('9000', 'postal_code'), part('Gent', 'locality', 'political'), part('België', 'country')] };

/** 48 hours from T0: 10° at hour 10, 11° at hour 11 …; dry, but for what `rain` and `code` say. */
function hourly({ rain = {}, code = {} } = {}) {
  const hours = Array.from({ length: 48 }, (_, i) => i);
  return {
    utc_offset_seconds: 3600,
    hourly: {
      time: hours.map((h) => at(h) / 1000),
      temperature_2m: hours,
      precipitation_probability: hours.map((h) => rain[h] ?? 0),
      weather_code: hours.map((h) => code[h] ?? 0),
      is_day: hours.map((h) => (h % 24 >= 8 && h % 24 < 17 ? 1 : 0)),
    },
  };
}

function services({ place = CAFE, found = true, forecast = hourly(), forecastStatus = 200 } = {}) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    calls.push({ url: u, init });
    if (u.startsWith('https://oauth2.googleapis.com/tokeninfo')) return new Response(JSON.stringify({ azp: 'gid', sub: '1' }));
    if (u === 'https://places.googleapis.com/v1/places:searchText') return new Response(JSON.stringify(found ? { places: [{ id: 'P1' }] } : {}));
    if (u.startsWith('https://places.googleapis.com/v1/places/P1')) return new Response(JSON.stringify(place));
    if (u.startsWith('https://api.open-meteo.com/v1/forecast?')) return new Response(JSON.stringify(forecast), { status: forecastStatus });
    throw new Error(`unexpected ${u}`);
  };
  return { fetchImpl, calls };
}

async function ask(body, setup = {}, { token = 'good', env = {} } = {}) {
  const s = services(setup);
  const request = new Request('https://planner.wim.to/places/weather', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(body),
  });
  const r = await handleRequest(request, { GOOGLE_CLIENT_ID: 'gid', PLACES_API_KEY: 'maps-key', ...env }, s.fetchImpl, { now: () => NOW });
  return { status: r.status, body: await r.json(), calls: s.calls };
}
const query = (calls) => JSON.parse(calls.find((c) => c.url.endsWith(':searchText')).init.body).textQuery;

test('placeText: a video call names no place', () => {
  for (const x of ['', null, 'https://meet.google.com/abc', 'Microsoft Teams-vergadering', 'Online', 'Zoom', 'En ligne', 'Teams; https://teams.microsoft.com/x']) assert.equal(placeText(x), '', String(x));
  assert.equal(placeText('Kerkstraat 1, Gent; https://zoom.us/j/1'), 'Kerkstraat 1, Gent');
  assert.equal(placeText('Onlinestraat 5, Gent'), 'Onlinestraat 5, Gent');
});

test('isNamedIn: only the place the text really names', () => {
  assert.equal(isNamedIn('Café Mokka, Kerkstraat 1, 9000 Gent', CAFE), true);
  assert.equal(isNamedIn('Mokka, GENT', CAFE), true);
  assert.equal(isNamedIn('Mokka, 9000', CAFE), true);
  assert.equal(isNamedIn('Room 3', CAFE), false);
  assert.equal(isNamedIn('Mokka, België', CAFE), false);
  assert.equal(isNamedIn('Ghent', { types: ['locality', 'political'], addressComponents: [part('Gent', 'locality')] }), true);
  assert.equal(isNamedIn('Hall 1, Brussels', { addressComponents: [part('Brussel', 'locality')] }), true);
  assert.equal(isNamedIn('Gemeentezaal, Liège', { addressComponents: [part('Liege', 'locality')] }), true);
  assert.equal(isNamedIn('Assembly hall', { addressComponents: [part('As', 'locality')] }), false);
});

test('townOf: the town, else the smallest area', () => {
  assert.equal(townOf(CAFE), 'Gent');
  assert.equal(townOf({ addressComponents: [part('Kent', 'administrative_area_level_2')] }), 'Kent');
  assert.equal(townOf({}), '');
});

test('kindOf: every WMO code has a kind', () => {
  const kinds = { 0: 'clear', 1: 'clear', 2: 'partly', 3: 'cloudy', 45: 'fog', 48: 'fog', 51: 'rain', 67: 'rain', 71: 'snow', 77: 'snow', 80: 'rain', 82: 'rain', 85: 'snow', 86: 'snow', 95: 'storm', 99: 'storm' };
  for (const [code, kind] of Object.entries(kinds)) assert.equal(kindOf(Number(code)), kind, code);
  assert.equal(kindOf(undefined), null);
});

test('pickWeather: the start’s temperature, the worst rain between start and end', () => {
  // Rain given at 12:00 fell between 11:00 and 12:00: within 10:00 – 12:00, not within 12:00 – 13:00.
  const body = hourly({ rain: { 10: 90, 12: 70, 13: 20 }, code: { 10: 95, 12: 61 } });
  assert.deepEqual(pickWeather(body, { start: at(10), end: at(12) }), { kind: 'rain', temp: 10, rain: 70, day: true });
  assert.deepEqual(pickWeather(body, { start: at(12), end: at(13) }), { kind: 'clear', temp: 12, rain: 20, day: true });
  assert.deepEqual(pickWeather(body, { start: at(11.5), end: at(11.5) }), { kind: 'rain', temp: 11, rain: 70, day: true });
  assert.equal(pickWeather(body, { start: at(20), end: at(21) }).day, false);
  assert.equal(pickWeather(body, { start: at(60), end: at(61) }), null);
  assert.equal(pickWeather({}, { start: at(10), end: at(11) }), null);
});

test('pickWeather: a whole day has its high, on the place’s own date', () => {
  // Local midnight in Brussels is 23:00 UTC the day before.
  const daily = { time: [at(-1) / 1000, at(23) / 1000], weather_code: [3, 71], temperature_2m_max: [6.6, -0.3], precipitation_probability_max: [10, null] };
  const body = { utc_offset_seconds: 3600, daily };
  assert.deepEqual(pickWeather(body, { date: '2026-12-27' }), { kind: 'cloudy', temp: 7, rain: 10, day: true });
  const snow = pickWeather(body, { date: '2026-12-28' });
  assert.deepEqual(snow, { kind: 'snow', temp: 0, rain: null, day: true });
  assert.equal(pickWeather(body, { date: '2026-12-29' }), null);
});

test('askedTime: not over, not too far, from now when it is going on', () => {
  assert.equal(askedTime({ start: at(6), end: at(7) }, NOW), null);
  assert.deepEqual(askedTime({ start: at(6), end: at(9) }, NOW), { start: NOW, end: at(9) });
  assert.equal(askedTime({ start: at(24 * 10), end: at(24 * 10 + 1) }, NOW), null);
  assert.equal(askedTime({ start: 'x', end: 1 }, NOW), null);
  assert.deepEqual(askedTime({ date: '2026-12-27' }, NOW), { date: '2026-12-27' });
  assert.equal(askedTime({ date: '2027-02-01' }, NOW), null);
  assert.equal(askedTime({}, NOW), null);
});

test('weather: Google finds the place, Open-Meteo gets only rounded coordinates', async () => {
  const r = await ask({ location: 'Café Mokka, Gent', home: 'Brugge', start: at(10), end: at(11), language: 'nl', region: 'be' });
  assert.equal(r.status, 200);
  assert.deepEqual(r.body, { weather: { kind: 'clear', temp: 10, rain: 0, day: true, place: 'Gent', lat: 51.05, lon: 3.73 } });
  assert.equal(query(r.calls), 'Café Mokka, Gent');
  const forecast = r.calls.at(-1);
  const sent = new URL(forecast.url).searchParams;
  assert.equal(sent.get('latitude'), '51.05');
  assert.equal(sent.get('longitude'), '3.73');
  assert.doesNotMatch(forecast.url, /Mokka|Gent|maps-key/);
  assert.equal(forecast.init.headers, undefined);
});

test('weather: home without a place, never for a place that is not found', async () => {
  const time = { start: at(10), end: at(11) };
  const home = await ask({ location: 'https://meet.google.com/abc', home: 'Kerkstraat 1', ...time });
  assert.equal(query(home.calls), 'Kerkstraat 1');
  assert.equal(home.body.weather.place, 'Gent');
  assert.equal((await ask({ location: 'Room 3', home: 'Gent', ...time })).body.weather, null);
  assert.equal((await ask({ location: 'Gent', home: 'Gent', ...time }, { found: false })).body.weather, null);
});

test('weather: nothing asked without a place or for the past', async () => {
  for (const body of [{ start: at(10), end: at(11) }, { home: 'Gent', start: at(1), end: at(2) }]) {
    const r = await ask(body);
    assert.deepEqual(r.body, { weather: null });
    assert.deepEqual(r.calls.filter((c) => !c.url.includes('tokeninfo')), []);
  }
});

test('weather: Open-Meteo down is no weather; signed in and set up only', async () => {
  const body = { home: 'Gent', start: at(10), end: at(11) };
  const down = await ask(body, { forecastStatus: 500 });
  assert.deepEqual(down.body, { weather: null });
  assert.equal(down.status, 502, 'the apps ask again soon');
  assert.equal((await ask(body, {}, { token: null })).status, 401);
  assert.equal((await ask(body, {}, { env: { PLACES_API_KEY: '' } })).status, 503);
});

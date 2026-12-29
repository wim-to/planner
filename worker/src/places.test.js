import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { placeLabel, toSuggestions } from './places.js';
import { memoryWriters } from './testkit.js';
import { PLACES_PER_DAY, PLACES_PER_MINUTE } from './writer.js';

const SESSION = '3519edfe-0f75-4a30-bfe4-7cbd89340b2c';
const env = (extra = {}) => ({ GOOGLE_CLIENT_ID: 'gid', PLACES_API_KEY: 'maps-key', ...extra });

const PREDICTIONS = {
  suggestions: [
    {
      placePrediction: {
        placeId: 'ChIJcafe_1',
        text: { text: 'Café Mokka, Kerkstraat 1, Antwerpen, België' },
        structuredFormat: { mainText: { text: 'Café Mokka' }, secondaryText: { text: 'Kerkstraat 1, Antwerpen, België' } },
      },
    },
    { queryPrediction: { text: { text: 'cafés in Antwerpen' } } },
    {
      placePrediction: {
        placeId: 'ChIJstreet-2',
        text: { text: 'Kerkstraat 1, Antwerpen, België' },
        structuredFormat: { mainText: { text: 'Kerkstraat 1' }, secondaryText: { text: 'Antwerpen, België' } },
      },
    },
  ],
};

/** Google: tokeninfo ("good-<sub>"), Places autocomplete and details. */
function google({ details = [200, { formattedAddress: 'Kerkstraat 1, 2000 Antwerpen, België' }], auto = [200, PREDICTIONS] } = {}) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    calls.push({ url: u, init });
    if (u.startsWith('https://oauth2.googleapis.com/tokeninfo')) {
      const token = new URL(u).searchParams.get('access_token');
      if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'gid', sub: token.slice(5) }));
      return new Response('{}', { status: 400 });
    }
    if (u === 'https://places.googleapis.com/v1/places:autocomplete') return new Response(JSON.stringify(auto[1]), { status: auto[0] });
    if (u.startsWith('https://places.googleapis.com/v1/places/')) return new Response(JSON.stringify(details[1]), { status: details[0] });
    throw new Error(`unexpected ${u}`);
  };
  return { fetchImpl, calls };
}

const post = (path, body, token = 'good-1') =>
  new Request(`https://planner.wim.to/places/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(body),
  });

test('placeLabel: name, then the address once', () => {
  assert.equal(placeLabel('Café Mokka', 'Kerkstraat 1, 2000 Antwerpen, België'), 'Café Mokka, Kerkstraat 1, 2000 Antwerpen, België');
  assert.equal(placeLabel('Kerkstraat 1', 'Kerkstraat 1, 2000 Antwerpen, België'), 'Kerkstraat 1, 2000 Antwerpen, België');
  assert.equal(placeLabel('Antwerpen', ''), 'Antwerpen');
  assert.equal(placeLabel('', 'Antwerpen, België'), 'Antwerpen, België');
});

test('toSuggestions keeps places only, at most five', () => {
  assert.deepEqual(toSuggestions(PREDICTIONS), [
    { id: 'ChIJcafe_1', main: 'Café Mokka', secondary: 'Kerkstraat 1, Antwerpen, België', text: 'Café Mokka, Kerkstraat 1, Antwerpen, België' },
    { id: 'ChIJstreet-2', main: 'Kerkstraat 1', secondary: 'Antwerpen, België', text: 'Kerkstraat 1, Antwerpen, België' },
  ]);
  const many = { suggestions: Array.from({ length: 8 }, (_, i) => ({ placePrediction: { placeId: `id${i}`, text: { text: `P${i}` } } })) };
  assert.equal(toSuggestions(many).length, 5);
  assert.deepEqual(toSuggestions({ suggestions: [{ placePrediction: { placeId: '../x', text: { text: 'x' } } }] }), []);
  assert.deepEqual(toSuggestions(null), []);
});

test('autocomplete: signed in, the key stays on the server, the session and language go to Google', async () => {
  const g = google();
  const r = await handleRequest(post('autocomplete', { input: ' mokka ', session: SESSION, language: 'nl-BE', region: 'BE' }), env(), g.fetchImpl);
  assert.equal(r.status, 200);
  const body = await r.json();
  assert.equal(body.suggestions.length, 2);
  const call = g.calls.find((c) => c.url.endsWith('places:autocomplete'));
  assert.equal(call.init.headers['X-Goog-Api-Key'], 'maps-key');
  assert.match(call.init.headers['X-Goog-FieldMask'], /placePrediction\.placeId/);
  assert.deepEqual(JSON.parse(call.init.body), { input: 'mokka', sessionToken: SESSION, languageCode: 'nl-BE', regionCode: 'be' });
  assert.ok(!JSON.stringify(body).includes('maps-key'));
});

test('pick: the address ends the session and makes the location', async () => {
  const g = google();
  const r = await handleRequest(post('pick', { id: 'ChIJcafe_1', session: SESSION, main: 'Café Mokka', text: 'Café Mokka, Kerkstraat 1', language: 'nl' }), env(), g.fetchImpl);
  assert.equal(r.status, 200);
  assert.deepEqual(await r.json(), { location: 'Café Mokka, Kerkstraat 1, 2000 Antwerpen, België' });
  const call = g.calls.find((c) => c.url.includes('/places/ChIJ'));
  const u = new URL(call.url);
  assert.equal(u.searchParams.get('sessionToken'), SESSION);
  assert.equal(u.searchParams.get('languageCode'), 'nl');
  assert.equal(call.init.headers['X-Goog-FieldMask'], 'formattedAddress');
});

test('pick: when Google gives no address, the suggestion text is kept', async () => {
  const g = google({ details: [500, {}] });
  const r = await handleRequest(post('pick', { id: 'ChIJcafe_1', session: SESSION, main: 'Café Mokka', text: 'Café Mokka, Kerkstraat 1' }), env(), g.fetchImpl);
  assert.deepEqual(await r.json(), { location: 'Café Mokka, Kerkstraat 1' });
});

test('refused: no sign-in, no key, bad input, other methods', async () => {
  const g = google();
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: SESSION }, null), env(), g.fetchImpl)).status, 401);
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: SESSION }, 'bad'), env(), g.fetchImpl)).status, 401);
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: SESSION }), env({ PLACES_API_KEY: '' }), g.fetchImpl)).status, 503);
  assert.equal((await handleRequest(post('autocomplete', { input: '', session: SESSION }), env(), g.fetchImpl)).status, 400);
  assert.equal((await handleRequest(post('autocomplete', { input: 'x'.repeat(201), session: SESSION }), env(), g.fetchImpl)).status, 400);
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: 'a b' }), env(), g.fetchImpl)).status, 400);
  assert.equal((await handleRequest(post('pick', { id: '../../x', session: SESSION }), env(), g.fetchImpl)).status, 400);
  assert.equal((await handleRequest(new Request('https://planner.wim.to/places/autocomplete'), env(), g.fetchImpl)).status, 404);
  assert.equal((await handleRequest(post('other', {}), env(), g.fetchImpl)).status, 404);
  assert.ok(!g.calls.some((c) => c.url.startsWith('https://places.googleapis.com')));
});

test('Google out of quota: busy; other failures: places_failed', async () => {
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: SESSION }), env(), google({ auto: [429, {}] }).fetchImpl)).status, 429);
  assert.equal((await handleRequest(post('autocomplete', { input: 'x', session: SESSION }), env(), google({ auto: [403, {}] }).fetchImpl)).status, 502);
});

test('one account may ask so many suggestions a minute, others are not held up (audit 2026-12-23)', async () => {
  let now = 1_800_000_000_000;
  const e = env({ SYNC: { get: async () => null, put: async () => {}, delete: async () => {} } });
  e.WRITER = memoryWriters(e, { clock: () => now });
  const { fetchImpl, calls } = google();
  const ask = async (token) => (await handleRequest(post('autocomplete', { input: 'Kerk', session: SESSION }, token), e, fetchImpl)).status;
  for (let i = 0; i < PLACES_PER_MINUTE; i += 1) assert.equal(await ask('good-1'), 200);
  const sent = calls.filter((c) => c.url.includes('places.googleapis')).length;
  assert.equal(await ask('good-1'), 429);
  assert.equal(calls.filter((c) => c.url.includes('places.googleapis')).length, sent, 'nothing reached Google');
  assert.equal(await ask('good-2'), 200);
  now += 60_000;
  assert.equal(await ask('good-1'), 200);
});

test('and so many a day (audit 2026-12-29)', async () => {
  let now = 1_800_000_000_000;
  const e = env({ SYNC: { get: async () => null, put: async () => {}, delete: async () => {} } });
  e.WRITER = memoryWriters(e, { clock: () => now });
  const { fetchImpl } = google();
  const ask = async () => (await handleRequest(post('autocomplete', { input: 'Kerk', session: SESSION }, 'good-1'), e, fetchImpl)).status;
  for (let i = 0; i < PLACES_PER_DAY; i += 1) {
    if (i % PLACES_PER_MINUTE === 0) now += 60_000;
    assert.equal(await ask(), 200);
  }
  now += 60_000;
  assert.equal(await ask(), 429);
  now += 24 * 60 * 60_000;
  assert.equal(await ask(), 200);
});

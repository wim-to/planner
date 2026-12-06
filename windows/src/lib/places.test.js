import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createPlacesClient, placesLocale, shouldSearch } from './places.js';

const ids = () => {
  let n = 0;
  return () => `session-${++n}`;
};

test('placesLocale: the language of the app, the region of the system', () => {
  assert.deepEqual(placesLocale('nl', 'nl-BE'), { language: 'nl', region: 'be' });
  assert.deepEqual(placesLocale('en', 'en_GB'), { language: 'en', region: 'gb' });
  assert.deepEqual(placesLocale('fr', 'fr'), { language: 'fr' });
  assert.deepEqual(placesLocale('', ''), {});
});

test('shouldSearch: three characters or more, not the picked place again', () => {
  assert.equal(shouldSearch('ca'), false);
  assert.equal(shouldSearch(' caf '), true);
  assert.equal(shouldSearch('Café Mokka, Kerkstraat 1', 'Café Mokka, Kerkstraat 1'), false);
  assert.equal(shouldSearch('x'.repeat(201)), false);
});

test('one session for the suggestions, ended by the pick', async () => {
  const seen = [];
  const request = async (service, req) => {
    seen.push([service, req]);
    if (req.path === 'autocomplete') return { status: 200, data: { suggestions: [{ id: 'p1', main: 'Café Mokka', secondary: 'Antwerpen', text: 'Café Mokka, Antwerpen' }] } };
    return { status: 200, data: { location: 'Café Mokka, Kerkstraat 1, 2000 Antwerpen' } };
  };
  const c = createPlacesClient(request, { where: () => placesLocale('nl', 'nl-BE'), newId: ids() });
  assert.deepEqual(await c.suggest('ca'), []);
  assert.equal(seen.length, 0);
  const list = await c.suggest('café');
  await c.suggest('café mo');
  assert.equal(await c.pick(list[0]), 'Café Mokka, Kerkstraat 1, 2000 Antwerpen');
  await c.suggest('kerk');
  assert.deepEqual(
    seen.map(([s, r]) => [s, r.path, r.body.session]),
    [
      ['places', 'autocomplete', 'session-1'],
      ['places', 'autocomplete', 'session-1'],
      ['places', 'pick', 'session-1'],
      ['places', 'autocomplete', 'session-2'],
    ],
  );
  assert.deepEqual(seen[0][1].body, { input: 'café', session: 'session-1', language: 'nl', region: 'be' });
  assert.equal(seen[2][1].body.id, 'p1');
});

test('not set up on the server: no suggestions, and no more asking', async () => {
  let calls = 0;
  const c = createPlacesClient(async () => (calls++, { status: 503, data: { error: 'not_configured' } }), { newId: ids() });
  assert.deepEqual(await c.suggest('café'), []);
  assert.equal(c.available, false);
  assert.deepEqual(await c.suggest('café mokka'), []);
  assert.equal(calls, 1);
});

test('offline or a failed pick: the suggestion text is the location', async () => {
  const c = createPlacesClient(async () => { throw new Error('offline'); }, { newId: ids() });
  assert.deepEqual(await c.suggest('café'), []);
  assert.equal(await c.pick({ id: 'p1', main: 'Café Mokka', text: 'Café Mokka, Antwerpen' }), 'Café Mokka, Antwerpen');
});

test('reset starts a new session', async () => {
  const sessions = [];
  const c = createPlacesClient(async (s, r) => (sessions.push(r.body.session), { status: 200, data: { suggestions: [] } }), { newId: ids() });
  await c.suggest('café');
  c.reset();
  await c.suggest('café');
  assert.deepEqual(sessions, ['session-1', 'session-2']);
});

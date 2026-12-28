// Maand's endless weeks and the rest of the app: what asks the month to go somewhere, and what doesn't.
import { test } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
import { addDays, parseYMD, ymd } from '../lib/dates.js';
const { useStore } = await import('./useStore.js');
const get = () => useStore.getState();
const asked = () => get().monthJump;

test('Vandaag, the arrows and a search result ask the month to go there, its own scrolling does not', () => {
  get().setView('month');
  const n = asked().n;
  get().setAnchor(new Date(2026, 11, 28));
  assert.deepEqual(asked(), { n: n + 1, show: false });
  get().setAnchor(new Date(2026, 11, 3), { show: true });
  assert.deepEqual(asked(), { n: n + 2, show: true });
  get().monthScrolled(new Date(2027, 0, 1));
  // The title follows, the chosen day stays.
  assert.equal(get().monthShown, '2027-01-01');
  assert.equal(get().device.anchor, '2026-12-03');
  assert.equal(asked().n, n + 2);
});

test('Back from a clicked day keeps the weeks, choosing Maand again goes to its own place', () => {
  get().setView('month');
  const n = asked().n;
  get().openDay(new Date(2027, 0, 14));
  get().back();
  assert.equal(get().device.view, 'month');
  assert.equal(asked().n, n);
  get().setView('month');
  assert.equal(asked().n, n);
  get().setView('week');
  get().setView('month');
  assert.ok(asked().n > n);
});

test('a day opened from the full month goes to the week on a wide window, and Back to the month it was in', () => {
  get().setAnchor(new Date(2026, 11, 28));
  get().setView('month');
  get().monthScrolled(new Date(2027, 1, 1));
  get().openDay(new Date(2027, 1, 10));
  assert.equal(get().device.view, 'week');
  assert.equal(get().device.anchor, '2027-02-10');
  assert.equal(get().monthShown, null);
  get().back();
  assert.deepEqual([get().device.view, get().device.anchor, get().monthShown], ['month', '2026-12-28', '2027-02-01']);
  assert.equal(get().backTo, null);
});

test('from a month scrolled to, the grip goes on to that month and not back to the chosen day', () => {
  get().setAnchor(new Date(2026, 11, 28));
  get().setView('month');
  get().monthScrolled(new Date(2027, 1, 1));
  get().setView('week');
  assert.equal(get().device.anchor, '2027-02-01');
});

test('the arrows go a week on in the week and a month on in the month, which keeps the chosen day', () => {
  get().setView('week');
  get().setAnchor(new Date(2026, 11, 28));
  get().step(1);
  assert.equal(get().device.anchor, '2027-01-04');
  get().setView('month');
  get().step(1);
  assert.deepEqual([get().monthShown, get().device.anchor], ['2027-02-01', '2027-01-04']);
  get().step(-1);
  get().step(-1);
  assert.equal(get().monthShown.slice(0, 7), '2026-12');
});

test('the list keeps its days for a day in it, starts again for another, and its scrolling chooses the day', () => {
  get().setAnchor(new Date(2026, 11, 28));
  const from = get().listFrom;
  const n = get().listJump.n;
  get().listScrolled(parseYMD(ymd(addDays(parseYMD(from), 3))));
  assert.equal(get().device.anchor, ymd(addDays(parseYMD(from), 3)));
  assert.equal(get().listJump.n, n);
  get().setAnchor(new Date(2027, 5, 1));
  assert.equal(get().listFrom, '2027-06-01');
  assert.deepEqual(get().listJump, { n: n + 1, day: '2027-06-01' });
});

// Maand's endless weeks and the rest of the app: what asks the month to go somewhere, and what doesn't.
import { test } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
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
  assert.equal(get().device.anchor, '2027-01-01');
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

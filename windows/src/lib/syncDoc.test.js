import { test } from 'node:test';
import assert from 'node:assert/strict';
import { changedKeys, createSyncDoc, emptyPlanning, mergeDoc } from './syncDoc.js';

function memStorage() {
  const m = {};
  return { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (m[k] = structuredClone(v)) };
}
const noTimer = { setTimer: () => 1, clearTimer: () => {} };

test('changed keys: top level for settings, per key for planning', () => {
  assert.deepEqual(changedKeys('settings', { a: 1, b: 2 }, { a: 1, b: 3, c: 1 }), ['b', 'c']);
  assert.deepEqual(changedKeys('planning', { plans: { x: { ps: '1' } }, meetings: {} }, { plans: { x: { ps: '2' }, y: { ps: '1' } }, meetings: { 'notion:a': { cal: 'c', ev: 'e' } } }), ['plans:x', 'plans:y', 'meetings:notion:a']);
});

test('merge puts the local dirty keys on the remote document, including deletes', () => {
  assert.deepEqual(mergeDoc('settings', { a: 1, b: 1, c: 1 }, { a: 2, b: 1 }, ['a', 'c']), { a: 2, b: 1 });
  const remote = { plans: { x: { ps: 'r' }, z: { ps: 'r' } }, meetings: { 'clickup:1': { cal: 'c', ev: 'e' } } };
  const local = { plans: { x: { ps: 'l' } }, meetings: {} };
  assert.deepEqual(mergeDoc('planning', remote, local, ['plans:x', 'meetings:clickup:1']), { plans: { x: { ps: 'l' }, z: { ps: 'r' } }, meetings: {} });
});

test('save: PUT with the base; a 409 merges and saves again', async () => {
  const puts = [];
  const answers = [
    { status: 409, data: { updatedAt: 50, data: { plans: { other: { ps: 'o' } }, meetings: {} } } },
    { status: 200, data: { updatedAt: 60 } },
  ];
  const seen = [];
  const doc = createSyncDoc({
    name: 'planning',
    kind: 'planning',
    storage: memStorage(),
    initial: emptyPlanning(),
    request: async (method, body) => (puts.push(structuredClone(body)), answers.shift()),
    onData: (d) => seen.push(d),
    ...noTimer,
  });
  doc.change({ plans: { mine: { ps: 'm' } }, meetings: {} });
  assert.equal(await doc.flush(), true);
  assert.equal(puts[0].baseUpdatedAt, 0);
  assert.equal(puts[1].baseUpdatedAt, 50);
  assert.deepEqual(puts[1].data.plans, { other: { ps: 'o' }, mine: { ps: 'm' } });
  assert.equal(doc.isDirty(), false);
  assert.equal(seen.length, 1);
});

test('pull takes the remote copy unless local keys are unsaved; offline keeps them', async () => {
  const storage = memStorage();
  let answer = { status: 200, data: { updatedAt: 10, data: { theme: 'dark', lang: 'en' } } };
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: { theme: 'system', lang: 'nl' }, request: async () => answer, ...noTimer });
  await doc.pull();
  assert.deepEqual(doc.get(), { theme: 'dark', lang: 'en' });
  answer = { status: 0, data: null };
  doc.change({ theme: 'light', lang: 'en' });
  assert.equal(await doc.flush(), false);
  assert.equal(doc.isDirty(), true);
  // After a restart the unsaved change is still there.
  const again = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async () => answer, ...noTimer });
  assert.equal(again.get().theme, 'light');
  assert.equal(again.isDirty(), true);
  answer = { status: 200, data: { updatedAt: 20, data: { theme: 'dark', lang: 'nl' } } };
  const puts = [];
  const third = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async (m, b) => (m === 'PUT' ? (puts.push(b), { status: 200, data: { updatedAt: 21 } }) : answer), ...noTimer });
  await third.pull();
  assert.deepEqual(third.get(), { theme: 'light', lang: 'nl' });
  assert.equal(puts[0].baseUpdatedAt, 20);
});

test('404 means nothing stored yet: the local copy is uploaded when it has changes', async () => {
  const methods = [];
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage: memStorage(), initial: { a: 1 }, request: async (m) => (methods.push(m), m === 'GET' ? { status: 404 } : { status: 200, data: { updatedAt: 1 } }), ...noTimer });
  await doc.pull();
  assert.deepEqual(methods, ['GET']);
  doc.change({ a: 2 });
  await doc.pull();
  assert.deepEqual(methods, ['GET', 'GET', 'PUT']);
});

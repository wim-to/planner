import { test } from 'node:test';
import assert from 'node:assert/strict';
import { changedKeys, clearSyncState, createSyncDoc, emptyPlanning, mergeDoc, syncKey } from './syncDoc.js';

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

test('signing out of the main account forgets both documents: data, base and unsent changes', async () => {
  const storage = memStorage();
  storage.set('planner.sync.settings', { data: { theme: 'dark' }, base: 40, dirty: { theme: 3 } });
  storage.set('planner.sync.planning', { data: { plans: { x: { ps: '1' } }, meetings: {} }, base: 41, dirty: { 'plans:x': 2 } });
  storage.set('planner.device', { main: 'tasks' });
  clearSyncState(storage);
  assert.equal(storage.get(syncKey('settings')), null);
  assert.equal(storage.get(syncKey('planning')), null);
  assert.deepEqual(storage.get('planner.device'), { main: 'tasks' }, 'device-only choices stay');
  assert.equal(syncKey('planning'), 'planner.sync.planning', 'the stored format and key are unchanged');
});

test('reset: the next account starts from the empty document and uploads nothing of the previous one', async () => {
  const storage = memStorage();
  const calls = [];
  let remote = { status: 404, data: null };
  const statuses = [];
  const doc = createSyncDoc({
    name: 'planning',
    kind: 'planning',
    storage,
    initial: emptyPlanning(),
    request: async (method, body) => {
      calls.push([method, body ? structuredClone(body) : null]);
      return method === 'GET' ? remote : { status: 200, data: { updatedAt: 99 } };
    },
    onStatus: (s) => statuses.push(s),
    ...noTimer,
  });
  // The first account planned something that was not sent yet.
  doc.change({ plans: { secret: { ps: '2026-12-01' } }, meetings: { 'notion:a': { cal: 'c', ev: 'e' } } });
  assert.equal(doc.isDirty(), true);
  assert.deepEqual(doc.reset(), emptyPlanning());
  assert.equal(doc.isDirty(), false);
  assert.deepEqual(doc.get(), emptyPlanning());
  assert.equal(storage.get('planner.sync.planning'), null);
  assert.equal(statuses.at(-1), 'saved');
  // The second account has no document yet: nothing is uploaded for it.
  assert.equal(await doc.pull(), true);
  assert.equal(await doc.flush(), true);
  assert.deepEqual(calls, [['GET', null]]);
  // It has one: that one is taken, without anything of the first account in it.
  remote = { status: 200, data: { updatedAt: 7, data: { plans: { own: { ps: '2026-12-05' } }, meetings: {} } } };
  await doc.pull();
  assert.deepEqual(doc.get(), { plans: { own: { ps: '2026-12-05' } }, meetings: {} });
  assert.ok(!calls.some(([m]) => m === 'PUT'));
});

test('reset while a save is on its way: its answer is not taken for the next account', async () => {
  const storage = memStorage();
  let release;
  const doc = createSyncDoc({
    name: 'settings',
    kind: 'settings',
    storage,
    initial: { theme: 'system' },
    request: () => new Promise((resolve) => (release = () => resolve({ status: 200, data: { updatedAt: 55 } }))),
    ...noTimer,
  });
  doc.change({ theme: 'dark' });
  const saving = doc.flush();
  await Promise.resolve();
  doc.reset();
  release();
  assert.equal(await saving, false);
  assert.deepEqual(doc.get(), { theme: 'system' });
  assert.equal(storage.get('planner.sync.settings'), null, 'nothing of the first account is stored again');
});

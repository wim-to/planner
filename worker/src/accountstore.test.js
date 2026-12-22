import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AccountStore, DELETED_MS, IMPORT_MS, isAccountKey } from './accountstore.js';
import { memoryStorage } from './testkit.js';

function kvWith(entries = {}) {
  const map = new Map(Object.entries(entries));
  const kv = {
    map,
    down: false,
    options: new Map(),
    get: async (key, type) => {
      if (kv.down) throw new Error('KV down');
      return map.has(key) ? (type === 'json' ? JSON.parse(map.get(key)) : map.get(key)) : null;
    },
    put: async (key, value, options) => {
      if (kv.down) throw new Error('429');
      map.set(key, value);
      kv.options.set(key, options);
    },
    delete: async (key) => {
      if (kv.down) throw new Error('429');
      map.delete(key);
    },
  };
  return kv;
}

function setup(entries) {
  const clock = { now: 1_000_000 };
  const storage = memoryStorage();
  const kv = kvWith(entries);
  const store = new AccountStore(storage, kv, () => clock.now);
  return { clock, storage, kv, store, fire: () => storage.fire({ alarm: () => store.sweep() }) };
}

const K = 'u:a1:settings';

test('only the keys of one account are kept here; a shared list stays in KV', async () => {
  const { store, storage, kv } = setup({ 'nw:w': '["a"]' });
  for (const key of ['u:1:settings', 'tk:1:notion', 'tki:1:notion', 'tkr:1:notion', 'tko:1:notion', 'gtt:1']) assert.ok(isAccountKey(key), key);
  for (const key of ['nw:w', 'dev:1', 'cs:u:1', 'cs:run:1', '', null]) assert.ok(!isAccountKey(key), String(key));
  assert.deepEqual(await store.get('nw:w', 'json'), ['a']);
  await store.put('nw:w', '[]');
  assert.equal(kv.map.get('nw:w'), '[]');
  await store.delete('nw:w');
  assert.equal(storage.map.size, 0);
});

test('the first read takes KV over; a newer copy KV shows later still counts, until something is saved here', async () => {
  const { clock, store, kv } = setup({ [K]: 'old' });
  assert.equal(await store.get(K), 'old');
  kv.map.set(K, 'newer');
  assert.equal(await store.get(K), 'newer');
  kv.map.delete(K);
  assert.equal(await store.get(K), 'newer', 'KV showing nothing is no deletion');
  kv.down = true;
  assert.equal(await store.get(K), 'newer');
  kv.down = false;
  await store.put(K, 'mine');
  kv.map.set(K, 'late write of an old worker');
  assert.equal(await store.get(K), 'mine');
  clock.now += IMPORT_MS * 2;
  assert.equal(await store.get(K), 'mine');
});

test('after the first minutes KV is not read any more', async () => {
  const { clock, store, kv } = setup({ [K]: 'old' });
  await store.get(K);
  clock.now += IMPORT_MS;
  kv.map.set(K, 'other');
  assert.equal(await store.get(K), 'old');
});

test('KV that fails before anything was taken over is an error, never "nothing there"', async () => {
  const { store, kv } = setup({ [K]: 'x' });
  kv.down = true;
  await assert.rejects(store.get(K));
});

test('something saved while KV was still answering wins', async () => {
  const { store, kv } = setup();
  const { get } = kv;
  kv.get = async () => {
    kv.get = get;
    await store.put(K, 'saved');
    return 'old';
  };
  assert.equal(await store.get(K), 'saved');
  assert.equal(await store.get(K), 'saved');
});

test('a deleted key stays deleted although KV still shows it, and leaves nothing after a day', async () => {
  const { clock, store, kv, storage, fire } = setup({ [K]: 'x' });
  await store.get(K);
  await store.delete(K);
  assert.equal(kv.map.has(K), false);
  kv.map.set(K, 'x'); // KV's lagging copy
  assert.equal(await store.get(K), null);
  kv.map.delete(K);
  assert.equal(storage.alarmAt, clock.now + DELETED_MS);
  clock.now = storage.alarmAt;
  await fire();
  assert.equal(storage.map.size, 0);
  assert.equal(storage.alarmAt, null);
});

test('a copy KV refused is written a minute later, also a deletion', async () => {
  const { clock, store, kv, storage, fire } = setup({ [K]: 'x', 'u:a1:planning': 'p' });
  kv.down = true;
  await store.put(K, 'new');
  await store.delete('u:a1:planning');
  assert.equal(await store.get(K), 'new');
  clock.now = storage.alarmAt;
  await fire();
  assert.ok(storage.alarmAt > clock.now, 'tried again when KV is still down');
  kv.down = false;
  clock.now = storage.alarmAt;
  await fire();
  assert.deepEqual([...kv.map], [[K, 'new']]);
  assert.equal(await store.get(K), 'new');
  clock.now = storage.alarmAt;
  await fire();
  assert.deepEqual([...storage.map.keys()], [K]);
  assert.equal(storage.map.get(K).owed, undefined);
});

test('a deletion while an older copy is on its way to KV still reaches KV', async () => {
  const { clock, store, kv, storage, fire } = setup({ [K]: 'x' });
  kv.down = true;
  await store.put(K, 'new');
  kv.down = false;
  const put = kv.put;
  // The late copy lands after the deletion that happened meanwhile.
  kv.put = async (...args) => {
    kv.put = put;
    clock.now += 1;
    await store.delete(K);
    await put(...args);
  };
  clock.now = storage.alarmAt;
  await fire();
  assert.equal(kv.map.has(K), true, 'the late copy is there');
  clock.now = storage.alarmAt;
  await fire();
  assert.equal(kv.map.has(K), false);
  assert.equal(await store.get(K), null);
});

test('the mark of a deleted key goes only once the copy in KV is gone too (round 7)', async () => {
  const { clock, store, kv, storage, fire } = setup({ [K]: 'x' });
  await store.get(K);
  await store.delete(K);
  // The object stopped before KV heard of the deletion: KV still holds the old sign-in.
  kv.map.set(K, 'x');
  kv.down = true;
  clock.now = storage.alarmAt;
  await fire();
  assert.equal(storage.map.get(K).value, null, 'the mark stays while KV refuses');
  assert.ok(storage.alarmAt > clock.now && storage.alarmAt <= clock.now + 60_000, 'tried again after a minute');
  kv.down = false;
  assert.equal(await store.get(K), null);
  clock.now = storage.alarmAt;
  await fire();
  assert.equal(kv.map.has(K), false);
  assert.equal(await store.get(K), null);
});

test('a key with a time to live goes by itself', async () => {
  const { clock, store, kv, storage, fire } = setup();
  await store.put('tkr:a1:notion', '5', { expirationTtl: 3600 });
  assert.deepEqual(kv.options.get('tkr:a1:notion'), { expirationTtl: 3600 });
  assert.equal(await store.get('tkr:a1:notion'), '5');
  clock.now += 3600 * 1000;
  assert.equal(await store.get('tkr:a1:notion'), null);
  await fire();
  assert.equal(storage.map.size, 0);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { oneAtATime } from './oneAtATime.js';

test('a second call while the first runs is ignored', async () => {
  let runs = 0;
  let release;
  const start = oneAtATime(() => { runs++; return new Promise((r) => { release = r; }); });
  const first = start();
  assert.equal(await start(), false);
  release(true);
  assert.equal(await first, true);
  assert.equal(runs, 1);
});

test('after it finished, or failed, it runs again', async () => {
  let runs = 0;
  const fail = oneAtATime(async () => { runs++; throw new Error('x'); });
  await assert.rejects(fail());
  await assert.rejects(fail());
  assert.equal(runs, 2);
});

test('per key: a second call for the same key waits its turn, another key runs', async () => {
  const { oneAtATimePer } = await import('./oneAtATime.js');
  const runs = [];
  const release = [];
  const tick = oneAtATimePer((r) => r.id, (r) => { runs.push(r.id); return new Promise((res) => release.push(res)); }, false);
  const a = tick({ id: 'a' });
  assert.equal(await tick({ id: 'a' }), false);
  const b = tick({ id: 'b' });
  assert.deepEqual(runs, ['a', 'b']);
  release.forEach((r) => r(true));
  assert.equal(await a, true);
  await b;
  tick({ id: 'a' });
  assert.deepEqual(runs, ['a', 'b', 'a']);
});

test('work whose answer counts: a second call gets the first one\'s answer', async () => {
  const { sharedPer } = await import('./oneAtATime.js');
  let runs = 0;
  let release;
  const stop = sharedPer((e) => e.id, () => { runs += 1; return new Promise((res) => (release = res)); });
  const a = stop({ id: 'a' });
  const b = stop({ id: 'a' });
  release(true);
  assert.deepEqual(await Promise.all([a, b]), [true, true]);
  assert.equal(runs, 1);
  const c = stop({ id: 'a' });
  release(false);
  assert.equal(await c, false);
  assert.equal(runs, 2);
});

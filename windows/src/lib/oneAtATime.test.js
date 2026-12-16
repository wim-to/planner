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

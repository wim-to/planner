import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createSessionGate, isSessionEnded } from './sessionGate.js';

test('a request that still runs when the session ends fails at once; a mark from before no longer counts', async () => {
  const gate = createSessionGate();
  const same = gate.mark();
  assert.equal(await gate.run(Promise.resolve(1)), 1);
  const slow = gate.run(new Promise(() => {}));
  gate.end();
  await assert.rejects(slow, isSessionEnded);
  assert.equal(same(), false);
  assert.equal(gate.mark()(), true);
  assert.equal(await gate.run(Promise.resolve(2)), 2);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { morphFrames, pushed } from './stageMorph.js';

test('the weeks above the opened one go out at the top, those below at the bottom', () => {
  const area = { top: 100, height: 500 };
  const open = { top: 300, height: 100 };
  assert.equal(pushed(200, open, area), -200);
  assert.equal(pushed(300, open, area), 0);
  assert.equal(pushed(400, open, area), 200);
});

test('an item slides from where it was, one that stayed does not move', () => {
  const now = { left: 10, top: 50, width: 80, height: 40 };
  assert.equal(morphFrames(now, now), null);
  assert.deepEqual(morphFrames({ left: 20, top: 20, width: 80, height: 20 }, now), [
    { transform: 'translate(10px, -30px)', width: '80px', height: '20px' },
    { transform: 'none', width: '80px', height: '40px' },
  ]);
});

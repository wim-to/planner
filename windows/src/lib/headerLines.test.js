import test from 'node:test';
import assert from 'node:assert/strict';
import { allDayState, linesIn, rowLines, stackLines } from './headerLines.js';

test('a day without a day line lets its bars start at the top', () => {
  // Day line on column 0 only; a bar over 1..2 and one over 0..1.
  const out = stackLines([['dl0'], [], []], [{ item: 'b1', first: 1, last: 2, line: 0 }, { item: 'b2', first: 0, last: 1, line: 1 }]);
  assert.deepEqual(out, [
    { item: 'dl0', first: 0, last: 0, line: 0 },
    { item: 'b1', first: 1, last: 2, line: 0 },
    { item: 'b2', first: 0, last: 1, line: 1 },
  ]);
  assert.equal(rowLines(out), 2);
  assert.equal(linesIn(out, 2), 1);
  assert.equal(linesIn(out, 1), 2);
});

test('items after the bars take the next free line of their day', () => {
  const out = stackLines([[], []], [{ item: 'b', first: 0, last: 0, line: 0 }], [['r0'], ['r1']]);
  assert.deepEqual(out.map((s) => [s.item, s.line]), [['b', 0], ['r0', 1], ['r1', 0]]);
  assert.equal(rowLines(stackLines([], [])), 0);
});

test('the all-day row only when needed', () => {
  assert.equal(allDayState(0, false), 'none');
  assert.equal(allDayState(0, true), 'drop');
  assert.equal(allDayState(2, false), 'items');
});

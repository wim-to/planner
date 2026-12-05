import { test } from 'node:test';
import assert from 'node:assert/strict';
import { itemsShown, linesThatFit } from './monthCells.js';

test('a month cell fits as many chip lines as its height allows', () => {
  // The smallest row (96 px): three lines, as before.
  assert.equal(linesThatFit(96), 3);
  assert.equal(linesThatFit(140), 5);
  assert.equal(linesThatFit(40), 0);
  // Not measured yet: three.
  assert.equal(linesThatFit(0), 3);
  assert.equal(linesThatFit(undefined), 3);
});

test('a full cell keeps its last line for +N more', () => {
  assert.equal(itemsShown(3, 5), 3);
  assert.equal(itemsShown(5, 5), 5);
  assert.equal(itemsShown(8, 5), 4);
  assert.equal(itemsShown(4, 0), 0);
});

test('an item on several days is one bar on the top line', async () => {
  const { weekLayout } = await import('./monthCells.js');
  const w = weekLayout([['a'], ['vak', 'b'], ['vak'], ['vak', 'c'], [], [], []], 4, (x) => x);
  const bar = w.bars.find((b) => b.item === 'vak');
  assert.deepEqual([bar.first, bar.last, bar.line], [1, 3, 0]);
  assert.equal(w.bars.find((b) => b.item === 'b').line, 1);
  assert.equal(w.bars.find((b) => b.item === 'a').line, 0);
  assert.deepEqual(w.hidden, [0, 0, 0, 0, 0, 0, 0]);
});

test('a full day shows one line less and +N more after it', async () => {
  const { weekLayout } = await import('./monthCells.js');
  const w = weekLayout([['1', '2', '3', '4', '5'], ['x'], [], [], [], [], []], 4, (x) => x);
  assert.deepEqual(w.bars.map((b) => b.item), ['1', '2', '3', 'x']);
  assert.equal(w.hidden[0], 2);
  assert.equal(w.moreLine[0], 3);
});

test('a bar left out on one of its days is left out on all of them', async () => {
  const { weekLayout } = await import('./monthCells.js');
  const w = weekLayout([['bar', '1', '2'], ['bar'], [], [], [], [], []], 1, (x) => x);
  assert.deepEqual(w.bars, []);
  assert.deepEqual([w.hidden[0], w.hidden[1], w.moreLine[1]], [3, 1, 0]);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MONTH_NARROW, barTop, itemsShown, linesThatFit } from './monthCells.js';

test('a month cell fits as many chip lines as its height allows', () => {
  // The smallest row (96 px): three lines, as before.
  assert.equal(linesThatFit(96), 3);
  assert.equal(linesThatFit(140), 5);
  assert.equal(linesThatFit(40), 0);
  // Not measured yet: three.
  assert.equal(linesThatFit(0), 3);
  assert.equal(linesThatFit(undefined), 3);
});

test('a phone-width month has lower chips, so more lines fit the same cell', () => {
  assert.equal(linesThatFit(100, MONTH_NARROW), 5);
  assert.equal(linesThatFit(99, MONTH_NARROW), 4);
  assert.equal(linesThatFit(100), 3);
  assert.equal(linesThatFit(0, MONTH_NARROW), 3);
  // The chips stay inside the cell: the last line ends 2 px above its bottom.
  assert.equal(barTop(4, MONTH_NARROW) + 14, 98);
  assert.equal(barTop(0), 28);
  assert.equal(barTop(2), 72);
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

test('a folded all-day row shows three lines and +N; open, every item', async () => {
  const { allDayRow } = await import('./monthCells.js');
  const days = [['1', '2', '3', '4', '5', '6'], ['x']];
  const folded = allDayRow(days, true, (x) => x);
  assert.deepEqual(folded.bars.map((b) => b.item), ['1', '2', '3', 'x']);
  assert.deepEqual([folded.hidden[0], folded.moreLine[0], folded.lines, folded.foldable], [3, 3, 4, true]);
  const open = allDayRow(days, false, (x) => x);
  assert.equal(open.bars.length, 7);
  assert.deepEqual([open.lines, open.foldable], [6, true]);
});

test('an all-day row with four lines or fewer has nothing to fold', async () => {
  const { allDayRow } = await import('./monthCells.js');
  const row = allDayRow([['1', '2', '3', '4'], []], true, (x) => x);
  assert.deepEqual([row.bars.length, row.lines, row.foldable, row.hidden[0]], [4, 4, false, 0]);
  assert.equal(allDayRow([[], []], true, (x) => x).lines, 0);
});

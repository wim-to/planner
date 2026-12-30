import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MONTH_NARROW, allDayMax, allDayRoom, allDayRow, barTop, itemsShown, linesThatFit, weekLayout } from './monthCells.js';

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

test('an item on several days is one bar on the top line', () => {
  const w = weekLayout([['a'], ['vak', 'b'], ['vak'], ['vak', 'c'], [], [], []], 4, (x) => x);
  const bar = w.bars.find((b) => b.item === 'vak');
  assert.deepEqual([bar.first, bar.last, bar.line], [1, 3, 0]);
  assert.equal(w.bars.find((b) => b.item === 'b').line, 1);
  assert.equal(w.bars.find((b) => b.item === 'a').line, 0);
  assert.deepEqual(w.hidden, [0, 0, 0, 0, 0, 0, 0]);
});

test('a full day shows one line less and +N more after it', () => {
  const w = weekLayout([['1', '2', '3', '4', '5'], ['x'], [], [], [], [], []], 4, (x) => x);
  assert.deepEqual(w.bars.map((b) => b.item), ['1', '2', '3', 'x']);
  assert.equal(w.hidden[0], 2);
  assert.equal(w.moreLine[0], 3);
});

test('a bar makes room only on the day that is full', () => {
  const w = weekLayout([['bar', '1', '2'], ['bar'], [], [], [], [], []], 1, (x) => x);
  assert.deepEqual(w.bars.map((b) => [b.item, b.first, b.last, b.line]), [['bar', 1, 1, 0]]);
  assert.deepEqual([w.hidden[0], w.hidden[1], w.moreLine[0]], [3, 0, 0]);
});

test('a bar goes above the one-day items, whatever the order of the calendars (Wim, 2026-12-30)', () => {
  // 'b' comes first in the order, but above the bar 'v' it would leave an empty line on the other day.
  const rank = { b: 0, v: 1, a: 2 };
  const w = weekLayout([['a', 'v'], ['v', 'b']], Infinity, (x) => x, { compare: (x, y) => rank[x] - rank[y] });
  assert.deepEqual(w.bars.map((b) => [b.item, b.first, b.last, b.line]), [['v', 0, 1, 0], ['b', 1, 1, 1], ['a', 0, 0, 1]]);
});

test('an item over midnight goes before the ones of one day, after the whole-day bars', () => {
  const order = { compare: (x, y) => (x < y ? -1 : 1), whole: (x) => x.startsWith('w') };
  const w = weekLayout([['1', '2night', 'wbar'], ['2night', 'w', 'wbar']], Infinity, (x) => x, order);
  assert.deepEqual(w.bars.map((b) => [b.item, b.line]), [['wbar', 0], ['2night', 1], ['w', 2], ['1', 2]]);
});

test('the all-day row shows six lines before it folds, fewer in a low window', () => {
  assert.equal(allDayMax(900), 6);
  assert.equal(allDayMax(260), 4);
  assert.equal(allDayMax(100), 3);
  // The folded lines and "+N" always fit without scrolling.
  assert.equal(allDayRoom(189), 92);
  assert.equal(allDayRoom(900), 360);
});

test('a folded all-day row shows as many lines as asked and +N; open, every item', () => {
  const days = [['1', '2', '3', '4', '5', '6'], ['x']];
  const folded = allDayRow(days, 3, (x) => x);
  assert.deepEqual(folded.bars.map((b) => b.item), ['1', '2', '3', 'x']);
  assert.deepEqual([folded.hidden[0], folded.moreLine[0], folded.lines], [3, 3, 4]);
  const open = allDayRow(days, Infinity, (x) => x);
  assert.deepEqual([open.bars.length, open.lines], [7, 6]);
});

test('one line more than asked has nothing to fold', () => {
  const row = allDayRow([['1', '2', '3', '4'], []], 3, (x) => x);
  assert.deepEqual([row.bars.length, row.lines, row.hidden[0]], [4, 4, 0]);
  assert.equal(allDayRow([[], []], 3, (x) => x).lines, 0);
});

test('all-day events make room first, one line at a time (Wim, 2026-12-29)', () => {
  const allDay = (x) => x.startsWith('a');
  const fold = (days, fit) => weekLayout(days, fit, (x) => x, { compare: (x, y) => x.localeCompare(y), whole: allDay, folds: allDay });
  const shown = (fit) => {
    const w = fold([['a1', 'a2', 'a3', 'a4', 'm1', 'm2']], fit);
    return [w.bars.map((b) => b.item).join(' '), w.hidden[0]];
  };
  assert.deepEqual(shown(6), ['a1 a2 a3 a4 m1 m2', 0]);
  assert.deepEqual(shown(5), ['a1 a2 m1 m2', 2]);
  assert.deepEqual(shown(4), ['a1 m1 m2', 3]);
  // One all-day event left: only now the others fold.
  assert.deepEqual(shown(3), ['a1 m1', 4]);
  // One of several days makes room only where there is too little.
  const w = fold([['a1', 'a2', 'm1', 'm2'], ['a2']], 3);
  assert.deepEqual(w.bars.map((b) => [b.item, b.first, b.line]), [['a2', 0, 0], ['m1', 0, 1]]);
  assert.deepEqual(w.hidden, [2, 0]);
  assert.deepEqual(w.moreLine, [2, 0]);
});

test('items with times go by their real start, not by the clock (audit 2026-12-29, round 6)', () => {
  // Night: Monday 22:00 to Tuesday 02:00. Trip: Tuesday 10:00 to Wednesday 11:00.
  const night = { id: 'night', start: 1320 };
  const trip = { id: 'trip', start: 600 };
  const { bars } = weekLayout([[night], [trip, { ...night, start: 0 }], [{ ...trip, start: 0 }]], 5, (x) => x.id, { compare: (a, b) => a.start - b.start, whole: () => false });
  assert.deepEqual(bars.map((b) => [b.item.id, b.line]), [['night', 0], ['trip', 1]]);
});

test('one full day takes no long event off the days with room (Wim, 2026-12-30)', () => {
  const allDay = (x) => x.startsWith('a');
  const order = { compare: (x, y) => x.localeCompare(y), whole: allDay, folds: allDay };
  const long = ['a1', 'a2'];
  const week = (fit, full) => weekLayout([1, 3, 0, 1, 1, 1, 1].map((k, c) => [...long, ...Array.from({ length: c === full ? 5 : k }, (_, i) => `m${c}${i}`)]), fit, (x) => x, order);
  // The last day is full: its one-day items make room, the bars stay whole.
  const end = week(6, 6);
  assert.deepEqual(end.hidden, [0, 0, 0, 0, 0, 0, 2]);
  assert.deepEqual(end.bars.filter((b) => allDay(b.item)).map((b) => [b.item, b.first, b.last, b.line]), [['a1', 0, 6, 0], ['a2', 0, 6, 1]]);
  assert.deepEqual(end.bars.filter((b) => b.first === 6).map((b) => b.item), ['m60', 'm61', 'm62']);
  // Too many bars on a day in the middle: the last makes room there only, and goes on after it.
  const many = weekLayout([['a1', 'a2'], ['a1', 'a2'], ['a1', 'a2', 'b', 'c'], ['a1', 'a2', 'b', 'c'], ['a1', 'a2']], 3, (x) => x, order);
  assert.deepEqual(many.hidden, [0, 0, 2, 2, 0]);
  assert.deepEqual(many.bars.map((b) => [b.item, b.first, b.last, b.line]), [['a1', 0, 4, 0], ['a2', 0, 4, 1]]);
  const cut = weekLayout([['a1'], ['a1', 'a0'], ['a0', 'a1'], ['a1']], 1, (x) => x, order);
  assert.deepEqual(cut.bars.map((b) => [b.item, b.first, b.last]), [['a1', 0, 0], ['a1', 3, 3]]);
});

test('a bar that its neighbours push too low takes the free line above it', () => {
  // The last day has two items; "z" would be on a third line, under a bar that starts low.
  const w = weekLayout([['a', 'b'], ['b', 'c'], ['c', 'z']], 2, (x) => x, { compare: (x, y) => x.localeCompare(y) });
  assert.deepEqual(w.hidden, [0, 0, 0]);
  assert.deepEqual(w.bars.map((b) => [b.item, b.line]), [['b', 0], ['c', 1], ['a', 1], ['z', 0]]);
});

test('a day never shows more lines than fit, and hides nothing while it has room', () => {
  let seed = 7;
  const random = (k) => { seed = (seed * 1103515245 + 12345) % 2147483648; return Math.floor((seed / 2147483648) * k); };
  for (let round = 0; round < 500; round += 1) {
    const days = Array.from({ length: 7 }, () => []);
    for (let i = random(14); i >= 0; i -= 1) {
      const first = random(7);
      const last = random(3) ? first : Math.min(6, first + random(7));
      for (let c = first; c <= last; c += 1) days[c].push(`${random(2) && first < last ? 'a' : 'm'}${i}-${first}-${last}`);
    }
    // One name per item on all its days.
    const same = days.map((d) => d.map((x) => x.slice(1)));
    const fit = random(8);
    const w = weekLayout(same, fit, (x) => x, { compare: (x, y) => x.localeCompare(y), folds: (x) => x.split('-')[1] !== x.split('-')[2] });
    same.forEach((items, c) => {
      const shown = w.bars.filter((b) => c >= b.first && c <= b.last);
      assert.equal(shown.length + w.hidden[c], items.length);
      assert.equal(new Set(shown.map((b) => b.line)).size, shown.length);
      assert.ok(shown.every((b) => b.line < (w.hidden[c] ? w.moreLine[c] : fit)));
      if (w.hidden[c]) assert.ok(fit === 0 || w.moreLine[c] < fit);
    });
  }
});

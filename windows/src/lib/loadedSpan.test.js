import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createLoadGuard, inBoth, loadVerdict, loadedSpan, mergeLoaded, nearEdge, withSoon } from './loadedSpan.js';

const DAY = 86400000;
const d = (n) => new Date(n * DAY);
const span = (s) => [s.from.getTime() / DAY, s.to.getTime() / DAY];

test('loaded span: nothing yet, touching, far away', () => {
  assert.deepEqual(span(loadedSpan(null, d(10), d(50))), [10, 50]);
  assert.deepEqual(span(loadedSpan({ from: d(0), to: d(40) }, d(40), d(80))), [0, 80]);
  assert.deepEqual(span(loadedSpan({ from: d(30), to: d(80) }, d(0), d(45))), [0, 80]);
  assert.deepEqual(span(loadedSpan({ from: d(0), to: d(40) }, d(200), d(240))), [200, 240]);
});

test('loaded span: too long is cut on the old side, the new stretch stays whole', () => {
  assert.deepEqual(span(loadedSpan({ from: d(0), to: d(110) }, d(100), d(150))), [30, 150]);
  assert.deepEqual(span(loadedSpan({ from: d(40), to: d(150) }, d(0), d(50))), [0, 120]);
});

test('loaded span: a new stretch longer than the most that is kept stays whole (Planning scrolled on)', () => {
  assert.deepEqual(span(loadedSpan({ from: d(0), to: d(110) }, d(0), d(160))), [0, 160]);
  assert.deepEqual(span(loadedSpan({ from: d(50), to: d(170) }, d(10), d(170))), [10, 170]);
});

test('the coming days come along: in the stretch when they touch it, else on their own', () => {
  const day = (m, n) => new Date(2026, m, n);
  const now = new Date(2026, 11, 23, 17, 30);
  assert.deepEqual(withSoon(day(10, 24), day(12, 9), now), { from: day(10, 24), to: day(12, 9), soon: null });
  assert.deepEqual(withSoon(day(10, 24), day(11, 28), now), { from: day(10, 24), to: day(12, 7), soon: null });
  assert.deepEqual(withSoon(day(12, 1), day(13, 14), now), { from: day(11, 22), to: day(13, 14), soon: null });
  assert.deepEqual(withSoon(day(15, 1), day(16, 14), now), { from: day(15, 1), to: day(16, 14), soon: { from: day(11, 22), to: day(12, 7) } });
  assert.deepEqual(withSoon(day(8, 1), day(9, 14), now), { from: day(8, 1), to: day(9, 14), soon: { from: day(11, 22), to: day(12, 7) } });
});

test('merge: old outside stays, inside and loaded again take the new load', () => {
  const old = [
    { id: 'before', start: d(5), end: d(5.1) },
    { id: 'inside-old', start: d(25), end: d(25.1) },
    { id: 'across', start: d(19), end: d(21) },
    { id: 'too-far', start: d(-50), end: d(-49) },
  ];
  const loaded = [{ id: 'inside-new', start: d(26), end: d(26.1) }, { id: 'across', start: d(19), end: d(22) }];
  const out = mergeLoaded(old, loaded, d(20), d(40), { from: d(0), to: d(40) });
  assert.deepEqual(out.map((x) => x.id), ['before', 'inside-new', 'across']);
  assert.equal(out.find((x) => x.id === 'across').end.getTime(), d(22).getTime());
});

test('merge: an old running timer never stays; items without an end count by their start', () => {
  const keep = (x) => !x.running;
  assert.deepEqual(mergeLoaded([{ id: 'run', start: d(5), end: null, running: true }], [], d(20), d(40), { from: d(0), to: d(40) }, { keep }), []);
  const old = [{ id: 'at-from', start: d(20), end: null }, { id: 'just-before', start: new Date(20 * DAY - 1), end: null }];
  assert.deepEqual(mergeLoaded(old, [], d(20), d(40), { from: d(0), to: d(40) }).map((x) => x.id), ['just-before']);
});

test('prefetch only near the edge of what is loaded', () => {
  const loaded = { from: d(0), to: d(45) };
  assert.equal(nearEdge({ start: d(35), end: d(42) }, loaded), true);
  assert.equal(nearEdge({ start: d(3), end: d(10) }, loaded), true);
  assert.equal(nearEdge({ start: d(20), end: d(27) }, loaded), false);
  assert.equal(nearEdge({ start: d(50), end: d(57) }, loaded), false);
  assert.equal(nearEdge({ start: d(20), end: d(27) }, null), false);
});

test('an older load never overwrites what a newer one or a local write put there', () => {
  assert.equal(loadVerdict({ n: 2, epoch: 0 }, { started: 2, epoch: 0 }), 'use');
  assert.equal(loadVerdict({ n: 1, epoch: 0 }, { started: 2, epoch: 0 }), 'superseded');
  assert.equal(loadVerdict({ n: 2, epoch: 0 }, { started: 2, epoch: 1 }), 'outdated');
  assert.equal(loadVerdict({ n: 1, epoch: 0 }, { started: 2, epoch: 1 }), 'superseded', 'the newer load deals with the write');
  assert.equal(loadVerdict(null, { started: 0, epoch: 0 }), 'superseded');

  const guard = createLoadGuard();
  const first = guard.begin();
  assert.equal(guard.verdict(first), 'use');
  const second = guard.begin();
  assert.equal(guard.verdict(first), 'superseded');
  assert.equal(guard.verdict(second), 'use');
  guard.wrote();
  assert.equal(guard.verdict(second), 'outdated');
  const third = guard.begin();
  assert.equal(guard.verdict(third), 'use', 'a load started after the write sees it');
  assert.equal(guard.verdict(second), 'superseded');
});

test('events and tracked time together count only for the days both are loaded for', () => {
  assert.deepEqual(span(inBoth({ from: d(0), to: d(300) }, { from: d(50), to: d(100) })), [50, 100]);
  assert.equal(inBoth({ from: d(0), to: d(40) }, { from: d(60), to: d(90) }), null);
  assert.equal(inBoth({ from: d(0), to: d(40) }, null), null);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { deepEqual, merge3 } from './merge3.js';

test('nothing changed here: the remote copy as it is', () => {
  const base = { a: 1, b: { c: 2 } };
  assert.deepEqual(merge3({ a: 5, b: { c: 9 } }, structuredClone(base), base), { a: 5, b: { c: 9 } });
});

test('changes on both sides in different keys, as deep as they go', () => {
  const base = { a: 1, b: { c: 1, d: 1 }, e: 1 };
  const remote = { a: 2, b: { c: 1, d: 2 }, e: 1 };
  const local = { a: 1, b: { c: 3, d: 1 } };
  assert.deepEqual(merge3(remote, local, base), { a: 2, b: { c: 3, d: 2 } });
});

test('the same value changed on both sides: this device wins', () => {
  assert.deepEqual(merge3({ a: 'r' }, { a: 'l' }, { a: 'b' }), { a: 'l' });
});

test('lists with ids merge per item; added, removed and reordered items', () => {
  const base = [{ id: 'a', n: 1 }, { id: 'b', n: 1 }, { id: 'c', n: 1 }];
  const remote = [{ id: 'a', n: 2 }, { id: 'b', n: 1 }, { id: 'c', n: 1 }, { id: 'r', n: 1 }];
  const local = [{ id: 'a', n: 1 }, { id: 'b', n: 5 }, { id: 'l', n: 1 }];
  assert.deepEqual(merge3(remote, local, base), [{ id: 'a', n: 2 }, { id: 'b', n: 5 }, { id: 'r', n: 1 }, { id: 'l', n: 1 }]);
  const moved = [base[2], base[0], base[1]];
  assert.deepEqual(merge3(remote, moved, base).map((x) => x.id), ['c', 'a', 'b', 'r']);
});

test('lists without ids are one value', () => {
  assert.deepEqual(merge3({ s: [1, 2, 3] }, { s: [1] }, { s: [1, 2] }), { s: [1] });
});

test('deepEqual ignores key order', () => {
  assert.equal(deepEqual({ a: 1, b: [1, { c: 2, d: 3 }] }, { b: [1, { d: 3, c: 2 }], a: 1 }), true);
  assert.equal(deepEqual({ a: 1 }, { a: 1, b: 2 }), false);
});

test('a plan or a meeting link changed on both sides is never half of each', () => {
  const base = { plans: { a: { ps: '09:00', pe: '10:00' } }, meetings: { t: { cal: 'c', ev: '1', o: 0 } } };
  // The other device moved it, this one only made it longer.
  const remote = { plans: { a: { ps: '14:00', pe: '15:00' }, n: { ps: '08:00', pe: '08:30' } }, meetings: { t: { cal: 'd', ev: '2' } } };
  const local = { plans: { a: { ps: '09:00', pe: '11:00' }, n: { ps: '16:00' } }, meetings: { t: { cal: 'c', ev: '3', o: 0 } } };
  assert.deepEqual(merge3(remote, local, base), { plans: { a: { ps: '09:00', pe: '11:00' }, n: { ps: '16:00' } }, meetings: { t: { cal: 'c', ev: '3' } } });
  // Changed only over there: theirs, whole; what this version doesn't know stays.
  assert.deepEqual(merge3({ a: { ps: '14:00', pe: '15:00', x: 1 } }, { a: { ps: '09:00', pe: null } }, { a: { ps: '09:00' } }), { a: { ps: '14:00', pe: '15:00', x: 1 } });
  // The settings' list of calendars has the same name and still merges per calendar.
  assert.deepEqual(merge3({ cal: { x: 1, y: 2 } }, { cal: { x: 3, y: 1 } }, { cal: { x: 1, y: 1 } }), { cal: { x: 3, y: 2 } });
});

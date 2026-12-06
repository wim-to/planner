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

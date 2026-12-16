import { test } from 'node:test';
import assert from 'node:assert/strict';
import { move, within } from './listReorder.js';

test('move: one place up or down; out of range keeps the list', () => {
  assert.deepEqual(move(['a', 'b', 'c'], 0, 1), ['b', 'a', 'c']);
  assert.deepEqual(move(['a', 'b', 'c'], 2, 1), ['a', 'c', 'b']);
  const l = ['a', 'b'];
  assert.equal(move(l, 0, 2), l);
  assert.equal(move(l, 1, 1), l);
  assert.deepEqual(move(null, 0, 1), []);
});

test('within: the part keeps the places it held in the whole order', () => {
  assert.deepEqual(within(['a', 'x', 'b', 'y', 'c'], ['c', 'a', 'b']), ['c', 'x', 'a', 'y', 'b']);
  assert.deepEqual(within(['a', 'b'], ['b', 'new', 'a']), ['b', 'a', 'new']);
  assert.deepEqual(within([], ['a']), ['a']);
});

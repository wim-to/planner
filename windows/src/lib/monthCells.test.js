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

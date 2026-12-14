import { test } from 'node:test';
import assert from 'node:assert/strict';
import { popPage, pushPage } from './settingsNav.js';

test('back returns to where each page was, deepest first', () => {
  let stack = pushPage([], { kind: 'project', id: 'p1' }, 'pe-p1', 640);
  stack = pushPage(stack, { kind: 'part', id: 'p1', part: 'sources' }, 'pp-sources', 220);
  assert.equal(stack.length, 2);
  const one = popPage(stack);
  assert.deepEqual(one.spot, { scroll: 220, from: 'pp-sources' });
  const two = popPage(one.stack);
  assert.deepEqual(two.spot, { scroll: 640, from: 'pe-p1' });
  assert.deepEqual(two.stack, []);
});

test('an empty stack has nothing to go back to; a bad scroll is the top', () => {
  assert.deepEqual(popPage([]), { stack: [], spot: null });
  assert.equal(pushPage(null, { kind: 'x' }, null, undefined)[0].scroll, 0);
});

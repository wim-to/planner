import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createJustSent, SENT_MS } from './justSent.js';

test('an item whose create was just sent stays when a load does not have it yet', () => {
  let clock = 1000;
  const sent = createJustSent(() => clock);
  const local = [{ id: 'a' }, { id: 'b' }];
  assert.deepEqual(sent.keep([], local), [], 'nothing was sent: the service decides');
  sent.note('a');
  assert.deepEqual(sent.keep([], local), [{ id: 'a' }]);
  assert.deepEqual(sent.keep([{ id: 'a', fresh: true }], local), [{ id: 'a', fresh: true }], 'the loaded version wins');
  assert.deepEqual(sent.keep([{ id: 'c' }], []), [{ id: 'c' }], 'deleted here meanwhile: not brought back');
});

test('after a minute the service decides: an item deleted elsewhere goes away', () => {
  let clock = 1000;
  const sent = createJustSent(() => clock);
  sent.note('a');
  clock += SENT_MS - 1;
  assert.equal(sent.has('a'), true);
  clock += 1;
  assert.equal(sent.has('a'), false);
  assert.deepEqual(sent.keep([], [{ id: 'a' }]), []);
  sent.note('b');
  sent.clear();
  assert.equal(sent.has('b'), false);
});

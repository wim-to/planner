import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createDwell } from './dragDwell.js';

function setup() {
  let timer = null;
  let settled = null;
  const opened = [];
  const d = createDwell({ settle: (f) => (settled = f), wait: (f) => ((timer = f), 1), stop: () => (timer = null) });
  return { d, opened, over: (k) => d.over(k, 100, () => opened.push(k)), pass: () => timer && [timer, (timer = null)][0](), settle: () => settled() };
}

test('what an item is held on opens, passing over it does not', () => {
  const s = setup();
  s.over('a');
  s.d.out('a');
  s.pass();
  assert.deepEqual(s.opened, []);
  s.over('a');
  s.over('a');
  s.over('b');
  s.pass();
  assert.deepEqual(s.opened, ['b']);
});

test('what lies under the pointer after opening counts only once the pointer left it', () => {
  const s = setup();
  s.over('week');
  s.pass();
  s.over('close');
  s.settle();
  s.over('close');
  s.pass();
  assert.deepEqual(s.opened, ['week']);
  s.d.out('close');
  s.over('close');
  s.pass();
  assert.deepEqual(s.opened, ['week', 'close']);
});

test('with nothing under it after opening, the next thing counts at once', () => {
  const s = setup();
  s.over('week');
  s.pass();
  s.settle();
  s.over('day');
  s.pass();
  assert.deepEqual(s.opened, ['week', 'day']);
});

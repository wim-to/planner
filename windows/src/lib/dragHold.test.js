import { test } from 'node:test';
import assert from 'node:assert/strict';
import { pressEnd } from './dragHold.js';

test('a touch hold decides at release: moved drops, still opens the menu the browser asked for', () => {
  assert.equal(pressEnd({ touch: false, dragging: false }), 'click');
  assert.equal(pressEnd({ touch: false, dragging: true, moved: false }), 'drop');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: true, menuAsked: true }), 'drop');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: false, menuAsked: true }), 'menu');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: false, menuAsked: false }), 'none');
});

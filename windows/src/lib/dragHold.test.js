import { test } from 'node:test';
import assert from 'node:assert/strict';
import { afterTouch, pressEnd, swallowTouchEnd } from './dragHold.js';

test('a touch hold decides at release: moved drops, still opens the menu the browser asked for', () => {
  assert.equal(pressEnd({ touch: false, dragging: false }), 'click');
  assert.equal(pressEnd({ touch: false, dragging: true, moved: false }), 'drop');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: true, menuAsked: true }), 'drop');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: false, menuAsked: true }), 'menu');
  assert.equal(pressEnd({ touch: true, dragging: true, moved: false, menuAsked: false }), 'none');
});

const touchEvent = (type) => new Event(type, { cancelable: true });

test('a tap opens once the touch ended, and the click the browser would send after it does not come', () => {
  const win = new EventTarget();
  let opened = 0;
  afterTouch(win, () => { opened += 1; });
  assert.equal(opened, 0, 'not on pointerup: the mouse events still come');
  const end = touchEvent('touchend');
  win.dispatchEvent(end);
  assert.equal(opened, 1);
  assert.equal(end.defaultPrevented, true);
  const next = touchEvent('touchend');
  win.dispatchEvent(next);
  assert.equal(opened, 1);
  assert.equal(next.defaultPrevented, false, 'the next tap is its own');
});

test('a tap whose item left the page still opens', async () => {
  let opened = 0;
  afterTouch(new EventTarget(), () => { opened += 1; }, 5);
  await new Promise((resolve) => setTimeout(resolve, 20));
  assert.equal(opened, 1);
});

test('letting go after a hold that opened something is no tap on it; the tap after that is', () => {
  const win = new EventTarget();
  swallowTouchEnd(win);
  const [end, next] = [touchEvent('touchend'), touchEvent('touchend')];
  win.dispatchEvent(end);
  win.dispatchEvent(next);
  assert.deepEqual([end.defaultPrevented, next.defaultPrevented], [true, false]);
});

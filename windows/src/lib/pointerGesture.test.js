import { test } from 'node:test';
import assert from 'node:assert/strict';
import { gestureRunning, pointerGesture } from './pointerGesture.js';

const event = (type, props = {}) => Object.assign(new Event(type, { cancelable: true }), props);
function gesture(target) {
  const seen = [];
  pointerGesture({ onMove: (e) => seen.push(`move ${e.clientY}`), onDone: () => seen.push('done'), onCancel: () => seen.push('cancel') }, target);
  return seen;
}

test('releasing the pointer finishes the gesture, once', () => {
  const target = new EventTarget();
  const seen = gesture(target);
  assert.equal(gestureRunning(), true);
  target.dispatchEvent(event('pointermove', { clientY: 5 }));
  target.dispatchEvent(event('pointerup'));
  target.dispatchEvent(event('pointerup'));
  target.dispatchEvent(event('pointermove', { clientY: 9 }));
  assert.deepEqual(seen, ['move 5', 'done']);
  assert.equal(gestureRunning(), false);
});

test('Escape gives the gesture up: nothing is saved when the pointer is released after it', () => {
  const target = new EventTarget();
  const seen = gesture(target);
  // Another key leaves it alone.
  target.dispatchEvent(event('keydown', { key: 'a' }));
  assert.equal(gestureRunning(), true);
  const escape = event('keydown', { key: 'Escape' });
  let reached = false;
  target.addEventListener('keydown', () => (reached = true));
  target.dispatchEvent(escape);
  assert.equal(escape.defaultPrevented, true);
  assert.equal(gestureRunning(), false);
  target.dispatchEvent(event('pointerup'));
  assert.deepEqual(seen, ['cancel']);
  assert.equal(reached, false, 'nothing else hears this Escape');
});

test('a pointer the system took over gives it up too, and two gestures count apart', () => {
  const a = new EventTarget();
  const b = new EventTarget();
  const seenA = gesture(a);
  const seenB = gesture(b);
  a.dispatchEvent(event('pointercancel'));
  assert.deepEqual(seenA, ['cancel']);
  assert.equal(gestureRunning(), true);
  b.dispatchEvent(event('pointerup'));
  assert.deepEqual(seenB, ['done']);
  assert.equal(gestureRunning(), false);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { gestureRunning, pointerGesture, pullEdge } from './pointerGesture.js';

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

const wait = (ms) => new Promise((done) => setTimeout(done, ms));
function press(target, pointerType) {
  const seen = [];
  pullEdge({ pointerType, clientX: 0, clientY: 100 }, { pull: () => seen.push('pull'), tap: () => seen.push('tap') }, target, 20);
  return seen;
}

test('a block\'s edge: a mouse pulls it at once, a finger only after a hold, so a swipe scrolls (audit 2026-12-29, round 4)', async () => {
  assert.deepEqual(press(new EventTarget(), 'mouse'), ['pull']);

  const swipe = new EventTarget();
  const swiped = press(swipe, 'touch');
  swipe.dispatchEvent(event('pointermove', { clientX: 0, clientY: 90 }));
  await wait(40);
  assert.deepEqual(swiped, []);

  const hold = new EventTarget();
  const held = press(hold, 'touch');
  const early = event('touchmove');
  hold.dispatchEvent(early);
  assert.equal(early.defaultPrevented, false, 'before the hold the page may scroll');
  await wait(40);
  const late = event('touchmove');
  hold.dispatchEvent(late);
  assert.equal(late.defaultPrevented, true);
  hold.dispatchEvent(event('pointerup'));
  assert.deepEqual(held, ['pull']);

  const taps = new EventTarget();
  const tapped = press(taps, 'touch');
  taps.dispatchEvent(event('pointerup'));
  await wait(150);
  assert.deepEqual(tapped, ['tap']);
});

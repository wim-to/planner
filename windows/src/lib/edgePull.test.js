import { test } from 'node:test';
import assert from 'node:assert/strict';
import { PULL_TOUCH, createEdgePull } from './edgePull.js';

const END = { top: false, end: true };
const TOP = { top: true, end: false };
const IN = { top: false, end: false };

test('a wheel that scrolls to the end stops there; turned on it goes to the next day once', () => {
  const p = createEdgePull();
  assert.equal(p.wheel(100, IN, 0), 0);
  assert.equal(p.wheel(100, END, 50), 0);
  assert.equal(p.wheel(100, END, 100), 0);
  assert.equal(p.wheel(100, END, 150), 0);
  // After a rest it is a new movement, and a shorter one does.
  assert.equal(p.wheel(100, END, 600), 0);
  assert.equal(p.wheel(100, END, 650), 1);
  // The rest of the same movement doesn't go on to the day after.
  assert.equal(p.wheel(300, END, 700), 0);
  assert.equal(p.wheel(300, END, 750), 0);
  assert.equal(p.wheel(-200, TOP, 1200), -1);
});

test('one long turn goes on too, only later', () => {
  const p = createEdgePull();
  p.wheel(100, IN, 0);
  const out = Array.from({ length: 6 }, (_, i) => p.wheel(100, END, 50 * (i + 1)));
  assert.deepEqual(out, [0, 0, 0, 0, 1, 0]);
});

test('a finger has to pull on past the end, and gets one day per touch', () => {
  const p = createEdgePull();
  assert.equal(p.touch(500, IN), 0);
  assert.equal(p.touch(400, END), 0);
  assert.equal(p.touch(400 - PULL_TOUCH + 1, END), 0);
  assert.equal(p.touch(400 - PULL_TOUCH, END), 1);
  assert.equal(p.touch(0, END), 0);
  p.lift();
  assert.equal(p.touch(100, TOP), 0);
  assert.equal(p.touch(100 + PULL_TOUCH, TOP), -1);
});

test('hours that fit on the screen take a pull either way', () => {
  const p = createEdgePull();
  p.touch(300, { top: true, end: true });
  assert.equal(p.touch(300 + PULL_TOUCH, { top: true, end: true }), -1);
});

test('scrolling back into the hours forgets the pull', () => {
  const p = createEdgePull();
  p.touch(400, END);
  p.touch(350, END);
  p.touch(420, IN);
  assert.equal(p.touch(380, END), 0);
  assert.equal(p.touch(300, END), 0);
  assert.equal(p.touch(284, END), 1);
});

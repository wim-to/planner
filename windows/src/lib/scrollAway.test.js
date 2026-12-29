import test from 'node:test';
import assert from 'node:assert/strict';
import { SCROLL_START, SETTLE_MS, scrollStep } from './scrollAway.js';

/** Scrolls through [tops] one event at a time, 400 ms apart (each settled); returns each `hidden`. */
function run(tops, { room = 2000, spare = 200, from = SCROLL_START } = {}) {
  let s = from;
  let now = 1000;
  return tops.map((top) => {
    now += 400;
    s = scrollStep(s, { top, room, spare, now });
    return s.hidden;
  });
}

test('scrolling down hides the bars, the first scroll up brings them back', () => {
  assert.deepEqual(run([10, 20, 30]), [false, true, true]);
  // Up by more than a step: back at once, wherever the list is.
  assert.deepEqual(run([10, 20, 400, 600, 800, 780]), [false, true, true, true, true, false]);
});

test('small moves and the jitter of a resize change nothing', () => {
  assert.deepEqual(run([105, 102, 107, 104], { from: { ...SCROLL_START, last: 100 } }), [false, false, false, false]);
  // Right after hiding, the scroller grows and its scrollTop jumps back: ignored while it settles.
  let s = scrollStep({ ...SCROLL_START, last: 30, acc: 0 }, { top: 60, room: 2000, spare: 200, now: 1000 });
  assert.equal(s.hidden, true);
  s = scrollStep(s, { top: 10 + 30, room: 2000, spare: 200, now: 1000 + SETTLE_MS - 10 });
  assert.equal(s.hidden, true);
});

test('at the top the bars always show', () => {
  const s = scrollStep({ hidden: true, last: 300, acc: 0, lock: 0 }, { top: 0, room: 2000, now: 5000 });
  assert.equal(s.hidden, false);
});

test('back at the top within the settle time: the look after it brings the bars back (audit 2026-12-29, round 5)', () => {
  let s = scrollStep({ ...SCROLL_START, last: 30 }, { top: 60, room: 2000, spare: 200, now: 1000 });
  s = scrollStep(s, { top: 0, room: 2000, spare: 200, now: 1100 });
  assert.equal(s.hidden, true);
  s = scrollStep(s, { top: 0, room: 2000, spare: 200, now: 1000 + SETTLE_MS + 20 });
  assert.equal(s.hidden, false);
});

test('a list that would no longer scroll keeps its bars', () => {
  // Hiding frees 300 px, but the list can only scroll 250: it could never be scrolled back.
  assert.deepEqual(run([20, 40, 60, 80], { room: 250, spare: 300 }), [false, false, false, false]);
});

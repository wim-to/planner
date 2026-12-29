// A pointer gesture that is not a drag of an item (dnd.js): pulling the bottom edge of a block, or
// selecting a stretch of the day on the empty grid. It follows the pointer until it is released;
// Escape (or a pointer the system took over) gives it up, and that is all Escape does then: the
// panel behind it stays as it is (App.jsx asks gestureRunning).

import { afterTouch } from './dragHold.js';

/** How long a finger rests on something before it is picked up; until then it scrolls. */
export const TOUCH_HOLD_MS = 350;

let running = 0;

/** Whether such a gesture is going on: Escape belongs to it. */
export const gestureRunning = () => running > 0;

/**
 * Follows the pointer from now on: `onMove(event)` on every move, `onDone(event)` when it is
 * released, `onCancel()` when it is given up. Exactly one of the last two is called, once.
 * Returns a function that gives the gesture up.
 */
export function pointerGesture({ onMove, onDone, onCancel }, target = window) {
  let over = false;
  const end = (then) => (ev) => {
    if (over) return;
    over = true;
    running -= 1;
    target.removeEventListener('pointermove', onMove);
    target.removeEventListener('pointerup', up);
    target.removeEventListener('pointercancel', cancel);
    target.removeEventListener('keydown', key, true);
    if (then) then(ev);
  };
  const up = end(onDone);
  const cancel = end(onCancel);
  const key = (ev) => {
    if (ev.key !== 'Escape') return;
    ev.preventDefault();
    // Nothing else hears this Escape, whichever listener was added first.
    ev.stopImmediatePropagation();
    cancel();
  };
  running += 1;
  target.addEventListener('pointermove', onMove);
  target.addEventListener('pointerup', up);
  target.addEventListener('pointercancel', cancel);
  target.addEventListener('keydown', key, true);
  return cancel;
}

/**
 * The press [e] on a block's bottom edge. A mouse or pen pulls it at once (`pull`, which starts a
 * [pointerGesture]); a finger only after resting on it as long as for moving the block, so a swipe
 * that starts there scrolls the hours. A finger lifted before that is a tap: `tap`.
 */
export function pullEdge(e, { pull, tap }, target = window, waitMs = TOUCH_HOLD_MS) {
  if (e.pointerType !== 'touch') {
    pull();
    return;
  }
  let held = false;
  const still = (ev) => held && ev.cancelable && ev.preventDefault();
  const menu = (ev) => {
    if (!held) return;
    ev.preventDefault();
    ev.stopPropagation();
  };
  const timer = setTimeout(() => {
    held = true;
    pull();
  }, waitMs);
  const move = (ev) => {
    if (!held && Math.abs(ev.clientX - e.clientX) + Math.abs(ev.clientY - e.clientY) > 6) stop();
  };
  const up = () => {
    stop();
    if (!held) afterTouch(target, tap);
  };
  function stop() {
    clearTimeout(timer);
    target.removeEventListener('pointermove', move);
    target.removeEventListener('pointerup', up);
    target.removeEventListener('pointercancel', stop);
    target.removeEventListener('touchmove', still);
    target.removeEventListener('contextmenu', menu, true);
  }
  target.addEventListener('pointermove', move);
  target.addEventListener('pointerup', up);
  target.addEventListener('pointercancel', stop);
  // While the edge is held the page stays put and the browser's long-press menu away.
  target.addEventListener('touchmove', still, { passive: false });
  target.addEventListener('contextmenu', menu, true);
}

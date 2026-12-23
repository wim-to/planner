// A pointer gesture that is not a drag of an item (dnd.js): pulling the bottom edge of a block, or
// selecting a stretch of the day on the empty grid. It follows the pointer until it is released;
// Escape (or a pointer the system took over) gives it up, and that is all Escape does then: the
// panel behind it stays as it is (App.jsx asks gestureRunning).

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

// An item held still on something while it is dragged (Wim, 2026-12-28): a day or a week's arrow opens that
// week, the arrow or the grip goes back to the month. Plain, so it is unit tested. Android: DragDwell.kt.

/** How long to hold (ms): on a day and on an arrow of the full month, and on a phone, where a finger passes over dates all the time. */
export const HOLD_DAY = 650;
export const HOLD_ARROW = 500;
export const HOLD_PHONE = 800;

/**
 * What lies under the pointer right after something opened doesn't count until the pointer has left it, or
 * the calendar would go on opening things by itself. `settle(done)`: calls `done` once the new screen has
 * been asked what is under the pointer.
 */
export function createDwell({ settle, wait = setTimeout, stop = clearTimeout }) {
  let key = null;
  let timer = null;
  let skip = null;
  let fresh = false;
  const clear = () => {
    stop(timer);
    key = null;
  };
  return {
    over(next, ms, go) {
      if (fresh) skip = next;
      if (next === skip || next === key) return;
      clear();
      key = next;
      timer = wait(() => {
        key = null;
        skip = null;
        fresh = true;
        go();
        settle(() => (fresh = false));
      }, ms);
    },
    out(old) {
      if (old === skip && !fresh) skip = null;
      if (old === key) clear();
    },
  };
}

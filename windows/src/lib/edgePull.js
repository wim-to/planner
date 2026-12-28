// Scrolling past the end of the hours (Wim, 2026-12-28): it sticks, and only a longer pull goes on to the next
// day (a phone) or week. Plain, so it is unit tested. Android: EdgePull.kt.

/** How far a finger must pull past the end (px). */
export const PULL_TOUCH = 96;
/** How far a wheel must turn past the end: started there, or in the same movement that scrolled to it. */
export const PULL_WHEEL = 160;
export const PULL_WHEEL_ON = 420;
/** So long without a turn, and the wheel's next one is a new movement (ms). */
const REST = 220;

export function createEdgePull() {
  let sum = 0;
  let last = -Infinity;
  let arrived = false;
  let done = false;
  let from = null;
  return {
    /**
     * The wheel turned by `delta` (down is more than 0) at time `now`, with the hours at their start (`top`)
     * and/or their end (`end`): 1 for the next day or week, -1 for the one before, 0 to stay.
     */
    wheel(delta, { top, end }, now) {
      if (now - last > REST) {
        sum = 0;
        arrived = false;
        done = false;
      }
      last = now;
      if (done || !delta) return 0;
      if (!(delta > 0 ? end : top)) {
        sum = 0;
        arrived = true;
        return 0;
      }
      if (sum * delta < 0) sum = 0;
      sum += delta;
      if (Math.abs(sum) < (arrived ? PULL_WHEEL_ON : PULL_WHEEL)) return 0;
      done = true;
      return delta > 0 ? 1 : -1;
    },
    /** The finger is at `y`: as `wheel`, once per touch. */
    touch(y, { top, end }) {
      if (done) return 0;
      if (!top && !end) {
        from = null;
        return 0;
      }
      if (from === null) from = y;
      // Pulled back towards the hours: from there it counts again.
      if (!end) from = Math.min(from, y);
      if (!top) from = Math.max(from, y);
      if (Math.abs(from - y) < PULL_TOUCH) return 0;
      done = true;
      return from > y ? 1 : -1;
    },
    /** The finger is lifted. */
    lift() {
      from = null;
      done = false;
    },
  };
}

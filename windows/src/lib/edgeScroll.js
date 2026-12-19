// Scrolling on while a dragged item is held near the top or bottom of the hours (Dag, 3 dagen,
// Week) or the Planning list, so a time or day off screen can be reached. Android: EdgeScroll.kt.

/**
 * How far (pixels, negative up) to scroll this frame with the pointer at `y` in a visible part from
 * `top` to `bottom`: within `edge` of an end it scrolls that way, faster the closer the pointer is
 * to the end, up to `max`. Outside the part (over the all-day row, the list below the calendar) and
 * in a part too short for two edges it stays put.
 */
export function edgeStep(y, top, bottom, edge, max) {
    if (!(edge > 0) || bottom - top <= edge * 2 || y < top || y > bottom) return 0;
    const up = top + edge - y;
    if (up > 0) return -max * speed(up / edge);
    const down = y - (bottom - edge);
    if (down > 0) return max * speed(down / edge);
    return 0;
}

/** How long the pointer stays in an edge before it scrolls (ms): passing through on the way to the all-day row doesn't. */
export const DWELL_MS = 250;

/** Whether a pointer that came into an edge at `since` (ms; null: not in one) has stayed long enough at `now`. */
export const dwelt = (since, now) => since != null && now - since >= DWELL_MS;

// A quarter of full speed as the pointer enters the edge, full speed at the very end.
const speed = (depth) => 0.25 + 0.75 * Math.min(1, Math.max(0, depth));

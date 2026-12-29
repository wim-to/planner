// Vertical zoom of the hour grid (Dag, 3 dagen, Week): one level for the three views, kept on this
// device only. 1 is the normal height; the Android app has the same rules (GridZoom.kt).

export const ZOOM_MIN = 0.4;
export const ZOOM_MAX = 4;

/** A stored or computed level within the limits; anything unreadable is the normal height. */
export function clampZoom(z) {
  const n = Number(z);
  if (!Number.isFinite(n) || n <= 0) return 1;
  return Math.min(ZOOM_MAX, Math.max(ZOOM_MIN, n));
}

/** Whether the grid is zoomed in or out (Reset zoom only shows then). */
export function isZoomed(z) {
  return Math.abs(clampZoom(z) - 1) > 0.01;
}

/**
 * How much one Ctrl + scroll step (or a trackpad pinch, which arrives as Ctrl + wheel) zooms:
 * a mouse wheel notch about ×1.5, a pinch's small steps smoothly. Scrolling up zooms in.
 */
export function wheelFactor(deltaY, deltaMode = 0) {
  const px = deltaMode === 1 ? deltaY * 16 : deltaMode === 2 ? deltaY * 400 : deltaY;
  const step = Math.max(-40, Math.min(40, px));
  return Math.exp(-step * 0.01);
}

/**
 * The scroll position that keeps the same time under the finger or the pointer: [focus] px below
 * the top of the visible grid, the hour [oldHour] px high before and [newHour] px after.
 */
export function anchorScroll(scroll, focus, oldHour, newHour) {
  if (!(oldHour > 0) || !(newHour > 0)) return Math.max(0, scroll);
  return Math.max(0, ((scroll + focus) * newHour) / oldHour - focus);
}

/** The hour's height in px on the PC and website: the height that fits the day range, zoomed. */
export function zoomedHour(fit, zoom) {
  return Math.max(16, Math.round(fit * clampZoom(zoom)));
}

/**
 * Where the hours are scrolled to after a change. `last`: what the previous call left
 * ({ from, count, hourH, top, untouched }), null the first time. The start of the day range the first
 * time, for another range or number of days, and while nothing was scrolled yet (the height is only
 * known after the first measure); else the time on top stays there with the new hour height.
 */
export function gridPlace(last, { from, count, hourH }) {
  if (!last || last.from !== from || last.count !== count || last.untouched) return { top: Math.max(0, from * hourH - 10), untouched: true };
  return { top: anchorScroll(last.top, 0, last.hourH, hourH), untouched: false };
}

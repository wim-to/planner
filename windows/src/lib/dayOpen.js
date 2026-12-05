/**
 * A day clicked in another view (Wim, 2026-12-05, as Google Calendar and the Android app): it opens
 * in Dag or Planning, whichever was used last; from Planning itself, in Dag. Back (the mouse's back
 * button or Alt+Left) returns to the view and day it came from.
 */
export const isDetail = (view) => view === 'day' || view === 'schedule';

export function dayOpenTarget(current, last) {
  return current === 'schedule' || last !== 'schedule' ? 'day' : 'schedule';
}

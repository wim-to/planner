/**
 * A day clicked in another view (Wim, 2026-12-05, as Google Calendar and the Android app): it opens
 * in Dag or Planning, whichever was used last; from Planning itself, in Dag. The view buttons on top
 * lead back, not the mouse's back button or Alt+Left (Wim, 2026-12-16).
 */
export const isDetail = (view) => view === 'day' || view === 'schedule';

export function dayOpenTarget(current, last) {
  return current === 'schedule' || last !== 'schedule' ? 'day' : 'schedule';
}

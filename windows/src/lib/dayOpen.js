/**
 * A day clicked in Week, 3 dagen, Maand or Planning always opens in Dag (Wim, 2026-12-17; before,
 * it opened in Dag or Planning, whichever was used last). The view buttons on top lead back, not
 * the mouse's back button or Alt+Left (Wim, 2026-12-16). Android: `DayOpen`.
 */
export function dayOpenTarget() {
  return 'day';
}

/**
 * A day clicked in Week, 3 dagen, Maand or Planning always opens in Dag (Wim, 2026-12-17; before,
 * it opened in Dag or Planning, whichever was used last). Android: `DayOpen`.
 */
export function dayOpenTarget() {
  return 'day';
}

/**
 * Where Back (the mouse's back button or Alt+Left) goes after a day opened from [from] at [anchor]:
 * that view and day (Wim, 2026-12-17, as on the phone). A day clicked while already in Dag keeps the
 * [earlier] way back. Planning goes back to the [clicked] day itself: its list can be scrolled far
 * from [anchor]. Android: `DayOpen.backTo`.
 */
export function dayBackTo(from, anchor, earlier, clicked) {
  if (from === dayOpenTarget(from)) return earlier || null;
  return { view: from, anchor: from === 'schedule' ? clicked : anchor };
}

/**
 * Whether the mouse's back button or Alt+Left goes back to the view a day was opened from
 * ([dayBackTo]): on the Kalender tab with nothing on top of it (a panel, a question, onboarding or
 * Help), and not while typing.
 */
export function backAllowed({ main, panel, confirm, blocked, backTo, typing }) {
  return main === 'calendar' && !panel && !confirm && !blocked && !typing && !!backTo;
}

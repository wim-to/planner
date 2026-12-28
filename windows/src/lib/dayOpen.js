/**
 * Where Back (the mouse's back button or Alt+Left) goes after a date clicked in the list opened the week
 * from stage [from]: that stage and its chosen day (Wim, 2026-12-17, as on the phone). In the week a
 * date only is chosen, which keeps the [earlier] way back. Android: `DayOpen.backTo`.
 */
export function dayBackTo(from, place, earlier) {
  return from !== 'week' ? { view: from, ...place } : earlier || null;
}

/**
 * Whether the mouse's back button or Alt+Left goes back to the stage a day was opened from
 * ([dayBackTo]): on the Kalender tab with nothing on top of it (a panel, a question, onboarding or
 * Help), and not while typing.
 */
export function backAllowed({ main, panel, confirm, blocked, backTo, typing }) {
  return main === 'calendar' && !panel && !confirm && !blocked && !typing && !!backTo;
}

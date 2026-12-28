import { WIDE } from './calendarStage.js';

/**
 * Where a clicked day goes in the one calendar view (Wim, 2026-12-28; before, it opened Dag): from the full
 * month to that day in the list, or on a wide window in the week beside it. In the small month, the list
 * and the week the day is only chosen; clicked again (`again`) in the small month, it opens the week.
 * Android: `DayOpen`.
 */
export function dayOpenTarget(from, { width, again = false }) {
  if (from === 'month') return width >= WIDE ? 'week' : 'schedule';
  if (from === 'schedule') return again ? 'week' : 'schedule';
  return 'week';
}

/**
 * Where Back (the mouse's back button or Alt+Left) goes after a clicked day moved the calendar from stage
 * [from] to [to]: that stage and its chosen day (Wim, 2026-12-17, as on the phone). A day that only is
 * chosen keeps the [earlier] way back. Android: `DayOpen.backTo`.
 */
export function dayBackTo(from, to, place, earlier) {
  return from !== to ? { view: from, ...place } : earlier || null;
}

/**
 * Whether the mouse's back button or Alt+Left goes back to the stage a day was opened from
 * ([dayBackTo]): on the Kalender tab with nothing on top of it (a panel, a question, onboarding or
 * Help), and not while typing.
 */
export function backAllowed({ main, panel, confirm, blocked, backTo, typing }) {
  return main === 'calendar' && !panel && !confirm && !blocked && !typing && !!backTo;
}

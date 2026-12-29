/**
 * The day on top of the Planning list ("2026-12-29"): its title, the arrows and another view go from
 * there, as the list also holds weeks before what is on screen. ScheduleList (components/Calendar.jsx)
 * gives `topDay` while it is shown and calls `moved` after a scroll; null without a list, or when it
 * still stands at the day that was asked for. Android: `CalendarRange.shownDay`.
 */
const listeners = new Set();
let last = null;

export const scheduleFollow = {
  topDay: () => null,
  /** The list scrolled or changed: who shows its day hears it when that is another one. */
  moved() {
    const day = scheduleFollow.topDay();
    if (day === last) return;
    last = day;
    for (const tell of listeners) tell();
  },
  subscribe(tell) {
    listeners.add(tell);
    return () => listeners.delete(tell);
  },
  /** The day last told, the same until `moved` finds another. */
  shown: () => last,
};

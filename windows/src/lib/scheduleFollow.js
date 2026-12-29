/**
 * The day on top of the Planning list ("2026-12-29"), asked when another view is chosen: the list also
 * holds weeks before what is on screen. ScheduleList (components/Calendar.jsx) answers while it is shown;
 * null without a list, or when nothing was scrolled. Android: `CalendarRange.shownDay`.
 */
export const scheduleFollow = { topDay: () => null };

// Wissen in the filter panels (Wim, 2026-12-05): every filter of Kalender, Taken or Tijd back at
// its start, only while one is on. The grouping of Taken is a view choice and stays.
import { normalizeDates } from "./taskRange.js";

import { filterOn as facetsOn } from "./facets.js";
import { periodChanged } from "./timePeriod.js";
import { slotCalendars } from "./planning.js";

/** Whether Taken's filters (projects, dates, properties) differ from their start. */
export function tasksChanged(device) {
    const d = normalizeDates(device.tasksDates);
    const start = normalizeDates(null);
    return (
        (device.tasksHidden || []).length > 0 ||
        facetsOn(device.tasksFilter) ||
        d.field !== start.field ||
        d.range !== start.range ||
        !!d.from ||
        !!d.to
    );
}

/** Whether Tijd's filters (projects, an Aangepast period, properties, invoiced entries left out) differ from their start. */
export function timeChanged(device) {
    return (
        (device.timeHidden || []).length > 0 ||
        facetsOn(device.timeFilter) ||
        device.timeInvoiced === false ||
        periodChanged(device.timePeriod)
    );
}

/**
 * The device values that put Taken's (`tab` 'tasks') or Tijd's ('time') filters back at their start.
 * Tijd's `period` stays when it is a toggle on the bar (Deze week, Deze maand, Altijd); Aangepast,
 * set in the filter, goes back to this week.
 */
export function resetPatch(tab, period = null) {
    return tab === "time"
        ? {
              timeHidden: [],
              timeFilter: {},
              timeInvoiced: true,
              timePeriod: period && !periodChanged(period) ? period : { kind: "week" },
          }
        : {
              tasksHidden: [],
              tasksFilter: {},
              tasksDates: normalizeDates(null),
          };
}

/** Whether a calendar is part of Planner: on in Settings › Agenda's, or a project's time slot calendar. */
const inPlanner = (settings, id) =>
    settings.cal?.[id]?.on !== false ||
    slotCalendars(settings.projects).has(id);

/**
 * The calendars the calendar's filter offers (Wim, 2026-12-07, #171): the ones switched on in
 * Settings › Agenda's and the projects' time slot calendars (Wim, 2026-12-08: slots are filtered by
 * their calendar). What else is off there is not part of Planner and has no filter row.
 */
export function filterCalendars(calendars, settings) {
    return calendars.filter((c) => inPlanner(settings, c.id));
}

/**
 * Whether the calendar filter leaves out one of `calendarIds` (`hidden`: this device's own
 * filter, `device.calHidden`). Since 2026-12-08 it has no projects: time slots are filtered by
 * the calendar they are in.
 */
export function calendarChanged(settings, calendarIds, hidden = []) {
    const out = new Set(hidden);
    return calendarIds.some((id) => out.has(id) && inPlanner(settings, id));
}

/** Whether the calendar shows a calendar: on in Settings and not left out by this device's filter. */
export function calendarShown(settings, hidden, id) {
    return settings.cal?.[id]?.on !== false && !(hidden || []).includes(id);
}

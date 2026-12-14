// Wissen in the filter panels (Wim, 2026-12-05): every filter of Kalender, Taken or Tijd back at
// its start, only while one is on. The grouping of Taken is a view choice and stays.
import { QUICK_RANGES, normalizeDates } from "./taskRange.js";

import { filterOn as facetsOn } from "./facets.js";
import { periodChanged } from "./timePeriod.js";
import { plannerCalendars } from "./planning.js";

/**
 * Whether Taken's date filter is set beyond the bar's buttons (Wim, 2026-12-14: the period and
 * Niet ingepland / Alle are quick buttons on every tab, so they light no filter mark): by planning,
 * or a period that is not Deze week, Deze maand or Alle.
 */
export function datesChanged(dates) {
    const d = normalizeDates(dates);
    return d.field !== "deadline" || !QUICK_RANGES.includes(d.range);
}

/** Whether Taken's filters (projects, dates, properties) differ from their start. */
export function tasksChanged(device) {
    return (
        (device.tasksHidden || []).length > 0 ||
        facetsOn(device.tasksFilter) ||
        datesChanged(device.tasksDates)
    );
}

/**
 * Whether Tijd's filters (projects, a period beyond the bar's buttons, properties) differ from their
 * start. Niet gefactureerd / Alle is a button on the bar like Taken's Niet ingepland / Alle: no mark.
 */
export function timeChanged(device) {
    return (
        (device.timeHidden || []).length > 0 ||
        facetsOn(device.timeFilter) ||
        periodChanged(device.timePeriod)
    );
}

/**
 * The device values that put Taken's (`tab` 'tasks') or Tijd's ('time') filters back at their start.
 * What the bar's buttons show stays (the period when it is Deze week, Deze maand or Alle, and the
 * scope); another period goes back to this week (Tijd) or Alle (Taken). `current` = Tijd's period or
 * Taken's date filter.
 */
export function resetPatch(tab, current = null) {
    if (tab === "time")
        return {
            timeHidden: [],
            timeFilter: {},
            timePeriod: current && !periodChanged(current) ? current : { kind: "week" },
        };
    const d = normalizeDates(current);
    return {
        tasksHidden: [],
        tasksFilter: {},
        tasksDates: normalizeDates(QUICK_RANGES.includes(d.range) ? { range: d.range } : null),
    };
}

/** Whether a calendar is part of Planner: on in Settings › Agenda's, or a project's time slot calendar. */
const inPlanner = (settings, id) =>
    settings.cal?.[id]?.on !== false ||
    plannerCalendars(settings).has(id);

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

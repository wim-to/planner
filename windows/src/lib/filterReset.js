// Wissen in the filter panels (Wim, 2026-12-05): every filter of Kalender, Taken or Tijd back at
// its start, only while one is on. The grouping of Taken is a view choice and stays.
import { normalizeDates } from "./taskRange.js";

import { filterOn as facetsOn } from "./facets.js";
import { periodChanged } from "./timePeriod.js";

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

/** Whether Tijd's filters (projects, an Aangepast period, properties) differ from their start. */
export function timeChanged(device) {
    return (
        (device.timeHidden || []).length > 0 ||
        facetsOn(device.timeFilter) ||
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
              timePeriod: period && !periodChanged(period) ? period : { kind: "week" },
          }
        : {
              tasksHidden: [],
              tasksFilter: {},
              tasksDates: normalizeDates(null),
          };
}

/**
 * The calendars the calendar's filter offers (Wim, 2026-12-07, #171): only the ones switched on
 * in Settings › Agenda's. What is off there is not part of Planner and has no filter row.
 */
export function filterCalendars(calendars, settings) {
    return calendars.filter((c) => settings.cal?.[c.id]?.on !== false);
}

/**
 * Whether the calendar filter leaves out one of `calendarIds` (`hidden`: this device's own
 * filter, `device.calHidden`) or a project.
 */
export function calendarChanged(settings, calendarIds, hidden = []) {
    const out = new Set(hidden);
    return (
        calendarIds.some(
            (id) => out.has(id) && settings.cal?.[id]?.on !== false,
        ) || (settings.projects || []).some((p) => p.hidden)
    );
}

/** The settings with every project shown again; the calendars: an empty `device.calHidden`. */
export function calendarReset(settings) {
    return {
        ...settings,
        projects: (settings.projects || []).map((p) =>
            p.hidden ? { ...p, hidden: false } : p,
        ),
    };
}

/** Whether the calendar shows a calendar: on in Settings and not left out by this device's filter. */
export function calendarShown(settings, hidden, id) {
    return settings.cal?.[id]?.on !== false && !(hidden || []).includes(id);
}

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

/** Whether Tijd's filters (projects, period, properties) differ from their start (this week). */
export function timeChanged(device) {
    return (
        (device.timeHidden || []).length > 0 ||
        facetsOn(device.timeFilter) ||
        periodChanged(device.timePeriod)
    );
}

/** The device values that put Taken's (`tab` 'tasks') or Tijd's ('time') filters back at their start. */
export function resetPatch(tab) {
    return tab === "time"
        ? { timeHidden: [], timeFilter: {}, timePeriod: { kind: "week" } }
        : {
              tasksHidden: [],
              tasksFilter: {},
              tasksDates: normalizeDates(null),
          };
}

/** Whether the calendar filter leaves out one of `calendarIds` or a project. */
export function calendarChanged(settings, calendarIds) {
    return (
        calendarIds.some((id) => settings.cal?.[id]?.on === false) ||
        (settings.projects || []).some((p) => p.hidden)
    );
}

/** The settings with every calendar of `calendarIds` and every project shown again (colours kept). */
export function calendarReset(settings, calendarIds) {
    const cal = { ...settings.cal };
    for (const id of calendarIds)
        if (cal[id]?.on === false) cal[id] = { ...cal[id], on: true };
    return {
        ...settings,
        cal,
        projects: (settings.projects || []).map((p) =>
            p.hidden ? { ...p, hidden: false } : p,
        ),
    };
}

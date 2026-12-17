// The summary's own filter on Taken, Routines and Tijd (Wim, 2026-12-17; Android data/model/StatsFilter.kt):
// the list's filter only filters the list; the summary counts with a filter of its own, behind the
// button on its card. Its period is kept beside it (device.*StatsPeriod, lib/stats.js); this is the
// rest of the same filter: the projects (Routines: categories) left out (`hidden`), the property
// filters (`facets`, Taken and Tijd) and the date a task counts by (`field`, Taken). This device only.

import { doneChosen, normalizeFilter, passes, taskFacets } from './facets.js';
import { normalizeStatsPeriod } from './stats.js';

/** Where each tab keeps its summary's filter on this device. */
export const STATS_FILTER_FIELD = { tasks: 'tasksStats', routines: 'routinesStats', time: 'timeStats' };

/** A stored summary filter -> a valid one: {hidden: [], facets: {}, field: 'deadline' | 'planning'}. */
export function normalizeStatsFilter(x) {
  const f = x && typeof x === 'object' ? x : {};
  const hidden = Array.isArray(f.hidden) ? [...new Set(f.hidden.filter((k) => typeof k === 'string'))] : [];
  return { hidden, facets: normalizeFilter(f.facets), field: f.field === 'planning' ? 'planning' : 'deadline' };
}

/** Whether the filter leaves something out or counts tasks by their planning. */
export const statsFilterSet = (f) => {
  const n = normalizeStatsFilter(f);
  return n.hidden.length > 0 || Object.keys(n.facets).length > 0 || n.field !== 'deadline';
};

/** Whether a summary's filter differs from its start (Deze week, everything): the dot on its button, Wissen enabled. */
export const statsFilterOn = (f, period) => statsFilterSet(f) || normalizeStatsPeriod(period).kind !== 'week';

/** Taken: the tasks the summary counts (before its period): of the projects and properties it counts; done ones only when the status filter picks them. */
export function statsTaskList(tasks, f) {
  const n = normalizeStatsFilter(f);
  return tasks.filter((x) => !n.hidden.includes(x.projectId) && (!x.done || doneChosen(x, n.facets)) && passes(x, n.facets, taskFacets));
}

/** Routines: the routines of the categories the summary counts. */
export const statsRoutineList = (routines, f) => {
  const n = normalizeStatsFilter(f);
  return routines.filter((r) => !n.hidden.includes(r.category || ''));
};

/** Tijd: the entries of the projects and properties the summary counts, invoiced or not; `facetsOf` gives an entry's facets. */
export function statsEntryList(entries, f, facetsOf) {
  const n = normalizeStatsFilter(f);
  return entries.filter((e) => !n.hidden.includes(e.projectId) && passes(e, n.facets, facetsOf));
}

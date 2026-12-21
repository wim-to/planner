// The repeat rule of a new event ("Herhalen" in the event form): every day, week (on chosen days),
// month or year, with an optional last day. Google keeps it as an RRULE line on the series.
// Android: data/model/EventRepeat.kt.

import { parseYMD } from './dates.js';
import { STATUS_TYPES, WORK_LOCATION } from './statusEvents.js';
import { untilAt } from './recurring.js';

export const REPEAT_KINDS = ['none', 'daily', 'weekly', 'monthly', 'yearly'];

/** What the form starts with. `days` (1 = Monday … 7) is null until a day is chosen; `until` is "yyyy-mm-dd" or ''. */
export const NO_REPEAT = { kind: 'none', days: null, until: '' };

const BYDAY = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];

/** The weekday of a date, 1 (Monday) to 7 (Sunday). */
export const weekdayOf = (d) => d.getDay() || 7;

/** The days a weekly event repeats on. The day it starts on is always one: Google counts the first event anyway. */
export function repeatDays(repeat, start) {
  return [...new Set([...(repeat.days || []), weekdayOf(start)])].sort((a, b) => a - b);
}

/** `repeat` with weekday `d` switched on or off; the start's own day stays on. */
export function toggleRepeatDay(repeat, start, d) {
  const now = repeatDays(repeat, start);
  if (d === weekdayOf(start)) return repeat;
  return { ...repeat, days: now.includes(d) ? now.filter((x) => x !== d) : [...now, d].sort((a, b) => a - b) };
}

/** True when the last day lies before the event's first day. */
export function repeatProblem(repeat, start) {
  if (repeat.kind === 'none' || !repeat.until) return false;
  return parseYMD(repeat.until) < new Date(start.getFullYear(), start.getMonth(), start.getDate());
}

/**
 * The recurrence lines for Google ([] when it doesn't repeat). The last day counts in full. UNTIL is a
 * day for an all-day event, else a moment in UTC; a whole day of out of office or focus time (`type`)
 * is a timed event in Google (lib/statusEvents.js statusTimes).
 */
export function repeatRule(repeat, start, allDay, type = null) {
  if (repeat.kind === 'none' || !REPEAT_KINDS.includes(repeat.kind)) return [];
  const parts = [`FREQ=${repeat.kind.toUpperCase()}`];
  if (repeat.kind === 'weekly') parts.push(`BYDAY=${repeatDays(repeat, start).map((d) => BYDAY[d - 1]).join(',')}`);
  if (repeat.until) {
    const day = parseYMD(repeat.until);
    const asDay = allDay && (!STATUS_TYPES.includes(type) || type === WORK_LOCATION);
    parts.push(`UNTIL=${untilAt(asDay ? day : new Date(day.getFullYear(), day.getMonth(), day.getDate(), 23, 59, 59), asDay)}`);
  }
  return [`RRULE:${parts.join(';')}`];
}

/** `events` without the event that was just made and, when it repeats, without its occurrences. */
export const withoutCreated = (events, made) => events.filter((x) => !(x.calId === made.calId && (x.id === made.id || x.recurringEventId === made.id)));

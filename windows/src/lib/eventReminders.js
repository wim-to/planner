// An event's own reminders, as in Google Calendar (Wim, 2026-12-10): the calendar's defaults, or
// a list of its own that replaces them (Google's `reminders.useDefault` and `overrides`), so they
// sync with Google Calendar and every device. Planner edits the popup reminders and keeps the
// others (e-mail) as Google has them. Android: data/model/EventReminders.kt.

/** Google takes at most 5 reminders on an event. */
export const MAX = 5;

/** What "Herinnering toevoegen" offers for an event with times: minutes before its start. */
export const TIMED_CHOICES = [0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080];

/**
 * For a whole day, minutes before 0:00 of that day, as Google Calendar offers them: the day before,
 * two days before and a week before, each at 9:00.
 */
export const ALL_DAY_CHOICES = [900, 2340, 9540];

const sorted = (list) => [...new Set(list)].sort((a, b) => a - b);

/** The event's own popup minutes, sorted; null when it follows its calendar's defaults. */
export function ownMinutes(reminders) {
  if (!reminders || reminders.useDefault !== false) return null;
  return sorted((reminders.overrides || []).filter((r) => r && r.method === 'popup' && Number.isInteger(r.minutes)).map((r) => r.minutes));
}

/** Whether two choices (null = the defaults, else minutes) are the same. */
export function sameMinutes(a, b) {
  if (a === null || b === null) return a === b;
  const x = sorted(a);
  const y = sorted(b);
  return x.length === y.length && x.every((m, i) => m === y[i]);
}

/** The reminders that aren't popups (e-mail), kept as they are. */
const others = (reminders) => (reminders && reminders.useDefault === false ? (reminders.overrides || []).filter((r) => r && r.method !== 'popup') : []);

/** How many popups fit next to the reminders Planner doesn't edit. */
export const room = (reminders) => Math.max(0, MAX - others(reminders).length);

/**
 * Google's `reminders` for `minutes` (null: the calendar's defaults), keeping the e-mail reminders
 * of `current` (the event's reminders now).
 */
export function remindersBody(minutes, current) {
  if (minutes === null) return { useDefault: true };
  const keep = others(current);
  return { useDefault: false, overrides: [...keep, ...sorted(minutes).slice(0, MAX - keep.length).map((m) => ({ method: 'popup', minutes: m }))] };
}

/** The choices "Herinnering toevoegen" offers next to `list`: the ones not in it, none when full. */
export function choicesFor(list, allDay, max = MAX) {
  if (list.length >= max) return [];
  return (allDay ? ALL_DAY_CHOICES : TIMED_CHOICES).filter((m) => !list.includes(m));
}

/**
 * How to name a reminder: {key, n, time}. With times: at the start, or minutes, hours, days or
 * weeks before. For a whole day: on the day, the day(s) or week(s) before, at `time` (minutes after
 * midnight). The keys are `reminder.<key>` (with "1" appended for one).
 */
export function describe(minutes, allDay) {
  if (allDay) {
    const days = Math.ceil(minutes / 1440);
    const time = days * 1440 - minutes;
    if (days === 0) return { key: 'onDay', n: 0, time };
    if (days % 7 === 0) return { key: 'weeksAt', n: days / 7, time };
    return { key: 'daysAt', n: days, time };
  }
  if (minutes === 0) return { key: 'atStart', n: 0 };
  if (minutes % 10080 === 0) return { key: 'weeks', n: minutes / 10080 };
  if (minutes % 1440 === 0) return { key: 'days', n: minutes / 1440 };
  if (minutes % 60 === 0) return { key: 'hours', n: minutes / 60 };
  return { key: 'minutes', n: minutes };
}

/** The popup minutes of a calendar's default reminders (Google's `defaultReminders`), sorted. */
export const defaultMinutes = (cal) => sorted(((cal && cal.defaultReminders) || []).filter((r) => r && r.method === 'popup' && Number.isInteger(r.minutes)).map((r) => r.minutes));

/**
 * Whether an event's reminders can be set: in a calendar you can write, also on an invitation
 * (reminders are your own in Google, the organizer never sees them), not on a time slot (it reminds
 * through its tasks) nor out of office, focus time or a working location. Android: EventReminders.canSet.
 */
export const canRemind = ({ writable, isSlot, status }) => !!writable && !isSlot && !status;

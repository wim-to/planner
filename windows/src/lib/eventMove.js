// Moving an event to another day by dragging it (Wim, 2026-12-14): an all-day event in the
// all-day row keeps its number of days; a timed event dropped on a whole day keeps its times.
import { addDays, dayStart } from './dates.js';

const DAY = 86400000;

/** Whole days on the calendar from `a` to `b` (a clock change in between doesn't count). */
export const daysBetween = (a, b) => Math.round((dayStart(b) - dayStart(a)) / DAY);

/** `ev`'s times moved `n` days on the clock: the same times of day, the same number of days. */
export const shiftDays = (ev, n) => ({ start: addDays(ev.start, n), end: addDays(ev.end, n) });

/**
 * An all-day event picked up on `grabDay` (the day under the pointer, also on the second day of a
 * longer one) and dropped on `dropDay`: it moves as many days as the pointer did.
 */
export const dropAllDay = (ev, grabDay, dropDay) => shiftDays(ev, daysBetween(grabDay, dropDay));

/**
 * A timed event dropped on a whole day: the same times on that day. One that runs over midnight
 * and was picked up on its second day (`grabDay`) moves as many days as the pointer did, so a drop
 * on the day it was picked up on leaves it where it is.
 */
export const dropOnDay = (ev, day, grabDay = null) => shiftDays(ev, daysBetween(grabDay || ev.start, day));

/**
 * The first day of something of several days that starts on `start`, held at `grabDay` and dropped on `day`: it moves
 * as many days as the pointer did. Without `grabDay` it starts on `day`.
 */
export const firstDayAt = (start, grabDay, day) => (grabDay ? addDays(dayStart(start), daysBetween(grabDay, day)) : dayStart(day));

/**
 * The day under the pointer in a bar that starts on `firstDay` and covers `span` days, with the
 * pointer at `x` in a bar from `left` that is `width` wide.
 */
export function grabDayInBar(firstDay, span, x, left, width) {
  const col = width > 0 ? Math.floor(((x - left) / width) * span) : 0;
  return addDays(dayStart(firstDay), Math.min(span - 1, Math.max(0, col)));
}

/**
 * Whether `ev` moves by dragging: a writable calendar, your own event (an invitation's time is the
 * organizer's) and not one of Google's birthdays (Google keeps their dates).
 */
export const canDragEvent = (ev, writable) =>
  !!writable && ev.eventType !== 'birthday' && (!!ev.organizerSelf || !ev.hasGuests);

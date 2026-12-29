// What takes a line above the hours (Wim, 2026-12-29: all-day events look like normal events, only
// slimmer, and the Compact setting with its icons is gone) and in which order.
// Android: data/model/WholeDay.kt.

import { isBirthdays } from './google.js';
import { orderCalendars } from './calendars.js';
import { AWAY, WORK_LOCATION } from './statusEvents.js';

/** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
export const HOLIDAYS = '#holiday@group.v.calendar.google.com';

/** Google's holiday calendars and the birthdays calendars: their days are no appointments. */
export const isNote = (calId) => (typeof calId === 'string' && calId.endsWith(HOLIDAYS)) || isBirthdays(calId);

/** A working location: on almost every workday, so Maand leaves it out. */
export const isLocation = (ev) => !!ev && ev.eventType === WORK_LOCATION;

/**
 * Whether `ev` stands above the hours on the day [d0, d1): an all-day event, a working location, and
 * out of office that covers the whole day (for some hours it stays a striped block).
 */
export const coversDay = (ev, d0, d1) => !!ev.allDay || isLocation(ev) || (ev.eventType === AWAY && ev.start <= d0 && ev.end >= d1);

/** Each calendar's place in the order of the lists: {calId: n}. */
export const calendarRank = (calendars, settings) =>
  Object.fromEntries(orderCalendars(calendars || [], settings?.calOrder).map((c, i) => [c.id, i]));

const NO_RANK = Number.MAX_SAFE_INTEGER;

/**
 * Where an item for the whole day goes among the others: events in the order of the calendars
 * (`calOrder`; Wim, 2026-12-29), the longest first within a calendar, then by start; after them open
 * tasks brought to today, tasks planned for the day, and routines in their own order.
 */
export const eventPlace = (ev, rank = {}) => [0, rank[ev.calId] ?? NO_RANK, ev.start - ev.end, ev.start.getTime(), String(ev.title || '').toLowerCase()];
export const taskPlace = (title, start, overdue = false) => [overdue ? 1 : 2, 0, 0, Number(start), String(title || '').toLowerCase()];
export const momentPlace = (index) => [3, 0, 0, index, ''];

function comparePlaces(a, b) {
  for (let i = 0; i < 4; i += 1) if (a[i] !== b[i]) return a[i] < b[i] ? -1 : 1;
  return a[4].localeCompare(b[4]);
}

/** Whether a block of dayBlocks is for the whole day (it has a place instead of a time). */
export const isWhole = (block) => !!block.place;

/** The order of a day's blocks: for the whole day first, then by start. */
export function compareBlocks(a, b) {
  if (isWhole(a) !== isWhole(b)) return isWhole(a) ? -1 : 1;
  return isWhole(a) ? comparePlaces(a.place, b.place) : a.start - b.start;
}

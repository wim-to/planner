// The day line (Wim, 2026-12-09, option A): holidays, birthdays, a whole day out of office and the
// working location show on one quiet line at the date, as an icon and a name, instead of taking a
// row in the all-day row. Which calendars count is "Compact tonen" in Settings › Agenda's: on by
// default for Google's holiday calendars and the birthdays calendars, switchable per calendar
// (`compact` on `cal.<id>`, spec section 3). Android: data/model/DayLabels.kt.

import { isBirthdays } from './google.js';
import { AWAY, WORK_LOCATION } from './statusEvents.js';

/** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
export const HOLIDAYS = '#holiday@group.v.calendar.google.com';

export const isHolidays = (calId) => typeof calId === 'string' && calId.endsWith(HOLIDAYS);

/** Compact without a choice of the user's: Google's holiday calendars and the birthdays calendars. */
export const compactByDefault = (calId) => isHolidays(calId) || isBirthdays(calId);

/** "Compact tonen" for calendar `id`: the user's choice (`cal.<id>.compact`), else the default. */
export function compactOn(settings, id) {
  const c = settings?.cal?.[id]?.compact;
  return typeof c === 'boolean' ? c : compactByDefault(id);
}

/**
 * The kind of label `ev` makes on the day [d0, d1), or null when it stays an ordinary block:
 * 'location' (always), 'away' (when it covers the whole day; for some hours it stays a striped
 * block), and for an all-day event of a compact calendar 'birthday' or 'holiday'.
 * `compact(calId)` says whether a calendar is compact.
 */
export function labelKind(ev, d0, d1, compact) {
  if (!ev) return null;
  if (ev.eventType === WORK_LOCATION) return 'location';
  if (ev.eventType === AWAY) return ev.allDay || (ev.start <= d0 && ev.end >= d1) ? 'away' : null;
  if (ev.allDay && compact && compact(ev.calId)) return isBirthdays(ev.calId) ? 'birthday' : 'holiday';
  return null;
}

const ORDER = { holiday: 0, location: 1, away: 2, birthday: 3 };

/**
 * A day's labels in the order the line shows them (holiday, working location, out of office,
 * birthdays), as groups of one kind: [{kind, items}]. Birthdays share one group (one cake for all
 * names, "Jan (42), Lisa (35)"), and so do holidays and out of office (one flag, one plane, Wim
 * 2026-12-09); each working location is a group of its own (its icon is its place).
 */
export function labelGroups(labels) {
  const sorted = [...labels].sort((a, b) => ORDER[a.kind] - ORDER[b.kind]);
  const out = [];
  const seen = new Set();
  for (const l of sorted) {
    // The same holiday from two holiday calendars (Belgium and the Netherlands) shows once. Out of
    // office from two calendars stays twice: each name opens its own event (Wim, 2026-12-09).
    const key = `${l.kind}:${String(l.event?.title || '').trim().toLowerCase()}`;
    if (l.kind === 'holiday' && seen.has(key)) continue;
    seen.add(key);
    const last = out[out.length - 1];
    if (l.kind !== 'location' && last && last.kind === l.kind) last.items.push(l);
    else out.push({ kind: l.kind, items: [l] });
  }
  return out;
}

/**
 * The count beside a group's icon where only icons show: its different names, so the same out of
 * office from two calendars counts once there (Wim, 2026-12-09).
 */
export function iconCount(group) {
  return new Set(group.items.map((l) => String(l.event?.title || '').trim().toLowerCase())).size;
}

/**
 * The icons a narrow place shows (a widget's title line, a narrow week column, the phone's month):
 * one per group, with the count when a group holds more than one ("cake 2"). [{kind, count, place}]
 */
export function labelIcons(labels) {
  return labelGroups(labels).map((g) => ({ kind: g.kind, count: iconCount(g), place: g.items[0].event?.place || null }));
}

/**
 * A calendar's settings with "Compact tonen" `on`: the choice is kept only where it differs from
 * the default (`compact` on `cal.<id>`), so the default can still follow Google's calendars.
 */
export function withCompact(pref, id, on) {
  const { compact: _old, ...rest } = pref || { on: true, color: null };
  return on === compactByDefault(id) ? rest : { ...rest, compact: on };
}

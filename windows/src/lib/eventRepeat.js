// The repeat rule of an event ("Herhalen" in the event form), with Google Calendar's own choices:
// every so many days, weeks (on chosen days), months (on the day of the month or its weekday) or
// years, without an end, up to a last day or a number of times. Google keeps it as an RRULE line on
// the series; a rule the form can't show (made elsewhere) reads as 'other' and stays as it is.
// Android: data/model/EventRepeat.kt.

import { parseYMD, ymd } from './dates.js';
import { ownZone, rezone } from './eventExtras.js';
import { asDates } from './google.js';
import { STATUS_TYPES, WORK_LOCATION } from './statusEvents.js';
import { moveOn, moveRecurrence, movedOccurrence, seriesZone, shiftOnClock, untilAt } from './recurring.js';
import { clockOf, wallTime } from './zones.js';

export const REPEAT_KINDS = ['none', 'daily', 'weekly', 'monthly', 'yearly'];
/** Google's own limits. */
export const MAX_EVERY = 99;
export const MAX_COUNT = 730;

/**
 * What the form starts with. `every`: each so many days, weeks, months or years. `days` (1 = Monday
 * … 7) is null until a day is chosen. `by`: a month's 'day' (the 22nd), 'nth' (the fourth Tuesday) or
 * 'last' (the last Tuesday). `end`: 'never', 'until' (`until`, "yyyy-mm-dd") or 'count' (`count` times).
 */
export const NO_REPEAT = { kind: 'none', every: 1, days: null, by: 'day', end: 'never', until: '', count: 10 };

const BYDAY = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];

/** The weekday of a date, 1 (Monday) to 7 (Sunday). */
export const weekdayOf = (d) => d.getDay() || 7;

/** Which of its month's Mondays, Tuesdays … `d` is: 1 to 5. */
export const nthOf = (d) => Math.ceil(d.getDate() / 7);

/** Whether `d` is its month's last Monday, Tuesday … */
export const isLastOf = (d) => d.getDate() > new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate() - 7;

/** The ways a month can repeat an event that starts at `start`; a fifth weekday only as the last (not every month has five). */
export const monthChoices = (start) => ['day', ...(nthOf(start) < 5 ? ['nth'] : []), ...(isLastOf(start) ? ['last'] : [])];

/** `repeat.by` as `start` allows it: the fourth Tuesday moved to a fifth one is the last, the last moved forward its number. */
export function monthBy(repeat, start) {
  const choices = monthChoices(start);
  if (choices.includes(repeat.by)) return repeat.by;
  return repeat.by === 'nth' ? 'last' : 'nth';
}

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

/** `repeat` with another end; a last day starts a while after `start`: a month, three months, a year or five years. */
export function withEnd(repeat, start, end) {
  if (end !== 'until' || repeat.until) return { ...repeat, end };
  const months = { daily: 1, weekly: 3, monthly: 12 }[repeat.kind] || 60;
  const last = new Date(start.getFullYear(), start.getMonth() + months + 1, 0).getDate();
  return { ...repeat, end, until: ymd(new Date(start.getFullYear(), start.getMonth() + months, Math.min(start.getDate(), last))) };
}

/**
 * What is wrong with the repeat, or null: 'every' or 'count' for an empty or too large number,
 * 'until' for a last day before the event's first day.
 */
export function repeatProblem(repeat, start) {
  if (repeat.kind === 'none' || repeat.kind === 'other') return null;
  // A larger number made elsewhere is Google's to judge; only an empty one can't be written.
  if (!(repeat.every >= 1)) return 'every';
  if (repeat.end === 'count' && !(repeat.count >= 1)) return 'count';
  if (repeat.end === 'until' && repeat.until && parseYMD(repeat.until) < new Date(start.getFullYear(), start.getMonth(), start.getDate())) return 'until';
  return null;
}

/** A typed number: digits only, at most `max`; '' while the field is empty. */
export function typedNumber(text, max) {
  const n = Number(String(text).replace(/\D/g, ''));
  return n ? Math.min(n, max) : '';
}

/**
 * The recurrence lines for Google ([] when it doesn't repeat). The last day counts in full, on the
 * clock of `zone` (the series' own, else this device's). UNTIL is a day for an all-day event, else a
 * moment in UTC; a whole day of out of office or focus time (`type`) is a timed event in Google
 * (lib/statusEvents.js statusTimes).
 */
export function repeatRule(repeat, start, allDay, type = null, zone = null) {
  if (repeat.kind === 'none' || !REPEAT_KINDS.includes(repeat.kind)) return [];
  const parts = [`FREQ=${repeat.kind.toUpperCase()}`];
  if (repeat.every > 1) parts.push(`INTERVAL=${repeat.every}`);
  if (repeat.wkst) parts.push(`WKST=${repeat.wkst}`);
  if (repeat.kind === 'weekly') parts.push(`BYDAY=${repeatDays(repeat, start).map((d) => BYDAY[d - 1]).join(',')}`);
  if (repeat.kind === 'monthly') {
    const by = monthBy(repeat, start);
    if (by !== 'day') parts.push(`BYDAY=${by === 'last' ? -1 : nthOf(start)}${BYDAY[weekdayOf(start) - 1]}`);
  }
  if (repeat.end === 'count') parts.push(`COUNT=${repeat.count}`);
  if (repeat.end === 'until' && repeat.until) {
    const day = parseYMD(repeat.until);
    const asDay = allDay && (!STATUS_TYPES.includes(type) || type === WORK_LOCATION);
    parts.push(`UNTIL=${untilAt(asDay ? day : wallTime(day.getFullYear(), day.getMonth() + 1, day.getDate(), 23, 59, 59, zone), asDay)}`);
  }
  return [`RRULE:${parts.join(';')}`];
}

/** `d` as a clock in `zone` shows it, as a Date of this device (no zone: `d` itself). */
export function onClock(d, zone) {
  if (!zone) return d;
  const u = new Date(clockOf(d, zone));
  return new Date(u.getUTCFullYear(), u.getUTCMonth(), u.getUTCDate(), u.getUTCHours(), u.getUTCMinutes(), u.getUTCSeconds());
}

/** An UNTIL as the last day it includes; one that stops before `start`'s time of day excludes its own day. */
function lastDay(value, start, zone) {
  const m = /^(\d{4})(\d\d)(\d\d)(?:T(\d\d)(\d\d)(\d\d)(Z?))?$/.exec(value);
  if (!m) return null;
  const [y, mo, d, h, mi, s] = m.slice(1, 7).map((x) => Number(x || 0));
  if (m[4] === undefined) return ymd(new Date(y, mo - 1, d));
  const at = m[7] ? onClock(new Date(Date.UTC(y, mo - 1, d, h, mi, s)), zone) : new Date(y, mo - 1, d, h, mi, s);
  const early = at.getHours() * 3600 + at.getMinutes() * 60 + at.getSeconds() < start.getHours() * 3600 + start.getMinutes() * 60 + start.getSeconds();
  return ymd(new Date(at.getFullYear(), at.getMonth(), at.getDate() - (early ? 1 : 0)));
}

/**
 * The form's repeat of a series with these recurrence `lines`, seen from its occurrence at `start`
 * (on the clock of `zone`: onClock). {kind: 'other'} for a rule the form has no choice for.
 */
export function readRepeat(lines, start, zone = null) {
  if (!lines || !lines.length) return NO_REPEAT;
  const other = { ...NO_REPEAT, kind: 'other' };
  const rules = lines.filter((l) => /^RRULE:/i.test(l));
  if (rules.length !== 1 || lines.some((l) => /^(RDATE|EXRULE)/i.test(l))) return other;
  const p = Object.fromEntries(rules[0].slice(6).toUpperCase().split(';').filter(Boolean).map((x) => x.split('=')));
  const kind = String(p.FREQ).toLowerCase();
  if (kind === 'none' || !REPEAT_KINDS.includes(kind)) return other;
  if (Object.keys(p).some((k) => !['FREQ', 'INTERVAL', 'COUNT', 'UNTIL', 'WKST', 'BYDAY', 'BYMONTHDAY', 'BYMONTH'].includes(k))) return other;
  const every = p.INTERVAL === undefined ? 1 : Number(p.INTERVAL);
  if (!Number.isInteger(every) || every < 1) return other;
  const out = { ...NO_REPEAT, kind, every, ...(p.WKST && p.WKST !== 'MO' ? { wkst: p.WKST } : {}) };
  // Its own day of the month or month, written out, says the same as leaving it out.
  if (p.BYMONTHDAY !== undefined && !((kind === 'monthly' || kind === 'yearly') && Number(p.BYMONTHDAY) === start.getDate())) return other;
  if (p.BYMONTH !== undefined && !(kind === 'yearly' && Number(p.BYMONTH) === start.getMonth() + 1)) return other;
  if (p.BYDAY !== undefined) {
    if (kind === 'weekly') {
      const days = p.BYDAY.split(',').map((d) => BYDAY.indexOf(d) + 1);
      if (days.includes(0)) return other;
      out.days = days.sort((a, b) => a - b);
    } else if (kind === 'monthly' && p.BYMONTHDAY === undefined) {
      const own = BYDAY[weekdayOf(start) - 1];
      if (p.BYDAY === `-1${own}` && isLastOf(start)) out.by = 'last';
      else if (p.BYDAY.replace('+', '') === `${nthOf(start)}${own}` && nthOf(start) < 5) out.by = 'nth';
      else return other;
    } else return other;
  } else if (kind === 'weekly') out.days = [weekdayOf(start)];
  if (p.COUNT !== undefined) {
    out.end = 'count';
    out.count = Number(p.COUNT);
    if (!Number.isInteger(out.count) || out.count < 1) return other;
  } else if (p.UNTIL !== undefined) {
    const until = lastDay(p.UNTIL, start, zone);
    if (!until) return other;
    out.end = 'until';
    out.until = until;
  }
  return out;
}

/** Whether two repeats write the same rule for an event at `start`. */
export const sameRepeat = (a, b, start) => a.kind === b.kind && (a.kind === 'other' || repeatRule(a, start, true)[0] === repeatRule(b, start, true)[0]);

/** The first day from `from` on that `repeat` (seen from its occurrence at `base`) falls on, at `from`'s time. */
export function firstOn(repeat, from, base) {
  const days = repeatDays(repeat, base);
  const by = monthBy(repeat, base);
  const fits = (d) => {
    if (repeat.kind === 'weekly') return days.includes(weekdayOf(d));
    if (repeat.kind === 'yearly') return d.getDate() === base.getDate() && d.getMonth() === base.getMonth();
    if (repeat.kind !== 'monthly') return true;
    if (by === 'day') return d.getDate() === base.getDate();
    return weekdayOf(d) === weekdayOf(base) && (by === 'last' ? isLastOf(d) : nthOf(d) === nthOf(base));
  };
  // Eight years and a bit: 29 February can be that far away.
  for (let i = 0; i < 3000; i += 1) {
    const d = new Date(from.getFullYear(), from.getMonth(), from.getDate() + i, from.getHours(), from.getMinutes(), from.getSeconds());
    if (fits(d)) return d;
  }
  return from;
}

/**
 * `series` (or an event that starts repeating) with the rule of `repeat`: {start, end, recurrence}.
 * `times`: when it would start and end; `base`: the occurrence the rule was chosen on. The start
 * moves on to the first day of the rule, as Google shows the first event also on a day that isn't
 * in it. Dates left out by hand stay out. `recurrence` is null when it no longer repeats.
 */
export function withRepeat(series, times, repeat, base, asDays) {
  if (repeat.kind === 'none') return { start: times.start, end: times.end, recurrence: null };
  const zone = asDays ? null : seriesZone(series) || null;
  const from = onClock(times.start, zone);
  const chosen = onClock(base, zone);
  const first = firstOn(repeat, from, chosen);
  const start = first.getTime() === from.getTime() ? times.start : wallTime(first.getFullYear(), first.getMonth() + 1, first.getDate(), first.getHours(), first.getMinutes(), first.getSeconds(), zone);
  return {
    start,
    end: shiftOnClock(times.end, times.start, start, zone || undefined),
    recurrence: [...repeatRule(repeat, chosen, asDays, null, zone), ...(series.recurrence || []).filter((l) => /^EXDATE/i.test(l))],
  };
}

/** Where the series has the occurrence `ev` once the event moves to `start`. */
export const occurrenceAt = (series, ev, start, asDays) => moveOn(ev.originalStart || ev.start, ev.start, start, asDays, asDays ? undefined : seriesZone(series));

/**
 * How `series` repeats for the form of its occurrence `ev`, which now starts at `start`: {value,
 * start}. Its days move along with a changed start, as they do when it is saved. `start` is the
 * occurrence's place in the series, on the series' own clock: what the rule is read from.
 */
export function seriesRepeat(series, ev, start, asDays) {
  const zone = asDays ? null : seriesZone(series) || null;
  const at = occurrenceAt(series, ev, start, asDays);
  const lines = moveRecurrence(series.recurrence, ev.originalStart || ev.start, at, asDays, seriesZone(series));
  const base = onClock(at, zone);
  return { value: readRepeat(lines, base, zone), start: base };
}

/**
 * The repeat for the new series of "this and following". A number of times that wasn't changed covers the
 * whole old series, so the new one gets what is left of it: `rest`, its share of the old rule
 * (recurring.js splitRecurrence).
 */
export function followingRepeat(series, ev, repeat, rest) {
  if (repeat.end !== 'count') return repeat;
  const zone = asDates(series) ? null : seriesZone(series) || null;
  const at = onClock(ev.originalStart || ev.start, zone);
  const old = readRepeat(series.recurrence, at, zone);
  if (old.end !== 'count' || old.count !== repeat.count) return repeat;
  const left = readRepeat(rest, at, zone);
  return { ...repeat, end: left.end, count: left.count, until: left.until };
}

/** The id Google gives the occurrence of series `id` that starts at `start`. */
export const instanceId = (id, start, asDays) => `${id}_${untilAt(start, asDays)}`;

/** Where the occurrence `id` of series `seriesId` stands, or null when `id` isn't one of its occurrences. */
export function instanceStart(id, seriesId) {
  const m = String(id).startsWith(`${seriesId}_`) && /^(\d{4})(\d\d)(\d\d)(?:T(\d\d)(\d\d)(\d\d)Z)?$/.exec(String(id).slice(seriesId.length + 1));
  if (!m) return null;
  const [y, mo, d, h, mi, s] = m.slice(1, 7).map((x) => Number(x || 0));
  return m[4] === undefined ? new Date(y, mo - 1, d) : new Date(Date.UTC(y, mo - 1, d, h, mi, s));
}

/**
 * The new id of a series' occurrence after the series changed: Google names an occurrence after its
 * series and the moment it stands at, so another time, day, zone or series renames them all.
 * `series`: as it was; `to`: {id, start, asDays, zone}, the series it is in now, when `from` (an
 * occurrence's old place, the series' start without it) went to, whether it has days now, and its
 * new time zone if that changed. `after`: only the occurrences from that moment on went along.
 * Null for an id that isn't renamed. Everything Planner links to an occurrence goes through here.
 */
export function renamedInstance(id, series, { from = series.start, to, after = null }) {
  const at = instanceStart(id, series.id);
  if (!at || (after && at < after)) return null;
  const zone = seriesZone(series);
  const moved = movedOccurrence(series, at, from, to.start, to.asDays);
  if (!moved) return null;
  return instanceId(to.id, to.zone && !to.asDays ? rezone(moved, zone || ownZone(), to.zone) : moved, to.asDays);
}

/** `events` without the event that was just made and, when it repeats, without its occurrences. */
export const withoutCreated = (events, made) => events.filter((x) => !(x.calId === made.calId && (x.id === made.id || x.recurringEventId === made.id)));

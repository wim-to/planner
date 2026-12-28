// Recurring events (spec section 6, "Also in this release" 3): editing or deleting asks
// "Deze afspraak / Deze en volgende / Alle afspraken". Google gives instances an id and a
// recurringEventId (the series); "this and following" starts a new series from the instance and
// then ends the old series before it with an RRULE UNTIL.

import { GUEST_RIGHTS } from './eventExtras.js';
import { asDates, toGoogleRaw, toGoogleTimes } from './google.js';
import { statusFixed } from './statusEvents.js';
import { atClock, clockOf, dateLine, mapDates, validZone } from './zones.js';

const pad = (n) => String(n).padStart(2, '0');

/** RRULE UNTIL value for "until just before `start`": UTC basic format, one second earlier. */
export function untilBefore(start, allDay) {
  if (allDay) {
    const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() - 1);
    return `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`;
  }
  const d = new Date(start.getTime() - 1000);
  return `${d.getUTCFullYear()}${pad(d.getUTCMonth() + 1)}${pad(d.getUTCDate())}T${pad(d.getUTCHours())}${pad(d.getUTCMinutes())}${pad(d.getUTCSeconds())}Z`;
}

/** The series' recurrence with every RRULE ended (UNTIL) before the instance; COUNT is replaced. */
export function endSeriesBefore(recurrence, start, allDay) {
  const until = untilBefore(start, allDay);
  return (recurrence || []).flatMap((line) => {
    // A day added by hand goes along with the part it is in.
    if (/^RDATE/i.test(line)) return mapDates(line, null, (d) => (d < start ? d : null), allDay) || [];
    if (!/^RRULE:/i.test(line)) return line;
    const parts = line
      .slice(6)
      .split(';')
      .filter((p) => p && !/^(UNTIL|COUNT)=/i.test(p));
    return `RRULE:${[...parts, `UNTIL=${until}`].join(';')}`;
  });
}

/** RRULE UNTIL value that still includes the occurrence starting at `start`. */
export function untilAt(start, allDay) {
  if (allDay) return `${start.getFullYear()}${pad(start.getMonth() + 1)}${pad(start.getDate())}`;
  return `${start.getUTCFullYear()}${pad(start.getUTCMonth() + 1)}${pad(start.getUTCDate())}T${pad(start.getUTCHours())}${pad(start.getUTCMinutes())}${pad(start.getUTCSeconds())}Z`;
}

/** How many of a series' `instances` ([{originalStart}], cancelled ones included) come before the instance at `splitAt`. */
export const occurrencesBefore = (instances, splitAt) => (instances || []).filter((i) => i.originalStart && i.originalStart < splitAt).length;

const STEP = {
  DAILY: (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n, d.getHours(), d.getMinutes(), d.getSeconds()),
  WEEKLY: (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + 7 * n, d.getHours(), d.getMinutes(), d.getSeconds()),
  MONTHLY: (d, n) => new Date(d.getFullYear(), d.getMonth() + n, d.getDate(), d.getHours(), d.getMinutes(), d.getSeconds()),
  YEARLY: (d, n) => new Date(d.getFullYear() + n, d.getMonth(), d.getDate(), d.getHours(), d.getMinutes(), d.getSeconds()),
};

/**
 * The start of the last occurrence of a series with a COUNT, worked out from its first start. Only
 * for a plain rule (FREQ, INTERVAL and COUNT, one RRULE, on a day every month has); null for
 * anything else.
 */
export function lastOccurrence(recurrence, firstStart) {
  const rules = (recurrence || []).filter((l) => /^RRULE:/i.test(l));
  if (rules.length !== 1 || !firstStart || (recurrence || []).some((l) => /^(RDATE|EXRULE)/i.test(l))) return null;
  const parts = Object.fromEntries(rules[0].slice(6).split(';').filter(Boolean).map((p) => p.split('=')).map(([k, v]) => [String(k).toUpperCase(), String(v || '').toUpperCase()]));
  const count = Number(parts.COUNT);
  const interval = parts.INTERVAL === undefined ? 1 : Number(parts.INTERVAL);
  const step = STEP[parts.FREQ];
  if (!step || !Number.isInteger(count) || count < 1 || !Number.isInteger(interval) || interval < 1) return null;
  if (Object.keys(parts).some((k) => !['FREQ', 'INTERVAL', 'COUNT', 'WKST'].includes(k))) return null;
  if ((parts.FREQ === 'MONTHLY' || parts.FREQ === 'YEARLY') && firstStart.getDate() > 28) return null;
  return step(firstStart, (count - 1) * interval);
}

/**
 * The recurrence for the new series that starts at the split instance. A COUNT covers the whole
 * old series, so the new one gets what is left: COUNT minus `before` (the occurrences before the
 * instance) when that is known, else an UNTIL at `last` (the old series' last occurrence). With
 * neither, or without a COUNT, the rule stays as it is. Days left out or added by hand stay so from
 * `from` on; the earlier ones belong to the old series.
 */
export function followingRecurrence(recurrence, { before = null, last = null, allDay = false, from = null, zone = undefined } = {}) {
  return (recurrence || [])
    .map((line) => {
      if (/^(EXDATE|RDATE)/i.test(line)) return from ? mapDates(line, zone, (d) => (d >= from ? d : null), allDay) : null;
      if (!/^RRULE:/i.test(line)) return line;
      const parts = line.slice(6).split(';').filter(Boolean);
      const count = parts.find((p) => /^COUNT=/i.test(p));
      if (!count) return line;
      const total = Number(count.slice(6));
      if (Number.isInteger(before) && before >= 0 && Number.isInteger(total)) return `RRULE:${parts.map((p) => (p === count ? `COUNT=${Math.max(1, total - before)}` : p)).join(';')}`;
      if (last instanceof Date && !Number.isNaN(last.getTime())) return `RRULE:${[...parts.filter((p) => p !== count), `UNTIL=${untilAt(last, allDay)}`].join(';')}`;
      return line;
    })
    .filter(Boolean);
}

const countOf = (line) => {
  const m = /(?:^RRULE:|;)COUNT=(\d+)/i.exec(line);
  return m ? Number(m[1]) : null;
};

/** True when a series' recurrence has a COUNT (the new series of a split then needs its share). */
export const hasCount = (recurrence) => (recurrence || []).some((l) => /^RRULE:/i.test(l) && countOf(l) !== null);

/**
 * The recurrence of the new series when `series` is split at the instance that started at
 * `splitAt`. `instances` is Google's list of the series ({list: [{originalStart}], complete}, or
 * null when it was not asked). The list tells how many occurrences came before when it holds the
 * whole series (as many as the COUNT); when it does not add up, the new series ends at the last
 * listed occurrence; without a whole list, at the last occurrence worked out from the rule.
 */
export function splitRecurrence(series, splitAt, instances = null) {
  const recurrence = series.recurrence || [];
  const allDay = asDates(series);
  const at = { allDay, from: splitAt, zone: seriesZone(series) };
  if (!hasCount(recurrence)) return followingRecurrence(recurrence, at);
  if (instances && instances.complete && instances.list.length) {
    const rules = recurrence.filter((l) => /^RRULE:/i.test(l));
    if (rules.length === 1 && countOf(rules[0]) === instances.list.length) return followingRecurrence(recurrence, { ...at, before: occurrencesBefore(instances.list, splitAt) });
    const last = instances.list.reduce((m, i) => (i.originalStart > m ? i.originalStart : m), instances.list[0].originalStart);
    if (last >= splitAt) return followingRecurrence(recurrence, { ...at, last });
  }
  const last = lastOccurrence(recurrence, series.start);
  // An hour of room: the series may live in a time zone whose clock changes on another day than here.
  return followingRecurrence(recurrence, { ...at, last: last && !allDay ? new Date(last.getTime() + 3600000) : last });
}

/** The fields a new series takes from the old one: what an edit didn't name stays as it was. */
const SERIES_FIELDS = ['summary', 'description', 'location', 'transparency', 'attendees', 'colorId', 'reminders', 'visibility', 'conferenceData', 'guestsCanModify', 'guestsCanInviteOthers', 'guestsCanSeeOtherGuests', 'attachments', 'outOfOfficeProperties', 'focusTimeProperties', 'workingLocationProperties'];

/**
 * The new series of "this and following": what the old series had (place, guests, colour,
 * reminders, visibility, free/busy, project, linked note, routine, video call, out of office
 * settings), with the edited Google fields of `changes` on top, from `start` to `end`, repeating in
 * the old series' time zone.
 */
export function followingSeriesBody(series, { changes = {}, start, end, allDay = false, recurrence }) {
  const old = toGoogleRaw({ ...series, start, end });
  const body = {};
  for (const k of SERIES_FIELDS) {
    const v = changes[k] === undefined ? old[k] : changes[k];
    if (v !== undefined && v !== null) body[k] = v;
  }
  // An empty value clears a property on an event that exists; a new series simply hasn't got it.
  const priv = Object.entries({ ...old.extendedProperties?.private, ...changes.extendedProperties?.private }).filter(([, v]) => v);
  if (priv.length) body.extendedProperties = { private: Object.fromEntries(priv) };
  // Google takes out of office, focus time and a working location only with their fixed fields, without guests or place.
  const fixed = statusFixed(series.eventType);
  if (fixed.eventType) {
    delete body.attendees;
    delete body.location;
    delete body.reminders;
    for (const k of [...Object.values(GUEST_RIGHTS), 'attachments']) delete body[k];
    Object.assign(body, fixed);
  }
  return { ...body, ...(recurrence ? { recurrence } : {}), ...toGoogleTimes(start, end, allDay, seriesZone(series)) };
}

/** The time zone `series` repeats in, or undefined for this device's (also when nobody knows its name). */
export const seriesZone = (series) => validZone(series.timeZone) || undefined;

/** `d` moved by as much as a clock in `zone` shows between `from` and `to`. */
export const shiftOnClock = (d, from, to, zone) => atClock(clockOf(d, zone) + clockOf(to, zone) - clockOf(from, zone), zone);

const RULE = (line) => Object.fromEntries(line.slice(6).split(';').filter(Boolean).map((p) => [p.slice(0, p.indexOf('=')).toUpperCase(), p.slice(p.indexOf('=') + 1).toUpperCase()]));
const MONTH_KEYS = ['FREQ', 'INTERVAL', 'COUNT', 'UNTIL', 'WKST', 'BYDAY', 'BYMONTHDAY', 'BYMONTH'];
const monthOf = (c) => c.getUTCFullYear() * 12 + c.getUTCMonth();
const DAY = 86400000;

/** The day of the month (counted from year 0) that `nth` ("2TU", "-1TU") or else the day `date` falls on; null when that month hasn't got it. */
function dayIn(month, nth, date) {
  const first = new Date(Date.UTC(Math.floor(month / 12), month % 12, 1)).getUTCDay();
  const length = new Date(Date.UTC(Math.floor(month / 12), (month % 12) + 1, 0)).getUTCDate();
  if (!nth) return date <= length ? date : null;
  const m = /^([+-]?)(\d)([A-Z]{2})$/.exec(nth);
  const start = 1 + ((DAYS.indexOf(m[3]) - first + 7) % 7);
  const day = m[1] === '-' ? start + 7 * (Math.floor((length - start) / 7) + 1 - Number(m[2])) : start + 7 * (Number(m[2]) - 1);
  return day >= 1 && day <= length ? day : null;
}

/**
 * How a monthly or yearly repeat moves when its occurrence at `from` goes to another day, `to`: null
 * for any other repeat, or the same day. Its months differ in length, so its occurrences don't all
 * move by the same number of days: each goes to the new rule's day, as many months on as this one
 * did. {occurrence(d): where the one at `d` goes, null when that month hasn't got the day; start(d):
 * the same for the first one, or the next that exists; until(d): the last moment that keeps as many}.
 */
function monthMove(recurrence, from, to, allDay, zone) {
  const rules = (recurrence || []).filter((l) => /^RRULE:/i.test(l));
  if (rules.length !== 1) return null;
  const p = RULE(rules[0]);
  const a = new Date(clockOf(from, zone));
  const b = new Date(clockOf(to, allDay ? undefined : zone));
  if (Math.floor(a / DAY) === Math.floor(b / DAY) || !['MONTHLY', 'YEARLY'].includes(p.FREQ) || Object.keys(p).some((k) => !MONTH_KEYS.includes(k))) return null;
  const nth = p.BYDAY ? movedNth(p.BYDAY, a, b) : null;
  if (p.BYDAY && (!nth || p.FREQ === 'YEARLY' || p.BYMONTHDAY)) return null;
  if (p.BYMONTHDAY && p.BYMONTHDAY !== String(a.getUTCDate())) return null;
  if (p.BYMONTH && (p.FREQ !== 'YEARLY' || p.BYMONTH !== String(a.getUTCMonth() + 1))) return null;
  const on = monthOf(b) - monthOf(a);
  const at = (month, day) => atClock(Date.UTC(Math.floor(month / 12), month % 12, day) + (b % DAY), allDay ? undefined : zone);
  const goes = (month) => {
    const day = dayIn(month + on, nth, b.getUTCDate());
    return day ? at(month + on, day) : null;
  };
  const step = (Number(p.INTERVAL) || 1) * (p.FREQ === 'YEARLY' ? 12 : 1);
  const clock = (d) => new Date(clockOf(d, zone));
  return {
    occurrence: (d) => goes(monthOf(clock(d))),
    start(d) {
      const month = monthOf(clock(d));
      for (let i = 0; i < 100; i += 1) if (goes(month + i * step)) return goes(month + i * step);
      return moveOn(d, from, to, allDay, zone);
    },
    until(d) {
      const u = clock(d);
      let month = monthOf(u);
      const was = dayIn(month, p.BYDAY, a.getUTCDate());
      if (!was || Date.UTC(Math.floor(month / 12), month % 12, was) + (a % DAY) > +u) month -= 1;
      const last = goes(month) || at(month + on, new Date(Date.UTC(Math.floor((month + on) / 12), ((month + on) % 12) + 1, 0)).getUTCDate());
      const next = goes(month + 1);
      const plain = moveOn(d, from, to, allDay, zone);
      return plain >= last && (!next || plain < next) ? plain : last;
    },
  };
}

/**
 * `d` moved as far as an occurrence goes from `from` to `to`: on the clock of `zone`, or, when it
 * becomes whole days (`allDay`), by the days between the calendar there and this device's. By the
 * clock here a series in another time zone lands a day off where the clock changes on another date
 * (audit 2026-12-23, round 2).
 */
export function moveOn(d, from, to, allDay, zone) {
  if (!allDay) return shiftOnClock(d, from, to, zone);
  const a = clockOf(from, zone);
  const day = Math.floor((clockOf(d, zone) - (((a % DAY) + DAY) % DAY)) / DAY);
  return atClock((day + Math.floor(clockOf(to) / DAY) - Math.floor(a / DAY)) * DAY);
}

/** Where the occurrence of `series` at `d` goes when the one at `from` goes to `to`; null when it is no longer there. */
export function movedOccurrence(series, d, from, to, allDay = false) {
  const zone = seriesZone(series);
  const months = monthMove(series.recurrence, from, to, allDay, zone);
  return months ? months.occurrence(d) : moveOn(d, from, to, allDay, zone);
}

/**
 * For scope 'all' with a time change: shift the series' own start/end by the same amount the
 * instance moved (Google keeps the series' first date). The amount and the length are measured on
 * the clock, not in elapsed time: an instance dragged from Saturday 10:00 to Sunday 10:00 over a
 * clock change moved a day, not 23 or 25 hours, and a week of all-day stays seven days. The clock is
 * the one of the series' own time zone; `allDay` (what it becomes) are days on this device's.
 */
export function shiftSeriesTimes(series, instance, newStart, newEnd, allDay = false) {
  const zone = seriesZone(series);
  const from = instance.originalStart || instance.start;
  const goes = moveOn(from, instance.start, newStart, allDay, allDay ? undefined : zone);
  const months = monthMove(series.recurrence, from, goes, allDay, zone);
  const start = months ? months.start(series.start) : moveOn(series.start, from, goes, allDay, zone);
  return { start, end: shiftOnClock(start, newStart, newEnd, allDay ? undefined : zone) };
}

/**
 * The times of the new series of "this and following" when the edit named none: where the series had
 * this occurrence (`splitAt`), as long as the series is. An occurrence moved on its own before stays
 * the exception it was.
 */
export function followingTimes(series, splitAt) {
  return { start: splitAt, end: shiftOnClock(splitAt, series.start, series.end, seriesZone(series)) };
}

const DAYS = ['SU', 'MO', 'TU', 'WE', 'TH', 'FR', 'SA'];

/** An RRULE UNTIL value as a Date, or null when it can't be read. A day counts in full: its midnight for a series that starts at 0:00, else its last second. */
function readUntil(v, start, zone) {
  const m = /^(\d{4})(\d\d)(\d\d)(?:T(\d\d)(\d\d)(\d\d)(Z?))?$/i.exec(v);
  if (!m) return null;
  const [y, mo, d, h, mi, s] = m.slice(1, 7).map((x) => Number(x || 0));
  if (m[7]) return new Date(Date.UTC(y, mo - 1, d, h, mi, s));
  if (m[4] === undefined && start.getUTCHours() * 60 + start.getUTCMinutes() > 0) return atClock(Date.UTC(y, mo - 1, d, 23, 59, 59), zone);
  return atClock(Date.UTC(y, mo - 1, d, h, mi, s), zone);
}

/** "2TU" (or "-1TU") for the day of the month `to` falls on, in the way `value` counted `from`; null when `value` isn't `from`'s day. A fifth week becomes the last: not every month has five. */
function movedNth(value, from, to) {
  const m = /^([+-]?)(\d)([A-Z]{2})$/.exec(value);
  if (!m || DAYS.indexOf(m[3]) !== from.getUTCDay()) return null;
  const monthDays = new Date(Date.UTC(to.getUTCFullYear(), to.getUTCMonth() + 1, 0)).getUTCDate();
  const week = Math.ceil(to.getUTCDate() / 7);
  return `${week > 4 || (m[1] === '-' && to.getUTCDate() > monthDays - 7) ? -1 : week}${DAYS[to.getUTCDay()]}`;
}

/**
 * The first day of the week for a weekly rule (`parts`) whose days move by `days`, when its days no longer
 * share a week: with "every two weeks on Monday and Thursday" moved to Sunday and Wednesday, the week has
 * to begin on Sunday, or the two days end up in different weeks. Null when the week can stay as it is.
 */
function movedWeekStart(parts, days) {
  const get = (key) => (parts.find(([k]) => k === key) || [])[1];
  if (get('FREQ') !== 'WEEKLY' || !(Number(get('INTERVAL')) > 1)) return null;
  const first = Math.max(0, DAYS.indexOf(get('WKST') || 'MO'));
  const weeks = (get('BYDAY') || '').split(',').filter((d) => DAYS.includes(d)).map((d) => Math.floor((((DAYS.indexOf(d) - first + 7) % 7) + days) / 7));
  return new Set(weeks).size > 1 ? DAYS[(((first + days) % 7) + 7) % 7] : null;
}

/**
 * The recurrence of a series of which an occurrence moves from `from` to `to` (Date), as days or
 * times (`allDay`). The days in the rule move along (every Monday becomes every Wednesday, the
 * 14th the 16th, the second Monday the second Wednesday): Google keeps the rule as it is written,
 * so without this the series stays on its old days beside a first occurrence on the new one. An
 * UNTIL and the days left out by hand move by the same amount, so the series keeps as many
 * occurrences and no left-out one comes back, and they take the form
 * Google asks: a day for an all-day series, else a moment. The days are those of the calendar in
 * `zone`, the series' own time zone (this device's without one).
 */
export function moveRecurrence(recurrence, from, to, allDay = false, zone = undefined) {
  // Read with the UTC getters: what the clock and the calendar show there.
  const a = new Date(clockOf(from, zone));
  const b = new Date(clockOf(to, allDay ? undefined : zone));
  const days = Math.floor(b / 86400000) - Math.floor(a / 86400000);
  const months = monthMove(recurrence, from, to, allDay, zone);
  return (recurrence || []).flatMap((line) => {
    // A line whose days don't exist under the new rule goes.
    if (!/^RRULE:/i.test(line)) return mapDates(line, zone, (d) => (months ? months.occurrence(d) : moveOn(d, from, to, allDay, zone)), allDay) || [];
    const parts = line.slice(6).split(';').filter(Boolean).map((p) => [p.slice(0, p.indexOf('=')).toUpperCase(), p.slice(p.indexOf('=') + 1).toUpperCase()]);
    const freq = (parts.find(([k]) => k === 'FREQ') || [])[1];
    const moved = parts.map(([k, v]) => {
      if (k === 'UNTIL') {
        const until = readUntil(v, a, zone);
        return [k, until ? untilAt(months ? months.until(until) : moveOn(until, from, to, allDay, zone), allDay) : v];
      }
      if (!days) return [k, v];
      if (k === 'BYDAY' && freq === 'WEEKLY') return [k, v.split(',').map((d) => (DAYS.includes(d) ? DAYS[(((DAYS.indexOf(d) + days) % 7) + 7) % 7] : d)).join(',')];
      if (k === 'BYDAY' && (freq === 'MONTHLY' || freq === 'YEARLY')) return [k, movedNth(v, a, b) || v];
      if (k === 'BYMONTHDAY' && v === String(a.getUTCDate())) return [k, String(b.getUTCDate())];
      if (k === 'BYMONTH' && v === String(a.getUTCMonth() + 1)) return [k, String(b.getUTCMonth() + 1)];
      return [k, v];
    });
    const week = movedWeekStart(parts, days);
    if (week) {
      const at = moved.findIndex(([k]) => k === 'WKST');
      moved.splice(at < 0 ? moved.length : at, at < 0 ? 0 : 1, ['WKST', week]);
    }
    return `RRULE:${moved.map(([k, v]) => `${k}=${v}`).join(';')}`;
  });
}

/**
 * `series` with its occurrences that were deleted one by one (`skipped`: where they stood) as days
 * left out of its repeat. Google remembers those by their place in the series: once the series
 * moves or goes on as a new one, they would come back.
 */
export function withSkipped(series, skipped) {
  if (!skipped.length) return series;
  return { ...series, recurrence: [...(series.recurrence || []), dateLine('EXDATE', skipped, asDates(series))] };
}

/**
 * The text, guests and settings of `ev`, one occurrence of `series`, for the event that is left when
 * the series stops repeating: what was changed on this one alone stays. What `ev` hasn't got is
 * emptied, as the series may have it. `changes`: the edited Google fields.
 */
export function occurrenceBody(series, ev, changes) {
  const own = followingSeriesBody(ev, { changes, start: ev.start, end: ev.end });
  for (const k of ['summary', 'description', 'location']) own[k] ??= '';
  if (toGoogleRaw(series).attendees && !statusFixed(ev.eventType).eventType) own.attendees ??= [];
  const priv = Object.keys(toGoogleRaw(series).extendedProperties?.private || {}).map((k) => [k, '']);
  if (priv.length) own.extendedProperties = { private: { ...Object.fromEntries(priv), ...own.extendedProperties?.private } };
  // The video call is the series' own, and what kind of event it is can't change.
  if (changes.conferenceData === undefined) delete own.conferenceData;
  for (const k of ['eventType', 'start', 'end']) delete own[k];
  return own;
}

/**
 * The "this / following / all" question for a repeating event, as Material's dialog with a list
 * of choices (and Google Calendar): a radio list that starts at "This event", Cancel and one
 * answer, Delete in red when deleting, else OK. `following: false` leaves out "this and following"
 * (an invitation's own style), `self: false` "this event" (a changed repeat rule is never one
 * occurrence's, as in Google Calendar). `notify` adds the "Email the guests" checkbox (deleting an event
 * you organise that has guests). `t` translates.
 */
export function scopeQuestion(verb, { self = true, following = true, notify = false } = {}, t) {
  const del = verb === 'delete';
  const options = self ? [{ value: 'this', label: t('recurring.this') }] : [];
  if (following) options.push({ value: 'following', label: t('recurring.following') });
  options.push({ value: 'all', label: t('recurring.all') });
  return { title: t(del ? 'recurring.deleteTitle' : 'recurring.editTitle'), pick: { options, value: options[0].value, confirm: t(del ? 'common.delete' : 'common.ok'), danger: del }, ...(notify ? { check: { label: t('event.deleteNotify') } } : {}), cancel: true };
}

/** Whether deleting `ev` offers to email the guests: an event you organise that has guests. */
export const canNotifyOnDelete = (ev) => !!(ev.hasGuests && ev.organizerSelf !== false);

/**
 * The one question before deleting an event: for a repeating one the scope question, else
 * "Afspraak verwijderen?" with a red Delete; with guests to tell, both carry the "Email the guests"
 * checkbox (off at first). The answer comes as { value, check } (lib layers: Confirm).
 */
export function deleteQuestion(ev, t) {
  const notify = canNotifyOnDelete(ev);
  if (ev.recurringEventId) return scopeQuestion('delete', { notify }, t);
  return { title: t('event.deleteTitle'), body: t('event.deleteBody', { title: ev.title || t('event.untitled') }), options: [{ value: 'this', label: t('common.delete'), danger: true }], ...(notify ? { check: { label: t('event.deleteNotify') } } : {}), cancel: true };
}

/**
 * The answer to deleteQuestion as { scope, notify }: the dialog answers the bare value, or
 * { value, check } when it had the guests checkbox (components/ui.jsx ConfirmDialog).
 */
export function deleteAnswer(answer) {
  if (answer && typeof answer === 'object') return { scope: answer.value, notify: !!answer.check };
  return { scope: answer, notify: false };
}

/** Whether `ev` is the first occurrence of `series`: "this and following" is then the whole series, as a rule can't end before it starts. */
export const isFirst = (series, ev) => !!series.start && (ev.originalStart || ev.start) <= series.start;

const gone = (e) => e && (e.status === 404 || e.status === 410);

/**
 * Deletes a repeating event's series ('all') or the series from `ev` on ('following'), with
 * `google` (lib/google.js createGoogle). Answers true when Planner still showed a series that
 * Google no longer has (deleted elsewhere): the caller then only clears it from view. A series
 * that can't be read but whose occurrence still exists is deleted by its id ('all'); for
 * 'following' that throws `goneMessage`, since the series' rule is needed to end it.
 */
export async function deleteSeries(google, ev, scope, sendUpdates, goneMessage) {
  const series = await google.event(ev.calId, ev.recurringEventId);
  if (series) {
    if (scope === 'all' || isFirst(series, ev)) await google.remove(ev.calId, series.id, sendUpdates);
    else await google.patch(ev.calId, series.id, { recurrence: endSeriesBefore(series.recurrence, ev.originalStart || ev.start, asDates(series)) }, sendUpdates);
    return false;
  }
  if (!(await google.event(ev.calId, ev.id))) return true;
  if (scope !== 'all') throw new Error(goneMessage);
  try {
    await google.remove(ev.calId, ev.recurringEventId, sendUpdates);
  } catch (e) {
    if (!gone(e)) throw e;
    return true;
  }
  return false;
}

/**
 * The panel after events were deleted ([went] tells which): it closes when it shows one of them and
 * stays otherwise, so a delete from a chip's menu doesn't close another item's panel with its edits.
 */
export function panelAfterDelete(panel, went) {
  return panel && panel.type === 'event' && went({ calId: panel.calId, id: panel.id }) ? null : panel;
}

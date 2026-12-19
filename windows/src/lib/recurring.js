// Recurring events (spec section 6, "Also in this release" 3): editing or deleting asks
// "Deze afspraak / Deze en volgende / Alle afspraken". Google gives instances an id and a
// recurringEventId (the series); "this and following" starts a new series from the instance and
// then ends the old series before it with an RRULE UNTIL.

import { asDates, toGoogleTimes } from './google.js';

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
  return (recurrence || []).map((line) => {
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
 * neither, or without a COUNT, the rule stays as it is.
 */
export function followingRecurrence(recurrence, { before = null, last = null, allDay = false } = {}) {
  return (recurrence || [])
    .filter((l) => !/^EXDATE/i.test(l))
    .map((line) => {
      if (!/^RRULE:/i.test(line)) return line;
      const parts = line.slice(6).split(';').filter(Boolean);
      const count = parts.find((p) => /^COUNT=/i.test(p));
      if (!count) return line;
      const total = Number(count.slice(6));
      if (Number.isInteger(before) && before >= 0 && Number.isInteger(total)) return `RRULE:${parts.map((p) => (p === count ? `COUNT=${Math.max(1, total - before)}` : p)).join(';')}`;
      if (last instanceof Date && !Number.isNaN(last.getTime())) return `RRULE:${[...parts.filter((p) => p !== count), `UNTIL=${untilAt(last, allDay)}`].join(';')}`;
      return line;
    });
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
  if (!hasCount(recurrence)) return followingRecurrence(recurrence);
  const allDay = asDates(series);
  if (instances && instances.complete && instances.list.length) {
    const rules = recurrence.filter((l) => /^RRULE:/i.test(l));
    if (rules.length === 1 && countOf(rules[0]) === instances.list.length) return followingRecurrence(recurrence, { before: occurrencesBefore(instances.list, splitAt) });
    const last = instances.list.reduce((m, i) => (i.originalStart > m ? i.originalStart : m), instances.list[0].originalStart);
    if (last >= splitAt) return followingRecurrence(recurrence, { last, allDay });
  }
  const last = lastOccurrence(recurrence, series.start);
  // An hour of room: the series may live in a time zone whose clock changes on another day than here.
  return followingRecurrence(recurrence, { last: last && !allDay ? new Date(last.getTime() + 3600000) : last, allDay });
}

/**
 * The new series of "this and following": what the old series had (place, guests, colour,
 * reminders, visibility, free/busy), with the edited fields of `changes` ({summary, description,
 * transparency, attendees}) on top, from `start` to `end`.
 */
export function followingSeriesBody(series, { changes = {}, start, end, allDay = false, recurrence }) {
  return {
    summary: changes.summary ?? series.title,
    description: changes.description ?? series.description,
    location: series.location,
    transparency: changes.transparency ?? series.transparency,
    attendees: changes.attendees || series.rawAttendees,
    ...(series.colorId ? { colorId: series.colorId } : {}),
    ...(series.reminders ? { reminders: series.reminders } : {}),
    ...(series.visibility && series.visibility !== 'default' ? { visibility: series.visibility } : {}),
    recurrence,
    ...toGoogleTimes(start, end, allDay),
  };
}

/** The date and time on the clock, as if it were UTC: differences between two of these ignore clock changes. */
const onClock = (d) => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate(), d.getHours(), d.getMinutes(), d.getSeconds(), d.getMilliseconds());

/**
 * For scope 'all' with a time change: shift the series' own start/end by the same amount the
 * instance moved (Google keeps the series' first date). The amount is measured on the clock, not
 * in elapsed time: an instance dragged from Saturday 10:00 to Sunday 10:00 over a clock change
 * moved a day, not 23 or 25 hours.
 */
export function shiftSeriesTimes(series, instance, newStart, newEnd) {
  const delta = onClock(newStart) - onClock(instance.start);
  const length = newEnd.getTime() - newStart.getTime();
  const from = series.start;
  const s = new Date(from.getFullYear(), from.getMonth(), from.getDate(), from.getHours(), from.getMinutes(), from.getSeconds(), from.getMilliseconds() + delta);
  return { start: s, end: new Date(s.getTime() + length) };
}

/**
 * The "this / following / all" question for a repeating event, as Material's dialog with a list
 * of choices (and Google Calendar): a radio list that starts at "This event", Cancel and one
 * answer, Delete in red when deleting, else OK. `following: false` leaves out "this and following"
 * (an invitation's own style). `notify` adds the "Email the guests" checkbox (deleting an event
 * you organise that has guests). `t` translates.
 */
export function scopeQuestion(verb, { following = true, notify = false } = {}, t) {
  const del = verb === 'delete';
  const options = [{ value: 'this', label: t('recurring.this') }];
  if (following) options.push({ value: 'following', label: t('recurring.following') });
  options.push({ value: 'all', label: t('recurring.all') });
  return { title: t(del ? 'recurring.deleteTitle' : 'recurring.editTitle'), pick: { options, value: 'this', confirm: t(del ? 'common.delete' : 'common.ok'), danger: del }, ...(notify ? { check: { label: t('event.deleteNotify') } } : {}), cancel: true };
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
    if (scope === 'all') await google.remove(ev.calId, series.id, sendUpdates);
    else await google.patch(ev.calId, series.id, { recurrence: endSeriesBefore(series.recurrence, ev.start, asDates(series)) }, sendUpdates);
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

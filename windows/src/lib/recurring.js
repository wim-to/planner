// Recurring events (spec section 6, "Also in this release" 3): editing or deleting asks
// "Deze afspraak / Deze en volgende / Alle afspraken". Google gives instances an id and a
// recurringEventId (the series); "this and following" ends the series before the instance with
// an RRULE UNTIL and starts a new series from the instance.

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

/** The recurrence for the new series that starts at the instance (COUNT/UNTIL kept as they were). */
export const followingRecurrence = (recurrence) => (recurrence || []).filter((l) => !/^EXDATE/i.test(l));

/** Which event id a scope writes to: the instance, or the series. */
export const scopeTarget = (ev, scope) => (scope === 'all' && ev.recurringEventId ? ev.recurringEventId : ev.id);

/**
 * For scope 'all' with a time change: shift the series' own start/end by the same amount the
 * instance moved (Google keeps the series' first date).
 */
export function shiftSeriesTimes(series, instance, newStart, newEnd) {
  const delta = newStart.getTime() - instance.start.getTime();
  const length = newEnd.getTime() - newStart.getTime();
  const s = new Date(series.start.getTime() + delta);
  return { start: s, end: new Date(s.getTime() + length) };
}

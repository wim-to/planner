// Form rules shared by the side panels: what a reload may overwrite, and whether a start and end make sense.

/** `form` with the fresh values for every field the user has not changed (`dirty`: a Set of field names). */
export function mergeClean(form, fresh, dirty) {
  if (!form) return { ...fresh };
  const next = { ...form };
  for (const k of Object.keys(fresh)) if (!dirty.has(k)) next[k] = fresh[k];
  return next;
}

/** After a save of `sent`: the fields typed in since (`now` differs) stay changed, the rest is saved. */
export function savedFields(dirty, sent, now) {
  for (const k of [...dirty]) if (sent[k] === now[k]) dirty.delete(k);
}

/**
 * Whether an entry's times were changed in its form. Unchanged ones are neither checked nor written:
 * an entry that ends as it starts, or has no end, can still get another title.
 */
export const timesEdited = (form, entry) => +form.start !== +entry.start || (!entry.running && +form.end !== +(entry.end || entry.start));

const dayNumber = (d) => Math.round(new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() / 86400000);

/** Days between the start's and the end's calendar day (0 on the same day). */
export const daySpan = (start, end) => dayNumber(end) - dayNumber(start);

/** True when the range needs its own end date: timed over midnight, or more than one whole day. */
export function isMultiDay({ start, end, allDay }) {
  return allDay ? daySpan(start, end) > 1 : daySpan(start, end) > 0;
}

/**
 * 'end' when the end is not after the start, else null. A whole-day range ends at the start of the
 * day after its last day, so it needs at least one day.
 */
export function rangeProblem({ start, end, allDay = false, open = false }) {
  if (open) return null;
  if (!(start instanceof Date) || !(end instanceof Date) || Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 'end';
  if (allDay) return daySpan(start, end) < 1 ? 'end' : null;
  return end <= start ? 'end' : null;
}

/**
 * True when the form shows an end date: a range over more days, every whole-day one (it can become
 * longer), and one whose end is not after its start, so that the next day can be picked.
 */
export const showsEndDate = (range) => !!range.allDay || isMultiDay(range) || !!rangeProblem(range);

/** `date` moved to the calendar day "yyyy-mm-dd", keeping its time of day. */
export function onDay(date, day) {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d, date.getHours(), date.getMinutes(), 0, 0);
}

/** The last day of a whole-day range (its end is the day after). */
export const lastDay = (end) => new Date(end.getFullYear(), end.getMonth(), end.getDate() - 1);

/** "Hele dag" ticked: every day the range is on. */
export function toAllDay({ start, end }) {
  const from = new Date(start.getFullYear(), start.getMonth(), start.getDate());
  // Up to midnight is still the day before.
  const last = end > start ? new Date(end.getTime() - 1) : start;
  return { start: from, end: new Date(last.getFullYear(), last.getMonth(), last.getDate() + 1), allDay: true };
}

/** "Hele dag" unticked: the same days, at the times they had before (`times`, dates), else from 09:00 to 10:00. */
export function toTimed({ start, end }, times = null) {
  const at = (day, t, h) => new Date(day.getFullYear(), day.getMonth(), day.getDate(), t ? t.getHours() : h, t ? t.getMinutes() : 0);
  const from = at(start, times && times.start, 9);
  let to = at(lastDay(end), times && times.end, 10);
  if (to <= from) to = new Date(to.getFullYear(), to.getMonth(), to.getDate() + 1, to.getHours(), to.getMinutes());
  return { start: from, end: to, allDay: false };
}

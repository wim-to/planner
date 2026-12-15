// A task's deadline as a label (Wim, 2026-12-12): how urgent it is, in three steps, and the words
// that say the same without colour. Late (error colours) once the deadline has passed; soon (a fixed
// orange) today and tomorrow; later (no colour) after that. Android: data/model/DeadlineLabel.kt.
import { dayStart, isDateOnly, parseAny } from './dates.js';

const DAY = 86400000;

/** Whole days from `from` to `to` (both local days), DST-safe. */
function daysBetween(from, to) {
  return Math.round((dayStart(to) - dayStart(from)) / DAY);
}

/**
 * The label of a deadline value ("2026-12-18" or an ISO moment) at `now`, or null without one.
 * `kind`: "late" (`days` late, 0 = earlier today), "today", "tomorrow" or "left" (`days` to go);
 * `urgency`: "late", "soon" or "later"; `time`: whether the deadline has a time; `date`: its Date.
 */
export function deadlineLabel(value, now = new Date()) {
  if (!value) return null;
  const date = parseAny(value);
  if (!date || Number.isNaN(date.getTime())) return null;
  const time = !isDateOnly(value);
  const days = daysBetween(now, date);
  const passed = time ? date < now : days < 0;
  if (passed) return { kind: 'late', urgency: 'late', days: Math.max(0, -days), time, date };
  if (days === 0) return { kind: 'today', urgency: 'soon', days: 0, time, date };
  if (days === 1) return { kind: 'tomorrow', urgency: 'soon', days: 1, time, date };
  return { kind: 'left', urgency: 'later', days, time, date };
}

/**
 * The words of a label. `long`: the task form ("Nog 6 dagen", "Vandaag"); short: Taken's rows and
 * chips (the date for a later deadline, "vandaag" and "morgen" in lowercase). `fmtDate`/`fmtTime`
 * format a Date.
 */
export function deadlineText(label, t, fmtDate, fmtTime, long = false) {
  if (!label) return '';
  const at = label.time ? `, ${fmtTime(label.date)}` : '';
  // Rows and chips write today and tomorrow in lowercase, like every date there.
  const today = t(long ? 'deadline.today' : 'deadline.todayRow');
  const tomorrow = t(long ? 'deadline.tomorrow' : 'deadline.tomorrowRow');
  switch (label.kind) {
    case 'late':
      if (label.days === 0) return today + at;
      return label.days === 1 ? t('deadline.lateOne') : t('deadline.lateDays', { n: label.days });
    case 'today':
      return today + at;
    case 'tomorrow':
      return tomorrow + at;
    default:
      if (long) return t('deadline.leftDays', { n: label.days });
      return fmtDate(label.date) + at;
  }
}

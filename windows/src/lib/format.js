// The date and time formats chosen in Settings (synced keys `dateFormat` and `timeFormat`, the same
// options as Time Tracker for Notion). Numeric dates and every clock time use them; written-out
// dates (weekday, month name) follow the language.

const pad = (n) => String(n).padStart(2, '0');

/** Every date format offered in Settings; the first is the default. */
export const DATE_FORMATS = ['DD/MM/YYYY', 'MM/DD/YYYY', 'YYYY-MM-DD'];
/** Every time format offered in Settings; the first is the default. */
export const TIME_FORMATS = ['24h', '12h'];

/** A date as DD/MM/YYYY, MM/DD/YYYY or YYYY-MM-DD (an unknown format reads as the default). */
export function formatDate(d, dateFormat = DATE_FORMATS[0]) {
  if (!d) return '';
  const day = pad(d.getDate());
  const month = pad(d.getMonth() + 1);
  const year = d.getFullYear();
  if (dateFormat === 'MM/DD/YYYY') return `${month}/${day}/${year}`;
  if (dateFormat === 'YYYY-MM-DD') return `${year}-${month}-${day}`;
  return `${day}/${month}/${year}`;
}

/**
 * A short date for a list row: the weekday (in the language of `locale`) and the day and month in
 * the order of the date format, with the year only when it is not the year of `now`.
 * "di 24/11", "Tue 11/24", "di 11-24"; another year: "di 24/11/2025".
 */
export function formatShortDate(d, dateFormat = DATE_FORMATS[0], locale = 'nl-BE', now = new Date()) {
  if (!d) return '';
  const weekday = d.toLocaleDateString(locale, { weekday: 'short' }).replace(/\.$/, '');
  if (d.getFullYear() !== now.getFullYear()) return `${weekday} ${formatDate(d, dateFormat)}`;
  const day = pad(d.getDate());
  const month = pad(d.getMonth() + 1);
  if (dateFormat === 'MM/DD/YYYY') return `${weekday} ${month}/${day}`;
  if (dateFormat === 'YYYY-MM-DD') return `${weekday} ${month}-${day}`;
  return `${weekday} ${day}/${month}`;
}

/** A clock time as 14:05 or, with 12h, 02:05 PM (as Time Tracker). */
export function formatTime(d, timeFormat = TIME_FORMATS[0]) {
  if (!d) return '';
  const h = d.getHours();
  const m = pad(d.getMinutes());
  if (timeFormat === '12h') return `${pad(h % 12 || 12)}:${m} ${h >= 12 ? 'PM' : 'AM'}`;
  return `${pad(h)}:${m}`;
}

/**
 * When a task was planned, for its toast: "vr 19 dec 10:30–11:30" (the end only when it has one and
 * it lies after the start), the day alone for a whole day. As Android's Format.plannedWhen: a changed
 * end time also reads as saved (AI testers, 2026-12-19).
 */
export function plannedWhen(start, end, allDay, locale, timeFormat = TIME_FORMATS[0]) {
  const day = start.toLocaleDateString(locale, { weekday: 'short', day: 'numeric', month: 'short' }).replace(/\./g, '');
  if (allDay) return day;
  const until = end && end > start ? `–${formatTime(end, timeFormat)}` : '';
  return `${day} ${formatTime(start, timeFormat)}${until}`;
}

/** The label of an hour line in the calendar: 14:00, or with 12h the short 2 PM (the column is narrow). */
export function hourLabel(hour, timeFormat = TIME_FORMATS[0]) {
  if (timeFormat !== '12h') return `${pad(hour)}:00`;
  const h = ((hour % 24) + 24) % 24;
  return `${h % 12 || 12} ${h >= 12 ? 'PM' : 'AM'}`;
}

/** What an empty date field shows, in the language-neutral letters of the format: 31/12/2026 reads DD/MM/YYYY. */
export const datePlaceholder = (dateFormat = DATE_FORMATS[0]) => (DATE_FORMATS.includes(dateFormat) ? dateFormat : DATE_FORMATS[0]);

/** A day "YYYY-MM-DD" in the chosen date format ('' stays ''). */
export function dayText(day, dateFormat = DATE_FORMATS[0]) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(day || '');
  if (!m) return '';
  if (dateFormat === 'MM/DD/YYYY') return `${m[2]}/${m[3]}/${m[1]}`;
  if (dateFormat === 'YYYY-MM-DD') return `${m[1]}-${m[2]}-${m[3]}`;
  return `${m[3]}/${m[2]}/${m[1]}`;
}

/**
 * What was typed in a date field, as "YYYY-MM-DD": '' for an empty field, null for anything that
 * is not a real day. The parts are read in the order of the date format, split by any of / - . or
 * a space; a year of two digits is this century, and a missing year is this one, or the next
 * (2/1 typed in December) or last one (30/12 typed in January) when this year's day is far off.
 */
export function parseDay(text, dateFormat = DATE_FORMATS[0], now = new Date()) {
  const raw = String(text ?? '').trim();
  if (!raw) return '';
  const parts = raw.split(/[/\-.\s]+/).filter(Boolean);
  if (parts.length < 2 || parts.length > 3 || parts.some((p) => !/^\d{1,4}$/.test(p))) return null;
  let y;
  let m;
  let d;
  if (dateFormat === 'YYYY-MM-DD' && parts.length === 3) [y, m, d] = parts;
  else if (dateFormat === 'YYYY-MM-DD') [m, d] = parts;
  else if (dateFormat === 'MM/DD/YYYY') [m, d, y] = parts;
  else [d, m, y] = parts;
  if (m.length > 2 || d.length > 2) return null;
  let year = y === undefined ? now.getFullYear() : Number(y);
  if (y !== undefined && y.length === 2) year += 2000;
  else if (y !== undefined && y.length !== 4) return null;
  const month = Number(m);
  const date = Number(d);
  // Without a year: this one, unless that day is more than nine months ago or eleven months ahead.
  if (y === undefined) {
    const day = (n) => new Date(year + n, month - 1, date);
    const exists = (n) => day(n).getMonth() === month - 1;
    const ahead = (day(0) - now) / 86400000;
    if ((!exists(0) || ahead < -275) && exists(1)) year += 1;
    else if (exists(0) && ahead > 335 && exists(-1)) year -= 1;
  }
  const real = new Date(year, month - 1, date);
  if (year < 1900 || real.getFullYear() !== year || real.getMonth() !== month - 1 || real.getDate() !== date) return null;
  return `${year}-${pad(month)}-${pad(date)}`;
}

/** A time "HH:MM" in the chosen time format: 14:05 or 02:05 PM ('' stays ''). */
export function clockText(hm, timeFormat = TIME_FORMATS[0]) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(hm || '');
  if (!m) return '';
  const h = Number(m[1]);
  if (timeFormat === '12h') return `${pad(h % 12 || 12)}:${m[2]} ${h >= 12 ? 'PM' : 'AM'}`;
  return `${pad(h)}:${m[2]}`;
}

/**
 * What was typed in a time field, as "HH:MM": '' for an empty field, null for anything that is not
 * a time. Reads 9, 930, 9:30, 9.30, 9u30, 14h05 and, in either format, a trailing am or pm.
 */
export function parseClock(text) {
  let raw = String(text ?? '').trim().toLowerCase();
  if (!raw) return '';
  const half = /\s*([ap])\.?m?\.?$/.exec(raw);
  if (half) raw = raw.slice(0, half.index);
  const m = /^(\d{1,2})(?:\s*[:.uh]\s*(\d{2})?|(\d{2}))?$/.exec(raw);
  if (!m) return null;
  let h = Number(m[1]);
  const min = Number(m[2] ?? m[3] ?? 0);
  if (min > 59) return null;
  if (half) {
    if (h < 1 || h > 12) return null;
    h = (h % 12) + (half[1] === 'p' ? 12 : 0);
  }
  if (h > 23) return null;
  return `${pad(h)}:${pad(min)}`;
}

/** "HH:MM" moved by `minutes` (the arrow keys of a time field), snapped to that step and kept within the day. */
export function stepClock(hm, minutes) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(hm || '');
  if (!m || !minutes) return hm || '';
  const size = Math.abs(minutes);
  const at = Number(m[1]) * 60 + Number(m[2]);
  const next = minutes > 0 ? Math.floor(at / size) * size + size : Math.ceil(at / size) * size - size;
  const kept = Math.min(24 * 60 - 1, Math.max(0, next));
  return `${pad(Math.floor(kept / 60))}:${pad(kept % 60)}`;
}

/**
 * Whether a date being typed is finished, so it can be used before the field is left. The year
 * comes last except in YYYY-MM-DD, where the day does: "2026-12-1" may still become the 15th.
 */
export function dayTyped(raw, fmt) {
  const text = String(raw || '').trim();
  if (!text) return true;
  return fmt === 'YYYY-MM-DD' ? /^\d{4}\D\d{1,2}\D\d{2}$/.test(text) : /\D\d{4}$/.test(text);
}

/** The same for a time: with the 12-hour clock "02:30" still waits for AM or PM. */
export function clockTyped(raw, fmt) {
  const text = String(raw || '').trim();
  if (!text) return true;
  return fmt === '12h' ? /^\d{1,2}:\d{2}\s*[ap]m$/i.test(text) : /^\d{1,2}:\d{2}$/.test(text);
}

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

/** A clock time as 14:05 or, with 12h, 02:05 PM (as Time Tracker). */
export function formatTime(d, timeFormat = TIME_FORMATS[0]) {
  if (!d) return '';
  const h = d.getHours();
  const m = pad(d.getMinutes());
  if (timeFormat === '12h') return `${pad(h % 12 || 12)}:${m} ${h >= 12 ? 'PM' : 'AM'}`;
  return `${pad(h)}:${m}`;
}

/** The label of an hour line in the calendar: 14:00, or with 12h the short 2 PM (the column is narrow). */
export function hourLabel(hour, timeFormat = TIME_FORMATS[0]) {
  if (timeFormat !== '12h') return `${pad(hour)}:00`;
  const h = ((hour % 24) + 24) % 24;
  return `${h % 12 || 12} ${h >= 12 ? 'PM' : 'AM'}`;
}

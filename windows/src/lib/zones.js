// Time zones by name: what a clock there shows, and the Windows names Outlook writes.

// Outlook writes Windows time zone names; these are the common ones (the rest falls back to local time).
const WINDOWS_ZONES = {
  'Romance Standard Time': 'Europe/Paris',
  'W. Europe Standard Time': 'Europe/Berlin',
  'Central Europe Standard Time': 'Europe/Budapest',
  'Central European Standard Time': 'Europe/Warsaw',
  'GMT Standard Time': 'Europe/London',
  'Greenwich Standard Time': 'Atlantic/Reykjavik',
  'E. Europe Standard Time': 'Europe/Chisinau',
  'FLE Standard Time': 'Europe/Kiev',
  'GTB Standard Time': 'Europe/Bucharest',
  'UTC': 'UTC',
  'Eastern Standard Time': 'America/New_York',
  'Central Standard Time': 'America/Chicago',
  'Mountain Standard Time': 'America/Denver',
  'Pacific Standard Time': 'America/Los_Angeles',
  'India Standard Time': 'Asia/Kolkata',
  'China Standard Time': 'Asia/Shanghai',
  'Tokyo Standard Time': 'Asia/Tokyo',
  'AUS Eastern Standard Time': 'Australia/Sydney',
};

/** The IANA name of a time zone (also from its Windows name), or null when nobody knows it. */
export function validZone(name) {
  if (!name) return null;
  const clean = name.replace(/^"|"$/g, '').replace(/^\//, '');
  const zone = WINDOWS_ZONES[clean] || clean;
  try {
    new Intl.DateTimeFormat('en-US', { timeZone: zone });
    return zone;
  } catch {
    return null;
  }
}

/** The offset (ms) of `zone` from UTC at instant `ms`. */
function offsetAt(zone, ms) {
  const parts = new Intl.DateTimeFormat('en-US', { timeZone: zone, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric' }).formatToParts(new Date(ms));
  const v = Object.fromEntries(parts.map((p) => [p.type, Number(p.value)]));
  return Date.UTC(v.year, v.month - 1, v.day, v.hour, v.minute, v.second) - Math.floor(ms / 1000) * 1000;
}

/** A wall-clock time in `zone` (an IANA name, or null for this device's zone) as a Date. */
export function wallTime(y, mo, d, h, mi, s, zone) {
  if (!zone) return new Date(y, mo - 1, d, h, mi, s);
  const guess = Date.UTC(y, mo - 1, d, h, mi, s);
  let ms = guess - offsetAt(zone, guess);
  ms = guess - offsetAt(zone, ms);
  return new Date(ms);
}

/**
 * The date and time a clock in `zone` shows at `date`, as ms that read as UTC: the difference
 * between two of these ignores clock changes. Without a known zone: this device's clock.
 */
export function clockOf(date, zone) {
  const known = validZone(zone);
  if (known) return date.getTime() + offsetAt(known, date.getTime());
  return Date.UTC(date.getFullYear(), date.getMonth(), date.getDate(), date.getHours(), date.getMinutes(), date.getSeconds(), date.getMilliseconds());
}

/** The Date at which a clock in `zone` shows `clock` (see clockOf). */
export function atClock(clock, zone) {
  const d = new Date(clock);
  return wallTime(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate(), d.getUTCHours(), d.getUTCMinutes(), d.getUTCSeconds(), validZone(zone));
}

const DATE_LINE = /^(EXDATE|RDATE)([^:]*):(.*)$/i;
const stamp = (d) => d.toISOString().replace(/[-:]|\.\d+/g, '');
const dayStamp = (d) => `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;

/** An EXDATE or RDATE line that leaves out or adds `dates`, as days (`allDay`) or moments. */
export const dateLine = (name, dates, allDay) => `${name}${allDay ? ';VALUE=DATE' : ''}:${dates.map(allDay ? dayStamp : stamp).join(',')}`;

/**
 * An EXDATE or RDATE line of a repeat with every date as `fn` answers it: a Date, or null to leave
 * it out. A time without a zone of its own is one in `zone`. Null when no date is left. A line that
 * can't be read, and every other line (the rule), stays as it is.
 */
export function mapDates(line, zone, fn, allDay) {
  const m = DATE_LINE.exec(line);
  if (!m) return line;
  const own = validZone((/;TZID=([^;]+)/i.exec(m[2]) || [])[1]) || validZone(zone);
  const dates = [];
  for (const v of m[3].split(',')) {
    const p = /^(\d{4})(\d\d)(\d\d)(?:T(\d\d)(\d\d)(\d\d)(Z?))?$/i.exec(v.trim());
    if (!p) return line;
    const [y, mo, d, h, mi, s] = p.slice(1, 7).map((x) => Number(x || 0));
    dates.push(p[4] === undefined ? new Date(y, mo - 1, d) : p[7] ? new Date(Date.UTC(y, mo - 1, d, h, mi, s)) : wallTime(y, mo, d, h, mi, s, own));
  }
  const next = dates.map(fn);
  if (next.every((d, i) => d && d.getTime() === dates[i].getTime()) && /T\d/.test(m[3]) !== allDay) return line;
  const left = next.filter(Boolean);
  return left.length ? dateLine(m[1].toUpperCase(), left, allDay) : null;
}

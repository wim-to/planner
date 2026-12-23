// Time zones by name: what a clock there shows, and the Windows names Outlook writes.

import { WINDOWS_ZONES } from './windowsZones.js';

/** The IANA name of a time zone (also from its Windows name), or null when nobody knows it. */
export function validZone(name) {
  if (!name) return null;
  const clean = name.replace(/^"|"$/g, '').replace(/^\//, '');
  const zone = WINDOWS_ZONES[clean] || clean;
  if (known(zone)) return zone;
  // "/freeassociation.sourceforge.net/Europe/Brussels" and the like: the zone is at the end.
  const parts = clean.split('/');
  return [3, 2].filter((n) => parts.length > n).map((n) => parts.slice(-n).join('/')).find(known) || null;
}

function known(zone) {
  if (clocks.has(zone)) return true;
  try {
    new Intl.DateTimeFormat('en-US', { timeZone: zone });
    return true;
  } catch {
    return false;
  }
}

/** The offsets (minutes) of `zone` in the middle of January and of July of `year`. */
const winterSummer = (zone, year) => {
  const key = `${zone} ${year}`;
  if (!seasons.has(key)) seasons.set(key, known(zone) ? [0, 6].map((m) => Math.round(offsetAt(zone, Date.UTC(year, m, 15, 12)) / 60000)) : [null, null]);
  return seasons.get(key);
};
// A file can describe thousands of zones: each is held against the same few.
const seasons = new Map();

/**
 * A zone whose clock is `winter` minutes from UTC in January and `summer` in July: `mine` when that
 * fits, else the first of the zones above that does, or null. For a calendar file that names a zone
 * nobody knows and only describes it (VTIMEZONE).
 */
export function zoneByOffsets(winter, summer, mine, year = new Date().getFullYear()) {
  const fits = (z) => {
    const [a, b] = winterSummer(z, year);
    return a === winter && b === summer;
  };
  return [mine, ...COMMON, ...Object.values(WINDOWS_ZONES)].find((z) => z && fits(z)) || null;
}

// Tried before the rest: one offset is that of many countries.
const COMMON = ['UTC', 'Europe/Brussels', 'Europe/London', 'America/New_York', 'America/Chicago', 'America/Denver', 'America/Los_Angeles', 'Asia/Shanghai', 'Asia/Tokyo'];

// Making one is slow, and an imported file can ask for every zone many times.
const clocks = new Map();

/** The offset (ms) of `zone` from UTC at instant `ms`. */
function offsetAt(zone, ms) {
  let clock = clocks.get(zone);
  if (!clock) clocks.set(zone, (clock = new Intl.DateTimeFormat('en-US', { timeZone: zone, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric' })));
  const parts = clock.formatToParts(new Date(ms));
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

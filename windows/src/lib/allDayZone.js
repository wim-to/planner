// Keeps all-day events on their own dates when the computer's time zone changes (travelling).
// An all-day event is kept as midnight in the zone it was loaded in; after a zone change that
// moment falls on another day, so it is placed at midnight of the same dates in the new zone.
// Timed events are moments and stay as they are: they are shown in the computer's zone.
import { parseYMD } from './dates.js';

/** The computer's time zone now (IANA name, e.g. Europe/Brussels). */
export const currentZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

/** YYYY-MM-DD of the moment `date` in `zone`. */
function ymdIn(date, zone) {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' })
      .formatToParts(date)
      .map((p) => [p.type, p.value]),
  );
  return `${parts.year}-${parts.month}-${parts.day}`;
}

const validZone = (zone) => {
  try {
    return !!zone && !!new Intl.DateTimeFormat('en-US', { timeZone: zone });
  } catch {
    return false;
  }
};

/**
 * `events` with their all-day events moved from midnight in `from` to midnight of the same dates
 * here (in `to`, the computer's zone). The same array when nothing moves.
 */
export function followZone(events, from, to = currentZone()) {
  if (!Array.isArray(events) || !from || from === to || !validZone(from) || !events.some((e) => e && e.allDay)) return events;
  return events.map((e) => {
    if (!e || !e.allDay || !(e.start instanceof Date) || !(e.end instanceof Date)) return e;
    const start = parseYMD(ymdIn(e.start, from));
    let end = parseYMD(ymdIn(e.end, from));
    if (end <= start) end = new Date(start.getFullYear(), start.getMonth(), start.getDate() + 1);
    return { ...e, start, end };
  });
}

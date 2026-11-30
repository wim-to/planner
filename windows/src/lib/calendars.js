// Calendars of other people: grouping, the busy-only role and the address to add one by.
// The same rules are in android/.../data/model/SharedCalendars.kt.

/** Your own calendars first (owner), then the ones shared with you or subscribed to, each in Google's order. */
export function groupCalendars(calendars) {
  const mine = calendars.filter((c) => c.accessRole === 'owner' || c.accessRole === undefined);
  const other = calendars.filter((c) => !mine.includes(c));
  return { mine, other };
}

/** Only free/busy is shared: events come without title or details. */
export const busyOnly = (cal) => !!cal && cal.accessRole === 'freeBusyReader';

/** Events of a busy-only calendar get `title` (the translated "Bezet") when Google sends none. */
export function withBusyTitles(events, calendars, title) {
  const busy = new Set(calendars.filter(busyOnly).map((c) => c.id));
  if (!busy.size) return events;
  return events.map((e) => (busy.has(e.calId) && !e.title ? { ...e, title, busyOnly: true } : e));
}

/**
 * The calendar address in what the user typed or pasted: an e-mail address, a calendar ID
 * (…@group.calendar.google.com) or a Google Calendar link with `cid=` (base64) or `src=`.
 * Returns null when there is no address in it.
 */
export function calendarAddress(input) {
  const text = String(input || '').trim();
  if (!text) return null;
  if (/^https?:\/\//i.test(text)) {
    let url;
    try {
      url = new URL(text);
    } catch {
      return null;
    }
    const src = url.searchParams.get('src');
    if (src) return calendarAddress(src);
    const cid = url.searchParams.get('cid');
    if (cid) return calendarAddress(cid.includes('@') ? cid : decodeBase64(cid));
    return null;
  }
  const address = text.replace(/^mailto:/i, '');
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address) ? address : null;
}

function decodeBase64(value) {
  try {
    const b64 = value.replace(/-/g, '+').replace(/_/g, '/');
    return atob(b64 + '='.repeat((4 - (b64.length % 4)) % 4));
  } catch {
    return '';
  }
}

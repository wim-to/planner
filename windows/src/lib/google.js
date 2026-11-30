// Google Calendar v3 client. `request(service, {method, path, query, body})` is the platform door
// (Electron main process or the web session); it adds the token.

import { offsetISO, parseYMD, ymd } from './dates.js';
import { joinLink } from './commands.js';

export const EVENT_TYPES = ['default', 'outOfOffice', 'focusTime', 'fromGmail'];
const enc = encodeURIComponent;

export class ApiError extends Error {
  constructor(service, status, data) {
    super((data && (data.error?.message || data.message || data.err || data.error)) || `HTTP ${status}`);
    this.service = service;
    this.status = status;
    this.data = data;
  }
}

/**
 * True when Google refused because the sign-in lacks a scope (a sign-in from before that scope
 * was added): the user must sign in to Google again. Android: GoogleScope.isScopeError.
 */
export function isScopeError(e) {
  if (!e || e.status !== 403) return false;
  let text = e.message || '';
  try {
    text += ` ${JSON.stringify(e.data ?? '')}`;
  } catch {
    // keep the message only
  }
  return /ACCESS_TOKEN_SCOPE_INSUFFICIENT|insufficient authentication scopes/i.test(text);
}

/** True when the request never reached the service (no connection, DNS, blocked): the platform door answers status 0. */
export const isNetworkError = (e) => !!e && e.status === 0;

export async function call(request, service, req) {
  const res = await request(service, req);
  if (res.status >= 200 && res.status < 300) return res.data;
  throw new ApiError(service, res.status, res.data);
}

export function fromGoogle(item, calId) {
  const allDay = !!item.start?.date;
  const start = allDay ? parseYMD(item.start.date) : new Date(item.start?.dateTime);
  const end = allDay ? parseYMD(item.end?.date || item.start.date) : new Date(item.end?.dateTime || item.start?.dateTime);
  const attendees = (item.attendees || []).filter((a) => !a.resource);
  return {
    id: item.id,
    calId,
    title: item.summary || '',
    description: item.description || '',
    location: item.location || '',
    start,
    end,
    allDay,
    attendees,
    rawAttendees: item.attendees || [],
    hasGuests: attendees.some((a) => !a.self),
    selfDeclined: attendees.some((a) => a.self && a.responseStatus === 'declined'),
    status: item.status || 'confirmed',
    transparency: item.transparency || 'opaque',
    colorId: item.colorId || null,
    htmlLink: item.htmlLink || '',
    eventType: item.eventType || 'default',
    recurring: !!item.recurringEventId,
    recurringEventId: item.recurringEventId || null,
    recurrence: item.recurrence || null,
    reminders: item.reminders || { useDefault: true },
    selfResponse: (attendees.find((a) => a.self) || {}).responseStatus || null,
    joinLink: joinLink(item),
    // An event organized by the calendar itself (a shared calendar you may write to) counts as yours, as on Android.
    organizerSelf: item.organizer ? !!item.organizer.self || item.organizer.email === calId : true,
  };
}

/**
 * An event as Google would send it, from Planner's form of it (fromGoogle). Used for the answer
 * to a change made offline (lib/outbox.js), so the app keeps every field it showed.
 */
export function toGoogleRaw(ev) {
  return {
    id: ev.id,
    summary: ev.title,
    description: ev.description,
    location: ev.location,
    ...toGoogleTimes(ev.start, ev.end, ev.allDay),
    attendees: ev.rawAttendees,
    status: ev.status,
    transparency: ev.transparency,
    colorId: ev.colorId || undefined,
    htmlLink: ev.htmlLink,
    eventType: ev.eventType,
    recurringEventId: ev.recurringEventId || undefined,
    recurrence: ev.recurrence || undefined,
    reminders: ev.reminders,
    hangoutLink: ev.joinLink || undefined,
    organizer: ev.organizerSelf ? { self: true } : { self: false },
  };
}

/** A `calendarList` entry. `accessRole` decides what Planner may do with it (see lib/calendars.js). */
export function calendarFromGoogle(c) {
  const accessRole = c.accessRole || 'reader';
  return {
    id: c.id,
    name: c.summaryOverride || c.summary || c.id,
    color: c.backgroundColor || '#2D7FF9',
    primary: !!c.primary,
    defaultReminders: c.defaultReminders || [],
    accessRole,
    writable: accessRole === 'owner' || accessRole === 'writer',
  };
}

const zone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

/** Google start/end; the time zone is included because recurring events need it. */
export function toGoogleTimes(start, end, allDay) {
  if (allDay) return { start: { date: ymd(start) }, end: { date: ymd(end) } };
  return { start: { dateTime: offsetISO(start), timeZone: zone() }, end: { dateTime: offsetISO(end), timeZone: zone() } };
}

export function createGoogle(request) {
  const g = (req) => call(request, 'google', req);
  return {
    async calendars() {
      const out = [];
      let pageToken;
      do {
        const data = await g({ path: 'users/me/calendarList', query: { maxResults: 250, pageToken } });
        out.push(...(data.items || []));
        pageToken = data.nextPageToken;
      } while (pageToken);
      return out.map(calendarFromGoogle);
    },
    /** Adds a calendar someone shared (its address) to your Google calendar list. */
    addCalendar: async (id) => calendarFromGoogle(await g({ method: 'POST', path: 'users/me/calendarList', body: { id } })),
    async events(calId, timeMin, timeMax) {
      const out = [];
      let pageToken;
      let pages = 0;
      do {
        const data = await g({
          path: `calendars/${enc(calId)}/events`,
          query: { singleEvents: true, orderBy: 'startTime', timeMin: timeMin.toISOString(), timeMax: timeMax.toISOString(), maxResults: 2500, eventTypes: EVENT_TYPES, pageToken },
        });
        out.push(...(data.items || []));
        pageToken = data.nextPageToken;
        pages += 1;
      } while (pageToken && pages < 10);
      return out.filter((e) => e.status !== 'cancelled' && e.start).map((e) => fromGoogle(e, calId));
    },
    /** A few events matching a text (for the calendar sync label). */
    search: async (calId, q, maxResults = 10) => ((await g({ path: `calendars/${enc(calId)}/events`, query: { q, maxResults, singleEvents: true } })).items || []).map((e) => ({ id: e.id, title: e.summary || '', description: e.description || '' })),
    async event(calId, id) {
      try {
        return fromGoogle(await g({ path: `calendars/${enc(calId)}/events/${enc(id)}` }), calId);
      } catch (e) {
        if (e.status === 404 || e.status === 410) return null;
        throw e;
      }
    },
    /** Inserts an event; `sendUpdates` is 'all' only when the user chose to email the guests. */
    insert: async (calId, body, sendUpdates = 'none') => fromGoogle(await g({ method: 'POST', path: `calendars/${enc(calId)}/events`, query: { sendUpdates }, body }), calId),
    patch: async (calId, id, body, sendUpdates = 'none') => fromGoogle(await g({ method: 'PATCH', path: `calendars/${enc(calId)}/events/${enc(id)}`, query: { sendUpdates }, body }), calId),
    remove: (calId, id, sendUpdates = 'none') => g({ method: 'DELETE', path: `calendars/${enc(calId)}/events/${enc(id)}`, query: { sendUpdates } }),
    /** Moves an event to another calendar (organizer only). */
    move: async (calId, id, destination) => fromGoogle(await g({ method: 'POST', path: `calendars/${enc(calId)}/events/${enc(id)}/move`, query: { destination, sendUpdates: 'none' } }), destination),
  };
}

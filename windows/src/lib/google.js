// Google Calendar v3 client. `request(service, {method, path, query, body, acct})` is the platform
// door (Electron main process or the web session); it adds the token of the account `acct`.

import { AUTO_COLOR_PROP, PROJECT_PROP, styleOf } from './eventStyle.js';
import { NOTE_PROP, NOTE_TITLE_PROP, noteOf } from './meetingNotes.js';
import { isWholeDays, offsetISO, parseYMD, ymd } from './dates.js';
import { joinLink } from './commands.js';
import { CALENDAR_COLORS } from './settings.js';
import { statusFromGoogle, statusProps } from './statusEvents.js';
import { rightsBody, rightsOf } from './eventExtras.js';
import { birthdayContact, createBirthYears, withAges } from './birthdays.js';

export const EVENT_TYPES = ['default', 'outOfOffice', 'focusTime', 'workingLocation', 'fromGmail'];

/**
 * Google's birthdays (eventType 'birthday') live in each account's primary calendar. Planner shows
 * them as a calendar of their own, "Verjaardagen", read only: its id is the primary calendar's id
 * with this ending. Android: GoogleCalendarClient.BIRTHDAYS.
 */
export const BIRTHDAYS = '#birthdays';
export const BIRTHDAY_COLOR = '#33B679';
export const isBirthdays = (calId) => typeof calId === 'string' && calId.endsWith(BIRTHDAYS);
/** The Google calendar a (birthdays) calendar id is read from. */
export const sourceCalendar = (calId) => (isBirthdays(calId) ? calId.slice(0, -BIRTHDAYS.length) : calId);

/** The birthdays calendar of an account's calendar list, after its primary calendar; none without a primary calendar. */
export function withBirthdays(calendars) {
  const out = [];
  for (const c of calendars) {
    out.push(c);
    if (c.primary && c.accessRole === 'owner') {
      out.push({ id: c.id + BIRTHDAYS, name: c.name, color: BIRTHDAY_COLOR, primary: false, defaultReminders: [], accessRole: 'reader', writable: false, birthdays: true, ...(c.acct ? { acct: c.acct } : {}) });
    }
  }
  return out;
}
const enc = encodeURIComponent;
const KNOWS = { conferenceDataVersion: 1, supportsAttachments: true };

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

/**
 * The platform door for one account: every request carries `acct` (spec section 3, "Several
 * accounts per connection"). Without an account the request is passed on as it is.
 */
export const withAccount = (request, acct) => (acct == null ? request : (service, req) => request(service, { ...req, acct }));

/** True when the request never reached the service (no connection, DNS, blocked): the platform door answers status 0. */
export const isNetworkError = (e) => !!e && e.status === 0;

export async function call(request, service, req) {
  const res = await request(service, req);
  if (res.status >= 200 && res.status < 300) return res.data;
  throw new ApiError(service, res.status, res.data);
}

/**
 * Whether times for `ev` are written as dates: `allDay` as shown, unless Google keeps `ev` with
 * times from 0:00 to 0:00 (timedAllDay); that stays so, also when it is moved.
 */
export const asDates = (ev, allDay = ev && ev.allDay) => !!allDay && !(ev && ev.timedAllDay);

export function fromGoogle(item, calId) {
  const dateOnly = !!item.start?.date;
  const start = dateOnly ? parseYMD(item.start.date) : new Date(item.start?.dateTime);
  const end = dateOnly ? parseYMD(item.end?.date || item.start.date) : new Date(item.end?.dateTime || item.start?.dateTime);
  // 0:00 to 0:00 is shown as all-day too; its times in Google change only when you move it.
  const allDay = dateOnly || isWholeDays(start, end);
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
    // Shown as all-day, kept with times in Google (asDates).
    timedAllDay: allDay && !dateOnly,
    attendees,
    rawAttendees: item.attendees || [],
    // An organizer can hide the guest list: then Google names only you, on an event that isn't yours.
    hasGuests: attendees.some((a) => !a.self) || (attendees.length > 0 && !(item.organizer ? !!item.organizer.self || item.organizer.email === calId : true)),
    // Declined by you, or by the calendar's own owner when it is another account's calendar you see (its id is that address).
    selfDeclined: attendees.some((a) => (a.self || (a.email || '').toLowerCase() === calId.toLowerCase()) && a.responseStatus === 'declined'),
    status: item.status || 'confirmed',
    updated: item.updated || null,
    transparency: item.transparency || 'opaque',
    colorId: item.colorId || null,
    // Its Planner project and the colour Planner wrote for that project (lib/eventStyle.js).
    ...styleOf(item),
    // Its linked meeting note (lib/meetingNotes.js).
    ...noteOf(item),
    // A planned routine (lib/routineEvents.js): its Notion page id, and the time of an "Altijd inplannen" series.
    routineId: (item.extendedProperties && item.extendedProperties.private && item.extendedProperties.private.plannerRoutine) || null,
    routineAt: (item.extendedProperties && item.extendedProperties.private && item.extendedProperties.private.plannerRoutineAt) || null,
    htmlLink: item.htmlLink || '',
    eventType: item.eventType || 'default',
    // A birthday's contact, for its age (lib/birthdays.js).
    birthdayContact: birthdayContact(item),
    // Out of office, focus time, working location: their own settings (lib/statusEvents.js).
    ...statusFromGoogle(item),
    recurring: !!item.recurringEventId,
    recurringEventId: item.recurringEventId || null,
    recurrence: item.recurrence || null,
    // The zone it was planned in: a series repeats on the clock there (lib/recurring.js).
    timeZone: (item.start && item.start.timeZone) || null,
    // An instance's start as its series planned it (it stays when the instance is moved).
    originalStart: item.originalStartTime ? (item.originalStartTime.date ? parseYMD(item.originalStartTime.date) : new Date(item.originalStartTime.dateTime)) : null,
    visibility: item.visibility || 'default',
    conferenceData: item.conferenceData || null,
    // What its guests may do, and its Google Drive files (lib/eventExtras.js).
    guestRights: rightsOf(item),
    attachments: item.attachments || [],
    reminders: item.reminders || { useDefault: true },
    selfResponse: (attendees.find((a) => a.self) || {}).responseStatus || null,
    joinLink: joinLink(item),
    // An event organized by the calendar itself (a shared calendar you may write to) counts as yours, as on Android.
    // Who made it, so an "Altijd inplannen" series of someone else on a shared calendar stays theirs (seriesSeen).
    creator: (item.creator && item.creator.email) || null,
    organizerSelf: item.organizer ? !!item.organizer.self || item.organizer.email === calId : true,
  };
}

/**
 * An event as Google would send it, from Planner's form of it (fromGoogle). Used for the answer
 * to a change made offline (lib/outbox.js), so the app keeps every field it showed.
 */
export function toGoogleRaw(ev) {
  const times = toGoogleTimes(ev.start, ev.end, asDates(ev), ev.timeZone || undefined);
  if (!ev.timeZone) for (const at of [times.start, times.end]) delete at.timeZone;
  return {
    id: ev.id,
    summary: ev.title,
    description: ev.description,
    location: ev.location,
    ...times,
    attendees: ev.rawAttendees,
    ...(ev.creator && { creator: { email: ev.creator } }),
    status: ev.status,
    transparency: ev.transparency,
    colorId: ev.colorId || undefined,
    extendedProperties:
      ev.projectId || ev.autoColor || ev.noteId || ev.routineId
        ? { private: { ...(ev.projectId ? { [PROJECT_PROP]: ev.projectId } : {}), ...(ev.autoColor ? { [AUTO_COLOR_PROP]: ev.autoColor } : {}), ...(ev.noteId ? { [NOTE_PROP]: ev.noteId, [NOTE_TITLE_PROP]: ev.noteTitle || '' } : {}), ...(ev.routineId ? { plannerRoutine: ev.routineId } : {}), ...(ev.routineAt ? { plannerRoutineAt: ev.routineAt } : {}) } }
        : undefined,
    htmlLink: ev.htmlLink,
    eventType: ev.eventType,
    ...statusProps(ev.eventType, ev),
    recurringEventId: ev.recurringEventId || undefined,
    originalStartTime: ev.originalStart ? { dateTime: ev.originalStart.toISOString() } : undefined,
    recurrence: ev.recurrence || undefined,
    visibility: ev.visibility && ev.visibility !== 'default' ? ev.visibility : undefined,
    conferenceData: ev.conferenceData || undefined,
    ...(ev.guestRights ? rightsBody(ev.guestRights) : {}),
    attachments: ev.attachments && ev.attachments.length ? ev.attachments : undefined,
    reminders: ev.reminders,
    hangoutLink: ev.joinLink || undefined,
    organizer: ev.organizerSelf ? { self: true } : { self: false },
  };
}

/**
 * The colour Google Calendar shows for a calendar-list colour. For its 24 own colours the API
 * still reports the old, paler ones (`backgroundColor`), so those become the colour Google shows;
 * a colour of your own stays as it is.
 */
export function calendarColorFromGoogle(color) {
  if (typeof color !== 'string') return color;
  const own = CALENDAR_COLORS.find(([, , , old]) => old.toLowerCase() === color.toLowerCase());
  return own ? own[1] : color;
}

/**
 * The calendarList body for a colour. One of Google's 24 calendar colours is written as that
 * colour (its `colorId` and the old colour the API knows it by), so Google Calendar shows it under
 * its own name; any other colour as it is, with black or white text on it, whichever reads better.
 * Google only takes black or white text: the #1d1d1d of its colour list is refused ("Invalid
 * foreground color").
 */
export function calendarColorBody(color) {
  const own = CALENDAR_COLORS.find(([, c]) => c.toLowerCase() === String(color).toLowerCase());
  if (own) return { colorId: own[2], backgroundColor: own[3].toLowerCase(), foregroundColor: '#000000' };
  const hex = String(color).replace('#', '');
  const [r, g, b] = [0, 2, 4].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  const light = 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.179;
  return { backgroundColor: `#${hex.toLowerCase()}`, foregroundColor: light ? '#000000' : '#ffffff' };
}

/** A `calendarList` entry. `accessRole` decides what Planner may do with it (see lib/calendars.js). */
export function calendarFromGoogle(c) {
  const accessRole = c.accessRole || 'reader';
  return {
    id: c.id,
    name: c.summaryOverride || c.summary || c.id,
    color: calendarColorFromGoogle(c.backgroundColor) || '#2D7FF9',
    primary: !!c.primary,
    defaultReminders: c.defaultReminders || [],
    accessRole,
    writable: accessRole === 'owner' || accessRole === 'writer',
    // Whether Google makes Meet links here (lib/eventExtras.js canMeet).
    ...(c.conferenceProperties?.allowedConferenceSolutionTypes ? { meet: c.conferenceProperties.allowedConferenceSolutionTypes.includes('hangoutsMeet') } : {}),
    // The e-mail of the account that owns a secondary calendar (decides its account, lib/calendars.js).
    ...(c.dataOwner ? { dataOwner: c.dataOwner } : {}),
  };
}

const zone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

/**
 * [body] for a PATCH: Google merges `start` and `end` into what the event has, so a timed event made
 * whole-day (or the other way round) would keep its old `dateTime` (or `date`) and Google refuses it
 * ("Invalid start time"). The key not used is sent as null, which clears it (Android: patchTimes).
 */
export function patchTimes(body) {
  if (!body || (!body.start && !body.end)) return body;
  const cleared = (t) => {
    if (!t || typeof t !== 'object') return t;
    if ('date' in t && !('dateTime' in t)) return { ...t, dateTime: null };
    if ('dateTime' in t && !('date' in t)) return { ...t, date: null };
    return t;
  };
  const out = { ...body };
  if (body.start) out.start = cleared(body.start);
  if (body.end) out.end = cleared(body.end);
  return out;
}

/** Google start/end; the time zone (this device's, or `tz`) is included because recurring events need it. */
export function toGoogleTimes(start, end, allDay, tz = zone()) {
  if (allDay) return { start: { date: ymd(start) }, end: { date: ymd(end) } };
  return { start: { dateTime: offsetISO(start), timeZone: tz }, end: { dateTime: offsetISO(end), timeZone: tz } };
}

/**
 * `acctOf(calId)` names the Google account a calendar belongs to (lib/calendars.js calendarAcct);
 * every event call is made with that account.
 */
export function createGoogle(request, { acctOf = () => undefined } = {}) {
  const withAcct = (req, acct) => (acct ? { ...req, acct } : req);
  const forCal = (calId, req) => call(request, 'google', withAcct(req, acctOf(calId)));
  // A birthdays calendar is read from its primary calendar, with only the birthday events.
  const eventsPath = (calId) => `calendars/${enc(sourceCalendar(calId))}/events`;
  const typesOf = (calId) => (isBirthdays(calId) ? ['birthday'] : EVENT_TYPES);
  // A birthday shows the age when its contact has a year of birth (lib/birthdays.js).
  const birthYears = createBirthYears(request);
  const ages = async (calId, list) => {
    if (!isBirthdays(calId)) return list;
    const contacts = list.map((e) => e.birthdayContact).filter(Boolean);
    if (!contacts.length) return list;
    return withAges(list, await birthYears.years(acctOf(calId), contacts));
  };
  return {
    /** One Google account's calendar list ("main" or missing: the main account); each calendar gets `acct`. */
    async calendars(acct) {
      const out = [];
      let pageToken;
      do {
        const data = await call(request, 'google', withAcct({ path: 'users/me/calendarList', query: { maxResults: 250, pageToken } }, acct));
        out.push(...(data.items || []));
        pageToken = data.nextPageToken;
      } while (pageToken);
      return withBirthdays(out.map((c) => ({ ...calendarFromGoogle(c), acct: acct || 'main' })));
    },
    async events(calId, timeMin, timeMax) {
      const out = [];
      let pageToken;
      let pages = 0;
      do {
        const data = await forCal(calId, {
          path: eventsPath(calId),
          query: { singleEvents: true, orderBy: 'startTime', timeMin: timeMin.toISOString(), timeMax: timeMax.toISOString(), maxResults: 2500, eventTypes: typesOf(calId), pageToken },
        });
        out.push(...(data.items || []));
        pageToken = data.nextPageToken;
        pages += 1;
      } while (pageToken && pages < 10);
      return ages(calId, out.filter((e) => e.status !== 'cancelled' && e.start).map((e) => fromGoogle(e, calId)));
    },
    /** A few events matching a text (for the calendar sync label). */
    search: async (calId, q, maxResults = 10) => ((await forCal(calId, { path: `calendars/${enc(calId)}/events`, query: { q, maxResults, singleEvents: true } })).items || []).map((e) => ({ id: e.id, title: e.summary || '', description: e.description || '', creator: (e.creator && e.creator.email) || '' })),
    async event(calId, id) {
      try {
        const item = await forCal(calId, { path: `${eventsPath(calId)}/${enc(id)}` });
        // An event id of the primary calendar opened as a birthday (or the other way round) is not found.
        if (isBirthdays(calId) !== (item.eventType === 'birthday')) return null;
        return (await ages(calId, [fromGoogle(item, calId)]))[0];
      } catch (e) {
        if (e.status === 404 || e.status === 410) return null;
        throw e;
      }
    },
    /**
     * Every instance of a repeating event, cancelled ones included (they count for an RRULE COUNT):
     * {list: [{id, originalStart}], complete}; `complete` is false when Google had more pages than read.
     */
    async instances(calId, id) {
      const list = [];
      let pageToken;
      let pages = 0;
      do {
        const data = await forCal(calId, { path: `calendars/${enc(calId)}/events/${enc(id)}/instances`, query: { showDeleted: true, maxResults: 2500, pageToken } });
        for (const item of data.items || []) {
          const o = item.originalStartTime || item.start;
          const originalStart = o ? (o.date ? parseYMD(o.date) : new Date(o.dateTime)) : null;
          if (originalStart && !Number.isNaN(originalStart.getTime())) list.push({ id: item.id, originalStart });
        }
        pageToken = data.nextPageToken;
        pages += 1;
      } while (pageToken && pages < 4);
      return { list, complete: !pageToken };
    },
    /**
     * The series `id` and its occurrences up to `until` (deleted ones included, and five weeks more
     * for one that was moved ahead), as Google sends them; null when it is gone or starts later.
     * Fails when Google doesn't give them all.
     */
    async history(calId, id, until) {
      let series;
      try {
        series = await forCal(calId, { path: `${eventsPath(calId)}/${enc(id)}` });
      } catch (e) {
        if (e.status === 404 || e.status === 410) return null;
        throw e;
      }
      if (series.status === 'cancelled' || !series.recurrence || !series.start?.dateTime || new Date(series.start.dateTime) >= until) return null;
      const timeMax = new Date(until.getTime() + 35 * 86400000).toISOString();
      const items = [];
      let pageToken;
      for (let page = 0; page === 0 || pageToken; page += 1) {
        if (page === 20) throw new Error('too many occurrences');
        const data = await forCal(calId, { path: `calendars/${enc(calId)}/events/${enc(id)}/instances`, query: { showDeleted: true, maxResults: 2500, timeMax, pageToken } });
        items.push(...(data.items || []));
        pageToken = data.nextPageToken;
      }
      return { series, items };
    },
    /**
     * Where a series' occurrences that were deleted one by one stood, up to five years ahead. Fails
     * when Google doesn't say: a change of the series without them would bring those days back.
     */
    async skipped(calId, id, now = Date.now()) {
      const query = { showDeleted: true, maxResults: 2500, timeMax: new Date(now + 5 * 365 * 86400000).toISOString(), fields: 'nextPageToken,items(status,originalStartTime)' };
      const items = [];
      let pageToken;
      for (let page = 0; page === 0 || (pageToken && page < 20); page += 1) {
        const data = await forCal(calId, { path: `calendars/${enc(calId)}/events/${enc(id)}/instances`, query: { ...query, pageToken } });
        items.push(...(data.items || []));
        pageToken = data.nextPageToken;
      }
      return items
        .filter((i) => i.status === 'cancelled' && i.originalStartTime)
        .map((i) => (i.originalStartTime.date ? parseYMD(i.originalStartTime.date) : new Date(i.originalStartTime.dateTime)))
        .filter((d) => !Number.isNaN(d.getTime()));
    },
    /**
     * Inserts an event; `sendUpdates` is 'all' only when the user chose to email the guests. Google
     * takes `conferenceData` and `attachments` only from an app that says it knows them (KNOWS),
     * also on a change: one without them leaves them as they are.
     */
    insert: async (calId, body, sendUpdates = 'none') => fromGoogle(await forCal(calId, { method: 'POST', path: `calendars/${enc(calId)}/events`, query: { sendUpdates, ...KNOWS }, body }), calId),
    patch: async (calId, id, body, sendUpdates = 'none') => fromGoogle(await forCal(calId, { method: 'PATCH', path: `calendars/${enc(calId)}/events/${enc(id)}`, query: { sendUpdates, ...KNOWS }, body: patchTimes(body) }), calId),
    /**
     * A calendar's colour in the account's calendar list (Wim, 2026-12-05: a colour changed in Planner
     * is Google's colour), with a text colour that reads on it.
     */
    setCalendarColor: async (calId, color) => calendarFromGoogle(await forCal(calId, { method: 'PATCH', path: `users/me/calendarList/${enc(calId)}`, query: { colorRgbFormat: true }, body: calendarColorBody(color) })),
    remove: (calId, id, sendUpdates = 'none') => forCal(calId, { method: 'DELETE', path: `calendars/${enc(calId)}/events/${enc(id)}`, query: { sendUpdates } }),
    /** Moves an event to another calendar of the same Google account (organizer only). */
    move: async (calId, id, destination) => fromGoogle(await forCal(calId, { method: 'POST', path: `calendars/${enc(calId)}/events/${enc(id)}/move`, query: { destination, sendUpdates: 'none' } }), destination),
  };
}

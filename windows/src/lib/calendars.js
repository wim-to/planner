// Calendars of other people: grouping and the busy-only role; and which Google account a calendar belongs to.
// The same rules are in android/.../data/model/SharedCalendars.kt.

import { rightsBody } from './eventExtras.js';
import { asDates, toGoogleTimes } from './google.js';
import { validZone } from './zones.js';

/** Your own calendars first (owner), then the ones shared with you or subscribed to, each in Google's order. */
export function groupCalendars(calendars) {
  const mine = calendars.filter((c) => c.accessRole === 'owner' || c.accessRole === undefined);
  const other = calendars.filter((c) => !mine.includes(c));
  return { mine, other };
}

/**
 * Every Google account's calendar list in one (spec section 3, "Several accounts per connection"):
 * `lists` is [{acct, calendars}] with the main account ("main") first, then the extra accounts in
 * their order. Each calendar gets its `acct`.
 */
export function mergeAccountCalendars(lists) {
  // A calendar in several accounts belongs to the account that owns it (Wim, 2026-12-07, #172):
  // it shows under that account in Settings and is read and written with it, in the place it first
  // showed up. Owned by none of them, the first account that lists it (main first).
  const emails = accountEmails(lists);
  const rank = (c, acct) => ownerRank(c, emails[acct]);
  const seen = new Map();
  const out = [];
  for (const { acct, calendars } of lists) {
    for (const c of calendars || []) {
      const first = seen.get(c.id);
      if (!first) {
        seen.set(c.id, { index: out.length, rank: rank(c, acct) });
        out.push({ ...c, acct });
      } else if (rank(c, acct) < first.rank) {
        const color = c.color || out[first.index].color;
        out[first.index] = { ...c, acct, color };
        first.rank = rank(c, acct);
      }
    }
  }
  return out;
}

/**
 * Which listing of a calendar counts (account, access, colour): its own account's (primary, or the
 * account Google names as its `dataOwner`), then one with `owner` access (which someone who may
 * "make changes and manage sharing" also has), then the first.
 */
function ownerRank(c, email) {
  if (c.primary || (c.dataOwner && email && c.dataOwner.toLowerCase() === email)) return 0;
  return c.accessRole === 'owner' ? 1 : 2;
}

/** Each account's e-mail: the id of its primary calendar (lower case). */
function accountEmails(lists) {
  const out = {};
  for (const { acct, calendars } of lists) {
    const primary = (calendars || []).find((c) => c.primary);
    if (primary) out[acct] = String(primary.id).toLowerCase();
  }
  return out;
}

/** The Google account a calendar is read and written with: its `acct`, or the main account. */
export function calendarAcct(calendars, calId) {
  const cal = calendars.find((c) => c.id === calId);
  return (cal && cal.acct) || 'main';
}

/**
 * The calendars in the user's order (`calOrder`, Settings › Agenda's › Volgorde; Wim, 2026-12-12):
 * the listed ones first, then the rest with your own before the ones shared with you, each in
 * Google's order. Lists, filters and calendar choices show them in this order.
 */
export function orderCalendars(calendars, calOrder = []) {
  const { mine, other } = groupCalendars(calendars || []);
  const at = new Map((Array.isArray(calOrder) ? calOrder : []).map((id, i) => [id, i]));
  return [...mine, ...other]
    .map((c, i) => ({ c, rank: at.has(c.id) ? at.get(c.id) : at.size + i }))
    .sort((a, b) => a.rank - b.rank)
    .map((x) => x.c);
}

/** The settings with the calendars in the order of `ids` (after a move in the order editor). */
export const withCalOrder = (settings, ids) => ({ ...settings, calOrder: [...ids] });

/** `list` with the item at `from` moved to `to` (the order editor's up, down and drag). */
export function moveItem(list, from, to) {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return list;
  const out = [...list];
  const [x] = out.splice(from, 1);
  out.splice(to, 0, x);
  return out;
}

/**
 * Calendars per Google account, in the order of `accounts` (the platform's Google account list,
 * main first): [{acct, name, main, calendars}], only accounts with calendars. A calendar without
 * an account, or of an account that is no longer listed, goes with the main account. With
 * `calOrder` (the synced `calOrder`), each account's calendars are in the user's order.
 */
export function calendarsByAccount(calendars, accounts = [], calOrder = null) {
  if (calOrder) calendars = orderCalendars(calendars, calOrder);
  const order = accounts.length ? accounts : [{ acct: 'main', name: '', main: true }];
  const known = new Set(order.map((a) => a.acct));
  const owner = (c) => (c.acct && known.has(c.acct) ? c.acct : 'main');
  return order.map((a) => ({ acct: a.acct, name: a.name || '', main: !!a.main, calendars: calendars.filter((c) => owner(c) === a.acct) })).filter((g) => g.calendars.length);
}

/** Only free/busy is shared: events come without title or details. */
export const busyOnly = (cal) => !!cal && cal.accessRole === 'freeBusyReader';

/** Events of a busy-only calendar get `title` (the translated "Bezet") when Google sends none. */
export function withBusyTitles(events, calendars, title) {
  const busy = new Set(calendars.filter(busyOnly).map((c) => c.id));
  if (!busy.size) return events;
  return events.map((e) => (busy.has(e.calId) && !e.title ? { ...e, title, busyOnly: true } : e));
}

/** True when two calendars are read and written with the same Google account (Google can move an event between them). */
export const sameGoogleAccount = (calendars, calA, calB) => calendarAcct(calendars, calA) === calendarAcct(calendars, calB);

/**
 * How an event gets from calendar `from` to calendar `to`: 'move' (Google moves it, the event keeps
 * its id and everything in it) or 'copy' (another Google account: Google can't move it, so it is
 * made again there and removed here). A failed move is an error, never a reason to copy.
 */
export const transferMode = (calendars, from, to) => (sameGoogleAccount(calendars, from, to) ? 'move' : 'copy');

/**
 * The body that makes `ev` again in another calendar with every field Planner can write: title,
 * times, description, place, guests, reminders, colour, visibility, free/busy, the meeting link, guest permissions, attachments and time zone.
 */
export function eventCopyBody(ev) {
  return {
    summary: ev.title || '',
    ...toGoogleTimes(ev.start, ev.end, asDates(ev), validZone(ev.timeZone) || undefined),
    ...(ev.description ? { description: ev.description } : {}),
    ...(ev.location ? { location: ev.location } : {}),
    ...(ev.rawAttendees && ev.rawAttendees.length ? { attendees: ev.rawAttendees } : {}),
    ...(ev.reminders ? { reminders: ev.reminders } : {}),
    ...(ev.colorId ? { colorId: ev.colorId } : {}),
    ...(ev.visibility && ev.visibility !== 'default' ? { visibility: ev.visibility } : {}),
    ...(ev.transparency ? { transparency: ev.transparency } : {}),
    ...(ev.conferenceData ? { conferenceData: ev.conferenceData } : {}),
    ...(ev.guestRights ? rightsBody(ev.guestRights) : {}),
    ...(ev.attachments && ev.attachments.length ? { attachments: ev.attachments } : {}),
  };
}

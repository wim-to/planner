// Calendars of other people: grouping and the busy-only role; and which Google account a calendar belongs to.
// The same rules are in android/.../data/model/SharedCalendars.kt.

import { toGoogleTimes } from './google.js';

/** Your own calendars first (owner), then the ones shared with you or subscribed to, each in Google's order. */
export function groupCalendars(calendars) {
  const mine = calendars.filter((c) => c.accessRole === 'owner' || c.accessRole === undefined);
  const other = calendars.filter((c) => !mine.includes(c));
  return { mine, other };
}

/**
 * Every Google account's calendar list in one (spec section 3, "Several accounts per connection"):
 * `lists` is [{acct, calendars}] with the main account ("main") first, then the extra accounts in
 * their order. Each calendar gets its `acct`. `owners` maps a calendar id to its owner's e-mail
 * (Google's `dataOwner`, see ownerChecks).
 */
export function mergeAccountCalendars(lists, owners = {}) {
  // A calendar in several accounts belongs to the account that owns it (Wim, 2026-12-07, #172):
  // it shows under that account in Settings and is read and written with it, in the place it first
  // showed up. Owned by none of them, the first account that lists it (main first).
  const emails = accountEmails(lists);
  const rank = (c, acct) => (c.primary || (owners[c.id] && emails[acct] === owners[c.id].toLowerCase()) ? 0 : c.accessRole === 'owner' ? 1 : 2);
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

/** Each account's e-mail: the id of its primary calendar (lower case). */
function accountEmails(lists) {
  const out = {};
  for (const { acct, calendars } of lists) {
    const primary = (calendars || []).find((c) => c.primary);
    if (primary) out[acct] = String(primary.id).toLowerCase();
  }
  return out;
}

/**
 * The calendars whose owner the calendar lists can't tell: listed by several accounts, none of them
 * as its primary calendar, with `owner` access in more than one (someone who may "make changes and
 * manage sharing" gets `owner` too). Their owner is asked from Google (`dataOwner`): [{id, acct}],
 * `acct` an account that can read it.
 */
export function ownerChecks(lists) {
  const listings = new Map();
  for (const { acct, calendars } of lists) {
    for (const c of calendars || []) {
      if (c.birthdays) continue;
      if (!listings.has(c.id)) listings.set(c.id, []);
      listings.get(c.id).push({ c, acct });
    }
  }
  const out = [];
  for (const [id, ls] of listings) {
    const owners = ls.filter((l) => l.c.accessRole === 'owner');
    if (owners.length > 1 && !ls.some((l) => l.c.primary)) out.push({ id, acct: owners[0].acct });
  }
  return out;
}

/** The Google account a calendar is read and written with: its `acct`, or the main account. */
export function calendarAcct(calendars, calId) {
  const cal = calendars.find((c) => c.id === calId);
  return (cal && cal.acct) || 'main';
}

/**
 * Calendars per Google account, in the order of `accounts` (the platform's Google account list,
 * main first): [{acct, name, main, calendars}], only accounts with calendars. A calendar without
 * an account, or of an account that is no longer listed, goes with the main account.
 */
export function calendarsByAccount(calendars, accounts = []) {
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
 * times, description, place, guests, reminders, colour, visibility, free/busy and the meeting link.
 */
export function eventCopyBody(ev) {
  return {
    summary: ev.title || '',
    ...toGoogleTimes(ev.start, ev.end, !!ev.allDay),
    ...(ev.description ? { description: ev.description } : {}),
    ...(ev.location ? { location: ev.location } : {}),
    ...(ev.rawAttendees && ev.rawAttendees.length ? { attendees: ev.rawAttendees } : {}),
    ...(ev.reminders ? { reminders: ev.reminders } : {}),
    ...(ev.colorId ? { colorId: ev.colorId } : {}),
    ...(ev.visibility && ev.visibility !== 'default' ? { visibility: ev.visibility } : {}),
    ...(ev.transparency ? { transparency: ev.transparency } : {}),
    ...(ev.conferenceData ? { conferenceData: ev.conferenceData } : {}),
  };
}

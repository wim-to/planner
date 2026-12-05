// Calendars of other people: grouping and the busy-only role; and which Google account a calendar belongs to.
// The same rules are in android/.../data/model/SharedCalendars.kt.

import { toGoogleTimes } from "./google.js";

/** Your own calendars first (owner), then the ones shared with you or subscribed to, each in Google's order. */
export function groupCalendars(calendars) {
    const mine = calendars.filter(
        (c) => c.accessRole === "owner" || c.accessRole === undefined,
    );
    const other = calendars.filter((c) => !mine.includes(c));
    return { mine, other };
}

/**
 * Every Google account's calendar list in one (spec section 3, "Several accounts per connection"):
 * `lists` is [{acct, calendars}] with the main account ("main") first, then the extra accounts in
 * their order. A calendar that several accounts list is used with the first one. Each calendar
 * gets its `acct`.
 */
export function mergeAccountCalendars(lists) {
    const seen = new Map();
    const out = [];
    for (const { acct, calendars } of lists) {
        for (const c of calendars || []) {
            const first = seen.get(c.id);
            if (!first) {
                const entry = { ...c, acct };
                seen.set(c.id, entry);
                out.push(entry);
            } else if (colorRank(c) < colorRank(first.colorFrom || first)) {
                // A calendar in several accounts: Google keeps its colour per account; the owner's is the one people change.
                first.color = c.color;
                first.colorFrom = {
                    primary: c.primary,
                    accessRole: c.accessRole,
                };
            }
        }
    }
    return out.map(({ colorFrom: _from, ...c }) => c);
}

/** Which listing of a calendar gives its colour: its own account's (primary), then an owner's, then the first. */
const colorRank = (c) => (c.primary ? 0 : c.accessRole === "owner" ? 1 : 2);

/** The Google account a calendar is read and written with: its `acct`, or the main account. */
export function calendarAcct(calendars, calId) {
    const cal = calendars.find((c) => c.id === calId);
    return (cal && cal.acct) || "main";
}

/**
 * Calendars per Google account, in the order of `accounts` (the platform's Google account list,
 * main first): [{acct, name, main, calendars}], only accounts with calendars. A calendar without
 * an account, or of an account that is no longer listed, goes with the main account.
 */
export function calendarsByAccount(calendars, accounts = []) {
    const order = accounts.length
        ? accounts
        : [{ acct: "main", name: "", main: true }];
    const known = new Set(order.map((a) => a.acct));
    const owner = (c) => (c.acct && known.has(c.acct) ? c.acct : "main");
    return order
        .map((a) => ({
            acct: a.acct,
            name: a.name || "",
            main: !!a.main,
            calendars: calendars.filter((c) => owner(c) === a.acct),
        }))
        .filter((g) => g.calendars.length);
}

/** Only free/busy is shared: events come without title or details. */
export const busyOnly = (cal) => !!cal && cal.accessRole === "freeBusyReader";

/** Events of a busy-only calendar get `title` (the translated "Bezet") when Google sends none. */
export function withBusyTitles(events, calendars, title) {
    const busy = new Set(calendars.filter(busyOnly).map((c) => c.id));
    if (!busy.size) return events;
    return events.map((e) =>
        busy.has(e.calId) && !e.title ? { ...e, title, busyOnly: true } : e,
    );
}

/** True when two calendars are read and written with the same Google account (Google can move an event between them). */
export const sameGoogleAccount = (calendars, calA, calB) =>
    calendarAcct(calendars, calA) === calendarAcct(calendars, calB);

/**
 * How an event gets from calendar `from` to calendar `to`: 'move' (Google moves it, the event keeps
 * its id and everything in it) or 'copy' (another Google account: Google can't move it, so it is
 * made again there and removed here). A failed move is an error, never a reason to copy.
 */
export const transferMode = (calendars, from, to) =>
    sameGoogleAccount(calendars, from, to) ? "move" : "copy";

/**
 * The body that makes `ev` again in another calendar with every field Planner can write: title,
 * times, description, place, guests, reminders, colour, visibility, free/busy and the meeting link.
 */
export function eventCopyBody(ev) {
    return {
        summary: ev.title || "",
        ...toGoogleTimes(ev.start, ev.end, !!ev.allDay),
        ...(ev.description ? { description: ev.description } : {}),
        ...(ev.location ? { location: ev.location } : {}),
        ...(ev.rawAttendees && ev.rawAttendees.length
            ? { attendees: ev.rawAttendees }
            : {}),
        ...(ev.reminders ? { reminders: ev.reminders } : {}),
        ...(ev.colorId ? { colorId: ev.colorId } : {}),
        ...(ev.visibility && ev.visibility !== "default"
            ? { visibility: ev.visibility }
            : {}),
        ...(ev.transparency ? { transparency: ev.transparency } : {}),
        ...(ev.conferenceData ? { conferenceData: ev.conferenceData } : {}),
    };
}

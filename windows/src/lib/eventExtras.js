// More of Google Calendar's own event options (Wim, 2026-12-22): a Google Meet link, who sees the
// event, what guests may do, its own time zone and Google Drive attachments. Android:
// data/model/EventExtras.kt.

import { atClock, clockOf, mapDates, validZone, wallTime } from './zones.js';

/** Who sees an event: as the calendar shares it, everyone who sees the calendar, or only its guests. */
export const VISIBILITIES = ['default', 'public', 'private'];
/** An event's visibility as the form shows it; Google's old "confidential" is private. */
export const visibilityOf = (ev) => (ev.visibility === 'confidential' ? 'private' : VISIBILITIES.includes(ev.visibility) ? ev.visibility : 'default');

/** Whether Google makes Meet links in this calendar (unknown: it says so itself when it doesn't). */
export const canMeet = (cal) => !cal || cal.meet !== false;

/** The conference to write for a new Google Meet link. Google makes the link; each request has its own id. */
export const newMeet = (requestId = globalThis.crypto.randomUUID()) => ({ createRequest: { requestId, conferenceSolutionKey: { type: 'hangoutsMeet' } } });

/** The name of an event's video call: "Google Meet", or of the service it was made with. */
export const callName = (ev) => ev?.conferenceData?.conferenceSolution?.name || 'Google Meet';

/** What guests may do, with Google's own defaults. */
export const GUEST_RIGHTS = { modify: 'guestsCanModify', invite: 'guestsCanInviteOthers', see: 'guestsCanSeeOtherGuests' };
export const DEFAULT_RIGHTS = { modify: false, invite: true, see: true };
export const rightsOf = (item) => ({ modify: item?.guestsCanModify === true, invite: item?.guestsCanInviteOthers !== false, see: item?.guestsCanSeeOtherGuests !== false });
export const sameRights = (a, b) => Object.keys(GUEST_RIGHTS).every((k) => a[k] === b[k]);
export const rightsBody = (rights) => Object.fromEntries(Object.entries(GUEST_RIGHTS).map(([k, field]) => [field, rights[k]]));
/** `rights` with one switched; guests who may change the event may also invite others and see the list, as in Google. */
export function setRight(rights, key, on) {
  const next = { ...rights, [key]: on };
  if (key === 'modify' && on) return { modify: true, invite: true, see: true };
  if (key !== 'modify' && !on) next.modify = false;
  return next;
}

/** Google's limit. */
export const MAX_ATTACHMENTS = 25;
const DRIVE_KINDS = { document: 'document', spreadsheets: 'spreadsheet', presentation: 'presentation', forms: 'form', drawings: 'drawing' };

/**
 * A pasted link to a Google Drive file as {url, kind}, or null. Google attaches only Drive files
 * by their link; the name isn't in it (reading it would need access to Drive).
 */
export function driveLink(text) {
  let url;
  try {
    url = new URL(String(text || '').trim());
  } catch {
    return null;
  }
  if (url.protocol !== 'https:' || !['drive.google.com', 'docs.google.com'].includes(url.hostname)) return null;
  if (!/\/d\/(?:e\/)?[\w-]{10,}/.test(url.pathname) && !/^[\w-]{10,}$/.test(url.searchParams.get('id') || '')) return null;
  const app = url.pathname.split('/').find((p) => DRIVE_KINDS[p]);
  return { url: url.href, kind: app && url.hostname === 'docs.google.com' ? DRIVE_KINDS[app] : 'file' };
}

/** `list` with the files chosen in Google's picker (`fallback`: the name of a file Google gave none for): each once, as many as an event takes. */
export function addPicked(list, files, fallback) {
  const known = new Set(list.map((a) => a.fileUrl));
  const added = files.filter((f) => f.fileUrl && !known.has(f.fileUrl)).map((f) => ({ fileUrl: f.fileUrl, title: f.title || fallback, ...(f.mimeType ? { mimeType: f.mimeType } : {}) }));
  return [...list, ...added].slice(0, MAX_ATTACHMENTS);
}

export const sameAttachments = (a, b) => a.length === b.length && a.every((x, i) => x.fileUrl === b[i].fileUrl && (x.title || '') === (b[i].title || ''));

/**
 * The files `wanted` (made from `known`) on the event's files as they are `now`: what was added or
 * taken out elsewhere since stays so. Android: EventExtras.rebase.
 */
export function rebaseAttachments(known, wanted, now) {
  const has = (list, x) => (list || []).some((a) => a.fileUrl === x.fileUrl);
  return [...(now || []).filter((a) => has(wanted, a) || !has(known, a)), ...wanted.filter((a) => !has(known, a) && !has(now, a))].slice(0, MAX_ATTACHMENTS);
}

/** The time zone of this device. */
export const ownZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;
/** The time zone an event is planned in, by a name this device knows. */
export const zoneOf = (ev) => validZone(ev && ev.timeZone) || ownZone();

/** The moment at which a clock in `to` shows what a clock in `from` shows at `d`: 10:00 stays 10:00. */
export const rezone = (d, from, to) => (from === to ? d : atClock(clockOf(d, from), to));

/** {start, end, allDay} as a clock in `zone` shows it, for fields that read a Date on this device's clock. */
export function onZone(value, zone) {
  if (value.allDay || !zone || zone === ownZone()) return value;
  const shown = (d) => {
    const u = new Date(clockOf(d, zone));
    return new Date(u.getUTCFullYear(), u.getUTCMonth(), u.getUTCDate(), u.getUTCHours(), u.getUTCMinutes());
  };
  return { ...value, start: shown(value.start), end: shown(value.end) };
}
/** Back from onZone: what the fields show, as moments. */
export function fromZone(value, zone) {
  if (value.allDay || !zone || zone === ownZone()) return value;
  const at = (d) => wallTime(d.getFullYear(), d.getMonth() + 1, d.getDate(), d.getHours(), d.getMinutes(), 0, zone);
  return { ...value, start: at(value.start), end: at(value.end) };
}
/** `value` in another time zone: the clock times stay, as in Google Calendar. */
export const changeZone = (value, from, to) => (value.allDay ? value : { ...value, start: rezone(value.start, from, to), end: rezone(value.end, from, to) });

/** Whether clocks in two zones show the same at `d`. */
export const sameClock = (d, a, b) => clockOf(d, a) === clockOf(d, b);

/** Whether the times of an event in `zone` read differently on this device's clock. */
export const zoneDiffers = ({ start, end, allDay }, zone) => !!zone && !allDay && !(sameClock(start, zone, ownZone()) && sameClock(end, zone, ownZone()));

/** Whether the form shows the time zone: while the event is changed always, else only when its clock differs from this device's. */
export const showsZone = (value, zone, editing) => !!zone && !value.allDay && (editing || zoneDiffers(value, zone));

/**
 * A series' Google fields worked out in time zone `from` as a series in `to`: the same clock times
 * there, and an UNTIL and the days left out at the same clock time. `recurrence`: the rule it keeps when the body names none.
 */
export function seriesInZone(body, from, to, recurrence = null) {
  if (!body.start || !body.start.dateTime) return body;
  const time = (t) => ({ dateTime: rezone(new Date(t.dateTime), from, to).toISOString(), timeZone: to });
  const lines = body.recurrence || recurrence;
  const until = (line) =>
    line.replace(/UNTIL=(\d{4})(\d\d)(\d\d)T(\d\d)(\d\d)(\d\d)Z/i, (_, y, mo, d, h, mi, s) => {
      const at = rezone(new Date(Date.UTC(y, mo - 1, d, h, mi, s)), from, to);
      return `UNTIL=${at.toISOString().replace(/[-:]|\.\d+/g, '')}`;
    });
  return { ...body, start: time(body.start), end: time(body.end), ...(lines ? { recurrence: lines.map((l) => (/^RRULE:/i.test(l) ? until(l) : mapDates(l, from, (d) => rezone(d, from, to), false))) } : {}) };
}

/** "GMT+1" for `zone` at `date`. */
export function offsetName(zone, date) {
  return new Intl.DateTimeFormat('en-US', { timeZone: zone, timeZoneName: 'shortOffset' }).formatToParts(date).find((p) => p.type === 'timeZoneName')?.value || '';
}
const city = (zone) => zone.split('/').pop().replace(/_/g, ' ');

/** The time zones to choose from: this device's first, then by city; each with its offset at `date`. `also`: the event's own. */
export function zoneOptions(date, also = null) {
  const own = ownZone();
  const all = new Set([...(Intl.supportedValuesOf ? Intl.supportedValuesOf('timeZone') : []), 'UTC', own, ...(also ? [also] : [])]);
  all.delete(own);
  return [own, ...[...all].sort((a, b) => city(a).localeCompare(city(b)))].map((z) => [z, z === 'UTC' ? 'UTC' : `${city(z)} (${offsetName(z, date)})`]);
}

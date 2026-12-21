// Calendar files and links opened with Planner (an .ics file, a webcal link, a Google Calendar or
// Outlook "add to calendar" link, a Google Calendar event link). Plain logic, the same rules as the
// Android app's data/model/CalendarImport.kt. Nothing here touches the network.

/** At most this many events are read from one file; a bigger file is a calendar export, not an invite. */
export const MAX_EVENTS = 200;
/** Files above this size are not read. */
export const MAX_BYTES = 1_000_000;

const HOUR = 3600000;
const DAY = 86400000;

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

function validZone(name) {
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
function wallTime(y, mo, d, h, mi, s, zone) {
  if (!zone) return new Date(y, mo - 1, d, h, mi, s);
  const guess = Date.UTC(y, mo - 1, d, h, mi, s);
  let ms = guess - offsetAt(zone, guess);
  ms = guess - offsetAt(zone, ms);
  return new Date(ms);
}

/**
 * An iCalendar date or date-time: {date, allDay} or null. `zone` is the TZID (or a link's time zone);
 * a value ending in Z is UTC, one without either is this device's time.
 */
function parseStamp(value, zone, forceDate = false) {
  const m = /^(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2})(\d{2})?(Z)?)?$/.exec((value || '').trim());
  if (!m) return null;
  const [y, mo, d] = [Number(m[1]), Number(m[2]), Number(m[3])];
  if (forceDate || m[4] === undefined) return { date: new Date(y, mo - 1, d), allDay: true };
  const [h, mi, s] = [Number(m[4]), Number(m[5]), Number(m[6] || 0)];
  if (m[7]) return { date: new Date(Date.UTC(y, mo - 1, d, h, mi, s)), allDay: false };
  return { date: wallTime(y, mo, d, h, mi, s, validZone(zone)), allDay: false };
}

/** An ISO 8601 duration (P1D, PT1H30M, P1W) in ms, or null. */
function parseDuration(value) {
  const m = /^([+-])?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$/.exec((value || '').trim());
  if (!m) return null;
  const ms = ((Number(m[2] || 0) * 7 + Number(m[3] || 0)) * 24 + Number(m[4] || 0)) * HOUR + Number(m[5] || 0) * 60000 + Number(m[6] || 0) * 1000;
  return m[1] === '-' ? -ms : ms;
}

const unescape = (v) => v.replace(/\\([nN,;\\])/g, (_, c) => (c === 'n' || c === 'N' ? '\n' : c));

/** One content line: {name, params, value, raw}. The value starts after the first colon outside quotes. */
function splitLine(line) {
  let quoted = false;
  for (let i = 0; i < line.length; i += 1) {
    const c = line[i];
    if (c === '"') quoted = !quoted;
    else if (c === ':' && !quoted) {
      const head = line.slice(0, i).split(';');
      const params = {};
      for (const p of head.slice(1)) {
        const eq = p.indexOf('=');
        if (eq > 0) params[p.slice(0, eq).toUpperCase()] = p.slice(eq + 1).replace(/^"|"$/g, '');
      }
      return { name: head[0].toUpperCase(), params, value: line.slice(i + 1), raw: line };
    }
  }
  return null;
}

function endOf(start, allDay) {
  return new Date(allDay ? addDays(start, 1) : start.getTime() + HOUR);
}

function addDays(date, n) {
  const d = new Date(date);
  d.setDate(d.getDate() + n);
  return d;
}

/**
 * An EXDATE or RDATE line with a time zone name Google knows (it refuses Outlook's Windows names);
 * a name nobody knows is this device's zone, as for the start.
 */
function zonedLine(p) {
  const tz = p.params.TZID;
  if (!tz) return p.raw;
  const zone = validZone(tz) || Intl.DateTimeFormat().resolvedOptions().timeZone;
  const params = Object.entries(p.params).filter(([k]) => k !== 'TZID').map(([k, v]) => `;${k}=${v}`);
  return `${p.name}${params.join('')};TZID=${zone}:${p.value}`;
}

/**
 * The zone a repeating event repeats in: 9:00 in New York stays 9:00 there, also in the weeks when
 * the clock changed on one side only. None for a whole day or a time without a zone.
 */
function repeatZone(recurrence, value, tz, allDay) {
  if (!recurrence.length || allDay) return {};
  const zone = /Z$/i.test((value || '').trim()) ? 'UTC' : validZone(tz);
  return zone ? { timeZone: zone } : {};
}

/**
 * The events in an iCalendar text: [{title, start, end, allDay, location, description, recurrence,
 * timeZone}] (timeZone: only for a repeating event with a zone of its own), start and end as Dates; an all-day end is the day after the last (as Google has it). A cancellation
 * (METHOD:CANCEL, STATUS:CANCELLED) and a changed occurrence of a series in the same file are left out.
 */
export function parseIcs(text) {
  if (typeof text !== 'string' || text.length > MAX_BYTES) return [];
  const lines = text.replace(/\r?\n[ \t]/g, '').split(/\r?\n/);
  const out = [];
  const stack = [];
  let method = '';
  let ev = null;
  for (const line of lines) {
    const p = splitLine(line);
    if (!p) continue;
    if (p.name === 'BEGIN') {
      stack.push(p.value.toUpperCase());
      if (p.value.toUpperCase() === 'VEVENT') ev = { props: {}, recurrence: [] };
      continue;
    }
    if (p.name === 'END') {
      const done = stack.pop();
      if (done === 'VEVENT' && ev) {
        out.push(ev);
        ev = null;
      }
      continue;
    }
    const inside = stack[stack.length - 1];
    if (inside === 'VCALENDAR' && p.name === 'METHOD') method = p.value.trim().toUpperCase();
    if (inside !== 'VEVENT' || !ev) continue;
    if (p.name === 'RRULE' || p.name === 'EXDATE' || p.name === 'RDATE') ev.recurrence.push(zonedLine(p));
    else if (!(p.name in ev.props)) ev.props[p.name] = p;
  }
  if (method === 'CANCEL') return [];
  const masters = new Set(out.filter((e) => !e.props['RECURRENCE-ID']).map((e) => e.props.UID && e.props.UID.value));
  const events = [];
  for (const e of out) {
    const { props } = e;
    if (props.STATUS && props.STATUS.value.trim().toUpperCase() === 'CANCELLED') continue;
    if (props['RECURRENCE-ID'] && props.UID && masters.has(props.UID.value)) continue;
    const ds = props.DTSTART;
    if (!ds) continue;
    const start = parseStamp(ds.value, ds.params.TZID, (ds.params.VALUE || '').toUpperCase() === 'DATE');
    if (!start) continue;
    let end = null;
    if (props.DTEND) {
      const de = props.DTEND;
      const parsed = parseStamp(de.value, de.params.TZID, start.allDay);
      if (parsed) end = parsed.date;
    } else if (props.DURATION) {
      const ms = parseDuration(props.DURATION.value);
      if (ms !== null) end = start.allDay ? addDays(start.date, Math.max(1, Math.round(ms / DAY))) : new Date(start.date.getTime() + ms);
    }
    if (!end || end <= start.date) end = endOf(start.date, start.allDay);
    events.push({
      title: props.SUMMARY ? unescape(props.SUMMARY.value).trim() : '',
      start: start.date,
      end,
      allDay: start.allDay,
      location: props.LOCATION ? unescape(props.LOCATION.value).trim() : '',
      description: props.DESCRIPTION ? unescape(props.DESCRIPTION.value).trim() : '',
      recurrence: e.recurrence,
      ...repeatZone(e.recurrence, ds.value, ds.params.TZID, start.allDay),
    });
    if (events.length >= MAX_EVENTS) break;
  }
  return events;
}

/** Google's short calendar suffixes in an event link. */
function calendarOfEid(cal) {
  if (!cal) return null;
  if (cal.endsWith('@m')) return `${cal.slice(0, -2)}@gmail.com`;
  if (cal.endsWith('@g')) return `${cal.slice(0, -2)}@group.calendar.google.com`;
  return cal;
}

/** A Google Calendar event id ("eid"): {eventId, calendarId} or null. */
export function decodeEid(eid) {
  if (!eid || !/^[A-Za-z0-9_-]+=*$/.test(eid)) return null;
  let text;
  try {
    const b64 = eid.replace(/-/g, '+').replace(/_/g, '/');
    text = atob(b64.replace(/=+$/, '') + '='.repeat((4 - (b64.replace(/=+$/, '').length % 4)) % 4));
  } catch {
    return null;
  }
  const [eventId, cal] = text.split(' ');
  if (!eventId || !/^[A-Za-z0-9_]+$/.test(eventId)) return null;
  return { eventId, calendarId: calendarOfEid(cal) };
}

/** Google's "dates" (A/B, either 20261205T100000Z, 20261205T100000 or 20261205) in `zone`. */
function templateTimes(dates, zone, now) {
  const [a, b] = (dates || '').split('/');
  const start = parseStamp(a, zone);
  if (!start) {
    const s = new Date(now);
    s.setMinutes(0, 0, 0);
    s.setHours(s.getHours() + 1);
    return { start: s, end: new Date(s.getTime() + HOUR), allDay: false };
  }
  const endParsed = parseStamp(b, zone, start.allDay);
  const end = endParsed && endParsed.date > start.date ? endParsed.date : endOf(start.date, start.allDay);
  return { start: start.date, end, allDay: start.allDay };
}

/** Outlook's startdt/enddt: ISO 8601, with or without an offset. */
function outlookTime(value) {
  if (!value) return null;
  const v = value.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(v)) {
    const [y, m, d] = v.split('-').map(Number);
    return new Date(y, m - 1, d);
  }
  const d = new Date(v);
  return Number.isNaN(d.getTime()) ? null : d;
}

const GOOGLE_HOSTS = new Set(['calendar.google.com', 'www.google.com', 'google.com']);
const OUTLOOK_HOSTS = new Set(['outlook.live.com', 'outlook.office.com', 'outlook.office365.com']);

/**
 * What a link means: {kind: 'events', events}, {kind: 'existing', eventId, calendarId} (a Google
 * Calendar event, opened in Planner) or {kind: 'subscribe', url} (a webcal feed: Google Calendar's
 * own page to subscribe), or null when it is no calendar link.
 */
export function parseLink(raw, now = Date.now()) {
  const text = (raw || '').trim();
  if (/^webcals?:\/\//i.test(text)) {
    const url = text.replace(/^webcals?:\/\//i, 'https://');
    return { kind: 'subscribe', url: `https://calendar.google.com/calendar/r?cid=${encodeURIComponent(url)}` };
  }
  let url;
  try {
    url = new URL(text);
  } catch {
    return null;
  }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') return null;
  const host = url.hostname.toLowerCase();
  const q = url.searchParams;
  if (GOOGLE_HOSTS.has(host) && url.pathname.startsWith('/calendar')) {
    if ((q.get('action') || '').toUpperCase() === 'TEMPLATE' || /\/eventedit\/?$/.test(url.pathname)) {
      if (q.get('eid')) return existing(q.get('eid'));
      const when = templateTimes(q.get('dates'), q.get('ctz'), now);
      const recur = q.getAll('recur').filter((r) => /^(RRULE|EXDATE|RDATE)[:;]/i.test(r));
      return { kind: 'events', events: [{ title: (q.get('text') || '').trim(), ...when, location: (q.get('location') || '').trim(), description: (q.get('details') || '').trim(), recurrence: recur, ...repeatZone(recur, (q.get('dates') || '').split('/')[0], q.get('ctz'), when.allDay) }] };
    }
    const eid = q.get('eid') || (/\/(?:event|eventedit)\/([A-Za-z0-9_-]+=*)\/?$/.exec(url.pathname) || [])[1];
    if (eid) return existing(eid);
    return null;
  }
  if (OUTLOOK_HOSTS.has(host) && /\/calendar\/.*(deeplink|action)\/compose/i.test(url.pathname)) {
    const allDay = (q.get('allday') || '').toLowerCase() === 'true';
    let start = outlookTime(q.get('startdt'));
    let end = outlookTime(q.get('enddt'));
    if (!start) return templateLink(q.get('subject'), null, q, now);
    if (allDay) {
      start = new Date(start.getFullYear(), start.getMonth(), start.getDate());
      end = end ? new Date(end.getFullYear(), end.getMonth(), end.getDate()) : null;
      if (!end || end <= start) end = addDays(start, 1);
    } else if (!end || end <= start) end = endOf(start, false);
    return { kind: 'events', events: [{ title: (q.get('subject') || '').trim(), start, end, allDay, location: (q.get('location') || '').trim(), description: (q.get('body') || '').trim(), recurrence: [] }] };
  }
  return null;
}

function templateLink(title, dates, q, now) {
  return { kind: 'events', events: [{ title: (title || '').trim(), ...templateTimes(dates, null, now), location: (q.get('location') || '').trim(), description: (q.get('body') || '').trim(), recurrence: [] }] };
}

function existing(eid) {
  const ids = decodeEid(eid);
  return ids ? { kind: 'existing', ...ids } : null;
}

/** The first calendar link in a text (shared, pasted or dropped), or null. */
export function findLink(text) {
  for (const m of (text || '').matchAll(/(?:webcals?|https?):\/\/[^\s<>"']+/gi)) {
    if (parseLink(m[0])) return m[0];
  }
  return null;
}

/** Whether a file name is an iCalendar file. */
export const isIcsName = (name) => /\.(ics|ical|ifb|icalendar|vcs)$/i.test(name || '');

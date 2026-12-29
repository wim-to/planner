import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MAX_EVENTS, decodeEid, findLink, isIcsName, parseIcs, parseLink } from './calendarImport.js';

const ics = (...lines) => ['BEGIN:VCALENDAR', 'VERSION:2.0', ...lines, 'END:VCALENDAR'].join('\r\n');
const eid = (text) => btoa(text).replace(/=+$/, '');

test('one event with a time zone, location and an escaped description', () => {
  const [ev, ...rest] = parseIcs(
    ics(
      'BEGIN:VEVENT',
      'UID:1@x',
      'SUMMARY:Overleg\\, team',
      'DTSTART;TZID=Europe/Brussels:20261208T100000',
      'DTEND;TZID=Europe/Brussels:20261208T113000',
      'LOCATION:Zaal 2',
      'DESCRIPTION:Eerste regel\\nTweede',
      ' regel',
      'BEGIN:VALARM',
      'DESCRIPTION:Alarm',
      'END:VALARM',
      'END:VEVENT',
    ),
  );
  assert.equal(rest.length, 0);
  assert.equal(ev.title, 'Overleg, team');
  assert.equal(ev.start.toISOString(), '2026-12-08T09:00:00.000Z');
  assert.equal(ev.end.toISOString(), '2026-12-08T10:30:00.000Z');
  assert.equal(ev.allDay, false);
  assert.equal(ev.location, 'Zaal 2');
  assert.equal(ev.description, 'Eerste regel\nTweederegel');
});

test('UTC times, summer time and Outlook time zone names', () => {
  const [a, b, c] = parseIcs(
    ics(
      'BEGIN:VEVENT',
      'DTSTART:20261208T100000Z',
      'DURATION:PT45M',
      'END:VEVENT',
      'BEGIN:VEVENT',
      'DTSTART;TZID="Europe/Brussels":20260701T100000',
      'END:VEVENT',
      'BEGIN:VEVENT',
      'DTSTART;TZID=Romance Standard Time:20261208T100000',
      'DTEND;TZID=Romance Standard Time:20261208T110000',
      'END:VEVENT',
    ),
  );
  assert.equal(a.start.toISOString(), '2026-12-08T10:00:00.000Z');
  assert.equal(a.end.toISOString(), '2026-12-08T10:45:00.000Z');
  assert.equal(b.start.toISOString(), '2026-07-01T08:00:00.000Z');
  // No end: one hour.
  assert.equal(b.end - b.start, 3600000);
  assert.equal(c.start.toISOString(), '2026-12-08T09:00:00.000Z');
});

test('all-day events end on the day after, as in Google', () => {
  const [one, two, noEnd] = parseIcs(
    ics(
      'BEGIN:VEVENT',
      'SUMMARY:Vrij',
      'DTSTART;VALUE=DATE:20261224',
      'DTEND;VALUE=DATE:20261225',
      'END:VEVENT',
      'BEGIN:VEVENT',
      'DTSTART;VALUE=DATE:20261224',
      'DTEND;VALUE=DATE:20261227',
      'END:VEVENT',
      'BEGIN:VEVENT',
      'DTSTART;VALUE=DATE:20261231',
      'END:VEVENT',
    ),
  );
  assert.equal(one.allDay, true);
  assert.deepEqual(one.start, new Date(2026, 11, 24));
  assert.deepEqual(one.end, new Date(2026, 11, 25));
  assert.deepEqual(two.end, new Date(2026, 11, 27));
  assert.deepEqual(noEnd.end, new Date(2027, 0, 1));
});

test('floating times are this device’s time', () => {
  const [ev] = parseIcs(ics('BEGIN:VEVENT', 'DTSTART:20261208T100000', 'DTEND:20261208T120000', 'END:VEVENT'));
  assert.deepEqual(ev.start, new Date(2026, 11, 8, 10));
  assert.deepEqual(ev.end, new Date(2026, 11, 8, 12));
});

test('a repeating event keeps its rules; its changed occurrences are left out', () => {
  const list = parseIcs(
    ics(
      'BEGIN:VEVENT',
      'UID:s@x',
      'SUMMARY:Wekelijks',
      'DTSTART:20261208T100000Z',
      'RRULE:FREQ=WEEKLY;COUNT=5',
      'EXDATE:20261215T100000Z',
      'END:VEVENT',
      'BEGIN:VEVENT',
      'UID:s@x',
      'RECURRENCE-ID:20261222T100000Z',
      'DTSTART:20261222T110000Z',
      'END:VEVENT',
    ),
  );
  assert.equal(list.length, 1);
  assert.deepEqual(list[0].recurrence, ['RRULE:FREQ=WEEKLY;COUNT=5', 'EXDATE:20261215T100000Z']);
});

test('a repeating event keeps the time zone it repeats in, with a name Google knows', () => {
  const event = (tz) => ics('BEGIN:VEVENT', `DTSTART;TZID=${tz}:20261208T090000`, 'RRULE:FREQ=WEEKLY', `EXDATE;TZID=${tz}:20261215T090000`, 'END:VEVENT');
  const [ny] = parseIcs(event('Eastern Standard Time'));
  assert.equal(ny.timeZone, 'America/New_York');
  assert.deepEqual(ny.recurrence, ['RRULE:FREQ=WEEKLY', 'EXDATE;TZID=America/New_York:20261215T090000']);
  // A name nobody knows is this device's zone, for the start as for the skipped day.
  const [own] = parseIcs(event('Mijn zone'));
  assert.equal(own.timeZone, undefined);
  assert.deepEqual(own.recurrence, ['RRULE:FREQ=WEEKLY', `EXDATE;TZID=${Intl.DateTimeFormat().resolvedOptions().timeZone}:20261215T090000`]);
  const [once] = parseIcs(ics('BEGIN:VEVENT', 'DTSTART;TZID=America/New_York:20261208T090000', 'END:VEVENT'));
  assert.equal(once.timeZone, undefined);
  const link = parseLink('https://calendar.google.com/calendar/render?action=TEMPLATE&text=Call&dates=20261208T090000/20261208T100000&ctz=America/New_York&recur=RRULE:FREQ%3DDAILY');
  assert.equal(link.events[0].timeZone, 'America/New_York');
  // A link that names its zone repeats there, also with its times written in UTC.
  const utc = 'https://calendar.google.com/calendar/render?action=TEMPLATE&text=Call&dates=20261208T140000Z/20261208T150000Z&recur=RRULE:FREQ%3DDAILY';
  assert.equal(parseLink(`${utc}&ctz=America/New_York`).events[0].timeZone, 'America/New_York');
  assert.equal(parseLink(`${utc}&ctz=Nowhere/Land`).events[0].timeZone, 'UTC');
  assert.equal(parseLink(utc).events[0].timeZone, 'UTC');
});

test('cancellations and broken events give nothing', () => {
  assert.deepEqual(parseIcs(ics('METHOD:CANCEL', 'BEGIN:VEVENT', 'DTSTART:20261208T100000Z', 'END:VEVENT')), []);
  assert.deepEqual(parseIcs(ics('BEGIN:VEVENT', 'STATUS:CANCELLED', 'DTSTART:20261208T100000Z', 'END:VEVENT')), []);
  assert.deepEqual(parseIcs(ics('BEGIN:VEVENT', 'DTSTART:morgen', 'END:VEVENT')), []);
  assert.deepEqual(parseIcs(ics('BEGIN:VTODO', 'DTSTART:20261208T100000Z', 'END:VTODO')), []);
  assert.deepEqual(parseIcs('geen agenda'), []);
  assert.deepEqual(parseIcs(null), []);
});

test('a Google Calendar "add to calendar" link', () => {
  const r = parseLink('https://calendar.google.com/calendar/render?action=TEMPLATE&text=Lunch&dates=20261208T120000Z/20261208T130000Z&details=Bij+Jan&location=Gent');
  assert.equal(r.kind, 'events');
  const [ev] = r.events;
  assert.equal(ev.title, 'Lunch');
  assert.equal(ev.start.toISOString(), '2026-12-08T12:00:00.000Z');
  assert.equal(ev.end.toISOString(), '2026-12-08T13:00:00.000Z');
  assert.equal(ev.description, 'Bij Jan');
  assert.equal(ev.location, 'Gent');
});

test('template links: all day, a time zone, a repeat rule, no dates', () => {
  const day = parseLink('https://www.google.com/calendar/render?action=TEMPLATE&text=Feest&dates=20261231/20270101').events[0];
  assert.equal(day.allDay, true);
  assert.deepEqual(day.start, new Date(2026, 11, 31));
  const zoned = parseLink('https://calendar.google.com/calendar/u/0/r/eventedit?text=X&dates=20261208T100000/20261208T110000&ctz=America/New_York').events[0];
  assert.equal(zoned.start.toISOString(), '2026-12-08T15:00:00.000Z');
  const rec = parseLink('https://calendar.google.com/calendar/render?action=TEMPLATE&text=Y&dates=20261208T100000Z/20261208T110000Z&recur=RRULE:FREQ%3DDAILY').events[0];
  assert.deepEqual(rec.recurrence, ['RRULE:FREQ=DAILY']);
  const now = new Date(2026, 11, 8, 9, 20).getTime();
  const none = parseLink('https://calendar.google.com/calendar/render?action=TEMPLATE&text=Z', now).events[0];
  assert.deepEqual(none.start, new Date(2026, 11, 8, 10));
  assert.deepEqual(none.end, new Date(2026, 11, 8, 11));
});

test('a Google Calendar event link opens that event', () => {
  assert.deepEqual(parseLink(`https://calendar.google.com/calendar/event?eid=${eid('abc123def jan@m')}`), { kind: 'existing', eventId: 'abc123def', calendarId: 'jan@gmail.com' });
  assert.deepEqual(parseLink(`https://calendar.google.com/calendar/u/0/r/eventedit/${eid('abc_20261208T100000Z team@g')}`), { kind: 'existing', eventId: 'abc_20261208T100000Z', calendarId: 'team@group.calendar.google.com' });
  assert.deepEqual(decodeEid(eid('xyz wim@example.be')), { eventId: 'xyz', calendarId: 'wim@example.be' });
  assert.equal(decodeEid('%%%'), null);
});

test('an Outlook compose link', () => {
  const ev = parseLink('https://outlook.live.com/calendar/0/deeplink/compose?subject=Demo&startdt=2026-12-08T10:00:00Z&enddt=2026-12-08T11:00:00Z&body=Hallo&location=Online').events[0];
  assert.equal(ev.title, 'Demo');
  assert.equal(ev.start.toISOString(), '2026-12-08T10:00:00.000Z');
  assert.equal(ev.description, 'Hallo');
  const day = parseLink('https://outlook.office.com/calendar/action/compose?subject=Dag&startdt=2026-12-08&enddt=2026-12-09&allday=true').events[0];
  assert.equal(day.allDay, true);
  assert.deepEqual(day.end, new Date(2026, 11, 9));
});

test('a webcal link goes to Google Calendar’s own subscribe page', () => {
  assert.deepEqual(parseLink('webcal://example.com/feed.ics'), { kind: 'subscribe', url: 'https://calendar.google.com/calendar/r?cid=https%3A%2F%2Fexample.com%2Ffeed.ics' });
});

test('other links are no calendar links', () => {
  assert.equal(parseLink('https://example.com/calendar?action=TEMPLATE'), null);
  assert.equal(parseLink('https://calendar.google.com/calendar/r/week'), null);
  assert.equal(parseLink('javascript:alert(1)'), null);
  assert.equal(parseLink('gewoon tekst'), null);
});

test('the first calendar link in a text', () => {
  assert.equal(findLink('Kijk: https://example.com en https://calendar.google.com/calendar/render?action=TEMPLATE&text=A tot dan'), 'https://calendar.google.com/calendar/render?action=TEMPLATE&text=A');
  assert.equal(findLink('https://example.com'), null);
  assert.equal(findLink(''), null);
  assert.equal(isIcsName('Uitnodiging.ICS'), true);
  assert.equal(isIcsName('foto.png'), false);
});

test('a length no calendar can hold is ignored', () => {
  const ics = ['BEGIN:VCALENDAR', 'BEGIN:VEVENT', 'UID:x', 'SUMMARY:Lang', 'DTSTART:20261222T090000Z', 'DURATION:P99999999999999999999D', 'END:VEVENT', 'END:VCALENDAR'].join('\r\n');
  const events = parseIcs(ics);
  assert.equal(events.length, 1);
  assert.equal(Number.isNaN(events[0].end.getTime()), false);
  assert.ok(events[0].end > events[0].start);
});

test('a zone the file only describes, or names with a path in front, keeps its own clock', () => {
  const described = [
    'BEGIN:VTIMEZONE',
    'TZID:Customized Time Zone',
    'BEGIN:STANDARD', 'DTSTART:16010101T020000', 'TZOFFSETFROM:-0400', 'TZOFFSETTO:-0500', 'RRULE:FREQ=YEARLY;BYDAY=1SU;BYMONTH=11', 'END:STANDARD',
    'BEGIN:DAYLIGHT', 'DTSTART:16010101T020000', 'TZOFFSETFROM:-0500', 'TZOFFSETTO:-0400', 'RRULE:FREQ=YEARLY;BYDAY=2SU;BYMONTH=3', 'END:DAYLIGHT',
    'END:VTIMEZONE',
  ];
  const at = (tz, stamp, zone = []) => parseIcs(ics(...zone, 'BEGIN:VEVENT', `DTSTART;TZID=${tz}:${stamp}`, 'END:VEVENT'))[0].start.toISOString();
  assert.equal(at('Customized Time Zone', '20261208T100000', described), '2026-12-08T15:00:00.000Z');
  assert.equal(at('Customized Time Zone', '20260708T100000', described), '2026-07-08T14:00:00.000Z');
  assert.equal(at('/freeassociation.sourceforge.net/America/New_York', '20261208T100000'), '2026-12-08T15:00:00.000Z');
  assert.equal(at('/mozilla.org/20050126_1/America/Argentina/Buenos_Aires', '20261208T100000'), '2026-12-08T13:00:00.000Z');
  assert.equal(at('Arabian Standard Time', '20261208T100000'), '2026-12-08T06:00:00.000Z');
  assert.equal(at('Singapore Standard Time', '20261208T100000'), '2026-12-08T02:00:00.000Z');
});

test('a length in days counts days on the clock, also over a clock change', () => {
  const end = (...l) => parseIcs(ics('BEGIN:VEVENT', ...l, 'END:VEVENT'))[0].end.toISOString();
  assert.equal(end('DTSTART;TZID=Europe/Brussels:20261024T200000', 'DURATION:P1D'), '2026-10-25T19:00:00.000Z');
  assert.equal(end('DTSTART;TZID=Europe/Brussels:20261024T200000', 'DURATION:P1DT1H'), '2026-10-25T20:00:00.000Z');
  assert.equal(end('DTSTART:20261024T180000Z', 'DURATION:P1D'), '2026-10-25T18:00:00.000Z');
  assert.equal(end('DTSTART;TZID=Europe/Brussels:20261024T200000', 'DURATION:PT24H'), '2026-10-25T18:00:00.000Z');
});

test('a time zone named like a part of JavaScript is just an unknown zone', () => {
  const [ev] = parseIcs(ics('BEGIN:VEVENT', 'UID:c@x', 'SUMMARY:C', 'DTSTART;TZID=constructor:20261223T100000', 'DTEND;TZID=constructor:20261223T110000', 'END:VEVENT'));
  assert.equal(ev.title, 'C');
});

test('a cancellation whose file starts with a byte-order mark is one too (audit 2026-12-23, round 9)', () => {
  const file = (first) => `${first}BEGIN:VCALENDAR\r\nMETHOD:CANCEL\r\nBEGIN:VEVENT\r\nUID:1\r\nSUMMARY:Weg\r\nDTSTART:20261216T090000Z\r\nDTEND:20261216T100000Z\r\nEND:VEVENT\r\nEND:VCALENDAR`;
  assert.deepEqual(parseIcs(file('')), []);
  assert.deepEqual(parseIcs(file('\uFEFF')), []);
});

test('a file with more events than the list holds stops at the limit asked for', () => {
  const many = ics(...Array.from({ length: MAX_EVENTS + 5 }, () => ['BEGIN:VEVENT', 'DTSTART:20261208T100000', 'END:VEVENT']).flat());
  assert.equal(parseIcs(many).length, MAX_EVENTS);
  assert.equal(parseIcs(many, MAX_EVENTS + 1).length, MAX_EVENTS + 1);
});

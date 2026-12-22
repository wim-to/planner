import test from 'node:test';
import assert from 'node:assert/strict';
import { DEFAULT_ROUTINE_MIN, categoryProjects, eventLogs, routineProject, momentEvent, pastCopies, routineCalendars, routinePlace, seriesChanges, seriesEvents, seriesId, seriesRoutines, seriesRule, seriesStartDay, withEventLogs } from './routineEvents.js';
import { calendarMoments, normalizeRoutine, overview, unplannedOnly } from './routines.js';
import { dayBlocks } from './planning.js';

const r = (x) => normalizeRoutine({ id: 'aaaa-bbbb', name: 'Pil', times: '08:00', ...x });
const conf = { cats: { Medicatie: { cal: 'med@x', free: true, color: '#ff0000', minutes: 5 }, '': { cal: 'def@x', free: false, minutes: 20 } } };

test('a routine is planned in its category calendar, else the default; its own length first', () => {
  assert.deepEqual(routinePlace(r({ category: 'Medicatie' }), conf), { cal: 'med@x', free: true, color: '#ff0000', minutes: 5 });
  assert.deepEqual(routinePlace(r({ category: 'Medicatie', minutes: 30 }), conf).minutes, 30);
  // A category without a calendar: the default's calendar and busy/free, its own colour.
  assert.deepEqual(routinePlace(r({ category: 'Planten' }), { cats: { ...conf.cats, Planten: { color: '#00ff00' } } }), { cal: 'def@x', free: false, color: '#00ff00', minutes: 20 });
  assert.deepEqual(routinePlace(r({}), {}), { cal: null, free: false, color: null, minutes: DEFAULT_ROUTINE_MIN });
  assert.deepEqual([...routineCalendars(conf)].sort(), ['def@x', 'med@x']);
});

const ev = (x) => ({ calId: 'med@x', id: 'e1', routineId: 'aaaabbbb', start: new Date(2026, 11, 14, 9, 0), end: new Date(2026, 11, 14, 9, 30), allDay: false, transparency: 'opaque', status: 'confirmed', ...x });

test('events are planned moments; a page done at that moment gets the event', () => {
  assert.deepEqual(eventLogs([ev()]), [{ id: 'ev:med@x|e1', routine: 'aaaabbbb', day: '2026-12-14', time: '09:00', state: 'planned', count: 1, event: { calId: 'med@x', id: 'e1', minutes: 30, transparency: 'opaque', recurring: false, series: null } }]);
  assert.deepEqual(eventLogs([ev({ routineId: null })]), []);
  const done = { id: 'p1', routine: 'aaaabbbb', day: '2026-12-14', time: '09:00', state: 'done', count: 1 };
  const merged = withEventLogs([done], [ev()]);
  assert.equal(merged.length, 1);
  assert.equal(merged[0].event.id, 'e1');
  assert.equal(merged[0].state, 'done');
});

test('the calendar shows event moments as long as their event, ticked off too, and not the event itself', () => {
  const now = new Date(2026, 11, 14, 8, 0);
  const pil = r({ times: '' });
  const logs = withEventLogs([], [ev()]);
  const ms = calendarMoments([pil], logs, now, now);
  assert.deepEqual(ms.map((m) => [m.time, m.state]), [['09:00', 'planned']]);
  const done = withEventLogs([{ id: 'p1', routine: 'aaaabbbb', day: '2026-12-14', time: '09:00', state: 'done', count: 1 }], [ev()]);
  assert.deepEqual(calendarMoments([pil], done, now, now).map((m) => m.state), ['done']);
  const blocks = dayBlocks({ day: now, events: [ev()], tasks: [], meetings: {}, loadedRange: { from: new Date(2026, 0, 1), to: new Date(2027, 0, 1) }, projects: [], routineMoments: (d) => calendarMoments([pil], logs, d, now) });
  assert.deepEqual(blocks.timed.map((b) => [b.type, b.start, b.end]), [['routine', 540, 570]]);
});

test('"Altijd inplannen" in Google: the series are the moments, not the computed ones', () => {
  const now = new Date(2026, 11, 14, 7, 0);
  const pil = r({ always: true, category: 'Medicatie' });
  const series = seriesRoutines([pil], conf);
  assert.equal(series.has('aaaabbbb'), true);
  // The instance was moved to 09:00: only that one shows.
  const logs = withEventLogs([], [ev({ routineAt: '08:00', recurringEventId: 's1' })]);
  assert.deepEqual(calendarMoments([pil], logs, now, now, series).map((m) => m.time), ['09:00']);
  assert.deepEqual(calendarMoments([pil], [], now, now).map((m) => m.time), ['08:00']);
});

test('series: one repeating event per time, with the rule of the routine', () => {
  assert.equal(seriesRule(r({})), 'RRULE:FREQ=DAILY');
  assert.equal(seriesRule(r({ repeat: 'days', days: [1, 3] })), 'RRULE:FREQ=WEEKLY;BYDAY=MO,WE');
  assert.equal(seriesRule(r({ repeat: 'every', every: 3 })), 'RRULE:FREQ=DAILY;INTERVAL=3');
  assert.equal(seriesRule(r({ repeat: 'count' })), null);
  const today = new Date(2026, 11, 14);
  assert.equal(seriesStartDay(r({ repeat: 'every', every: 3, from: '2026-12-13' }), today), '2026-12-16');
  const list = seriesEvents(r({ always: true, category: 'Medicatie', times: '08:00, 23:58' }), conf, today, 'Europe/Brussels');
  assert.deepEqual(list.map((x) => x.id), ['rtaaaabbbb0800', 'rtaaaabbbb2358']);
  assert.deepEqual(list[0].body.start, { dateTime: '2026-12-14T08:00:00', timeZone: 'Europe/Brussels' });
  assert.deepEqual(list[1].body.end, { dateTime: '2026-12-15T00:03:00', timeZone: 'Europe/Brussels' });
  assert.equal(list[0].body.transparency, 'transparent');
  assert.deepEqual(list[0].body.extendedProperties.private, { plannerRoutine: 'aaaabbbb', plannerRoutineAt: '08:00' });
  assert.equal(seriesId(r({}), '20:00'), 'rtaaaabbbb2000');
  // No series without a calendar, paused, without "Altijd" or times.
  assert.deepEqual(seriesEvents(r({ always: true }), {}, today, 'UTC'), []);
  assert.deepEqual(seriesEvents(r({ always: true, paused: true, category: 'Medicatie' }), conf, today, 'UTC'), []);
});

test('series changes: a new time replaces the old one, pausing or deleting removes them, a calendar change moves them', () => {
  const today = new Date(2026, 11, 14);
  const a = r({ always: true, category: 'Medicatie' });
  const b = { ...a, times: ['09:00'] };
  const ch = seriesChanges(a, b, conf, today, 'UTC');
  assert.deepEqual(ch.write.map((x) => x.id), ['rtaaaabbbb0900']);
  assert.deepEqual(ch.remove, [{ id: 'rtaaaabbbb0800', cal: 'med@x' }]);
  assert.deepEqual(seriesChanges(a, { ...a, paused: true }, conf, today, 'UTC'), { write: [], remove: [{ id: 'rtaaaabbbb0800', cal: 'med@x' }], same: new Set() });
  assert.deepEqual(seriesChanges(a, null, conf, today, 'UTC').remove, [{ id: 'rtaaaabbbb0800', cal: 'med@x' }]);
  const moved = { cats: { ...conf.cats, Medicatie: { ...conf.cats.Medicatie, cal: 'new@x' } } };
  const mv = seriesChanges(a, a, moved, today, 'UTC', conf);
  assert.deepEqual(mv.remove, [{ id: 'rtaaaabbbb0800', cal: 'med@x' }]);
  assert.deepEqual(mv.write.map((x) => x.cal), ['new@x']);
});

test('a single planned moment: its length, busy or free, the whole day', () => {
  const place = routinePlace(r({ category: 'Medicatie' }), conf);
  const b = momentEvent(r({}), place, '2026-12-14', '10:00', null);
  assert.equal((b.end - b.start) / 60000, 5);
  assert.equal(b.transparency, 'transparent');
  assert.equal(momentEvent(r({}), place, '2026-12-14', '10:00', 45, false).transparency, 'opaque');
  const day = momentEvent(r({}), place, '2026-12-14', null, null);
  assert.equal(day.allDay, true);
  assert.deepEqual([day.start.getDate(), day.end.getDate()], [14, 15]);
});

test('Niet ingepland: a routine whose only planned moment is an event in Google Calendar counts as planned', () => {
  const pill = r({});
  const now = new Date(2026, 11, 14, 7, 0);
  const planned = ev({ start: new Date(2026, 11, 14, 8, 0), end: new Date(2026, 11, 14, 8, 5) });
  // The Notion log alone has nothing for today: the routine would still show.
  assert.deepEqual(unplannedOnly([pill], [], 'unplanned', now).map((x) => x.id), [pill.id]);
  // With the store's routineLogs() (withEventLogs), the event makes it planned.
  assert.deepEqual(unplannedOnly([pill], withEventLogs([], [planned]), 'unplanned', now), []);
  // Alle shows it either way, and the overview sees the moment as planned.
  assert.equal(unplannedOnly([pill], withEventLogs([], [planned]), 'all', now).length, 1);
  const [today] = overview([pill], withEventLogs([], [planned]), now).today;
  assert.equal(today.states[0].state, 'planned');
});

import { legacyPlanned } from './routineEvents.js';

test('legacyPlanned: old pages Ingepland become events; one whose moment has an event already only goes', () => {
  const routine = r();
  const page = { id: 'p1', routine: 'aaaabbbb', day: '2026-12-16', time: '08:00', state: 'planned', count: 1 };
  const done = { ...page, id: 'p2', state: 'done' };
  const waiting = { ...page, id: 'tmp-1' };
  const other = { ...page, id: 'p3', routine: 'cccc' };
  const out = legacyPlanned([page, done, waiting, other], [routine], [], (id) => id.startsWith('tmp-'));
  assert.deepEqual(out.map((x) => [x.log.id, x.routine.name, x.covered]), [['p1', 'Pil', false]]);
  const ev = { id: 'e1', calId: 'med@x', start: new Date(2026, 11, 16, 8), end: new Date(2026, 11, 16, 8, 5), allDay: false, routineId: 'aaaabbbb' };
  assert.equal(legacyPlanned([page], [routine], [ev])[0].covered, true);
});

test('a routine of a project is planned in the project time calendar, in the project colour (Wim, 2026-12-15)', () => {
  const conf = { cats: { Medicatie: { cal: 'med@x', free: true, color: '#ff0000', minutes: 5 }, '': { cal: 'def@x', minutes: 20 } } };
  const projects = [
    { id: 'p1', color: '#00aa00', slotCal: 'health@x', slotFree: false, routineCats: ['Medicatie'] },
    { id: 'p2', color: '#0000aa', routineCats: ['Medicatie', 'Planten'] },
  ];
  const r = (x) => ({ id: 'r1', category: '', minutes: null, ...x });
  assert.equal(routineProject(r({ category: 'Medicatie' }), projects).id, 'p1');
  // The category's own colour wins over the project's (Wim, 2026-12-16).
  assert.deepEqual(routinePlace(r({ category: 'Medicatie' }), conf, projects), { cal: 'health@x', free: false, color: '#ff0000', minutes: 5 });
  // A project without a Projecttijd calendar keeps the category's calendar, but gives its colour.
  assert.deepEqual(routinePlace(r({ category: 'Planten' }), conf, projects), { cal: 'def@x', free: false, color: '#0000aa', minutes: 20 });
  assert.equal(routineProject(r({ category: 'Huishouden' }), projects), null);
  // A routine from a project's own databases (routineSources, 2026-12-16) belongs to that project.
  assert.equal(routineProject(r({ category: 'Medicatie', projectId: 'p2' }), projects).id, 'p2');
  assert.equal(routineProject(r({ category: 'Medicatie', projectId: 'gone' }), projects).id, 'p1');
  assert.deepEqual([...routineCalendars(null, [{ id: 'x', slotCal: 'x@c', routineSources: [{ db: 'd', log: 'l' }] }])], ['x@c']);
  assert.deepEqual(Object.fromEntries(Object.entries(categoryProjects(projects)).map(([k, v]) => [k, v.id])), { Medicatie: 'p1', Planten: 'p2' });
});

test('the past of a series: ended after its last block, days of their own, nothing when there is none', () => {
  const at = (d, t = '08:00') => ({ dateTime: `2026-12-${d}T${t}:00Z`, timeZone: 'UTC' });
  const props = { private: { plannerRoutine: 'aaaabbbb', plannerRoutineAt: '08:00' } };
  const series = { id: 'rtaaaabbbb0800', summary: 'Pil', start: at('01'), end: at('01', '08:15'), recurrence: ['RRULE:FREQ=DAILY'], transparency: 'opaque', extendedProperties: props };
  const day = (d, x) => ({ ...series, recurrence: undefined, id: `i${d}`, originalStartTime: at(d), start: at(d), end: at(d, '08:15'), ...x });
  const cut = new Date('2026-12-05T00:00:00Z');
  const out = pastCopies(series, [day('01'), day('02', { description: 'Later' }), day('03'), day('04', { start: at('09'), end: at('09', '08:15') }), day('06', { start: at('04', '20:00'), end: at('04', '20:15') })], cut);
  // The 4th went to a day still to come, the 6th was done early.
  assert.deepEqual(out.map((e) => [e.id, e.start.dateTime, e.description]), [
    ['rtaaaabbbb0800p202612010800', '2026-12-01T08:00:00Z', undefined],
    ['rtaaaabbbb0800p202612010800d202612020800', '2026-12-02T08:00:00Z', 'Later'],
    ['rtaaaabbbb0800p202612010800d202612060800', '2026-12-04T20:00:00Z', undefined],
  ]);
  assert.deepEqual(out[0].recurrence, ['RRULE:FREQ=DAILY;UNTIL=20261203T080000Z', 'EXDATE:20261202T080000Z']);
  assert.deepEqual(out[0].extendedProperties, { private: { plannerRoutine: 'aaaabbbb' } });
  assert.deepEqual(pastCopies(series, [day('06')], cut), []);
  // The routine goes on: the 4th that was moved ahead is still to come and stays; nothing else of later does.
  const ahead = day('04', { start: at('09'), end: at('09', '08:15') });
  assert.deepEqual(pastCopies(series, [ahead, day('06')], cut), []);
  assert.deepEqual(pastCopies(series, [ahead, day('06')], cut, true).map((e) => e.start.dateTime), ['2026-12-09T08:00:00Z']);
});

test('a series starts at its first moment still to come: what has begun today is the past, never twice', () => {
  const now = new Date(2026, 11, 22, 15, 0);
  const at = (days) => seriesEvents(r({ always: true, category: 'Medicatie', times: '08:00, 15:00, 20:00', ...days }), conf, now, 'UTC').map((x) => x.body.start.dateTime.slice(0, 16));
  assert.deepEqual(at({}), ['2026-12-23T08:00', '2026-12-22T15:00', '2026-12-22T20:00']);
  // Tuesdays only: the next one is a week later.
  assert.deepEqual(at({ repeat: 'days', days: [2] }), ['2026-12-29T08:00', '2026-12-22T15:00', '2026-12-22T20:00']);
});

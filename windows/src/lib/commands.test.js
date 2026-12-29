import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createUndo, joinLink, revertAll, rsvpAttendees, search, shortcutFor } from './commands.js';
import { endSeriesBefore, shiftSeriesTimes, untilBefore } from './recurring.js';

test('search: every word, accents ignored, title starts first', () => {
  const tasks = [{ key: 't1', title: 'Offerte café' }, { key: 't2', title: 'Nieuwe offerte' }];
  const events = [{ calId: 'c', id: 'e', title: 'Overleg', location: 'Café Leuven', start: new Date() }];
  assert.deepEqual(search('offerte', { tasks, events }).map((r) => r.key), ['t1', 't2']);
  assert.deepEqual(search('cafe', { tasks, events }).map((r) => r.key), ['t1', 'c:e']);
  assert.deepEqual(search('  ', { tasks, events }), []);
  // A task is found by its project too, as on the phone.
  assert.deepEqual(search('offerte klant', { tasks: [{ key: 'p', title: 'Offerte', projectId: 'k' }, { key: 'q', title: 'Offerte', projectId: 'x' }], projects: [{ id: 'k', name: 'Klant A' }] }).map((r) => r.key), ['p']);
});

const key = (k, extra = {}) => ({ key: k, target: { tagName: 'DIV' }, ...extra });

test('shortcuts like Google Calendar, never while typing', () => {
  assert.equal(shortcutFor(key('w')), 'view:week');
  assert.equal(shortcutFor(key('X')), 'view:3day');
  assert.equal(shortcutFor(key('p')), 'view:schedule');
  assert.equal(shortcutFor(key('p', { ctrlKey: true })), null);
  assert.equal(shortcutFor(key('ArrowLeft')), 'prev');
  assert.equal(shortcutFor(key('?')), 'help');
  assert.equal(shortcutFor(key('k', { ctrlKey: true })), 'search');
  assert.equal(shortcutFor(key('w', { target: { tagName: 'INPUT' } })), null);
  assert.equal(shortcutFor(key('Escape', { target: { tagName: 'INPUT' } })), 'escape');
  assert.equal(shortcutFor(key('w', { ctrlKey: true })), null);
});

test('undo: one entry for six seconds', async () => {
  let t = 0;
  const undo = createUndo({ now: () => t });
  let reverted = 0;
  const e = undo.push('x', () => reverted++);
  t = 5000;
  assert.equal(await undo.undo(e.id), true);
  assert.equal(reverted, 1);
  assert.equal(await undo.undo(e.id), false);
  undo.push('y', () => reverted++);
  t = 12000;
  assert.equal(undo.current(), null);
  assert.equal(await undo.undo(), false);
});

test('RSVP writes only your own response; join link from Meet or a video entry point', () => {
  assert.deepEqual(rsvpAttendees([{ email: 'a', self: true, responseStatus: 'needsAction' }, { email: 'b', responseStatus: 'accepted' }], 'declined'), [{ email: 'a', self: true, responseStatus: 'declined' }, { email: 'b', responseStatus: 'accepted' }]);
  assert.equal(joinLink({ hangoutLink: 'https://meet.google.com/x' }), 'https://meet.google.com/x');
  assert.equal(joinLink({ conferenceData: { entryPoints: [{ entryPointType: 'phone', uri: 'tel:1' }, { entryPointType: 'video', uri: 'https://zoom.us/j/1' }] } }), 'https://zoom.us/j/1');
  assert.equal(joinLink({}), null);
});

test('recurring: this and following ends the series before the instance', () => {
  process.env.TZ = 'Europe/Brussels';
  const start = new Date(2026, 11, 7, 10, 0);
  assert.equal(untilBefore(start, false), '20261207T085959Z');
  assert.equal(untilBefore(new Date(2026, 11, 7), true), '20261206');
  assert.deepEqual(endSeriesBefore(['RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO', 'EXDATE:20261130T090000Z'], start, false), ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261207T085959Z', 'EXDATE:20261130T090000Z']);
  const series = { start: new Date(2026, 10, 2, 10), end: new Date(2026, 10, 2, 11) };
  const moved = shiftSeriesTimes(series, { start: new Date(2026, 11, 7, 10) }, new Date(2026, 11, 7, 14), new Date(2026, 11, 7, 16));
  assert.deepEqual([moved.start.getHours(), moved.end.getHours(), moved.start.getDate()], [14, 16, 2]);
});

test('recurring: moving the whole series a day over a clock change keeps its hour', () => {
  process.env.TZ = 'Europe/Brussels';
  // The clock goes forward on Sunday 29 March 2026: Saturday 10:00 to Sunday 10:00 is 23 hours.
  const series = { start: new Date(2026, 0, 3, 10), end: new Date(2026, 0, 3, 11) };
  const moved = shiftSeriesTimes(series, { start: new Date(2026, 2, 28, 10) }, new Date(2026, 2, 29, 10), new Date(2026, 2, 29, 11));
  assert.deepEqual([moved.start.getDate(), moved.start.getHours(), moved.end.getHours()], [4, 10, 11]);
});

test('search: the nearest of the same title first, upcoming before past', () => {
  const at = (h) => new Date(2026, 11, 10, h);
  const ev = (id, h) => ({ calId: 'c', id, title: 'Klantgesprek', start: at(h), end: at(h + 1) });
  const events = [ev('early', 8), ev('before', 10), ev('now', 11), ev('later', 15), ev('soon', 13)];
  const now = new Date(2026, 11, 10, 11, 30).getTime();
  assert.deepEqual(search('klant', { events }, 30, now).map((r) => r.item.id), ['now', 'soon', 'later', 'before', 'early']);
});

test('search: by date, not by title: today before the next weeks and the past', () => {
  const ev = (id, title, d) => ({ calId: 'c', id, title, start: new Date(2026, 11, d, 10), end: new Date(2026, 11, d, 11) });
  const events = [ev('jan', 'Overleg A', 1), ev('dec10', 'Overleg B', 10), ev('today', 'Overleg Z', 14), ev('dec20', 'Overleg C', 20), ev('dec15', 'Overleg D', 15)];
  const now = new Date(2026, 11, 14, 8).getTime();
  assert.deepEqual(search('overleg', { events }, 30, now).map((r) => r.item.id), ['today', 'dec15', 'dec20', 'dec10', 'jan']);
  // A limit keeps the nearest, not the first by title.
  assert.deepEqual(search('overleg', { events }, 2, now).map((r) => r.item.id), ['today', 'dec15']);
  // A title that starts with the query still comes before one that only holds it.
  assert.deepEqual(search('overleg', { events: [ev('x', 'Kort overleg', 14), ev('y', 'Overleg', 20)] }, 30, now).map((r) => r.item.id), ['y', 'x']);
});

test('undo: a revert that answers false counts as not undone', async () => {
  const undo = createUndo({ now: () => 0 });
  const e = undo.push('x', async () => false);
  assert.equal(await undo.undo(e.id), false);
  // Called off in a question: nothing was undone either.
  const off = undo.push('z', async () => null);
  assert.equal(await undo.undo(off.id), false);
  const ok = undo.push('y', async () => true);
  assert.equal(await undo.undo(ok.id), true);
});

test('a task for today stays among the coming ones until the day ends', () => {
  const now = new Date(2026, 11, 14, 15).getTime();
  const task = (key, over) => ({ key, title: 'Offerte', deadline: null, ps: null, pe: null, ...over });
  const tasks = [
    task('yesterday', { deadline: '2026-12-13' }),
    task('friday', { deadline: '2026-12-18' }),
    task('today', { deadline: '2026-12-14' }),
    task('running', { ps: new Date(2026, 11, 14, 14).toISOString(), pe: new Date(2026, 11, 14, 16).toISOString() }),
  ];
  assert.deepEqual(search('offerte', { tasks }, 30, now).map((r) => r.key), ['today', 'running', 'friday', 'yesterday']);
});

test('a Save in several steps is put back whole, the last step first (audit 2026-12-23, round 1)', async () => {
  const done = [];
  const step = (name, answer) => ({ label: name, revert: async () => (done.push(name), answer) });
  assert.equal(await revertAll([step('title', true), step('planning', undefined)]), true);
  assert.deepEqual(done, ['planning', 'title']);
  // One that fails doesn't stop the others.
  done.length = 0;
  assert.equal(await revertAll([step('title', true), step('planning', false)]), false);
  assert.deepEqual(done, ['planning', 'title']);
});

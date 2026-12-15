import { test } from 'node:test';
import assert from 'node:assert/strict';
import { SHORTCUTS, createUndo, joinLink, rsvpAttendees, search, shortcutFor, shortcutGroups } from './commands.js';
import { endSeriesBefore, shiftSeriesTimes, untilBefore } from './recurring.js';

test('search: every word, accents ignored, title starts first', () => {
  const tasks = [{ key: 't1', title: 'Offerte café' }, { key: 't2', title: 'Nieuwe offerte' }];
  const events = [{ calId: 'c', id: 'e', title: 'Overleg', location: 'Café Leuven', start: new Date() }];
  assert.deepEqual(search('offerte', { tasks, events }).map((r) => r.key), ['t1', 't2']);
  assert.deepEqual(search('cafe', { tasks, events }).map((r) => r.key), ['t1', 'c:e']);
  assert.deepEqual(search('  ', { tasks, events }), []);
});

const key = (k, extra = {}) => ({ key: k, target: { tagName: 'DIV' }, ...extra });

test('shortcuts like Google Calendar, never while typing', () => {
  assert.equal(shortcutFor(key('w')), 'view:week');
  assert.equal(shortcutFor(key('X')), 'view:3day');
  assert.equal(shortcutFor(key('ArrowLeft')), 'prev');
  assert.equal(shortcutFor(key('?')), 'help');
  assert.equal(shortcutFor(key('k', { ctrlKey: true })), 'search');
  assert.equal(shortcutFor(key('w', { target: { tagName: 'INPUT' } })), null);
  assert.equal(shortcutFor(key('Escape', { target: { tagName: 'INPUT' } })), 'escape');
  assert.equal(shortcutFor(key('w', { ctrlKey: true })), null);
  // 1, 2, 3: the places (step4-6.md section 2).
  assert.deepEqual(['1', '2', '3'].map((k) => shortcutFor(key(k))), ['place:today', 'place:plan', 'place:overview']);
});

test('the ? list: one group per place, every shortcut in exactly one', () => {
  const groups = shortcutGroups([['Enter', 'shortcuts.open']]);
  assert.deepEqual(groups.map((g) => g.place), ['all', 'plan', 'overview']);
  const used = groups.flatMap((g) => g.rows.map(([, k]) => k));
  for (const [, a] of SHORTCUTS) assert.equal(used.filter((k) => k === `shortcuts.${a}`).length, 1, a);
  assert.deepEqual(groups[1].rows.at(-1), ['Enter', 'shortcuts.open']);
});

test('search also finds projects and routines, after dated matches of the same kind of match', () => {
  const tasks = [{ key: 't1', title: 'Gezondheid check', ps: '2026-12-20' }];
  const projects = [{ id: 'p1', name: 'Gezondheid' }, { id: 'p2', name: 'Werk' }];
  const routines = [{ id: 'r1', name: 'Pillen', project: 'Gezondheid' }];
  assert.deepEqual(search('gezond', { tasks, projects, routines }, 30, new Date(2026, 11, 15).getTime()).map((r) => `${r.type}:${r.key}`), ['task:t1', 'project:p1', 'routine:r1']);
  assert.deepEqual(search('pil', { projects, routines }).map((r) => r.type), ['routine']);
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
  const ok = undo.push('y', async () => true);
  assert.equal(await undo.undo(ok.id), true);
});

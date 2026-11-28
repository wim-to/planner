import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createUndo, joinLink, rsvpAttendees, search, shortcutFor } from './commands.js';
import { endSeriesBefore, scopeTarget, shiftSeriesTimes, untilBefore } from './recurring.js';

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
  assert.equal(scopeTarget({ id: 'i_1', recurringEventId: 's' }, 'all'), 's');
  assert.equal(scopeTarget({ id: 'i_1', recurringEventId: 's' }, 'this'), 'i_1');
  const series = { start: new Date(2026, 10, 2, 10), end: new Date(2026, 10, 2, 11) };
  const moved = shiftSeriesTimes(series, { start: new Date(2026, 11, 7, 10) }, new Date(2026, 11, 7, 14), new Date(2026, 11, 7, 16));
  assert.deepEqual([moved.start.getHours(), moved.end.getHours(), moved.start.getDate()], [14, 16, 2]);
});

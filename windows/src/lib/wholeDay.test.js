import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayBlocks, scheduleDays } from './planning.js';
import { weekLayout } from './monthCells.js';
import { calendarRank, compareBlocks, coversDay, isLocation, isNote, isWhole } from './wholeDay.js';
import { itemKind, markOf } from './itemKind.js';
import { dotColorsByDay } from './dayDots.js';

const HOL = 'nl.be#holiday@group.v.calendar.google.com';
const at = (d, h = 0) => new Date(2026, 11, d, h);
const base = { title: '', description: '', allDay: false, hasGuests: false };
const whole = (id, calId, from, to, x = {}) => ({ ...base, id, calId, title: id, allDay: true, start: at(from), end: at(to), ...x });
const data = (events, x = {}) => ({ events, tasks: [], meetings: {}, loadedRange: { from: at(1), to: at(31) }, projects: [], calRank: { a: 0, b: 1, c: 2 }, ...x });

test('all-day events go in the order of the calendars, the longest first within one', () => {
  const events = [whole('later', 'b', 22, 23), whole('long', 'c', 21, 25), whole('short', 'a', 22, 23), whole('longer', 'a', 22, 24)];
  assert.deepEqual(dayBlocks({ day: at(22), ...data(events) }).allDay.map((b) => b.event.id), ['longer', 'short', 'later', 'long']);
  // A calendar that isn't in the list goes last.
  assert.deepEqual(dayBlocks({ day: at(22), ...data([whole('x', 'zz', 22, 23), ...events]) }).allDay.at(-1).event.id, 'x');
});

test('two one-day events stay together under the long bars, also those of a later calendar (Wim, 2026-12-30)', () => {
  const events = [whole('trip', 'b', 21, 26), whole('one', 'a', 22, 23), whole('two', 'a', 23, 24)];
  const days = [21, 22, 23, 24].map((d) => dayBlocks({ day: at(d), ...data(events) }).allDay);
  const { bars } = weekLayout(days, Infinity, (b) => b.id, { compare: compareBlocks, whole: isWhole });
  assert.deepEqual(bars.map((b) => [b.item.event.id, b.line]), [['trip', 0], ['one', 1], ['two', 1]]);
});

test('tasks brought to today, tasks of the day and routines go after the events', () => {
  const task = (key, ps) => ({ key, src: 'notion', id: key, title: key, projectId: 'p', ps, pe: null });
  const day = dayBlocks({
    day: at(22),
    today: at(22),
    ...data([whole('ev', 'c', 22, 23)], {
      tasks: [task('today', '2026-12-22'), task('old', '2026-12-20')],
      routineMoments: () => [{ id: 'r1', time: null, routine: {} }],
    }),
  });
  assert.deepEqual(day.allDay.map((b) => b.id), ['ev:c:ev', 'task:old@today', 'task:today', 'r1']);
});

test('out of office for the whole day and a working location stand above the hours', () => {
  const away = { ...base, id: 'w', calId: 'a', eventType: 'outOfOffice', start: at(22), end: at(23, 12) };
  assert.equal(coversDay(away, at(22), at(23)), true);
  assert.equal(coversDay(away, at(23), at(24)), false);
  const place = { ...base, id: 'p', calId: 'a', eventType: 'workingLocation', start: at(22, 9), end: at(22, 12) };
  assert.equal(isLocation(place), true);
  const day = dayBlocks({ day: at(22), ...data([away, place]) });
  assert.deepEqual([day.allDay.map((b) => b.kind), day.timed.length], [['away', 'location'], 0]);
  assert.deepEqual(dotColorsByDay([at(22)], data([place]), () => '#111111'), {});
});

test('Planning shows a day with only a holiday', () => {
  const list = scheduleDays({ days: [at(22), at(24), at(25)], today: at(22), ...data([whole('Kerstmis', HOL, 25, 26)]) });
  assert.deepEqual(list.map((x) => [x.day.getDate(), x.items.length]), [[22, 0], [25, 1]]);
});

test('holiday and birthday calendars hold no appointments', () => {
  assert.equal(isNote(HOL), true);
  assert.equal(isNote('me@example.com'), false);
  assert.equal(isNote(undefined), false);
});

test('the rank follows the order of the calendars in Settings', () => {
  const cals = [{ id: 'sub', accessRole: 'reader' }, { id: 'me', accessRole: 'owner' }];
  assert.deepEqual(calendarRank(cals, {}), { me: 0, sub: 1 });
  assert.deepEqual(calendarRank(cals, { calOrder: ['sub', 'me'] }), { sub: 0, me: 1 });
});

test('only what must be told apart from an appointment gets an icon', () => {
  const mark = (b) => markOf(itemKind(b));
  for (const kind of ['event', 'meeting', 'away', 'focus', 'location']) assert.equal(mark({ type: 'event', kind }), null, kind);
  assert.equal(mark({ type: 'event', kind: 'slot' }), 'always');
  assert.equal(mark({ type: 'routine' }), 'always');
  assert.equal(mark({ type: 'task' }), 'room');
});

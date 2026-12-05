import { test } from 'node:test';
import assert from 'node:assert/strict';
import { allDayMoment, buildSchedule, createNotifier, daysUntil, eventReminderMinutes, normalizeNotify } from './notify.js';

process.env.TZ = 'Europe/Brussels';
const at = (d, h, m = 0) => new Date(2026, 10, d, h, m);
const NOW = at(28, 8).getTime();

test('defaults and cleaning', () => {
  assert.deepEqual(normalizeNotify(undefined), { birthdays: true, birthdayDays: 0, birthdayTime: '09:00', events: true, taskPlanning: true, taskDeadline: true, lead: 15, allDayTime: '09:00', longRunningHours: 8 });
  assert.equal(normalizeNotify({ birthdayDays: 3 }).birthdayDays, 0);
  assert.equal(normalizeNotify({ lead: 7, allDayTime: '25:00', longRunningHours: 3 }).lead, 15);
});

test('event reminders: own popup overrides, else the calendar defaults', () => {
  assert.deepEqual(eventReminderMinutes({ reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 5 }, { method: 'email', minutes: 60 }] } }, [{ method: 'popup', minutes: 30 }]), [5]);
  assert.deepEqual(eventReminderMinutes({ reminders: { useDefault: true } }, [{ method: 'popup', minutes: 30 }]), [30]);
});

test('all-day items notify at the chosen time; one day before means the day before', () => {
  assert.equal(allDayMoment(at(30, 0), '09:00', 15).getTime(), at(30, 9).getTime());
  assert.equal(allDayMoment(at(30, 0), '18:30', 1440).getTime(), at(29, 18, 30).getTime());
});

test('the schedule: visible events, tasks with lead, no done tasks, long-running timers', () => {
  const events = [
    { id: 'a', calId: 'c', title: 'Overleg', start: at(28, 10), reminders: { useDefault: true } },
    { id: 'b', calId: 'hidden', title: 'Weg', start: at(28, 10), reminders: { useDefault: true } },
    { id: 'c', calId: 'c', title: 'Afgewezen', start: at(28, 10), selfDeclined: true },
  ];
  const tasks = [
    { key: 'notion:1', title: 'Offerte', ps: '2026-11-28T11:00:00+01:00', pe: '2026-11-28T12:00:00+01:00' },
    { key: 'notion:2', title: 'Klaar', ps: '2026-11-28T11:00:00+01:00', done: true },
    { key: 'clickup:3', title: 'Factuur', deadline: '2026-11-28' },
  ];
  const entries = [{ id: 'e', running: true, start: at(28, 1), description: 'Lang' }];
  const s = buildSchedule({ events, tasks, entries, calendars: [{ id: 'c', defaultReminders: [{ method: 'popup', minutes: 10 }] }], isVisible: (id) => id !== 'hidden', notify: {}, now: NOW });
  assert.deepEqual(
    s.map((x) => [x.kind, x.title, new Date(x.at).getHours(), new Date(x.at).getMinutes()]),
    [
      ['deadline', 'Factuur', 9, 0],
      ['longRunning', 'Lang', 9, 0],
      ['event', 'Overleg', 9, 50],
      ['planning', 'Offerte', 10, 45],
    ],
  );
  assert.deepEqual(s[3].target, { type: 'task', key: 'notion:1' });
  assert.equal(buildSchedule({ events, tasks, entries: [], calendars: [], notify: { events: false, taskPlanning: false, taskDeadline: false }, now: NOW }).length, 0);
});

test('the notifier keeps one timer per item and drops removed ones', () => {
  const timers = new Map();
  let n = 0;
  const shown = [];
  const notifier = createNotifier({ show: (i) => shown.push(i.id), setTimer: (fn, ms) => (timers.set(++n, { fn, ms }), n), clearTimer: (h) => timers.delete(h), now: () => 0 });
  notifier.update([{ id: 'a', at: 100 }, { id: 'b', at: 200 }]);
  notifier.update([{ id: 'a', at: 100 }]);
  assert.deepEqual(notifier.pending(), ['a']);
  [...timers.values()][0].fn();
  assert.deepEqual(shown, ['a']);
  notifier.update([{ id: 'a', at: 100 }]);
  assert.deepEqual(notifier.pending(), []);
});

test('birthdays: Planner\'s own time unless Google has reminders on the birthday; only when shown and on', () => {
  const bday = (id, calId, reminders = { useDefault: false }) => ({ id, calId, title: 'Verjaardag van Jan', eventType: 'birthday', allDay: true, start: at(29, 0), end: at(30, 0), reminders });
  const events = [
    bday('a', 'p#birthdays'),
    bday('b', 'p#birthdays', { useDefault: false, overrides: [{ method: 'popup', minutes: 900 }] }),
    bday('c', 'q#birthdays'),
  ];
  const isVisible = (id) => id !== 'q#birthdays';
  const run = (notify) => buildSchedule({ events, calendars: [], isVisible, notify, now: NOW, horizonMs: 3 * 86400000 });
  const day = run({ birthdayDays: 1, birthdayTime: '20:00' });
  assert.deepEqual(day.map((x) => [x.target.id, x.kind, x.at]), [
    ['b', 'birthday', at(28, 9).getTime()],
    ['a', 'birthday', at(28, 20).getTime()],
  ]);
  assert.deepEqual(run({ birthdays: false }), []);
  // The events switch is about appointments: birthdays keep their own.
  assert.equal(run({ events: false }).length, 2);
});

test('daysUntil: whole days between the days, whatever the hour', () => {
  assert.equal(daysUntil(at(28, 0), at(28, 23)), 0);
  assert.equal(daysUntil(at(29, 0), at(28, 23)), 1);
  assert.equal(daysUntil(at(5, 0), at(28, 8)), -23);
});

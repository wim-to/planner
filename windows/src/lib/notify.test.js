import { test } from 'node:test';
import assert from 'node:assert/strict';
import { lateRoutines, markRun, GAP_MS, allDayMoment, buildSchedule, firedIds, startFired, firedSince, markFired, shownIds, FIRED_KEEP_MS, LATE_DELAY_MS, combineSchedule, routineNotifyOn, nextBirthdayAlert, createNotifier, daysUntil, rememberTarget, CLICK_TARGETS_KEPT, notificationBody, notificationParts, replacedNotifications, routineMoment, eventReminderMinutes, normalizeNotify, remindsFromCalendar } from './notify.js';

process.env.TZ = 'Europe/Brussels';
const at = (d, h, m = 0) => new Date(2026, 10, d, h, m);
const NOW = at(28, 8).getTime();

test('defaults and cleaning', () => {
  assert.deepEqual(normalizeNotify(undefined), { birthdays: true, birthdayAlerts: [{ days: 0, time: '09:00' }], events: true, taskPlanning: true, taskDeadline: true, lead: 15, allDayTime: '09:00', longRunningHours: 8, routines: true, routineSupply: true, routinesMuted: [] });
  assert.deepEqual(normalizeNotify({ birthdayAlerts: [{ days: 3, time: '09:00' }] }).birthdayAlerts, [{ days: 0, time: '09:00' }]);
  assert.deepEqual(normalizeNotify({ birthdayAlerts: [{ days: 0, time: '09:00' }, { days: 7, time: '18:00' }, { days: 0, time: '09:00' }, { days: 1, time: '25:00' }] }).birthdayAlerts, [{ days: 0, time: '09:00' }, { days: 7, time: '18:00' }]);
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

test('an open task planned before a day is notified again that day at the all-day time (#216)', () => {
  const tasks = [
    { key: 'notion:1', title: 'Offerte', ps: '2026-11-26T11:00:00+01:00', pe: '2026-11-26T12:00:00+01:00' },
    { key: 'notion:2', title: 'Klaar', ps: '2026-11-26', done: true },
    { key: 'notion:3', title: 'Vandaag', ps: '2026-11-28T10:00:00+01:00', pe: '2026-11-28T11:00:00+01:00' },
    // With a deadline it leaves the calendar after its day and has its deadline notice (Wim, 2026-12-12).
    { key: 'notion:4', title: 'Met deadline', ps: '2026-11-26', deadline: '2026-12-20' },
  ];
  const s = buildSchedule({ tasks, notify: { lead: 1440 }, now: NOW, horizonMs: 48 * 3600000 });
  const late = s.filter((x) => x.kind === 'overdue').map((x) => [x.title, new Date(x.at).getDate(), new Date(x.at).getHours(), x.id]);
  assert.deepEqual(late, [
    ['Offerte', 28, 9, 'late:notion:1:2026-11-26T11:00:00+01:00:2026-11-28'],
    ['Offerte', 29, 9, 'late:notion:1:2026-11-26T11:00:00+01:00:2026-11-29'],
    ['Vandaag', 29, 9, 'late:notion:3:2026-11-28T10:00:00+01:00:2026-11-29'],
  ]);
  assert.equal(s.find((x) => x.kind === 'overdue').when, new Date('2026-11-26T11:00:00+01:00').getTime());
  assert.equal(buildSchedule({ tasks, notify: { taskPlanning: false }, now: NOW }).filter((x) => x.kind === 'overdue').length, 0);
  // Past today's time: the next one comes tomorrow.
  assert.deepEqual(buildSchedule({ tasks, notify: {}, now: at(28, 10).getTime() }).filter((x) => x.kind === 'overdue').map((x) => new Date(x.at).getDate()), [29, 29]);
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
  const day = run({ birthdayAlerts: [{ days: 1, time: '20:00' }, { days: 0, time: '08:30' }] });
  assert.deepEqual(day.map((x) => [x.target.id, x.kind, x.at]), [
    ['b', 'birthday', at(28, 9).getTime()],
    ['a', 'birthday', at(28, 20).getTime()],
    ['a', 'birthday', at(29, 8, 30).getTime()],
  ]);
  assert.deepEqual(run({ birthdays: false }), []);
  // The events switch is about appointments: birthdays keep their own.
  assert.equal(run({ events: false }).length, 2);
  assert.notEqual(day[1].id, day[2].id);
});

test('daysUntil: whole days between the days, whatever the hour', () => {
  assert.equal(daysUntil(at(28, 0), at(28, 23)), 0);
  assert.equal(daysUntil(at(29, 0), at(28, 23)), 1);
  assert.equal(daysUntil(at(5, 0), at(28, 8)), -23);
});

test('a new birthday notification takes the first lead not used yet', () => {
  assert.deepEqual(nextBirthdayAlert([{ days: 0, time: '09:00' }]), { days: 1, time: '09:00' });
  assert.deepEqual(nextBirthdayAlert([{ days: 0, time: '09:00' }, { days: 1, time: '20:00' }]), { days: 0, time: '20:00' });
  assert.deepEqual(nextBirthdayAlert([]), { days: 0, time: '09:00' });
});

test('a calendar or project switched off gives no events or tasks, the rest still notifies', () => {
  const settings = {
    cal: { c: { on: true, notify: false }, d: { on: true } },
    projects: [{ id: 'p1', notify: false }, { id: 'p2' }],
  };
  const events = [
    { id: 'a', calId: 'c', title: 'Stil', start: at(28, 10), reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }] } },
    { id: 'b', calId: 'd', title: 'Luid', start: at(28, 10), reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }] } },
  ];
  const tasks = [
    { key: 'n:1', projectId: 'p1', title: 'Stil', deadline: '2026-11-28' },
    { key: 'n:2', projectId: 'p2', title: 'Luid', ps: '2026-11-28T11:00:00+01:00', pe: '2026-11-28T12:00:00+01:00' },
  ];
  const entries = [{ id: 'e', projectId: 'p1', running: true, start: at(28, 1), description: 'Stil' }];
  const s = buildSchedule({
    events, tasks, entries, calendars: [], notify: {}, now: NOW,
    calNotify: (id) => settings.cal[id]?.notify !== false,
    projectNotify: (id) => settings.projects.find((p) => p.id === id)?.notify !== false,
  });
  // A project's switch covers its tasks only, not the long-running timer (Wim, 2026-12-18).
  assert.deepEqual(s.map((x) => [x.kind, x.title]), [['longRunning', 'Stil'], ['event', 'Luid'], ['planning', 'Luid']]);
});

test('the notifier forgets shown items once they leave the schedule, and click targets stay bounded', () => {
  const timers = new Map();
  let n = 0;
  const shown = [];
  const notifier = createNotifier({ show: (i) => shown.push(i.id), setTimer: (fn, ms) => (timers.set(++n, { fn, ms }), n), clearTimer: (h) => timers.delete(h), now: () => 0 });
  notifier.update([{ id: 'a', at: 100 }]);
  [...timers.values()][0].fn();
  // Still in the schedule: not shown twice.
  notifier.update([{ id: 'a', at: 100 }]);
  assert.deepEqual(notifier.pending(), []);
  // Gone from the schedule, then back (a new reminder with the same id): it is shown again.
  notifier.update([]);
  notifier.update([{ id: 'a', at: 300 }]);
  assert.deepEqual(notifier.pending(), ['a']);

  const targets = new Map();
  for (let i = 0; i < CLICK_TARGETS_KEPT + 10; i++) rememberTarget(targets, `n${i}`, { kind: 'event', id: i });
  assert.equal(targets.size, CLICK_TARGETS_KEPT);
  assert.equal(targets.has('n0'), false);
  assert.deepEqual(targets.get(`n${CLICK_TARGETS_KEPT + 9}`), { kind: 'event', id: CLICK_TARGETS_KEPT + 9 });
  // Shown again: it becomes the newest, so it outlives older ones.
  rememberTarget(targets, 'n10', { kind: 'task' });
  rememberTarget(targets, 'x', {});
  assert.equal(targets.has('n10'), true);
  assert.equal(targets.has('n11'), false);
});

test('combineSchedule: tasks of one project and routines of one category at the same moment become one', () => {
  const t = (id, group, at, kind = 'planning') => ({ id, at, kind, title: id, group, when: at, target: { type: 'task', key: id } });
  const r = (id, group, at, kind = 'routine') => ({ id, at, kind, title: id, group, when: at, target: { type: 'routine', id } });
  const items = [
    t('a', 'p1', 10), t('b', 'p1', 10, 'deadline'), t('c', 'p2', 10), t('d', 'p1', 20),
    r('m1', 'Medicatie', 10), r('m2', 'Medicatie', 10), r('s1', 'Medicatie', 10, 'routineSupply'), r('x', '', 10), r('y', '', 10),
    { id: 'ev', at: 10, kind: 'event', title: 'ev' }, { id: 'ev2', at: 10, kind: 'event', title: 'ev2' },
  ];
  const out = combineSchedule(items, (id) => ({ p1: 'Werk' })[id]);
  assert.deepEqual(out.map((i) => i.id), ['grp:t:10:p1', 'c', 'd', 'grp:r:10:Medicatie', 's1', 'grp:r:10:', 'ev', 'ev2']);
  const work = out[0];
  assert.equal(work.kind, 'tasks');
  assert.equal(work.title, 'Werk');
  assert.deepEqual(work.parts.map((p) => p.id), ['a', 'b']);
  assert.deepEqual(work.target, { type: 'main', main: 'tasks' });
  assert.equal(out[3].kind, 'routines');
  assert.equal(out[3].title, 'Medicatie');
  assert.equal(out[5].title, '');
  // One alone stays as it is.
  assert.deepEqual(combineSchedule([t('a', 'p1', 10)]), [t('a', 'p1', 10)]);
});

test('buildSchedule: task reminders carry their project for combining', () => {
  const items = buildSchedule({ tasks: [{ key: 'n:1', title: 'T', projectId: 'p1', ps: '2026-11-28T14:00' }], notify: { taskDeadline: false }, now: NOW });
  assert.ok(items.length > 0);
  assert.ok(items.every((i) => i.group === 'p1'));
});

test('routineNotifyOn: all routines, the low supply and muted categories', () => {
  const med = { routine: { category: 'Medicatie' } };
  const low = { routine: { category: 'Planten' }, supply: true };
  assert.equal(routineNotifyOn(undefined, med), true);
  assert.equal(routineNotifyOn({ routines: false }, med), false);
  assert.equal(routineNotifyOn({ routineSupply: false }, low), false);
  assert.equal(routineNotifyOn({ routineSupply: false }, med), true);
  assert.equal(routineNotifyOn({ routinesMuted: ['Medicatie'] }, med), false);
  assert.equal(routineNotifyOn({ routinesMuted: [''] }, { routine: {} }), false);
  assert.deepEqual(normalizeNotify({ routinesMuted: ['a', 'a', 3] }).routinesMuted, ['a']);
});

test('Blijven herinneren: a new reminder of the same routine moment replaces the earlier notification', () => {
  assert.equal(routineMoment('rt:r5:2026-12-14:20:00:3'), 'rt:r5:2026-12-14:20:00');
  assert.equal(routineMoment('rt:r5:2026-12-14:20:00:c'), null);
  assert.equal(routineMoment('rt:r5:2026-12-14:20:00:s'), null);
  assert.equal(routineMoment('plan:t1:1'), null);
  const a0 = 'rt:r5:2026-12-14:20:00:0';
  const b0 = 'rt:r6:2026-12-14:20:00:0';
  const shown = new Map([
    [a0, [a0]],
    ['grp:r:1:Gezondheid', [a0, b0]],
    ['rt:r5:2026-12-14:21:00:0', ['rt:r5:2026-12-14:21:00:0']],
    ['rt:r5:2026-12-14:20:00:c', ['rt:r5:2026-12-14:20:00:c']],
    ['plan:t1:1', ['plan:t1:1']],
  ]);
  // A repeat of r5 at 20:00: its own earlier one goes; the combined one with r6 stays (r6 would be lost).
  assert.deepEqual(replacedNotifications(shown, 'rt:r5:2026-12-14:20:00:1', ['rt:r5:2026-12-14:20:00:1']), [a0]);
  // A combined repeat of both: both go.
  assert.deepEqual(replacedNotifications(shown, 'grp:r:2:Gezondheid', ['rt:r5:2026-12-14:20:00:1', 'rt:r6:2026-12-14:20:00:1']), [a0, 'grp:r:1:Gezondheid']);
  // Nothing that isn't a repeating routine reminder replaces anything.
  assert.deepEqual(replacedNotifications(shown, 'x', ['rt:r5:2026-12-14:20:00:c', 'plan:t1:2']), []);
  // Not itself.
  assert.deepEqual(replacedNotifications(new Map([[a0, [a0]]]), a0, [a0]), []);
  assert.deepEqual(notificationParts({ id: 'grp:r:1:x', parts: [{ id: a0 }, { id: b0 }] }), [a0, b0]);
  assert.deepEqual(notificationParts({ id: a0 }), [a0]);
});

test('notificationBody says what the phone says under the title', () => {
  const words = { 'event.allDay': 'Hele dag', 'notifyMsg.deadline': 'Deadline {time}', 'notifyMsg.overdue': 'Gepland op {date}', 'notifyMsg.routine': 'Routine om {time}', 'notifyMsg.routineCount': 'Nog {n} te gaan', 'notifyMsg.routineSupply': 'Bijna op: nog {n}', 'notifyMsg.longRunning': 'Timer loopt al {n} uur' };
  const t = (k, v = {}) => words[k].replace(/\{(\w+)\}/g, (_, x) => v[x]);
  const w = { t, time: '14:00', date: 'do 17 dec', birthday: 'Morgen' };
  assert.equal(notificationBody({ kind: 'event' }, w), '14:00');
  assert.equal(notificationBody({ kind: 'event', allDay: true }, w), 'Hele dag');
  assert.equal(notificationBody({ kind: 'planning' }, w), '14:00');
  assert.equal(notificationBody({ kind: 'deadline' }, w), 'Deadline 14:00');
  assert.equal(notificationBody({ kind: 'deadline', allDay: true }, w), 'Deadline do 17 dec');
  assert.equal(notificationBody({ kind: 'overdue' }, w), 'Gepland op do 17 dec');
  assert.equal(notificationBody({ kind: 'routine' }, w), 'Routine om 14:00');
  assert.equal(notificationBody({ kind: 'routineCount', left: 2 }, w), 'Nog 2 te gaan');
  assert.equal(notificationBody({ kind: 'routineSupply', left: '5 pillen' }, w), 'Bijna op: nog 5 pillen');
  assert.equal(notificationBody({ kind: 'longRunning', hours: 8 }, w), 'Timer loopt al 8 uur');
  assert.equal(notificationBody({ kind: 'birthday' }, w), 'Morgen');
});

test('a moved event: its reminder follows it to the new time and says the new time', () => {
  const timers = new Map();
  let n = 0;
  const shown = [];
  const notifier = createNotifier({ show: (i) => shown.push([i.id, i.when]), setTimer: (fn, ms) => (timers.set(++n, { fn, ms }), n), clearTimer: (h) => timers.delete(h), now: () => 0 });
  notifier.update([{ id: 'ev:c:a:15', at: 100, when: 1000, title: 'Overleg' }]);
  notifier.update([{ id: 'ev:c:a:15', at: 300, when: 1200, title: 'Overleg' }]);
  assert.equal(timers.size, 1);
  assert.equal([...timers.values()][0].ms, 300);
  [...timers.values()][0].fn();
  assert.deepEqual(shown, [['ev:c:a:15', 1200]]);
  // Renamed before it shows: the new title.
  const ev = { id: 'ev:c:a:15', at: 300, when: 1200, title: 'Overleg' };
  notifier.update([ev, { id: 'x', at: 500, title: 'Oud' }]);
  notifier.update([ev, { id: 'x', at: 500, title: 'Nieuw' }]);
  assert.deepEqual(notifier.pending(), ['x']);
  // Moved later after it showed: it comes again; the same time doesn't.
  notifier.update([{ ...ev, at: 900, when: 1800 }]);
  assert.deepEqual(notifier.pending(), ['ev:c:a:15']);
});

test('late: a reminder missed while Planner was closed comes once, while the thing is still ahead', () => {
  const events = [
    { id: 'a', calId: 'c', title: 'Overleg', start: at(28, 8, 10), reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 30 }, { method: 'popup', minutes: 15 }] } },
    { id: 'b', calId: 'c', title: 'Voorbij', start: at(28, 7, 50), reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 15 }] } },
    { id: 'd', calId: 'c', title: 'Later', start: at(28, 8, 20), reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 15 }, { method: 'popup', minutes: 5 }] } },
  ];
  const run = (fired) => buildSchedule({ events, calendars: [], notify: {}, now: NOW, fired });
  // The very first time nothing comes late (what showed before is unknown).
  assert.deepEqual(run(null).map((x) => x.id), ['ev:c:d:15', 'ev:c:d:5']);
  // Only the latest missed one per event, a moment from now; none for an event that started or that still has one to come.
  const s = run(new Set());
  assert.deepEqual(s.map((x) => [x.id, x.at]), [['ev:c:a:15', NOW + LATE_DELAY_MS], ['ev:c:d:15', at(28, 8, 5).getTime()], ['ev:c:d:5', at(28, 8, 15).getTime()]]);
  assert.deepEqual(run(new Set(['ev:c:a:15'])).map((x) => x.id), ['ev:c:d:15', 'ev:c:d:5']);
  // An earlier reminder that never showed doesn't come after the later one did.
  assert.deepEqual(run(new Set(['ev:c:a:15'])).filter((x) => x.id.startsWith('ev:c:a')), []);
});

test('fired: kept a few days, also for the parts of a combined one', () => {
  assert.equal(firedIds(null), null);
  assert.deepEqual([...firedIds({})], []);
  const kept = markFired({ old: NOW - FIRED_KEEP_MS, recent: NOW - 1000 }, shownIds({ id: 'grp:t:1:p', parts: [{ id: 'plan:1' }, { id: 'plan:2' }] }), NOW);
  assert.deepEqual(Object.keys(kept).sort(), ['grp:t:1:p', 'plan:1', 'plan:2', 'recent']);
});

test('late routines: the latest missed reminder of an open moment, once', () => {
  const r = (id, at) => ({ id, at, kind: 'routine' });
  const past = [r('rt:a:2026-11-28:07:00:0', NOW - 3600000), r('rt:a:2026-11-28:07:00:1', NOW - 1800000), r('rt:b:2026-11-28:06:00:0', NOW - 7200000), r('rt:c:2026-11-28:07:30:s', NOW - 1800000)];
  const open = (x) => !x.id.startsWith('rt:b');
  assert.deepEqual(lateRoutines(past, [], null, NOW, open), []);
  assert.deepEqual(lateRoutines(past, [], new Set(), NOW, open).map((x) => [x.id, x.at]), [['rt:a:2026-11-28:07:00:1', NOW + LATE_DELAY_MS]]);
  // Already shown, or a repeat still to come: nothing late.
  assert.deepEqual(lateRoutines(past, [], new Set(['rt:a:2026-11-28:07:00:0']), NOW, open), []);
  assert.deepEqual(lateRoutines(past, [{ id: 'grp:r:1:', parts: [r('rt:a:2026-11-28:07:00:2', NOW + 1)] }], new Set(), NOW, open), []);
});

test('late: only reminders missed in the last day, so one shown long ago never comes again', () => {
  const bday = { id: 'b', calId: 'p#birthdays', title: 'Verjaardag', eventType: 'birthday', allDay: true, start: at(30, 0), end: at(31, 0), reminders: { useDefault: false } };
  const run = (alerts) => buildSchedule({ events: [bday], calendars: [], notify: { birthdayAlerts: alerts }, now: NOW, fired: new Set() });
  assert.deepEqual(run([{ days: 7, time: '09:00' }]), []);
  assert.equal(run([{ days: 2, time: '07:00' }]).length, 1);
});

test('fired: a device that starts keeping them never shows what passed before again', () => {
  const ev = { id: 'm', calId: 'c', title: 'Meeting', start: new Date(NOW + 20 * 60000), end: new Date(NOW + 80 * 60000), reminders: { overrides: [{ method: 'popup', minutes: 30 }] } };
  const later = NOW + 60000;
  // The first start: nothing kept yet. What started keeping is from now on.
  const kept = startFired(null, NOW);
  assert.equal(startFired(kept, later), kept);
  assert.deepEqual([...firedIds(kept)], []);
  // A minute later the reminder 30 minutes before (10 minutes ago, shown by the version before) doesn't come again.
  const run = (k, now) => buildSchedule({ events: [ev], calendars: [], notify: {}, now, fired: firedIds(k), since: firedSince(k) });
  assert.deepEqual(run(kept, later), []);
  // One that passed after keeping started, and didn't show, still comes late.
  const ev2 = { ...ev, id: 'n', start: new Date(NOW + 40 * 60000), reminders: { overrides: [{ method: 'popup', minutes: 30 }] } };
  const s = buildSchedule({ events: [ev2], calendars: [], notify: {}, now: NOW + 15 * 60000, fired: firedIds(kept), since: firedSince(kept) });
  assert.deepEqual(s.map((x) => [x.id, x.at]), [['ev:c:n:30', NOW + 15 * 60000 + LATE_DELAY_MS]]);
  // Kept from before this rule: everything known.
  assert.equal(firedSince({ a: 1 }), -Infinity);
  assert.equal(firedSince(markFired(kept, ['x'], later)), NOW);
  // Routines the same way.
  const past = [{ id: 'rt:a:2026-11-28:07:50:0', at: NOW - 600000, kind: 'routine' }];
  assert.deepEqual(lateRoutines(past, [], firedIds(kept), later, () => true, firedSince(kept)), []);
});

test('a time slot reminds also when its slot calendar is off in Settings, as on the phone', () => {
  const projects = [{ id: 'p1', name: 'Werk', slotCal: 'slots' }];
  const settings = { cal: { slots: { on: false }, other: { on: false } }, projects };
  const slot = { calId: 'slots', id: 's1', title: 'Werk', description: '', start: new Date(NOW + 3600000), end: new Date(NOW + 7200000) };
  const plain = { calId: 'slots', id: 'e1', title: 'Tandarts', description: '', start: new Date(NOW + 3600000), end: new Date(NOW + 7200000) };
  const off = { calId: 'other', id: 'e2', title: 'Werk', description: '', start: new Date(NOW + 3600000), end: new Date(NOW + 7200000) };
  assert.equal(remindsFromCalendar(settings, slot), true);
  assert.equal(remindsFromCalendar(settings, plain), false);
  assert.equal(remindsFromCalendar(settings, off), false);
  assert.equal(remindsFromCalendar({ cal: {}, projects }, off), true);
  const calendars = [{ id: 'slots', defaultReminders: [{ method: 'popup', minutes: 10 }] }];
  const s = buildSchedule({ events: [slot, plain], calendars, isVisible: (id, ev) => remindsFromCalendar(settings, ev), notify: {}, now: NOW });
  assert.deepEqual(s.map((x) => x.title), ['Werk']);
});

test('late: a whole day\'s reminder comes after the PC was off at its time, never for what was planned later that day', () => {
  // NOW is 28 November; the PC was off from yesterday evening until now.
  const now = new Date(2026, 10, 28, 10, 0).getTime();
  const gap = { from: new Date(2026, 10, 27, 22, 0).getTime(), to: now - 60000 };
  const tasks = [
    { key: 'a', title: 'Vandaag', projectId: 'p', ps: '2026-11-28' },
    { key: 'b', title: 'Blijven liggen', projectId: 'p', ps: '2026-11-26' },
    { key: 'c', title: 'Af vandaag', projectId: 'p', deadline: '2026-11-28' },
    { key: 'd', title: 'Gisteren af', projectId: 'p', deadline: '2026-11-27' },
  ];
  const run = (more) => buildSchedule({ tasks, notify: { allDayTime: '09:00', lead: 0 }, now, fired: new Set(), gap, ...more }).filter((x) => x.at < now + 60000).map((x) => x.title).sort();
  assert.deepEqual(run(), ['Af vandaag', 'Blijven liggen', 'Vandaag']);
  // On all morning: planned for today at ten, it says nothing.
  assert.deepEqual(run({ gap: null }), []);
  assert.deepEqual(run({ now: now + 3600000 }), []);
  assert.deepEqual(run({ gap: { from: now - 30 * 60000, to: now } }), [], 'off after nine');
  assert.deepEqual(run({ fired: new Set(['plan:a:2026-11-28', 'late:b:2026-11-26:2026-11-28', 'due:c:2026-11-28']) }), []);
  assert.deepEqual(run({ fired: null }), []);
});

test('the time the PC was off is known by when it last planned its reminders', () => {
  assert.deepEqual(markRun(null, 1000), { at: 1000 });
  const on = markRun({ at: 1000 }, 1000 + GAP_MS);
  assert.deepEqual(on, { at: 1000 + GAP_MS });
  const back = markRun(on, on.at + GAP_MS + 1);
  assert.deepEqual(back, { at: on.at + GAP_MS + 1, from: on.at, to: on.at + GAP_MS + 1 });
  assert.deepEqual(markRun(back, back.at + 60000), { ...back, at: back.at + 60000 });
});

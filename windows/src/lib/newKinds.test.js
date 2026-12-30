import { test } from 'node:test';
import assert from 'node:assert/strict';
import { NEW_KINDS, canTrackTime, newEventTransparency, newItemTransparency, plusDay, deadlineValue, initialKind, plusKind, newTaskDates, newTaskStartOnly, offeredKinds, plusDayInPlanning, taskFieldDefs, linkPickable, linkPickerLists, taskTargets, timerLinkable, timerMode } from './newKinds.js';

test('"+" offers Afspraak, Projecttijd, Taak, Routine and, with time tracking, Timer', () => {
  assert.deepEqual(NEW_KINDS, ['event', 'slot', 'task', 'routine', 'timer']);
  assert.deepEqual(offeredKinds({ canTrack: true }), ['event', 'slot', 'task', 'routine', 'timer']);
  assert.deepEqual(offeredKinds({ canTrack: false }), ['event', 'slot', 'task', 'routine']);
  // Routine everywhere, also on a whole day: a new routine at a picked time is planned there.
  assert.deepEqual(offeredKinds({ canTrack: false, allDay: true }), ['event', 'task', 'routine']);
});

test('the panel opens on the asked kind\'s tab when it is offered, else on Afspraak', () => {
  const kinds = offeredKinds({ canTrack: false });
  assert.equal(initialKind('task', kinds), 'task');
  assert.equal(initialKind('timer', kinds), 'event');
  assert.equal(initialKind(undefined, kinds), 'event');
  assert.equal(initialKind('slot', offeredKinds({ canTrack: false, allDay: true })), 'event');
  assert.equal(initialKind('timer', offeredKinds({ canTrack: true })), 'timer');
});

test('the top bar\'s "+" opens on Taak on Taken, Timer on Tijd and Afspraak on Kalender', () => {
  assert.equal(plusKind('tasks', false), 'task');
  assert.equal(plusKind('time', true), 'timer');
  assert.equal(plusKind('time', false), null);
  assert.equal(plusKind('calendar', true), null);
  assert.equal(plusKind('routines', false), 'routine');
});

test('a timer starts now without a chosen range, and records a chosen range', () => {
  assert.equal(timerMode(undefined), 'now');
  assert.equal(timerMode(null), 'now');
  assert.equal(timerMode(Date.UTC(2026, 0, 5, 9)), 'range');
  assert.equal(timerMode(0), 'range');
});

test('time tracking needs Notion and a project with time', () => {
  const on = { notion: { connected: true } };
  assert.equal(canTrackTime([{ id: 'a', time: { db: 'x' } }], on), true);
  assert.equal(canTrackTime([{ id: 'a', time: null }], on), false);
  assert.equal(canTrackTime([{ id: 'a', time: { db: 'x' } }], { notion: { connected: false } }), false);
  assert.equal(canTrackTime([], on), false);
  // Toggl Track counts too, with its account connected.
  assert.equal(canTrackTime([{ id: 't', toggl: { workspaceId: 1, scope: 'workspace' } }], { toggl: { connected: true } }), true);
  assert.equal(canTrackTime([{ id: 't', toggl: { workspaceId: 1, scope: 'workspace' } }], { toggl: { connected: false } }), false);
});

test('a task goes in a connected Notion database or ClickUp list', () => {
  const projects = [
    { id: 'w', sources: [{ type: 'notion', db: 'd1' }, { type: 'clickup', level: 'folder', id: 'f' }, { type: 'clickup', level: 'list', id: 'l' }] },
    { id: 'p', sources: [{ type: 'notion', db: 'd2' }] },
  ];
  assert.deepEqual(
    taskTargets(projects, { notion: { connected: true }, clickup: { connected: true } }).map((o) => o.value),
    ['w#0', 'w#2', 'p#0'],
  );
  assert.deepEqual(
    taskTargets(projects, { notion: { connected: false }, clickup: { connected: true } }).map((o) => o.value),
    ['w#2'],
  );
  const withTasks = [{ id: 'g', sources: [{ type: 'gtasks', id: 'L1' }, { type: 'clickup', level: 'list', id: 'l' }] }];
  assert.deepEqual(taskTargets(withTasks, { google: { connected: true }, clickup: { connected: false } }).map((o) => o.value), ['g#0'], 'a Google Tasks list follows the Google sign-in');
  assert.deepEqual(taskTargets(withTasks, { google: { connected: false } }).map((o) => o.value), []);
  assert.deepEqual(taskTargets(projects, {}), []);
});

test('the new-task form shows the other simple properties: status first, then the database order', () => {
  const schema = {
    titleProp: 'Naam',
    props: [
      { name: 'Naam', type: 'title', options: [] },
      { name: 'Prioriteit', type: 'select', options: [{ name: 'Hoog' }, { name: 'Laag' }] },
      { name: 'Gepland', type: 'date', options: [] },
      { name: 'Deadline', type: 'date', options: [] },
      { name: 'Notitie', type: 'rich_text', options: [] },
      { name: 'Status', type: 'status', options: [{ name: 'Te doen' }] },
      { name: 'Project', type: 'relation', options: [], relationDb: 'db-p' },
      { name: 'Aangemaakt', type: 'created_time', options: [] },
      { name: 'Klaar', type: 'checkbox', options: [] },
    ],
  };
  const defs = taskFieldDefs(schema, { planning: 'Gepland', deadline: 'Deadline' });
  assert.deepEqual(defs.map((d) => d.name), ['Status', 'Prioriteit', 'Notitie', 'Project', 'Klaar']);
  assert.equal(defs[3].relationDb, 'db-p');
  assert.deepEqual(defs[1].options, [{ id: 'Hoog', name: 'Hoog' }, { id: 'Laag', name: 'Laag' }]);
  assert.equal(defs[0].required, false);
  assert.deepEqual(taskFieldDefs(null), []);
});

test('a new task asks the dates its source uses, with a time only where that is kept', () => {
  const both = { planning: 'Gepland', deadline: 'Deadline' };
  assert.deepEqual(newTaskDates({ type: 'notion' }, both), { planning: 'all', deadline: 'all' });
  assert.deepEqual(newTaskDates({ type: 'notion' }, null), { planning: 'all', deadline: 'all' }, 'until the database is read');
  assert.deepEqual(newTaskDates({ type: 'notion' }, { planning: 'Gepland', deadline: null }), { planning: 'all', deadline: 'none' });
  assert.deepEqual(newTaskDates({ type: 'notion', planFrom: 'none' }, { planning: null, deadline: 'Deadline' }), { planning: 'none', deadline: 'all' });
  assert.deepEqual(newTaskDates({ type: 'clickup' }), { planning: 'all', deadline: 'all' });
  assert.deepEqual(newTaskDates({ type: 'clickup', dateIs: 'planning' }), { planning: 'all', deadline: 'none' });
  assert.deepEqual(newTaskDates({ type: 'gtasks' }), { planning: 'day', deadline: 'none' });
  assert.deepEqual(newTaskDates({ type: 'gtasks' }, null, true), { planning: 'all', deadline: 'day' });
  assert.deepEqual(newTaskDates({ type: 'gtasks', planFrom: 'planner', dueFrom: 'date' }), { planning: 'all', deadline: 'day' });
  assert.deepEqual(newTaskDates({ type: 'gtasks', planFrom: 'planner', dueFrom: 'date' }, null, true), { planning: 'all', deadline: 'all' });
  assert.deepEqual(newTaskDates({ type: 'gtasks', planFrom: 'date', dueFrom: 'planner' }), { planning: 'day', deadline: 'all' });
  assert.deepEqual(newTaskDates(null), { planning: 'all', deadline: 'none' });
});

test('a deadline from a day and a time', () => {
  assert.equal(deadlineValue('', '10:00'), null);
  assert.equal(deadlineValue('2026-12-05', ''), '2026-12-05');
  const v = deadlineValue('2026-12-05', '14:30');
  assert.match(v, /^2026-12-05T14:30:00[+-]\d\d:\d\d$/);
  assert.equal(new Date(v).getHours(), 14);
});

test('newTaskStartOnly: no end where a date field of the service is the planning', () => {
  assert.equal(newTaskStartOnly({ type: 'gtasks' }), true);
  assert.equal(newTaskStartOnly({ type: 'clickup', dateIs: 'planning' }), true);
  assert.equal(newTaskStartOnly({ type: 'clickup', dateIs: 'deadline' }), false);
  assert.equal(newTaskStartOnly({ type: 'clickup', dateIs: 'deadline', planFrom: 'start_date', dueFrom: 'due_date' }), true);
  assert.equal(newTaskStartOnly({ type: 'gtasks', planFrom: 'planner', dueFrom: 'date' }), false);
  assert.equal(newTaskStartOnly({ type: 'notion' }), false);
  assert.equal(newTaskStartOnly(null), false);
});

test('a new timer links only to the project\'s open Notion tasks', () => {
  const a = { key: 'n1', src: 'notion', projectId: 'p1', title: 'Offerte' };
  const b = { key: 'n2', src: 'notion', projectId: 'p2', title: 'Factuur' };
  const c = { key: 'c1', src: 'clickup', projectId: 'p1', title: 'Mail' };
  const d = { key: 'n3', src: 'notion', projectId: 'p1', title: 'Archief', done: true };
  const e = { key: 'n4', src: 'notion', projectId: 'p1', title: 'Agenda' };
  assert.deepEqual(timerLinkable([a, b, c, d, e], 'p1'), [e, a]);
  assert.deepEqual(timerLinkable([a], ''), []);
});

test('the + row of a slot or event offers only open tasks that are not linked yet', () => {
  const a = { key: 'a', projectId: 'p1', title: 'Offerte' };
  const b = { key: 'b', projectId: 'p2', title: 'Factuur' };
  const done = { key: 'c', projectId: 'p1', title: 'Archief', done: true };
  const linked = { key: 'd', projectId: 'p1', title: 'Mail' };
  assert.deepEqual(linkPickable([a, b, done, linked], { exclude: ['d'] }), [b, a]);
  assert.deepEqual(linkPickable([a, b, done, linked], { exclude: ['d'], projectId: 'p1' }), [a]);
  assert.deepEqual(linkPickable([a, done]), [a]);
  // A slot's or event's picker lists its project's tasks; the other projects' are found by typing (Wim, 2026-12-20).
  assert.deepEqual(linkPickerLists([a, b, done, linked], { exclude: ['d'], projectId: 'p1' }), { own: [a], more: [b] });
  assert.deepEqual(linkPickerLists([a, b, done, linked], { exclude: ['d'] }), { own: [b, a], more: [] });
});

test('the + row of a slot or event lists its tasks by deadline, then planning (Wim, 2026-12-11)', () => {
  const none = { key: 'a', title: 'Alpha' };
  const planned = { key: 'b', title: 'Beta', ps: '2026-12-12' };
  const due = { key: 'c', title: 'Gamma', deadline: '2026-12-20' };
  const dueSooner = { key: 'd', title: 'Delta', deadline: '2026-12-15', ps: '2026-12-14' };
  assert.deepEqual(linkPickable([none, planned, due, dueSooner]).map((x) => x.key), ['d', 'c', 'b', 'a']);
});

test('a whole day offers only Afspraak and Taak', () => {
  assert.deepEqual(offeredKinds({ canTrack: true, allDay: true }), ['event', 'task', 'routine']);
  assert.deepEqual(offeredKinds({ canTrack: false, allDay: true }), ['event', 'task', 'routine']);
});

test('a new whole-day event starts free, a timed one busy', () => {
  assert.equal(newEventTransparency(true), 'transparent');
  assert.equal(newEventTransparency(false), 'opaque');
});

test('a new time slot starts busy or free as its project says; an event as Hele dag says', () => {
  assert.equal(newItemTransparency('slot', false, { slotFree: true }), 'transparent');
  assert.equal(newItemTransparency('slot', false, { slotFree: false }), 'opaque');
  assert.equal(newItemTransparency('slot', false, null), 'opaque');
  assert.equal(newItemTransparency('event', true, { slotFree: false }), 'transparent');
  assert.equal(newItemTransparency('event', false, { slotFree: true }), 'opaque');
});

test('"+" makes it on today when shown, else on the day the view shows', () => {
  const week = ['2026-12-07', '2026-12-08', '2026-12-09', '2026-12-10', '2026-12-11', '2026-12-12', '2026-12-13'];
  assert.equal(plusDay(week, '2026-12-07', '2026-12-09'), '2026-12-09');
  assert.equal(plusDay(['2026-12-23'], '2026-12-23', '2026-12-09'), '2026-12-23');
  const later = ['2026-12-21', '2026-12-22', '2026-12-23'];
  assert.equal(plusDay(later, '2026-12-22', '2026-12-09'), '2026-12-22');
  assert.equal(plusDay(later, '2026-12-09', '2026-12-09'), '2026-12-21');
});

test('"+" in Planning goes by what is on screen, not by where the list begins (audit 2026-12-29, round 7)', () => {
  assert.equal(plusDayInPlanning('2026-11-02', '2026-11-02', '2026-12-09', true), '2026-12-09');
  assert.equal(plusDayInPlanning('2026-11-16', '2026-11-02', '2026-12-09', false), '2026-11-16');
  assert.equal(plusDayInPlanning(null, '2026-12-22', '2026-12-09', false), '2026-12-22');
});

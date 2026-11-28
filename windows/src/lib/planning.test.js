import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkMeetingLink, dayBlocks, deadlineBuckets, insertIndex, keyFromUrl, layoutColumns, linkToMeeting, meetingTasks, minutesAt, moveItem, parseSlot, slotDescription, snapStart, taskKey, unlinkFromMeeting } from './planning.js';

process.env.TZ = 'Europe/Brussels';

const NID = '1a2b3c4d5e6f708192a3b4c5d6e7f809';
const notionTask = { key: taskKey('notion', NID), src: 'notion', id: NID, title: 'Offerte', url: `https://www.notion.so/Offerte-${NID}` };
const clickTask = { key: taskKey('clickup', '86abc'), src: 'clickup', id: '86abc', title: 'Bug', url: 'https://app.clickup.com/t/86abc' };

test('slot description: written exactly as the spec, read back in order', () => {
  const text = slotDescription('Werk', [notionTask, clickTask]);
  assert.equal(text, `Tijdslot van de Planner\nProject: Werk\n\nTaken:\n1. Offerte\nhttps://www.notion.so/Offerte-${NID}\n2. Bug\nhttps://app.clickup.com/t/86abc`);
  const parsed = parseSlot(text, 'Iets anders');
  assert.equal(parsed.project, 'Werk');
  assert.deepEqual(parsed.keys, [notionTask.key, clickTask.key]);
  assert.deepEqual(parsed.items[1], { key: clickTask.key, title: 'Bug', url: clickTask.url });
});

test('slot description: project from the title, team ids, dashed ids and HTML from Google', () => {
  const html = 'Tijdslot van de Planner<br><br>Taken:<br>1. A<br><a href="https://app.clickup.com/t/9012345/86xyz">link</a><br>2. B<br>https://www.notion.so/1a2b3c4d-5e6f-7081-92a3-b4c5d6e7f809';
  const parsed = parseSlot(html, 'Klant X');
  assert.equal(parsed.project, 'Klant X');
  assert.deepEqual(parsed.keys, ['clickup:86xyz', notionTask.key]);
  assert.equal(keyFromUrl('https://example.com/1a2b3c4d5e6f708192a3b4c5d6e7f809'), null);
});

const meeting = (start, end, extra = {}) => ({ id: 'ev1', calId: 'work', title: 'Overleg', start, end, allDay: false, hasGuests: true, status: 'confirmed', ...extra });

test('meeting links: add writes the link and the meeting time; remove keeps the planning', () => {
  const ev = meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 11));
  const { meetings, plan } = linkToMeeting({}, notionTask, ev);
  assert.deepEqual(meetings, { [notionTask.key]: { cal: 'work', ev: 'ev1' } });
  assert.deepEqual(plan, { ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T11:00:00+01:00' });
  assert.deepEqual(unlinkFromMeeting(meetings, notionTask.key), {});
});

test('meeting links: a moved meeting moves the task, a gone or declined one drops the link', () => {
  const task = { ...notionTask, ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T11:00:00+01:00' };
  assert.deepEqual(checkMeetingLink(meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 11)), task), { action: 'keep' });
  assert.deepEqual(checkMeetingLink(meeting(new Date(2026, 11, 1, 14), new Date(2026, 11, 1, 15)), task), { action: 'move', ps: '2026-12-01T14:00:00+01:00', pe: '2026-12-01T15:00:00+01:00' });
  assert.deepEqual(checkMeetingLink(null, task), { action: 'drop' });
  assert.deepEqual(checkMeetingLink(meeting(new Date(), new Date(), { status: 'cancelled' }), task), { action: 'drop' });
  assert.deepEqual(checkMeetingLink(meeting(new Date(), new Date(), { selfDeclined: true }), task), { action: 'drop' });
});

test('tasks inside a meeting: planning start, then title; an unlinked task at the same time stays loose', () => {
  const ev = meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 12));
  const a = { ...notionTask, title: 'Zeta', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const b = { ...clickTask, title: 'Alfa', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const c = { key: 'notion:ffffffffffffffffffffffffffffffff', src: 'notion', title: 'Los', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T11:00:00+01:00' };
  const meetings = { [a.key]: { cal: 'work', ev: 'ev1' }, [b.key]: { cal: 'work', ev: 'ev1' } };
  assert.deepEqual(meetingTasks(meetings, ev, { [a.key]: a, [b.key]: b }).map((t) => t.title), ['Alfa', 'Zeta']);
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [ev], tasks: [a, b, c], meetings, slotCal: 'planner' });
  assert.deepEqual(timed.map((x) => x.type), ['event', 'task']);
  assert.equal(timed[1].task.title, 'Los');
  assert.equal(timed[0].cols, 2);
});

test('slots hold their tasks; tasks in a slot are not drawn twice', () => {
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 10, 30, 13), end: new Date(2026, 10, 30, 15), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask]) };
  const task = { ...notionTask, ps: '2026-11-30T13:00:00+01:00', pe: '2026-11-30T15:00:00+01:00' };
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [slot], tasks: [task], meetings: {}, slotCal: 'planner' });
  assert.equal(timed.length, 1);
  assert.equal(timed[0].kind, 'slot');
  assert.equal(timed[0].tasks[0].title, 'Offerte');
  assert.equal(timed[0].start, 780);
});

test('deadline buckets in time order; planned tasks collapse; done tasks hidden', () => {
  const today = new Date(2026, 10, 25);
  const days = [0, 1, 2, 3, 4].map((i) => new Date(2026, 10, 23 + i));
  const tasks = [
    { key: 'a', title: 'Te laat', deadline: '2026-11-20' },
    { key: 'b', title: 'Vandaag', deadline: '2026-11-25' },
    { key: 'c', title: 'Vandaag gepland', deadline: '2026-11-25', ps: '2026-11-25' },
    { key: 'd', title: 'Volgende week', deadline: '2026-12-03' },
    { key: 'e', title: 'Later', deadline: '2027-01-10' },
    { key: 'f', title: 'Geen' },
    { key: 'g', title: 'Klaar', deadline: '2026-11-25', done: true },
  ];
  const b = deadlineBuckets(tasks, today, days, 1);
  assert.deepEqual(b.map((x) => x.id), ['overdue', '2026-11-25', 'nextWeek', 'later', 'none']);
  assert.deepEqual(b[1].open.map((t) => t.key), ['b']);
  assert.deepEqual(b[1].planned.map((t) => t.key), ['c']);
});

test('deadline buckets: today and tomorrow are their own groups, the rest of this week before next week', () => {
  const today = new Date(2026, 10, 25); // Wednesday
  const tasks = [
    { key: 'today', title: 'Z', deadline: '2026-11-25' },
    { key: 'tomorrow', title: 'A', deadline: '2026-11-26' },
    { key: 'sat', title: 'B', deadline: '2026-11-28' },
    { key: 'sun', title: 'C', deadline: '2026-11-29' },
    { key: 'mon', title: 'D', deadline: '2026-11-30' },
    { key: 'nextSun', title: 'E', deadline: '2026-12-06' },
    { key: 'later', title: 'F', deadline: '2026-12-07' },
  ];
  // Day view: only today is visible.
  const day = deadlineBuckets(tasks, today, [today], 1);
  assert.deepEqual(day.map((x) => [x.kind, x.open.map((t) => t.key)]), [
    ['today', ['today']],
    ['tomorrow', ['tomorrow']],
    ['thisWeek', ['sat', 'sun']],
    ['nextWeek', ['mon', 'nextSun']],
    ['later', ['later']],
  ]);
  // Week view: tomorrow is a visible day and still called tomorrow; the week starts on Sunday here.
  const week = deadlineBuckets(tasks, today, [0, 1, 2, 3, 4, 5, 6].map((i) => new Date(2026, 10, 22 + i)), 0);
  assert.deepEqual(week.map((x) => x.kind), ['today', 'tomorrow', 'day', 'nextWeek', 'later']);
  assert.deepEqual(week[3].open.map((t) => t.key), ['sun', 'mon']);
  // Looking at next week: this week's days still come before the visible days.
  const ahead = deadlineBuckets(tasks, today, [0, 1, 2].map((i) => new Date(2026, 10, 30 + i)), 1);
  assert.deepEqual(ahead.map((x) => x.id), ['2026-11-25', '2026-11-26', 'thisWeek', '2026-11-30', 'nextWeek', 'later']);
});

test('overlapping blocks go side by side', () => {
  const out = layoutColumns([{ id: 1, start: 60, end: 120 }, { id: 2, start: 90, end: 150 }, { id: 3, start: 200, end: 240 }]);
  assert.deepEqual(out.map((o) => [o.id, o.col, o.cols]), [[1, 0, 2], [2, 1, 2], [3, 0, 1]]);
});

test('drag snapping and reordering', () => {
  assert.equal(minutesAt(100, 48, 7), 540);
  assert.equal(minutesAt(-50, 48, 0), 0);
  assert.equal(snapStart(1430, 60), 1380);
  assert.deepEqual(moveItem(['a', 'b', 'c'], 0, 3), ['b', 'c', 'a']);
  assert.deepEqual(moveItem(['a', 'b', 'c'], 2, 0), ['c', 'a', 'b']);
  assert.equal(insertIndex(35, [{ top: 0, height: 40 }, { top: 40, height: 40 }]), 1);
});

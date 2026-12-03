import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkMeetingLink, dayBlocks, deadlineBuckets, hostsTasks, dropIntoList, eventsLoadedOn, scheduleDays, insertIndex, orderMeeting, placeInMeeting, keyFromUrl, layoutColumns, linkToMeeting, meetingTasks, minutesAt, dropStart, moveItem, snapTarget, taskMinutes, slotAfterLeave, nearestEventColor, parseSlot, stepItem, slotDescription, snapStart, taskKey, unlinkFromMeeting } from './planning.js';
import { resizeEnd, scheduleItemHeight } from './planning.js';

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
  assert.deepEqual(parsed.items[1], { key: clickTask.key, title: 'Bug', url: clickTask.url, minutes: null });
});

test('slot description: project from the title, team ids, dashed ids and HTML from Google', () => {
  const html = 'Tijdslot van de Planner<br><br>Taken:<br>1. A<br><a href="https://app.clickup.com/t/9012345/86xyz">link</a><br>2. B<br>https://www.notion.so/1a2b3c4d-5e6f-7081-92a3-b4c5d6e7f809';
  const parsed = parseSlot(html, 'Klant X');
  assert.equal(parsed.project, 'Klant X');
  assert.deepEqual(parsed.keys, ['clickup:86xyz', notionTask.key]);
  assert.equal(keyFromUrl('https://example.com/1a2b3c4d5e6f708192a3b4c5d6e7f809'), null);
  assert.equal(keyFromUrl('https://tasks.google.com/task/aB3_x-9Z?sa=6'), 'gtasks:aB3_x-9Z');
  assert.equal(keyFromUrl('https://tasks.google.com/task/q1'), taskKey('gtasks', 'q1'));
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

test('every timed event hosts tasks, not only meetings; the meeting look stays for events with guests', () => {
  const plain = meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 12), { hasGuests: false });
  const task = { ...notionTask, ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const meetings = { [task.key]: { cal: 'work', ev: 'ev1' } };
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [plain], tasks: [task], meetings, slotCal: 'planner' });
  assert.equal(timed.length, 1);
  assert.equal(timed[0].kind, 'event');
  assert.deepEqual(timed[0].tasks.map((x) => x.key), [task.key]);
  assert.equal(hostsTasks(plain, 'planner'), true);
  assert.equal(hostsTasks({ ...plain, allDay: true }, 'planner'), false);
  assert.equal(hostsTasks({ ...plain, allDay: true, hasGuests: true }, 'planner'), true);
  assert.equal(hostsTasks({ ...plain, calId: 'planner' }, 'planner'), false);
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

test('planned tasks wait for the events of their day, so a task in a slot never shows loose first', () => {
  const day = new Date(2026, 10, 30);
  const loaded = { from: new Date(2026, 10, 29), to: new Date(2026, 11, 1) };
  assert.equal(eventsLoadedOn(day, loaded), true);
  assert.equal(eventsLoadedOn(new Date(2026, 11, 1), loaded), false);
  assert.equal(eventsLoadedOn(day, null), false);
  assert.equal(eventsLoadedOn(day, undefined), true);
  const task = { ...notionTask, ps: '2026-11-30T13:00:00+01:00', pe: '2026-11-30T15:00:00+01:00' };
  assert.equal(dayBlocks({ day, events: [], tasks: [task], meetings: {}, slotCal: 'planner', loadedRange: null }).timed.length, 0);
  assert.equal(dayBlocks({ day, events: [], tasks: [task], meetings: {}, slotCal: 'planner', loadedRange: loaded }).timed.length, 1);
});

test('deadline buckets: relative periods in time order; planned tasks in the same list; done tasks in a last bucket', () => {
  const today = new Date(2026, 10, 4); // Wednesday 4 November
  const tasks = [
    { key: 'late', title: 'Te laat', deadline: '2026-11-01' },
    { key: 'today', title: 'Vandaag', deadline: '2026-11-04' },
    { key: 'todayPlanned', title: 'Vandaag gepland', deadline: '2026-11-04', ps: '2026-11-04' },
    { key: 'tomorrow', title: 'Morgen', deadline: '2026-11-05T15:00:00+01:00' },
    { key: 'sun', title: 'Zondag', deadline: '2026-11-08' },
    { key: 'mon', title: 'Maandag', deadline: '2026-11-09' },
    { key: 'nov16', title: 'Over twee weken', deadline: '2026-11-16' },
    { key: 'nov25', title: 'Rest van de maand', deadline: '2026-11-25' },
    { key: 'dec', title: 'Volgende maand', deadline: '2026-12-31' },
    { key: 'jan', title: 'Later', deadline: '2027-01-01' },
    { key: 'none', title: 'Geen' },
    { key: 'done', title: 'Klaar', deadline: '2026-11-04', done: true },
  ];
  const b = deadlineBuckets(tasks, today, 1);
  assert.deepEqual(b.map((x) => [x.kind, x.open.map((t) => t.key)]), [
    ['overdue', ['late']],
    ['today', ['today']],
    ['tomorrow', ['tomorrow']],
    ['restOfWeek', ['sun']],
    ['nextWeek', ['mon']],
    ['weekAfter', ['nov16']],
    ['restOfMonth', ['nov25']],
    ['nextMonth', ['dec']],
    ['later', ['jan']],
    ['none', ['none']],
    ['done', ['done']],
  ]);
  assert.deepEqual(b[1].planned.map((t) => t.key), ['todayPlanned']);
  // One list per bucket: planned tasks sit between the open ones, sorted the same way.
  assert.deepEqual(b[1].tasks.map((t) => t.key), ['today', 'todayPlanned']);
  // A bucket with only planned tasks still shows.
  assert.deepEqual(deadlineBuckets([{ key: 'p', deadline: '2026-11-04', ps: '2026-11-04' }], today, 1).map((x) => [x.kind, x.tasks.length]), [['today', 1]]);
});

test('deadline buckets: periods never overlap at the end of a week or a month', () => {
  // Sunday 29 November, week starts on Monday: tomorrow is already next week.
  const sun = deadlineBuckets([{ key: 'mon', deadline: '2026-11-30' }, { key: 'tue', deadline: '2026-12-01' }, { key: 'dec31', deadline: '2026-12-31' }], new Date(2026, 10, 29), 1);
  assert.deepEqual(sun.map((x) => [x.kind, x.open.map((t) => t.key)]), [['tomorrow', ['mon']], ['nextWeek', ['tue']], ['nextMonth', ['dec31']]]);
  // Wednesday 30 December: the week after next is already next month, so there is no rest of this month.
  const dec = deadlineBuckets([{ key: 'jan11', deadline: '2027-01-11' }, { key: 'jan20', deadline: '2027-01-20' }, { key: 'feb3', deadline: '2027-02-03' }], new Date(2026, 11, 30), 1);
  assert.deepEqual(dec.map((x) => [x.kind, x.open.map((t) => t.key)]), [['weekAfter', ['jan11']], ['nextMonth', ['jan20']], ['later', ['feb3']]]);
  // The week can start on Sunday.
  const sunStart = deadlineBuckets([{ key: 'sat', deadline: '2026-11-28' }, { key: 'sun', deadline: '2026-11-29' }], new Date(2026, 10, 25), 0);
  assert.deepEqual(sunStart.map((x) => x.kind), ['restOfWeek', 'nextWeek']);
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

test('dropIntoList reorders within a slot by the row the line is drawn at', () => {
  const list = [{ key: 'a' }, { key: 'b' }, { key: 'c' }];
  const keys = (l) => l.map((x) => x.key).join('');
  // a dragged down between b and c: the line is at row 2.
  assert.equal(keys(dropIntoList(list, { key: 'a' }, 2)), 'bac');
  assert.equal(keys(dropIntoList(list, { key: 'a' }, 3)), 'bca');
  assert.equal(keys(dropIntoList(list, { key: 'c' }, 0)), 'cab');
  // Dropped on its own place: unchanged.
  assert.equal(keys(dropIntoList(list, { key: 'b' }, 1)), 'abc');
  assert.equal(keys(dropIntoList(list, { key: 'b' }, 2)), 'abc');
});

test('dropIntoList inserts a task from elsewhere, null or too far = at the end', () => {
  const list = [{ key: 'a' }, { key: 'b' }];
  const keys = (l) => l.map((x) => x.key).join('');
  assert.equal(keys(dropIntoList(list, { key: 'x' }, 1)), 'axb');
  assert.equal(keys(dropIntoList(list, { key: 'x' }, null)), 'abx');
  assert.equal(keys(dropIntoList(list, { key: 'x' }, 9)), 'abx');
  assert.equal(keys(dropIntoList(list, { key: 'x' }, -1)), 'xab');
  assert.equal(keys(dropIntoList([], { key: 'x' }, 0)), 'x');
});

test('meetingTasks: order numbers first, then the old order (planning start, then title)', () => {
  const ev = { calId: 'w', id: 'm1' };
  const at = (h) => `2026-12-01T${h}:00:00+01:00`;
  const byKey = {
    'n:a': { key: 'n:a', title: 'Alfa', ps: at('09') },
    'n:b': { key: 'n:b', title: 'Beta', ps: at('09') },
    'n:c': { key: 'n:c', title: 'Gamma', ps: at('08') },
    'n:d': { key: 'n:d', title: 'Delta', ps: at('09') },
  };
  const old = { 'n:a': { cal: 'w', ev: 'm1' }, 'n:b': { cal: 'w', ev: 'm1' }, 'n:c': { cal: 'w', ev: 'm1' } };
  assert.deepEqual(meetingTasks(old, ev, byKey).map((x) => x.key), ['n:c', 'n:a', 'n:b']);
  const ordered = { 'n:a': { cal: 'w', ev: 'm1', o: 1 }, 'n:b': { cal: 'w', ev: 'm1', o: 0 }, 'n:c': { cal: 'w', ev: 'm1' }, 'n:d': { cal: 'w', ev: 'm1', o: 'x' } };
  assert.deepEqual(meetingTasks(ordered, ev, byKey).map((x) => x.key), ['n:b', 'n:a', 'n:c', 'n:d']);
});

test('orderMeeting numbers the links in order and keeps other meetings', () => {
  const ev = { calId: 'w', id: 'm1' };
  const out = orderMeeting({ 'n:a': { cal: 'w', ev: 'm1' }, 'n:b': { cal: 'w', ev: 'm1' }, 'n:x': { cal: 'w', ev: 'm2', o: 4 } }, ev, ['n:b', 'n:a']);
  assert.deepEqual(out, { 'n:a': { cal: 'w', ev: 'm1', o: 1 }, 'n:b': { cal: 'w', ev: 'm1', o: 0 }, 'n:x': { cal: 'w', ev: 'm2', o: 4 } });
});

test('placeInMeeting reorders inside a meeting and inserts a task from elsewhere', () => {
  const ev = { calId: 'w', id: 'm1', start: new Date(2026, 11, 1, 9), end: new Date(2026, 11, 1, 10), allDay: false };
  const byKey = { 'n:a': { key: 'n:a', title: 'A' }, 'n:b': { key: 'n:b', title: 'B' }, 'n:c': { key: 'n:c', title: 'C' }, 'n:x': { key: 'n:x', title: 'X' } };
  const links = { 'n:a': { cal: 'w', ev: 'm1', o: 0 }, 'n:b': { cal: 'w', ev: 'm1', o: 1 }, 'n:c': { cal: 'w', ev: 'm1', o: 2 } };
  const keys = (m) => meetingTasks(m, ev, byKey).map((x) => x.key).join(',');
  // A dragged down between B and C (the line at row 2).
  assert.equal(keys(placeInMeeting(links, byKey['n:a'], ev, 2, byKey).meetings), 'n:b,n:a,n:c');
  const moved = placeInMeeting(links, byKey['n:x'], ev, 1, byKey);
  assert.equal(keys(moved.meetings), 'n:a,n:x,n:b,n:c');
  assert.equal(moved.plan.ps.slice(0, 16), '2026-12-01T09:00');
  assert.equal(keys(placeInMeeting(links, byKey['n:x'], ev, null, byKey).meetings), 'n:a,n:b,n:c,n:x');
});

test('stepItem moves one place up or down', () => {
  assert.deepEqual(stepItem(['a', 'b', 'c'], 1, -1), ['b', 'a', 'c']);
  assert.deepEqual(stepItem(['a', 'b', 'c'], 1, 1), ['a', 'c', 'b']);
  assert.deepEqual(stepItem(['a', 'b', 'c'], 0, 1), ['b', 'a', 'c']);
  assert.deepEqual(stepItem(['a', 'b', 'c'], 2, -1), ['a', 'c', 'b']);
});

test('schedule list: only days with items, today always, nothing for days not loaded yet', () => {
  const days = [0, 1, 2, 3].map((i) => new Date(2026, 10, 29 + i));
  const late = meeting(new Date(2026, 10, 30, 14), new Date(2026, 10, 30, 15), { id: 'b', title: 'Later' });
  const early = meeting(new Date(2026, 10, 30, 9), new Date(2026, 10, 30, 10), { id: 'a', title: 'Eerder' });
  const loadedRange = { from: new Date(2026, 10, 29), to: new Date(2026, 11, 2) };
  const out = scheduleDays({ days, today: new Date(2026, 10, 29, 12), events: [late, early], tasks: [], meetings: {}, slotCal: 'planner', loadedRange });
  assert.deepEqual(out.map((d) => d.day.getDate()), [29, 30]);
  assert.equal(out[0].items.length, 0);
  assert.deepEqual(out[1].items.map((b) => b.event.title), ['Eerder', 'Later']);
});

test('dropStart: rounds once, after taking off the grab point', () => {
  // 13:00 exactly under the pointer, a task from the list (no grab point).
  assert.equal(dropStart(13 * 61, 61, 0, 60), 780);
  // A block picked up 37 minutes below its start, dropped with the pointer at 14:44: starts 14:07 -> 14:00.
  assert.equal(dropStart((14 * 60 + 44) / 60 * 50, 50, 37, 90), 840);
  // Two roundings (pointer 14:52 -> 14:45, grab 37 -> 30) gave 14:15; one rounding of 14:15 gives the same,
  // but pointer 14:50 with grab 38: 14:12 -> 14:15, not 14:45 - 45 = 14:00.
  assert.equal(dropStart((14 * 60 + 50) / 60 * 50, 50, 38, 60), 855);
  // Kept inside the day.
  assert.equal(dropStart(-20, 50, 0, 60), 0);
  assert.equal(dropStart(24 * 50, 50, 0, 60), 1380);
});

test('snapTarget: only blocks of the same project that overlap or touch the drop', () => {
  const task = (key, projectId, start, end) => ({ type: 'task', id: `task:${key}`, task: { key, projectId }, start, end });
  const slot = (id, project, start, end) => ({ type: 'event', kind: 'slot', id, project, start, end, event: {} });
  const meeting = { type: 'event', kind: 'meeting', id: 'm', start: 780, end: 840, event: {} };
  const blocks = [task('a', 'p1', 780, 840), task('b', 'p2', 780, 840), meeting, task('c', 'p1', 1020, 1080), slot('s', 'Klantwerk', 600, 660)];
  const at = (start, end, extra = {}) => snapTarget(blocks, { projectId: 'p1', projectName: 'Klantwerk', start, end, ...extra });
  assert.equal(at(800, 860).id, 'task:a'); // overlaps a
  assert.equal(at(840, 900).id, 'task:a'); // touches a's end
  assert.equal(at(720, 780).id, 'task:a'); // touches a's start
  assert.equal(at(900, 960), null); // nothing of p1 there, the meeting and p2 don't count
  assert.equal(at(1000, 1060).id, 'task:c'); // the same project elsewhere in the day: only where it is dropped
  assert.equal(at(630, 690).id, 's'); // a slot of the project, by name
  assert.equal(at(800, 860, { selfKey: 'a' }), null); // a block doesn't snap onto itself
  assert.equal(snapTarget(blocks, { projectId: 'p2', projectName: 'Intern', start: 600, end: 660 }), null);
  // Most overlap wins.
  assert.equal(snapTarget([task('x', 'p1', 600, 660), task('y', 'p1', 650, 760)], { projectId: 'p1', start: 655, end: 715 }).id, 'task:y');
});

test('taskMinutes: own length, or the default hour', () => {
  assert.equal(taskMinutes({ ps: '2026-11-25T09:00:00+01:00', pe: '2026-11-25T10:30:00+01:00' }), 90);
  assert.equal(taskMinutes({ ps: '2026-11-25' }), 60);
  assert.equal(taskMinutes({}), 60);
});

test('slot description keeps each task\'s own length', () => {
  const d = slotDescription('Klantwerk', [{ title: 'Offerte', url: 'https://www.notion.so/a-' + '1'.repeat(32), minutes: 45 }, { title: 'Mail', url: 'https://app.clickup.com/t/abc' }]);
  assert.match(d, /1\. Offerte \(45 min\)/);
  assert.match(d, /2\. Mail\n/);
  const p = parseSlot(d);
  assert.deepEqual(p.items.map((x) => [x.title, x.minutes]), [['Offerte', 45], ['Mail', null]]);
  // A title that ends in brackets of its own stays whole.
  assert.equal(parseSlot('1. Plan (fase 2)\nhttps://app.clickup.com/t/x').items[0].title, 'Plan (fase 2)');
});

test('slotAfterLeave: shrinks by the task\'s length; one task left dissolves the slot', () => {
  const slot = { start: new Date('2026-12-04T09:00:00'), end: new Date('2026-12-04T11:30:00') };
  const items = [{ key: 'a', minutes: 60 }, { key: 'b', minutes: 45 }, { key: 'c', minutes: 45 }];
  const r = slotAfterLeave(slot, items, 'b');
  assert.equal(r.end.getHours() * 60 + r.end.getMinutes(), 10 * 60 + 45);
  assert.equal(r.dissolve, null);
  assert.deepEqual(r.items.map((x) => x.key), ['a', 'c']);
  const two = slotAfterLeave({ start: slot.start, end: new Date('2026-12-04T10:45:00') }, r.items, 'a');
  assert.equal(two.dissolve.key, 'c');
  assert.equal(two.dissolve.minutes, 45);
  // Unknown lengths: an equal share.
  const old = slotAfterLeave(slot, [{ key: 'a' }, { key: 'b' }, { key: 'c' }], 'a');
  assert.equal((old.end - slot.start) / 60000, 100);
});

test('nearestEventColor', () => {
  assert.equal(nearestEventColor('#D50000'), '11');
  assert.equal(nearestEventColor('#2D7FF9'), '7');
  assert.equal(nearestEventColor('#33B67A'), '2');
  assert.equal(nearestEventColor('nope'), null);
});

test('blockMenu offers only actions found nowhere else', async () => {
  const { blockMenu } = await import('./planning.js');
  assert.deepEqual(blockMenu({ kind: 'event', writable: true }), ['convert', 'clone']);
  assert.deepEqual(blockMenu({ kind: 'event', writable: false }), ['clone']);
  assert.deepEqual(blockMenu({ kind: 'event', writable: true, recurring: true }), ['clone']);
  assert.deepEqual(blockMenu({ kind: 'meeting', writable: true }), ['clone']);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: true, tasks: 2 }), ['split', 'fit']);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: true, tasks: 0 }), []);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: false, tasks: 2 }), []);
  assert.deepEqual(blockMenu({ kind: 'event', allDay: true, writable: true }), []);
});

test('slotSequence plans a slot\'s tasks one after another', async () => {
  const { slotSequence } = await import('./planning.js');
  const start = new Date('2026-12-03T09:00:00');
  const out = slotSequence(start, [{ key: 'a', minutes: 30 }, { key: 'b' }, { key: 'c', minutes: 45 }], 120);
  assert.deepEqual(out.map((x) => [x.key, x.start.toTimeString().slice(0, 5), x.end.toTimeString().slice(0, 5)]), [
    ['a', '09:00', '09:30'],
    ['b', '09:30', '10:10'],
    ['c', '10:10', '10:55'],
  ]);
});

test('defaultSlotProject picks the project named like the event, else the first', async () => {
  const { defaultSlotProject } = await import('./planning.js');
  const ps = [{ name: 'Alpha' }, { name: 'Beta' }];
  assert.equal(defaultSlotProject(ps, ' beta ').name, 'Beta');
  assert.equal(defaultSlotProject(ps, 'Lunch').name, 'Alpha');
  assert.equal(defaultSlotProject([], 'x'), null);
});

test('Planning items grow with their length up to a cap; all-day items are medium high', () => {
  assert.equal(scheduleItemHeight(0), 44);
  assert.equal(scheduleItemHeight(60), 61);
  assert.equal(scheduleItemHeight(120), 78);
  assert.equal(scheduleItemHeight(600), 112);
  assert.equal(scheduleItemHeight(null), 64);
  assert.ok(scheduleItemHeight(30) < scheduleItemHeight(90));
});

test('resizeEnd: snaps the dragged end, keeps a quarter and stops at midnight', () => {
  assert.equal(resizeEnd(540, 637), 630);
  assert.equal(resizeEnd(540, 638), 645);
  assert.equal(resizeEnd(540, 500), 555);
  assert.equal(resizeEnd(1380, 1500), 1440);
});

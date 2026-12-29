import { test } from 'node:test';
import assert from 'node:assert/strict';
import { offsetISO } from './dates.js';
import { fromGoogle } from './google.js';
import { gtasksApiId, isLate, checkMeetingLink, meetingLinkStep, planRange, taskTimes, dayBlocks, deadlineBuckets, hostsTasks, dropIntoList, eventsLoadedOn, scheduleDays, insertIndex, orderMeeting, placeInMeeting, keyFromUrl, layoutColumns, linkToMeeting, meetingTasks, minutesAt, dropStart, overMidnight, moveItem, snapTarget, taskMinutes, slotAfterLeave, nearestEventColor, parseSlot, stepItem, slotDescription, snapStart, taskKey, unlinkFromMeeting } from './planning.js';
import { dayPart, isLongTask, selection, withSlotNotes, keepTimeOnDay, openFirst, planDays, restoreLinks, slotTaskOpen, noEnd, plannedLabel, resizeEnd, scheduleItemHeight, isSlot, slotCalendars, projectSlotCal, slotTransparency, eventShown } from './planning.js';

const SLOT_PROJECTS = [{ id: 'pw', name: 'Werk', slotCal: 'planner' }];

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
  const html = 'Tijdslot van de Planner<br><br>Taken:<br>1. A<br><a href="https://app.clickup.com/t/9012345/86xyz"><b>li</b>nk</a><br>2. B<br>https://www.notion.so/1a2b3c4d-5e6f-7081-92a3-b4c5d6e7f809';
  const parsed = parseSlot(html, 'Klant X');
  assert.equal(parsed.project, 'Klant X');
  assert.deepEqual(parsed.keys, ['clickup:86xyz', notionTask.key]);
  assert.equal(keyFromUrl('https://example.com/1a2b3c4d5e6f708192a3b4c5d6e7f809'), null);
  // Google's own link holds the web id (its base64 is the API id); Planner's fallback link the API id (2026-12-20).
  assert.equal(keyFromUrl('https://tasks.google.com/task/Xk7_qR2mVb9cT4Lw?sa=6'), 'gtasks:WGs3X3FSMm1WYjljVDRMdw');
  assert.equal(keyFromUrl('https://tasks.google.com/task/nInvrfv6HeeEz0gb'), taskKey('gtasks', 'bkludnJmdjZIZWVFejBnYg'));
  assert.equal(keyFromUrl('https://tasks.google.com/task/WGs3X3FSMm1WYjljVDRMdw'), 'gtasks:WGs3X3FSMm1WYjljVDRMdw');
  assert.equal(gtasksApiId('bkludnJmdjZIZWVFejBnYg'), 'bkludnJmdjZIZWVFejBnYg');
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

test('meeting links: a task with its own time inside the event keeps it (Wim, 2026-12-20)', () => {
  const ev = meeting(new Date(2026, 11, 21, 10, 15), new Date(2026, 11, 21, 15, 30));
  const inside = { ...notionTask, ps: '2026-12-21T13:00:00+01:00', pe: '2026-12-21T14:00:00+01:00' };
  assert.deepEqual(checkMeetingLink(ev, inside), { action: 'keep' });
  const startOnly = { ...notionTask, ps: '2026-12-21T15:00:00+01:00', pe: null };
  assert.deepEqual(checkMeetingLink(ev, startOnly), { action: 'keep' });
  const over = { ...notionTask, ps: '2026-12-21T15:00:00+01:00', pe: '2026-12-21T16:00:00+01:00' };
  assert.deepEqual(checkMeetingLink(ev, over), { action: 'move', ps: '2026-12-21T10:15:00+01:00', pe: '2026-12-21T15:30:00+01:00' });
});

test('meeting links: a task whose planning was taken away is not planned back at the meeting (#244)', () => {
  const ev = meeting(new Date(2026, 11, 10, 14), new Date(2026, 11, 10, 16));
  const loose = { ...notionTask, ps: null, pe: null };
  assert.deepEqual(checkMeetingLink(ev, loose), { action: 'keep' });
  assert.deepEqual(checkMeetingLink(null, loose), { action: 'drop' });
  assert.deepEqual(meetingTasks({ [loose.key]: { cal: 'work', ev: 'ev1' } }, ev, { [loose.key]: loose }), []);
});

test('tasks inside a meeting: planning start, then title; an unlinked task at the same time stays loose', () => {
  const ev = meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 12));
  const a = { ...notionTask, title: 'Zeta', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const b = { ...clickTask, title: 'Alfa', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const c = { key: 'notion:ffffffffffffffffffffffffffffffff', src: 'notion', title: 'Los', ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T11:00:00+01:00' };
  const meetings = { [a.key]: { cal: 'work', ev: 'ev1' }, [b.key]: { cal: 'work', ev: 'ev1' } };
  assert.deepEqual(meetingTasks(meetings, ev, { [a.key]: a, [b.key]: b }).map((t) => t.title), ['Alfa', 'Zeta']);
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [ev], tasks: [a, b, c], meetings, projects: SLOT_PROJECTS });
  assert.deepEqual(timed.map((x) => x.type), ['event', 'task']);
  assert.equal(timed[1].task.title, 'Los');
  assert.equal(timed[0].cols, 2);
});

test('every timed event hosts tasks, not only meetings; the meeting look stays for events with guests', () => {
  const plain = meeting(new Date(2026, 10, 30, 10), new Date(2026, 10, 30, 12), { hasGuests: false });
  const task = { ...notionTask, ps: '2026-11-30T10:00:00+01:00', pe: '2026-11-30T12:00:00+01:00' };
  const meetings = { [task.key]: { cal: 'work', ev: 'ev1' } };
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [plain], tasks: [task], meetings, projects: SLOT_PROJECTS });
  assert.equal(timed.length, 1);
  assert.equal(timed[0].kind, 'event');
  assert.deepEqual(timed[0].tasks.map((x) => x.key), [task.key]);
  assert.equal(hostsTasks(plain, SLOT_PROJECTS), true);
  assert.equal(hostsTasks({ ...plain, allDay: true }, SLOT_PROJECTS), false);
  assert.equal(hostsTasks({ ...plain, allDay: true, hasGuests: true }, SLOT_PROJECTS), false, 'as on the phone');
  assert.equal(checkMeetingLink({ ...plain, allDay: true, hasGuests: true }, task).action, 'drop');
  assert.equal(hostsTasks({ ...plain, calId: 'planner', description: slotDescription('Werk', []) }, SLOT_PROJECTS), false);
});

test('a slot is an event in a project\'s slot calendar that Planner wrote as a slot or that is named after a project there', () => {
  const ev = { id: 'e', calId: 'shared', title: 'Overleg', start: new Date(2026, 10, 30, 10), end: new Date(2026, 10, 30, 11), allDay: false, hasGuests: false, description: '' };
  const projects = [{ id: 'a', name: 'Werk', slotCal: 'shared' }, { id: 'b', name: 'Thuis', slotCal: 'shared' }, { id: 'c', name: 'Club', slotCal: null }];
  // An ordinary event in a calendar that also holds slots stays an event.
  assert.equal(isSlot(ev, projects), false);
  assert.equal(isSlot({ ...ev, description: slotDescription('Thuis', []) }, projects), true);
  assert.equal(isSlot({ ...ev, title: ' thuis ' }, projects), true);
  // Only in a calendar some project keeps its slots in.
  assert.equal(isSlot({ ...ev, calId: 'other', description: slotDescription('Werk', []) }, projects), false);
  assert.equal(isSlot({ ...ev, calId: 'other', title: 'Club' }, projects), false);
  // A slot saved in a calendar of its own: Planner's header and the id of a project that exists.
  assert.equal(isSlot({ ...ev, calId: 'other', projectId: 'a', description: slotDescription('Werk', []) }, projects), true);
  assert.equal(isSlot({ ...ev, calId: 'other', projectId: 'gone', description: slotDescription('Werk', []) }, projects), false);
  assert.equal(isSlot({ ...ev, calId: 'other', projectId: 'a' }, projects), false);
  assert.equal(isSlot({ ...ev, calId: 'other', projectId: 'a', hasGuests: true, description: slotDescription('Werk', []) }, projects), false);
  // Never with guests, all day or without projects.
  assert.equal(isSlot({ ...ev, title: 'Werk', hasGuests: true }, projects), false);
  assert.equal(isSlot({ ...ev, title: 'Werk', allDay: true }, projects), false);
  assert.equal(isSlot({ ...ev, title: 'Werk' }, []), false);
  assert.deepEqual([...slotCalendars(projects)], ['shared']);
  assert.equal(projectSlotCal(projects, 'b'), 'shared');
  assert.equal(projectSlotCal(projects, 'c'), null);
  assert.equal(slotTransparency({ slotFree: true }), 'transparent');
  assert.equal(slotTransparency({ slotFree: false }), 'opaque');
  assert.equal(slotTransparency(null), 'opaque');
});

test('slots hold their tasks; tasks in a slot are not drawn twice', () => {
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 10, 30, 13), end: new Date(2026, 10, 30, 15), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask]) };
  const task = { ...notionTask, ps: '2026-11-30T13:00:00+01:00', pe: '2026-11-30T15:00:00+01:00' };
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [slot], tasks: [task], meetings: {}, projects: SLOT_PROJECTS });
  assert.equal(timed.length, 1);
  assert.equal(timed[0].kind, 'slot');
  assert.equal(timed[0].tasks[0].title, 'Offerte');
  assert.equal(timed[0].start, 780);
});

test('a completed task leaves the slot in the calendar but stays in its description (Wim, 2026-12-11)', () => {
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 10, 30, 13), end: new Date(2026, 10, 30, 15), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask, clickTask]) };
  const plan = { ps: '2026-11-30T13:00:00+01:00', pe: '2026-11-30T15:00:00+01:00' };
  const done = { ...notionTask, ...plan, done: true };
  const open = { ...clickTask, ...plan };
  const { timed, allDay } = dayBlocks({ day: new Date(2026, 10, 30), events: [slot], tasks: [done, open], meetings: {}, projects: SLOT_PROJECTS });
  assert.equal(timed.length, 1);
  assert.deepEqual(timed[0].tasks.map((x) => x.key), [clickTask.key]);
  assert.equal(allDay.length, 0);
  // One Planner no longer has among the open tasks (done, after a reload) is not drawn either.
  const later = dayBlocks({ day: new Date(2026, 10, 30), events: [slot], tasks: [open], meetings: {}, projects: SLOT_PROJECTS });
  assert.deepEqual(later.timed[0].tasks.map((x) => x.key), [clickTask.key]);
  assert.equal(later.timed.length, 1);
});

test('slotTaskOpen and openFirst: open tasks first, the completed ones after, each in its order', () => {
  assert.equal(slotTaskOpen({ key: 'a' }), true);
  assert.equal(slotTaskOpen({ key: 'a', done: true }), false);
  assert.equal(slotTaskOpen(null), false);
  assert.equal(slotTaskOpen(undefined), false);
  const items = [{ key: 'a', done: true }, { key: 'b' }, { key: 'c', done: true }, { key: 'd' }];
  assert.deepEqual(openFirst(items, (x) => !x.done).map((x) => x.key), ['b', 'd', 'a', 'c']);
  assert.deepEqual(openFirst([], () => true), []);
});

test('planned tasks wait for the events of their day, so a task in a slot never shows loose first', () => {
  const day = new Date(2026, 10, 30);
  const loaded = { from: new Date(2026, 10, 29), to: new Date(2026, 11, 1) };
  assert.equal(eventsLoadedOn(day, loaded), true);
  assert.equal(eventsLoadedOn(new Date(2026, 11, 1), loaded), false);
  assert.equal(eventsLoadedOn(day, null), false);
  assert.equal(eventsLoadedOn(day, undefined), true);
  const task = { ...notionTask, ps: '2026-11-30T13:00:00+01:00', pe: '2026-11-30T15:00:00+01:00' };
  assert.equal(dayBlocks({ day, events: [], tasks: [task], meetings: {}, projects: SLOT_PROJECTS, loadedRange: null }).timed.length, 0);
  assert.equal(dayBlocks({ day, events: [], tasks: [task], meetings: {}, projects: SLOT_PROJECTS, loadedRange: loaded }).timed.length, 1);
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
  assert.deepEqual(b[1].tasks.map((t) => t.key), ['todayPlanned', 'today']);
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
  const ps = '2026-12-01T09:00:00+01:00';
  const pe = '2026-12-01T10:00:00+01:00';
  const byKey = { 'n:a': { key: 'n:a', title: 'A', ps, pe }, 'n:b': { key: 'n:b', title: 'B', ps, pe }, 'n:c': { key: 'n:c', title: 'C', ps, pe }, 'n:x': { key: 'n:x', title: 'X', ps, pe } };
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
  const out = scheduleDays({ days, today: new Date(2026, 10, 29, 12), events: [late, early], tasks: [], meetings: {}, projects: SLOT_PROJECTS, loadedRange });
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
  // 22:00 to 6:00, picked up at 23:00 and put back: it stays where it was, and so does its part after midnight.
  assert.equal(dropStart(23 * 50, 50, 60, 480, { overMidnight: true }), 1320);
  assert.equal(dropStart(3 * 50, 50, 300, 480, { overMidnight: true }), -120);
  assert.equal(dropStart(0, 50, 479, 480, { overMidnight: true }), -465, 'a quarter of an hour stays on the day');
  assert.equal(overMidnight(new Date(2026, 11, 21, 22), new Date(2026, 11, 22, 6)), true);
  assert.equal(overMidnight(new Date(2026, 11, 21, 22), new Date(2026, 11, 22)), false);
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
  // Without a time slot calendar for the project two tasks make no slot; an existing slot still takes it.
  assert.equal(at(800, 860, { newSlot: false }), null);
  assert.equal(at(630, 690, { newSlot: false }).id, 's');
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

test('slotAfterLeave: the slot keeps its length; one task left dissolves the slot', () => {
  const slot = { start: new Date('2026-12-04T09:00:00'), end: new Date('2026-12-04T11:30:00') };
  const items = [{ key: 'a', minutes: 60 }, { key: 'b', minutes: 45 }, { key: 'c', minutes: 45 }];
  const r = slotAfterLeave(slot, items, 'b');
  assert.equal(r.end.getTime(), slot.end.getTime());
  assert.equal(r.dissolve, null);
  assert.deepEqual(r.items.map((x) => x.key), ['a', 'c']);
  const two = slotAfterLeave(slot, r.items, 'a');
  assert.equal(two.end.getTime(), slot.end.getTime());
  assert.equal(two.dissolve.key, 'c');
  assert.equal(two.dissolve.minutes, 45);
  // Unknown length: the remaining task takes the slot's length.
  const old = slotAfterLeave(slot, [{ key: 'a' }, { key: 'b' }], 'a');
  assert.equal(old.dissolve.minutes, 150);
  // A task that is not in the slot changes nothing.
  assert.equal(slotAfterLeave(slot, items, 'x').items, items);
});

test('nearestEventColor', () => {
  assert.equal(nearestEventColor('#D50000'), '11');
  assert.equal(nearestEventColor('#2D7FF9'), '7');
  assert.equal(nearestEventColor('#33B67A'), '2');
  assert.equal(nearestEventColor('nope'), null);
});

test('blockMenu offers only a slot\'s split and fit (no Omzetten/Kopiëren als projecttijd, Wim 2026-12-17)', async () => {
  const { blockMenu } = await import('./planning.js');
  assert.deepEqual(blockMenu({ kind: 'event', writable: true }), []);
  assert.deepEqual(blockMenu({ kind: 'meeting', writable: true }), []);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: true, tasks: 2 }), ['split', 'fit']);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: true, tasks: 0 }), []);
  assert.deepEqual(blockMenu({ kind: 'slot', writable: false, tasks: 2 }), []);
  assert.deepEqual(blockMenu({ kind: 'slot', allDay: true, writable: true, tasks: 2 }), []);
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


test('Planning items grow with their length up to a cap; all-day items are medium high', () => {
  assert.equal(scheduleItemHeight(0), 44);
  assert.equal(scheduleItemHeight(60), 61);
  assert.equal(scheduleItemHeight(120), 78);
  assert.equal(scheduleItemHeight(600), 112);
  assert.equal(scheduleItemHeight(null), 36);
  assert.ok(scheduleItemHeight(30) < scheduleItemHeight(90));
});

test('resizeEnd: snaps the dragged end, keeps a quarter and stops at midnight', () => {
  assert.equal(resizeEnd(540, 637), 630);
  assert.equal(resizeEnd(540, 638), 645);
  assert.equal(resizeEnd(540, 500), 555);
  assert.equal(resizeEnd(1380, 1500), 1440);
});

test('a block that started on an earlier day is drawn from midnight to its end', () => {
  const ev = { id: 'e', calId: 'c', title: 'Nacht', start: new Date(2026, 10, 30, 22, 0), end: new Date(2026, 11, 1, 1, 0), allDay: false, hasGuests: false, description: '' };
  const tue = dayBlocks({ day: new Date(2026, 11, 1), events: [ev], tasks: [], meetings: {}, projects: SLOT_PROJECTS }).timed[0];
  assert.deepEqual([tue.start, tue.end], [0, 60]);
  const mon = dayBlocks({ day: new Date(2026, 10, 30), events: [ev], tasks: [], meetings: {}, projects: SLOT_PROJECTS }).timed[0];
  assert.deepEqual([mon.start, mon.end], [1320, 1440]);
  // Ending just after midnight: at least 15 minutes from midnight, not from the start's clock time.
  const short = { ...ev, end: new Date(2026, 11, 1, 0, 5) };
  const b = dayBlocks({ day: new Date(2026, 11, 1), events: [short], tasks: [], meetings: {}, projects: SLOT_PROJECTS }).timed[0];
  assert.deepEqual([b.start, b.end], [0, 15]);
  // A short block inside one day keeps its 15 minutes from its own start.
  const tiny = { ...ev, start: new Date(2026, 11, 1, 9, 0), end: new Date(2026, 11, 1, 9, 5) };
  const c = dayBlocks({ day: new Date(2026, 11, 1), events: [tiny], tasks: [], meetings: {}, projects: SLOT_PROJECTS }).timed[0];
  assert.deepEqual([c.start, c.end], [540, 555]);
});

test('a whole-day plan with a last day (`pe`, as Android writes it) covers every day', () => {
  const tt = taskTimes({ ps: '2026-12-01', pe: '2026-12-03' });
  assert.equal(tt.allDay, true);
  assert.deepEqual([tt.start, tt.end], [new Date(2026, 11, 1), new Date(2026, 11, 4)]);
  assert.deepEqual(taskTimes({ ps: '2026-12-01', pe: null }).end, new Date(2026, 11, 2));
  assert.deepEqual(taskTimes({ ps: '2026-12-01', pe: '2026-11-20' }).end, new Date(2026, 11, 2), 'a last day before the first is ignored');
  assert.deepEqual(taskTimes({ ps: '2026-12-01', pe: '2026-12-01T10:00:00+01:00' }).end, new Date(2026, 11, 2), 'a moment is no last day');
  const task = { key: 'notion:x', projectId: 'p', ps: '2026-12-01', pe: '2026-12-03' };
  for (const [day, n] of [[30, 0], [1, 1], [2, 1], [3, 1], [4, 0]]) {
    const date = day === 30 ? new Date(2026, 10, 30) : new Date(2026, 11, day);
    assert.equal(dayBlocks({ day: date, events: [], tasks: [task], meetings: {}, projects: SLOT_PROJECTS }).allDay.length, n, `day ${day}`);
  }
});

test('planRange writes the last day of a whole-day range, and none for one day', () => {
  assert.deepEqual(planRange(new Date(2026, 11, 1), null, true), { ps: '2026-12-01', pe: null });
  assert.deepEqual(planRange(new Date(2026, 11, 1), new Date(2026, 11, 2), true), { ps: '2026-12-01', pe: null });
  assert.deepEqual(planRange(new Date(2026, 11, 1), new Date(2026, 11, 4), true), { ps: '2026-12-01', pe: '2026-12-03' });
  assert.deepEqual(planRange(new Date(2026, 11, 1, 9), new Date(2026, 11, 1, 10)), { ps: '2026-12-01T09:00:00+01:00', pe: '2026-12-01T10:00:00+01:00' });
  // What is read is written back unchanged.
  const tt = taskTimes({ ps: '2026-12-01', pe: '2026-12-03' });
  assert.deepEqual(planRange(tt.start, tt.end, true), { ps: '2026-12-01', pe: '2026-12-03' });
});

test('a meeting that became all day lets its tasks go, planned or not, as on the phone', () => {
  const ev = { id: 'm', calId: 'c', start: new Date(2026, 11, 1), end: new Date(2026, 11, 4), allDay: true, hasGuests: true };
  assert.deepEqual(checkMeetingLink(ev, { ps: '2026-12-01', pe: '2026-12-03' }), { action: 'drop' });
  assert.deepEqual(checkMeetingLink(ev, { ps: '2026-12-01T10:00:00+01:00', pe: null }), { action: 'drop' });
  assert.deepEqual(checkMeetingLink(ev, { ps: null, pe: null }), { action: 'drop' });
});

test('a meeting link is skipped while its calendar is not loaded, and only then', () => {
  const events = [{ id: 'e1', calId: 'main@x.be' }];
  const calendars = [{ id: 'main@x.be', acct: 'main' }, { id: 'werk@y.be', acct: 'a0123456789' }];
  assert.deepEqual(meetingLinkStep({ cal: 'main@x.be', ev: 'e1' }, { events, calendars }), { action: 'check', event: events[0] });
  assert.deepEqual(meetingLinkStep({ cal: 'main@x.be', ev: 'far' }, { events, calendars }), { action: 'fetch' });
  assert.deepEqual(meetingLinkStep({ cal: 'werk@y.be', ev: 'e9' }, { events, calendars }), { action: 'fetch' });
  // The extra account's calendars did not load (expired, disconnected here, or the list failed).
  assert.deepEqual(meetingLinkStep({ cal: 'werk@y.be', ev: 'e9' }, { events, calendars: calendars.slice(0, 1) }), { action: 'skip' });
  assert.deepEqual(meetingLinkStep({ cal: 'main@x.be', ev: 'far' }, { events, calendars: [] }), { action: 'skip' });
  assert.deepEqual(meetingLinkStep({ cal: 'main@x.be', ev: 'far' }, { events, calendars, eventErrors: { 'main@x.be': 'HTTP 500' } }), { action: 'skip' });
  assert.deepEqual(meetingLinkStep(null, { events, calendars }), { action: 'skip' });
});

test('task links: Notion on notion.so, notion.site and notion.com, with or without dashes; ClickUp ids with - and _', () => {
  const dashed = '1a2b3c4d-5e6f-7081-92a3-b4c5d6e7f809';
  for (const host of ['www.notion.so', 'team.notion.site', 'www.notion.com', 'app.notion.com']) {
    assert.equal(keyFromUrl(`https://${host}/Offerte-${NID}`), notionTask.key, host);
    assert.equal(keyFromUrl(`https://${host}/${dashed}?pvs=4`), notionTask.key, host);
  }
  assert.equal(keyFromUrl(`https://www.notion.com/p/${NID.toUpperCase()}`), notionTask.key);
  assert.equal(keyFromUrl(`https://notion.example.com/${NID}`), null);
  assert.equal(keyFromUrl('https://app.clickup.com/t/86a-b_C9'), 'clickup:86a-b_C9');
  assert.equal(keyFromUrl('https://app.clickup.com/t/9012345/DEV-123'), 'clickup:DEV-123');
  assert.deepEqual(parseSlot(`1. A\nhttps://www.notion.com/A-${NID}\n2. B\nhttps://app.clickup.com/t/DEV-123`).keys, [notionTask.key, 'clickup:DEV-123']);
});

test('slot description: no "Project:" line without a project, no "Taken:" without tasks; old text still reads', () => {
  assert.equal(slotDescription('', [clickTask]), 'Tijdslot van de Planner\n\nTaken:\n1. Bug\nhttps://app.clickup.com/t/86abc');
  assert.equal(slotDescription('Werk', []), 'Tijdslot van de Planner\nProject: Werk\n');
  assert.equal(slotDescription(null, []), 'Tijdslot van de Planner\n');
  assert.equal(slotDescription('  ', []), 'Tijdslot van de Planner\n');
  assert.equal(parseSlot(slotDescription('', [clickTask]), 'Titel').project, 'Titel');
  assert.deepEqual(parseSlot(slotDescription('', [clickTask])).keys, [clickTask.key]);
  assert.deepEqual(parseSlot(slotDescription('Werk', [])), { project: 'Werk', keys: [], items: [] });
  // Text written before: empty "Project:" and "Taken:" lines.
  const old = parseSlot('Tijdslot van de Planner\nProject: \n\nTaken:', 'Titel');
  assert.deepEqual([old.project, old.keys], ['Titel', []]);
  const oldFull = parseSlot('Tijdslot van de Planner\nProject: Werk\n\nTaken:\n1. Bug\nhttps://app.clickup.com/t/86abc', 'Titel');
  assert.deepEqual([oldFull.project, oldFull.keys], ['Werk', [clickTask.key]]);
});

test('slotAfterLeave: a slot shorter than 15 minutes never grows', () => {
  const slot = { start: new Date('2026-12-04T09:00:00'), end: new Date('2026-12-04T09:10:00') };
  const r = slotAfterLeave(slot, [{ key: 'a', minutes: 30 }, { key: 'b', minutes: 30 }, { key: 'c' }], 'a');
  assert.equal(r.end.getTime(), slot.end.getTime());
  const exact = slotAfterLeave({ start: slot.start, end: new Date('2026-12-04T09:15:00') }, [{ key: 'a', minutes: 30 }, { key: 'b' }, { key: 'c' }], 'a');
  assert.equal((exact.end - slot.start) / 60000, 15);
});

test('snapTarget: a slot is matched by its project id, by name only without one', () => {
  const slot = (id, project, projectId) => ({ type: 'event', kind: 'slot', id, project, projectId, start: 600, end: 660, event: {} });
  const drop = { start: 630, end: 690 };
  // Two projects with the same name: only the slot of the task's own project takes it.
  assert.equal(snapTarget([slot('other', 'Werk', 'p2')], { projectId: 'p1', projectName: 'Werk', ...drop }), null);
  assert.equal(snapTarget([slot('other', 'Werk', 'p2'), slot('mine', 'Werk', 'p1')], { projectId: 'p1', projectName: 'Werk', ...drop }).id, 'mine');
  // The id wins over a name that differs (the slot's title was edited by hand).
  assert.equal(snapTarget([slot('mine', 'Iets anders', 'p1')], { projectId: 'p1', projectName: 'Werk', ...drop }).id, 'mine');
  assert.equal(snapTarget([slot('byName', ' werk ', null)], { projectId: 'p1', projectName: 'Werk', ...drop }).id, 'byName');
  assert.equal(snapTarget([slot('byName', 'Intern', null)], { projectId: 'p1', projectName: 'Werk', ...drop }), null);
});

test('dayBlocks gives a slot its project id from the settings, by name', () => {
  const slot = { id: 's1', calId: 'planner', title: 'x', start: new Date(2026, 10, 30, 13), end: new Date(2026, 10, 30, 15), allDay: false, hasGuests: false, description: slotDescription(' WERK', []) };
  const projects = [{ id: 'p1', name: 'Intern', slotCal: 'planner' }, { id: 'p2', name: 'Werk ', slotCal: null }];
  const args = { day: new Date(2026, 10, 30), events: [slot], tasks: [], meetings: {} };
  assert.equal(dayBlocks({ ...args, projects }).timed[0].projectId, 'p2');
  assert.equal(dayBlocks({ ...args, projects: [{ id: 'p1', name: 'Intern', slotCal: 'planner' }] }).timed[0].projectId, null);
});

test('deadline buckets: within a bucket by deadline, then project order, then title', () => {
  const today = new Date(2026, 10, 4);
  const tasks = [
    { key: 'd', title: 'Zeta', projectId: 'p1', deadline: '2026-11-04' },
    { key: 'c', title: 'alfa', projectId: 'p2', deadline: '2026-11-04' },
    { key: 'b', title: 'Beta', projectId: 'p2', deadline: '2026-11-04' },
    { key: 'e', title: 'Unknown project', projectId: 'px', deadline: '2026-11-04' },
    { key: 'a', title: 'Later vandaag', projectId: 'p1', deadline: '2026-11-04T15:00:00+01:00' },
    { key: 'f', title: 'Vroeg vandaag', projectId: 'p2', deadline: '2026-11-04T08:00:00+01:00' },
  ];
  const keys = (order) => deadlineBuckets(tasks, today, 1, order)[0].tasks.map((t) => t.key);
  assert.deepEqual(keys(['p1', 'p2']), ['d', 'c', 'b', 'e', 'f', 'a']);
  assert.deepEqual(keys(['p2', 'p1']), ['c', 'b', 'd', 'e', 'f', 'a']);
  // Without an order: deadline, then title.
  assert.deepEqual(keys(), ['c', 'b', 'e', 'd', 'f', 'a']);
});

test('Zonder deadline: planned tasks first by their planning, then the unplanned ones', () => {
  const today = new Date(2026, 11, 6);
  const tasks = [
    { key: 'open-b', title: 'Beta', projectId: 'p1' },
    { key: 'dec9-10', title: 'Zeta', projectId: 'p1', ps: '2026-12-09T10:00:00+01:00' },
    { key: 'open-a', title: 'Alfa', projectId: 'p1' },
    { key: 'dec8', title: 'Omega', projectId: 'p2', ps: '2026-12-08' },
    { key: 'dec9-whole', title: 'Gamma', projectId: 'p1', ps: '2026-12-09' },
    { key: 'dec7-15', title: 'Delta', projectId: 'p2', ps: '2026-12-07T15:00:00+01:00' },
  ];
  const none = deadlineBuckets(tasks, today, 1, ['p1', 'p2']).find((b) => b.kind === 'none');
  assert.deepEqual(none.tasks.map((t) => t.key), ['dec7-15', 'dec8', 'dec9-whole', 'dec9-10', 'open-a', 'open-b']);
  assert.deepEqual(none.planned.map((t) => t.key), ['dec7-15', 'dec8', 'dec9-whole', 'dec9-10']);
});

test('a task with a start and no end takes half an hour of room in the day grid, one row high', () => {
  const day = new Date(2026, 11, 4);
  const clickup = { key: 'clickup:1', title: 'Factuur', planWhere: 'service', ps: '2026-12-04T11:30:00+01:00', pe: '2026-12-04T12:30:00+01:00' };
  const notion = { key: 'notion:2', title: 'Jan bellen', planWhere: 'notion', ps: '2026-12-04T12:00:00+01:00', pe: null };
  const timed = { key: 'notion:3', title: 'Offerte', planWhere: 'notion', ps: '2026-12-04T14:00:00+01:00', pe: '2026-12-04T15:00:00+01:00' };
  const lunch = { id: 'l', calId: 'c', title: 'Lunch', start: new Date(2026, 11, 4, 12, 30), end: new Date(2026, 11, 4, 13, 30), allDay: false };
  const out = dayBlocks({ day, events: [lunch], tasks: [clickup, notion, timed], meetings: {}, projects: SLOT_PROJECTS }).timed;
  const by = (k) => out.find((b) => b.id === k);
  assert.deepEqual([by('task:clickup:1').start, by('task:clickup:1').end, by('task:clickup:1').noEnd], [690, 720, true]);
  assert.deepEqual([by('task:notion:2').start, by('task:notion:2').end, by('task:notion:2').noEnd], [720, 750, true]);
  assert.equal(by('task:notion:3').end, 900);
  assert.equal(by('task:notion:3').noEnd, undefined);
  // They stand under each other and under the lunch, not beside it.
  assert.ok(out.every((b) => b.cols === 1));
});

test('noEnd: a moment without an end, never a whole day or a planning with an end', () => {
  assert.equal(noEnd({ planWhere: 'service', ps: '2026-12-04T11:30:00+01:00', pe: '2026-12-04T12:30:00+01:00' }), true);
  assert.equal(noEnd({ planWhere: 'notion', ps: '2026-12-04T11:30:00+01:00' }), true);
  assert.equal(noEnd({ planWhere: 'notion', ps: '2026-12-04T11:30:00+01:00', pe: '2026-12-04T12:00:00+01:00' }), false);
  assert.equal(noEnd({ planWhere: 'service', ps: '2026-12-04' }), false);
  assert.equal(noEnd({ planWhere: 'planner', ps: null }), false);
});

test('isLate: a day once it is over, a deadline with a time once that moment passed', () => {
  const now = new Date(2026, 11, 5, 14, 0);
  assert.equal(isLate({ deadline: '2026-12-04' }, now), true);
  assert.equal(isLate({ deadline: '2026-12-05' }, now), false);
  assert.equal(isLate({ deadline: offsetISO(new Date(2026, 11, 5, 13, 0)) }, now), true);
  assert.equal(isLate({ deadline: offsetISO(new Date(2026, 11, 5, 15, 0)) }, now), false);
  assert.equal(isLate({ deadline: '2026-12-04', done: true }, now), false);
  assert.equal(isLate({ deadline: null }, now), false);
});

test('plannedLabel: day with start and end, only a start without an end, only the day for a whole day', () => {
  const date = (d) => `${d.getDate()}/${d.getMonth() + 1}`;
  const time = (d) => `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  const s = offsetISO(new Date(2026, 11, 5, 10, 0));
  const e = offsetISO(new Date(2026, 11, 5, 11, 30));
  assert.equal(plannedLabel({ ps: s, pe: e }, date, time), '5/12 10:00–11:30');
  assert.equal(plannedLabel({ ps: s, pe: null }, date, time), '5/12 10:00');
  assert.equal(plannedLabel({ ps: s, pe: e, planWhere: 'service' }, date, time), '5/12 10:00');
  assert.equal(plannedLabel({ ps: '2026-12-05' }, date, time), '5/12');
  assert.equal(plannedLabel({ ps: null }, date, time), '');
});

test('chipLayout: a short slot still shows all its tasks', async () => {
  const { chipLayout } = await import('./planning.js');
  // 2 hours at 48 px an hour: the title and both tasks one per line.
  assert.deepEqual(chipLayout(96, 2), { header: 0, rows: [1, 1] });
  // 1 hour: one line under the title, so both tasks share it.
  assert.deepEqual(chipLayout(48, 2), { header: 0, rows: [2] });
  // As many lines as tasks: one per line.
  assert.deepEqual(chipLayout(56, 2), { header: 0, rows: [1, 1] });
  // More tasks than lines: the first lines take one more.
  assert.deepEqual(chipLayout(56, 5), { header: 0, rows: [3, 2] });
  // Half an hour: the tasks share the title's line.
  assert.deepEqual(chipLayout(24, 3), { header: 3, rows: [] });
  assert.deepEqual(chipLayout(24, 0), { header: 0, rows: [] });
  assert.deepEqual(chipLayout(48, 0), { header: 0, rows: [] });
});

test('titleLines: a title takes the lines that fit, never half a line', async () => {
  const { titleLines } = await import('./planning.js');
  assert.equal(titleLines(22), 1); // half an hour at 48 px an hour
  assert.equal(titleLines(46), 2); // an hour
  assert.equal(titleLines(94), 5); // two hours
  assert.equal(titleLines(4), 1);
});

test('insertIndex: chips side by side count by their middle', () => {
  const rows = [{ top: 10, height: 16, left: 0, width: 50 }, { top: 10, height: 16, left: 50, width: 50 }, { top: 30, height: 16, left: 0, width: 100 }];
  assert.equal(insertIndex(15, rows, 10), 0);
  assert.equal(insertIndex(15, rows, 40), 1);
  assert.equal(insertIndex(15, rows, 90), 2);
  assert.equal(insertIndex(5, rows, 90), 0);
  assert.equal(insertIndex(50, rows, 10), 3);
});

test('open tasks planned before today come to today, first in the all-day row (Wim, 2026-12-08)', async () => {
  const { plannedPast, overdueTasks } = await import('./planning.js');
  const today = new Date(2026, 11, 8, 14, 5);
  const loose = { ...notionTask, key: 'notion:a', title: 'Offerte', ps: '2026-12-07T10:00:00+01:00', pe: '2026-12-07T11:00:00+01:00' };
  const older = { ...notionTask, key: 'notion:b', title: 'Factuur', ps: '2026-12-04' };
  const inSlot = { ...notionTask, key: notionTask.key, title: 'Logo', ps: '2026-12-07T14:00:00+01:00', pe: '2026-12-07T16:00:00+01:00' };
  const done = { ...loose, key: 'notion:c', done: true };
  const thisMorning = { ...notionTask, key: 'notion:d', title: 'Vanochtend', ps: '2026-12-08T09:00:00+01:00', pe: '2026-12-08T10:00:00+01:00' };
  const tasks = [loose, older, inSlot, done, thisMorning];
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 11, 7, 14), end: new Date(2026, 11, 7, 16), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask]) };

  assert.equal(plannedPast(loose, today), true);
  assert.equal(plannedPast(thisMorning, today), false, 'planned earlier today: stays at its time');
  assert.equal(plannedPast(done, today), false);
  assert.equal(plannedPast({ ...notionTask, ps: null }, today), false);
  // A whole-day plan over several days counts until its last day is over.
  assert.equal(plannedPast({ ...older, ps: '2026-12-07', pe: '2026-12-08' }, today), false);

  assert.deepEqual(overdueTasks(tasks, today).map((x) => x.title), ['Factuur', 'Offerte', 'Logo']);

  const data = { events: [slot], tasks, meetings: {}, projects: SLOT_PROJECTS, today };
  const now = dayBlocks({ day: new Date(2026, 11, 8), ...data });
  assert.deepEqual(now.allDay.map((b) => [b.task.title, b.overdue]), [['Factuur', true], ['Offerte', true], ['Logo', true]]);
  assert.deepEqual(now.timed.map((b) => b.task.title), ['Vanochtend']);
  // On their old day they stay too, loose and in the slot (Wim, 2026-12-12).
  const old = dayBlocks({ day: new Date(2026, 11, 7), ...data });
  assert.deepEqual(old.timed.map((b) => b.kind || b.task.title), ['Offerte', 'slot']);
  assert.deepEqual(old.timed[1].tasks.map((x) => x.title), ['Logo']);
  assert.ok(old.timed.every((b) => !b.overdue));
  // Planning shows them on today too.
  const list = scheduleDays({ days: [new Date(2026, 11, 7), new Date(2026, 11, 8)], ...data });
  assert.equal(list[1].items[0].overdue, true);
});

test('an open task from an earlier day is a separate item on today, never one bar over the days (Wim, 2026-12-22)', async () => {
  const { weekLayout } = await import('./monthCells.js');
  const today = new Date(2026, 11, 10, 14, 5);
  const week = [7, 8, 9, 10, 11].map((d) => new Date(2026, 11, d));
  const row = (ps, pe = null) => {
    const tasks = [{ ...notionTask, key: 'notion:a', title: 'Maaltijdbox', ps, pe }];
    const days = week.map((day) => dayBlocks({ day, events: [], tasks, meetings: {}, today }));
    const { bars } = weekLayout(days.map((d) => [...d.allDay, ...d.timed]), Infinity, (b) => b.id);
    return bars.map((b) => [b.first, b.last, !!b.item.overdue]).sort((a, b) => a[0] - b[0]);
  };
  // On its own day and on today, nothing on the days between.
  assert.deepEqual(row('2026-12-09'), [[2, 2, false], [3, 3, true]], 'yesterday');
  assert.deepEqual(row('2026-12-07'), [[0, 0, false], [3, 3, true]], 'days ago');
  assert.deepEqual(row('2026-12-07T10:00:00+01:00', '2026-12-07T11:00:00+01:00'), [[0, 0, false], [3, 3, true]], 'at a time');
  // Planned over two days: those stay one bar.
  assert.deepEqual(row('2026-12-08', '2026-12-09'), [[1, 2, false], [3, 3, true]], 'over two days');
});

test('a past planned task with a deadline stays on its own day and does not come to today (Wim, 2026-12-12)', async () => {
  const { carriesOver, overdueTasks } = await import('./planning.js');
  const today = new Date(2026, 11, 8, 14, 5);
  const planOnly = { ...notionTask, key: 'notion:a', title: 'Offerte', ps: '2026-12-07T10:00:00+01:00', pe: '2026-12-07T11:00:00+01:00' };
  const withDeadline = { ...planOnly, key: 'notion:b', title: 'Factuur', deadline: '2026-12-20' };
  const lateDeadline = { ...planOnly, key: 'notion:c', title: 'Aangifte', deadline: '2026-12-05' };
  const inSlot = { ...notionTask, title: 'Logo', deadline: '2026-12-09', ps: '2026-12-07T14:00:00+01:00', pe: '2026-12-07T16:00:00+01:00' };
  const tasks = [planOnly, withDeadline, lateDeadline, inSlot];
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 11, 7, 14), end: new Date(2026, 11, 7, 16), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask]) };
  assert.equal(carriesOver(planOnly, today), true);
  assert.equal(carriesOver(withDeadline, today), false);
  assert.equal(carriesOver(lateDeadline, today), false, 'an overdue deadline does not keep it in the calendar either');
  assert.deepEqual(overdueTasks(tasks, today).map((x) => x.title), ['Offerte']);
  const data = { events: [slot], tasks, meetings: {}, projects: SLOT_PROJECTS, today };
  assert.deepEqual(dayBlocks({ day: new Date(2026, 11, 8), ...data }).allDay.map((b) => b.task.title), ['Offerte']);
  // On its own day it stays, loose or in its slot.
  const old = dayBlocks({ day: new Date(2026, 11, 7), ...data });
  assert.deepEqual(old.timed.map((b) => b.kind || b.task.title), ['Offerte', 'Factuur', 'Aangifte', 'slot']);
  assert.deepEqual(old.timed[3].tasks.map((x) => x.title), ['Logo']);
});

test('eventShown hides cancelled events and events you declined', () => {
  assert.equal(eventShown({ status: 'confirmed' }), true);
  assert.equal(eventShown({ status: 'confirmed', selfDeclined: false }), true);
  assert.equal(eventShown({ status: 'confirmed', selfDeclined: true }), false);
  assert.equal(eventShown({ status: 'cancelled' }), false);
});

test('an event is declined when you or the calendar owner said no', () => {
  const item = (attendees) => ({ id: 'x', start: { dateTime: '2026-12-10T09:00:00+01:00' }, end: { dateTime: '2026-12-10T10:00:00+01:00' }, attendees });
  assert.equal(fromGoogle(item([{ email: 'me@a.be', self: true, responseStatus: 'declined' }]), 'me@a.be').selfDeclined, true);
  // Another account's calendar seen from this one: its owner (the calendar's id) declined.
  assert.equal(fromGoogle(item([{ email: 'Work@b.be', responseStatus: 'declined' }, { email: 'me@a.be', self: true, responseStatus: 'accepted' }]), 'work@b.be').selfDeclined, true);
  assert.equal(fromGoogle(item([{ email: 'other@b.be', responseStatus: 'declined' }]), 'work@b.be').selfDeclined, false);
  assert.equal(eventShown(fromGoogle(item([{ email: 'me@a.be', self: true, responseStatus: 'declined' }]), 'me@a.be')), false);
});

test('with `raise` what takes a day or longer is one bar in the all-day row, its times unchanged (Wim, 2026-12-29)', async () => {
  const { allDayRow } = await import('./monthCells.js');
  const { compareBlocks } = await import('./wholeDay.js');
  const at = (d, h, m = 0) => new Date(2026, 11, d, h, m);
  const base = { calId: 'work', allDay: false, hasGuests: false, description: '' };
  const trip = { ...base, id: 'trip', title: 'Reis', start: at(7, 19, 30), end: at(10, 19) };
  const night = { ...base, id: 'night', title: 'Nacht', start: at(8, 22), end: at(9, 6) };
  const birthday = { ...base, calId: 'birthdays', id: 'b', title: 'Lisa', start: at(8, 0), end: at(9, 0), allDay: true };
  const slot = { ...base, calId: 'planner', id: 's', title: 'Werk', start: at(7, 9), end: at(9, 9), description: slotDescription('Werk', []) };
  const linked = { ...notionTask, key: 'notion:in', title: 'Inpakken', ps: at(8, 10).toISOString(), pe: at(8, 11).toISOString() };
  const long = { ...notionTask, key: 'notion:long', title: 'Schilderen', ps: at(8, 8).toISOString(), pe: at(10, 8).toISOString() };
  const data = { events: [trip, night, birthday, slot], tasks: [linked, long], meetings: { 'work|trip': { tasks: ['notion:in'] } }, projects: SLOT_PROJECTS, calRank: { birthdays: 0, work: 1 } };
  const names = (list) => list.map((b) => (b.event || b.task).title);
  const days = [7, 8, 9, 10].map((d) => dayBlocks({ day: new Date(2026, 11, d), ...data, raise: true }));
  assert.deepEqual(names(days[1].allDay), ['Lisa', 'Reis', 'Schilderen'], 'in the order of the calendars');
  assert.deepEqual(names(days[1].timed).sort(), ['Inpakken', 'Nacht', 'Werk']);
  const { bars } = allDayRow(days.map((d) => d.allDay), Infinity, (b) => b.id, { compare: compareBlocks });
  const bar = bars.find((b) => b.item.event === trip);
  assert.deepEqual([bar.first, bar.last], [0, 3]);
  assert.equal(bar.item.event.allDay, false);
  // Maand and Planning keep it among what has a time.
  assert.ok(names(dayBlocks({ day: new Date(2026, 11, 8), ...data }).timed).includes('Reis'));
});

test('followBack: undoing a shorter slot gives every task its own time back (audit 2026-12-23, round 6)', () => {
  const at = (h, m = 0) => new Date(2026, 11, 21, h, m);
  const long = { start: at(10), end: at(12) };
  const short = { start: at(10), end: at(11) };
  const plan = (a, b) => ({ ps: `2026-12-21T${a}:00:00+01:00`, pe: `2026-12-21T${b}:00:00+01:00` });
  const tasks = [{ key: 'a', ...plan(10, 11) }, { key: 'b', ...plan(11, 12) }];
  const went = Object.fromEntries(tasks.map((t) => [t.key, { was: { ps: t.ps, pe: t.pe }, now: followSlot(t, long, short) }]));
  assert.deepEqual([went.a.now, went.b.now], [plan(10, 11), plan(10, 11)]);
  assert.deepEqual(tasks.map((t) => followBack({ ...t, ...went[t.key].now }, short, long, went)), [plan(10, 11), plan(11, 12)]);
  // Its move was refused: it still has its own time.
  assert.deepEqual(followBack(tasks[0], short, long, went), plan(10, 11));
  // Planned otherwise since, or a move that is not an undo: as always.
  const other = { key: 'b', ps: '2026-12-21T10:30:00+01:00', pe: '2026-12-21T10:45:00+01:00' };
  assert.deepEqual(followBack(other, short, long, went), followSlot(other, short, long));
  assert.deepEqual(followBack(tasks[0], long, short, null), followSlot(tasks[0], long, short));
});

test('followSlot: a moved or resized slot takes its tasks along, inside its new window', () => {
  const at = (h, m = 0) => new Date(2026, 11, 21, h, m);
  const from = { start: at(10), end: at(17) };
  const task = (ps, pe, extra = {}) => ({ key: 'n:x', ps, pe, ...extra });
  // Moved an hour later: a task at 15:00-16:00 goes to 16:00-17:00.
  assert.deepEqual(followSlot(task('2026-12-21T15:00:00+01:00', '2026-12-21T16:00:00+01:00'), from, { start: at(11), end: at(18) }), { ps: '2026-12-21T16:00:00+01:00', pe: '2026-12-21T17:00:00+01:00' });
  // Shortened to 10:00-15:30: the task is pushed back in at the end, keeping its length.
  assert.deepEqual(followSlot(task('2026-12-21T15:00:00+01:00', '2026-12-21T16:00:00+01:00'), from, { start: at(10), end: at(15, 30) }), { ps: '2026-12-21T14:30:00+01:00', pe: '2026-12-21T15:30:00+01:00' });
  // A task that had the slot's times keeps having them; one longer than the new slot gets them too.
  assert.deepEqual(followSlot(task('2026-12-21T10:00:00+01:00', '2026-12-21T17:00:00+01:00'), from, { start: at(9), end: at(12) }), { ps: '2026-12-21T09:00:00+01:00', pe: '2026-12-21T12:00:00+01:00' });
  assert.deepEqual(followSlot(task('2026-12-21T11:00:00+01:00', '2026-12-21T15:00:00+01:00'), from, { start: at(10), end: at(12) }), { ps: '2026-12-21T10:00:00+01:00', pe: '2026-12-21T12:00:00+01:00' });
  // To another day: the same time of day there.
  assert.deepEqual(followSlot(task('2026-12-21T15:00:00+01:00', '2026-12-21T16:00:00+01:00'), from, { start: new Date(2026, 11, 22, 10), end: new Date(2026, 11, 22, 17) }), { ps: '2026-12-22T15:00:00+01:00', pe: '2026-12-22T16:00:00+01:00' });
  // A task without an end keeps having none.
  assert.deepEqual(followSlot(task('2026-12-21T15:00:00+01:00', null, { planWhere: 'service' }), from, { start: at(12), end: at(19) }), { ps: '2026-12-21T17:00:00+01:00', pe: null });
  // Whole days or no planning: nothing to follow.
  assert.equal(followSlot(task('2026-12-21', null), from, from), null);
  assert.equal(followSlot(task(null, null), from, from), null);
});

test('inSlotWindow and slotOwnTime: a task keeps its own time inside its slot', () => {
  const ev = { start: new Date(2026, 11, 21, 10), end: new Date(2026, 11, 21, 17) };
  const task = (ps, pe, extra = {}) => ({ key: 'n:x', ps, pe, ...extra });
  assert.equal(inSlotWindow(task('2026-12-21T15:00:00+01:00', '2026-12-21T16:00:00+01:00'), ev), true);
  assert.equal(inSlotWindow(task('2026-12-21T10:00:00+01:00', '2026-12-21T17:00:00+01:00'), ev), true);
  assert.equal(inSlotWindow(task('2026-12-21T16:30:00+01:00', '2026-12-21T17:30:00+01:00'), ev), false);
  assert.equal(inSlotWindow(task('2026-12-21T09:30:00+01:00', '2026-12-21T10:30:00+01:00'), ev), false);
  assert.equal(inSlotWindow(task('2026-12-21T18:00:00+01:00', '2026-12-21T19:00:00+01:00'), ev), false);
  assert.equal(inSlotWindow(task('2026-12-21', null), ev), false);
  assert.equal(inSlotWindow(task(null, null), ev), false);
  // Only a start: counted by its start, which falls before the slot's end.
  assert.equal(inSlotWindow(task('2026-12-21T16:45:00+01:00', null, { planWhere: 'service' }), ev), true);
  assert.equal(inSlotWindow(task('2026-12-21T17:00:00+01:00', null, { planWhere: 'service' }), ev), false);
  assert.equal(slotOwnTime(task('2026-12-21T10:00:00+01:00', '2026-12-21T17:00:00+01:00'), ev), null);
  assert.equal(slotOwnTime(task('2026-12-21T10:00:00+01:00', null, { planWhere: 'service' }), ev), null);
  const own = slotOwnTime(task('2026-12-21T15:00:00+01:00', '2026-12-21T16:00:00+01:00'), ev);
  assert.deepEqual([own.start.getHours(), own.end.getHours()], [15, 16]);
  assert.equal(slotOwnTime(task('2026-12-21T15:00:00+01:00', null, { planWhere: 'service' }), ev).end, null);
});

test('dayBlocks: a routine planned in Google Calendar is as long as its event (Wim, 2026-12-16: 10:00-11:30 drawn as a thin bar)', () => {
  const day = new Date(2026, 11, 17);
  const r = { id: 'r1', name: 'Fitness' };
  const m = { id: 'rt:ev', time: '10:00', routine: r, state: 'planned', log: { event: { minutes: 90 } } };
  const { timed } = dayBlocks({ day, events: [], tasks: [], meetings: {}, routineMoments: () => [m] });
  assert.equal(timed.length, 1);
  assert.equal(timed[0].noEnd, undefined);
  assert.equal(timed[0].start, 600);
  assert.equal(timed[0].end, 690);
});

test('dayBlocks: planned routines are one-row blocks at their time, without a time in the all-day row', () => {
  const day = new Date(2026, 11, 14);
  const r = { id: 'r1', name: 'Pillen' };
  const moments = [
    { id: 'rt:a', time: '08:00', routine: r, state: 'planned' },
    { id: 'rt:b', time: null, routine: r, state: 'planned' },
  ];
  const seen = [];
  const { allDay, timed } = dayBlocks({ day, events: [], tasks: [], meetings: {}, routineMoments: (d) => (seen.push(d), moments) });
  assert.equal(seen[0].getDate(), 14);
  assert.deepEqual(allDay.map((b) => [b.type, b.id]), [['routine', 'rt:b']]);
  assert.equal(timed.length, 1);
  assert.equal(timed[0].type, 'routine');
  assert.equal(timed[0].noEnd, true);
  assert.equal(timed[0].start, 480);
  assert.equal(timed[0].end, 510);
  assert.equal(timed[0].moment, moments[0]);
});

test('keepTimeOnDay: a timed task keeps its time of day on the day it is dropped on in Planning', () => {
  const day = new Date(2026, 11, 20);
  const r = keepTimeOnDay({ ps: offsetISO(new Date(2026, 11, 14, 9, 30)), pe: offsetISO(new Date(2026, 11, 14, 11, 0)) }, day, 90);
  assert.deepEqual(r.start, new Date(2026, 11, 20, 9, 30));
  assert.equal(r.minutes, 90);
  // Across the clock change (Brussels, end of March) it is still 9:30 on the clock.
  const spring = keepTimeOnDay({ ps: offsetISO(new Date(2026, 2, 27, 9, 30)), pe: offsetISO(new Date(2026, 2, 27, 10, 30)) }, new Date(2026, 2, 30), 60);
  assert.deepEqual(spring.start, new Date(2026, 2, 30, 9, 30));
  // Earlier days too.
  assert.deepEqual(keepTimeOnDay({ ps: offsetISO(new Date(2026, 11, 14, 8, 0)), pe: offsetISO(new Date(2026, 11, 14, 9, 0)) }, new Date(2026, 11, 10), 60).start, new Date(2026, 11, 10, 8, 0));
});

test('keepTimeOnDay: a task with only a start keeps having no end; whole-day or unplanned tasks get the whole day', () => {
  const r = keepTimeOnDay({ ps: offsetISO(new Date(2026, 11, 14, 14, 0)), pe: null }, new Date(2026, 11, 15), 60);
  assert.deepEqual(r.start, new Date(2026, 11, 15, 14, 0));
  assert.equal(r.minutes, null);
  assert.equal(keepTimeOnDay({ ps: '2026-12-14', pe: null }, new Date(2026, 11, 15), 60), null);
  assert.equal(keepTimeOnDay({ ps: null, pe: null }, new Date(2026, 11, 15), 60), null);
});

import { eventKind, eventProjectId, followBack, followSlot, inSlotWindow, pruneDeadlines, prunePlans, slotMembership, slotOwnTime, slotProject, slotProjectProp } from './planning.js';

test('slotProject: the project id on the event first, so a renamed project keeps its slots', () => {
  const projects = [{ id: 'pw', name: 'Werk (nieuw)', slotCal: 'planner' }, { id: 'pi', name: 'Intern', slotCal: 'planner' }];
  const slot = { id: 's1', calId: 'planner', title: 'Werk', description: slotDescription('Werk', []), projectId: 'pw' };
  assert.equal(slotProject(slot, projects).id, 'pw');
  // Without the id: the "Project:" line; a name no project has gives none.
  assert.equal(slotProject({ ...slot, projectId: null, description: slotDescription('Intern', []) }, projects).id, 'pi');
  assert.equal(slotProject({ ...slot, projectId: null }, projects), null);
  // An id of a project that is gone: read as before.
  assert.equal(slotProject({ ...slot, projectId: 'gone', description: slotDescription('Intern', []) }, projects).id, 'pi');
  // No line: the title, else the one project that uses the calendar.
  assert.equal(slotProject({ id: 's2', calId: 'planner', title: 'intern', description: '' }, projects).id, 'pi');
  assert.equal(slotProject({ id: 's3', calId: 'solo', title: 'Iets', description: '' }, [...projects, { id: 'ps', name: 'Solo', slotCal: 'solo' }]).id, 'ps');
  assert.deepEqual(slotProjectProp({ id: 'pw' }), { extendedProperties: { private: { plannerProject: 'pw' } } });
  assert.deepEqual(slotProjectProp(null), {});
});

test('eventKind: one answer for what an event is; eventProjectId reads a slot like any event', () => {
  const at = { start: new Date(2026, 11, 15, 9), end: new Date(2026, 11, 15, 10), allDay: false };
  const slot = { ...at, id: 's', calId: 'planner', title: 'Werk', description: slotDescription('Werk', []) };
  assert.equal(eventKind(slot, SLOT_PROJECTS), 'slot');
  assert.equal(eventProjectId(slot, SLOT_PROJECTS), 'pw');
  assert.equal(eventKind({ ...at, id: 'r', calId: 'planner', routineId: 'abc' }, SLOT_PROJECTS), 'routine');
  assert.equal(eventKind({ ...at, id: 'o', calId: 'x', eventType: 'outOfOffice' }, SLOT_PROJECTS), 'away');
  assert.equal(eventKind({ ...at, id: 'm', calId: 'x', hasGuests: true }, SLOT_PROJECTS), 'meeting');
  const plain = { ...at, id: 'e', calId: 'x', projectId: 'p9' };
  assert.equal(eventKind(plain, SLOT_PROJECTS), 'event');
  assert.equal(eventProjectId(plain, SLOT_PROJECTS), 'p9');
});

test('slotMembership: a task keeps its own time inside its slot; planned outside it, it is not in the slot', () => {
  const slot = { id: 's1', calId: 'planner', title: 'Werk', start: new Date(2026, 10, 30, 10), end: new Date(2026, 10, 30, 17), allDay: false, hasGuests: false, description: slotDescription('Werk', [notionTask, clickTask]) };
  const inside = { ...notionTask, ps: '2026-11-30T15:00:00+01:00', pe: '2026-11-30T16:00:00+01:00' };
  const later = { ...clickTask, ps: '2026-11-30T18:00:00+01:00', pe: '2026-11-30T19:00:00+01:00' };
  const m = slotMembership({ events: [slot], tasks: [inside, later], projects: SLOT_PROJECTS });
  assert.deepEqual(m.members['ev:planner:s1'].map((x) => x.key), [notionTask.key]);
  assert.deepEqual(Object.keys(m.hostOf), [notionTask.key]);
  assert.equal(m.corrections, undefined);
  // In the calendar: the task at 18:00 shows at its own planning, once, and nothing plans it back.
  const mon = dayBlocks({ day: new Date(2026, 10, 30), events: [slot], tasks: [inside, later], meetings: {}, projects: SLOT_PROJECTS });
  assert.deepEqual(mon.timed.filter((b) => b.type === 'task').map((b) => b.id), [`task:${clickTask.key}`]);
  assert.deepEqual(mon.timed.find((b) => b.kind === 'slot').tasks.map((x) => x.key), [notionTask.key]);
  // Moved to another day: shown there, not in the slot.
  const moved = { ...notionTask, ps: '2026-12-01T09:00:00+01:00', pe: '2026-12-01T10:00:00+01:00' };
  const tue = dayBlocks({ day: new Date(2026, 11, 1), events: [slot], tasks: [moved, later], meetings: {}, projects: SLOT_PROJECTS });
  assert.deepEqual(tue.timed.map((b) => b.id), [`task:${notionTask.key}`]);
  // Not planned or planned for the whole day: not in the slot either.
  const none = slotMembership({ events: [slot], tasks: [{ ...notionTask }, { ...clickTask, ps: '2026-11-30' }], projects: SLOT_PROJECTS });
  assert.deepEqual(none.members['ev:planner:s1'], []);
  // A task that keeps only a start is counted by its start.
  const startOnly = { ...clickTask, ps: '2026-11-30T16:30:00+01:00', pe: null, planWhere: 'service' };
  assert.deepEqual(slotMembership({ events: [slot], tasks: [startOnly], projects: SLOT_PROJECTS }).members['ev:planner:s1'].map((x) => x.key), [clickTask.key]);
});

test('prunePlans: only long-past plannings of tasks that are no longer loaded go', () => {
  const plans = {
    open: { ps: '2026-01-01', pe: null },
    goneOld: { ps: '2026-08-01T09:00:00+02:00', pe: '2026-08-01T10:00:00+02:00' },
    goneRecent: { ps: '2026-11-01', pe: null },
    goneLongPlan: { ps: '2026-08-01', pe: '2026-12-01' },
    broken: { ps: '', pe: null },
  };
  const today = new Date(2026, 11, 15);
  assert.deepEqual(Object.keys(prunePlans(plans, ['open'], today)).sort(), ['goneLongPlan', 'goneRecent', 'open']);
  const kept = { open: plans.open };
  assert.equal(prunePlans(kept, ['open'], today), kept);
  // Notion ids are compared without dashes and case, as Android keys them dashed.
  const dashed = { 'abcd-ef12': { ps: '2026-01-01', pe: null } };
  assert.equal(prunePlans(dashed, ['ABCDEF12'], today), dashed);
});

test('pruneDeadlines: the deadlines Planner keeps go by the same rule', () => {
  const today = new Date(2026, 11, 15);
  const deadlines = { open: '2026-01-01', goneOld: '2026-08-01T09:00:00+02:00', goneRecent: '2026-11-01' };
  assert.deepEqual(pruneDeadlines(deadlines, ['open'], today), { open: '2026-01-01', goneRecent: '2026-11-01' });
  const kept = { open: '2026-01-01' };
  assert.equal(pruneDeadlines(kept, ['open'], today), kept);
});

test('a short event is drawn 15 minutes high but keeps its real end for the Agenda text', () => {
  const short = meeting(new Date(2026, 10, 30, 15), new Date(2026, 10, 30, 15, 10), { hasGuests: false });
  const { timed } = dayBlocks({ day: new Date(2026, 10, 30), events: [short], tasks: [], meetings: {}, projects: SLOT_PROJECTS });
  assert.equal(timed[0].end, 915);
  assert.equal(timed[0].shownEnd, 910);
});

test("a slot's notes: what somebody else wrote stays around Planner's own lines, also as HTML (audit 2026-12-22, round 8)", async () => {
  const { withSlotNotes } = await import('./planning.js');
  const block = (...n) => slotDescription('Acme', n.map((x) => ({ title: x, url: `https://app.clickup.com/t/${x}`, minutes: 30 })));
  const next = block('c');
  assert.equal(withSlotNotes('', next), next);
  assert.equal(withSlotNotes(block('a', 'b'), next), next);
  assert.equal(withSlotNotes(block(), next), next);
  assert.equal(withSlotNotes(`Code 4412\n\n${block('a', 'b')}\n\nBring < 3 pens`, next), `Code 4412\n\n${next}\n\nBring < 3 pens`);
  const html = `Code 4412<br><br>${block('a').replace(/(https:\S+)/g, '<a href="$1">$1</a>').replace(/\n/g, '<br>')}<br>1. My own list`;
  assert.ok(withSlotNotes(html, next).startsWith(`Code 4412\n\n${next}`));
  // Written twice, the same.
  const once = withSlotNotes(`Note\n${block('a')}\nEnd`, next);
  assert.equal(withSlotNotes(once, next), once);
});

test('a title with a line break stays one line of the slot', () => {
  const text = slotDescription('Acme', [{ title: 'Call\nJan', url: 'https://app.clickup.com/t/a', minutes: 30 }]);
  assert.match(text, /1\. Call Jan/);
});

test('a hostile description with many half links is read without hanging', () => {
  const text = '<a href="'.repeat(900) + '<a ' + 'href="'.repeat(1300);
  const started = performance.now();
  parseSlot(text);
  assert.ok(performance.now() - started < 500);
});

test('a routine stands at its clock time on a day the clock changes', () => {
  const day = new Date(2026, 9, 25);
  const m = { id: 'r', time: '09:00' };
  const { timed } = dayBlocks({ day, events: [], tasks: [], meetings: {}, projects: [], routineMoments: () => [m] });
  assert.equal(timed[0].start, 9 * 60);
});

test('planDays: whole days count, a time or no planning is one', () => {
  assert.equal(planDays({ ps: '2026-12-07', pe: '2026-12-09' }), 3);
  assert.equal(planDays({ ps: '2026-12-07', pe: null }), 1);
  // The night the clock goes back lasts 25 hours.
  assert.equal(planDays({ ps: '2026-10-24', pe: '2026-10-26' }), 3);
  assert.equal(planDays({ ps: '2026-12-07T22:00:00', pe: '2026-12-09T01:00:00' }), 1);
  assert.equal(planDays({ ps: null, pe: null }), 1);
});

test('restoreLinks: undoing "all day" gives the tasks back, except one that is in another event by now', () => {
  const was = { cal: 'c', ev: 'e' };
  const elsewhere = { cal: 'c', ev: 'x' };
  assert.deepEqual(restoreLinks({ b: elsewhere }, [['a', was], ['b', was]]), { a: was, b: elsewhere });
  assert.deepEqual(restoreLinks({}, []), {});
});

test('a stretch selected down to the bottom of the day ends at midnight', async () => {
  const { selectionEnd, minutesAt } = await import('./planning.js');
  const hourH = 48;
  assert.equal(selectionEnd(22 * 60, 24 * hourH - 1, hourH), 1440);
  assert.equal(selectionEnd(22 * 60, 24 * hourH + 300, hourH), 1440, 'below the grid too');
  assert.equal(selectionEnd(600, 10.6 * hourH, hourH), 630);
  assert.equal(selectionEnd(600, 2 * hourH, hourH), 615, 'dragged upwards: one quarter');
  // A click still starts no later than the last quarter.
  assert.equal(minutesAt(24 * hourH - 1, hourH, 0), 1425);
});

test('a < in one title and a > in a later one hide no tasks', () => {
  const url = (n) => `https://app.clickup.com/t/86ab${n}`;
  for (const titles of [['Kaartje oma <3', 'b', 'Menu > Instellingen'], ['Laadtijd < 2 s', 'Export -> import testen', 'c'], ['a <b', 'c> d', 'e']]) {
    const text = slotDescription('Werk', titles.map((title, i) => ({ title, url: url(i) })));
    assert.deepEqual(parseSlot(text).items.map((x) => x.title), titles);
    assert.equal(withSlotNotes(`Code < 4\n\n${text}`, text), `Code < 4\n\n${text}`);
    // As Google Calendar keeps it once edited there.
    const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    const html = text.split('\n').map((l) => (l.startsWith('https') ? `<a href="${l}">${l}</a>` : esc(l))).join('<br>');
    assert.deepEqual(parseSlot(html).items.map((x) => [x.title, x.key]), titles.map((x, i) => [x, `clickup:86ab${i}`]));
  }
});

test('a task link in a title is no task of its own, and a list under the tasks stays', () => {
  const text = slotDescription('Werk', [{ title: 'Zie https://app.clickup.com/t/86other', url: 'https://app.clickup.com/t/86a' }, { title: 'b', url: 'https://app.clickup.com/t/86b' }]);
  assert.deepEqual(parseSlot(text).keys, ['clickup:86a', 'clickup:86b']);
  const next = slotDescription('Werk', [{ title: 'b', url: 'https://app.clickup.com/t/86b' }]);
  assert.equal(withSlotNotes(`${text}\n\nMeenemen:\n1. Laptop\n2. Lader`, next), `${next}\n\nMeenemen:\n1. Laptop\n2. Lader`);
});

test("somebody's own numbered notes under a project time's tasks stay (audit 2026-12-23, round 8)", () => {
  const list = (...n) => slotDescription('Acme', n.map((x) => ({ title: x, url: `https://app.clickup.com/t/${x}`, minutes: 30 })));
  const notes = '\n\nAfspraken:\n3. Factuur sturen\n4. Jan bellen';
  assert.equal(withSlotNotes(`${list('a', 'b')}${notes}`, list('b')), `${list('b')}${notes}`);
  assert.equal(withSlotNotes(`${list()}\n\nAgenda:\n1. Offerte\n2. Planning`, list('a')), `${list('a')}\n\nAgenda:\n1. Offerte\n2. Planning`);
  assert.equal(withSlotNotes(`${list('a', 'b')}\n3. Bel Jan`, list('b')), `${list('b')}\n\n3. Bel Jan`);
  // As Google can give it back: a paragraph per line, so a blank line between each.
  const html = list('a', 'b', 'c').split('\n').map((x) => `<p>${x}</p>`).join('');
  assert.equal(withSlotNotes(`${html}<p>Zelf</p>`, list('b')), `${list('b')}\n\nZelf`);
});

test('a task with only a start late in the evening is not on the next day too (audit 2026-12-23, round 3)', () => {
  const task = (hm) => ({ key: `t${hm}`, src: 'notion', id: hm, title: hm, projectId: 'p', ps: new Date(`2026-12-23T${hm}:00`).toISOString(), pe: null });
  const on = (day, hm) => dayBlocks({ day: new Date(2026, 11, day), tasks: [task(hm)], events: [], entries: [], settings: { projects: [{ id: 'p' }], cal: {} }, planning: { meetings: {} } }).timed.length;
  assert.deepEqual([on(23, '23:15'), on(24, '23:15')], [1, 0]);
  assert.deepEqual([on(23, '23:45'), on(24, '23:45')], [1, 1]);
});

test('dayPart: an event over several days tells on each day only what counts there', () => {
  const at = (d, h, m = 0) => new Date(2027, 0, d, h, m);
  const trip = [at(9, 19, 30), at(12, 19)];
  assert.deepEqual([9, 10, 11, 12].map((d) => dayPart(...trip, at(d, 0))), ['first', 'middle', 'middle', 'last']);
  // A night keeps both times on its first day; an end at midnight belongs to the day before.
  assert.deepEqual([9, 10].map((d) => dayPart(at(9, 22), at(10, 2), at(d, 0))), [null, 'last']);
  assert.equal(dayPart(at(9, 22), at(10, 0), at(9, 0)), null);
  assert.equal(dayPart(at(9, 19, 30), at(12, 0), at(11, 0)), 'last');
  assert.equal(dayPart(at(9, 10), at(9, 11), at(9, 0)), null);
});

test('a task of a day or longer keeps its times when it moves over the clock change (audit 2026-12-29, round 6)', () => {
  const task = { ps: offsetISO(new Date(2026, 2, 26, 10, 0)), pe: offsetISO(new Date(2026, 2, 28, 10, 0)) };
  const r = keepTimeOnDay(task, new Date(2026, 2, 28), 30);
  assert.deepEqual([r.start, new Date(r.start.getTime() + r.minutes * 60000)], [new Date(2026, 2, 28, 10, 0), new Date(2026, 2, 30, 10, 0)]);
  assert.equal(isLongTask(task), true);
  assert.equal(isLongTask({ ps: '2026-03-26', pe: '2026-03-28' }), false);
  assert.equal(isLongTask({ ps: offsetISO(new Date(2026, 2, 26, 10, 0)), pe: null }), false);
});

test('a selection on empty hours goes up as well as down', () => {
  // 48 px an hour, from 16:00.
  assert.deepEqual(selection(960, 14 * 48, 48), [840, 960]);
  assert.deepEqual(selection(960, 17 * 48, 48), [960, 1020]);
  assert.deepEqual(selection(960, 16 * 48, 48), [960, 975]);
});

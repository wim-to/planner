import { test } from 'node:test';
import assert from 'node:assert/strict';
import { entryRevert, eventRevert, eventUndoLabel, taskRevert, togglRevert } from './undoEdits.js';

const start = new Date('2026-12-09T09:00:00Z');
const end = new Date('2026-12-09T10:00:00Z');

test('an event save is undone with only the fields it changed, as they were', () => {
  const ev = { calId: 'a', title: 'Overleg', description: 'Agenda', location: '', transparency: 'opaque', start, end, allDay: false, projectId: 'p1', colorId: '5' };
  const back = eventRevert(ev, { title: 'Overleg 2', location: 'Gent', start: end, end: new Date(end.getTime() + 3600e3), style: { projectId: null, color: null } });
  assert.deepEqual(back, { title: 'Overleg', location: '', start, end, allDay: false, style: { projectId: 'p1', color: '5' } });
});

test('a moved calendar moves back; a changed guest list is not undone (Google already emailed it)', () => {
  const ev = { calId: 'a', rawAttendees: [{ email: 'x@y.be' }] };
  assert.deepEqual(eventRevert(ev, { calId: 'b' }), { calId: 'a' });
  assert.equal(eventRevert(ev, { guests: [{ email: 'z@y.be' }] }), null);
  assert.deepEqual(eventRevert(ev, { guests: [{ email: 'X@y.be' }], title: 'T' }), { title: '' });
  assert.equal(eventRevert(ev, {}), null);
});

test('a status event gets its own settings back', () => {
  const ev = { calId: 'a', autoDecline: true, declineMessage: 'Weg', place: 'office', placeLabel: 'Gent' };
  assert.deepEqual(eventRevert(ev, { status: { autoDecline: false } }).status, { autoDecline: true, declineMessage: 'Weg', place: 'office', placeLabel: 'Gent' });
});

test('a drag says Verplaatst, any other save Afspraak opgeslagen', () => {
  assert.equal(eventUndoLabel({ start, end, allDay: false }), 'undo.moved');
  assert.equal(eventUndoLabel({ start, end, title: 'x' }), 'undo.eventSaved');
});

test('a task save is undone field by field; a status without an old one stays', () => {
  const before = { title: 'Offerte', notes: '', status: 'Bezig', deadline: '2026-12-10', props: { Prio: { select: { name: 'Hoog' } } } };
  assert.deepEqual(taskRevert({ title: 'Offerte 2', deadline: null, props: { Prio: { select: null } } }, before), { title: 'Offerte', deadline: '2026-12-10', props: { Prio: { select: { name: 'Hoog' } } } });
  assert.deepEqual(taskRevert({ status: 'Klaar' }, before), { status: 'Bezig' });
  assert.equal(taskRevert({ status: 'Klaar' }, { status: '' }), null);
  assert.deepEqual(taskRevert({ deadline: '2026-12-11' }, { deadline: '' }), { deadline: null });
});

test('a time entry gets its old texts, times, opdracht and touched extra fields back', () => {
  const entry = { description: 'Offerte', start, end, opdrachtIds: ['o1'], extraValues: { Km: 12 } };
  assert.deepEqual(entryRevert(entry, { description: 'x', start, end, opdrachtId: 'o2', extraValues: { Km: 20, Note: 'a' } }), {
    description: 'Offerte',
    start,
    end,
    opdrachtId: 'o1',
    extraValues: { Km: 12, Note: null },
  });
  assert.equal('opdrachtId' in entryRevert(entry, { description: 'x', start, end }), false);
});

test('a Toggl entry gets its project, task, billable and times back; a running one keeps running', () => {
  const entry = { description: 'Mail', togglProjectId: 3, togglTaskId: null, billable: true, start, end, running: false };
  assert.deepEqual(togglRevert(entry), { description: 'Mail', togglProjectId: 3, taskId: null, billable: true, start, end });
  assert.equal(togglRevert({ ...entry, running: true, end: null }).end, null);
});

test('undo puts the event reminders back: its own list or the defaults', () => {
  const own = { title: 'x', reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 30 }] } };
  assert.deepEqual(eventRevert(own, { reminders: null }), { reminders: [30] });
  assert.deepEqual(eventRevert({ title: 'x', reminders: { useDefault: true } }, { reminders: [10] }), { reminders: null });
});

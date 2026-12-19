import { test } from 'node:test';
import assert from 'node:assert/strict';
import { panelAfterDelete, deleteAnswer, deleteSeries, followingRecurrence, followingSeriesBody, canNotifyOnDelete, deleteQuestion, hasCount, lastOccurrence, scopeQuestion, occurrencesBefore, splitRecurrence, untilAt } from './recurring.js';

process.env.TZ = 'Europe/Brussels';

const weekly = (n) => Array.from({ length: n }, (_, i) => ({ id: `i${i}`, originalStart: new Date(2026, 10, 2 + 7 * i, 10, 0) }));

test('the new series of a split gets what is left of the COUNT', () => {
  const rule = ['RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO', 'EXDATE:20261130T090000Z'];
  assert.deepEqual(followingRecurrence(rule, { before: 4 }), ['RRULE:FREQ=WEEKLY;COUNT=6;BYDAY=MO']);
  assert.deepEqual(followingRecurrence(rule, { before: 0 }), ['RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO']);
  assert.deepEqual(followingRecurrence(rule, { before: 12 }), ['RRULE:FREQ=WEEKLY;COUNT=1;BYDAY=MO'], 'never less than the instance itself');
  // No count known: it ends at the old series' last occurrence instead.
  const last = new Date(2027, 0, 4, 10, 0);
  assert.deepEqual(followingRecurrence(rule, { last }), ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20270104T090000Z']);
  assert.deepEqual(followingRecurrence(rule, { last: new Date(2027, 0, 4), allDay: true }), ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20270104']);
  // Nothing known, or a rule without COUNT: as it was.
  assert.deepEqual(followingRecurrence(rule), ['RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO']);
  assert.deepEqual(followingRecurrence(['RRULE:FREQ=DAILY;UNTIL=20270101T000000Z'], { before: 3, last }), ['RRULE:FREQ=DAILY;UNTIL=20270101T000000Z']);
  assert.deepEqual(followingRecurrence(['RRULE:FREQ=DAILY'], { before: 3 }), ['RRULE:FREQ=DAILY']);
  assert.deepEqual(followingRecurrence(null), []);
  assert.equal(untilAt(new Date(2026, 6, 1, 14, 5), false), '20260701T120500Z');
});

test('occurrences before the split are counted from the instances as the series planned them', () => {
  const list = weekly(10);
  assert.equal(occurrencesBefore(list, new Date(2026, 10, 30, 10, 0)), 4);
  assert.equal(occurrencesBefore(list, new Date(2026, 10, 2, 10, 0)), 0);
  assert.equal(occurrencesBefore([], new Date()), 0);
  assert.equal(hasCount(['RRULE:FREQ=WEEKLY;COUNT=10']), true);
  assert.equal(hasCount(['RRULE:COUNT=3;FREQ=DAILY']), true);
  assert.equal(hasCount(['RRULE:FREQ=WEEKLY;UNTIL=20270101T000000Z']), false);
  assert.equal(hasCount(null), false);
});

test('splitRecurrence: COUNT from a whole list of instances, else an UNTIL at the last occurrence', () => {
  const series = { recurrence: ['RRULE:FREQ=WEEKLY;COUNT=10'], start: new Date(2026, 10, 2, 10, 0), allDay: false };
  const splitAt = new Date(2026, 10, 30, 10, 0);
  assert.deepEqual(splitRecurrence(series, splitAt, { list: weekly(10), complete: true }), ['RRULE:FREQ=WEEKLY;COUNT=6']);
  // The list does not add up to the COUNT (occurrences left out of the series): end at the last one listed.
  assert.deepEqual(splitRecurrence(series, splitAt, { list: weekly(9), complete: true }), ['RRULE:FREQ=WEEKLY;UNTIL=20261228T090000Z']);
  // No whole list: the last occurrence from the rule (2027-01-04 10:00), with an hour of room.
  assert.deepEqual(splitRecurrence(series, splitAt, { list: weekly(3), complete: false }), ['RRULE:FREQ=WEEKLY;UNTIL=20270104T100000Z']);
  assert.deepEqual(splitRecurrence(series, splitAt, null), ['RRULE:FREQ=WEEKLY;UNTIL=20270104T100000Z']);
  // A rule Planner cannot work out, and no list: left as it is.
  const hard = { ...series, recurrence: ['RRULE:FREQ=MONTHLY;COUNT=5;BYDAY=2TU'] };
  assert.deepEqual(splitRecurrence(hard, splitAt, null), ['RRULE:FREQ=MONTHLY;COUNT=5;BYDAY=2TU']);
  // Without a COUNT nothing is asked or changed.
  assert.deepEqual(splitRecurrence({ ...series, recurrence: ['RRULE:FREQ=WEEKLY;UNTIL=20270301T000000Z', 'EXDATE:20261130T090000Z'] }, splitAt, null), ['RRULE:FREQ=WEEKLY;UNTIL=20270301T000000Z']);
  // A whole day series.
  const days = { recurrence: ['RRULE:FREQ=DAILY;INTERVAL=2;COUNT=4'], start: new Date(2026, 11, 1), allDay: true };
  assert.deepEqual(splitRecurrence(days, new Date(2026, 11, 3), null), ['RRULE:FREQ=DAILY;INTERVAL=2;UNTIL=20261207']);
});

test('lastOccurrence: only for a plain FREQ / INTERVAL / COUNT rule', () => {
  const start = new Date(2026, 10, 2, 10, 0);
  assert.deepEqual(lastOccurrence(['RRULE:FREQ=DAILY;COUNT=3'], start), new Date(2026, 10, 4, 10, 0));
  assert.deepEqual(lastOccurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=3'], start), new Date(2026, 10, 30, 10, 0));
  assert.deepEqual(lastOccurrence(['RRULE:FREQ=MONTHLY;COUNT=3'], start), new Date(2027, 0, 2, 10, 0));
  assert.deepEqual(lastOccurrence(['RRULE:FREQ=YEARLY;COUNT=2'], start), new Date(2027, 10, 2, 10, 0));
  // Over the change to summer time the clock time stays.
  assert.equal(lastOccurrence(['RRULE:FREQ=WEEKLY;COUNT=30'], start).getHours(), 10);
  assert.equal(lastOccurrence(['RRULE:FREQ=WEEKLY;COUNT=3;BYDAY=MO,WE'], start), null);
  assert.equal(lastOccurrence(['RRULE:FREQ=MONTHLY;COUNT=3'], new Date(2026, 0, 31, 10, 0)), null, 'not every month has a 31st');
  assert.equal(lastOccurrence(['RRULE:FREQ=WEEKLY'], start), null);
  assert.equal(lastOccurrence(['RRULE:FREQ=WEEKLY;COUNT=3', 'RDATE:20261225T090000Z'], start), null);
  assert.equal(lastOccurrence(['RRULE:FREQ=WEEKLY;COUNT=3', 'RRULE:FREQ=DAILY;COUNT=2'], start), null);
});

test('the new series keeps colour, reminders, visibility, place and guests of the old one', () => {
  const series = {
    title: 'Overleg',
    description: 'Agenda',
    location: 'Zaal 2',
    transparency: 'opaque',
    rawAttendees: [{ email: 'an@x.be' }],
    colorId: '5',
    reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 30 }] },
    visibility: 'private',
  };
  const start = new Date(2026, 10, 30, 14, 0);
  const end = new Date(2026, 10, 30, 15, 0);
  const body = followingSeriesBody(series, { start, end, recurrence: ['RRULE:FREQ=WEEKLY;COUNT=6'] });
  assert.equal(body.colorId, '5');
  assert.deepEqual(body.reminders, series.reminders);
  assert.equal(body.visibility, 'private');
  assert.deepEqual([body.summary, body.description, body.location, body.transparency], ['Overleg', 'Agenda', 'Zaal 2', 'opaque']);
  assert.deepEqual(body.attendees, [{ email: 'an@x.be' }]);
  assert.deepEqual(body.recurrence, ['RRULE:FREQ=WEEKLY;COUNT=6']);
  assert.equal(body.start.dateTime, '2026-11-30T14:00:00+01:00');
  // What was edited wins; an event without colour or with the default visibility sends neither.
  const edited = followingSeriesBody({ ...series, colorId: null, visibility: 'default' }, { changes: { summary: 'Nieuw', description: '', transparency: 'transparent', attendees: [{ email: 'jo@x.be' }] }, start, end, recurrence: [] });
  assert.deepEqual([edited.summary, edited.description, edited.transparency], ['Nieuw', '', 'transparent']);
  assert.deepEqual(edited.attendees, [{ email: 'jo@x.be' }]);
  assert.equal('colorId' in edited, false);
  assert.equal('visibility' in edited, false);
  const allDay = followingSeriesBody(series, { start: new Date(2026, 11, 1), end: new Date(2026, 11, 2), allDay: true, recurrence: [] });
  assert.deepEqual([allDay.start, allDay.end], [{ date: '2026-12-01' }, { date: '2026-12-02' }]);
});

test('scopeQuestion: a radio list starting at this event, one answer, red when deleting', () => {
  const t = (k) => k;
  const del = scopeQuestion('delete', {}, t);
  assert.equal(del.title, 'recurring.deleteTitle');
  assert.deepEqual(del.pick.options.map((o) => o.value), ['this', 'following', 'all']);
  assert.equal(del.pick.value, 'this');
  assert.equal(del.pick.confirm, 'common.delete');
  assert.equal(del.pick.danger, true);
  assert.equal(del.cancel, true);
  assert.equal(del.options, undefined);
  const edit = scopeQuestion('edit', { following: false }, t);
  assert.equal(edit.title, 'recurring.editTitle');
  assert.deepEqual(edit.pick.options.map((o) => o.value), ['this', 'all']);
  assert.equal(edit.pick.confirm, 'common.ok');
  assert.equal(edit.pick.danger, false);
});

test('deleteQuestion: one question, with the guests checkbox only for your own event with guests', () => {
  const t = (k) => k;
  const single = deleteQuestion({ title: 'A' }, t);
  assert.equal(single.title, 'event.deleteTitle');
  assert.deepEqual(single.options, [{ value: 'this', label: 'common.delete', danger: true }]);
  assert.equal(single.check, undefined);
  const guests = deleteQuestion({ title: 'A', hasGuests: true, organizerSelf: true }, t);
  assert.deepEqual(guests.check, { label: 'event.deleteNotify' });
  const invitation = deleteQuestion({ title: 'A', hasGuests: true, organizerSelf: false }, t);
  assert.equal(invitation.check, undefined);
  const series = deleteQuestion({ recurringEventId: 's', hasGuests: true, organizerSelf: true }, t);
  assert.equal(series.title, 'recurring.deleteTitle');
  assert.equal(series.pick.danger, true);
  assert.deepEqual(series.check, { label: 'event.deleteNotify' });
  assert.equal(canNotifyOnDelete({ hasGuests: false }), false);
});

test('deleteSeries: deletes or ends the series; a series Google no longer has only leaves the view', async () => {
  const calls = [];
  const fake = (events, removeError) => ({
    event: async (_c, id) => events[id] || null,
    remove: async (_c, id) => {
      calls.push(['remove', id]);
      if (removeError) throw removeError;
    },
    patch: async (_c, id, body) => calls.push(['patch', id, body.recurrence]),
  });
  const ev = { calId: 'c', id: 's_20261221', recurringEventId: 's', start: new Date(2026, 11, 21, 10) };
  const series = { id: 's', recurrence: ['RRULE:FREQ=WEEKLY'], start: new Date(2026, 0, 5, 10), allDay: false };
  assert.equal(await deleteSeries(fake({ s: series }), ev, 'all', 'none', 'gone'), false);
  assert.deepEqual(calls.pop(), ['remove', 's']);
  assert.equal(await deleteSeries(fake({ s: series }), ev, 'following', 'none', 'gone'), false);
  assert.equal(calls.pop()[0], 'patch');
  // Deleted elsewhere: the series and the occurrence are gone, nothing is sent.
  assert.equal(await deleteSeries(fake({}), ev, 'all', 'none', 'gone'), true);
  assert.equal(await deleteSeries(fake({}), ev, 'following', 'none', 'gone'), true);
  assert.equal(calls.length, 0);
  // The series can't be read but its occurrence is there: 'all' deletes it by its id.
  assert.equal(await deleteSeries(fake({ [ev.id]: ev }), ev, 'all', 'none', 'gone'), false);
  assert.deepEqual(calls.pop(), ['remove', 's']);
  assert.equal(await deleteSeries(fake({ [ev.id]: ev }, { status: 404 }), ev, 'all', 'none', 'gone'), true);
  await assert.rejects(deleteSeries(fake({ [ev.id]: ev }), ev, 'following', 'none', 'gone'), /gone/);
});

test('deleteAnswer: the bare answer of a question without the guests checkbox is the scope too', () => {
  assert.deepEqual(deleteAnswer('this'), { scope: 'this', notify: false });
  assert.deepEqual(deleteAnswer({ value: 'all', check: true }), { scope: 'all', notify: true });
  assert.deepEqual(deleteAnswer({ value: 'this', check: false }), { scope: 'this', notify: false });
});

test('a delete closes only the panel of a deleted event', () => {
  const went = (e) => e.calId === 'c' && e.id === 'a';
  assert.equal(panelAfterDelete({ type: 'event', calId: 'c', id: 'a' }, went), null);
  const other = { type: 'event', calId: 'c', id: 'b' };
  assert.equal(panelAfterDelete(other, went), other);
  const task = { type: 'task', key: 'n:1' };
  assert.equal(panelAfterDelete(task, went), task);
  assert.equal(panelAfterDelete(null, went), null);
});

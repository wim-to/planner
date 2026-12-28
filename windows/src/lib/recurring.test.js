import { test } from 'node:test';
import assert from 'node:assert/strict';
import { panelAfterDelete, deleteAnswer, deleteSeries, followingRecurrence, followingSeriesBody, canNotifyOnDelete, deleteQuestion, hasCount, isFirst, lastOccurrence, moveRecurrence, scopeQuestion, shiftSeriesTimes, occurrencesBefore, splitRecurrence, untilAt } from './recurring.js';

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
  assert.deepEqual(splitRecurrence({ ...series, recurrence: ['RRULE:FREQ=WEEKLY;UNTIL=20270301T000000Z', 'EXDATE:20261130T090000Z'] }, splitAt, null), ['RRULE:FREQ=WEEKLY;UNTIL=20270301T000000Z', 'EXDATE:20261130T090000Z'], 'a day left out from the split on stays left out');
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

test('a series moved to another day takes the days of its rule along', () => {
  const mon = new Date(2026, 10, 2, 10, 0);
  const wed = new Date(2026, 10, 4, 10, 0);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=MO'], mon, wed), ['RRULE:FREQ=WEEKLY;BYDAY=WE']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR'], mon, wed), ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=WE,SU']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=WE'], wed, new Date(2026, 9, 30, 10, 0)), ['RRULE:FREQ=WEEKLY;BYDAY=FR'], 'also back, over a month');
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=MONTHLY;BYMONTHDAY=2'], mon, wed), ['RRULE:FREQ=MONTHLY;BYMONTHDAY=4']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=MONTHLY;BYDAY=1MO'], mon, new Date(2026, 10, 10, 10, 0)), ['RRULE:FREQ=MONTHLY;BYDAY=2TU']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=MONTHLY;BYDAY=-1MO'], new Date(2026, 10, 30, 10, 0), new Date(2026, 10, 27, 10, 0)), ['RRULE:FREQ=MONTHLY;BYDAY=-1FR']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=YEARLY;BYMONTH=11;BYMONTHDAY=2'], mon, new Date(2026, 11, 5, 10, 0)), ['RRULE:FREQ=YEARLY;BYMONTH=12;BYMONTHDAY=5']);
  // Another time on the same day keeps the days; a day left out by hand is left out at the new time too, or it would come back.
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=MO', 'EXDATE:20261109T090000Z'], mon, new Date(2026, 10, 2, 15, 0)), ['RRULE:FREQ=WEEKLY;BYDAY=MO', 'EXDATE:20261109T140000Z']);
  assert.deepEqual(moveRecurrence(null, mon, wed), []);
  // Over the border of the week the two days stay in one week: it begins as many days later or earlier.
  const at = (m, d) => new Date(2027, m - 1, d, 10, 0);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH'], at(1, 7), at(1, 6)), ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,WE;WKST=SU']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,FR'], at(1, 8), at(1, 11)), ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=FR,MO;WKST=TH']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=SU,WE'], at(1, 6), at(1, 7)), ['RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=MO,TH']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=SU,WE'], at(1, 6), at(1, 5)), ['RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SA;BYDAY=SA,TU']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH'], at(1, 4), at(1, 11)), ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=MO,TH'], at(1, 7), at(1, 6)), ['RRULE:FREQ=WEEKLY;BYDAY=SU,WE']);
});

test('a monthly rule never names a fifth week, which not every month has', () => {
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=MONTHLY;BYDAY=4MO'], new Date(2026, 10, 23, 10, 0), new Date(2026, 10, 30, 10, 0)), ['RRULE:FREQ=MONTHLY;BYDAY=-1MO']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=MONTHLY;BYDAY=4MO'], new Date(2026, 10, 23, 10, 0), new Date(2026, 10, 24, 10, 0)), ['RRULE:FREQ=MONTHLY;BYDAY=4TU']);
});

test('a series in another time zone moves by the days and hours of the clock there', () => {
  // Monday 20:00 in New York is Tuesday 2:00 here; two hours earlier it is Monday here as well as there.
  const tz = 'America/New_York';
  const from = new Date('2026-11-03T01:00:00Z');
  const to = new Date('2026-11-02T22:30:00Z');
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=MO'], from, to, false, tz), ['RRULE:FREQ=WEEKLY;BYDAY=MO']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;BYDAY=MO'], from, new Date('2026-11-04T01:00:00Z'), false, tz), ['RRULE:FREQ=WEEKLY;BYDAY=TU']);
  // Started in summer time, edited in the week when only Europe had changed its clock.
  const series = { start: new Date('2026-10-05T13:00:00Z'), end: new Date('2026-10-05T14:00:00Z'), timeZone: tz };
  const moved = shiftSeriesTimes(series, { start: new Date('2026-11-09T14:00:00Z') }, new Date('2026-11-09T15:00:00Z'), new Date('2026-11-09T16:00:00Z'));
  assert.deepEqual([moved.start.toISOString(), moved.end.toISOString()], ['2026-10-05T14:00:00.000Z', '2026-10-05T15:00:00.000Z']);
});

test('the end of a moved series moves along, so it keeps as many occurrences', () => {
  const from = new Date(2026, 10, 2, 10, 0);
  // Ended just before 30 November 10:00; two hours earlier there may be none at 8:00 that day.
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;UNTIL=20261130T085959Z'], from, new Date(2026, 10, 2, 8, 0)), ['RRULE:FREQ=WEEKLY;UNTIL=20261130T065959Z']);
  // To days and back: a day for an all-day series, else a moment.
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=WEEKLY;UNTIL=20261130T085959Z'], from, new Date(2026, 10, 2), true), ['RRULE:FREQ=WEEKLY;UNTIL=20261129']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=DAILY;UNTIL=20261130'], new Date(2026, 10, 2), from), ['RRULE:FREQ=DAILY;UNTIL=20261130T090000Z']);
  assert.deepEqual(moveRecurrence(['RRULE:FREQ=DAILY;UNTIL=20261130'], from, from), ['RRULE:FREQ=DAILY;UNTIL=20261130T225959Z'], 'a day in the rule of a timed series counts in full');
});

test('a series edited over a clock change keeps its length on the clock', () => {
  // Three all-day days over the change to winter time last 73 hours, in the series three days.
  const series = { start: new Date(2026, 8, 5), end: new Date(2026, 8, 8) };
  const moved = shiftSeriesTimes(series, { start: new Date(2026, 9, 23) }, new Date(2026, 9, 24), new Date(2026, 9, 27));
  assert.deepEqual([moved.start, moved.end], [new Date(2026, 8, 6), new Date(2026, 8, 9)]);
});

test('"this and following" keeps every edit and what the old series carried', () => {
  const start = new Date(2026, 10, 30, 14, 0);
  const end = new Date(2026, 10, 30, 15, 0);
  const conferenceData = { conferenceId: 'abc-defg-hij' };
  const series = { title: 'A', description: '', location: 'Zaal 2', transparency: 'opaque', rawAttendees: [], colorId: '5', autoColor: '5', projectId: 'p1', noteId: 'n1', noteTitle: 'Notes', routineId: 'r1', conferenceData, reminders: { useDefault: true } };
  const kept = followingSeriesBody(series, { start, end, recurrence: [] });
  assert.deepEqual(kept.extendedProperties.private, { plannerProject: 'p1', plannerAutoColor: '5', plannerNote: 'n1', plannerNoteTitle: 'Notes', plannerRoutine: 'r1' });
  assert.deepEqual(kept.conferenceData, conferenceData);
  const changes = { location: 'Zaal 3', reminders: { useDefault: false, overrides: [] }, colorId: null, extendedProperties: { private: { plannerProject: 'p2', plannerAutoColor: '' } } };
  const edited = followingSeriesBody(series, { changes, start, end, recurrence: [] });
  assert.equal(edited.location, 'Zaal 3');
  assert.deepEqual(edited.reminders, changes.reminders);
  assert.equal('colorId' in edited, false);
  assert.deepEqual(edited.extendedProperties.private, { plannerProject: 'p2', plannerNote: 'n1', plannerNoteTitle: 'Notes', plannerRoutine: 'r1' });
  // Focus time stays focus time.
  const focus = followingSeriesBody({ ...series, eventType: 'focusTime', autoDecline: true, declineMessage: 'Later' }, { start, end, recurrence: [] });
  assert.equal(focus.eventType, 'focusTime');
  assert.equal(focus.focusTimeProperties.declineMessage, 'Later');
  assert.equal('attendees' in focus, false);
});

test('deleting from a moved occurrence on ends the series where that occurrence stood', async () => {
  const sent = [];
  const google = { event: async () => ({ id: 's', recurrence: ['RRULE:FREQ=WEEKLY'], allDay: false }), patch: async (_c, _id, body) => sent.push(body.recurrence) };
  // Planned on 21 December, moved on its own to the 23rd.
  await deleteSeries(google, { calId: 'c', id: 'i', recurringEventId: 's', start: new Date(2026, 11, 23, 10), originalStart: new Date(2026, 11, 21, 10) }, 'following', 'none', 'gone');
  assert.deepEqual(sent, [['RRULE:FREQ=WEEKLY;UNTIL=20261221T085959Z']]);
});

test('from the first occurrence on is the whole series', async () => {
  const start = new Date(2026, 11, 21, 10);
  const series = { id: 's', recurrence: ['RRULE:FREQ=WEEKLY'], start, allDay: false };
  const ev = { calId: 'c', id: 'i', recurringEventId: 's', start: new Date(2026, 11, 22, 10), originalStart: start };
  assert.equal(isFirst(series, ev), true);
  assert.equal(isFirst(series, { ...ev, originalStart: new Date(2026, 11, 28, 10) }), false);
  const removed = [];
  await deleteSeries({ event: async () => series, remove: async (_c, id) => removed.push(id) }, ev, 'following', 'none', 'gone');
  assert.deepEqual(removed, ['s']);
});

test('a series in another time zone becomes days: the clock change here takes no occurrence along (audit 2026-12-23)', () => {
  // Thursday 23:30 in Tokyo, which has no summer time; the one of 29 October falls after the change here.
  const thu = new Date('2026-10-08T14:30:00Z');
  const rule = ['RRULE:FREQ=WEEKLY;BYDAY=WE,TH;UNTIL=20261029T143000Z', 'EXDATE:20261028T143000Z'];
  const day = new Date(2026, 9, 8);
  assert.deepEqual(moveRecurrence(rule, thu, day, true, 'Asia/Tokyo'), ['RRULE:FREQ=WEEKLY;BYDAY=WE,TH;UNTIL=20261029', 'EXDATE;VALUE=DATE:20261028']);
  const series = { start: thu, end: new Date(+thu + 3600000), timeZone: 'Asia/Tokyo', recurrence: rule };
  const late = new Date('2026-10-29T14:30:00Z');
  const { start } = shiftSeriesTimes(series, { start: late, originalStart: late }, new Date(2026, 9, 29), new Date(2026, 9, 30), true);
  assert.deepEqual(start, day);
});

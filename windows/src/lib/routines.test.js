import test from 'node:test';
import assert from 'node:assert/strict';
import { PROPS, LOG_PROPS, categorySections, categoryRank, moveInGroups, orderGroups, routineRank, sortRoutines, withCategoryOrder, withRoutineOrder, planSections, plannedNow, countDue, countDueNow, nextDue, filterRoutines, normalizeRoutinesFilter, routineCategories, routinesFilterOn, parseTimes, normalizeRoutine, routineFromPage, routineProps, logFromPage, logProps, doneTime, missingProps, routinesDbProps, logDbProps, isDue, momentsOn, periodRange, momentStates, countProgress, countedMoment, dayEntry, dayState, streak, rate, grid, overview, nextMoment, calendarSettled, zoneOffset, calendarMoments, routineReminders, countBehind, countLeft, COUNT_REMIND_AT, planChanges, plannedAhead, finishedNow, reminderState, withRepeat, FIRST_TIME, clearPlanRow, normalizeSupply, stockDelta, usesPerDay, daysLeft, supplyLow, restocked, formatStock, supplyProps, supplyDbProps, hasSupplyColumns, SUPPLY_REMIND_AT, packRoutinesCache, unpackRoutinesCache, keepWaitingLogs, canDeleteLog, nextOccurrence, pastOccurrences, momentNow, untickedState, routineHistory, parseHistory, formatHistory, historyAfter, mergeRoutine, pastStates } from './routines.js';

process.env.TZ = 'Europe/Brussels';

const at = (s) => new Date(`2026-12-${s}:00`); // "14T10:00"
const day = (n) => new Date(2026, 11, n);
const pills = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'] });
const water = normalizeRoutine({ id: 'r2', name: 'Water', repeat: 'count', count: 8, period: 'day' });
const sport = normalizeRoutine({ id: 'r3', name: 'Sporten', repeat: 'count', count: 3, period: 'week' });
const done = (routine, d, time = null, count = 1) => ({ id: `${routine}${d}${time}`, routine, day: `2026-12-${String(d).padStart(2, '0')}`, time, state: 'done', count });

test('times: valid ones only, sorted, without doubles', () => {
  assert.deepEqual(parseTimes('20:00, 8:00 8.00 25:00 07h30'), ['07:30', '08:00', '20:00']);
  assert.deepEqual(parseTimes(''), []);
});

test('a routine is normalized: unknown repeat is daily, days default to all for "days", counts clamp', () => {
  assert.equal(normalizeRoutine({ repeat: 'x' }).repeat, 'daily');
  assert.deepEqual(normalizeRoutine({ repeat: 'days' }).days, [1, 2, 3, 4, 5, 6, 7]);
  assert.equal(normalizeRoutine({ repeat: 'count', count: 500 }).count, 99);
  assert.equal(normalizeRoutine({ repeat: 'every', every: 1 }).every, 2);
  assert.equal(normalizeRoutine({ repeat: 'count', always: true }).always, false);
  assert.equal(normalizeRoutine({}).remind, true);
});

test('a routine survives the trip to Notion properties and back', () => {
  const r = normalizeRoutine({ id: 'p1', name: 'Planten', icon: 'leaf', times: ['18:00'], repeat: 'days', days: [3, 6], always: true, keep: true });
  const page = { id: 'p1', url: 'u', properties: {} };
  for (const [name, v] of Object.entries(routineProps(r))) {
    const type = Object.keys(v)[0];
    const val = v[type];
    page.properties[name] = { type, [type]: type === 'title' || type === 'rich_text' ? val.map((x) => ({ plain_text: x.text.content })) : val };
  }
  assert.deepEqual(routineFromPage(page), { ...r, url: 'u' });
  const count = normalizeRoutine({ id: 'p2', name: 'Sport', repeat: 'count', count: 3, period: 'week', times: ['08:00'] });
  // A count routine keeps only its reminder time.
  assert.deepEqual(routineProps(count)[PROPS.times].rich_text.map((x) => x.text.content), ['08:00']);
  assert.deepEqual(routineProps(count)[PROPS.period], { select: { name: 'Week' } });
});

test('a picked database names the properties it lacks', () => {
  const schema = (props) => ({ props: Object.entries(props).map(([name, conf]) => ({ name, type: Object.keys(conf)[0] })) });
  assert.deepEqual(missingProps('routines', schema(routinesDbProps())), []);
  assert.deepEqual(missingProps('log', schema(logDbProps('x'))), []);
  const less = routinesDbProps();
  delete less[PROPS.keep];
  less.Title = less[PROPS.name];
  delete less[PROPS.name];
  assert.deepEqual(missingProps('routines', schema(less)), [PROPS.keep]);
});

test('log pages: relation, day, time, state and count; a page without routine is left out', () => {
  const props = logProps({ id: 'ab-cd', name: 'Pillen' }, { day: '2026-12-14', time: '08:00', state: 'skipped', count: 1 }, '+01:00');
  assert.equal(props[LOG_PROPS.moment].date.start, '2026-12-14T08:00:00+01:00');
  const page = { id: 'l1', properties: { [LOG_PROPS.routine]: { relation: [{ id: 'ab-cd' }] }, [LOG_PROPS.moment]: { date: { start: '2026-12-14T08:00:00.000+01:00' } }, [LOG_PROPS.status]: { select: { name: 'Overgeslagen' } }, [LOG_PROPS.count]: { number: 1 } } };
  assert.deepEqual(logFromPage(page), { id: 'l1', routine: 'abcd', day: '2026-12-14', time: '08:00', state: 'skipped', count: 1 });
  assert.equal(logFromPage({ id: 'x', properties: {} }), null);
});

test('done time: when the log page was made, on the moment\'s own day only', () => {
  const page = { id: 'l1', created_time: new Date(2026, 11, 14, 7, 32).toISOString(), properties: { [LOG_PROPS.routine]: { relation: [{ id: 'ab-cd' }] }, [LOG_PROPS.moment]: { date: { start: '2026-12-14T08:00:00.000+01:00' } }, [LOG_PROPS.status]: { select: { name: 'Gedaan' } }, [LOG_PROPS.count]: { number: 1 } } };
  const log = logFromPage(page);
  assert.equal(doneTime(log), '07:32');
  assert.equal(doneTime({ ...log, created: new Date(2026, 11, 15, 9, 0).toISOString() }), null);
  assert.equal(doneTime({ ...log, created: undefined }), null);
  assert.equal(doneTime({ ...log, state: 'planned' }), null);
  assert.equal(doneTime({ ...log, hc: ['x'] }), null);
});

test('due days: every day, chosen weekdays, every n days from a start; paused and count never', () => {
  assert.equal(isDue(pills, day(14)), true);
  const wd = normalizeRoutine({ repeat: 'days', days: [1, 3] });
  assert.equal(isDue(wd, day(14)), true); // Monday
  assert.equal(isDue(wd, day(15)), false);
  const every = normalizeRoutine({ repeat: 'every', every: 3, from: '2026-12-10' });
  assert.equal(isDue(every, day(13)), true);
  assert.equal(isDue(every, day(14)), false);
  assert.equal(isDue(every, day(9)), false);
  assert.equal(isDue({ ...pills, paused: true }, day(14)), false);
  assert.deepEqual(momentsOn(water, day(14)), []);
  assert.deepEqual(momentsOn(normalizeRoutine({}), day(14)), [null]);
});

test('periods follow the first day of the week', () => {
  assert.deepEqual(periodRange('week', day(16), 1), ['2026-12-14', '2026-12-21']);
  assert.deepEqual(periodRange('week', day(16), 0), ['2026-12-13', '2026-12-20']);
  assert.deepEqual(periodRange('month', day(16)), ['2026-12-01', '2027-01-01']);
  assert.deepEqual(periodRange('day', day(16)), ['2026-12-16', '2026-12-17']);
});

test('moment states: done by time, open, missed an hour later or when the next moment came', () => {
  const logs = [done('r1', 14, '08:00')];
  assert.deepEqual(momentStates(pills, day(14), logs, at('14T10:00')).map((s) => s.state), ['done', 'open']);
  assert.deepEqual(momentStates(pills, day(14), [], at('14T09:01')).map((s) => s.state), ['missed', 'open']);
  assert.deepEqual(momentStates(pills, day(14), [], at('14T08:59')).map((s) => s.state), ['open', 'open']);
  assert.deepEqual(momentStates(pills, day(13), [], at('14T07:00')).map((s) => s.state), ['missed', 'missed']);
  // An entry without its own time goes to the first moment left.
  assert.deepEqual(momentStates(pills, day(14), [done('r1', 14, '20:00'), done('r1', 14, '12:00')], at('14T21:00')).map((s) => s.state), ['done', 'done']);
  const planned = [{ ...done('r1', 14, '08:00'), state: 'planned' }];
  assert.equal(momentStates(pills, day(14), planned, at('14T07:00'))[0].state, 'planned');
});

test('a moment planned later in the day is missed an hour after its planned time, not the original one', () => {
  const later = [{ ...done('r1', 14, '11:00'), state: 'planned' }];
  assert.deepEqual(momentStates(pills, day(14), later, at('14T10:00')).map((s) => s.state), ['planned', 'open']);
  assert.deepEqual(momentStates(pills, day(14), later, at('14T12:01')).map((s) => s.state), ['missed', 'open']);
});

test('planned for the whole day: missed only after that day, and never at its usual time (audit 2026-12-29, round 7)', () => {
  const whole = [{ ...done('r1', 14, null), state: 'planned' }];
  assert.deepEqual(momentStates(pills, day(14), whole, at('14T19:00')).map((s) => s.state), ['planned', 'open']);
  assert.deepEqual(momentStates(pills, day(14), whole, at('15T07:00')).map((s) => s.state), ['missed', 'missed']);
  const next = nextOccurrence(pills, whole, at('14T19:00'));
  assert.deepEqual([next.time, next.state], [null, 'planned']);
  // A tick-off is about the moment whose time it is, else about the whole-day one.
  const tick = (hhmm) => nextMoment(momentStates(pills, day(14), whole, at(`14T${hhmm}`)), at(`14T${hhmm}`)).time;
  assert.deepEqual(['06:00', '12:00', '19:30', '21:30'].map(tick), ['08:00', '08:00', '20:00', '20:00']);
  const past = pastOccurrences(pills, whole, at('15T07:00'), day(14), 8);
  assert.deepEqual(past.map((m) => [m.time, m.state]), [['20:00', 'missed'], [null, 'missed']]);
});

test('count routines: progress in the period, the day page a +1 adds to', () => {
  const logs = [done('r3', 14, null, 1), done('r3', 16, null, 1), done('r3', 13, null, 2), done('r2', 14, null, 5)];
  assert.deepEqual(countProgress(sport, day(16), logs, 1), { done: 2, target: 3, from: '2026-12-14', to: '2026-12-21' });
  assert.equal(countProgress(water, day(14), logs).done, 5);
  assert.equal(dayEntry(water, day(14), logs).count, 5);
  assert.equal(dayEntry(water, day(15), logs), null);
});

test('day states and streaks: today does not break it, a skipped day neither breaks nor adds', () => {
  const logs = [12, 13].flatMap((d) => [done('r1', d, '08:00'), done('r1', d, '20:00')]);
  logs.push({ ...done('r1', 11, '08:00'), state: 'skipped' }, { ...done('r1', 11, '20:00'), state: 'skipped' });
  logs.push(done('r1', 10, '08:00'), done('r1', 10, '20:00'));
  assert.equal(dayState(pills, day(13), logs, at('14T10:00')), 'done');
  assert.equal(dayState(pills, day(11), logs, at('14T10:00')), 'skipped');
  assert.equal(dayState(pills, day(15), logs, at('14T10:00')), 'future');
  assert.equal(dayState(pills, day(9), logs, at('14T10:00')), 'missed');
  assert.equal(streak(pills, logs, at('14T07:00')), 3);
  logs.push(done('r1', 14, '08:00'), done('r1', 14, '20:00'));
  assert.equal(streak(pills, logs, at('14T21:00')), 4);
});

test('count streak counts whole periods; the running one only once reached', () => {
  const logs = [done('r3', 8, null, 3), done('r3', 1, null, 1), done('r3', 2, null, 2), done('r3', 14, null, 1)];
  assert.equal(streak(sport, logs, at('16T10:00')), 2);
  logs.push(done('r3', 15, null, 2));
  assert.equal(streak(sport, logs, at('16T10:00')), 3);
});

test('rate over the last days leaves today and skipped moments out', () => {
  const logs = [done('r1', 13, '08:00'), done('r1', 13, '20:00'), done('r1', 12, '08:00'), { ...done('r1', 12, '20:00'), state: 'skipped' }];
  assert.deepEqual(rate(pills, logs, at('14T10:00'), 3), { done: 3, total: 5 });
  const s = rate(sport, [done('r3', 8, null, 3)], at('16T10:00'), 30);
  assert.equal(s.done, 1);
  assert.ok(s.total >= 3);
});

test('grid: 28 days, oldest first, ending today', () => {
  const g = grid(pills, [done('r1', 14, '08:00')], at('14T10:00'));
  assert.equal(g.length, 28);
  assert.equal(g[27].day, '2026-12-14');
  assert.equal(g[27].state, 'open');
  assert.equal(g[26].state, 'missed');
  // A day target that isn't reached is partly done; a weekly routine's day is done with one.
  const days = grid(water, [done('r2', 13, null, 8), done('r2', 14, null, 3)], at('14T10:00'));
  assert.deepEqual(days.slice(25).map((x) => x.state), ['none', 'done', 'partial']);
  assert.equal(grid(sport, [done('r3', 14, null, 1)], at('14T10:00'))[27].state, 'done');
});

test('pausing a routine keeps its history as it was, up to the last time (audit 2026-12-23, round 6)', () => {
  const logs = [11, 12, 13].flatMap((d) => [done('r1', d, '08:00'), done('r1', d, '20:00')]);
  const paused = { ...pills, paused: true };
  assert.equal(streak(paused, logs, at('24T10:00')), 3);
  assert.deepEqual(rate(paused, logs, at('24T10:00'), 14), { done: 6, total: 8 });
  assert.deepEqual(grid(paused, logs, at('15T10:00')).slice(-4).map((x) => x.state), ['done', 'done', 'none', 'none']);
  assert.equal(streak(paused, [], at('24T10:00')), 0);
  const week = [done('r3', 8, null, 3), done('r3', 1, null, 3)];
  assert.equal(streak({ ...sport, paused: true }, week, at('28T10:00')), 2);
  assert.deepEqual(rate({ ...sport, paused: true }, week, at('28T10:00'), 30), { done: 2, total: 2 });
});

test('a tick goes to the moment it is about: come, coming within the hour, missed, still to come (audit 2026-12-23, round 2)', () => {
  const next = (hhmm, logs = [], r = pills) => nextMoment(momentStates(r, at('14T10:00'), logs, at(`14T${hhmm}`)), at(`14T${hhmm}`))?.time;
  // 08:00 and 20:00: before breakfast, at it, too late for it, and around the evening's.
  assert.equal(next('06:00'), '08:00');
  assert.equal(next('08:30'), '08:00');
  assert.equal(next('09:10'), '08:00');
  assert.equal(next('18:59'), '08:00');
  assert.equal(next('19:00'), '20:00');
  assert.equal(next('21:30'), '20:00');
  assert.equal(next('09:10', [done('r1', 14, '08:00')]), '20:00');
  assert.equal(next('21:30', [done('r1', 14, '20:00')]), '08:00');
  // Several missed: the last one first.
  const three = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '12:00', '20:00'] });
  assert.equal(next('15:00', [], three), '12:00');
  // Planned at another time: that time counts.
  const moved = [{ id: 'ev:c|1', routine: 'r1', day: '2026-12-14', time: '10:00', state: 'planned', count: 1 }];
  assert.equal(next('09:10', moved), '08:00');
  assert.equal(momentStates(pills, at('14T10:00'), moved, at('14T09:10'))[0].state, 'planned');
});

test('a moment planned at another time is the nearest one, not the first (audit 2026-12-23, round 2)', () => {
  const plan = (time, state = 'planned') => ({ id: `ev:c|${time}`, routine: 'r1', day: '2026-12-14', time, state, count: 1 });
  const states = (logs, now = '14T07:00') => momentStates(pills, at('14T10:00'), logs, at(now)).map((s) => `${s.time} ${s.state} ${s.log?.time || '-'}`);
  assert.deepEqual(states([plan('21:00')]), ['08:00 open -', '20:00 planned 21:00']);
  assert.deepEqual(states([plan('21:00'), plan('09:00')]), ['08:00 planned 09:00', '20:00 planned 21:00']);
  // Both nearer to the evening: the nearest is the evening's, the other one the morning's.
  assert.deepEqual(states([plan('18:00'), plan('21:00')]), ['08:00 planned 18:00', '20:00 planned 21:00']);
  assert.deepEqual(states([plan('21:00', 'done')], '14T22:00'), ['08:00 missed -', '20:00 done 21:00']);
  assert.deepEqual(states([plan(null)]), ['08:00 planned -', '20:00 open -']);
});

test('the next occurrence is the first moment still to do (Wim, 2026-12-29)', () => {
  const plan = (d, time) => ({ id: `ev:c|${d}${time}`, routine: 'r1', day: `2026-12-${d}`, time, state: 'planned', count: 1 });
  const skip = (d, time) => ({ ...done('r1', d, time), state: 'skipped' });
  const next = (now, logs = [], r = pills) => {
    const x = nextOccurrence(r, logs, at(now));
    return x && `${x.day.slice(8)} ${x.time} ${x.state}`;
  };
  assert.equal(next('14T08:10', [plan(15, '08:00')]), '14 08:00 open');
  assert.equal(next('14T08:10', [done('r1', 14, '08:00')]), '14 20:00 open');
  // 08:00 is missed by now: it is in the history, not the next one.
  assert.equal(next('14T12:00'), '14 20:00 open');
  assert.equal(next('14T21:00', [done('r1', 14, '08:00'), done('r1', 14, '20:00')]), '15 08:00 open');
  assert.equal(next('14T21:00', [done('r1', 14, '20:00'), skip(15, '08:00')]), '15 20:00 open');
  assert.equal(next('14T21:05', [plan(14, '21:00')]), '14 21:00 planned');
  const mondays = normalizeRoutine({ id: 'r1', name: 'Pillen', repeat: 'days', days: [1], times: ['08:00'] });
  assert.equal(next('16T08:00', [plan(16, '09:00')], mondays), '16 09:00 planned');
  assert.equal(next('16T08:00', [], mondays), '21 08:00 open');
  assert.equal(next('16T08:00', [], { ...mondays, paused: true }), null);
  assert.equal(next('16T08:00', [], normalizeRoutine({ id: 'r1', name: 'Water', repeat: 'count', count: 6 })), null);
});

test('the history lists every past occurrence with its own status, a missed one too', () => {
  const skip = (d, time) => ({ ...done('r1', d, time), state: 'skipped' });
  const past = (now, logs, { r = pills, from = 1, max = 8 } = {}) => pastOccurrences(r, logs, at(now), new Date(2026, 11, from), max).map((m) => `${m.day.slice(8)} ${m.time} ${m.state}`);
  const logs = [done('r1', 14, '08:00'), skip(13, '20:00'), done('r1', 12, '08:00'), done('r1', 12, '20:00')];
  assert.deepEqual(past('14T12:00', logs, { max: 4 }), ['14 08:00 done', '13 20:00 skipped', '13 08:00 missed', '12 20:00 done']);
  // Days whose log isn't loaded are left out, nothing before the routine was made is missed.
  assert.deepEqual(past('14T12:00', logs, { from: 13 }), ['14 08:00 done', '13 20:00 skipped', '13 08:00 missed']);
  assert.deepEqual(past('14T12:00', [], { r: { ...pills, created: '2026-12-13' } }), ['14 08:00 missed', '13 20:00 missed', '13 08:00 missed']);
  // Ticked off or planned outside the schedule counts as well.
  const mondays = normalizeRoutine({ id: 'r1', name: 'Pillen', repeat: 'days', days: [1], times: ['08:00'] });
  const extra = [done('r1', 15, '10:00'), { id: 'p', routine: 'r1', day: '2026-12-16', time: '09:00', state: 'planned', count: 1 }];
  assert.deepEqual(past('17T12:00', extra, { r: mondays, from: 14 }), ['16 09:00 missed', '15 10:00 done', '14 08:00 missed']);
});

test('an occurrence opened from the calendar follows its status', () => {
  const m = { id: 'rt:x', day: '2026-12-13', routine: pills, time: '20:00', state: 'missed', log: null };
  const log = done('r1', 13, '20:00');
  assert.equal(momentNow(m, [], at('14T07:00')).state, 'missed');
  const now = momentNow(m, [log], at('14T07:00'));
  assert.deepEqual([now.state, now.log], ['done', log]);
  assert.equal(untickedState(now, [log], at('14T07:00')), 'missed');
  // Of today and not late yet: without its tick it is still to do.
  const today = done('r1', 14, '20:00');
  const t = momentNow({ ...m, day: '2026-12-14', state: 'open' }, [today], at('14T19:00'));
  assert.equal(t.state, 'done');
  assert.equal(untickedState(t, [today], at('14T19:00')), 'open');
  // Moved in the calendar meanwhile.
  const plan = { id: 'ev:1', routine: 'r1', day: '2026-12-14', time: '20:00', state: 'planned', count: 1 };
  const moved = momentNow({ ...m, day: '2026-12-14', state: 'planned', log: plan }, [{ ...plan, day: '2026-12-15', time: '21:00' }], at('14T19:00'));
  assert.equal(`${moved.day} ${moved.time} ${moved.state}`, '2026-12-15 21:00 planned');
});

test('nothing was missed before a routine was made (audit 2026-12-23, round 2)', () => {
  const fresh = { ...pills, created: '2026-12-13' };
  const g = grid(fresh, [], at('14T07:00')).map((x) => x.state);
  assert.deepEqual(g.slice(-3), ['none', 'missed', 'open']);
  assert.ok(g.slice(0, 26).every((s) => s === 'none'));
  assert.deepEqual(rate(fresh, [], at('14T10:00')), { done: 0, total: 2 });
  // What was logged before still counts (a routine moved from another database).
  assert.deepEqual(rate(fresh, [done('r1', 10, '08:00')], at('14T10:00')), { done: 1, total: 4 });
  // Twice a week, made on a Thursday: that week was no missed one.
  const gym = normalizeRoutine({ id: 'r3', name: 'Sport', repeat: 'count', count: 2, period: 'week', created: '2026-12-03' });
  assert.deepEqual(rate(gym, [], at('14T10:00')), { done: 0, total: 1 });
  assert.equal(routineFromPage({ id: 'x', created_time: '2026-12-10T12:00:00.000Z', properties: {} }).created, '2026-12-10');
});

test('a late reminder looks at the moment by the time it reminds at (audit 2026-12-23, round 2)', () => {
  const plan = (d, time) => ({ id: `ev:c|${d}${time}`, routine: 'r1', day: `2026-12-${d}`, time, state: 'planned', count: 1 });
  assert.equal(reminderState(pills, '2026-12-14', '09:30', [plan(14, '09:30')], at('14T09:45')), 'planned');
  assert.equal(reminderState(pills, '2026-12-14', '08:00', [plan(14, '09:30')], at('14T09:45')), null);
  const mondays = normalizeRoutine({ id: 'r1', name: 'Pillen', repeat: 'days', days: [1], times: ['08:00'] });
  assert.equal(reminderState(mondays, '2026-12-16', '10:00', [plan(16, '10:00')], at('16T10:20')), 'planned');
  assert.equal(reminderState(pills, '2026-12-14', '08:00', [done('r1', 14, '08:00')], at('14T08:30')), 'done');
});

test("a counted routine doesn't keep the form's first time as its reminder (audit 2026-12-23, round 2)", () => {
  const start = normalizeRoutine({ times: [FIRST_TIME] });
  const count = withRepeat(start, 'count');
  assert.deepEqual([count.repeat, count.times], ['count', []]);
  assert.deepEqual(withRepeat(count, 'days').times, [FIRST_TIME]);
  assert.deepEqual(withRepeat({ ...start, times: ['08:00', '20:00'] }, 'count').times, ['08:00', '20:00']);
  assert.deepEqual(withRepeat({ ...count, times: ['21:00'] }, 'daily').times, ['21:00']);
});

test('overview: today by first time, counts by period, paused apart; next moment to tick', () => {
  const late = normalizeRoutine({ id: 'r4', name: 'Backup', times: ['21:00'] });
  const anytime = normalizeRoutine({ id: 'r5', name: 'Lezen' });
  const off = normalizeRoutine({ id: 'r6', name: 'Oud', paused: true });
  const o = overview([late, sport, pills, water, anytime, off], [], at('14T10:00'));
  assert.deepEqual(o.today.map((x) => x.routine.name), ['Pillen', 'Backup', 'Lezen']);
  assert.deepEqual(o.day.map((x) => x.routine.name), ['Water']);
  assert.deepEqual(o.week.map((x) => x.routine.name), ['Sporten']);
  assert.deepEqual(o.paused.map((r) => r.name), ['Oud']);
  assert.equal(nextMoment(o.today[0].states, at('14T10:00')).time, '08:00');
  assert.equal(nextMoment([{ time: '08:00', state: 'done' }]), null);
  assert.equal(zoneOffset(at('14T10:00')), '+01:00');
});

test('calendar: only planned moments, Altijd inplannen ones, and ones planned at their own time', () => {
  const always = normalizeRoutine({ id: 'r4', name: 'Pillen', times: ['08:00'], always: true });
  const plan = (routine, d, time, state = 'planned') => ({ id: `p${routine}${d}${time}`, routine, day: `2026-12-${d}`, time, state, count: 1 });
  const logs = [
    done('r1', 14, '08:00'), // ticked from the tab: not in the calendar
    plan('r1', 14, '19:30'), // the evening moment moved to 19:30
    plan('r3', 14, '18:00'), // Sporten planned
    plan('r2', 14, '10:00', 'done'), // a per-day count keeps its count on the day page: not shown
    plan('r3', 12, '18:00'), // planned on a past day, never done
  ];
  const now = at('14T09:00');
  const list = calendarMoments([pills, water, sport, always], logs, day(14), now);
  assert.deepEqual(list.map((m) => [m.routine.id, m.time, m.state]), [
    ['r4', '08:00', 'missed'],
    ['r3', '18:00', 'planned'],
    ['r1', '19:30', 'planned'],
  ]);
  assert.deepEqual(calendarMoments([sport], logs, day(12), now).map((m) => m.state), ['missed']);
  assert.deepEqual(calendarMoments([{ ...always, paused: true }], [], day(14), now), []);
});

test('reminders: open and planned moments with a time, again every 30 minutes for the rest of the day with Blijven herinneren', () => {
  const keep = normalizeRoutine({ id: 'r5', name: 'Medicatie', times: ['20:00'], keep: true });
  const quiet = normalizeRoutine({ id: 'r6', name: 'Stil', times: ['10:00'], remind: false });
  const plan = { id: 'p1', routine: 'r3', day: '2026-12-14', time: '18:00', state: 'planned', count: 1 };
  const logs = [done('r1', 14, '08:00'), plan];
  const now = at('14T09:00');
  const list = routineReminders([pills, water, sport, keep, quiet, { ...keep, id: 'r7', paused: true }], logs, now, 24 * 3600000);
  const shown = list.map((r) => `${r.routine.id} ${r.day} ${r.time} ${new Date(r.at).toTimeString().slice(0, 5)}`);
  assert.deepEqual(shown, [
    'r3 2026-12-14 18:00 18:00',
    'r5 2026-12-14 20:00 20:00',
    'r1 2026-12-14 20:00 20:00',
    'r2 2026-12-14 20:00 20:00',
    'r5 2026-12-14 20:00 20:30',
    'r5 2026-12-14 20:00 21:00',
    'r5 2026-12-14 20:00 21:30',
    'r5 2026-12-14 20:00 22:00',
    'r5 2026-12-14 20:00 22:30',
    'r5 2026-12-14 20:00 23:00',
    'r5 2026-12-14 20:00 23:30',
    'r1 2026-12-15 08:00 08:00',
  ]);
  // Done: its reminders are gone once the list is built again.
  assert.equal(routineReminders([keep], [done('r5', 14, '20:00')], now, 24 * 3600000).filter((r) => r.day === '2026-12-14').length, 0);
});

test('count routines: one reminder on the last day of the period, only when behind', () => {
  // 2026-12-14 is a Monday; the week (from Monday) ends on Sunday 20 December.
  assert.equal(COUNT_REMIND_AT, '20:00');
  assert.equal(countBehind(water, day(14), [done('r2', 14, null, 2)]), '20:00');
  assert.equal(countLeft(water, day(14), [done('r2', 14, null, 2)]), 6);
  assert.equal(countBehind(water, day(14), [done('r2', 14, null, 8)]), null);
  assert.equal(countBehind({ ...water, remind: false }, day(14), []), null);
  assert.equal(countBehind({ ...water, paused: true }, day(14), []), null);
  assert.equal(countBehind({ ...water, times: ['21:30'] }, day(14), []), '21:30');
  assert.equal(countBehind(sport, day(14), []), null);
  assert.equal(countBehind(sport, day(20), [done('r3', 15)]), '20:00');
  assert.equal(countLeft(sport, day(20), [done('r3', 15)]), 2);
  // Week starting on Sunday: Saturday is its last day.
  assert.equal(countBehind(sport, day(19), [], 7), '20:00');
  assert.equal(countBehind(sport, day(20), [], 7), null);
  const month = normalizeRoutine({ id: 'r8', name: 'Bellen', repeat: 'count', count: 2, period: 'month' });
  assert.equal(countBehind(month, day(30), []), null);
  assert.equal(countBehind(month, day(31), []), '20:00');
  const list = routineReminders([sport], [], at('20T09:00'), 24 * 3600000);
  assert.deepEqual(list.map((r) => [r.id, r.count, r.left]), [['rt:r3:2026-12-20:20:00:c', true, 3]]);
});

test("a routine's Planning card lists its planned moments from today, soonest first, at most five", () => {
  const plan = (d, time, routine = 'r1', state = 'planned') => ({ id: `p${d}${time}${routine}`, routine, day: `2026-12-${String(d).padStart(2, '0')}`, time, state, count: 1 });
  const logs = [plan(16, '09:00'), plan(13, '09:00'), plan(14, null), plan(14, '07:00'), plan(15, '08:00', 'r2'), plan(15, '08:00', 'r1', 'done'), plan(17, null), plan(18, null), plan(19, null)];
  const list = plannedAhead(pills, logs, at('14T10:00'));
  assert.deepEqual(list.map((m) => [m.day, m.time]), [['2026-12-14', null], ['2026-12-14', '07:00'], ['2026-12-16', '09:00'], ['2026-12-17', null], ['2026-12-18', null]]);
  assert.equal(list[0].state, 'planned');
  assert.equal(list[0].routine, pills);
  assert.equal(list[0].log.id, 'p14nullr1');
  assert.equal(plannedAhead(pills, logs, at('14T10:00'), 1).length, 1);
});

test('a routine with nothing left in its period leaves the list beside the calendar (Wim, 2026-12-26)', () => {
  const log = (routine, d, time, state = 'done', count = 1) => ({ id: `${routine}${d}${time}${state}`, routine, day: `2026-12-${d}`, time, state, count });
  // Pills at 08:00 and 20:00: only after the last one, a skipped one counts too, and tomorrow it is back.
  assert.equal(finishedNow(pills, [log('r1', 14, '08:00')], at('14T10:00')), false);
  assert.equal(finishedNow(pills, [log('r1', 14, '08:00'), log('r1', 14, '20:00', 'skipped')], at('14T10:00')), true);
  assert.equal(finishedNow(pills, [log('r1', 14, '08:00'), log('r1', 14, '20:00', 'planned')], at('14T10:00')), false);
  assert.equal(finishedNow(pills, [log('r1', 14, '08:00'), log('r1', 14, '20:00')], at('15T07:00')), false);
  // Not due today: it stays, to plan.
  const mondays = normalizeRoutine({ id: 'r1', name: 'Pillen', repeat: 'days', days: [1], times: ['08:00'] });
  assert.equal(finishedNow(mondays, [], at('16T08:00')), false);
  // 3 times a week (14 December 2026 is a Monday): gone once the target is met, back the next week.
  assert.equal(finishedNow(sport, [log('r3', 14, null), log('r3', 15, null)], at('15T10:00')), false);
  const met = [log('r3', 14, null), log('r3', 15, null, 'done', 2)];
  assert.equal(finishedNow(sport, met, at('15T10:00')), true);
  assert.equal(finishedNow(sport, met, at('21T10:00')), false);
  assert.equal(finishedNow(sport, [log('r3', 14, null), log('r3', 15, null), log('r3', 17, null, 'planned')], at('15T10:00')), false);
});

test('a category round-trips through Notion only when the database has the column', () => {
  const r = normalizeRoutine({ id: 'r1', name: 'Pil', category: '  Medicatie ' });
  assert.equal(r.category, 'Medicatie');
  assert.equal('Categorie' in routineProps(r), false);
  const props = routineProps(r, { category: true });
  assert.deepEqual(props.Categorie, { select: { name: 'Medicatie' } });
  assert.deepEqual(routineProps({ ...r, category: '' }, { category: true }).Categorie, { select: null });
  assert.equal(routineFromPage({ id: 'r1', properties: props }).category, 'Medicatie');
  assert.equal(routineFromPage({ id: 'r1', properties: {} }).category, '');
});

test('the Routines filter hides categories and paused routines; categories sort by name', () => {
  const list = [
    normalizeRoutine({ id: 'a', name: 'A', category: 'Planten' }),
    normalizeRoutine({ id: 'b', name: 'B', category: 'Medicatie' }),
    normalizeRoutine({ id: 'c', name: 'C' }),
    normalizeRoutine({ id: 'd', name: 'D', category: 'Medicatie', paused: true }),
  ];
  assert.deepEqual(routineCategories(list), ['Medicatie', 'Planten']);
  const ids = (f) => filterRoutines(list, normalizeRoutinesFilter(f)).map((r) => r.id);
  assert.deepEqual(ids(null), ['a', 'b', 'c', 'd']);
  assert.deepEqual(ids({ hidden: ['Medicatie'] }), ['a', 'c']);
  assert.deepEqual(ids({ hidden: [''] }), ['a', 'b', 'd']);
  assert.deepEqual(ids({ paused: false }), ['a', 'b', 'c']);
  assert.equal(routinesFilterOn(normalizeRoutinesFilter(null)), false);
  assert.equal(routinesFilterOn(normalizeRoutinesFilter({ paused: false })), true);
  assert.equal(routinesFilterOn(normalizeRoutinesFilter({ hidden: ['x'] })), true);
});

test('grouped by category: categories by name, then without one, then paused', () => {
  const now = new Date(2026, 11, 14, 7, 0);
  const list = [
    normalizeRoutine({ id: 'a', name: 'Water', category: 'Planten', repeat: 'count', count: 2, period: 'week' }),
    normalizeRoutine({ id: 'b', name: 'Pil', category: 'Medicatie', times: ['08:00'] }),
    normalizeRoutine({ id: 'c', name: 'Backup', times: ['20:00'] }),
    normalizeRoutine({ id: 'd', name: 'Oud', paused: true }),
  ];
  const secs = categorySections(overview(list, [], now));
  assert.deepEqual(secs.map((s) => s.category), ['Medicatie', 'Planten', '', null]);
  assert.deepEqual(secs.map((s) => s.items.map((x) => x.kind)), [['today'], ['count'], ['today'], ['paused']]);
});

test('supply: decimals per tick-off, a pack, one warning (count left wins over days)', () => {
  assert.equal(normalizeSupply(null), null);
  assert.equal(normalizeSupply({ stock: '' }), null);
  assert.deepEqual(normalizeSupply({ stock: '111', unit: ' pil(len) ', per: '1.5', pack: '28', warnLeft: '', warnDays: '7' }), { stock: 111, unit: 'pil(len)', per: 1.5, pack: 28, warnLeft: null, warnDays: 7 });
  const s = normalizeSupply({ stock: 5, per: 0, pack: -1, warnLeft: 3, warnDays: 7 });
  assert.equal(s.per, 1);
  assert.equal(s.pack, null);
  assert.equal(s.warnLeft, 3);
  assert.equal(s.warnDays, null);
});

test('supply: a tick-off uses [per] for each count, undo or skip gives it back, past days never change it', () => {
  const sert = normalizeRoutine({ id: 's', name: 'Sertraline', times: ['08:00'], supply: { stock: 111, per: 1.5 } });
  const today = '2026-12-14';
  const entry = { day: today, time: '08:00', state: 'done', count: 1 };
  assert.equal(stockDelta(sert, null, entry, today), -1.5);
  assert.equal(stockDelta(sert, entry, null, today), 1.5);
  assert.equal(stockDelta(sert, entry, { ...entry, state: 'skipped' }, today), 1.5);
  assert.equal(stockDelta(sert, null, { ...entry, state: 'skipped' }, today), 0);
  assert.equal(stockDelta(sert, { ...entry, count: 2 }, { ...entry, count: 3 }, today), -1.5);
  assert.equal(stockDelta(sert, null, { ...entry, day: '2026-12-13' }, today), 0);
  assert.equal(stockDelta(pills, null, entry, today), 0);
});

test('supply: days left from the schedule, low at the warning or when gone, Aangevuld adds a pack', () => {
  const r = (supply, extra = {}) => normalizeRoutine({ id: 'x', name: 'X', times: ['08:00', '20:00'], supply, ...extra });
  assert.equal(usesPerDay(r(null)), 2);
  assert.equal(usesPerDay(normalizeRoutine({ repeat: 'count', count: 3, period: 'week' })), 3 / 7);
  assert.equal(daysLeft(r({ stock: 21, per: 1.5 })), 7);
  assert.equal(daysLeft(r(null)), null);
  assert.equal(supplyLow(r({ stock: 21, per: 1.5, warnDays: 7 })), true);
  assert.equal(supplyLow(r({ stock: 30, per: 1.5, warnDays: 7 })), false);
  assert.equal(supplyLow(r({ stock: 5, warnLeft: 5 })), true);
  assert.equal(supplyLow(r({ stock: 6, warnLeft: 5 })), false);
  assert.equal(supplyLow(r({ stock: 0 })), true);
  assert.equal(supplyLow(r({ stock: 3 })), false);
  assert.equal(restocked(r({ stock: 2.5, pack: 28 })), 30.5);
  assert.equal(restocked(r({ stock: 2.5 })), null);
  assert.equal(formatStock(1.5, 'en'), '1.5');
  assert.equal(formatStock(6, 'nl'), '6');
});

test('supply: Notion columns in the database language, read back from a page', () => {
  const db = supplyDbProps();
  assert.ok(db.Voorraad && db.Eenheid);
  const props = supplyProps({ stock: 111, unit: 'pil(len)', per: 1.5, pack: null });
  assert.equal(props.Voorraad.number, 111);
  const page = { id: 'p', properties: { ...routineProps(normalizeRoutine({ name: 'Sertraline', times: ['08:00'] })), ...props } };
  assert.equal(hasSupplyColumns(page), true);
  const back = routineFromPage(page);
  assert.equal(back.supply.stock, 111);
  assert.equal(back.supply.per, 1.5);
});

test('supply: a low supply reminds once a day, at the first time, even without Herinneren', () => {
  const low = normalizeRoutine({ id: 'l', name: 'Low', times: ['08:00'], remind: false, supply: { stock: 2, warnLeft: 5 } });
  const count = normalizeRoutine({ id: 'c', name: 'C', repeat: 'count', count: 2, period: 'day', remind: false, supply: { stock: 0 } });
  const list = routineReminders([low, count, { ...low, id: 'p', paused: true }], [], at('14T07:00'), 24 * 3600000).filter((r) => r.supply);
  assert.deepEqual(list.map((r) => [r.routine.id, r.day, r.time, r.id.endsWith(':s')]), [
    ['l', '2026-12-14', '08:00', true],
    ['c', '2026-12-14', SUPPLY_REMIND_AT, true],
  ]);
});

test('Blijven herinneren: an open moment repeats until the next open moment of the day takes over', () => {
  const twice = normalizeRoutine({ id: 'r8', name: 'Pillen', times: ['21:00', '22:00'], keep: true });
  const list = routineReminders([twice], [done('r8', 14, '22:00')], at('14T20:00'), 6 * 3600000);
  // 22:00 is done, so 21:00 keeps reminding until midnight.
  assert.deepEqual(list.map((r) => `${r.time} ${new Date(r.at).toTimeString().slice(0, 5)}`), ['21:00 21:00', '21:00 21:30', '21:00 22:00', '21:00 22:30', '21:00 23:00', '21:00 23:30']);
  const open = routineReminders([twice], [], at('14T20:00'), 6 * 3600000);
  assert.deepEqual(open.map((r) => `${r.time} ${new Date(r.at).toTimeString().slice(0, 5)}`), ['21:00 21:00', '21:00 21:30', '22:00 22:00', '22:00 22:30', '22:00 23:00', '22:00 23:30']);
});

test('countDue: the times of a count routine are spread over its period, not all at its end', () => {
  const gym = normalizeRoutine({ id: 'g1', name: 'Fitness', repeat: 'count', count: 2, period: 'week' });
  // Week of Monday 14 December: 2 per week are due on Monday and Thursday.
  assert.equal(countDue(gym, [], at('14T07:00')), '2026-12-14');
  assert.equal(countDue(gym, [done('g1', 14)], at('15T07:00')), '2026-12-17');
  assert.equal(countDueNow(gym, [done('g1', 14)], at('16T07:00')), false);
  assert.equal(countDueNow(gym, [done('g1', 14)], at('17T07:00')), true);
  // Behind (nothing done by Saturday): due at once; the target reached: nothing due.
  assert.equal(countDueNow(gym, [], at('19T07:00')), true);
  assert.equal(countDue(gym, [done('g1', 14), done('g1', 17)], at('18T07:00')), null);
  // A time planned from today on counts as covered; one planned on a past day does not.
  const planned = (d) => ({ id: `p${d}`, routine: 'g1', day: `2026-12-${d}`, time: null, state: 'planned', count: 1 });
  assert.equal(countDue(gym, [planned(18)], at('15T07:00')), '2026-12-17');
  assert.equal(countDue(gym, [planned(14)], at('15T07:00')), '2026-12-14');
  // The week start follows the setting (Sunday 13 December).
  assert.equal(countDue(gym, [done('g1', 13)], at('14T07:00'), 0), '2026-12-16');
  // 3 per week: days 1, 3 and 5; 4 per month (31 days): the 1st, 8th, 16th and 24th.
  const three = normalizeRoutine({ id: 'g3', name: 'Lopen', repeat: 'count', count: 3, period: 'week' });
  assert.equal(countDue(three, [done('g3', 14), done('g3', 15)], at('15T20:00')), '2026-12-18');
  const month = normalizeRoutine({ id: 'm4', name: 'Plantjes', repeat: 'count', count: 4, period: 'month' });
  assert.equal(countDue(month, [done('m4', 1), done('m4', 2), done('m4', 3)], at('10T07:00')), '2026-12-24');
  // Not a count routine: never.
  assert.equal(countDue(pills, [], at('14T07:00')), null);
});

test('nextDue: the first day after today a routine is due again', () => {
  const now = at('14T07:00'); // a Monday
  const next = (r, when = now) => nextDue(normalizeRoutine({ id: 'n', name: 'n', ...r }), when);
  assert.equal(next({ repeat: 'daily' }), '2026-12-15');
  assert.equal(next({ repeat: 'days', days: [1, 4] }), '2026-12-17');
  assert.equal(next({ repeat: 'days', days: [1] }), '2026-12-21');
  assert.equal(next({ repeat: 'every', every: 30, from: '2026-12-13' }), '2027-01-12');
  assert.equal(next({ repeat: 'every', every: 3, from: '2026-12-12' }), '2026-12-15');
  assert.equal(next({ repeat: 'every', every: 3, from: '2026-12-20' }), '2026-12-20');
  assert.equal(next({ repeat: 'daily', paused: true }), null);
  assert.equal(next({ repeat: 'count', count: 2, period: 'week' }), null);
});

test('planSections: the routines beside the calendar follow the grouping', () => {
  const plants = normalizeRoutine({ id: 'r9', name: 'Planten', times: ['18:00'], repeat: 'days', days: [3], category: 'Huis' });
  const vit = normalizeRoutine({ id: 'r10', name: 'Vitamines', times: ['09:00'], category: 'Gezondheid' });
  const off = normalizeRoutine({ id: 'r11', name: 'Weg', times: ['10:00'], paused: true });
  const list = [pills, water, sport, plants, vit, off];
  const now = at('14T07:00'); // a Monday: Planten (Wednesday) is not due today
  const show = (secs) => secs.map((s) => `${s.kind === 'category' ? s.category || '-' : s.kind}: ${s.routines.map((r) => r.name).join(', ')}`);
  // Sporten (3 per week) is due on Monday, its first time.
  assert.deepEqual(show(planSections(list, [], 'period', now)), ['today: Pillen, Vitamines, Sporten', 'day: Water', 'other: Planten']);
  // Done once on Monday: the next time is due on Wednesday, so Tuesday it waits under Deze week.
  assert.deepEqual(show(planSections(list, [done('r3', 14)], 'period', at('15T07:00'))), ['today: Pillen, Vitamines', 'day: Water', 'week: Sporten', 'other: Planten']);
  assert.deepEqual(show(planSections(list, [], 'category', now)), ['Gezondheid: Vitamines', 'Huis: Planten', '-: Pillen, Sporten, Water']);
});

test('the user’s order: routines and categories (Volgorde), the rest by name, no category last', () => {
  const a = normalizeRoutine({ id: 'aa-1', name: 'Alfa', times: ['08:00'], category: 'Huis' });
  const b = normalizeRoutine({ id: 'bb-2', name: 'Beta', times: ['08:00'], category: 'Medicatie' });
  const c = normalizeRoutine({ id: 'cc-3', name: 'Gamma', times: ['08:00'] });
  const d = normalizeRoutine({ id: 'dd-4', name: 'Delta', repeat: 'count', count: 2, period: 'week', category: 'Medicatie' });
  const order = { routineOrder: ['cc3', 'bb-2', 'gone'], routineCatOrder: ['Medicatie', 'weg'] };
  assert.deepEqual(sortRoutines([a, b, c, d], order).map((r) => r.name), ['Gamma', 'Beta', 'Alfa', 'Delta']);
  assert.deepEqual(sortRoutines([d, c, b, a], null).map((r) => r.name), ['Alfa', 'Beta', 'Delta', 'Gamma']);
  assert.deepEqual(['', 'Huis', 'Medicatie'].sort(categoryRank(order)), ['Medicatie', 'Huis', '']);
  assert.deepEqual(routineCategories([a, b, c], order), ['Medicatie', 'Huis']);
  // Routines at the same time follow the order; the sections beside the calendar and the category groups too.
  const now = at('14T07:00');
  assert.deepEqual(overview([a, b, c, d], [], now, 1, order).today.map((x) => x.routine.name), ['Gamma', 'Beta', 'Alfa']);
  assert.deepEqual(categorySections(overview([a, b, c, d], [], now, 1, order), order).map((x) => x.category), ['Medicatie', 'Huis', '']);
  assert.deepEqual(planSections([a, b, c, d], [], 'category', now, 1, order).map((x) => `${x.category}: ${x.routines.map((r) => r.name).join(', ')}`), ['Medicatie: Beta, Delta', 'Huis: Alfa', ': Gamma']);
  assert.equal(routineRank(order)(c, b), -1);
  // The Volgorde page: one group, or one per category; a move keeps the other groups as they are.
  assert.deepEqual(orderGroups([a, b, c, d], order, 'period').map((g) => g.routines.map((r) => r.name)), [['Gamma', 'Beta', 'Alfa', 'Delta']]);
  const groups = orderGroups([a, b, c, d], order, 'category');
  assert.deepEqual(groups.map((g) => g.category), ['Medicatie', 'Huis', '']);
  const moved = moveInGroups(groups, 0, 1, 0);
  assert.deepEqual(moved.map((r) => r.name), ['Delta', 'Beta', 'Alfa', 'Gamma']);
  assert.deepEqual(withRoutineOrder({ x: 1 }, moved), { x: 1, routineOrder: ['dd4', 'bb2', 'aa1', 'cc3'] });
  assert.deepEqual(withCategoryOrder({}, ['Huis', '', 'Medicatie']), { routineCatOrder: ['Huis', 'Medicatie'] });
  assert.deepEqual(moveInGroups(groups, 0, 5, 0).map((r) => r.name), ['Beta', 'Delta', 'Alfa', 'Gamma']);
});

test('plannedNow: planned in the current period (Niet ingepland beside the calendar)', () => {
  const now = at('14T07:00');
  const plan = (routine, d, time = '10:00') => ({ id: `p${routine}${d}`, routine, day: `2026-12-${d}`, time, state: 'planned', count: 1 });
  assert.equal(plannedNow(pills, [], now), false);
  assert.equal(plannedNow(pills, [plan('r1', 14)], now), true);
  assert.equal(plannedNow(pills, [plan('r1', 15)], now), false);
  assert.equal(plannedNow({ ...pills, always: true }, [], now), true);
  // Sporten (per week, Monday 14 to Sunday 20): a page Ingepland on Friday counts this week.
  assert.equal(plannedNow(sport, [plan('r3', 18, null)], now), true);
  assert.equal(plannedNow(sport, [plan('r3', 21, null)], now), false);
});

test('the Planning card holds several moments: removed or cleared ones leave, changed ones move, added ones are planned', () => {
  const m1 = { id: 'rt:a', day: '2026-12-16', time: '11:00' };
  const m2 = { id: 'rt:b', day: '2026-12-18', time: null };
  const m3 = { id: 'rt:c', day: '2026-12-19', time: '09:00' };
  const start = [
    { m: m1, when: { day: '2026-12-16', start: '11:00', end: '12:30' }, free: false },
    { m: m2, when: { day: '2026-12-18', start: '', end: '' }, free: false },
    { m: m3, when: { day: '2026-12-19', start: '09:00', end: '' }, free: false },
  ];
  // Nothing touched: nothing to do (free on a whole-day moment doesn't count).
  assert.deepEqual(planChanges(start, start.map((e, i) => (i === 1 ? { ...e, free: true } : e))), []);
  const ops = planChanges(start, [
    { m: m1, when: { day: '2026-12-17', start: '11:00', end: '12:30' }, free: false },
    { m: m3, when: { day: '', start: '', end: '' }, free: false },
    { m: null, when: { day: '2026-12-20', start: '18:00', end: '19:00' }, free: true },
    { m: null, when: { day: '', start: '', end: '' }, free: false },
  ]);
  assert.deepEqual(ops, [
    { op: 'move', m: m1, when: { day: '2026-12-17', start: '11:00', end: '12:30' }, free: false },
    { op: 'unplan', m: m2 },
    { op: 'unplan', m: m3 },
    { op: 'plan', when: { day: '2026-12-20', start: '18:00', end: '19:00' }, free: true },
  ]);
  // Only busy/free changed on a timed moment: it moves to the same time with the new choice.
  assert.deepEqual(planChanges([start[0]], [{ ...start[0], free: true }]), [{ op: 'move', m: m1, when: start[0].when, free: true }]);
});

test('Wissen on a Planning row: several rows lose that row, the only row is emptied and leaves the calendar on Opslaan', () => {
  const m1 = { id: 'rt:a', day: '2026-12-16', time: '11:00' };
  const m2 = { id: 'rt:b', day: '2026-12-18', time: null };
  const a = { key: 'a', m: m1, when: { day: '2026-12-16', start: '11:00', end: '12:30' }, free: false };
  const b = { key: 'b', m: m2, when: { day: '2026-12-18', start: '', end: '' }, free: true };
  assert.deepEqual(clearPlanRow([a, b], 0), [b]);
  const only = clearPlanRow([a], 0);
  assert.deepEqual(only, [{ ...a, when: { day: '', start: '', end: '' } }]);
  assert.deepEqual(planChanges([a], only), [{ op: 'unplan', m: m1 }]);
});

test('offline copy: the loaded routines of the same databases, without moments still being written', () => {
  const routines = { list: [pills, { ...water, id: 'tmp-1' }], logs: [done('r1', 14, '08:00'), { ...done('r1', 14, '20:00'), id: 'tmp-2' }, { ...done('r2', 14), id: 'local-3' }], loaded: true };
  const vocab = { key: 'x', db: { props: {} }, log: { log: {} } };
  const packed = packRoutinesCache('db|log', routines, vocab, { hc: true });
  assert.deepEqual(packed.list.map((r) => r.id), ['r1']);
  assert.deepEqual(packed.logs.map((l) => l.id), ['r11408:00', 'local-3']);
  const back = unpackRoutinesCache(JSON.parse(JSON.stringify(packed)), 'db|log');
  assert.deepEqual(back.list, JSON.parse(JSON.stringify(packed.list)));
  assert.deepEqual(back.logs.length, 2);
  assert.deepEqual(back.vocab, vocab);
  assert.deepEqual(back.columns, { hc: true });
  // Other databases, nothing loaded yet or a broken copy: nothing.
  assert.equal(unpackRoutinesCache(packed, 'db|other'), null);
  assert.equal(packRoutinesCache('db|log', { ...routines, loaded: false }), null);
  assert.equal(packRoutinesCache('', routines), null);
  assert.equal(unpackRoutinesCache({ key: 'db|log', list: 'x', logs: [] }, 'db|log'), null);
  assert.equal(unpackRoutinesCache(null, 'db|log'), null);
  assert.equal(unpackRoutinesCache({ ...packed, vocab: { db: null } }, 'db|log').vocab, null);
});

test('a load keeps the tick-offs that wait in the offline queue', () => {
  const loaded = [done('r1', 14, '08:00')];
  const shown = [{ ...done('r1', 14, '20:00'), id: 'local-1' }, done('r1', 13, '08:00')];
  const out = keepWaitingLogs(loaded, shown, (id) => id.startsWith('local-'));
  assert.deepEqual(out.map((l) => l.id), ['local-1', 'r11408:00']);
  assert.deepEqual(keepWaitingLogs(loaded, [], () => true), loaded);
});

test('Blijven herinneren: a moment keeps reminding after it counts as missed, until midnight or done', () => {
  const keep = normalizeRoutine({ id: 'r5', name: 'Medicatie', times: ['20:00'], keep: true });
  const times = (now, logs = []) => routineReminders([keep], logs, now, 6 * 3600000).map((r) => new Date(r.at).toTimeString().slice(0, 5));
  // Planned again at 21:10 (more than an hour after 20:00): the repeats go on.
  assert.deepEqual(times(at('14T21:10')), ['21:30', '22:00', '22:30', '23:00', '23:30']);
  assert.deepEqual(times(at('14T21:10'), [done('r5', 14, '20:00')]), []);
  // Without Blijven herinneren nothing comes once its time passed.
  assert.deepEqual(routineReminders([{ ...keep, keep: false }], [], at('14T21:10'), 6 * 3600000), []);
  // A missed moment of an earlier time stops where the next time of the day takes over.
  const twice = normalizeRoutine({ id: 'r8', name: 'Pillen', times: ['08:00', '20:00'], keep: true });
  assert.deepEqual(routineReminders([twice], [], at('14T21:10'), 3 * 3600000).map((r) => `${r.time} ${new Date(r.at).toTimeString().slice(0, 5)}`), ['20:00 21:30', '20:00 22:00', '20:00 22:30', '20:00 23:00', '20:00 23:30']);
});

// Wim, 2026-12-20: a planned routine whose moment passed undone is no overdue item: no red. Being past fades nothing (Wim, 2026-12-29).
test('calendar: only a done or skipped moment is lighter, a missed one is not', () => {
  const planned = { id: 'p1', routine: 'r3', day: '2026-12-18', time: '10:00', state: 'planned', count: 1 };
  const [m] = calendarMoments([sport], [planned], day(18), at('20T09:00'));
  assert.equal(m.state, 'missed');
  assert.equal(calendarSettled(m.state), false);
  assert.equal(calendarSettled('done'), true);
  assert.equal(calendarSettled('skipped'), true);
  assert.equal(calendarSettled('planned'), false);
  assert.equal(calendarSettled('open'), false);
});

test('a moment ticked on two devices leaves the next one open (audit 2026-12-22, round 14)', () => {
  const r = normalizeRoutine({ id: 'aaaa', name: 'Pil', times: ['08:00', '20:00'] });
  const l = (id, time) => ({ id, routine: 'aaaa', day: '2026-12-22', time, state: 'done', count: 1 });
  const at = new Date(2026, 11, 22, 9);
  assert.deepEqual(momentStates(r, at, [l('1', '08:00'), l('2', '08:00')], at).map((m) => m.state), ['done', 'open']);
  // A page of a time the routine no longer has still counts for the first moment left.
  assert.deepEqual(momentStates(r, at, [l('1', '08:00'), l('2', '19:00')], at).map((m) => m.state), ['done', 'done']);
});

test('"every n days" without a start day counts from the day it was made, else today (audit 2026-12-23, round 1)', () => {
  const props = { Naam: { title: [{ plain_text: 'Plant' }] }, Herhalen: { select: { name: 'Om de X dagen' } }, 'Om de': { number: 3 }, Vanaf: { date: null } };
  const from = (extra) => normalizeRoutine({ repeat: 'every', every: 3, from: null, ...extra }).from;
  assert.match(from({}), /^\d{4}-\d{2}-\d{2}$/);
  const r = routineFromPage({ id: 'r1', created_time: '2026-12-10T12:00:00.000Z', properties: props });
  assert.deepEqual([r.repeat, r.from], ['every', '2026-12-10']);
  // The day it was here, not in London.
  assert.equal(routineFromPage({ id: 'r1', created_time: '2026-12-10T23:30:00.000Z', properties: props }).from, '2026-12-11');
  assert.equal(isDue(r, day(13)), true);
  assert.equal(isDue(r, day(14)), false);
});

test('a skipped moment leaves the rest of the day, and today never breaks the streak (audit 2026-12-23, round 8)', () => {
  const skip = (d, time) => ({ ...done('r1', d, time), state: 'skipped' });
  const logs = [done('r1', 12, '08:00'), done('r1', 12, '20:00'), done('r1', 13, '08:00'), skip(13, '20:00')];
  assert.equal(streak(pills, logs, at('14T07:00')), 2);
  // 08:00 today is missed by now: yesterday's streak still stands.
  assert.equal(streak(pills, logs, at('14T19:00')), 2);
  assert.equal(streak(pills, logs, at('15T07:00')), 0);
});

test('another time for a routine brings no old ticks into the calendar (audit 2026-12-23, round 9)', () => {
  const later = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['09:00'] });
  const now = at('14T21:00');
  assert.deepEqual(calendarMoments([later], [done('r1', 14, '08:00'), done('r1', 13, '08:00')], day(14), now), []);
  // One that was planned has its event, whatever its time.
  const planned = { ...done('r1', 14, '08:00'), event: { calId: 'c', id: 'e' } };
  assert.deepEqual(calendarMoments([later], [planned], day(14), now).map((m) => [m.time, m.state]), [['08:00', 'done']]);
  // A counted routine's page only has a time when it was planned.
  assert.deepEqual(calendarMoments([sport], [done('r3', 14, '18:00')], day(14), now).map((m) => m.state), ['done']);
});

test('+1 is about the planned moment: the opened one, else the one of today (audit 2026-12-23, round 9)', () => {
  const plan = (id, routine, d, time) => ({ id, routine, day: `2026-12-${d}`, time, state: 'planned', count: 1 });
  const logs = [plan('late', 'r3', 14, '18:00'), plan('early', 'r3', 14, '07:00'), plan('past', 'r3', 12, '18:00'), plan('next', 'r3', 15, '18:00')];
  const now = at('14T09:00');
  assert.equal(countedMoment(sport, null, logs, now).log.id, 'early');
  assert.equal(countedMoment(sport, { log: logs[2] }, logs, now).log.id, 'past');
  assert.equal(countedMoment(sport, { log: logs[3] }, logs, now).log.id, 'early');
  assert.equal(countedMoment(sport, null, [logs[2], logs[3]], now), null);
  // Per day: the glass of tonight is still to come.
  const glasses = [plan('w1', 'r2', 14, '20:00')];
  assert.equal(countedMoment(water, null, glasses, now), null);
  assert.equal(countedMoment(water, null, glasses, at('14T20:00')).log.id, 'w1');
});

test('a routine history is newest first, without planned moments, and Health Connect entries stay (Wim, 2026-12-27)', () => {
  const r = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'] });
  const log = (id, day, time, more = {}) => ({ id, routine: 'r1', day, time, state: 'done', count: 1, ...more });
  const logs = [log('a', '2026-12-22', '20:00'), log('b', '2026-12-24', '08:00', { state: 'planned' }), log('c', '2026-12-23', '08:00', { hc: ['x'] }), log('d', '2026-12-23', '20:00'), log('e', '2026-12-23', '20:00', { routine: 'r2' })];
  assert.deepEqual(routineHistory(r, logs).map((l) => l.id), ['d', 'c', 'a']);
  assert.deepEqual(routineHistory(r, logs, 1).map((l) => l.id), ['d']);
  assert.deepEqual(routineHistory(r, logs).map(canDeleteLog), [true, false, true]);
});

// The figures of a routine's past, by the schedules it had then (Wim, 2026-12-29).
const both = (...days) => days.flatMap((d) => [done('r1', d, '08:00'), done('r1', d, '20:00')]);
const changed = (r, patch, when, logs = []) => {
  const next = normalizeRoutine({ ...r, ...patch });
  return { ...next, history: historyAfter(r, next, logs, at(when)) };
};

test('past schedules survive the trip to their column and back; other text in it is left out', () => {
  const text = ['< 2026-12-01: daily 08:00 20:00', '< 2026-12-05: days 1,3 08:00', '< 2026-12-08: every 3 2026-11-01 09:30 paused', '< 2026-12-10: count 3 week', '< 2026-12-11: daily paused'].join('\n');
  assert.equal(formatHistory(parseHistory(text)), text);
  assert.deepEqual(parseHistory('hello\n< 2026-12-01: sometimes\n\n< 2026-12-02: daily'), [{ until: '2026-12-02', repeat: 'daily', times: [], paused: false }]);
  assert.deepEqual(parseHistory(''), []);
});

test('a schedule is kept for the days before a change, a pause or the end of one, once a day', () => {
  const lines = (r) => formatHistory(r.history).split('\n').filter(Boolean);
  assert.deepEqual(lines(changed(pills, { name: 'Pil', remind: false }, '14T10:00')), []);
  const more = changed(pills, { times: ['08:00', '12:00', '20:00'] }, '14T10:00');
  assert.deepEqual(lines(more), ['< 2026-12-14: daily 08:00 20:00']);
  const again = changed(more, { times: ['09:00'] }, '14T12:00');
  assert.deepEqual(lines(again), ['< 2026-12-14: daily 08:00 20:00']);
  assert.deepEqual(lines(changed(again, { times: ['08:00', '20:00'] }, '14T13:00')), []);
  const paused = changed(more, { paused: true }, '16T10:00');
  assert.deepEqual(lines(changed(paused, { paused: false }, '20T10:00')), ['< 2026-12-14: daily 08:00 20:00', '< 2026-12-16: daily 08:00 12:00 20:00', '< 2026-12-20: daily 08:00 12:00 20:00 paused']);
  // Made today: there is no past yet.
  assert.deepEqual(lines(changed({ ...pills, created: '2026-12-14' }, { times: [] }, '14T10:00')), []);
  // Paused by an app that didn't keep it: it ran up to the last time.
  assert.deepEqual(lines(changed({ ...pills, paused: true }, { paused: false }, '20T10:00', both(12))), ['< 2026-12-13: daily 08:00 20:00', '< 2026-12-20: daily 08:00 20:00 paused']);
  // Never more than a Notion text holds.
  let r = pills;
  for (let i = 0; i < 80; i++) r = { ...normalizeRoutine({ ...r, times: [i % 2 ? '08:00' : '09:00'] }), history: historyAfter(r, { ...r, times: [i % 2 ? '08:00' : '09:00'] }, [], new Date(2026, 5, i, 12)) };
  assert.ok(formatHistory(r.history).length <= 2000);
  assert.ok(r.history.length > 50);
});

test('a pause neither breaks the streak nor counts as missed', () => {
  const logs = [...both(10, 11, 12), ...both(21, 22)];
  const paused = changed(pills, { paused: true }, '13T09:00', logs);
  const on = changed(paused, { paused: false }, '20T22:30', logs);
  assert.equal(streak(paused, logs, at('18T10:00')), 3);
  assert.equal(streak(on, logs, at('23T07:00')), 5);
  assert.deepEqual(rate(on, logs, at('23T07:00'), 13), { done: 10, total: 10 });
  assert.deepEqual(grid(on, logs, at('23T07:00')).slice(-13).map((x) => x.state), ['done', 'done', ...Array(8).fill('none'), 'done', 'done', 'open']);
  // Paused after the morning's: that one counts, the evening's wasn't missed.
  const half = [...logs, done('r1', 13, '08:00')];
  assert.equal(streak(on, half, at('23T07:00')), 6);
  // Without the past schedules (an older app): as before, the pause breaks it.
  assert.equal(streak({ ...on, history: [] }, logs, at('23T07:00')), 2);
});

test('another schedule leaves the days before it as they were', () => {
  const logs = both(10, 11, 12, 13);
  const more = changed(pills, { times: ['08:00', '12:00', '20:00'] }, '13T21:00', logs);
  // The evening it changed counts by the old times: 12:00 wasn't missed.
  assert.equal(streak(more, logs, at('14T07:00')), 4);
  assert.deepEqual(rate(more, logs, at('14T07:00'), 4), { done: 8, total: 8 });
  // Not finished that day by the old times either: the new ones count.
  assert.equal(streak(more, logs.slice(0, -1), at('14T07:00')), 0);
  const days = changed(pills, { repeat: 'days', days: [1] }, '13T21:00', logs);
  assert.equal(streak(days, logs, at('14T07:00')), 4);
});

test('count routines: a pause and another target leave the weeks before as they were', () => {
  const logs = [done('r3', 1, null, 3), done('r3', 8, null, 3), done('r3', 15, null, 1), done('r3', 22, null, 5)];
  const paused = changed(sport, { paused: true }, '16T10:00', logs);
  const on = changed(paused, { paused: false }, '21T10:00', logs);
  assert.equal(streak(on, logs, at('28T10:00')), 3);
  assert.deepEqual(rate(on, logs, at('28T10:00'), 28), { done: 3, total: 3 });
  const five = changed(sport, { count: 5 }, '16T10:00', logs);
  assert.equal(streak(five, logs, at('28T10:00')), 1);
  assert.equal(streak(five, [...logs, done('r3', 17, null, 2)], at('28T10:00')), 4);
  // Counted another way before: judged by today's, so days and weeks don't mix.
  const weekly = changed(normalizeRoutine({ id: 'r3', name: 'Sporten' }), { repeat: 'count', count: 3, period: 'week' }, '21T10:00');
  assert.equal(streak(weekly, [done('r3', 15, null, 3), done('r3', 22, null, 3)], at('28T10:00')), 2);
});

test('the day of a change: a pause that ends, a raised amount and an added day miss nothing (audit 2026-12-29, round 4)', () => {
  const three = normalizeRoutine({ id: 'r2', name: 'Water', repeat: 'count', count: 3, period: 'day' });
  const logs = [...[10, 11, 12, 13].map((d) => done('r2', d, null, 3)), done('r2', 20, null, 2), done('r2', 21, null, 3)];
  const on = changed(changed(three, { paused: true }, '14T10:00', logs), { paused: false }, '20T12:00', logs);
  assert.equal(streak(on, logs, at('21T22:00')), 5);
  assert.deepEqual(rate(on, logs, at('21T22:00'), 11), { done: 4, total: 4 });
  const one = normalizeRoutine({ ...three, count: 1 });
  const raised = changed(one, { count: 3 }, '12T21:00');
  assert.equal(streak(raised, [done('r2', 11), done('r2', 12), done('r2', 13, null, 3)], at('13T22:00')), 3);
  // Monday and Wednesday, made daily on Tuesday evening.
  const twice = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00'], repeat: 'days', days: [1, 3] });
  const daily = changed(twice, { repeat: 'daily' }, '15T22:00');
  assert.equal(streak(daily, [done('r1', 9, '08:00'), done('r1', 14, '08:00'), done('r1', 16, '08:00')], at('16T10:00')), 3);
});

test('a tick of a day that is no due day any more stays in that day (audit 2026-12-29, round 5)', () => {
  const daily = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'], repeat: 'daily' });
  const logs = [done('r1', 15, '08:00')];
  const mondays = changed(daily, { repeat: 'days', days: [1] }, '15T12:00', logs);
  assert.deepEqual(pastStates(mondays, logs, at('16T10:00'))(new Date(2026, 11, 15)).map((x) => [x.time, x.state]), [['08:00', 'done']]);
});

test('a form opened earlier never puts back older past schedules', () => {
  const now = changed(pills, { times: ['09:00'] }, '14T10:00');
  const out = mergeRoutine(pills, { ...pills, name: 'Pil' }, now);
  assert.deepEqual(out.history, now.history);
  assert.equal('history' in mergeRoutine(now, { ...now, name: 'Pil' }, pills), false);
});

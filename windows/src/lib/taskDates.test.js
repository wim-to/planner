import test from 'node:test';
import assert from 'node:assert/strict';
import { offsetISO } from './dates.js';
import { NONE, PLANNER, bucketTasks, choiceField, dateOptions, datesPatch, fieldChoice, sourceDateModel, sourceDates, withDateModel, pickDate } from './taskDates.js';

process.env.TZ = 'Europe/Brussels';
const f = fieldChoice;
const model = (planWhere, planField, dueWhere, dueField) => ({ planWhere, planField, dueWhere, dueField, calendarOnly: dueWhere === 'none' });
const both = { planning: 'Gepland', deadline: 'Deadline' };

test('the date model of each kind of source, with the settings from before the choice', () => {
  assert.deepEqual(sourceDateModel({ type: 'notion' }, both), model('notion', 'Gepland', 'notion', 'Deadline'));
  assert.deepEqual(sourceDateModel({ type: 'notion' }, { planning: null, deadline: 'Deadline' }), model('planner', null, 'notion', 'Deadline'));
  assert.deepEqual(sourceDateModel({ type: 'notion' }, { planning: 'Gepland', deadline: null }), model('notion', 'Gepland', 'none', null));
  // A database without date properties: both in Planner, so its tasks still show.
  assert.deepEqual(sourceDateModel({ type: 'notion' }), model('planner', null, 'planner', null));
  assert.deepEqual(sourceDateModel({ type: 'clickup' }), model('planner', null, 'service', 'due_date'));
  assert.deepEqual(sourceDateModel({ type: 'clickup', dateIs: 'planning' }), model('service', 'due_date', 'none', null));
  // Google Tasks' date is the planning; Google's own deadline sorts it into the buckets.
  assert.deepEqual(sourceDateModel({ type: 'gtasks', dateIs: 'deadline' }), model('service', 'date', 'service', 'deadline'));
  assert.deepEqual(sourceDateModel({ type: 'gtasks', dateIs: 'planning' }), model('service', 'date', 'service', 'deadline'));
});

test('each choice is stored so that it reads back, also for a property called "none"', () => {
  const cases = [
    [{ type: 'notion' }, f('Gepland'), f('Deadline')],
    [{ type: 'notion' }, PLANNER, f('none')],
    [{ type: 'notion' }, NONE, f('Deadline')],
    [{ type: 'notion' }, NONE, PLANNER],
    [{ type: 'notion' }, PLANNER, PLANNER],
    [{ type: 'notion' }, f('Gepland'), PLANNER],
    [{ type: 'notion' }, f('Gepland'), NONE],
    [{ type: 'clickup' }, f('start_date'), f('due_date')],
    [{ type: 'clickup' }, f('due_date'), f('start_date')],
    [{ type: 'clickup' }, f('due_date'), PLANNER],
    [{ type: 'clickup' }, f('start_date'), NONE],
    [{ type: 'clickup' }, NONE, f('due_date')],
    [{ type: 'clickup' }, PLANNER, PLANNER],
    [{ type: 'gtasks' }, f('date'), NONE],
    [{ type: 'gtasks' }, PLANNER, f('date')],
    [{ type: 'gtasks' }, NONE, f('deadline')],
  ];
  for (const [src, planning, deadline] of cases) {
    const saved = JSON.parse(JSON.stringify({ ...src, ...datesPatch(src, { planning, deadline }) }));
    assert.deepEqual(sourceDates(saved, src.type === 'notion' ? saved : {}), { planning, deadline }, JSON.stringify(saved));
  }
  assert.equal(choiceField(NONE), null);
});

test('an older version of the app that changes what ClickUp\'s date is wins', () => {
  const src = { type: 'clickup', dateIs: 'deadline', ...datesPatch({ type: 'clickup' }, { planning: f('start_date'), deadline: f('due_date') }) };
  assert.equal(src.dateIs, 'deadline');
  assert.deepEqual(sourceDates({ ...src, dateIs: 'planning' }), { planning: f('due_date'), deadline: NONE });
  assert.equal(datesPatch({ type: 'clickup' }, { planning: f('due_date'), deadline: PLANNER }).dateIs, 'planning');
});

test('settings that would show the tasks nowhere, or one field twice, read as something possible', () => {
  assert.deepEqual(sourceDates({ type: 'gtasks', planFrom: 'none', dueFrom: 'none' }), { planning: NONE, deadline: PLANNER });
  assert.deepEqual(sourceDates({ type: 'gtasks', planFrom: 'planner', dueFrom: 'none' }), { planning: PLANNER, deadline: PLANNER });
  assert.deepEqual(sourceDates({ type: 'gtasks', planFrom: 'date', dueFrom: 'date' }), { planning: f('date'), deadline: NONE });
  assert.deepEqual(sourceDates({ type: 'gtasks', planFrom: 'x', dueFrom: 'x' }), { planning: f('date'), deadline: f('deadline') });
});

test("picking a field the other one uses swaps the two, so Google's deadline can be the planning", () => {
  const google = { planning: f('date'), deadline: f('deadline') };
  assert.deepEqual(pickDate(google, 'planning', f('deadline')), { planning: f('deadline'), deadline: f('date') });
  assert.deepEqual(pickDate(google, 'deadline', f('date')), { planning: f('deadline'), deadline: f('date') });
  assert.deepEqual(pickDate(google, 'deadline', PLANNER), { planning: f('date'), deadline: PLANNER });
  assert.deepEqual(pickDate({ planning: PLANNER, deadline: PLANNER }, 'planning', NONE), { planning: NONE, deadline: PLANNER });
  const src = { type: 'gtasks', ...datesPatch({ type: 'gtasks' }, pickDate(google, 'planning', f('deadline'))) };
  assert.deepEqual([src.planFrom, src.dueFrom], ['deadline', 'date']);
  const t = withDateModel({ id: 'x', src: 'gtasks', deadline: '2026-12-10', gDeadline: '2026-12-12' }, sourceDateModel(src));
  assert.deepEqual([t.ps, t.pe, t.deadline], ['2026-12-12', null, '2026-12-10']);
});

test('the drop-downs grey what would leave the tasks nowhere', () => {
  const grey = (src, dates, props) => {
    const o = dateOptions(src, dates, props);
    return [o.planning, o.deadline].map((list) => list.filter((x) => x.disabled).map((x) => x.value));
  };
  const cu = { type: 'clickup' };
  assert.deepEqual(dateOptions(cu, { planning: PLANNER, deadline: f('due_date') }).planning.map((x) => x.value), [NONE, PLANNER, f('start_date'), f('due_date')]);
  assert.deepEqual(grey(cu, { planning: PLANNER, deadline: f('due_date') }), [[], [NONE]]);
  assert.deepEqual(grey(cu, { planning: f('start_date'), deadline: f('due_date') }), [[], []]);
  assert.deepEqual(grey(cu, { planning: f('due_date'), deadline: NONE }), [[NONE, PLANNER], []]);
  assert.deepEqual(grey(cu, { planning: NONE, deadline: PLANNER }), [[], [NONE]]);
  const google = dateOptions({ type: 'gtasks' }, { planning: f('date'), deadline: f('deadline') });
  assert.deepEqual(google.planning.map((x) => x.field), [null, null, 'date', 'deadline']);
  assert.deepEqual(google.deadline.map((x) => [x.field, x.disabled]), [[null, false], [null, false], ['date', false], ['deadline', false]]);
  // A chosen property the database lost stays in its own list.
  const lost = dateOptions({ type: 'notion' }, { planning: f('Weg'), deadline: PLANNER }, ['Datum']);
  assert.deepEqual([lost.planning.map((x) => x.field), lost.deadline.map((x) => x.field)], [[null, null, 'Weg', 'Datum'], [null, null, 'Datum']]);
});

test('a planning and a deadline kept in Planner come from the planning document', () => {
  const task = { id: 'x', ps: null, pe: null, deadline: '2026-12-10' };
  const doc = { plans: { x: { ps: '2026-12-04T09:00:00.000Z', pe: '2026-12-04T10:00:00.000Z' } }, deadlines: { x: '2026-12-20' } };
  const t = withDateModel(task, sourceDateModel({ type: 'clickup' }), doc);
  assert.deepEqual([t.ps, t.deadline, t.planWhere], ['2026-12-04T09:00:00.000Z', '2026-12-10', 'planner']);
  const own = withDateModel(task, sourceDateModel({ type: 'clickup', dateIs: 'planning', planFrom: 'due_date', dueFrom: 'planner' }), doc);
  assert.deepEqual([own.ps, own.deadline, own.calendarOnly], ['2026-12-10', '2026-12-20', false]);
  assert.equal(withDateModel({ ...task, id: 'y' }, sourceDateModel({ type: 'notion' }), doc).deadline, null);
});

test('a source without a planning has none, whatever the document or the service still holds', () => {
  const t = withDateModel({ id: 'x', src: 'gtasks', deadline: '2026-12-10', gDeadline: '2026-12-12' }, sourceDateModel({ type: 'gtasks', planFrom: 'none', dueFrom: 'deadline' }), { plans: { x: { ps: '2026-12-04' } } });
  assert.deepEqual([t.ps, t.pe, t.deadline, t.serviceDate], [null, null, '2026-12-12', '2026-12-10']);
});

test("a date field of the service is the planning; a moment gets an hour", () => {
  const src = { type: 'clickup', dateIs: 'planning' };
  const day = withDateModel({ id: 'x', src: 'clickup', deadline: '2026-12-10' }, sourceDateModel(src));
  assert.deepEqual([day.ps, day.pe, day.deadline, day.calendarOnly], ['2026-12-10', null, null, true]);
  const moment = withDateModel({ id: 'x', src: 'clickup', deadline: '2026-12-10T08:00:00.000Z' }, sourceDateModel(src));
  assert.equal(moment.pe, '2026-12-10T09:00:00.000Z');
  const start = withDateModel({ id: 'x', src: 'clickup', deadline: '2026-12-10', startDate: '2026-12-08' }, sourceDateModel({ type: 'clickup', dateIs: 'deadline', planFrom: 'start_date', dueFrom: 'due_date' }));
  assert.deepEqual([start.ps, start.deadline], ['2026-12-08', '2026-12-10']);
});

test('calendar-only tasks stay out of the buckets', () => {
  assert.deepEqual(bucketTasks([{ key: 'a' }, { key: 'b', calendarOnly: true }]).map((x) => x.key), ['a']);
});

test('a Google Tasks task planned in Google shows Google\'s day, never a time of Planner\'s own', () => {
  // Wim, 2026-12-04: what can't be written to the service is read-only; an old plan is ignored.
  const plans = { x: { ps: offsetISO(new Date(2026, 11, 10, 14, 30)), pe: offsetISO(new Date(2026, 11, 10, 16, 0)) } };
  const task = withDateModel({ id: 'x', src: 'gtasks', deadline: '2026-12-10' }, sourceDateModel({ type: 'gtasks' }), { plans });
  assert.deepEqual([task.ps, task.pe, task.serviceDate], ['2026-12-10', null, '2026-12-10']);
});

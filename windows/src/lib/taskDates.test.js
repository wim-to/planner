import test from 'node:test';
import assert from 'node:assert/strict';
import { offsetISO } from './dates.js';
import { bucketTasks, sourceDateModel, withDateModel, withPlannerTime } from './taskDates.js';

process.env.TZ = 'Europe/Brussels';

test('the date model of each kind of source', () => {
  assert.deepEqual(sourceDateModel({ type: 'notion' }, { planning: 'Gepland', deadline: 'Deadline' }), { planWhere: 'notion', calendarOnly: false });
  assert.deepEqual(sourceDateModel({ type: 'notion' }, { planning: null, deadline: 'Deadline' }), { planWhere: 'planner', calendarOnly: false });
  assert.deepEqual(sourceDateModel({ type: 'notion' }, { planning: 'Gepland', deadline: null }), { planWhere: 'notion', calendarOnly: true });
  assert.deepEqual(sourceDateModel({ type: 'clickup' }), { planWhere: 'planner', calendarOnly: false });
  assert.deepEqual(sourceDateModel({ type: 'gtasks', dateIs: 'deadline' }), { planWhere: 'planner', calendarOnly: false });
  assert.deepEqual(sourceDateModel({ type: 'gtasks', dateIs: 'planning' }), { planWhere: 'service', calendarOnly: true });
});

test('a deadline-only task takes its plan from the plans document', () => {
  const t = withDateModel({ id: 'x', ps: null, pe: null, deadline: '2026-12-10' }, { planWhere: 'planner', calendarOnly: false }, { x: { ps: '2026-12-04T09:00:00.000Z', pe: '2026-12-04T10:00:00.000Z' } });
  assert.equal(t.ps, '2026-12-04T09:00:00.000Z');
  assert.equal(t.deadline, '2026-12-10');
  assert.equal(t.planWhere, 'planner');
});

test("the service's date is the planning of a planning-only task; a moment gets an hour", () => {
  const day = withDateModel({ id: 'x', deadline: '2026-12-10' }, { planWhere: 'service', calendarOnly: true });
  assert.deepEqual([day.ps, day.pe, day.deadline, day.calendarOnly], ['2026-12-10', null, null, true]);
  const moment = withDateModel({ id: 'x', deadline: '2026-12-10T08:00:00.000Z' }, { planWhere: 'service', calendarOnly: true });
  assert.equal(moment.pe, '2026-12-10T09:00:00.000Z');
});

test('calendar-only tasks stay out of the buckets', () => {
  assert.deepEqual(bucketTasks([{ key: 'a' }, { key: 'b', calendarOnly: true }]).map((x) => x.key), ['a']);
});

test('a Google Tasks task keeps the time planned in Planner on Google\'s day', () => {
  const at = new Date(2026, 11, 10, 14, 30);
  const end = new Date(2026, 11, 10, 16, 0);
  const plans = { x: { ps: offsetISO(at), pe: offsetISO(end) } };
  const task = withDateModel({ id: 'x', src: 'gtasks', deadline: '2026-12-10' }, { planWhere: 'service', calendarOnly: true }, plans);
  assert.deepEqual([task.ps, task.pe, task.serviceDate], [offsetISO(at), offsetISO(end), '2026-12-10']);
  // Moved to another day in Google: the time comes along.
  const moved = withPlannerTime('2026-12-12', plans.x);
  assert.deepEqual([moved.ps, moved.pe], [offsetISO(new Date(2026, 11, 12, 14, 30)), offsetISO(new Date(2026, 11, 12, 16, 0))]);
  // No plan, or a whole-day plan: a whole day.
  assert.deepEqual(withPlannerTime('2026-12-12', null), { ps: '2026-12-12', pe: null });
  assert.deepEqual(withPlannerTime('2026-12-12', { ps: '2026-12-10', pe: null }), { ps: '2026-12-12', pe: null });
  assert.deepEqual(withPlannerTime(null, plans.x), { ps: null, pe: null });
});

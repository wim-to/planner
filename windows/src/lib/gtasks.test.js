// Google Tasks: the client against a recorded fake `request`, the task mapping and the scope check.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createGoogleTasks, deadlineFromGoogle, dueFromGoogle, dueToGoogle, taskFromGoogleTasks } from './gtasks.js';
import { withDateModel } from './taskDates.js';
import { ApiError, isScopeError } from './google.js';

process.env.TZ = 'Europe/Brussels';

function fake(answers) {
  const calls = [];
  const request = async (service, req) => {
    calls.push({ service, ...req });
    return answers.shift();
  };
  return { request, calls };
}

test('lists and open tasks are paged through the gtasks door', async () => {
  const { request, calls } = fake([
    { status: 200, data: { items: [{ id: 'L1', title: 'Werk' }], nextPageToken: 'n' } },
    { status: 200, data: { items: [{ id: 'L2', title: 'Thuis' }] } },
    { status: 200, data: { items: [{ id: 't1', title: 'A' }] } },
    { status: 200, data: { items: [] } },
  ]);
  const g = createGoogleTasks(request);
  assert.deepEqual(await g.lists(), [{ id: 'L1', name: 'Werk' }, { id: 'L2', name: 'Thuis' }]);
  assert.equal(calls[0].service, 'gtasks');
  assert.equal(calls[0].path, 'users/@me/lists');
  assert.equal(calls[1].query.pageToken, 'n');
  assert.equal((await g.tasks('L 1')).length, 1);
  assert.equal(calls[2].path, 'lists/L%201/tasks');
  assert.equal(calls[2].query.showCompleted, false);
  await g.tasks('L1', false);
  assert.equal(calls[3].query.showCompleted, true);
  assert.equal(calls[3].query.showHidden, true);
  assert.equal(calls[2].query.showHidden, false);
  assert.equal(calls[2].query.maxResults, 100);
});

test('writes: create, patch and delete on the task path', async () => {
  const { request, calls } = fake([{ status: 200, data: { id: 'n1' } }, { status: 200, data: {} }, { status: 204, data: null }]);
  const g = createGoogleTasks(request);
  assert.deepEqual(await g.create('L', { title: 'x', due: '2026-12-01T00:00:00.000Z' }), { id: 'n1' });
  await g.patch('L', 't1', { status: 'completed' });
  await g.remove('L', 't1');
  assert.deepEqual(calls.map((c) => [c.method, c.path]), [['POST', 'lists/L/tasks'], ['PATCH', 'lists/L/tasks/t1'], ['DELETE', 'lists/L/tasks/t1']]);
  assert.deepEqual(calls[1].body, { status: 'completed' });
});

test('due: a date only, read from the first 10 characters, written at midnight UTC', () => {
  assert.equal(dueFromGoogle('2026-12-03T00:00:00.000Z'), '2026-12-03');
  assert.equal(dueFromGoogle(undefined), null);
  assert.equal(dueFromGoogle('nonsense'), null);
  assert.equal(dueToGoogle('2026-12-03'), '2026-12-03T00:00:00.000Z');
  assert.equal(dueToGoogle('2026-12-03T23:30:00.000Z'), '2026-12-04T00:00:00.000Z', 'a moment becomes its local date (Brussels)');
  assert.equal(dueToGoogle(null), null);
});

test("Google's own deadline from the Tasks API: a day, read-only, next to the date", () => {
  // As the Tasks API answered on 2026-12-06 (date 9 Dec, deadline 18 Dec).
  const api = { id: 't1', title: 'Rapport', due: '2026-12-09T00:00:00.000Z', deadline: { date: { year: 2026, month: 12, day: 18 } } };
  assert.equal(deadlineFromGoogle(api.deadline), '2026-12-18');
  assert.equal(deadlineFromGoogle(undefined), null);
  assert.equal(deadlineFromGoogle({ date: { year: 2026, month: 13, day: 1 } }), null);
  const task = withDateModel(taskFromGoogleTasks(api, { projectId: 'p', listId: 'L', plans: {} }), { planWhere: 'service', calendarOnly: false });
  assert.deepEqual([task.ps, task.serviceDate, task.deadline], ['2026-12-09', '2026-12-09', '2026-12-18']);
  const none = withDateModel(taskFromGoogleTasks({ id: 't2', due: api.due }, { projectId: 'p', listId: 'L', plans: {} }), { planWhere: 'service', calendarOnly: false });
  assert.equal(none.deadline, null);
});

test('task mapping: key, url fallback, notes, plan from the planning document, done', () => {
  const plans = { t1: { ps: '2026-12-01T09:00:00+01:00', pe: '2026-12-01T10:00:00+01:00' } };
  const a = taskFromGoogleTasks({ id: 't1', title: 'Bellen', notes: 'nr 3', due: '2026-12-05T00:00:00.000Z', status: 'needsAction', webViewLink: 'https://tasks.google.com/task/t1?sa=6' }, { projectId: 'p', listId: 'L', listName: 'Werk', plans });
  assert.equal(a.key, 'gtasks:t1');
  assert.equal(a.src, 'gtasks');
  assert.equal(a.url, 'https://tasks.google.com/task/t1?sa=6');
  assert.equal(a.notes, 'nr 3');
  assert.equal(a.deadline, '2026-12-05');
  assert.equal(a.listId, 'L');
  assert.equal(a.ps, plans.t1.ps);
  assert.equal(a.done, false);
  const b = taskFromGoogleTasks({ id: 't2', status: 'completed' }, { projectId: 'p', listId: 'L', plans: {} });
  assert.equal(b.url, 'https://tasks.google.com/task/t2');
  assert.equal(b.title, '');
  assert.equal(b.ps, null);
  assert.equal(b.done, true);
});

test('a sign-in without the Tasks scope is recognised', () => {
  const scope = new ApiError('gtasks', 403, { error: { code: 403, message: 'Request had insufficient authentication scopes.', details: [{ reason: 'ACCESS_TOKEN_SCOPE_INSUFFICIENT' }] } });
  assert.equal(isScopeError(scope), true);
  assert.equal(isScopeError(new ApiError('gtasks', 403, { error: { message: 'The caller does not have permission' } })), false);
  assert.equal(isScopeError(new ApiError('gtasks', 401, { error: { message: 'insufficient authentication scopes' } })), false);
  assert.equal(isScopeError(null), false);
});

test('a repeating task only the sync service shows opens Google Tasks itself', () => {
  const g = taskFromGoogleTasks({ id: 'abc', title: 'Afval', due: '2026-12-06T00:00:00.000Z', status: 'needsAction', gOnly: true }, { projectId: 'p', listId: 'L', plans: {} });
  assert.equal(g.url, 'https://tasks.google.com/');
  const a = taskFromGoogleTasks({ id: 't1', status: 'needsAction' }, { projectId: 'p', listId: 'L', plans: {} });
  assert.equal(a.url, 'https://tasks.google.com/task/t1');
});

test('done tasks (the summary on top of Taken): completed since the day, with their completion time', async () => {
  const since = new Date('2026-12-07T00:00:00+01:00');
  const { request, calls } = fake([{ status: 200, data: { items: [{ id: 't1', status: 'completed', completed: '2026-12-09T10:00:00.000Z' }] } }]);
  const raw = await createGoogleTasks(request).doneTasks('L1', since);
  assert.equal(calls[0].query.completedMin, since.toISOString());
  assert.equal(calls[0].query.showCompleted, true);
  assert.equal(calls[0].query.showHidden, true);
  const task = taskFromGoogleTasks(raw[0], { projectId: 'p', listId: 'L1', plans: {} });
  assert.equal(task.doneAt, '2026-12-09T10:00:00.000Z');
});

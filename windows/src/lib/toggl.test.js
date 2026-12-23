import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createToggl, followForm, togglForm, isMadeFrom, isTogglLimit, mapTogglEntries, normalizeToggl, replaceTogglEntry, scopeProjects, shouldLoad, startBillable, startProjectId, togglEditProblem, togglChanges, togglEntryBody, togglStartBody, TOGGL_EDIT_URL } from './toggl.js';

test('normalizeToggl keeps valid scopes and unknown keys, drops the rest', () => {
  assert.deepEqual(normalizeToggl({ workspaceId: 5, workspaceName: 'W', scope: 'workspace', id: 9, extra: 1 }), { workspaceId: 5, workspaceName: 'W', scope: 'workspace', id: null, name: null, extra: 1 });
  assert.equal(normalizeToggl({ workspaceId: 5, scope: 'client' }), null, 'client needs an id');
  assert.equal(normalizeToggl({ workspaceId: 0, scope: 'workspace' }), null);
  assert.equal(normalizeToggl({ workspaceId: 5, scope: 'team' }), null);
  assert.equal(normalizeToggl(null), null);
  assert.deepEqual(normalizeToggl({ workspaceId: 5, scope: 'project', id: 7, name: 'Site' }), { workspaceId: 5, workspaceName: '', scope: 'project', id: 7, name: 'Site' });
});

test('entries go to the first matching project per scope, with their account, running when the duration is negative', () => {
  const projects = [
    { id: 'p1', toggl: { workspaceId: 1, scope: 'project', id: 11 } },
    { id: 'p2', toggl: { workspaceId: 1, scope: 'client', id: 100 } },
    { id: 'p3', toggl: { workspaceId: 2, scope: 'workspace', id: null } },
  ];
  const byWs = { 1: [{ id: 11, name: 'Site', client_id: 100 }, { id: 12, name: 'App', client_id: 100 }, { id: 13, name: 'Other', client_id: 200 }] };
  const raws = [
    { id: 1, workspace_id: 1, project_id: 11, description: 'a', start: '2026-11-29T08:00:00Z', stop: '2026-11-29T09:00:00Z', duration: 3600 },
    { id: 2, workspace_id: 1, project_id: 12, description: 'b', start: '2026-11-29T10:00:00Z', stop: '2026-11-29T10:30:00Z', duration: 1800 },
    { id: 3, workspace_id: 1, project_id: 13, start: '2026-11-29T11:00:00Z', duration: 60 },
    { id: 4, workspace_id: 1, project_id: null, start: '2026-11-29T11:00:00Z', duration: 60 },
    { id: 5, workspace_id: 2, project_id: null, description: null, start: '2026-11-29T12:00:00Z', stop: null, duration: -1795000000 },
    { id: 6, workspace_id: 3, project_id: 1, start: '2026-11-29T12:00:00Z', duration: 60 },
    { id: 7, workspace_id: 2, start: '2026-11-29T12:00:00Z', duration: 60, server_deleted_at: '2026-11-29T13:00:00Z' },
  ];
  const out = mapTogglEntries(raws, projects, byWs);
  assert.deepEqual(out.map((e) => [e.id, e.projectId]), [['toggl:1', 'p1'], ['toggl:2', 'p2'], ['toggl:5', 'p3']]);
  assert.equal(out[0].togglProject, 'Site');
  assert.equal(out[0].source, 'toggl');
  assert.equal(out[0].acct, '0');
  assert.equal(out[0].workspaceId, 1);
  assert.equal(out[0].togglProjectId, 11);
  assert.equal(mapTogglEntries(raws, projects, byWs, 'a0123456789')[0].acct, 'a0123456789');
  assert.equal(out[0].url, TOGGL_EDIT_URL);
  assert.equal(out[0].end.toISOString(), '2026-11-29T09:00:00.000Z');
  assert.equal(out[2].running, true);
  assert.equal(out[2].end, null);
  assert.equal(out[2].description, '');
});

test('a stopped entry without a stop time ends its duration after its start', () => {
  const projects = [{ id: 'p', toggl: { workspaceId: 1, scope: 'workspace', id: null } }];
  const [noStop, withStop, running, broken] = mapTogglEntries(
    [
      { id: 1, workspace_id: 1, start: '2026-11-29T08:00:00Z', duration: 5400 },
      { id: 2, workspace_id: 1, start: '2026-11-29T08:00:00Z', stop: '2026-11-29T08:20:00Z', duration: 5400 },
      { id: 3, workspace_id: 1, start: '2026-11-29T08:00:00Z', duration: -1 },
      { id: 4, workspace_id: 1, start: '2026-11-29T08:00:00Z', stop: 'nonsense', duration: 600 },
    ],
    projects,
  );
  assert.equal(noStop.end.toISOString(), '2026-11-29T09:30:00.000Z');
  assert.equal(noStop.running, false);
  assert.equal(withStop.end.toISOString(), '2026-11-29T08:20:00.000Z', 'a stop time wins');
  assert.equal(running.end, null);
  assert.equal(broken.end.toISOString(), '2026-11-29T08:10:00.000Z');
});

test('shouldLoad: at most every 5 minutes for the same range, at once for a new range or Vernieuwen, never within 60 s', () => {
  const at = 1_000_000;
  assert.equal(shouldLoad(null, 'a', at), true);
  const last = { key: 'a', at };
  assert.equal(shouldLoad(last, 'a', at + 2 * 60_000), false);
  assert.equal(shouldLoad(last, 'a', at + 5 * 60_000), true);
  assert.equal(shouldLoad(last, 'b', at + 30_000), false);
  assert.equal(shouldLoad(last, 'b', at + 61_000), true);
  assert.equal(shouldLoad(last, 'a', at + 61_000, true), true);
  assert.equal(shouldLoad(last, 'a', at + 10_000, true), false);
});

test('the client reads with GET and pages through projects', async () => {
  const calls = [];
  const request = async (service, req) => {
    calls.push([service, req.method, req.path, req.query]);
    if (req.path.endsWith('/projects')) return { status: 200, data: req.query.page === 1 ? Array.from({ length: 200 }, (_, i) => ({ id: i })) : [{ id: 999 }] };
    if (req.path.endsWith('/clients')) return { status: 200, data: null };
    if (req.path === 'me/time_entries') return { status: 402, data: { message: 'limit' } };
    return { status: 200, data: [] };
  };
  const api = createToggl(request);
  assert.equal((await api.projects(5)).length, 201);
  assert.deepEqual(await api.clients(5), []);
  await assert.rejects(api.timeEntries(new Date('2026-11-01T00:00:00Z'), new Date('2026-11-08T00:00:00Z')), (e) => isTogglLimit(e));
  assert.ok(calls.every(([service, method]) => service === 'toggl' && method === 'GET'));
  assert.deepEqual(calls.at(-1)[3], { start_date: '2026-11-01T00:00:00.000Z', end_date: '2026-11-08T00:00:00.000Z' });
});

test('an edit: UTC times, the duration is stop minus start, a running entry keeps no stop', () => {
  const start = new Date('2026-11-30T08:15:00+01:00');
  const end = new Date('2026-11-30T09:45:30+01:00');
  assert.deepEqual(togglEntryBody({ description: ' Site ', projectId: 11, start, end }), { description: 'Site', project_id: 11, task_id: null, start: '2026-11-30T07:15:00Z', stop: '2026-11-30T08:45:30Z', duration: 5430 });
  assert.deepEqual(togglEntryBody({ description: '', projectId: null, start, end: null, running: true }), { description: '', project_id: null, task_id: null, start: '2026-11-30T07:15:00Z' }, 'no stop or duration: it may have been stopped elsewhere');
  assert.equal(togglEntryBody({ description: 'x', projectId: '', start, end }).project_id, null, 'no project');
  assert.equal(togglEditProblem({ start, end, running: false }), null);
  assert.equal(togglEditProblem({ start: end, end: start, running: false }), 'end');
  assert.equal(togglEditProblem({ start, end: null, running: true }), null);
  assert.equal(togglEditProblem({ start: new Date('x'), end, running: false }), 'start');
});

test('the client changes and deletes one entry in its workspace', async () => {
  const calls = [];
  const request = async (service, req) => (calls.push([service, req.method, req.path, req.body]), { status: 200, data: { id: 9 } });
  const api = createToggl(request);
  assert.deepEqual(await api.updateEntry(5, 9, { description: 'x' }), { id: 9 });
  await api.deleteEntry(5, 9);
  assert.deepEqual(calls, [
    ['toggl', 'PUT', 'workspaces/5/time_entries/9', { description: 'x' }],
    ['toggl', 'DELETE', 'workspaces/5/time_entries/9', undefined],
  ]);
});

test('after an edit the shown entry is replaced from the answer, or removed', () => {
  const list = [{ id: 'toggl:1', description: 'a' }, { id: 'toggl:2', description: 'b' }];
  assert.deepEqual(replaceTogglEntry(list, 'toggl:1', { id: 'toggl:1', description: 'A' }), [{ id: 'toggl:1', description: 'A' }, { id: 'toggl:2', description: 'b' }]);
  assert.deepEqual(replaceTogglEntry(list, 'toggl:2', null), [{ id: 'toggl:1', description: 'a' }]);
});

test('starting a Toggl timer: a running entry, and the Toggl project from the scope', () => {
  const body = togglStartBody({ workspaceId: 5, description: ' Mail ', projectId: 9, start: new Date('2026-12-03T10:00:00.123Z') });
  assert.deepEqual(body, { created_with: 'Planner', workspace_id: 5, description: 'Mail', project_id: 9, task_id: null, start: '2026-12-03T10:00:00Z', duration: -1 });
  assert.equal(togglStartBody({ workspaceId: 5, description: '', projectId: null }).project_id, null);
  const projects = [{ id: 3, name: 'Zeta', client_id: 7 }, { id: 2, name: 'Alfa', client_id: 7 }, { id: 4, name: 'Aaa', client_id: 7, active: false }, { id: 1, name: 'Ander', client_id: 8 }];
  assert.equal(startProjectId({ scope: 'project', id: 11 }, projects), 11);
  assert.equal(startProjectId({ scope: 'client', id: 7 }, projects), 2);
  assert.equal(startProjectId({ scope: 'client', id: 99 }, projects), null);
  assert.equal(startProjectId({ scope: 'workspace' }, projects), null);
});

test('a Toggl timer with a task and billable; the projects of the scope', () => {
  const body = togglStartBody({ workspaceId: 5, description: 'Mail', projectId: 9, taskId: 70, billable: true, start: new Date('2026-12-03T10:00:00Z') });
  assert.equal(body.task_id, 70);
  assert.equal(body.billable, true);
  assert.equal(togglStartBody({ workspaceId: 5, description: '', projectId: null, taskId: 70 }).task_id, null, 'no task without a project');
  assert.equal('billable' in togglStartBody({ workspaceId: 5, description: '' }), false, 'billable left to Toggl when not chosen');
  const edit = togglEntryBody({ description: 'x', projectId: 9, taskId: 70, billable: false, start: new Date('2026-12-03T10:00:00Z'), running: true });
  assert.deepEqual([edit.task_id, edit.billable], [70, false]);
  const projects = [{ id: 3, name: 'Zeta', client_id: 7 }, { id: 2, name: 'Alfa', client_id: 7 }, { id: 4, name: 'Aaa', client_id: 7, active: false }, { id: 1, name: 'Ander', client_id: 8 }];
  assert.deepEqual(scopeProjects({ scope: 'client', id: 7 }, projects).map((p) => p.id), [2, 3]);
  assert.deepEqual(scopeProjects({ scope: 'project', id: 1 }, projects).map((p) => p.id), [1]);
  assert.deepEqual(scopeProjects({ scope: 'workspace' }, projects).map((p) => p.id), [2, 1, 3]);
  assert.deepEqual(scopeProjects(null, projects), []);
});

test('startBillable: the choice, else the Toggl project\'s billable by default, else nothing', () => {
  const projects = [{ id: 1, billable: true }, { id: 2, billable: false }, { id: 3 }];
  assert.equal(startBillable(false, 1, projects), false);
  assert.equal(startBillable(true, 2, projects), true);
  assert.equal(startBillable(undefined, 1, projects), true);
  assert.equal(startBillable(null, 2, projects), false);
  assert.equal(startBillable(undefined, 3, projects), undefined);
  assert.equal(startBillable(undefined, null, projects), undefined);
  assert.equal(startBillable(undefined, 9, []), undefined);
});

test('an open form follows its entry where nothing was typed (audit 2026-12-22, round 11)', () => {
  const at = (h) => new Date(Date.UTC(2026, 11, 22, h));
  const entry = { description: 'Mail', togglProjectId: 7, togglTaskId: null, billable: false, start: at(9), end: null };
  const opened = togglForm(entry, at(10));
  const stopped = togglForm({ ...entry, end: at(12), billable: true }, at(12));
  assert.deepEqual(followForm({ ...opened, description: 'Mails' }, opened, stopped), { ...stopped, description: 'Mails' }, 'stopped on another device');
  assert.deepEqual(followForm({ ...opened, end: at(11) }, opened, stopped).end, at(11), 'the end typed here stays');
});

test('a timer started again after a stop keeps its tags', () => {
  assert.deepEqual(togglStartBody({ workspaceId: 5, description: 'x', tags: ['invoice'] }).tags, ['invoice']);
  assert.ok(!('tags' in togglStartBody({ workspaceId: 5, description: 'x' })));
});

test('an edit sends only what changed, so what changed in Toggl meanwhile stays', () => {
  const start = new Date('2026-12-22T09:00:00Z');
  const end = new Date('2026-12-22T10:00:00Z');
  const entry = { description: 'Mail', togglProjectId: 3, togglTaskId: null, billable: true, start, end, running: false };
  const same = { description: 'Mail', projectId: 3, taskId: null, billable: true, start, end };
  assert.deepEqual(togglChanges(entry, same), {});
  assert.deepEqual(togglChanges(entry, { ...same, description: 'Post' }), { description: 'Post' });
  assert.deepEqual(togglChanges(entry, { ...same, projectId: 4, taskId: 7 }), { project_id: 4, task_id: 7 });
  assert.deepEqual(togglChanges(entry, { ...same, end: new Date('2026-12-22T09:30:00Z') }), { start: '2026-12-22T09:00:00Z', stop: '2026-12-22T09:30:00Z', duration: 1800 });
  const running = { ...entry, end: null, running: true };
  assert.deepEqual(togglChanges(running, { ...same, description: 'Post', end: null }), { description: 'Post' });
  assert.deepEqual(togglChanges(running, { ...same, start: new Date('2026-12-22T08:00:00Z'), end: null }), { start: '2026-12-22T08:00:00Z' });
});

test("an entry of Toggl's list is recognized as what a lost try made (audit 2026-12-23, round 8)", () => {
  const start = new Date('2026-12-23T09:00:00.400Z');
  const body = togglStartBody({ workspaceId: 7, description: 'Mail', projectId: 42, start });
  const raw = { id: 1, workspace_id: 7, project_id: 42, description: 'Mail', start: '2026-12-23T09:00:00+00:00', stop: null };
  assert.equal(isMadeFrom(body, raw), true);
  for (const other of [{ description: 'x' }, { project_id: 1 }, { workspace_id: 8 }, { start: '2026-12-23T09:01:00Z' }, { stop: '2026-12-23T09:30:00Z' }, { server_deleted_at: 'x' }]) assert.equal(isMadeFrom(body, { ...raw, ...other }), false, JSON.stringify(other));
});

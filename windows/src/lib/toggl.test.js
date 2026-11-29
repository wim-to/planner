import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createToggl, isTogglLimit, mapTogglEntries, normalizeToggl, shouldLoad, TOGGL_EDIT_URL } from './toggl.js';

test('normalizeToggl keeps valid scopes and unknown keys, drops the rest', () => {
  assert.deepEqual(normalizeToggl({ workspaceId: 5, workspaceName: 'W', scope: 'workspace', id: 9, extra: 1 }), { workspaceId: 5, workspaceName: 'W', scope: 'workspace', id: null, name: null, extra: 1 });
  assert.equal(normalizeToggl({ workspaceId: 5, scope: 'client' }), null, 'client needs an id');
  assert.equal(normalizeToggl({ workspaceId: 0, scope: 'workspace' }), null);
  assert.equal(normalizeToggl({ workspaceId: 5, scope: 'team' }), null);
  assert.equal(normalizeToggl(null), null);
  assert.deepEqual(normalizeToggl({ workspaceId: 5, scope: 'project', id: 7, name: 'Site' }), { workspaceId: 5, workspaceName: '', scope: 'project', id: 7, name: 'Site' });
});

test('entries go to the first matching project per scope, read only, running when the duration is negative', () => {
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
  assert.equal(out[0].readOnly, true);
  assert.equal(out[0].url, TOGGL_EDIT_URL);
  assert.equal(out[0].end.toISOString(), '2026-11-29T09:00:00.000Z');
  assert.equal(out[2].running, true);
  assert.equal(out[2].end, null);
  assert.equal(out[2].description, '');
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

test('the client only sends GET calls and pages through projects', async () => {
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

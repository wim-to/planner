// Fourth audit round (docs/audit/2026-12-22/report.md): nothing of an account that leaves reaches the next one.
import { test } from 'node:test';
import assert from 'node:assert/strict';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...a) => every(...a).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const s = () => useStore.getState();
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
function platform(st) {
  const held = [];
  const accts = () => ({ google: { connected: st.on }, notion: { connected: !!st.notion }, clickup: { connected: !!st.clickup }, toggl: { connected: false }, list: { google: st.on ? [{ acct: 'main', name: st.on, main: true }] : [], notion: st.on && st.notion ? [{ acct: '0', name: st.notion }] : [], clickup: st.on && st.clickup ? [{ acct: '0', name: st.clickup }] : [], toggl: [] } });
  const p = { kind: 'web', storage: localJson(globalThis.localStorage), log: [], hold: null, release: () => held.splice(0).forEach((f) => f()), notes: [],
    accounts: async () => accts(), syncAccounts: async () => accts(),
    signOut: async (sv, a) => { if (sv === 'google' && !a) st.on = false; else st[sv] = null; },
    signIn: async (sv) => { if (sv === 'google') { st.on = 'b@x.com'; return { owner: 'new' }; } st[sv] = 'P2'; return {}; },
    completeSignIn: async () => null,
    async request(service, req) {
      p.log.push({ service, ...req, who: st.on });
      if (p.hold && (req.method || 'GET') === p.hold) await new Promise((r) => held.push(r));
      if (!st.on) return { status: 401, data: {} };
      if (service === 'sync') return req.method === 'PUT' ? { status: 200, data: { updatedAt: 5 } } : { status: 404, data: {} };
      if (req.path === 'users/me/calendarList') return { status: 200, data: { items: [{ id: 'cal', summary: 'W', primary: true, accessRole: 'owner' }] } };
      if (service === 'clickup' && req.path === 'user') return { status: 200, data: { user: { id: st.clickup === 'P2' ? 222 : 111, timezone: 'UTC' } } };
      if (service === 'clickup' && req.path === 'team') return { status: 200, data: { teams: [{ id: 't' + (st.clickup || ''), name: 'T' }] } };
      if (service === 'clickup' && req.method === 'POST') return { status: 200, data: { id: 'new', name: 'x', assignees: [] } };
      if (service === 'clickup') return { status: 200, data: { tasks: [], last_page: true } };
      if (service === 'notion' && req.path === 'users/me') return { status: 200, data: { bot: { owner: { type: 'user', user: { id: st.notion } } } } };
      if (service === 'google' && (req.method === 'DELETE')) return { status: 204, data: null };
      return { status: 404, data: {} };
    },
    notify: () => {}, getMini: async () => false, updateReady: async () => null, takeCalendarOpen: async () => [] };
  for (const n of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) p[n] = () => () => {};
  return p;
}
test('ClickUp "0" removed and another added: new task is assigned to the NEW user', async () => {
  const st = { on: 'a@x.com', clickup: 'P1' };
  const p = platform(st);
  await s().init(p);
  s().updateSettings((x) => ({ ...x, projects: [{ id: 'p1', name: 'P', sources: [{ type: 'clickup', level: 'list', id: 'L', title: 'L', mine: true }] }] }));
  await s().loadTasks();
  assert.equal(s().cu['0'].user.id, 111);
  await s().signOut('clickup', '0');
  await s().signIn('clickup', { add: true });
  p.log.length = 0;
  await s().createTask({ projectId: 'p1', sourceIndex: 0, title: 'hello' });
  const post = p.log.find((r) => r.service === 'clickup' && r.method === 'POST');
  assert.deepEqual(post.body.assignees, [222]);
});
test('sign-out while a slot dissolves: no plan of A in the planning uploaded for B', async () => {
  const st = { on: 'a@x.com', clickup: 'P1' };
  const p = platform(st);
  await s().init(p);
  await wait(1200);
  const now = new Date(); const end = new Date(+now + 7200e3);
  const mk = (id) => ({ id, key: `clickup:${id}`, src: 'clickup', title: id, planWhere: 'planner', projectId: 'p1', ps: null, pe: null });
  useStore.setState({ tasks: { 'p1#0': { list: [mk('A1'), mk('A2')] } } });
  const { slotDescription } = await import('../lib/planning.js');
  const ev = { id: 'slot', calId: 'cal', title: 'P', start: now, end, description: slotDescription('P', [{ key: 'clickup:A1', title: 'A1', url: 'https://app.clickup.com/t/A1', minutes: 60 }, { key: 'clickup:A2', title: 'A2', url: 'https://app.clickup.com/t/A2', minutes: 60 }]), projectId: 'p1' };
  useStore.setState({ events: [ev] });
  p.hold = 'DELETE';
  const run = s().removeFromSlot(s().findTask('clickup:A1'), ev);
  await wait(20);
  await s().signOut('google');
  p.hold = null; p.release();
  await run;
  p.log.length = 0;
  await s().signIn('google');
  await wait(1300);
  const puts = p.log.filter((r) => r.service === 'sync' && r.method === 'PUT' && r.path === 'planning');
  assert.deepEqual(puts.map((r) => [r.who, r.body.data.plans]), []);
});
test('statistics filter of A is gone for B', async () => {
  const st = { on: 'a@x.com' };
  await s().init(platform(st));
  s().setStatsFilter('tasks', { ...s().device.tasksStats, hidden: ['p1'], projects: ['p1'], exclude: ['p1'] });
  s().setDevice({ tasksCollapsed: ['p1'], notify: { muted: ['p1'] } });
  await s().signOut('google');
  await wait(5);
  assert.deepEqual([s().device.tasksCollapsed, s().device.notify], [[], null]);
  assert.equal(JSON.stringify(s().device.tasksStats).includes('p1'), false);
});
test('write queued for ClickUp person 1 is not sent as person 2', async () => {
  const st = { on: 'a@x.com', clickup: 'P1' };
  const p = platform(st); const req = p.request;
  let down = true;
  p.request = async (sv, r) => (sv === 'clickup' && (r.method || 'GET') !== 'GET' && down ? { status: 0, data: null } : (p.log.push({ sv, m: r.method, path: r.path, cu: st.clickup }), req(sv, r)));
  await s().init(p);
  s().updateSettings((x) => ({ ...x, projects: [{ id: 'p1', name: 'P', sources: [{ type: 'clickup', level: 'list', id: 'L', title: 'L', mine: true }] }] }));
  await s().createTask({ projectId: 'p1', sourceIndex: 0, title: 'secret of P1' });
  const q = JSON.parse(local.get('planner.outbox') || '{}'); assert.equal((q.ops || []).length, 1);
  await s().signOut('clickup', '0');
  await s().signIn('clickup', { add: true });
  down = false;
  await s().flushOutbox();
  const sent = p.log.filter((r) => r.sv === 'clickup' && r.m === 'POST');
  assert.deepEqual(sent.map((r) => r.cu), []);
});

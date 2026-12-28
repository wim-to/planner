// Where a task's planning and deadline are written, by the choice of its source (Wim, 2026-12-28).
import { test, after } from 'node:test';
import assert from 'node:assert/strict';

process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');

const ok = (data) => ({ status: 200, data });
let cuTasks = [];
let gTasks = [];
const sent = [];
/** A promise ClickUp's tasks wait for, when a test sets one. */
let wait = null;
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: false },
  clickup: { connected: true },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [{ acct: '0', name: 'a' }], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    const method = req.method || 'GET';
    if (method !== 'GET' && ['clickup', 'gtasks'].includes(service)) sent.push([method, path, req.body]);
    if (service === 'clickup') {
      if (method === 'GET' && path === 'list/L/task' && wait) await wait;
      if (path === 'user') return ok({ user: { id: 1, timezone: 'Europe/Brussels' } });
      if (path === 'team') return ok({ teams: [] });
      if (path === 'list/L/task' && method === 'GET') return ok({ tasks: cuTasks, last_page: true });
      if (path === 'list/L/task') cuTasks.push({ id: 'new', ...req.body, assignees: [] });
      return ok(path === 'list/L/task' ? cuTasks.at(-1) : {});
    }
    if (service === 'gtasks') return ok(method === 'GET' ? { items: gTasks } : {});
    if (path === 'users/me/calendarList') return ok({ items: [] });
    return ok({ items: [] });
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

const four = (y, m, d) => new Date(y, m - 1, d, 4).getTime();
async function withSource(src) {
  useStore.setState({ settings: { ...s().settings, projects: [{ id: 'P', name: 'Acme', color: '#112233', sources: [src] }] }, tasks: {} });
  await s().loadTasks({ fresh: true });
  sent.length = 0;
}
const only = () => Object.values(s().tasks)[0].list[0];

test("ClickUp's start date as the planning, its due date as the deadline: both go to ClickUp", async () => {
  cuTasks = [{ id: 'a', name: 'Offerte', status: { status: 'open', type: 'open' }, start_date: String(four(2026, 12, 28)), due_date: String(four(2026, 12, 30)) }];
  await withSource({ type: 'clickup', level: 'list', id: 'L', title: 'Lijst', mine: false, dateIs: 'deadline', planFrom: 'start_date', dueFrom: 'due_date' });
  assert.deepEqual([only().ps, only().deadline], ['2026-12-28', '2026-12-30']);
  assert.equal(await s().setPlanning(only(), '2026-12-29', null), true);
  assert.deepEqual(sent, [['PUT', 'task/a', { start_date: four(2026, 12, 29), start_date_time: false }]]);
  assert.deepEqual(s().planning.plans, {}, 'nothing of it in Planner');
  await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Nieuw', ps: '2027-01-04', deadline: '2027-01-08' });
  assert.deepEqual(sent[1][2], { name: 'Nieuw', start_date: four(2027, 1, 4), start_date_time: false, due_date: four(2027, 1, 8), due_date_time: false, assignees: [1] });
});

test('a deadline kept in Planner never goes to the service, and goes with the task', async () => {
  cuTasks = [{ id: 'b', name: 'Factuur', status: { status: 'open', type: 'open' }, due_date: String(four(2026, 12, 30)) }];
  await withSource({ type: 'clickup', level: 'list', id: 'L', title: 'Lijst', mine: false, dateIs: 'planning', planFrom: 'due_date', dueFrom: 'planner' });
  assert.deepEqual([only().ps, only().deadline], ['2026-12-30', null]);
  assert.equal(await s().updateTask(only(), { deadline: '2026-12-31' }), true);
  assert.deepEqual([sent, s().planning.deadlines, only().deadline], [[], { b: '2026-12-31' }, '2026-12-31']);
  await s().updateTask(only(), { title: 'Factuur 2', deadline: null });
  assert.deepEqual([sent, s().planning.deadlines], [[['PUT', 'task/b', { name: 'Factuur 2' }]], {}]);
  await s().updateTask(only(), { deadline: '2027-01-02' });
  await s().deleteTask(only());
  assert.deepEqual(s().planning.deadlines, {});
});

test('a deadline another device set shows at once', async () => {
  cuTasks = [{ id: 'c', name: 'Bellen', status: { status: 'open', type: 'open' } }];
  await withSource({ type: 'clickup', level: 'list', id: 'L', title: 'Lijst', mine: false, dateIs: 'planning', planFrom: 'due_date', dueFrom: 'planner' });
  useStore.setState({ planning: { ...s().planning, deadlines: { c: '2027-01-05' } } });
  assert.equal(only().deadline, '2027-01-05');
  useStore.setState({ planning: { ...s().planning, deadlines: {} } });
});

test("Google's date as the deadline: the day goes to Google, the planning stays in Planner", async () => {
  gTasks = [{ id: 'g', title: 'Bloemen', due: '2026-12-30T00:00:00.000Z', status: 'needsAction' }];
  await withSource({ type: 'gtasks', id: 'G', title: 'Lijst', planFrom: 'planner', dueFrom: 'date' });
  assert.deepEqual([only().ps, only().deadline], [null, '2026-12-30']);
  await s().updateTask(only(), { deadline: '2026-12-31' });
  assert.deepEqual(sent, [['PATCH', 'lists/G/tasks/g', { due: '2026-12-31T00:00:00.000Z' }]]);
  assert.equal(await s().setPlanning(only(), '2026-12-29T09:00:00+01:00', '2026-12-29T10:00:00+01:00'), true);
  assert.equal(sent.length, 1);
  assert.deepEqual(s().planning.plans.g, { ps: '2026-12-29T09:00:00+01:00', pe: '2026-12-29T10:00:00+01:00' });
});

test('a source without a planning is never planned', async () => {
  gTasks = [{ id: 'h', title: 'Bloemen', due: '2026-12-30T00:00:00.000Z', status: 'needsAction' }];
  await withSource({ type: 'gtasks', id: 'G', title: 'Lijst', planFrom: 'none', dueFrom: 'date' });
  assert.deepEqual([only().ps, only().deadline], [null, '2026-12-30']);
  assert.equal(await s().setPlanning(only(), '2026-12-29', null), false);
  assert.deepEqual(sent, []);
});

test('after another choice for the planning, what was saved the old way no longer lies over the tasks', async () => {
  cuTasks = [{ id: 'k', name: 'Offerte', status: { status: 'open', type: 'open' }, start_date: String(four(2026, 12, 28)), due_date: String(four(2026, 12, 30)) }];
  const src = { type: 'clickup', level: 'list', id: 'L', title: 'Lijst', mine: false, dateIs: 'deadline', planFrom: 'planner', dueFrom: 'due_date' };
  await withSource(src);
  assert.equal(await s().setPlanning(only(), '2026-12-29', null), true);
  assert.equal(only().ps, '2026-12-29');
  useStore.setState({ settings: { ...s().settings, projects: [{ ...s().settings.projects[0], sources: [{ ...src, planFrom: 'start_date' }] }] } });
  await s().loadTasks({ fresh: true });
  assert.deepEqual([only().ps, only().planWhere], ['2026-12-28', 'service']);
});

test("another device's plan that arrives while the tasks load stays in view", async () => {
  cuTasks = [{ id: 'm', name: 'Bellen', status: { status: 'open', type: 'open' }, due_date: String(four(2026, 12, 30)) }];
  await withSource({ type: 'clickup', level: 'list', id: 'L', title: 'Lijst', mine: false, dateIs: 'deadline', planFrom: 'planner', dueFrom: 'due_date' });
  let go;
  wait = new Promise((r) => (go = r));
  const load = s().loadTasks({ quiet: true });
  await new Promise((r) => setTimeout(r, 10));
  useStore.setState({ planning: { ...s().planning, plans: { m: { ps: '2026-12-29', pe: null } } } });
  go();
  wait = null;
  await load;
  assert.equal(only().ps, '2026-12-29');
});

test('undo of a ticked-off Google task brings it back, also when the list can not be read', async () => {
  gTasks = [{ id: 'u', title: 'Bloemen', status: 'needsAction' }];
  await withSource({ type: 'gtasks', id: 'G', title: 'Lijst', planFrom: 'planner', dueFrom: 'date' });
  await s().completeTask(only());
  assert.equal(only(), undefined);
  useStore.setState({ loadTasks: async () => {} });
  await s().undo();
  assert.equal(only()?.title, 'Bloemen');
});

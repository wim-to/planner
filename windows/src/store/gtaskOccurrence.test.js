// A coming occurrence of a repeating Google task, which only Google's sync service shows: ticked off through
// the Planner server, never through the Tasks API, and opened again by Ongedaan maken (2026-12-27).
import { test, after } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');

const ok = (data) => ({ status: 200, data });
/** Google's series, what was sent, and what the server answers instead (null: it does it). */
const series = {};
const sent = [];
let refusal = null;
/** What the Tasks API gives for list L, how often Google's times were read, and what a tick waits for. */
const api = { items: [], reads: 0, gate: null };
const reset = () => {
  for (const [id, date] of [['o1', '2027-01-02'], ['o2', '2027-01-03']]) series[id] = { title: 'Plants', list: 'L', date, time: null, at: null, done: false, recurring: true, series: 'S', email: 'a@x.com' };
  sent.length = 0;
  refusal = null;
  Object.assign(api, { items: [], reads: 0, gate: null });
};
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: false },
  clickup: { connected: false },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    if (req.method && req.method !== 'GET' && service.startsWith('gtask')) sent.push([service, req.path, req.body]);
    if (service === 'gtasktimes' && req.path === 'tasks' && ++api.reads) return ok({ connected: true, accounts: [{ email: 'a@x.com' }], tasks: structuredClone(series) });
    if (service === 'gtasktimes' && req.path === 'done') {
      await api.gate;
      if (refusal) return refusal;
      series[req.body.id].done = req.body.done;
      return ok({ id: req.body.id, done: req.body.done, version: 5 });
    }
    return ok({ items: service === 'gtasks' && /\/tasks(\?|$)/.test(req.path) ? structuredClone(api.items) : [] });
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
reset();
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

const shown = () => Object.values(s().tasks).flatMap((x) => x.list).map((x) => x.id);
const load = async () => {
  reset();
  useStore.setState((st) => ({ tasks: {}, undoEntry: null, settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [{ type: 'gtasks', id: 'L', title: 'L', dateIs: 'planning' }] }] } }));
  await s().loadTasks({ fresh: true });
  await s().loadGtaskTimes(true);
  return Object.values(s().tasks).flatMap((x) => x.list)[0];
};

test('a coming occurrence is ticked off alone, and undo opens it again', async () => {
  const task = await load();
  assert.deepEqual([task.id, task.gOnly, s().canComplete(task)], ['o1', true, true]);
  assert.equal(await s().completeTask(task), true);
  assert.deepEqual(sent, [['gtasktimes', 'done', { id: 'o1', done: true, email: 'a@x.com' }]]);
  assert.ok(!shown().includes('o1'));
  assert.equal(series.o2.done, false);
  await s().undo();
  assert.deepEqual(sent[1], ['gtasktimes', 'done', { id: 'o1', done: false, email: 'a@x.com', version: 5 }]);
  assert.deepEqual(shown(), ['o1']);
});

test('one Google did not tick off stays, with the reason', async () => {
  const task = await load();
  refusal = { status: 502, data: { error: 'series_changed' } };
  assert.equal(await s().completeTask(task), false);
  assert.deepEqual(shown(), ['o1']);
});

test('the screen follows a tick at once, before Google answers, and then shows the next occurrence', async () => {
  const task = await load();
  let answer;
  api.gate = new Promise((r) => (answer = r));
  const ticking = s().completeTask(task);
  await new Promise((r) => setTimeout(r, 0));
  assert.ok(!shown().includes('o1'));
  const reads = api.reads;
  answer();
  await ticking;
  assert.deepEqual(shown(), ['o2']);
  assert.equal(api.reads, reads);
});

test("the Tasks API's own occurrence ticked off: the next one shows at once, undo leaves only the first", async () => {
  await load();
  api.items = [{ id: 'api1', title: 'Plants', due: '2027-01-02T00:00:00.000Z', status: 'needsAction' }];
  await s().loadTasks({ fresh: true });
  assert.deepEqual(shown(), ['api1']);
  const task = Object.values(s().tasks).flatMap((x) => x.list)[0];
  api.items = [];
  await s().completeTask(task);
  assert.deepEqual(shown(), ['o2']);
  api.items = [{ id: 'api1', title: 'Plants', due: '2027-01-02T00:00:00.000Z', status: 'needsAction' }];
  await s().undo();
  assert.deepEqual(shown(), ['api1']);
});

test("a repeating task made in Google after its times were read shows with its time in the first load", async () => {
  await load();
  series.n1 = { title: 'New', list: 'L', date: '2027-01-02', time: '09:00', at: Date.parse('2027-01-02T08:00:00Z') / 1000, done: false, recurring: true, series: 'N', email: 'a@x.com' };
  api.items = [{ id: 'new1', title: 'New', due: '2027-01-02T00:00:00.000Z', status: 'needsAction' }];
  await new Promise((r) => setTimeout(r, 5));
  api.reads = 0;
  // Every state the screen gets: never the task without its time.
  const seen = [];
  const stop = useStore.subscribe((st) => seen.push(...Object.values(st.tasks).flatMap((x) => x.list).filter((x) => x.id === 'new1').map((x) => x.gTime || null)));
  await s().loadTasks();
  stop();
  delete series.n1;
  assert.ok(seen.length > 0 && seen.every((x) => x === '09:00'), JSON.stringify(seen));
  assert.equal(api.reads, 1);
  await new Promise((r) => setTimeout(r, 5));
  await s().loadTasks();
  assert.equal(api.reads, 1);
});

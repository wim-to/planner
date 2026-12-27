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
const reset = () => {
  for (const [id, date] of [['o1', '2027-01-02'], ['o2', '2027-01-03']]) series[id] = { title: 'Plants', list: 'L', date, time: null, at: null, done: false, recurring: true, series: 'S', email: 'a@x.com' };
  sent.length = 0;
  refusal = null;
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
    if (service === 'gtasktimes' && req.path === 'tasks') return ok({ connected: true, accounts: [{ email: 'a@x.com' }], tasks: structuredClone(series) });
    if (service === 'gtasktimes' && req.path === 'done') {
      if (refusal) return refusal;
      series[req.body.id].done = req.body.done;
      return ok({ id: req.body.id, done: req.body.done, version: 5 });
    }
    return ok({ items: [] });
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

// A change of a task and a poll right after it: Notion's query still gives the old answer for a
// while, and the change jumped back until the poll after that (audit 2026-12-23).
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
const ID = 'a'.repeat(32);
const schema = {
  id: 'db1',
  title: [{ plain_text: 'Taken' }],
  properties: {
    Naam: { id: 't', name: 'Naam', type: 'title', title: {} },
    Planning: { id: 'p', name: 'Planning', type: 'date', date: {} },
    Deadline: { id: 'd', name: 'Deadline', type: 'date', date: {} },
    Status: { id: 's', name: 'Status', type: 'status', status: { options: [{ id: 'o1', name: 'Todo', color: 'red' }, { id: 'o2', name: 'Klaar', color: 'green' }], groups: [{ name: 'Complete', option_ids: ['o2'] }] } },
  },
};
const page = {
  id: ID,
  url: `https://www.notion.so/${ID}`,
  parent: { database_id: 'db1' },
  properties: {
    Naam: { type: 'title', title: [{ plain_text: 'Oud' }] },
    Planning: { type: 'date', date: { start: '2026-12-20', end: null } },
    Deadline: { type: 'date', date: null },
    Status: { type: 'status', status: { name: 'Todo' } },
  },
};
let refuse = false;
let slow = 0;
const accounts = async () => ({
  google: { connected: true }, notion: { connected: true }, clickup: { connected: false }, toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (service !== 'notion') return ok({ items: [] });
    if (req.method === 'PATCH' && slow) await new Promise((r) => setTimeout(r, slow));
    if (req.method === 'PATCH') return refuse ? { status: 400, data: { message: 'no' } } : ok({ ...page, last_edited_time: new Date().toISOString() });
    if (path.endsWith('/query')) return ok({ results: [structuredClone(page)], has_more: false });
    if (path.startsWith('databases/')) return ok(schema);
    return ok({ results: [] });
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
const only = () => Object.values(s().tasks).flatMap((x) => x.list)[0];

test('a new day and a new title stay when the next load still gives the old ones', async () => {
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'Werk', sources: [{ type: 'notion', db: 'db1', planningProp: 'Planning', deadlineProp: 'Deadline', openOnly: true }] }] } }));
  await s().loadTasks({ quiet: true });
  assert.equal(only().ps, '2026-12-20');
  assert.equal(await s().setPlanning(only(), '2026-12-24', null), true);
  assert.equal(await s().updateTask(only(), { title: 'Nieuw' }), true);
  await s().loadTasks({ quiet: true });
  assert.equal(only().ps, '2026-12-24');
  assert.equal(only().title, 'Nieuw');
});

test('a change Notion refuses is not kept', async () => {
  refuse = true;
  assert.equal(await s().setPlanning(only(), '2026-12-28', null), false);
  await s().loadTasks({ quiet: true });
  assert.equal(only().ps, '2026-12-24');
});

test('planned again before the first answer: the task stays on the newest day', async () => {
  refuse = false;
  slow = 30;
  const seen = [];
  const stop = useStore.subscribe(() => seen.at(-1) !== only().ps && seen.push(only().ps));
  const first = s().setPlanning(only(), '2026-12-29', null);
  const second = s().setPlanning(only(), '2026-12-30', null);
  await Promise.all([first, second]);
  stop();
  assert.deepEqual(seen, ['2026-12-29', '2026-12-30']);
});

test('a done status chosen in the panel finishes the task, and an undo opens it again (audit 2026-12-23, round 1)', async () => {
  slow = 0;
  useStore.setState({ doneTasks: { key: 1, list: [], loading: false } });
  assert.equal(await s().updateTask(only(), { status: 'Klaar' }), true);
  assert.deepEqual([only().done, only().status], [true, { name: 'Klaar', color: 'green' }]);
  assert.equal(s().doneTasks.list.length, 1);
  await s().undo();
  assert.deepEqual([only().done, only().status], [false, { name: 'Todo', color: 'red' }]);
  assert.equal(s().doneTasks.list.length, 0);
});

test('the steps of one Save are undone together (audit 2026-12-23, round 1)', async () => {
  const was = only();
  await s().undoTogether(async (tell) => {
    await s().updateTask(only(), { title: 'Samen', undo: { title: was.title } }, tell);
    await s().planAt(only(), new Date(2027, 0, 5), null, true, 1, tell);
  });
  assert.deepEqual([only().title, only().ps], ['Samen', '2027-01-05']);
  await s().undo();
  assert.deepEqual([only().title, only().ps], [was.title, was.ps]);
});

test('something else done while a Save runs keeps an undo of its own (audit 2026-12-23, round 1)', async () => {
  const was = only();
  const said = [];
  await s().undoTogether(async (tell) => {
    await s().updateTask(only(), { title: 'Traag', undo: { title: was.title } }, tell);
    s().pushUndo('iets anders', () => said.push('anders'));
    assert.equal(s().undoEntry.label, 'iets anders');
    await s().undo();
    assert.deepEqual(said, ['anders']);
    assert.equal(only().title, 'Traag');
  });
  await s().undo();
  assert.equal(only().title, was.title);
});

test('two quick moves, both refused: back to the day Notion has (audit 2026-12-23, round 3)', async () => {
  const was = only().ps;
  slow = 20;
  refuse = true;
  const both = await Promise.all([s().setPlanning(only(), '2027-02-01', null), s().setPlanning(only(), '2027-02-02', null)]);
  assert.deepEqual(both, [false, false]);
  assert.equal(only().ps, was);
  refuse = false;
  slow = 0;
});

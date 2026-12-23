// What round 4 of the audit found (2026-12-23): renamed Notion columns, a new task that Notion's
// search doesn't give yet, an expired sign-in and one time database used by two projects.
import { test, after, beforeEach } from 'node:test';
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
const title = (s) => ({ type: 'title', title: [{ type: 'text', plain_text: s, text: { content: s } }] });
const schema = (date) => ({ properties: { Name: { type: 'title', title: {} }, [date]: { type: 'date', date: {} } } });
const net = { schemas: {}, pages: {}, reads: [], down: null };
const state = { google: { connected: true }, notion: { connected: true }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [] } };
const accounts = async () => structuredClone(state);
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    if (service !== 'notion') return ok({ items: [] });
    const path = String(req.path);
    const db = /^databases\/([^/?]+)/.exec(path)?.[1];
    if (path.endsWith('/query')) return ok({ results: structuredClone(net.pages[db] || []), has_more: false });
    if (db) {
      net.reads.push(db);
      if (net.down) return { status: net.down, data: { message: 'no' } };
      return ok({ id: db, ...net.schemas[db] });
    }
    if (path === 'pages') return ok({ id: 'new', url: 'u', last_edited_time: new Date().toISOString(), properties: { Name: title('Nieuw'), Datum: { type: 'date', date: null } } });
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

const project = (over) => ({ id: 'P', name: 'P', color: '#112233', sources: [], time: null, ...over });
const use = (...projects) => useStore.setState((st) => ({ tasks: {}, entries: [], settings: { ...st.settings, projects } }));
beforeEach(() => {
  net.down = null;
  net.reads.length = 0;
});

test('a copy of a Notion database is read again after a while, and kept when Notion does not answer', async () => {
  net.schemas.old = schema('Start');
  // From this device's own copy: not read since the start.
  useStore.setState({ schemas: { old: { id: 'old', titleProp: 'Name', props: [{ name: 'Oud', type: 'date' }] } } });
  net.down = 503;
  assert.equal((await s().schemaFor('old', false, '0')).props[0].name, 'Oud');
  assert.ok(net.reads.length > 0);
  net.reads.length = 0;
  net.down = null;
  await s().schemaFor('old', false, '0');
  assert.equal(net.reads.length, 0, 'not asked again at once');
  const now = await s().schemaFor('old', 'again', '0');
  assert.ok(now.props.some((p) => p.name === 'Start'));
  net.down = 404;
  await assert.rejects(s().schemaFor('old', 'again', '0'), 'a refusal is told');
});

test('a chosen date property that is gone in Notion is said, and its tasks still show', async () => {
  net.schemas.t1 = schema('Datum');
  net.pages.t1 = [{ id: 'a', url: 'u', properties: { Name: title('A'), Datum: { type: 'date', date: null } } }];
  const src = { type: 'notion', db: 't1', acct: '0', title: 'Taken', manual: true, planning: 'Weg', deadline: null, mine: false };
  use(project({ sources: [src] }));
  await s().loadTasks();
  const got = s().tasks['P#0'];
  assert.equal(got.error, null);
  assert.match(got.note, /Weg/);
  assert.equal(got.list.length, 1);
  use(project({ sources: [{ ...src, planning: 'Datum' }] }));
  await s().loadTasks();
  assert.equal(s().tasks['P#0'].note, null);
});

test("a new task stays in the list while Notion's search doesn't give it yet", async () => {
  net.schemas.t2 = schema('Datum');
  net.pages.t2 = [];
  use(project({ sources: [{ type: 'notion', db: 't2', acct: '0', title: 'T', manual: true, planning: 'Datum', deadline: null, mine: false }] }));
  await s().loadTasks();
  await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Nieuw' });
  await s().loadTasks({ quiet: true });
  assert.deepEqual(s().tasks['P#0'].list.map((x) => x.id), ['new']);
});

const entry = (id) => ({ id, url: 'u', last_edited_time: '2026-12-23T08:00:00.000Z', properties: { Name: title('werk'), Datum: { type: 'date', date: { start: new Date(Date.now() - 3600000).toISOString(), end: new Date(Date.now() - 1800000).toISOString() } } } });
const time = { db: 'h', title: 'Name', date: 'Datum', acct: '0' };

test('hours in a time database that two projects use count once, for the first project', async () => {
  net.schemas.h = schema('Datum');
  net.pages.h = [entry('e1')];
  use(project({ time }), project({ id: 'Q', name: 'Q', time }));
  await s().loadTime();
  assert.deepEqual(s().entries.map((e) => [e.id, e.projectId]), [['e1', 'P']]);
});

test('an expired sign-in keeps tasks and hours and says so; a disconnected account takes its tasks along', async () => {
  net.pages.t1 = [{ id: 'a', url: 'u', properties: { Name: title('A'), Datum: { type: 'date', date: null } } }];
  use(project({ time, sources: [{ type: 'notion', db: 't1', acct: '0', title: 'Taken', manual: true, planning: 'Datum', deadline: null, mine: false }] }));
  await s().loadTasks();
  await s().loadTime();
  assert.equal(s().tasks['P#0'].list.length, 1);
  assert.equal(s().entries.length, 1);
  const list = (notion) => useStore.setState((st) => ({ accounts: { ...st.accounts, list: { ...st.accounts.list, notion } } }));
  list([{ acct: '0', name: 'W', expired: true }]);
  // As the app answers for its only Notion account.
  useStore.setState((st) => ({ accounts: { ...st.accounts, notion: { ...st.accounts.notion, connected: false, expired: true } } }));
  await s().loadTasks({ quiet: true });
  await s().loadTime();
  assert.equal(s().tasks['P#0'].list.length, 1);
  assert.ok(s().tasks['P#0'].error);
  assert.equal(s().entries.length, 1);
  // Another source took its place in the project: never that one's tasks.
  const { sources } = s().settings.projects[0];
  const swap = (list) => useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ ...st.settings.projects[0], sources: list }] } }));
  swap([{ ...sources[0], db: 't2' }, sources[0]]);
  await s().loadTasks({ quiet: true });
  assert.deepEqual([0, 1].map((i) => s().tasks[`P#${i}`].list.length), [0, 1]);
  swap(sources);
  await s().loadTasks({ quiet: true });
  assert.equal(s().tasks['P#0'].list.length, 1);
  list([]);
  await s().loadTasks({ quiet: true });
  assert.equal(s().tasks['P#0'].list.length, 0);
  assert.ok(s().tasks['P#0'].error);
});

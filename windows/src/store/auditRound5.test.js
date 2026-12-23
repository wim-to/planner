// What the fifth audit round of 2026-12-23 found in the store (docs/audit/2026-12-23-round-5/report.md).
import { test } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const s = () => useStore.getState();

const noScope = { status: 403, data: { error: { code: 403, status: 'PERMISSION_DENIED', message: 'Request had insufficient authentication scopes.', details: [{ reason: 'ACCESS_TOKEN_SCOPE_INSUFFICIENT' }] } } };
const lists = { main: { status: 200, data: { items: [{ id: 'a@x.com', summary: 'A', primary: true, accessRole: 'owner' }] } }, second: noScope };
const accounts = async () => ({
  google: { connected: true }, notion: { connected: true }, clickup: { connected: false }, toggl: { connected: true },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }, { acct: 'second', name: 'b@x.com' }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [{ acct: '0', name: 'T' }] },
});
const platform = {
  kind: 'windows',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    if (service === 'google' && /calendarList/.test(req.path)) return lists[req.acct && req.acct !== 'main' ? 'second' : 'main'];
    return { status: 0, data: null };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
  onTrayAction() {},
  setTimerState() {},
};
for (const n of ['setTheme', 'onAuthChanged', 'onFocus', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setLocale']) platform[n] = () => () => {};
platform.storage.set('planner.sync.settings', { base: 1, data: { projects: [
  { id: 'N', name: 'Notion', color: '#123456', time: { db: 'db', acct: '0' }, sources: [{ id: 'src', type: 'notion', db: 'tasks', acct: '0' }] },
  { id: 'T', name: 'Toggl', color: '#654321', toggl: { workspaceId: 3, scope: 'workspace', acct: '0' } },
] } });

test('an extra Google account whose calendars cannot be read says so, by name', async () => {
  assert.deepEqual(s().calAccountErrors, {});
  await s().init(platform);
  await s().loadCalendars();
  assert.equal(s().calError, null);
  assert.equal(s().calReauth, 'extra');
  assert.match(s().calAccountErrors.second, /^b@x\.com: /);
  assert.doesNotMatch(s().calAccountErrors.second, /scopes/);
  lists.second = { status: 503, data: { error: 'Backend' } };
  await s().loadCalendars();
  assert.deepEqual([Object.keys(s().calAccountErrors), s().calReauth], [['second'], null]);
  lists.second = { status: 200, data: { items: [] } };
  // A failure that passes clears by itself with the next minute's look.
  await s().poll();
  assert.deepEqual([s().calAccountErrors, s().calReauth], [{}, null]);
});

test('the main account without the calendar permission asks to sign in again', async () => {
  const was = lists.main;
  lists.main = noScope;
  await s().loadCalendars();
  assert.equal(s().calReauth, 'main');
  assert.doesNotMatch(s().calError, /scopes/);
  lists.main = was;
  await s().loadCalendars();
  assert.deepEqual([s().calError, s().calReauth], [null, null]);
});

test("an event's timer runs in the service its project tracks time in", async () => {
  const asked = [];
  useStore.setState({ startTimer: async (x) => asked.push(['notion', x.projectId]), startTogglTimer: async (x) => asked.push(['toggl', x.projectId, x.description]) });
  await s().startEventTimer({ projectId: 'N', description: 'a' });
  await s().startEventTimer({ projectId: 'T', description: 'b' });
  assert.deepEqual(asked, [['notion', 'N'], ['toggl', 'T', 'b']]);
});

test('undoing a tick puts the task back when a load had left it out', async () => {
  let undo = null;
  const task = { key: 'notion:t1', id: 't1', src: 'notion', acct: '0', sourceId: 'src', projectId: 'N', title: 'X', status: { name: 'Bezig' }, done: false, properties: {} };
  useStore.setState({
    tasks: { src: { list: [task], loading: false, error: null } },
    schemaFor: async () => ({ props: [{ name: 'Status', type: 'status', options: [{ id: 'a', name: 'Bezig' }, { id: 'c', name: 'Klaar' }], groups: [{ name: 'Complete', optionIds: ['c'] }] }] }),
    notionSourceOf: () => null,
    rememberDoneStatus() {},
    updateTask: async () => true,
    pushUndo: (_text, run) => { undo = run; },
  });
  assert.equal(await s().completeTask({ ...task, db: 'tasks' }, 'Klaar'), true);
  useStore.setState({ tasks: { src: { list: [], loading: false, error: null } } });
  await undo();
  assert.deepEqual(s().tasks.src.list.map((x) => [x.key, x.done, x.status.name]), [['notion:t1', false, 'Bezig']]);
});

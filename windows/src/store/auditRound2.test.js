// What the second audit round of 2026-12-23 found in the store (docs/audit/2026-12-23-round-2/report.md).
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

const calls = [];
const bodies = [];
const real = { stopTogglTimer: s().stopTogglTimer, resumeTimer: s().resumeTimer };
/** What Toggl answers, when a test says so. */
let toggl = null;
const shown = [];
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
  clickup: { connected: false },
  toggl: { connected: true },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [{ acct: '0', name: 'T' }] },
});
const platform = {
  kind: 'windows',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  // Offline: everything shown comes from this device.
  async request(service, req) {
    calls.push([service, req.method || 'GET', req.path]);
    bodies.push([req.method || 'GET', req.body]);
    if (service === 'toggl' && toggl) return toggl;
    if (service === 'toggl' && req.method === 'POST') return { status: 200, data: { id: 8, workspace_id: 3, start: new Date().toISOString(), duration: -1, description: 'Nieuw' } };
    return { status: 0, data: null };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
  onTrayAction() {},
  setTimerState: (x) => shown.push(x),
};
for (const n of ['setTheme', 'onAuthChanged', 'onFocus', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setLocale']) platform[n] = () => () => {};

platform.storage.set('planner.sync.settings', { base: 1, data: { projects: [
  { id: 'N', name: 'Notion', color: '#123456', time: { db: 'db', acct: '0' } },
  { id: 'T', name: 'Toggl', color: '#654321', toggl: { workspaceId: 3, scope: 'workspace', acct: '0' } },
] } });


const notionTimer = { id: 'n1', projectId: 'N', description: 'Notion', running: true, start: new Date(Date.now() - 60000), end: null, taskIds: [], opdrachtIds: [] };
const togglTimer = (acct) => ({ id: 'toggl:7', source: 'toggl', togglId: 7, workspaceId: 3, acct, projectId: 'T', description: 'Toggl', running: true, start: new Date(Date.now() - 60000), end: null });
const starts = () => calls.filter(([service, method]) => service === 'toggl' && method === 'POST').length;
/** The store with these running timers; answers what was asked and stopped. */
function given({ entries = [], togglEntries = [], answer = true, stops = true }) {
  const seen = { asked: 0, stopped: [] };
  calls.length = 0;
  useStore.setState({
    entries, togglEntries,
    ask: async () => { seen.asked++; return answer; },
    stopTimer: async (e, opts) => { seen.stopped.push(e.id); seen.then = opts.then; return stops; },
    stopTogglTimer: async (e) => { seen.stopped.push(e.id); return stops; },
  });
  return seen;
}

test('a Toggl timer asks before it takes over from a running Notion timer', async () => {
  await s().init(platform);
  let seen = given({ entries: [notionTimer], answer: false });
  assert.equal(await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' }), false);
  assert.deepEqual([seen.asked, seen.stopped, starts()], [1, [], 0]);
  seen = given({ entries: [notionTimer] });
  assert.equal(await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' }), true);
  assert.deepEqual([seen.asked, seen.stopped, starts()], [1, ['n1'], 1]);
});

test('a stop that needs its form keeps the Toggl timer that was asked for', async () => {
  const seen = given({ entries: [notionTimer], stops: false });
  assert.equal(await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' }), false);
  assert.equal(starts(), 0);
  assert.deepEqual(seen.then, { toggl: { projectId: 'T', description: 'Nieuw' } });
});

test('within one Toggl account nothing is asked, in another account it is', async () => {
  let seen = given({ togglEntries: [togglTimer('0')] });
  await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' });
  assert.deepEqual([seen.asked, seen.stopped, starts()], [0, [], 1]);
  seen = given({ togglEntries: [togglTimer('1')] });
  await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' });
  assert.deepEqual([seen.asked, seen.stopped, starts()], [1, ['toggl:7'], 1]);
});

test('a Notion timer asks before it takes over from a running Toggl timer', async () => {
  let seen = given({ togglEntries: [togglTimer('0')], answer: false });
  assert.equal(await s().startTimer({ projectId: 'N', description: 'Nieuw' }), false);
  assert.deepEqual([seen.asked, seen.stopped], [1, []]);
  seen = given({ togglEntries: [togglTimer('0')], stops: false });
  await s().startTimer({ projectId: 'N', description: 'Nieuw' });
  assert.deepEqual([seen.asked, seen.stopped], [1, ['toggl:7']]);
});

test('a Toggl timer that can not be stopped does not keep a new timer from starting', async () => {
  given({ togglEntries: [togglTimer('0')] });
  useStore.setState({ stopTogglTimer: real.stopTogglTimer });
  toggl = { status: 0, data: null };
  assert.equal(await s().startTimer({ projectId: 'N', description: 'Nieuw' }), true);
  assert.equal(s().entries.length, 1);
  assert.equal(s().togglEntries[0].running, true);
  assert.ok(s().toasts.some((x) => /Toggl/.test(x.text || x.message)), JSON.stringify(s().toasts));
});

test('a Toggl timer that ended elsewhere counts as stopped', async () => {
  for (const [status, left] of [[409, [false]], [404, []]]) {
    given({ togglEntries: [togglTimer('0')] });
    useStore.setState({ stopTogglTimer: real.stopTogglTimer, loadToggl: async () => {} });
    toggl = { status, data: 'gone' };
    assert.equal(await s().startTimer({ projectId: 'N', description: 'Nieuw' }), true);
    assert.deepEqual(s().togglEntries.map((e) => e.running), left);
  }
});

test('a Toggl timer that Toggl refuses offers the Notion timer back', async () => {
  given({ entries: [notionTimer] });
  const undos = [];
  useStore.setState({ pushUndo: (label, run) => undos.push(run), resumeTimer: async (e) => undos.push(e.id) });
  toggl = { status: 402, data: null };
  assert.equal(await s().startTogglTimer({ projectId: 'T', description: 'Nieuw' }), false);
  assert.equal(undos.length, 1);
  await undos[0]();
  assert.equal(undos[1], 'n1');
  // The same when the Notion timer was stopped in its panel first.
  given({});
  await s().startTogglTimer({ projectId: 'T', description: 'Nieuw', switched: true, stopped: notionTimer });
  await undos[2]();
  assert.equal(undos[3], 'n1');
});

test('a timer that began earlier takes over at that start: the time in between counts once', async () => {
  const minutes = (n) => new Date(Date.now() - n * 60000);
  const sent = () => calls.filter(([service, method]) => service === 'toggl' && method === 'PUT');
  for (const start of [undefined, minutes(5), minutes(90)]) {
    given({ togglEntries: [{ ...togglTimer('0'), start: minutes(60) }] });
    useStore.setState({ stopTogglTimer: real.stopTogglTimer, loadToggl: async () => {} });
    const stop = new Date().toISOString();
    toggl = { status: 200, data: { id: 7, workspace_id: 3, description: 'Toggl', start: minutes(60).toISOString(), stop, duration: 3600 } };
    await s().startTogglTimer({ projectId: 'T', description: 'Nieuw', start });
    assert.equal(sent().length, start && start > minutes(60) ? 1 : 0, String(start));
    given({ togglEntries: [{ ...togglTimer('0'), start: minutes(60) }] });
    useStore.setState({ stopTogglTimer: real.stopTogglTimer, loadToggl: async () => {} });
    await s().startTimer({ projectId: 'N', description: 'Nieuw', start });
    assert.equal(sent().length, start && start > minutes(60) ? 1 : 0, String(start));
  }
});

test('Stop in a Toggl timer\'s panel saves what was typed, and keeps the end Toggl gave', async () => {
  given({ togglEntries: [{ ...togglTimer('0'), togglProjectId: null, togglTaskId: null, billable: false }] });
  useStore.setState({ stopTogglTimer: real.stopTogglTimer });
  toggl = { status: 200, data: { id: 7, workspace_id: 3, description: 'Getypt', start: new Date(Date.now() - 60000).toISOString(), stop: new Date().toISOString(), duration: 60 } };
  const entry = s().togglEntries[0];
  bodies.length = 0;
  assert.equal(await s().stopTogglTimer(entry, { fields: { description: 'Getypt', togglProjectId: null, taskId: null, billable: false, start: entry.start } }), true);
  assert.deepEqual(bodies.filter(([method]) => method === 'PUT').map(([method, body]) => [method, Object.keys(body || {})])[0], ['PUT', ['description']]);
});

test('undoing a stop: the timer started since makes way first, and one that needs its form keeps running', async () => {
  const other = { ...notionTimer, id: 'n2', description: 'Nieuw' };
  const stopped = { ...notionTimer, running: false, end: new Date() };
  let seen = given({ entries: [stopped, other], togglEntries: [togglTimer('0')] });
  useStore.setState({ resumeTimer: real.resumeTimer });
  await s().resumeTimer(notionTimer);
  assert.deepEqual(seen.stopped, ['n2', 'toggl:7']);
  seen = given({ entries: [stopped, other], stops: false });
  assert.equal(await s().resumeTimer(notionTimer), false);
  assert.deepEqual([seen.stopped, calls], [['n2'], []]);
});

test('undoing a stop while Toggl refuses: the old timer runs on, and the one left running is named', async () => {
  const seen = given({ entries: [{ ...notionTimer, running: false, end: new Date() }], togglEntries: [togglTimer('0')], stops: false });
  useStore.setState({ toasts: [] });
  const back = await s().resumeTimer(notionTimer);
  assert.equal(back, true);
  assert.deepEqual(seen.stopped, ['toggl:7']);
  assert.ok(s().toasts.some((x) => /Toggl/.test(x.text || x.message)), JSON.stringify(s().toasts));
  assert.deepEqual(s().entries.map((e) => [e.id, e.running, e.end]), [['n1', true, null]]);
});

test('undoing a stop that is refused: the timer that made way can run on, and nothing stops without a project', async () => {
  const back = { ...togglTimer('0'), running: false, end: new Date() };
  const seen = given({ entries: [notionTimer], togglEntries: [back] });
  let undo = null;
  useStore.setState({ pushUndo: (_, run) => (undo = run) });
  toggl = { status: 402, data: null };
  assert.equal(await s().resumeTimer({ ...back, running: true, end: null }), false);
  toggl = null;
  assert.deepEqual(seen.stopped, ['n1']);
  assert.deepEqual(seen.then, { resume: { ...back, running: true, end: null } });
  assert.equal(typeof undo, 'function');
  const none = given({ entries: [notionTimer] });
  assert.equal(await s().resumeTimer({ ...back, projectId: 'gone', running: true, end: null }), false);
  assert.deepEqual(none.stopped, []);
});

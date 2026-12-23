// An item made offline, right after its create is sent: the service's list can be behind on it
// (Notion's database query above all), and the item must stay on screen meanwhile (lib/justSent.js).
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

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const net = { offline: false, lag: true };
/** The pages Notion has, and whether its queries know them yet (`net.lag`: not yet). */
let pages = [];
const sent = [];
const ok = (data) => ({ status: 200, data });
const schemas = {
  d: { id: 'd', properties: { Name: { type: 'title', title: {} }, Datum: { type: 'date' }, Status: { type: 'status', status: { options: [{ name: 'Bezig' }, { name: 'Klaar' }], groups: [] } } } },
  t: { id: 't', properties: { Name: { type: 'title', title: {} }, Status: { type: 'status', status: { options: [{ name: 'Open' }, { name: 'Klaar' }], groups: [{ name: 'Complete', option_ids: [] }] } } } },
};
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
  clickup: { connected: false },
  toggl: { connected: false },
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
    const method = req.method || 'GET';
    if (net.offline) return { status: 0, data: null };
    if (service === 'notion') {
      const db = (path.match(/^databases\/([^/]+)/) || [])[1];
      if (db && path.endsWith('/query')) return ok({ results: net.lag ? [] : structuredClone(pages.filter((p) => p.parent.database_id === db && !p.archived)) });
      if (db) return ok(schemas[db]);
      if (method === 'POST' && path === 'pages') {
        sent.push(req.body);
        const now = new Date().toISOString();
        const properties = Object.fromEntries(Object.entries(req.body.properties).map(([k, v]) => [k, { type: Object.keys(v)[0], ...v, ...(v.title ? { title: v.title.map((x) => ({ ...x, plain_text: x.text.content })) } : {}) }]));
        pages.push({ object: 'page', id: `real-${pages.length + 1}`, url: '', archived: false, parent: req.body.parent, created_time: now, last_edited_time: now, properties });
        return ok(structuredClone(pages.at(-1)));
      }
      const page = pages.find((p) => path === `pages/${p.id}`);
      if (page) return ok(structuredClone(page));
    }
    if (service === 'google' && path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (method === 'GET') return ok({ items: [], results: [] });
    return { status: 404, data: {} };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};

const s = () => useStore.getState();
const time = { db: 'd', date: 'Datum', status: 'Status', title: 'Name', running: 'Bezig', done: 'Klaar', roundingMinutes: 0, extraProps: [] };
const project = { id: 'P', name: 'P', slotCal: 'work', sources: [{ type: 'notion', db: 't', title: 'Taken', acct: '0' }], time };
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

/** The toasts shown while `run` goes on. */
async function toastsDuring(run) {
  const seen = [];
  const stop = useStore.subscribe((st) => { for (const x of st.toasts) if (!seen.includes(x.text)) seen.push(x.text); });
  await run();
  await wait(50);
  stop();
  return seen;
}
const reset = async () => {
  pages = [];
  sent.length = 0;
  net.offline = false;
  net.lag = true;
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [project] }, entries: [], tasks: {}, toasts: [], ask: async () => true }));
  await s().loadNotionTime();
  await s().loadTasks();
};

test('a timer started offline keeps running after it is sent, also when Notion\'s query lacks it', async () => {
  await reset();
  net.offline = true;
  assert.equal(await s().startTimer({ projectId: 'P', description: 'Work' }), true);
  assert.ok(s().running(), 'runs offline');
  // Two minutes pass offline: the start itself is long past the minute Notion's lag is covered for.
  const real = Date.now;
  Date.now = () => real() + 120000;
  try {
    net.offline = false;
    const toasts = await toastsDuring(() => s().refreshAll());
    assert.equal(sent.length, 1, 'the timer was sent');
    assert.equal(s().running()?.id, 'real-1');
    assert.equal(toasts.some((x) => /ander toestel|another device/.test(x)), false, toasts.join(' | '));
    // Notion caught up: its version is shown.
    net.lag = false;
    await s().loadNotionTime();
    assert.deepEqual(s().entries.map((e) => [e.id, e.running]), [['real-1', true]]);
  } finally {
    Date.now = real;
  }
});

test('a time entry started and stopped offline stays after it is sent', async () => {
  await reset();
  net.offline = true;
  await s().startTimer({ projectId: 'P', description: 'Work' });
  assert.equal(await s().stopTimerNow(s().running()), true);
  net.offline = false;
  await s().refreshAll();
  await wait(50);
  assert.equal(sent.length, 1);
  assert.deepEqual(s().entries.map((e) => [e.id, e.running]), [['real-1', false]]);
});

test('an entry sent a minute ago and still missing is gone: it was deleted somewhere else', async () => {
  await reset();
  net.offline = true;
  await s().startTimer({ projectId: 'P', description: 'Work' });
  await s().stopTimerNow(s().running());
  net.offline = false;
  await s().refreshAll();
  await wait(50);
  assert.equal(s().entries.length, 1);
  const real = Date.now;
  Date.now = () => real() + 61000;
  try {
    await s().loadNotionTime();
    assert.deepEqual(s().entries, []);
  } finally {
    Date.now = real;
  }
});

test('a Notion task made offline stays in the list after it is sent, also when the query lacks it', async () => {
  await reset();
  net.offline = true;
  assert.ok(await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Offline taak' }));
  const titles = () => Object.values(s().tasks).flatMap((x) => x.list || []).map((x) => [x.title, x.id]);
  assert.equal(titles().length, 1);
  net.offline = false;
  await s().refreshAll();
  await wait(50);
  assert.equal(sent.length, 1, 'the task was sent');
  assert.deepEqual(titles(), [['Offline taak', 'real-1']]);
  // Deleted elsewhere: after the minute the list follows Notion.
  const real = Date.now;
  Date.now = () => real() + 61000;
  try {
    await s().loadTasks();
    assert.deepEqual(titles(), []);
  } finally {
    Date.now = real;
  }
});

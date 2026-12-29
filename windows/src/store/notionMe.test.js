// A task made without a connection in a source that shows only your own tasks: it is given to the
// person Notion named last time, or it would leave the list once it is sent (audit 2026-12-29, round 5).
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
// What the last run kept: who the Notion account is.
local.set('planner.cache', JSON.stringify({ notionMe: { '0|W': 'ME' } }));
const net = { offline: false };
/** The pages Notion has. */
const pages = [];
const sent = [];
const ok = (data) => ({ status: 200, data });
const schemas = {
  d: { id: 'd', properties: { Name: { type: 'title', title: {} }, Datum: { type: 'date' }, Status: { type: 'status', status: { options: [{ name: 'Bezig' }, { name: 'Klaar' }], groups: [] } } } },
  t: { id: 't', properties: { Name: { type: 'title', title: {} }, Who: { type: 'people', people: {} }, Status: { type: 'status', status: { options: [{ name: 'Open' }, { name: 'Klaar' }], groups: [{ name: 'Complete', option_ids: [] }] } } } },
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
    if (!net.offline && service === 'notion' && path === 'users/me') return ok({ id: 'bot', type: 'bot', bot: { owner: { type: 'user', user: { id: 'ME', name: 'Me' } } } });
    const method = req.method || 'GET';
    if (net.offline) return { status: 0, data: null };
    if (service === 'notion') {
      const db = (path.match(/^databases\/([^/]+)/) || [])[1];
      if (db && path.endsWith('/query')) {
        const mine = /"contains":"ME"/.test(JSON.stringify(req.body || {}));
        return ok({ results: structuredClone(pages.filter((p) => p.parent.database_id === db && (!mine || (p.properties.Who?.people || []).some((x) => x.id === 'ME')))) });
      }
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
const project = { id: 'P', name: 'P', slotCal: 'work', sources: [{ type: 'notion', db: 't', title: 'Taken', acct: '0', mine: true, assignee: 'Who' }], time };
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

test('a task made after a start without a connection is still yours once it is sent', async () => {
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [project] }, tasks: {}, ask: async () => true }));
  await s().schemaFor('t', true, '0');
  net.offline = true;
  await s().createTask({ projectId: 'P', sourceId: 'P#0', sourceIndex: 0, title: 'Offline task', ps: null });
  net.offline = false;
  await s().refreshAll();
  await wait(100);
  assert.deepEqual(sent.map((x) => x.properties.Who), [{ people: [{ id: 'ME' }] }]);
  // Past the time a task just sent is kept by itself.
  const real = Date.now;
  Date.now = () => real() + 180000;
  await s().loadTasks();
  Date.now = real;
  assert.deepEqual(s().allTasks().map((x) => x.title), ['Offline task']);
});

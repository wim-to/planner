// The Notion times: an answer that comes late never puts back what a newer one brought.
import { test, after } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const s = () => useStore.getState();

const ok = (data) => ({ status: 200, data });
const start = new Date(Date.now() - 3600000).toISOString();
const end = new Date().toISOString();
const page = (title) => ({ id: 'p1', url: 'https://www.notion.so/p1', properties: {
  Naam: { type: 'title', title: [{ plain_text: title, text: { content: title }, type: 'text' }] },
  Datum: { type: 'date', date: { start, end } },
  Status: { type: 'status', status: { name: 'Klaar' } },
} });
/** What the time database answers, in the order it is asked: promises. */
let answers = [];
const accounts = async () => ({ google: { connected: true }, notion: { connected: true }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [] } });
const platform = {
  kind: 'web', storage: localJson(globalThis.localStorage), accounts, syncAccounts: accounts, completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (service === 'notion' && path.endsWith('/query')) return ok({ results: [await (answers.shift() ?? page('later'))], has_more: false });
    if (service === 'notion') return ok({ id: 'db', title: [], properties: { Naam: { type: 'title', title: {} }, Datum: { type: 'date', date: {} }, Status: { type: 'status', status: { options: [], groups: [] } } } });
    return ok({ items: [] });
  },
  notify() {}, getMini: async () => false, updateReady: async () => null, takeCalendarOpen: async () => [],
};
for (const n of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[n] = () => () => {};
await s().init(platform);
useStore.setState({ settings: { ...s().settings, projects: [{ id: 'P', name: 'Acme', color: '#112233', sources: [], time: { db: 'db', acct: '0', title: 'Naam', date: 'Datum', status: 'Status', running: 'Bezig', done: 'Klaar', extraProps: [] } }] } });
after(() => setTimeout(() => process.exit(), 50).unref());

test('the older of two loads answers last: the newer one stays', async () => {
  await s().loadNotionTime();
  let old;
  answers = [new Promise((r) => (old = r)), page('new')];
  const first = s().loadNotionTime();
  await new Promise((r) => setTimeout(r, 10));
  await s().loadNotionTime();
  assert.deepEqual(s().entries.map((e) => e.description), ['new']);
  old(page('old'));
  await first;
  assert.deepEqual(s().entries.map((e) => e.description), ['new']);
});

test('recent entries that did not change keep the same list, so nothing else loads again', async () => {
  answers = [page('same'), page('same')];
  await s().loadRecent();
  const { list } = s().recent;
  assert.equal(list.length, 1);
  await s().loadRecent();
  assert.equal(s().recent.list, list);
});

test('a newer load that failed does not throw the older answer away', async () => {
  let old;
  answers = [new Promise((r) => (old = r)), Promise.reject(new Error('busy'))];
  answers[1].catch(() => {});
  const first = s().loadNotionTime();
  await new Promise((r) => setTimeout(r, 10));
  await s().loadNotionTime();
  old(page('good'));
  await first;
  assert.deepEqual(s().entries.map((e) => e.description), ['good']);
});

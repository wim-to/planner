// What the full audit of 2026-12-22 found in the store (docs/audit/2026-12-22-full/report.md).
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
const shown = [];
let trayAction = null;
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
    if (service === 'toggl' && req.method === 'PATCH') return { status: 200, data: { id: 7, stop: '2026-12-22T10:00:00Z' } };
    return { status: 0, data: null };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
  onTrayAction: (fn) => (trayAction = fn),
  setTimerState: (x) => shown.push(x),
};
for (const n of ['setTheme', 'onAuthChanged', 'onFocus', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setLocale']) platform[n] = () => () => {};

platform.storage.set('planner.sync.settings', { base: 1, data: { routines: { acct: '0', db: 'db', log: 'log' }, projects: [{ id: 'P', name: 'Werk', color: '#123456' }] } });
platform.storage.set('planner.cache', { routines: { key: 'db|log', list: [{ id: 'aaaa', name: 'Pil', times: ['08:00'], repeat: 'daily', days: [], paused: false, category: '' }], logs: [], columns: {} } });

test('the routines of the last time are there when Planner opens offline', async () => {
  await s().init(platform);
  assert.deepEqual(s().routines.list.map((r) => r.name), ['Pil']);
});

test('a running Toggl timer reaches the tray, and Stop there stops it', async () => {
  const entry = { id: 'toggl:7', source: 'toggl', togglId: 7, workspaceId: 3, acct: '0', projectId: 'P', description: 'Offerte', running: true, start: new Date(Date.now() - 60000), end: null };
  useStore.setState({ togglEntries: [entry] });
  assert.deepEqual(shown.at(-1), { running: true, description: 'Offerte', startedAt: entry.start.getTime(), color: '#123456' });
  trayAction('stop');
  await new Promise((r) => setTimeout(r, 20));
  assert.ok(calls.some(([service, method, path]) => service === 'toggl' && method === 'PATCH' && path.includes('/7')));
  assert.equal(s().togglEntries[0].running, false);
  assert.deepEqual(shown.at(-1), { running: false });
});

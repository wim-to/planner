// Ticking off a ClickUp task without internet: the statuses of its list are the ones read last.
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

const net = { offline: false };
const ok = (data) => ({ status: 200, data });
const OPEN = { status: 'open', type: 'open', color: '#111' };
const DONE = { status: 'done', type: 'closed', color: '#222' };
const task = (id) => ({ id, name: id, status: OPEN, due_date: null, start_date: null, date_created: '1', date_updated: '1', list: { id: 'L', name: 'L' }, url: '', assignees: [] });
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: false },
  clickup: { connected: true },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [{ acct: '0', name: 'u' }], toggl: [] },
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
    if (service === 'clickup') {
      if (path === 'user') return ok({ user: { id: 1, username: 'u' } });
      if (path === 'team') return ok({ teams: [{ id: '9', name: 'T' }] });
      if (path === 'list/L') return ok({ statuses: [OPEN, DONE] });
      if (path === 'list/L/task') return ok({ tasks: [task('one'), task('two')], last_page: true });
      return ok({ ...task(path.split('/')[1]), ...(method === 'PUT' ? { status: DONE } : {}) });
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
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

test('a ClickUp task is ticked off offline with the statuses of its list read before (audit 2026-12-29, round 3)', async () => {
  s().updateSettings((x) => ({ ...x, projects: [{ id: 'P', name: 'P', slotCal: 'work', sources: [{ type: 'clickup', id: 'L', level: 'list', title: 'L', acct: '0' }] }] }));
  await s().refreshAll();
  const find = (title) => Object.values(s().tasks).flatMap((x) => x.list).find((x) => x.title === title);
  await s().completeTask(find('one'));
  net.offline = true;
  await s().completeTask(find('two'));
  assert.equal(s().pending, 1, 'it waits to be sent');
  assert.ok(!find('two') || find('two').done);
});

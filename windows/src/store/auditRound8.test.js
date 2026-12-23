// Toggl without an answer, and an undo that fails (audit 2026-12-23, round 8).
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
const accounts = async () => ({
  google: { connected: true }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: true },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [{ acct: '0', name: 'T' }] },
});
/** Toggl: what it has, and whether a new entry is made or gets lost on the way. */
const toggl = { entries: [], arrives: true, posts: 0 };
let googleRefuses = false;
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    const method = req.method || 'GET';
    if (service === 'toggl') {
      if (method === 'POST' && /time_entries$/.test(path)) {
        toggl.posts += 1;
        if (toggl.arrives) toggl.entries.push({ id: 100 + toggl.posts, server_deleted_at: null, stop: null, ...req.body });
        return { status: 0, data: null };
      }
      return ok(/time_entries/.test(path) ? toggl.entries : []);
    }
    if (service !== 'google') return ok({});
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (method !== 'GET' && googleRefuses) return { status: 403, data: { error: { message: 'No' } } };
    return ok({ items: [] });
  },
  notify() {}, getMini: async () => false, updateReady: async () => null, takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
await s().init(platform);
s().updateSettings((x) => ({ ...x, projects: [{ id: 'T', name: 'Toggl', color: '#654321', toggl: { workspaceId: 3, scope: 'workspace', acct: '0' } }] }));
after(() => setTimeout(() => process.exit(), 50).unref());

test("a Toggl timer whose answer got lost is found in Toggl's list", async () => {
  assert.ok(await s().startTogglTimer({ projectId: 'T', description: 'Mail' }));
  assert.equal(toggl.posts, 1);
  assert.deepEqual(s().togglEntries.filter((x) => !x.end).map((x) => x.togglId), [101]);
});

test('a Toggl timer that never arrived is not started', async () => {
  toggl.arrives = false;
  assert.ok(!(await s().startTogglTimer({ projectId: 'T', description: 'Bellen' })));
});

test('an undo that Google refuses is not confirmed', async () => {
  googleRefuses = true;
  assert.ok(!(await s().removeCreated({ calId: 'work', id: 'e1' })));
  googleRefuses = false;
  assert.equal(await s().removeCreated({ calId: 'work', id: 'e1' }), true);
});

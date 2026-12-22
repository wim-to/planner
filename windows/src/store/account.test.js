import { test } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
// The store's clock runs for as long as the app does; it must not keep the test running.
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');

const google = (on) => ({ google: { connected: on }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: on ? [{ acct: 'main', name: 'a@x.com', main: true }] : [], notion: [], clickup: [], toggl: [] } });

/** A platform with one Google account; `hold` keeps the next answers of a path waiting. */
function platform() {
  let on = true;
  const held = [];
  const p = {
    kind: 'web',
    storage: localJson(globalThis.localStorage),
    notes: [],
    sync: [],
    hold: null,
    release: () => held.splice(0).forEach((f) => f()),
    accounts: async () => google(on),
    syncAccounts: async () => google(on),
    signOut: async () => void (on = false),
    completeSignIn: async () => null,
    async request(service, req) {
      if (p.offline) return { status: 0, data: {} };
      if (service === 'sync' && req.method !== 'GET' && req.method) p.sync.push(`${req.method} ${req.path}`);
      if (service === 'sync' && req.method === 'DELETE') return { status: p.refuse ? 503 : 200, data: {} };
      if (p.hold && String(req.path).includes(p.hold)) await new Promise((r) => held.push(r));
      if (!on && !p.hold) return { status: 401, data: {} };
      if (req.path === 'users/me/calendarList') return { status: 200, data: { items: [{ id: 'cal', summary: 'Work', primary: true, accessRole: 'owner' }] } };
      if (String(req.path).endsWith('/events')) {
        const at = Date.now() + 10 * 60000 + 300;
        return { status: 200, data: { items: [{ id: 'e1', summary: 'Secret', status: 'confirmed', start: { dateTime: new Date(at).toISOString() }, end: { dateTime: new Date(at + 3600000).toISOString() }, reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }] } }] } };
      }
      return { status: 404, data: {} };
    },
    notify: (n) => p.notes.push(n.title),
    getMini: async () => false,
    updateReady: async () => null,
    takeCalendarOpen: async () => [],
  };
  for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) p[name] = () => () => {};
  return p;
}

test('signing out: the reminders, a load still running and everything loaded stay behind', async () => {
  const s = () => useStore.getState();
  const p = platform();
  await s().init(p);
  assert.ok(s().events.length > 0);
  useStore.setState({ doneTasks: { key: 1, list: [{ id: 'x' }], loading: false }, togglEntries: [{ id: 't' }], contacts: { list: [{ email: 'c@x.com' }], reauth: false } });

  // A change that waits is counted, so the sign-out question can say it would be lost.
  p.offline = true;
  await s().createEvent({ calId: 'cal', title: 'Offline', start: new Date(), end: new Date(Date.now() + 1000) });
  assert.equal(await s().unsentChanges(), 1);
  p.offline = false;

  p.hold = 'calendarList';
  const late = s().loadCalendars();
  await s().signOut('google');
  p.release();
  await late;
  assert.deepEqual(s().calendars, []);
  assert.deepEqual(s().events, []);
  assert.deepEqual([s().doneTasks.list, s().togglEntries, s().contacts.list], [[], [], []]);
  assert.equal(s().pending, 0);
  assert.equal(local.get('planner.outbox'), undefined);
  assert.ok(!s().toasts.some((x) => x.text.includes('session-ended')));
  await new Promise((r) => setTimeout(r, 600));
  assert.deepEqual(p.notes, []);
});

test('deleting your data from the server: signed out and nothing sent back, or nothing changed at all', async () => {
  const s = () => useStore.getState();
  const p = platform();
  await s().init(p);
  p.refuse = true;
  assert.equal(await s().deleteServerData(), false);
  assert.equal(s().accounts.google.connected, true);
  assert.ok(s().events.length > 0);

  p.refuse = false;
  await s().updateSettings((x) => ({ ...x, theme: 'dark' }));
  p.sync = [];
  assert.equal(await s().deleteServerData(), true);
  assert.equal(s().accounts.google.connected, false);
  assert.deepEqual([s().events, s().settings.theme], [[], 'system']);
  await new Promise((r) => setTimeout(r, 1500));
  assert.deepEqual(p.sync, ['DELETE all']);
});

test('the real id of an item made offline also replaces the temporary one in the routines', async () => {
  const s = () => useStore.getState();
  await s().init(platform());
  useStore.setState({ routines: { ...s().routines, list: [{ id: 'local-2', name: 'Lopen' }], logs: [{ id: 'local-1', routine: 'local2', day: '2026-12-22', state: 'done', count: 1 }] } });
  s().remapId('local-1', 'page-1');
  s().remapId('local-2', 'aa-bb');
  assert.deepEqual(s().routines.logs.map((l) => [l.id, l.routine]), [['page-1', 'aabb']]);
  assert.deepEqual(s().routines.list, [{ id: 'aa-bb', name: 'Lopen' }]);
});

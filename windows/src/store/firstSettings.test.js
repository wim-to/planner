// The first start on a device (no copy of the synced settings yet): until the settings were pulled,
// the lists say "loading" instead of "nothing is set up" (lib/emptyStates.js setupState).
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
const { normalizeSettings } = await import('../lib/settings.js');

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
/** What the Planner server answers for the settings document, after `slow` ms. */
const server = { slow: 0, answer: { status: 404, data: null } };
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: false },
  clickup: { connected: false },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    if (service === 'sync' && req.path === 'settings' && (req.method || 'GET') === 'GET') {
      await wait(server.slow);
      return server.answer;
    }
    if (service === 'google' && req.path === 'users/me/calendarList') return { status: 200, data: { items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] } };
    if ((req.method || 'GET') === 'GET') return { status: 200, data: { items: [], results: [] } };
    return { status: 404, data: {} };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
after(() => setTimeout(() => process.exit(), 50).unref());

test('a new device waits for the first pull of the settings before it says nothing is set up', async () => {
  const project = { id: 'P', name: 'Acme', sources: [] };
  server.slow = 150;
  server.answer = { status: 200, data: { updatedAt: 5, data: normalizeSettings({ projects: [project] }) } };
  const started = s().init(platform);
  // The app is on screen (ready) while the settings are still on their way.
  for (let i = 0; i < 50 && !s().ready; i += 1) await wait(5);
  assert.equal(s().ready, true);
  assert.equal(s().settingsPending, true);
  assert.equal(s().settings.projects.length, 0);
  await started;
  assert.equal(s().settingsPending, false);
  assert.deepEqual(s().settings.projects.map((p) => p.name), ['Acme']);
});

test('with a copy of the settings on the device nothing waits, and no answer (offline) ends the wait too', async () => {
  // The copy the first test left: the next start knows at once what is set up.
  server.slow = 100;
  const again = s().init(platform);
  for (let i = 0; i < 50 && !s().ready; i += 1) await wait(5);
  assert.equal(s().settingsPending, false);
  await again;
  // A device without a copy and without a connection: the setup hint shows once the pull gave up.
  local.clear();
  server.slow = 150;
  server.answer = { status: 0, data: null };
  const offline = s().init(platform);
  // `ready` is still set from the start before, so wait for the pull itself to begin.
  for (let i = 0; i < 100 && !s().settingsPending; i += 1) await wait(2);
  assert.equal(s().settingsPending, true);
  await offline;
  assert.equal(s().settingsPending, false);
  assert.equal(s().settings.projects.length, 0);
});

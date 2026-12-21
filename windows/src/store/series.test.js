import { test } from 'node:test';
import assert from 'node:assert/strict';

process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { fromGoogle } = await import('../lib/google.js');
const { useStore } = await import('./useStore.js');

const MASTER = { id: 's', summary: 'Weekly', status: 'confirmed', recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO'], start: { dateTime: '2026-11-02T10:00:00+01:00' }, end: { dateTime: '2026-11-02T11:00:00+01:00' } };
const ONE = { ...MASTER, id: 's_1', recurrence: undefined, recurringEventId: 's', originalStartTime: { dateTime: '2026-11-30T10:00:00+01:00' }, start: { dateTime: '2026-11-30T10:00:00+01:00' }, end: { dateTime: '2026-11-30T11:00:00+01:00' } };

const sent = [];
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts: async () => ({ google: { connected: true }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] } }),
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (req.method && req.method !== 'GET') {
      if (service === 'google' && path.startsWith('calendars/')) sent.push([req.method, path.replace('calendars/', ''), req.body, req.query]);
      const cal = path.split('/')[1];
      return { status: 200, data: { ...MASTER, id: path.endsWith('/events') ? `new-${cal}` : path.split('/')[3], ...req.body } };
    }
    if (path === 'users/me/calendarList') return { status: 200, data: { items: ['work', 'home'].map((id) => ({ id, summary: id, primary: id === 'work', accessRole: 'owner' })) } };
    if (path.endsWith('/events/s')) return { status: 200, data: MASTER };
    if (path.endsWith('/events')) return { status: 200, data: { items: [] } };
    return { status: 404, data: {} };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['syncAccounts']) platform[name] = platform.accounts;
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};

const s = () => useStore.getState();
const save = async (scope, changes) => {
  sent.length = 0;
  useStore.setState({ askScope: async () => scope });
  await s().saveEvent(fromGoogle(ONE, 'work'), changes);
  return sent.map(([method, path, body]) => [method, path, body]);
};

test('repeating events: every scope writes days, calendar and rule that belong together', async () => {
  await s().init(platform);
  const wed = { start: new Date(2026, 11, 2, 10), end: new Date(2026, 11, 2, 11), allDay: false };

  const [all] = await save('all', wed);
  assert.deepEqual([all[0], all[1]], ['PATCH', 'work/events/s']);
  assert.match(all[2].start.dateTime, /^2026-11-04T10:00/);
  assert.deepEqual(all[2].recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=WE']);

  const following = await save('following', { ...wed, location: 'Room 2' });
  assert.deepEqual(following.map(([m, p]) => [m, p]), [['POST', 'work/events'], ['PATCH', 'work/events/s']]);
  assert.deepEqual([following[0][2].recurrence, following[0][2].location], [['RRULE:FREQ=WEEKLY;BYDAY=WE'], 'Room 2']);
  assert.deepEqual(following[1][2].recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261130T085959Z']);

  // Another calendar: the whole series moves; one occurrence becomes an event of its own there.
  const moved = await save('all', { calId: 'home', title: 'New' });
  assert.deepEqual(moved.map(([m, p]) => [m, p]), [['POST', 'work/events/s/move'], ['PATCH', 'home/events/s']]);
  const single = await save('this', { calId: 'home', title: 'New' });
  assert.deepEqual(single.map(([m, p]) => [m, p]), [['POST', 'home/events'], ['DELETE', 'work/events/s_1']]);
  assert.equal(single[0][2].summary, 'New');
  assert.equal('recurrence' in single[0][2], false);
});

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
let gone = null;
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts: async () => ({ google: { connected: true }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] } }),
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (gone && req.method === 'PATCH' && path.endsWith(gone)) return { status: 404, data: {} };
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

test('Undo of a delete brings the event itself back, with its links; a lost one becomes a full copy', async () => {
  const raw = { id: 'e1', summary: 'Review', status: 'confirmed', location: 'Room 1', visibility: 'private', reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 5 }] }, extendedProperties: { private: { plannerProject: 'p1' } }, start: MASTER.start, end: MASTER.end };
  const ev = fromGoogle(raw, 'work');
  const remove = async () => {
    sent.length = 0;
    useStore.setState({ events: [ev], ask: async () => ({ value: 'this' }), planning: { ...s().planning, meetings: { 'notion:t1': { cal: 'work', ev: 'e1', o: 0 } } } });
    let undo;
    useStore.setState({ pushUndo: (_, run) => (undo = run) });
    await s().deleteEvent(ev);
    assert.deepEqual(s().events, []);
    await undo();
    return sent.at(-1);
  };
  assert.deepEqual((await remove()).slice(0, 3), ['PATCH', 'work/events/e1', { status: 'confirmed' }]);
  assert.equal(s().events.length, 1);
  assert.deepEqual(s().planning.meetings['notion:t1'], { cal: 'work', ev: 'e1', o: 0 });

  gone = '/e1';
  const [method, path, body] = await remove();
  gone = null;
  assert.deepEqual([method, path], ['POST', 'work/events']);
  assert.deepEqual([body.location, body.visibility, body.extendedProperties.private.plannerProject, body.reminders.overrides[0].minutes], ['Room 1', 'private', 'p1', 5]);
  assert.deepEqual(s().planning.meetings['notion:t1'], { cal: 'work', ev: s().events[0].id, o: 0 });
  assert.equal(s().events[0].id, body.id);
});

test('a calendar file: only what failed is left for another try, and a series keeps its own zone', async () => {
  sent.length = 0;
  const ev = { title: 'Call', start: new Date(2026, 11, 8, 15), end: new Date(2026, 11, 8, 16), allDay: false, recurrence: ['RRULE:FREQ=WEEKLY'], timeZone: 'America/New_York' };
  assert.deepEqual(await s().addImported('work', [ev]), []);
  assert.equal(sent[0][2].start.timeZone, 'America/New_York');
  const createEvent = s().createEvent;
  useStore.setState({ createEvent: async ({ title }) => (title === 'Bad' ? null : {}) });
  const bad = { ...ev, title: 'Bad' };
  assert.deepEqual(await s().addImported('work', [ev, bad]), [bad]);
  useStore.setState({ createEvent });
});

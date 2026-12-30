// Items took seconds to appear while scrolling: the months around what is shown are loaded before they
// are scrolled to (Wim, 2026-12-30).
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
const { addDays, dayStart } = await import('../lib/dates.js');

const ok = (data) => ({ status: 200, data });
/** The events as Google has them and the stretches that were asked for. */
let events = [];
const asked = [];
/** Google answers once this resolves. */
let hold = null;
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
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
    if (service !== 'google') return ok({});
    if (req.path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    const url = new URL(String(req.path), 'https://x/');
    if (url.pathname !== '/calendars/work/events') return ok({ items: [] });
    const q = { ...Object.fromEntries(url.searchParams), ...(req.query || req.params || {}) };
    const [from, to] = [new Date(q.timeMin), new Date(q.timeMax)];
    asked.push([from, to]);
    if (hold) await hold;
    return ok({ items: events.filter((e) => new Date(e.end.dateTime) > from && new Date(e.start.dateTime) < to) });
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

const today = dayStart(new Date());
const ev = (id, day, h = 10) => {
  const start = addDays(today, day);
  start.setHours(h);
  return { id, status: 'confirmed', summary: id, organizer: { self: true }, start: { dateTime: start.toISOString() }, end: { dateTime: new Date(start.getTime() + 3600000).toISOString() }, reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }] } };
};
const ids = () => s().events.filter((e) => e.calId === 'work').map((e) => e.id).sort();
const wait = async (ready) => {
  for (let i = 0; i < 100 && !ready(); i++) await new Promise((done) => setTimeout(done, 10));
  assert.ok(ready());
};
const reset = async () => {
  events = [ev('now', 1), ev('later', 75), ev('before', -75), ev('far', 200)];
  s().setView('week');
  s().setAnchor(new Date());
  await s().loadEvents({ quiet: true, fresh: true });
  await wait(() => ids().includes('later'));
};

test('two months on is there without a new question, on both sides', async () => {
  await reset();
  assert.deepEqual(ids(), ['before', 'later', 'now']);
  asked.length = 0;
  hold = new Promise(() => {});
  for (const days of [40, 75, -40]) {
    s().setAnchor(addDays(today, days));
    const day = addDays(today, days);
    assert.ok(s().loadedRange.from <= day && s().loadedRange.to > addDays(day, 1), `${days} days on`);
    assert.equal(s().loadingEvents, false);
  }
  hold = null;
});

test('a jump while the weeks around are loading: shown first, then the weeks around it', async () => {
  await reset();
  let answer;
  hold = new Promise((done) => { answer = done; });
  s().setAnchor(addDays(today, 60));
  await wait(() => asked.length > 0);
  hold = null;
  s().setAnchor(addDays(today, 200));
  await wait(() => ids().includes('far'));
  await wait(() => s().loadedRange.to > addDays(today, 280));
  answer();
  await new Promise((done) => setTimeout(done, 20));
  assert.ok(ids().includes('far'), 'the late answer of the weeks before changes nothing');
});

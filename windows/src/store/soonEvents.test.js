// Reminders come from the loaded events: today's stay loaded while another month is shown (audit
// 2026-12-23, round 6).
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
const { buildSchedule } = await import('../lib/notify.js');
const { addDays, dayStart, ymd } = await import('../lib/dates.js');

const ok = (data) => ({ status: 200, data });
/** The events as Google has them, whether its answers fail, and the stretches that were asked for. */
let events = [];
let down = false;
const asked = [];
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
    if (down) return { status: 500, data: {} };
    const q = { ...Object.fromEntries(url.searchParams), ...(req.query || req.params || {}) };
    const [from, to] = [new Date(q.timeMin), new Date(q.timeMax)];
    asked.push([from, to]);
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
const reset = async () => {
  events = [ev('tomorrow', 1), ev('soon', 9), ev('spring', 120)];
  down = false;
  s().setAnchor(new Date());
  await s().loadEvents({ quiet: true, fresh: true });
};
const jump = async (days, opts) => {
  useStore.setState((x) => ({ device: { ...x.device, view: 'week', anchor: ymd(addDays(today, days)) } }));
  await s().loadEvents({ quiet: true, ...opts });
};

test('another month shown: the coming days stay loaded, next to what is shown', async () => {
  await reset();
  for (const fresh of [false, true]) {
    await jump(120, { fresh });
    assert.deepEqual(ids(), ['soon', 'spring', 'tomorrow'], `fresh: ${fresh}`);
    assert.ok(s().loadedRange.from > addDays(today, 30), 'the views still know that today is not loaded whole');
    const now = addDays(today, 1).getTime() + 8 * 3600000;
    const items = buildSchedule({ events: s().events, tasks: [], entries: [], calendars: s().calendars, isVisible: () => true, notify: s().notifySettings(), now });
    assert.ok(items.some((x) => x.title === 'tomorrow'), JSON.stringify(items));
  }
  // What changed meanwhile comes along: moved, deleted and new.
  events = [ev('soon', 10), ev('new', 2), ev('spring', 120)];
  await jump(120, { fresh: true });
  assert.deepEqual(ids(), ['new', 'soon', 'spring']);
  assert.equal(s().events.find((e) => e.id === 'soon').start.getDate(), addDays(today, 10).getDate());
});

test('no answer while another month is shown: what was there stays, each event once', async () => {
  await reset();
  await jump(120);
  down = true;
  await jump(120, { fresh: true });
  assert.deepEqual(ids(), ['soon', 'spring', 'tomorrow']);
  assert.ok(s().eventErrors.work);
});

test('the shown weeks touch the coming days: one question for both', async () => {
  await reset();
  asked.length = 0;
  await jump(0, { fresh: true });
  // The months around, loaded ahead in the background, are a question of their own.
  const shown = asked.filter(([from, to]) => to - from < 100 * 86400000);
  assert.equal(new Set(shown.map(String)).size, 1);
  assert.ok(s().loadedRange.to >= addDays(today, 15));
});

test('days that could not be loaded are not known as empty ones (audit 2026-12-29, round 7)', async () => {
  await reset();
  const before = s().eventsKnown;
  down = true;
  await jump(300);
  // Its planned tasks do show, and the time entries stay with the same stretch.
  assert.ok(s().loadedRange.from <= addDays(today, 300) && s().loadedRange.to > addDays(today, 300));
  assert.deepEqual(s().eventsKnown, before);
  assert.deepEqual(ids(), ['soon', 'tomorrow']);
  down = false;
  // Shown again: asked for again, though its days count as loaded.
  asked.length = 0;
  s().setAnchor(addDays(today, 301));
  for (let i = 0; i < 50 && s().eventsKnown === before; i++) await new Promise((done) => setTimeout(done, 10));
  assert.ok(asked.length > 0);
  assert.ok(s().eventsKnown.from <= addDays(today, 300) && s().eventsKnown.to > addDays(today, 300));
  assert.ok(s().loadedRange.from <= addDays(today, 300) && s().loadedRange.to > addDays(today, 300));
});

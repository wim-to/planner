// What the audit of 2026-12-22 (rounds 16 and 17) found in the store: a task out of its slot although the
// service refused where it went, a guest dropped by a change of the list, a form a Stop replaced.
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
const { guestsOf } = await import('../lib/guests.js');
const { parseSlot, slotDescription, taskKey } = await import('../lib/planning.js');

const ok = (data) => ({ status: 200, data });
/** The events as Google has them, the ones whose writes it refuses, and what was sent. */
let events = {};
let refused = {};
let refuseTasks = false;
let refuseInsert = false;
const sent = [];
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
    const path = String(req.path);
    const method = req.method || 'GET';
    if (service !== 'google') return refuseTasks && method !== 'GET' ? { status: 403, data: {} } : ok({});
    if (path === 'calendars/work/events' && method === 'POST') {
      if (refuseInsert) return { status: 403, data: { error: { message: 'no' } } };
      events.made = { id: 'made', status: 'confirmed', organizer: { self: true }, ...req.body };
      return ok(events.made);
    }
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: Object.values(events).filter((x) => x.status !== 'cancelled') });
    const id = path.match(/^calendars\/work\/events\/(\w+)$/)?.[1];
    if (path.endsWith('/instances')) return ok({ items: [] });
    if (!id || !events[id]) return { status: 404, data: {} };
    if (method === 'GET') return ok(events[id]);
    sent.push([method, id]);
    if (id in refused) return { status: refused[id], data: { error: { message: 'no' } } };
    // As Google: a write of a deleted event answers 200, and it stays deleted.
    events[id] = method === 'DELETE' ? { ...events[id], status: 'cancelled' } : { ...events[id], ...req.body };
    return method === 'DELETE' ? { status: 204, data: null } : ok(events[id]);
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

const today = new Date();
const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h);
const line = (n) => ({ title: n.toUpperCase(), url: `https://app.clickup.com/t/${n}`, minutes: 30 });
const block = (...names) => slotDescription('Acme', names.map(line));
const key = (n) => taskKey('clickup', n);
const eventOf = (id, h, more) => ({ id, status: 'confirmed', summary: 'Acme', organizer: { self: true }, start: { dateTime: at(h).toISOString() }, end: { dateTime: at(h + 2).toISOString() }, ...more });
const keysOf = (id) => parseSlot(events[id].description).keys;

/** Slot "from" at 8:00 with `names`, slot "to" at 13:00 with two others. */
async function slots(names) {
  refused = {};
  refuseTasks = false;
  refuseInsert = false;
  const tasks = ['a', 'b', 'c', 'd', 'e'].map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n.toUpperCase(), url: line(n).url, listId: 'L', status: { name: 'open' }, done: false, ps: null, pe: null, projectId: 'P' }));
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: 'work', sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] },
    tasks: { x: { list: tasks } },
    undoEntry: null,
    toasts: [],
    ask: async () => true,
  }));
  events = { from: eventOf('from', 8, { description: block(...names) }), to: eventOf('to', 13, { description: block('d', 'e') }) };
  await s().loadEvents({ quiet: true });
  sent.length = 0;
  return { task: (n) => tasks.find((x) => x.id === n), to: s().events.find((x) => x.id === 'to') };
}

const planned = (task, n, h) => Object.assign(task(n), { planWhere: 'service', ps: at(h).toISOString() });

test('two tasks to a new slot that Google refuses: the old slot is untouched', async () => {
  const { task } = await slots(['a', 'b']);
  planned(task, 'a', 8);
  planned(task, 'c', 17);
  refuseInsert = true;
  assert.equal(await s().mergeIntoSlot(task('a'), task('c'), at(16), 30), null);
  assert.equal(events.from.status, 'confirmed');
  assert.deepEqual(keysOf('from'), ['a', 'b'].map(key));
  assert.equal(s().undoEntry, null);
});

test('two tasks to a new slot: the dragged one leaves its old slot', async () => {
  const { task } = await slots(['a', 'b', 'c']);
  planned(task, 'a', 8);
  // A planned task on its own: "d" is in the other slot, so it is taken out of it here.
  events.to.description = block('e');
  await s().loadEvents({ quiet: true });
  planned(task, 'd', 17);
  assert.ok(await s().mergeIntoSlot(task('a'), task('d'), at(16), 30));
  assert.deepEqual(keysOf('made'), ['a', 'd'].map(key));
  assert.deepEqual(keysOf('from'), ['b', 'c'].map(key));
});

test('a task to a meeting, its new time refused: it stays in its slot, without a link', async () => {
  const { task } = await slots(['a', 'b', 'c']);
  planned(task, 'a', 8);
  events.meet = eventOf('meet', 17, { summary: 'Meeting' });
  await s().loadEvents({ quiet: true });
  refuseTasks = true;
  await s().linkMeeting(task('a'), s().events.find((e) => e.id === 'meet'));
  assert.deepEqual(keysOf('from'), ['a', 'b', 'c'].map(key));
  assert.equal(s().planning.meetings[key('a')], undefined);
  refuseTasks = false;
  await s().linkMeeting(task('a'), s().events.find((e) => e.id === 'meet'));
  assert.deepEqual(keysOf('from'), ['b', 'c'].map(key));
  assert.equal(s().planning.meetings[key('a')].ev, 'meet');
});

test('undo of a task added to a slot takes it out again', async () => {
  const { task, to } = await slots(['b', 'c']);
  planned(task, 'a', 17);
  await s().addToSlotUndoable(task('a'), to);
  assert.ok(keysOf('to').includes(key('a')));
  await s().undo();
  assert.ok(!keysOf('to').includes(key('a')));
});

const me = { email: 'a@x.com', self: true, organizer: true, responseStatus: 'accepted' };
const guest = (email) => ({ email, responseStatus: 'accepted' });

test('a guest added on the phone stays when one is added here', async () => {
  await slots(['a', 'b']);
  events.lunch = eventOf('lunch', 12, { attendees: [me, guest('ann@y.com')] });
  await s().loadEvents({ quiet: true });
  useStore.setState({ ask: async () => 'none' });
  const ev = s().events.find((e) => e.id === 'lunch');
  events.lunch = { ...events.lunch, attendees: [me, guest('ann@y.com'), guest('bob@y.com')] };
  assert.ok(await s().saveEvent(ev, { guests: [...guestsOf(ev.rawAttendees), { email: 'carol@y.com' }] }));
  assert.deepEqual(events.lunch.attendees.map((x) => x.email), ['a@x.com', 'ann@y.com', 'bob@y.com', 'carol@y.com']);
});

test('Stop that needs input asks before it replaces a half-filled form', async () => {
  const time = { db: 'd', title: 'Name', date: 'Datum', status: 'Status', running: 'Bezig', done: 'Klaar', descriptionRequired: true, acct: '0', roundingMinutes: 0 };
  let asked = 0;
  const entry = { id: 'p1', projectId: 'T', start: at(8), running: true, description: '', taskIds: [], opdrachtIds: [], extraValues: {} };
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'T', name: 'T', sources: [], time }] }, entries: [entry], panel: { type: 'new', kind: 'event' }, ask: async () => void asked++ }));
  const off = s().setLeaveGuard(() => true);
  assert.equal(await s().stopTimer(entry), false);
  assert.equal(s().panel.type, 'new');
  assert.equal(asked, 1);
  // The form that starts another timer goes on after the stop, without a question.
  useStore.setState({ panel: { type: 'new', kind: 'timer' } });
  await s().stopTimer(entry, { fromForm: true, then: { projectId: 'T', description: 'Next' } });
  assert.equal(s().panel.type, 'stop');
  assert.equal(s().panel.then.description, 'Next');
  assert.equal(asked, 1);
  off?.();
});

const lunch = async (...names) => {
  await slots(['a', 'b']);
  events.lunch = eventOf('lunch', 12, { attendees: [me, ...names.map(guest)] });
  await s().loadEvents({ quiet: true });
  useStore.setState({ ask: async () => 'none' });
};
const shownLunch = () => s().events.find((e) => e.id === 'lunch');
const invited = () => events.lunch.attendees.map((x) => x.email).slice(1);

test('a guest list still waiting to be sent is the one the next change builds on', async () => {
  await lunch('ann@y.com', 'bob@y.com');
  // No answer from Google: bob out and carol in wait here.
  refused = { lunch: 0 };
  await s().saveEvent(shownLunch(), { guests: [{ email: 'ann@y.com' }, { email: 'carol@y.com' }] });
  refused = {};
  assert.deepEqual(invited(), ['ann@y.com', 'bob@y.com']);
  await s().saveEvent(shownLunch(), { guests: [...guestsOf(shownLunch().rawAttendees), { email: 'dave@y.com' }] });
  for (let i = 0; i < 20 && invited().length !== 3; i += 1) {
    await s().poll().catch(() => {});
    await new Promise((done) => { setTimeout(done, 100); });
  }
  assert.deepEqual(invited(), ['ann@y.com', 'carol@y.com', 'dave@y.com']);
});

test('a guest added on the phone while the form is open stays, also after a refresh here', async () => {
  await lunch('ann@y.com');
  const before = shownLunch().rawAttendees;
  events.lunch = { ...events.lunch, attendees: [me, guest('ann@y.com'), guest('bob@y.com')] };
  await s().loadEvents({ quiet: true });
  await s().saveEvent(shownLunch(), { guests: [...guestsOf(before), { email: 'carol@y.com' }], guestsBefore: before });
  assert.deepEqual(invited(), ['ann@y.com', 'bob@y.com', 'carol@y.com']);
});

test('a shorter slot undone: its tasks have their own times back (audit 2026-12-23, round 6)', async () => {
  const { task } = await slots(['a', 'b']);
  const { offsetISO } = await import('../lib/dates.js');
  const plan = (n, h) => Object.assign(task(n), { ps: offsetISO(at(h)), pe: offsetISO(at(h + 1)) });
  plan('a', 8);
  plan('b', 9);
  const times = () => ['a', 'b'].map((n) => s().tasks.x.list.find((x) => x.id === n)).map((x) => [x.ps, x.pe]);
  const before = times();
  const ev = s().events.find((x) => x.id === 'from');
  assert.ok(await s().saveEvent(ev, { start: at(8), end: at(9) }));
  assert.equal(times()[1][0], offsetISO(at(8)));
  await s().undo();
  assert.deepEqual(times(), before);
});

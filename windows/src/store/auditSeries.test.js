// Fourth audit round (docs/audit/2026-12-22/report.md): a changed series keeps the open occurrence's own
// text, the tasks linked to its occurrences and the days that were left out.
import { test } from 'node:test';
import assert from 'node:assert/strict';
process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...a) => every(...a).unref();
const { localJson } = await import('../platform/storage.js');
const { fromGoogle } = await import('../lib/google.js');
const { useStore } = await import('./useStore.js');
const { NO_REPEAT } = await import('../lib/eventRepeat.js');
const M = { id: 's', summary: 'Weekly', description: 'series text', status: 'confirmed', recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO'], start: { dateTime: '2026-11-02T10:00:00+01:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-11-02T11:00:00+01:00', timeZone: 'Europe/Brussels' } };
const OID = 's_20261130T090000Z';
const ONE = { ...M, id: OID, recurrence: undefined, recurringEventId: 's', originalStartTime: { dateTime: '2026-11-30T10:00:00+01:00' }, start: { dateTime: '2026-11-30T10:00:00+01:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-11-30T11:00:00+01:00', timeZone: 'Europe/Brussels' } };
let master = M, offline = false, deleted = []; const sent = [];
const platform = { kind: 'web', storage: localJson(globalThis.localStorage),
  accounts: async () => ({ google: { connected: true }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] } }),
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (offline) return { status: 0, data: null };
    if (req.method && req.method !== 'GET') { if (service === 'google' && path.startsWith('calendars/')) sent.push([req.method, path.replace('calendars/', ''), req.body, req.query]);
      return { status: 200, data: { ...M, id: path.endsWith('/events') ? req.body.id || 'new' : path.split('/')[3], ...req.body } }; }
    if (path === 'users/me/calendarList') return { status: 200, data: { items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] } };
    if (path.endsWith('/instances')) return { status: 200, data: { items: deleted } };
    if (path.endsWith('/events/s')) return { status: 200, data: master };
    if (path.endsWith('/events')) return { status: 200, data: { items: [] } };
    return { status: 404, data: {} };
  }, notify() {}, getMini: async () => false, updateReady: async () => null, takeCalendarOpen: async () => [] };
platform.syncAccounts = platform.accounts;
for (const n of ['setTheme','onAuthChanged','onFocus','onTrayAction','onUpdateReady','onMiniChanged','onCalendarPending','onNotificationClick','setTimerState','setLocale']) platform[n] = () => () => {};
const s = () => useStore.getState();
await s().init(platform);
const save = async (ev, scope, ch) => { sent.length = 0; useStore.setState({ askScope: async () => scope, ask: async () => 'all' }); return s().saveEvent(ev, ch); };
const own = fromGoogle({ ...ONE, summary: 'Kick-off', description: 'my notes for today', location: 'Room 9', start: { dateTime: '2026-12-01T15:00:00+01:00' }, end: { dateTime: '2026-12-01T17:00:00+01:00' }, extendedProperties: { private: { plannerNote: 'n1' } } }, 'work');

for (const scope of ['all', 'following']) test(`does not repeat (${scope}) keeps the open occurrence's own text`, async () => {
  await save(own, scope, { repeat: NO_REPEAT });
  const b = sent[0][2];
  assert.equal(b.description, 'my notes for today'); 
});
test('following: time of moved occurrence stays when it stops repeating', async () => {
  await save(own, 'following', { repeat: NO_REPEAT });
  assert.match(sent[0][2].start.dateTime, /^2026-12-01T15/);
});
for (const [n, scope, ch, first, later] of [
  ['title, following', 'following', { title: 'x' }, 'new_20261130T090000Z', 'new_20261207T090000Z'],
  ['later, all', 'all', { start: new Date(2026, 10, 30, 11), end: new Date(2026, 10, 30, 12), allDay: false }, 's_20261130T100000Z', 's_20261207T100000Z'],
  ['a day later, following', 'following', { start: new Date(2026, 11, 1, 10), end: new Date(2026, 11, 1, 11), allDay: false }, 'new_20261201T090000Z', 'new_20261208T090000Z'],
  ['zone, all', 'all', { zone: 'America/New_York', start: new Date('2026-11-30T15:00:00Z'), end: new Date('2026-11-30T16:00:00Z'), allDay: false }, 's_20261130T150000Z', 's_20261207T150000Z'],
  ['whole day, all', 'all', { start: new Date(2026, 10, 30), end: new Date(2026, 11, 1), allDay: true }, 's_20261130', 's_20261207'],
])
  test(`links follow the occurrences Google renames: ${n}`, async () => {
    const EARLIER = 's_20261109T090000Z';
    useStore.setState((st) => ({ planning: { ...st.planning, meetings: { 'notion:t0': { cal: 'work', ev: EARLIER }, 'notion:t1': { cal: 'work', ev: OID, o: 2 }, 'notion:t2': { cal: 'work', ev: 's_20261207T090000Z' } } }, reconcileMeetings: async () => {} }));
    await save(fromGoogle({ ...ONE, extendedProperties: { private: { plannerNote: 'n1' } } }, 'work'), scope, ch);
    const m = s().planning.meetings;
    // The new series has the id that was sent with it.
    const id = (x) => (scope === 'following' ? x.replace('new', sent[0][2].id) : x);
    assert.deepEqual([m['notion:t1'], m['notion:t2'].ev], [{ cal: 'work', ev: id(first), o: 2 }, id(later)]);
    if (scope === 'following') assert.equal(m['notion:t0'].ev, EARLIER);
    else assert.notEqual(m['notion:t0'].ev, EARLIER);
    // The meeting note of this one occurrence goes to its new name.
    assert.ok(sent.some(([method, path, body]) => method === 'PATCH' && path.endsWith(id(first)) && body.extendedProperties.private.plannerNote === 'n1'));
  });
test('an occurrence deleted on its own stays away when the series moves or goes on as a new one', async () => {
  deleted = [{ status: 'cancelled', originalStartTime: { dateTime: '2026-12-14T10:00:00+01:00' } }, { status: 'confirmed', originalStartTime: { dateTime: '2026-12-21T10:00:00+01:00' } }];
  await save(fromGoogle(ONE, 'work'), 'following', { title: 'x' });
  assert.deepEqual(sent[0][2].recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=MO', 'EXDATE:20261214T090000Z']);
  assert.ok(!sent[1][2].recurrence.some((l) => /EXDATE/.test(l)));
  await save(fromGoogle(ONE, 'work'), 'all', { start: new Date(2026, 11, 1, 11), end: new Date(2026, 11, 1, 12), allDay: false });
  assert.deepEqual(sent[0][2].recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=TU', 'EXDATE:20261215T100000Z']);
  // Only another title: nothing moves, so nothing is written about it.
  await save(fromGoogle(ONE, 'work'), 'all', { title: 'y' });
  assert.equal(sent[0][2].recurrence, undefined);
  deleted = [];
});
for (const [n, scope, ch] of [['time all', 'all', { start: new Date(2026, 10, 30, 11), end: new Date(2026, 10, 30, 12), allDay: false }], ['zone all', 'all', { zone: 'America/New_York', start: new Date('2026-11-30T15:00:00Z'), end: new Date('2026-11-30T16:00:00Z'), allDay: false }], ['title following', 'following', { title: 'x' }]])
  test(`EXDATE: ${n}`, async () => {
    master = { ...M, recurrence: [...M.recurrence, 'EXDATE;TZID=Europe/Brussels:20261221T100000'] };
    await save(fromGoogle(ONE, 'work'), scope, ch); master = M;
    if (n === 'title following') assert.ok(sent[0][2].recurrence.some((l) => /EXDATE/.test(l)));
    else assert.ok(!(sent[0][2].recurrence || master.recurrence).some((l) => l.includes('Europe/Brussels:20261221T100000')) && sent[0][2].recurrence);
  });
test('offline: new weekly event dragged a day', async () => {
  offline = true;
  const ev = await s().createEvent({ calId: 'work', title: 'W', start: new Date(2027, 0, 4, 10), end: new Date(2027, 0, 4, 11), recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO'], timeZone: 'Europe/Brussels' });
  await save(s().currentEvent(ev), 'this', { start: new Date(2027, 0, 5, 10), end: new Date(2027, 0, 5, 11), allDay: false });
  offline = false; sent.length = 0; await s().flushOutbox();
  assert.deepEqual(sent.at(-1)[2].recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=TU']);
});
test('offline: new weekly event deleted and undone stays weekly', async () => {
  offline = true;
  const ev = await s().createEvent({ calId: 'work', title: 'W', start: new Date(2027, 0, 4, 10), end: new Date(2027, 0, 4, 11), recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO'], timeZone: 'Europe/Brussels' });
  let undo; const push = s().pushUndo; useStore.setState({ ask: async () => ({ value: 'this' }), pushUndo: (_, r) => (undo = r) });
  await s().deleteEvent(s().currentEvent(ev)); await undo(); useStore.setState({ pushUndo: push });
  offline = false; sent.length = 0; await s().flushOutbox();
  assert.ok(sent.at(-1)[2].recurrence);
});
test('offline: guests added to a waiting event with "email them" are invited', async () => {
  offline = true;
  const ev = await s().createEvent({ calId: 'work', title: 'W', start: new Date(2027, 0, 4, 10), end: new Date(2027, 0, 4, 11) });
  await save(s().currentEvent(ev), 'this', { guests: [{ email: 'g@x.com', name: '', optional: true }] });
  offline = false; sent.length = 0; await s().flushOutbox();
  assert.equal(sent.at(-1)[3].sendUpdates, 'all');
});
// Round 5 of the audit.
test('a monthly series dragged from 1 May to 30 April starts on a 30th', async () => {
  master = { ...M, recurrence: ['RRULE:FREQ=MONTHLY'], start: { dateTime: '2026-01-01T10:00:00+01:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-01-01T11:00:00+01:00', timeZone: 'Europe/Brussels' } };
  const ev = fromGoogle({ ...ONE, id: 's_20260501T080000Z', originalStartTime: { dateTime: '2026-05-01T10:00:00+02:00' }, start: { dateTime: '2026-05-01T10:00:00+02:00' }, end: { dateTime: '2026-05-01T11:00:00+02:00' } }, 'work');
  useStore.setState((st) => ({ planning: { ...st.planning, meetings: { 'notion:t1': { cal: 'work', ev: ev.id } } } }));
  await save(ev, 'all', { start: new Date(2026, 3, 30, 10), end: new Date(2026, 3, 30, 11), allDay: false }); master = M;
  assert.equal(sent[0][2].start.dateTime.slice(8, 10), '30', JSON.stringify([sent[0][2], s().planning.meetings]));
});
test('deleting this and following removes the added later day', async () => {
  master = { ...M, recurrence: [...M.recurrence, 'RDATE:20261211T090000Z'] };
  sent.length = 0; useStore.setState({ ask: async () => ({ value: 'following' }) });
  await s().deleteEvent(fromGoogle(ONE, 'work')); master = M;
  assert.ok(!sent[0][2].recurrence.some((l) => l.includes('20261211')), JSON.stringify(sent[0][2].recurrence));
});

for (const scope of ['all', 'following']) test(`a linked task keeps its own time in the meeting when a series moves (${scope}, audit 2026-12-29, round 2)`, async () => {
  const task = { key: 'notion:t1', id: 't1', done: false, ps: '2026-11-30T10:30:00+01:00', pe: '2026-11-30T10:45:00+01:00' };
  const planned = [];
  const { setPlanning, tasks, planning } = s();
  useStore.setState({ tasks: { 'p#0': { list: [task] } }, planning: { ...planning, meetings: { 'notion:t1': { cal: 'work', ev: OID } } }, setPlanning: async (t, ps, pe) => planned.push([t.key, Date.parse(ps), Date.parse(pe)]) });
  await save(fromGoogle(ONE, 'work'), scope, { start: new Date(2026, 11, 2, 14), end: new Date(2026, 11, 2, 15), allDay: false });
  useStore.setState({ setPlanning, tasks, planning });
  assert.deepEqual(planned, [['notion:t1', +new Date(2026, 11, 2, 14, 30), +new Date(2026, 11, 2, 14, 45)]]);
});

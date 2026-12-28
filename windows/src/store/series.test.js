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
let offline = false;
let listed = [];
let refused = false;
/** Which writes Google refuses, when a test says so. */
let refuses = null;
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts: async () => ({ google: { connected: true }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] } }),
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    if (offline) return { status: 0, data: null };
    if (refuses && refuses(req.method || 'GET', path)) return { status: 403, data: { error: { message: 'no' } } };
    if (gone && req.method === 'PATCH' && path.endsWith(gone)) return { status: 404, data: {} };
    if (req.method && req.method !== 'GET') {
      if (service === 'google' && path.startsWith('calendars/')) sent.push([req.method, path.replace('calendars/', ''), req.body, req.query]);
      const cal = path.split('/')[1];
      return { status: 200, data: { ...MASTER, id: path.endsWith('/events') ? `new-${cal}` : path.split('/')[3], ...req.body } };
    }
    if (path === 'users/me/calendarList') return { status: 200, data: { items: ['work', 'home'].map((id) => ({ id, summary: id, primary: id === 'work', accessRole: 'owner' })) } };
    if (path.endsWith('/events/s')) return { status: 200, data: MASTER };
    if (path.endsWith('/instances')) return refused ? { status: 403, data: { error: { message: 'Forbidden' } } } : { status: 200, data: { items: [] } };
    if (path === 'calendars/work/events') return { status: 200, data: { items: listed } };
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
const realAsk = s().ask;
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

test('"this and following" from a moved occurrence: without a new time the series stays on its own days', async () => {
  // Planned on Monday 30 November, moved on its own to Wednesday; only the title changes now.
  const wed = { ...ONE, start: { dateTime: '2026-12-02T15:00:00+01:00' }, end: { dateTime: '2026-12-02T17:00:00+01:00' } };
  sent.length = 0;
  useStore.setState({ askScope: async () => 'following' });
  await s().saveEvent(fromGoogle(wed, 'work'), { title: 'New' });
  const body = sent[0][2];
  assert.deepEqual([body.summary, body.recurrence], ['New', ['RRULE:FREQ=WEEKLY;BYDAY=MO']]);
  assert.match(body.start.dateTime, /^2026-11-30T10:00/);
  assert.match(body.end.dateTime, /^2026-11-30T11:00/);
});

test('a series is left as it is when Google does not say which days were deleted', async () => {
  refused = true;
  try {
    const start = new Date('2026-12-01T10:00:00+01:00');
    const end = new Date('2026-12-01T11:00:00+01:00');
    assert.deepEqual(await save('following', { title: 'New' }), []);
    assert.deepEqual(await save('all', { start, end }), []);
  } finally {
    refused = false;
  }
});

test('a series in another time zone keeps that zone', async () => {
  const start = MASTER.start;
  MASTER.start = { ...start, timeZone: 'America/New_York' };
  const later = { start: new Date(2026, 10, 30, 12), end: new Date(2026, 10, 30, 13), allDay: false };
  assert.equal((await save('all', later))[0][2].start.timeZone, 'America/New_York');
  assert.equal((await save('following', later))[0][2].start.timeZone, 'America/New_York');
  assert.equal((await save('following', { title: 'New' }))[0][2].start.timeZone, 'America/New_York');
  MASTER.start = start;
});

test('an event that goes to another calendar keeps its tasks', async () => {
  const link = (ev) => useStore.setState({ planning: { ...s().planning, meetings: { 'notion:t1': { cal: 'work', ev, o: 0 }, 'notion:t2': { cal: 'work', ev: 'other' } } } });
  // Whether the event is really there is asked of Google, which this one doesn't know.
  const { reconcileMeetings } = s();
  useStore.setState({ reconcileMeetings: async () => {} });
  const linked = () => s().planning.meetings['notion:t1'];
  link('s_1');
  await save('this', { calId: 'home' });
  assert.deepEqual(linked(), { cal: 'home', ev: sent[0][2].id, o: 0 });
  link('s_20261130T090000Z');
  await save('all', { calId: 'home' });
  assert.deepEqual(linked(), { cal: 'home', ev: 's_20261130T090000Z', o: 0 });
  link('e2');
  useStore.setState({ askScope: async () => 'this' });
  await s().saveEvent(fromGoogle({ ...MASTER, id: 'e2', recurrence: undefined }, 'work'), { calId: 'home' });
  assert.deepEqual(linked(), { cal: 'home', ev: 'e2', o: 0 });
  assert.deepEqual(s().planning.meetings['notion:t2'], { cal: 'work', ev: 'other' });
  useStore.setState({ reconcileMeetings });
});

test('Undo of a delete without a connection: the event is back at once, and nothing of it is lost', async () => {
  const ev = fromGoogle({ id: 'e9', summary: 'Review', status: 'confirmed', start: MASTER.start, end: MASTER.end }, 'work');
  let undo;
  useStore.setState({ events: [ev], ask: async () => ({ value: 'this' }), pushUndo: (_, run) => (undo = run), planning: { ...s().planning, meetings: { 'notion:t1': { cal: 'work', ev: 'e9', o: 0 } } } });
  offline = true;
  await s().deleteEvent(ev);
  await undo();
  const [back] = s().events;
  assert.deepEqual([back.id, back.title, back.start], ['e9', 'Review', ev.start]);
  assert.deepEqual(s().planning.meetings['notion:t1'], { cal: 'work', ev: 'e9', o: 0 });
  offline = false;
  sent.length = 0;
  await s().flushOutbox();
  const last = sent.at(-1);
  assert.deepEqual([last[0], last[2].id, last[2].summary, last[2].status], ['POST', 'e9', 'Review', 'confirmed']);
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

test('repeating events: another rule for the whole series, from here on, or none', async () => {
  const { NO_REPEAT } = await import('../lib/eventRepeat.js');
  // The event is Monday 30 November 2026; the series began on Monday 2 November.
  const two = { ...NO_REPEAT, kind: 'weekly', every: 2, days: [1] };
  const [all] = await save('all', { repeat: two });
  assert.deepEqual([all[1], all[2].recurrence], ['work/events/s', ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO']]);
  assert.match(all[2].start.dateTime, /^2026-11-02T10:00/);

  // The last Monday of the month: the first one on or after the series' start.
  const [monthly] = await save('all', { repeat: { ...NO_REPEAT, kind: 'monthly', by: 'last' } });
  assert.deepEqual(monthly[2].recurrence, ['RRULE:FREQ=MONTHLY;BYDAY=-1MO']);
  assert.match(monthly[2].start.dateTime, /^2026-11-30T10:00/);
  assert.match(monthly[2].end.dateTime, /^2026-11-30T11:00/);

  const following = await save('following', { repeat: { ...two, end: 'count', count: 4 } });
  assert.deepEqual(following.map(([m, p]) => [m, p]), [['POST', 'work/events'], ['PATCH', 'work/events/s']]);
  assert.deepEqual(following[0][2].recurrence, ['RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;COUNT=4']);
  assert.match(following[0][2].start.dateTime, /^2026-11-30T10:00/);
  assert.deepEqual(following[1][2], { recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261130T085959Z'] });

  // No longer repeating: the event that was open is the one that stays.
  const [once] = await save('all', { repeat: NO_REPEAT });
  assert.equal(once[2].recurrence, null);
  assert.match(once[2].start.dateTime, /^2026-11-30T10:00/);
  const [single] = await save('following', { repeat: NO_REPEAT });
  assert.equal('recurrence' in single[2], false);
});

test('one event starts repeating, and undo makes it one event again', async () => {
  const { NO_REPEAT } = await import('../lib/eventRepeat.js');
  const raw = { ...MASTER, id: 'e2', recurrence: undefined };
  // Google lists its occurrences, not the series.
  listed = [{ ...raw, id: 'e2_20261102T090000Z', recurringEventId: 'e2' }];
  sent.length = 0;
  useStore.setState((st) => ({ planning: { ...st.planning, meetings: { task: { cal: 'work', ev: 'e2' } } } }));
  let undo;
  useStore.setState({ askScope: async () => 'this', pushUndo: (_, run) => (undo = run) });
  await s().saveEvent(fromGoogle(raw, 'work'), { repeat: { ...NO_REPEAT, kind: 'daily', every: 2 } });
  assert.deepEqual([sent[0][0], sent[0][1], sent[0][2].recurrence], ['PATCH', 'work/events/e2', ['RRULE:FREQ=DAILY;INTERVAL=2']]);
  assert.ok(sent[0][2].start.timeZone);
  assert.equal(s().planning.meetings.task.ev, 'e2_20261102T090000Z');
  listed = [raw];
  sent.length = 0;
  await undo();
  assert.deepEqual([sent[0][1], sent[0][2].recurrence], ['work/events/e2', null]);
  assert.equal(s().planning.meetings.task.ev, 'e2');
});

test('Meet, visibility, guest permissions, attachments and the time zone reach Google', async () => {
  const saved = await save('all', { conferenceData: { createRequest: { requestId: 'r' } }, visibility: 'private', guestRights: { modify: false, invite: false, see: true }, attachments: [{ fileUrl: 'u', title: 'Plan' }] });
  assert.deepEqual(saved, [['PATCH', 'work/events/s', { visibility: 'private', conferenceData: { createRequest: { requestId: 'r' } }, guestsCanModify: false, guestsCanInviteOthers: false, guestsCanSeeOtherGuests: true, attachments: [{ fileUrl: 'u', title: 'Plan' }] }]]);
  assert.deepEqual([sent[0][3].conferenceDataVersion, sent[0][3].supportsAttachments], [1, true]);

  // 10:00 in New York instead of here: the same clock times and days, for the whole series and from here on.
  const zone = { zone: 'America/New_York', start: new Date('2026-11-30T15:00:00Z'), end: new Date('2026-11-30T16:00:00Z'), allDay: false };
  const [[, , all]] = await save('all', zone);
  assert.deepEqual([all.start.dateTime, all.start.timeZone], ['2026-11-02T15:00:00.000Z', 'America/New_York']);
  assert.deepEqual(all.recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=MO']);
  const [[, , next]] = await save('following', zone);
  assert.deepEqual([next.start.dateTime, next.start.timeZone, next.recurrence], ['2026-11-30T15:00:00.000Z', 'America/New_York', ['RRULE:FREQ=WEEKLY;BYDAY=MO']]);
  const [[, , one]] = await save('this', zone);
  assert.equal(one.start.timeZone, 'America/New_York');
  assert.equal(new Date(one.start.dateTime).getTime(), zone.start.getTime());

  // An event keeps its own zone when only its time changes.
  sent.length = 0;
  await s().saveEvent(fromGoogle({ id: 'e9', start: { dateTime: '2026-11-30T15:00:00Z', timeZone: 'Asia/Tokyo' }, end: { dateTime: '2026-11-30T16:00:00Z' } }, 'work'), { start: zone.start, end: zone.end, allDay: false });
  assert.equal(sent[0][2].start.timeZone, 'Asia/Tokyo');
});

test('another calendar and other fields together: refused halfway, nothing of it stays', async () => {
  const raw = { id: 'm1', summary: 'Review', status: 'confirmed', start: MASTER.start, end: MASTER.end };
  const ev = fromGoogle(raw, 'work');
  // A refusal reads the calendar again.
  listed = [raw];
  const change = async (no) => {
    sent.length = 0;
    refuses = no;
    useStore.setState({ events: [ev] });
    await s().saveEvent(ev, { calId: 'home', title: 'New' });
    refuses = null;
    return sent.map(([m, p]) => [m, p]);
  };
  // The move is refused: the title wasn't sent either.
  assert.deepEqual(await change((m, p) => p.endsWith('/move')), []);
  // The title is refused: back to its own calendar.
  assert.deepEqual(await change((m) => m === 'PATCH'), [['POST', 'work/events/m1/move'], ['POST', 'home/events/m1/move']]);
  assert.deepEqual(s().events.filter((e) => e.id === 'm1' && !e.calId.includes('#')).map((e) => e.calId), ['work']);
  assert.deepEqual(await change(null), [['POST', 'work/events/m1/move'], ['PATCH', 'home/events/m1']]);
  assert.deepEqual(s().events.filter((e) => e.id === 'm1' && !e.calId.includes('#')).map((e) => [e.calId, e.title]), [['home', 'New']]);
});

test('a question another one replaces counts as cancelled', async () => {
  // The tests above put their own answer in place.
  useStore.setState({ ask: realAsk, confirm: null });
  const first = s().ask({ title: 'a' });
  const second = s().ask({ title: 'b' });
  assert.equal(await first, undefined);
  s().answer(true);
  assert.equal(await second, true);
});

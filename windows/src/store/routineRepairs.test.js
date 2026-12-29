// Routines and the calendar after a write that failed halfway (audit 2026-12-23, round 4).
import test from 'node:test';
import assert from 'node:assert/strict';
import { routinesSlice } from './routinesSlice.js';
import { VOCABS } from '../lib/routineNames.js';
import { calendarMoments } from '../lib/routines.js';
import { ymd } from '../lib/dates.js';

const V = VOCABS.nl;
const P = V.props;
const OLD = '2026-01-01T00:00:00.000Z';
const settle = () => new Promise((r) => setTimeout(r, 20));

/** A store over one routine page in Notion and a Google Calendar that can refuse deletes. */
async function world({ props = {}, projects = [], settingsPull = true } = {}) {
  let page = {
    id: 'aaaa-bbbb',
    url: '',
    created_time: '2026-01-01T09:00:00.000Z',
    last_edited_time: '2026-01-01T09:00:00.000Z',
    properties: { [P.name]: { title: [{ plain_text: 'Pil' }] }, [P.times]: { rich_text: [{ plain_text: '08:00' }] }, [P.repeat]: { select: { name: V.repeat.daily } }, [P.always]: { checkbox: true }, ...props },
  };
  const cal = new Map();
  const w = { cal, refuse: false, archived: false, notion: [], undo: null, toasts: [] };
  let n = 0;
  const N = {
    columns: async () => Object.values(P),
    queryAll: async (db) => (db === 'db' && !w.archived ? [page] : []),
    page: async (id) => (id.replace(/-/g, '') === 'aaaabbbb' ? { ...page, archived: w.archived } : null),
    create: async (db, props2) => (w.notion.push(['create', props2]), { id: `log${++n}`, created_time: new Date().toISOString() }),
    update: async (id, props2) => {
      w.notion.push(['update', id, props2]);
      if (id === page.id) page = { ...page, properties: { ...page.properties, ...props2 } };
    },
    archive: async (id) => w.notion.push(['archive', id]),
  };
  const shown = (calId, e) => ({
    id: e.recurrence ? `${e.id}_1` : e.id,
    calId,
    title: e.summary,
    start: new Date(e.start.dateTime),
    end: new Date(e.end.dateTime),
    allDay: false,
    transparency: 'opaque',
    creator: e.creator,
    recurringEventId: e.recurrence ? e.id : null,
    routineId: e.extendedProperties.private.plannerRoutine,
    routineAt: e.extendedProperties.private.plannerRoutineAt || null,
  });
  const google = {
    insert: async (calId, body) => void cal.set(`${calId}|${body.id}`, { creator: 'me@x.com', updated: OLD, status: 'confirmed', ...body }),
    event: async (calId, id) => cal.get(`${calId}|${id}`) || null,
    patch: async () => {},
    history: async () => null,
    remove: async (calId, id) => {
      if (w.refuse) throw Object.assign(new Error('busy'), { status: 500 });
      // Google keeps a deleted event, as cancelled.
      cal.set(`${calId}|${id}`, { ...cal.get(`${calId}|${id}`), status: 'cancelled', updated: new Date().toISOString() });
    },
  };
  let state = {
    settings: { lang: 'nl', projects, routines: { db: 'db', log: 'log', acct: '0', cats: { '': { cal: 'cal@x' } } } },
    accounts: { notion: { connected: true }, google: { connected: true }, list: { google: [{ acct: 'main', name: 'me@x.com', main: true }] } },
    events: [],
  };
  const set = (x) => {
    state = { ...state, ...(typeof x === 'function' ? x(state) : x) };
  };
  const get = () => state;
  Object.assign(state, routinesSlice(set, get, { N: () => N, toast: (text) => w.toasts.push(text), t: (k) => k, errText: String, google: () => google, pullSettings: async () => settingsPull }));
  Object.assign(state, {
    loadEvents: async () => set({ events: [...cal.entries()].filter(([, e]) => e.status !== 'cancelled').map(([key, e]) => shown(key.split('|')[0], e)) }),
    scheduleNotifications: () => {},
    updateSettings: (fn) => set((s) => ({ settings: fn(structuredClone(s.settings)) })),
    pushUndo: (label, fn) => (w.undo = fn),
    saveEvent: async (ev, change) => {
      const saved = { ...ev, ...change };
      set((s) => ({ events: s.events.map((x) => (x.id === ev.id ? saved : x)) }));
      return saved;
    },
    removeEventQuietly: async (ev) => (set((s) => ({ events: s.events.filter((x) => x.id !== ev.id) })), true),
    createEvent: async (e) => (set((s) => ({ events: [...s.events, { id: 'again', routineId: e.extendedProperties.private.plannerRoutine, routineAt: null, recurringEventId: null, ...e }] })), true),
    restoreOccurrence: async (ev) => (set((s) => ({ events: [...s.events, ev] })), true),
  });
  await get().loadRoutines();
  await settle();
  w.s = get;
  w.set = set;
  w.keys = () => [...cal.keys()].filter((k) => cal.get(k).status !== 'cancelled').sort();
  w.page = (fn) => (page = fn(page));
  return w;
}
const SERIES = (time, cal = 'cal@x') => `${cal}|rtaaaabbbb${time}`;

test('a series whose delete failed goes at the next load', async () => {
  const w = await world();
  await w.s().ensureRoutineSeries();
  await settle();
  assert.deepEqual(w.keys(), [SERIES('0800')]);
  w.refuse = true;
  const r = w.s().routines.list[0];
  await w.s().saveRoutine({ ...r, times: ['09:00'] }, r);
  await settle();
  assert.deepEqual(w.keys(), [SERIES('0800'), SERIES('0900')], 'the old one stayed behind');
  w.refuse = false;
  await w.s().loadEvents();
  await w.s().ensureRoutineSeries();
  assert.deepEqual(w.keys(), [SERIES('0900')]);
});

test('a left-behind series stays while the settings, Notion or Google may know better', async () => {
  const stale = async (w, over = {}) => {
    const body = { id: 'rtaaaabbbb0700', summary: 'Pil', start: { dateTime: '2026-01-01T07:00:00' }, end: { dateTime: '2026-01-01T07:15:00' }, recurrence: ['RRULE:FREQ=DAILY'], extendedProperties: { private: { plannerRoutine: 'aaaabbbb', plannerRoutineAt: '07:00' } }, creator: 'me@x.com', updated: OLD, status: 'confirmed', ...over };
    w.cal.set(SERIES('0700'), body);
    await w.s().loadEvents();
    await w.s().ensureRoutineSeries();
    return w.keys().includes(SERIES('0700'));
  };
  assert.equal(await stale(await world()), false, 'it goes');
  assert.equal(await stale(await world({ settingsPull: false })), true, 'the settings could not be read');
  assert.equal(await stale(await world(), { creator: 'other@x.com' }), true, "someone else's, on a shared calendar");
  assert.equal(await stale(await world(), { updated: new Date().toISOString() }), true, 'another device just wrote it');
});

test('a series the user moved to another calendar stays, also with a renamed column in Notion', async () => {
  const w = await world();
  await w.s().ensureRoutineSeries();
  await settle();
  const old = w.cal.get(SERIES('0800'));
  w.cal.set(SERIES('0800'), { ...old, status: 'cancelled' });
  w.cal.set(SERIES('0800', 'other@x'), old);
  await w.s().loadEvents();
  await w.s().ensureRoutineSeries();
  assert.deepEqual(w.keys(), [SERIES('0800', 'other@x')]);
  const other = { [P.times]: { multi_select: [] }, [P.always]: { select: null } };
  for (const [name, now] of [[P.times], [P.always], [P.repeat], ...Object.entries(other)]) {
    const v = await world();
    await v.s().ensureRoutineSeries();
    await settle();
    v.page((p) => ({ ...p, properties: Object.fromEntries(Object.entries(p.properties).map(([k, x]) => (k !== name ? [k, x] : now ? [k, now] : ['Anders', x]))) }));
    await v.s().loadRoutines();
    await settle();
    await v.s().loadEvents();
    await v.s().ensureRoutineSeries();
    await settle();
    assert.deepEqual(v.keys(), [SERIES('0800')], name);
  }
});

test('the series of a routine deleted in Notion goes, of one that is only out of sight stays', async () => {
  for (const archived of [true, false]) {
    const w = await world();
    await w.s().ensureRoutineSeries();
    await settle();
    await w.s().loadEvents();
    w.set((s) => ({ routines: { ...s.routines, list: [] } }));
    w.archived = archived;
    await w.s().ensureRoutineSeries();
    assert.equal(w.keys().length, archived ? 0 : 1);
  }
});

test("another Projecttijd calendar takes the project's always planned routines along", async () => {
  const w = await world({ projects: [{ id: 'p', name: 'P', color: '#112233', slotCal: 'one@x', slotFree: false, routineSources: [{ acct: '0', db: 'db', log: 'log' }] }] });
  await w.s().ensureRoutineSeries();
  await settle();
  assert.deepEqual(w.keys(), [SERIES('0800', 'one@x')]);
  await w.s().setProjectSlot('p', { slotCal: 'two@x' });
  assert.equal(w.s().settings.projects[0].slotCal, 'two@x');
  assert.deepEqual(w.keys(), [SERIES('0800', 'two@x')]);
});

const today = new Date();
const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h);
const planned = { id: 'e1', calId: 'cal@x', title: 'Pil', start: at(23), end: new Date(+at(23) + 15 * 60000), allDay: false, transparency: 'opaque', routineId: 'aaaabbbb', routineAt: null, recurringEventId: null };
const moments = (w) => calendarMoments(w.s().routines.list, w.s().routineLogs(), today, today);

test('a done moment dragged to another time stays done, and one undo puts both back', async () => {
  const w = await world({ props: { [P.always]: { checkbox: false }, [P.times]: { rich_text: [{ plain_text: '23:00' }] } } });
  w.set({ events: [planned] });
  await w.s().tickMoment(moments(w)[0]);
  const done = moments(w).find((m) => m.state === 'done');
  assert.equal(done.time, '23:00');
  await w.s().dropRoutine({ routine: done.routine, moment: done }, today, '22:00');
  assert.deepEqual(moments(w).filter((m) => m.log?.event || m.log).map((m) => [m.time, m.state]), [['22:00', 'done']]);
  await w.undo();
  assert.deepEqual(moments(w).filter((m) => m.log).map((m) => [m.time, m.state]), [['23:00', 'done']]);
});

test("a planned moment of a routine counted per day goes once it is counted, and the undo brings it back", async () => {
  const w = await world({ props: { [P.always]: { checkbox: false }, [P.repeat]: { select: { name: V.repeat.count } }, [P.count]: { number: 8 }, [P.period]: { select: { name: V.period.day } } } });
  w.set({ events: [planned] });
  const m = moments(w).find((x) => x.state === 'planned');
  await w.s().tickMoment(m);
  assert.equal(w.s().events.length, 0);
  assert.equal(w.s().routines.logs.find((l) => l.day === ymd(today)).count, 1);
  await w.undo();
  assert.equal(w.s().events.length, 1);
  assert.equal(w.s().routines.logs.filter((l) => l.day === ymd(today) && l.count > 0).length, 0);
});

test('+1 on a counted routine is for its planned moment of today, with one undo (audit 2026-12-23, round 9)', async () => {
  const now = new Date();
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const counted = async (period) => {
    const w = await world({ props: { [P.repeat]: { select: { name: V.repeat.count } }, [P.count]: { number: 3 }, [P.period]: { select: { name: V.period[period] } }, [P.always]: { checkbox: false }, [P.times]: { rich_text: [] } } });
    w.set({ events: [{ id: 'e', calId: 'cal@x', title: 'Pil', start, end: new Date(start.getTime() + 1800000), allDay: false, transparency: 'opaque', recurringEventId: null, routineId: 'aaaabbbb', routineAt: null }] });
    w.one = () => w.s().routines.list[0];
    w.logs = () => w.s().routines.logs.map((l) => [l.time, l.state, l.count]);
    return w;
  };
  const week = await counted('week');
  await week.s().tickRoutine(week.one());
  assert.deepEqual(week.logs(), [['00:00', 'done', 1]]);
  assert.equal(week.s().events.length, 1);
  await week.undo();
  assert.deepEqual(week.logs(), []);
  // Another one that day is no part of the planned moment: dragging that would take it along.
  await week.s().tickRoutine(week.one());
  await week.s().tickRoutine(week.one());
  assert.deepEqual(week.logs().sort(), [[null, 'done', 1], ['00:00', 'done', 1]]);
  const day = await counted('day');
  await day.s().tickRoutine(day.one());
  assert.deepEqual(day.logs(), [[null, 'done', 1]]);
  assert.equal(day.s().events.length, 0);
  await day.undo();
  assert.deepEqual(day.logs(), []);
  assert.equal(day.s().events.length, 1);
});

test('a panel that was open while its moment was ticked moves the page along with the event (audit 2026-12-29, round 6)', async () => {
  const w = await world({ props: { [P.always]: { checkbox: false } } });
  const today = new Date();
  const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h);
  w.set({ events: [{ id: 'e1', calId: 'cal@x', title: 'Pil', start: at(8), end: at(9), allDay: false, transparency: 'opaque', routineId: 'aaaabbbb', routineAt: null, recurringEventId: null }] });
  const [opened] = calendarMoments(w.s().routines.list, w.s().routineLogs(), today, today);
  assert.equal(await w.s().tickMoment(opened, 'done'), true);
  // The panel still has the moment it was opened with.
  assert.equal(await w.s().moveRoutineMoment(opened, today, '10:00'), true);
  assert.deepEqual(w.s().routines.logs.map((l) => [l.day, l.time, l.state]), [[ymd(today), '10:00', 'done']]);
  const moments = calendarMoments(w.s().routines.list, w.s().routineLogs(), today, at(12));
  assert.deepEqual(moments.map((m) => [m.time, m.state]), [['10:00', 'done']]);
});

test('a fixed moment planned for a whole day has no time in the calendar (audit 2026-12-29, round 6)', async () => {
  const w = await world({ props: { [P.always]: { checkbox: false } } });
  const today = new Date();
  const day = (n) => new Date(today.getFullYear(), today.getMonth(), today.getDate() + n);
  w.set({ events: [{ id: 'e1', calId: 'cal@x', title: 'Pil', start: day(0), end: day(1), allDay: true, transparency: 'opaque', routineId: 'aaaabbbb', routineAt: null, recurringEventId: null }] });
  const moments = () => calendarMoments(w.s().routines.list, w.s().routineLogs(), today, day(0)).map((m) => [m.time, m.state]);
  assert.deepEqual(moments(), [[null, 'planned']]);
  const [m] = calendarMoments(w.s().routines.list, w.s().routineLogs(), today, day(0));
  await w.s().tickMoment(m, 'done');
  assert.deepEqual(moments(), [[null, 'done']]);
});

test('a moment ticked off before and still open in a panel moves its page to another day too (audit 2026-12-29, round 7)', async () => {
  const today = new Date();
  const at = (h, n = 0) => new Date(today.getFullYear(), today.getMonth(), today.getDate() + n, h);
  const event = { id: 'e1', calId: 'cal@x', title: 'Pil', start: at(8), end: at(9), allDay: false, transparency: 'opaque', routineId: 'aaaabbbb', routineAt: null, recurringEventId: null };
  // A routine counted per week: its planned moment has a page of its own, as one with fixed times.
  const week = { [P.repeat]: { select: { name: V.repeat.count } }, [P.count]: { number: 3 }, [P.period]: { select: { name: V.period.week } }, [P.times]: { rich_text: [] } };
  for (const props of [{}, week]) {
    const w = await world({ props: { [P.always]: { checkbox: false }, ...props } });
    w.set({ events: [event] });
    const [opened] = calendarMoments(w.s().routines.list, w.s().routineLogs(), today, today);
    if (props === week) await w.s().tickRoutine(w.s().routines.list[0]);
    else await w.s().tickMoment(opened, 'done');
    assert.equal(await w.s().moveRoutineMoment(opened, at(0, 1), '10:00'), true);
    assert.deepEqual(w.s().routines.logs.map((l) => [l.day, l.time, l.state]), [[ymd(at(0, 1)), '10:00', 'done']]);
  }
});

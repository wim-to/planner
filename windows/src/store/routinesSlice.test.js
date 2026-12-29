import test from 'node:test';
import assert from 'node:assert/strict';
import { routinesSlice } from './routinesSlice.js';
import { VOCABS } from '../lib/routineNames.js';
import { createGoogle } from '../lib/google.js';
import { createOutbox } from '../lib/outbox.js';
import { ymd } from '../lib/dates.js';

// A routine with "Altijd inplannen" on, as Notion gives it.
const P = VOCABS.nl.props;
const page = {
  id: 'aaaa-bbbb',
  url: '',
  last_edited_time: '2026-12-22T09:00:00.000Z',
  properties: {
    [P.name]: { title: [{ plain_text: 'Pil' }] },
    [P.times]: { rich_text: [{ plain_text: '08:00' }] },
    [P.repeat]: { select: { name: 'Elke dag' } },
    [P.always]: { checkbox: true },
  },
};

/** A store with only the routines slice; [notion] answers the reads, [inserts] collects the series written. */
function store(notion, ctx = {}) {
  let state = {
    settings: { lang: 'nl', routines: { db: 'db', log: 'log', acct: '0', cats: { '': { cal: 'cal@x' } } } },
    accounts: { notion: { connected: true }, google: { connected: true } },
    events: [],
  };
  const inserts = [];
  const set = (x) => {
    state = { ...state, ...(typeof x === 'function' ? x(state) : x) };
  };
  const get = () => state;
  const google = { insert: async (cal, body) => inserts.push(body.id), event: async () => null, patch: async () => {}, remove: async () => {} };
  Object.assign(state, routinesSlice(set, get, { N: () => notion, toast: () => {}, t: (k) => k, errText: String, google: () => google, ...ctx }));
  state.loadEvents = async () => {};
  state.scheduleNotifications = () => {};
  return { get, inserts };
}
const notion = (fail) => ({
  columns: async () => Object.values(P),
  queryAll: async (db) => {
    if (fail) throw new Error('offline');
    return db === 'db' ? [page] : [];
  },
});
const settle = () => new Promise((r) => setTimeout(r, 0));

test('"Altijd inplannen" series are written only after routines came from Notion, never from the offline copy', async () => {
  // Restored from the offline copy: the series is not written (it may have been turned off elsewhere).
  const s = store(notion(true));
  const cached = s.get();
  cached.restoreRoutines({ key: 'db|log', list: [{ id: 'aaaa-bbbb', name: 'Pil', times: ['08:00'], repeat: 'daily', days: [], always: true, paused: false, category: '' }], logs: [] });
  assert.equal(s.get().routines.list.length, 1);
  s.get().ensureRoutineSeries();
  await settle();
  assert.deepEqual(s.inserts, []);
  // The load fails (offline): the list is still the cached one, so still nothing is written.
  await s.get().loadRoutines();
  assert.ok(s.get().routines.error);
  s.get().ensureRoutineSeries();
  await settle();
  assert.deepEqual(s.inserts, []);
});

test('after a successful load the missing series is written once', async () => {
  const s = store(notion(false));
  await s.get().loadRoutines();
  assert.equal(s.get().routines.error, null);
  s.get().ensureRoutineSeries();
  await settle();
  assert.equal(s.inserts.length, 1);
  assert.match(s.inserts[0], /^rt/);
});

test('routines load from every pair of databases, each with its source and project', async () => {
  const pages = { db: [page], db2: [{ ...page, id: 'cccc-dddd', properties: { ...page.properties, [P.name]: { title: [{ plain_text: 'Fiets' }] }, [P.category]: { select: { name: 'Sport' } } } }] };
  const s = store({ columns: async () => Object.values(P), queryAll: async (db) => pages[db] || [] });
  s.get().settings = {
    lang: 'nl',
    routines: { db: 'db', log: 'log', acct: '0', cats: {} },
    projects: [
      { id: 'home', name: 'Home', routineSources: [{ acct: '0', db: 'db', log: 'log' }] },
      { id: 'work', name: 'Work', routineSources: [{ acct: '0', db: 'db2', log: 'log2', cats: ['Sport'] }] },
    ],
  };
  await s.get().loadRoutines();
  const list = s.get().routines.list;
  assert.deepEqual(list.map((r) => [r.name, r.source, r.projectId]), [['Pil', 'db|log', 'home'], ['Fiets', 'db2|log2', 'work']]);
  assert.deepEqual(s.get().routineSourceChoices().map((x) => [x.project.id, x.key]), [['home', 'db|log'], ['work', 'db2|log2']]);
});

test("a routine whose category no source names still loads, in the first source's project (audit 2026-12-17)", async () => {
  const s = store(notion(false));
  s.get().settings = { lang: 'nl', routines: null, projects: [{ id: 'p', name: 'P', routineSources: [{ acct: '0', db: 'db', log: 'log', cats: ['Sport'] }] }] };
  await s.get().loadRoutines();
  assert.equal(s.get().routines.error, null);
  assert.deepEqual(s.get().routines.list.map((r) => r.projectId), s.get().routines.list.map(() => 'p'));
  assert.ok(s.get().routines.list.length > 0);
});

test('a tick made offline stays while it waits, and is gone from the log once it was sent', async () => {
  const waiting = new Set(['local-1']);
  const s = store(notion(false), { waits: (id) => waiting.has(id) });
  await s.get().loadRoutines();
  s.get().routines.logs = [{ id: 'local-1', routine: 'aaaabbbb', day: '2026-12-22', time: null, state: 'done', count: 1 }];
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.logs.map((l) => l.id), ['local-1']);
  waiting.clear();
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.logs, []);
});

test('a change that waits in the offline queue stays through a load (audit 2026-12-23, round 7)', async () => {
  let queue = new Map();
  const LOG = VOCABS.nl.log;
  const answers = { db: [page], log: [{ id: 'l1', properties: { [LOG.routine]: { relation: [{ id: 'aaaa-bbbb' }] }, [LOG.moment]: { date: { start: ymd(new Date()) } }, [LOG.status]: { select: { name: 'Gedaan' } } } }] };
  const s = store({ columns: async (db) => Object.values(db === 'db' ? P : LOG), queryAll: async (db) => answers[db] }, { queued: () => queue });
  await s.get().loadRoutines();
  assert.equal(s.get().routines.logs.length, 1);
  // Changed and removed here, not sent yet: Notion still answers the old ones.
  queue = new Map([['aaaa-bbbb', 'update'], ['l1', 'delete']]);
  const r = s.get().routines;
  s.get().routines = { ...r, list: r.list.map((x) => ({ ...x, name: 'Vitamine' })), logs: [] };
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.list.map((x) => x.name), ['Vitamine']);
  assert.deepEqual(s.get().routines.logs, []);
  // Sent: what Notion has is shown again.
  queue = new Map();
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.list.map((x) => x.name), ['Pil']);
});

test('"Altijd inplannen": a series Google still has is left alone, a deleted one is written again (audit 2026-12-22, round 7)', async () => {
  const run = async (event) => {
    const written = [];
    const google = { event, insert: async () => { written.push('insert'); throw Object.assign(new Error('exists'), { status: 409 }); }, patch: async () => written.push('patch'), remove: async () => {} };
    const s = store(notion(false), { google: () => google });
    await s.get().loadRoutines();
    s.get().ensureRoutineSeries();
    await settle();
    await settle();
    return written;
  };
  assert.deepEqual(await run(async () => ({ status: 'confirmed' })), []);
  // Deleted before the routine was last changed: that change wants it back.
  assert.deepEqual(await run(async () => ({ status: 'cancelled', updated: '2026-12-22T08:00:00.000Z' })), ['insert', 'patch']);
  // Deleted after it: another device took it out, and this one still has the older routine (round 10).
  assert.deepEqual(await run(async () => ({ status: 'cancelled', updated: '2026-12-22T09:00:30.000Z' })), []);
  // Google can't be asked: nothing is written, not now and not from the queue.
  assert.deepEqual(await run(async () => { throw new Error('offline'); }), []);
});

test('saving a routine writes only what the form changed (audit 2026-12-22, round 8)', async () => {
  const updates = [];
  const n = { ...notion(false), update: async (id, props) => updates.push(props) };
  const s = store(n);
  await s.get().loadRoutines();
  const opened = s.get().routines.list[0];
  // Another device moved it to 09:00 while the form was open.
  s.get().routines.list = [{ ...opened, times: ['09:00'] }];
  const saved = await s.get().saveRoutine({ ...opened, name: 'Vitamine' }, opened);
  assert.deepEqual([saved.name, saved.times], ['Vitamine', ['09:00']]);
  assert.deepEqual(updates.map((x) => Object.keys(x)), [[P.name]]);
});

test('a change the calendar does not show leaves the "Altijd inplannen" series alone', async () => {
  const written = [];
  const google = { event: async () => ({ status: 'confirmed' }), history: async () => null, insert: async (cal, body) => written.push(body.summary), patch: async () => {}, remove: async () => {} };
  const s = store({ ...notion(false), update: async () => {} }, { google: () => google });
  await s.get().loadRoutines();
  const r = s.get().routines.list[0];
  await s.get().saveRoutine({ ...r, remind: !r.remind }, r);
  assert.deepEqual(written, []);
  await s.get().saveRoutine({ ...r, name: 'Vitamine' }, r);
  assert.deepEqual(written, ['Vitamine']);
});

/** A store on a calendar with an offline queue, as the apps have it; [times] are the live series. */
async function withCalendar() {
  const cal = new Map();
  const mem = new Map();
  let offline = false;
  let days = [];
  const send = async (service, req) => {
    if (offline) return { status: 0, data: null };
    const id = /events\/([^/?]+)$/.exec(req.path)?.[1];
    const method = req.method || 'GET';
    if (/\/instances$/.test(req.path)) return days ? { status: 200, data: { items: req.path.includes('0800/') ? days : [] } } : { status: 500, data: {} };
    if (method === 'GET') return cal.has(id) ? { status: 200, data: cal.get(id) } : { status: 404, data: {} };
    if (method === 'POST' && cal.has(req.body.id)) return { status: 409, data: {} };
    const key = id || req.body.id;
    cal.set(key, method === 'DELETE' ? { ...cal.get(key), status: 'cancelled' } : { ...cal.get(key), status: 'confirmed', ...req.body });
    return { status: method === 'DELETE' ? 204 : 200, data: method === 'DELETE' ? null : cal.get(key) };
  };
  const outbox = createOutbox({ storage: { get: (k) => mem.get(k), set: (k, v) => mem.set(k, v) }, send });
  const g = createGoogle(outbox.request);
  const two = { ...page, properties: { ...page.properties, [P.times]: { rich_text: [{ plain_text: '08:00, 20:00' }] } } };
  const s = store({ ...notion(false), queryAll: async (db) => (db === 'db' ? [two] : []), update: async () => {}, archive: async () => {} }, { google: () => g });
  const live = () => [...cal.values()].filter((e) => e.status !== 'cancelled');
  await s.get().loadRoutines();
  s.get().ensureRoutineSeries();
  await new Promise((r) => setTimeout(r, 30));
  return { s, outbox, setOffline: (x) => { offline = x; }, setDays: (x) => { days = x; }, times: () => live().map((e) => e.start.dateTime.slice(11, 16)).sort(), cal };
}

test('offline, each time of an "Altijd inplannen" routine is written by itself (audit 2026-12-22, round 9)', async () => {
  for (const [change, want] of [[['08:00', '21:00'], ['08:00', '21:00']], [['08:00', '20:00', '22:00'], ['08:00', '20:00', '22:00']]]) {
    const c = await withCalendar();
    assert.deepEqual(c.times(), ['08:00', '20:00']);
    const r = c.s.get().routines.list[0];
    c.setOffline(true);
    await c.s.get().saveRoutine({ ...r, times: change }, r);
    c.setOffline(false);
    await c.outbox.flush();
    assert.deepEqual(c.times(), want);
  }
});

/** The 08:00 series as it has run since 1 December, with one day done later, one deleted and one planned back from January. */
async function withPast() {
  const c = await withCalendar();
  const id = [...c.cal.keys()].find((k) => k.endsWith('0800'));
  const at = (d, h = 8) => ({ dateTime: `2025-12-${d}T${String(h).padStart(2, '0')}:00:00Z`, timeZone: 'UTC' });
  const old = { ...c.cal.get(id), start: at('01'), end: { ...at('01'), dateTime: '2025-12-01T08:15:00Z' } };
  c.cal.set(id, old);
  const day = (d, x = {}) => ({ ...old, recurrence: undefined, id: `${id}_${d}`, originalStartTime: at(d), start: at(d), end: { ...at(d), dateTime: `2025-12-${d}T08:15:00Z` }, ...x });
  c.setDays([day('01'), day('02', { start: at('02', 11), end: { ...at('02'), dateTime: '2025-12-02T11:15:00Z' } }), { id: 'x', status: 'cancelled', originalStartTime: at('03') }, day('04')]);
  return { ...c, id, r: c.s.get().routines.list[0], past: () => [...c.cal.values()].filter((e) => e.status !== 'cancelled' && e.start.dateTime < '2026').map((e) => [e.start.dateTime, e.recurrence || null]) };
}
const KEPT_PAST = [
  ['2025-12-01T08:00:00Z', ['RRULE:FREQ=DAILY;UNTIL=20251204T080000Z', 'EXDATE:20251202T080000Z,20251203T080000Z']],
  ['2025-12-02T11:00:00Z', null],
];

test('a changed "Altijd inplannen" routine keeps its past in the calendar', async () => {
  for (const change of [{ name: 'Vitamine' }, { times: ['09:00', '20:00'] }, { paused: true }, { always: false }]) {
    const c = await withPast();
    await c.s.get().saveRoutine({ ...c.r, ...change }, c.r);
    assert.deepEqual(c.past(), KEPT_PAST, JSON.stringify(change));
    // The kept part is no series of the routine: only the new one is.
    assert.ok([...c.cal.values()].filter((e) => e.start.dateTime < '2026' && e.id !== c.id).every((e) => e.extendedProperties.private.plannerRoutine === 'aaaabbbb' && !e.extendedProperties.private.plannerRoutineAt));
  }
});

test('the past of a routine that cannot be read leaves its series alone', async () => {
  const c = await withPast();
  const before = structuredClone(c.cal.get(c.id));
  c.setDays(null);
  await c.s.get().saveRoutine({ ...c.r, name: 'Vitamine' }, c.r);
  assert.deepEqual(c.cal.get(c.id), before);
});

test('deleting a routine takes its past out of the calendar too', async () => {
  const c = await withPast();
  await c.s.get().deleteRoutine(c.r);
  assert.deepEqual(c.past(), []);
});

test('deleting a routine takes the moments planned later along, not the past ones (audit 2026-12-23, round 2)', async () => {
  const shared = sharedNotion();
  const removed = [];
  const s = store({ ...shared.notion, archive: async () => {} }, { google: () => ({ remove: async (cal, id) => removed.push(id), event: async () => null }) });
  await s.get().loadRoutines();
  const [r] = s.get().routines.list;
  const ev = (id, days) => {
    const start = new Date(Date.now() + days * 86400000);
    return { calId: 'cal@x', id, routineId: 'aaaabbbb', start, end: new Date(+start + 900000), allDay: false };
  };
  s.get().events = [ev('old', -2), ev('soon', 2), ev('far', 40), { ...ev('series', 3), recurringEventId: 's' }];
  assert.equal(await s.get().deleteRoutine(r), true);
  assert.deepEqual(removed.filter((id) => !id.startsWith('rt')), ['soon', 'far']);
});

test('offline, a routine paused and resumed is back in the calendar', async () => {
  const c = await withCalendar();
  c.setOffline(true);
  await c.s.get().setRoutinePaused(c.s.get().routines.list[0], true);
  await c.s.get().setRoutinePaused(c.s.get().routines.list[0], false);
  c.setOffline(false);
  await c.outbox.flush();
  assert.deepEqual(c.times(), ['08:00', '20:00']);
});

test('one missing time of a routine is written, the time that is there is not', async () => {
  const c = await withCalendar();
  const [id] = [...c.cal.keys()].filter((k) => k.endsWith('2000'));
  c.cal.delete(id);
  const inserts = [];
  const s = store({ ...notion(false), queryAll: async (db) => (db === 'db' ? [{ ...page, properties: { ...page.properties, [P.times]: { rich_text: [{ plain_text: '08:00, 20:00' }] } } }] : []) }, { google: () => ({ event: async () => null, insert: async (cal, body) => inserts.push(body.id) }) });
  await s.get().loadRoutines();
  s.get().events = [{ id: 'x', routineId: 'aaaabbbb', routineAt: '08:00' }];
  s.get().ensureRoutineSeries();
  await settle();
  await settle();
  assert.deepEqual(inserts, [id]);
});

test('a count routine counts on from what another device counted (audit 2026-12-22, round 9)', async () => {
  const updates = [];
  const day = ymd(new Date());
  const L = VOCABS.nl.log;
  const log = (count) => ({ id: 'l1', properties: { [L.routine]: { relation: [{ id: 'aaaa-bbbb' }] }, [L.moment]: { date: { start: day } }, [L.status]: { select: { name: 'Gedaan' } }, [L.count]: { number: count } } });
  const counted = { ...page, properties: { ...page.properties, [P.repeat]: { select: { name: 'Aantal keer' } }, [P.always]: { checkbox: false } } };
  const n = { ...notion(false), queryAll: async (db) => (db === 'db' ? [counted] : [log(1)]), page: async () => log(4), update: async (id, props) => updates.push(props) };
  const s = store(n);
  s.get().pushUndo = () => {};
  await s.get().loadRoutines();
  const r = { ...s.get().routines.list[0], repeat: 'count' };
  await s.get().tickRoutine(r);
  assert.deepEqual(updates.map((x) => x[L.count].number), [5]);
});

test('a count taken back on another device starts a new page, and a planned moment counts for its own day', async () => {
  const day = ymd(new Date());
  const before = ymd(new Date(Date.now() - 86400000));
  const L = VOCABS.nl.log;
  const log = { id: 'l1', properties: { [L.routine]: { relation: [{ id: 'aaaa-bbbb' }] }, [L.moment]: { date: { start: day } }, [L.status]: { select: { name: 'Gedaan' } }, [L.count]: { number: 3 } } };
  const counted = { ...page, properties: { ...page.properties, [P.repeat]: { select: { name: 'Aantal keer' } }, [P.always]: { checkbox: false } } };
  const created = [];
  const s = store({ ...notion(false), queryAll: async (db) => (db === 'db' ? [counted] : [log]), page: async () => ({ ...log, archived: true }), create: async (db, props) => ({ id: `new${created.push(props)}` }) });
  s.get().pushUndo = () => {};
  await s.get().loadRoutines();
  const r = { ...s.get().routines.list[0], repeat: 'count', period: 'day' };
  await s.get().tickRoutine(r);
  await s.get().tickMoment({ routine: r, day: before, time: null, log: null });
  assert.deepEqual(created.map((x) => [x[L.moment].date.start.slice(0, 10), x[L.count].number]), [[day, 1], [before, 1]]);
  assert.equal(s.get().routines.logs.some((l) => l.id === 'l1'), false);
});

/** Notion in memory, shared with another device: a routine with a supply, its log, and a read to hold up. */
function sharedNotion() {
  const L = VOCABS.nl.log;
  const shared = { stock: 5, logs: [], hold: null };
  const routine = () => ({ ...page, properties: { ...page.properties, [P.always]: { checkbox: false }, [P.stock]: { number: shared.stock }, [P.per]: { number: 1 }, [P.pack]: { number: 30 } } });
  shared.notion = {
    columns: async (db) => Object.values(db === 'db' ? P : L),
    queryAll: async (db) => {
      const out = db === 'db' ? [routine()] : structuredClone(shared.logs);
      await shared.hold;
      return out;
    },
    page: async (id) => (id === page.id ? routine() : shared.logs.find((l) => l.id === id)),
    update: async (id, props) => {
      if (props[P.stock]) shared.stock = props[P.stock].number;
    },
    create: async (db, props) => {
      const made = { id: `log${shared.logs.length}`, created_time: new Date().toISOString(), properties: props };
      shared.logs.push(made);
      return made;
    },
    archive: async (id) => (shared.logs = shared.logs.filter((l) => l.id !== id)),
  };
  return shared;
}

test('a supply another device used or filled up is counted on from there (audit 2026-12-22, round 10)', async () => {
  const shared = sharedNotion();
  const s = store(shared.notion);
  const undo = [];
  s.get().pushUndo = (label, fn) => undo.push(fn);
  await s.get().loadRoutines();
  const r = s.get().routines.list[0];
  shared.stock = 35;
  assert.equal(await s.get().tickRoutine(r), true);
  assert.equal(shared.stock, 34);
  assert.equal(s.get().routines.list[0].supply.stock, 34);
  shared.stock = 30;
  await s.get().restockRoutine(r);
  assert.equal(shared.stock, 60);
  shared.stock = 59;
  await undo.at(-1)();
  assert.equal(shared.stock, 29);
});

test('a tick made while the routines load stays shown, and is not made twice', async () => {
  const shared = sharedNotion();
  const s = store(shared.notion);
  s.get().pushUndo = () => {};
  await s.get().loadRoutines();
  let go;
  shared.hold = new Promise((done) => (go = done));
  const loading = s.get().loadRoutines();
  await settle();
  assert.equal(await s.get().tickRoutine(s.get().routines.list[0]), true);
  go();
  await loading;
  assert.equal(s.get().routines.logs.length, 1);
  assert.equal(s.get().routines.list[0].supply.stock, 4);
  assert.equal(await s.get().tickRoutine(s.get().routines.list[0]), false);
  assert.equal(shared.logs.length, 1);
});

/** One Notion and one Google Calendar, for several devices; [delay] in ms per call. */
function world({ supply = false, always = true } = {}) {
  const wait = (ms = 0) => new Promise((r) => setTimeout(r, ms));
  const w = { cal: new Map(), delay: {}, clock: Date.parse('2026-12-22T10:00:30Z'), edited: page.last_edited_time };
  w.props = { ...page.properties, [P.always]: { checkbox: always }, ...(supply ? { [P.stock]: { number: 5 }, [P.per]: { number: 1 } } : {}) };
  const routine = () => ({ ...page, last_edited_time: w.edited, properties: structuredClone(w.props) });
  const read = (v) => Object.fromEntries(Object.entries(v).map(([k, x]) => [k, Array.isArray(x) ? x.map((y) => ({ ...y, plain_text: y.plain_text ?? y.text?.content ?? '' })) : x]));
  const minutes = () => {
    w.clock += 60000;
    return new Date(w.clock).toISOString();
  };
  const theirs = {
    columns: async (db) => Object.values(db === 'db' ? P : VOCABS.nl.log),
    queryAll: async (db) => (db === 'db' ? [routine()] : []),
    page: async () => {
      const now = routine();
      await wait(w.delay.page);
      return now;
    },
    update: async (id, props) => {
      await wait(w.delay.update);
      for (const [k, v] of Object.entries(props)) w.props[k] = read(v);
      w.edited = minutes();
    },
    create: async () => ({ id: 'log1', created_time: w.edited }),
    archive: async () => {},
  };
  const google = {
    event: async (cal, id) => w.cal.get(id) || null,
    history: async () => null,
    insert: async (cal, body) => {
      if (w.cal.has(body.id)) throw Object.assign(new Error('there'), { status: 409 });
      w.cal.set(body.id, body);
    },
    patch: async (cal, id, body) => w.cal.set(id, { ...w.cal.get(id), ...body }),
    remove: async (cal, id) => w.cal.set(id, { ...w.cal.get(id), status: 'cancelled', updated: minutes() }),
  };
  w.live = () => [...w.cal.values()].filter((e) => e.status !== 'cancelled').map((e) => e.start.dateTime.slice(11, 16)).sort();
  w.device = async () => {
    const { get } = store(theirs, { google: () => google });
    get().pushUndo = () => {};
    get().updateSettings = (f) => Object.assign(get().settings, f(get().settings));
    await get().loadRoutines();
    return { get, one: () => get().routines.list[0] };
  };
  return w;
}

test('a change on a device that still has the routine of before leaves its other times alone (audit 2026-12-22, round 11)', async () => {
  for (const [there, here, left] of [
    [{ times: ['09:00'] }, { name: 'Pil 500 mg' }, ['09:00']],
    [{ paused: true }, { name: 'Pil 500 mg' }, []],
    [{ times: ['09:00'] }, { times: ['10:00'] }, ['10:00']],
    [{ paused: true }, null, []],
  ]) {
    const w = world();
    const pc = await w.device();
    pc.get().ensureRoutineSeries();
    await settle();
    const phone = await w.device();
    assert.deepEqual(w.live(), ['08:00']);
    await pc.get().saveRoutine({ ...pc.one(), ...there }, pc.one());
    if (here) await phone.get().saveRoutine({ ...phone.one(), ...here }, phone.one());
    else await phone.get().setRoutineCat('', { minutes: 30 });
    for (const d of [pc, phone]) {
      await d.get().loadRoutines();
      d.get().ensureRoutineSeries();
    }
    await settle();
    assert.deepEqual(w.live(), left);
  }
});

test('a stock typed in the form and a tick at the same moment both count (audit 2026-12-22, round 11)', async () => {
  for (const tickFirst of [true, false]) {
    const w = world({ supply: true, always: false });
    w.delay = { page: 20, update: 20 };
    const d = await w.device();
    const opened = d.one();
    const save = () => d.get().saveRoutine({ ...opened, supply: { ...opened.supply, stock: 30 } }, opened);
    const tick = () => d.get().tickRoutine(d.one());
    const first = tickFirst ? tick() : save();
    await new Promise((r) => setTimeout(r, 5));
    await Promise.all([first, tickFirst ? save() : tick()]);
    assert.ok(w.props[P.stock].number >= 29, `Notion has ${w.props[P.stock].number}`);
    assert.equal(d.one().supply.stock, w.props[P.stock].number);
  }
});

test('the stock is right when the routines go from the screen while it is read (audit 2026-12-22, round 11)', async () => {
  const w = world({ supply: true, always: false });
  w.delay = { page: 20 };
  const d = await w.device();
  const ticked = d.get().tickRoutine(d.one());
  await new Promise((r) => setTimeout(r, 5));
  d.get().routines.list.length = 0;
  await ticked;
  assert.equal(w.props[P.stock].number, 4);
});

test('a moment ticked in the list while its panel was open is not logged twice (audit 2026-12-22, round 17)', async () => {
  const P = VOCABS.nl.props;
  let stock = 5;
  let pages = [];
  const page = () => ({ id: 'aaaa-bbbb', url: '', last_edited_time: '2026-12-22T09:00:00.000Z', properties: { [P.name]: { title: [{ plain_text: 'Pil' }] }, [P.times]: { rich_text: [{ plain_text: '08:00' }] }, [P.repeat]: { select: { name: 'Elke dag' } }, [P.always]: { checkbox: false }, [P.stock]: { number: stock }, [P.per]: { number: 1 }, [P.pack]: { number: 30 } } });
  const notion = {
    columns: async (db) => Object.values(db === 'db' ? P : VOCABS.nl.log),
    queryAll: async (db) => (db === 'db' ? [page()] : structuredClone(pages)),
    page: async (id) => (id === 'aaaa-bbbb' ? page() : pages.find((l) => l.id === id)),
    update: async (id, props) => { if (props[P.stock]) stock = props[P.stock].number; },
    create: async (db, props) => { pages.push({ id: `log${pages.length}`, created_time: new Date().toISOString(), properties: props }); return pages.at(-1); },
    archive: async (id) => { pages = pages.filter((l) => l.id !== id); },
  };
  let state = { settings: { lang: 'nl', routines: { db: 'db', log: 'log', acct: '0', cats: {} } }, accounts: { notion: { connected: true }, google: { connected: false } }, events: [], loadEvents: async () => {}, scheduleNotifications() {}, pushUndo() {} };
  const get = () => state;
  const set = (x) => { state = { ...state, ...(typeof x === 'function' ? x(state) : x) }; };
  set(routinesSlice(set, get, { N: () => notion, toast() {}, t: (k) => k, errText: String, google: () => ({}) }));
  await get().loadRoutines();
  const [r] = get().routines.list;
  const opened = { routine: r, day: ymd(new Date()), time: '08:00', state: 'open', log: null };
  await get().tickRoutine(r);
  assert.equal(await get().setRoutineState(r, opened, 'done'), true);
  assert.deepEqual([pages.length, stock], [1, 4]);
  assert.equal(await get().setRoutineState(r, opened, 'open'), true);
  assert.deepEqual([pages.length, stock], [0, 5]);
});

test('a pair of databases that cannot be read keeps its routines, and the others are read (audit 2026-12-23, round 1)', async () => {
  const sport = { ...page, id: 'cccc-dddd', properties: { ...page.properties, [P.name]: { title: [{ plain_text: 'Fiets' }] } } };
  const pages = { db: [page], db2: [sport] };
  const gone = new Set();
  const s = store({
    columns: async () => Object.values(P),
    queryAll: async (db) => {
      if (gone.has(db)) throw new Error('not shared');
      return pages[db] || [];
    },
  });
  s.get().settings = {
    lang: 'nl',
    routines: { db: 'db', log: 'log', acct: '0', cats: { '': { cal: 'cal@x' } } },
    projects: [
      { id: 'home', name: 'Home', routineSources: [{ acct: '0', db: 'db', log: 'log' }] },
      { id: 'work', name: 'Work', routineSources: [{ acct: '0', db: 'db2', log: 'log2' }] },
    ],
  };
  await s.get().loadRoutines();
  pages.db = [{ ...page, properties: { ...page.properties, [P.name]: { title: [{ plain_text: 'Pil nieuw' }] } } }];
  gone.add('db2');
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.list.map((r) => r.name).sort(), ['Fiets', 'Pil nieuw']);
  assert.match(s.get().routines.error, /not shared/);
  // The series of routines that may be out of date are left alone.
  s.get().ensureRoutineSeries();
  await settle();
  assert.equal(s.inserts.length, 1);
  gone.delete('db2');
  await s.get().loadRoutines();
  assert.equal(s.get().routines.error, null);
});

test('ticking or skipping a moment planned in Google Calendar makes its page, and undo removes it (audit 2026-12-23, round 2)', async () => {
  const day = ymd(new Date());
  const shared = sharedNotion();
  const s = store(shared.notion);
  let undo = null;
  s.get().pushUndo = (label, fn) => (undo = fn);
  await s.get().loadRoutines();
  const [r] = s.get().routines.list;
  s.get().events = [{ calId: 'cal@x', id: 'e1', routineId: 'aaaabbbb', start: new Date(`${day}T08:00:00`), end: new Date(`${day}T08:15:00`), allDay: false }];
  const planned = () => s.get().routineLogs().find((l) => l.event);
  assert.equal(planned().id, 'ev:cal@x|e1');
  const L = VOCABS.nl.log;
  const m = { routine: r, day, time: '08:00', state: 'planned', log: planned() };
  const ways = [() => s.get().tickRoutine(r), () => s.get().tickRoutine(r, { state: 'skipped' }), () => s.get().tickMoment(m), () => s.get().setRoutineState(r, m, 'done'), () => s.get().setRoutineState(r, m, 'skipped')];
  for (const way of ways) {
    assert.equal(await way(), true);
    assert.equal(shared.logs.length, 1);
    assert.equal(shared.logs[0].properties[L.moment].date.start.slice(0, 16), `${day}T08:00`);
    assert.match(planned().state, /done|skipped/);
    await undo();
    assert.equal(shared.logs.length, 0);
    assert.equal(planned().state, 'planned');
  }
});

test('a tick taken back while its page is still being made ends open (audit 2026-12-23, round 3)', async () => {
  const calls = [];
  const slow = {
    ...notion(false),
    create: async () => {
      calls.push('create');
      await new Promise((r) => setTimeout(r, 30));
      return { id: 'real', created_time: '2026-12-23T08:00:00.000Z' };
    },
    archive: async (id) => calls.push(`archive ${id}`),
    update: async (id) => calls.push(`update ${id}`),
  };
  const s = store(slow);
  await s.get().loadRoutines();
  const routine = s.get().routines.list[0];
  const day = ymd(new Date());
  const log = () => s.get().routines.logs.find((l) => l.day === day) || null;
  const moment = () => ({ routine, day, time: '08:00', log: log(), state: log() ? log().state : 'open' });
  const first = s.get().setRoutineState(routine, moment(), 'done', () => {});
  await settle();
  assert.equal(log().state, 'done');
  await s.get().setRoutineState(routine, moment(), 'open', () => {});
  await first;
  assert.equal(log(), null);
  assert.deepEqual(calls, ['create', 'archive real']);
});

test('an entry of the history is deleted and Undo brings the same page back, never one of Health Connect (Wim, 2026-12-27)', async () => {
  const shared = sharedNotion();
  const trash = new Map();
  shared.notion.archive = async (id) => {
    trash.set(id, shared.logs.find((l) => l.id === id));
    shared.logs = shared.logs.filter((l) => l.id !== id);
  };
  shared.notion.restore = async (id) => shared.logs.push(trash.get(id));
  const s = store(shared.notion);
  const said = [];
  s.get().pushUndo = (label, fn) => said.push([label, fn]);
  await s.get().loadRoutines();
  const [r] = s.get().routines.list;
  await s.get().tickRoutine(r);
  assert.equal(shared.stock, 4);
  const [log] = s.get().routines.logs;
  assert.equal(await s.get().deleteRoutineEntry(r, log), true);
  assert.deepEqual([shared.logs.length, s.get().routines.logs.length, shared.stock, said.at(-1)[0]], [0, 0, 5, 'routines.entryDeleted']);
  await said.at(-1)[1]();
  assert.deepEqual(s.get().routines.logs, [log]);
  assert.deepEqual([shared.logs.map((l) => l.id), shared.stock], [[log.id], 4]);
  assert.equal(await s.get().deleteRoutineEntry(r, { ...log, hc: ['x'] }), false);
  assert.equal(shared.logs.length, 1);
});

test('a past occurrence gets another status, missed is no entry at all, each with undo (Wim, 2026-12-29)', async () => {
  const shared = sharedNotion();
  const trash = new Map();
  shared.notion.archive = async (id) => {
    trash.set(id, shared.logs.find((l) => l.id === id));
    shared.logs = shared.logs.filter((l) => l.id !== id);
  };
  shared.notion.restore = async (id) => shared.logs.push(trash.get(id));
  const s = store(shared.notion);
  const said = [];
  s.get().pushUndo = (label, fn) => said.push([label, fn]);
  await s.get().loadRoutines();
  const [r] = s.get().routines.list;
  const day = ymd(new Date(Date.now() - 2 * 86400000));
  const states = () => s.get().routines.logs.map((l) => `${l.day} ${l.state}`);
  assert.equal(await s.get().changeRoutineEntry({ routine: r, day, time: '08:00', state: 'missed', log: null }, 'done'), true);
  assert.deepEqual([states(), said.at(-1)[0]], [[`${day} done`], 'undo.status']);
  const [log] = s.get().routines.logs;
  const m = { routine: r, day, time: '08:00', state: 'done', log };
  assert.equal(await s.get().changeRoutineEntry(m, 'missed'), true);
  assert.deepEqual(states(), []);
  await said.at(-1)[1]();
  assert.deepEqual(states(), [`${day} done`]);
  assert.equal(await s.get().changeRoutineEntry(m, 'skipped'), true);
  assert.deepEqual(states(), [`${day} skipped`]);
  // What Health Connect ticked off stays.
  assert.equal(await s.get().changeRoutineEntry({ ...m, log: { ...log, hc: ['x'] } }, 'missed'), false);
});

test('the message of a tick names the moment when a routine has several a day (Wim, 2026-12-27)', async () => {
  const shared = sharedNotion();
  const s = store(shared.notion, { t: (k, v) => (v?.name ? `${k}: ${v.name}` : k) });
  const said = [];
  s.get().pushUndo = (label) => said.push(label);
  await s.get().loadRoutines();
  const [r] = s.get().routines.list;
  await s.get().tickRoutine(r, { state: 'skipped' });
  assert.equal(said.at(-1), `routines.toastSkipped: ${r.name}`);
  await s.get().tickRoutine({ ...r, times: ['08:00', '20:00'] }, { time: '20:00' });
  assert.equal(said.at(-1), `routines.toastDone: ${r.name} 20:00`);
});

test('a tick stays while Notion\'s list does not have its page yet, and comes once (audit 2026-12-29, round 3)', async () => {
  const LOG = VOCABS.nl.log;
  let listed = [];
  const made = [];
  const n = {
    columns: async (db) => Object.values(db === 'db' ? P : LOG),
    queryAll: async (db) => (db === 'db' ? [page] : listed),
    create: async (_, properties) => {
      made.push({ id: `new-${made.length + 1}`, created_time: new Date().toISOString(), properties });
      return made.at(-1);
    },
  };
  const s = store(n);
  s.get().pushUndo = () => {};
  await s.get().loadRoutines();
  await s.get().tickRoutine(s.get().routines.list[0], { time: '08:00' });
  assert.deepEqual(s.get().routines.logs.map((l) => l.id), ['new-1']);
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.logs.map((l) => l.id), ['new-1'], 'the list lags');
  listed = made;
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.logs.map((l) => l.id), ['new-1'], 'once');
});

test('a tick stays once when only its own databases could not be read (audit 2026-12-29, round 3)', async () => {
  let down = false;
  const second = { ...page, id: 'cccc-dddd', properties: { ...page.properties, [P.category]: { select: { name: 'Sport' } } } };
  const s = store({
    columns: async (db) => Object.values(db.startsWith('db') ? P : VOCABS.nl.log),
    queryAll: async (db) => {
      if (down && db.endsWith('2')) throw new Error('503');
      return { db: [page], db2: [second] }[db] || [];
    },
    create: async (_, properties) => ({ id: 'new-1', created_time: new Date().toISOString(), properties }),
  });
  s.get().pushUndo = () => {};
  s.get().settings = {
    lang: 'nl',
    routines: { db: 'db', log: 'log', acct: '0', cats: {} },
    projects: [
      { id: 'home', name: 'Home', routineSources: [{ acct: '0', db: 'db', log: 'log' }] },
      { id: 'work', name: 'Work', routineSources: [{ acct: '0', db: 'db2', log: 'log2', cats: ['Sport'] }] },
    ],
  };
  await s.get().loadRoutines();
  await s.get().tickRoutine(s.get().routines.list.find((r) => r.projectId === 'work'), { time: '08:00' });
  down = true;
  await s.get().loadRoutines();
  assert.deepEqual(s.get().routines.logs.map((l) => l.id), ['new-1']);
});

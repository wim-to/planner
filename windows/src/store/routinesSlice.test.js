import test from 'node:test';
import assert from 'node:assert/strict';
import { routinesSlice } from './routinesSlice.js';
import { VOCABS } from '../lib/routineNames.js';

// A routine with "Altijd inplannen" on, as Notion gives it.
const P = VOCABS.nl.props;
const page = {
  id: 'aaaa-bbbb',
  url: '',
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
  assert.deepEqual(await run(async () => ({ status: 'cancelled' })), ['insert', 'patch']);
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
  const google = { event: async () => ({ status: 'confirmed' }), insert: async (cal, body) => written.push(body.summary), patch: async () => {}, remove: async () => {} };
  const s = store({ ...notion(false), update: async () => {} }, { google: () => google });
  await s.get().loadRoutines();
  const r = s.get().routines.list[0];
  await s.get().saveRoutine({ ...r, remind: !r.remind }, r);
  assert.deepEqual(written, []);
  await s.get().saveRoutine({ ...r, name: 'Vitamine' }, r);
  assert.deepEqual(written, ['Vitamine']);
});

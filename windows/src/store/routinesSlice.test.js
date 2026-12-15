import test from 'node:test';
import assert from 'node:assert/strict';
import { routinesSlice } from './routinesSlice.js';
import { VOCABS } from '../lib/routineNames.js';
import { logProps } from '../lib/routines.js';
import { ymd } from '../lib/dates.js';

// A routine of category Gezondheid, as Notion gives it before the one-time move (column Categorie).
const P = VOCABS.nl.props;
const page = (id, category) => ({
  id,
  url: '',
  properties: {
    [P.name]: { title: [{ plain_text: `Pil ${id}` }] },
    [P.times]: { rich_text: [{ plain_text: '08:00' }] },
    [P.repeat]: { select: { name: 'Elke dag' } },
    ...(category !== undefined ? { Categorie: { select: category ? { name: category } : null } } : {}),
  },
});

/** A store with only the routines slice; [notion] answers the reads and records the writes, [google] the routine events. */
function store({ pages, logPages = [], events = [], answer = null, settings = {} }) {
  const writes = [];
  const removed = [];
  const asked = [];
  const undos = [];
  let n = 0;
  let state = {
    settings: { v: 1, lang: 'nl', weekStart: 1, projects: [{ id: 'p1', name: 'Werk', color: '#039BE5', sources: [], time: null, toggl: null, slotCal: null, slotFree: false }], routines: { db: 'db', log: 'log', acct: '0', cats: { Gezondheid: { cal: 'ik@x', free: true, color: '#d50000', minutes: 10 } } }, ...settings },
    accounts: { notion: { connected: true }, google: { connected: true } },
    calendars: [{ id: 'ik@x' }],
    events: [],
    planning: { plans: {}, meetings: {} },
  };
  const set = (x) => {
    state = { ...state, ...(typeof x === 'function' ? x(state) : x) };
  };
  const get = () => state;
  const notion = {
    columns: async (db) => (db === 'db' ? ['Naam', 'Tijden', 'Herhalen', 'Categorie'] : ['Naam', 'Routine', 'Moment', 'Status', 'Aantal']),
    queryAll: async (db) => (db === 'db' ? pages : logPages),
    addProps: async (db, props) => writes.push(['props', props]),
    update: async (id, props) => writes.push(['update', id, props]),
    create: async (db, props) => (writes.push(['create', db, props]), { id: `page${++n}` }),
    archive: async (id) => writes.push(['archive', id]),
  };
  const google = {
    routineEvents: async (cal, rid) => events.filter((e) => e.calId === cal && e.routineId === rid),
    remove: async (cal, id) => removed.push(id),
  };
  Object.assign(state, routinesSlice(set, get, { N: () => notion, toast: () => {}, t: (k) => k, errText: String, google: () => google }));
  state.updateSettings = (fn) => set({ settings: fn(structuredClone(state.settings)) });
  state.addProject = (name) => set({ settings: { ...state.settings, projects: [...state.settings.projects, { id: 'new', name, color: '#0B8043', sources: [] }] } });
  state.ask = async (q) => (asked.push(q), answer);
  state.scheduleNotifications = () => {};
  state.pushUndo = (label, fn) => undos.push(fn);
  state.loadEvents = async () => {};
  return { get, writes, removed, asked, undos };
}

const moved = { v: 2, routines: { db: 'db', log: 'log', acct: '0' }, projects: [{ id: 'g', name: 'Gezondheid', routineMinutes: 20 }] };

test('planning a routine makes an Ingepland log page with its end; moving changes it, clearing archives it (step3.md 1)', async () => {
  const s = store({ pages: [page('aaaa-bbbb', 'Gezondheid')], settings: moved });
  await s.get().loadRoutines();
  const r = s.get().routines.list[0];
  assert.equal(r.project, 'Gezondheid');
  await s.get().planRoutine(r, new Date(2026, 11, 15), '08:00');
  const [kind, db, props] = s.writes[0];
  assert.deepEqual([kind, db, props.Status.select.name], ['create', 'log', 'Ingepland']);
  assert.equal(new Date(props.Moment.date.end) - new Date(props.Moment.date.start), 20 * 60000, 'its project\'s length');
  const log = s.get().routineLogs()[0];
  assert.deepEqual([log.state, log.day, log.time, log.minutes], ['planned', '2026-12-15', '08:00', 20]);
  await s.get().moveRoutineMoment({ routine: r, log }, new Date(2026, 11, 16), '09:00');
  assert.equal(s.writes[1][0], 'update');
  assert.equal(s.get().routineLogs()[0].day, '2026-12-16');
  await s.get().unplanRoutine({ routine: r, log: s.get().routineLogs()[0] });
  assert.deepEqual(s.writes[2], ['archive', 'page1']);
  assert.deepEqual(s.get().routineLogs(), []);
  assert.equal('routinePlans' in s.get().planning, false);
});

test('Gedaan uses up today\'s Ingepland page (dated now); Ongedaan maken puts it back with its old date', async () => {
  const today = ymd(new Date());
  const planned = { id: 'pl1', properties: logProps({ id: 'aaaa-bbbb', name: 'Pil' }, { day: today, time: '23:58', state: 'planned', count: 1, minutes: 1 }, '+00:00', VOCABS.nl) };
  const s = store({ pages: [page('aaaa-bbbb', 'Gezondheid')], logPages: [planned], settings: moved });
  await s.get().loadRoutines();
  const r = s.get().routines.list[0];
  assert.equal(await s.get().tickRoutine(r), true);
  const [kind, id, props] = s.writes[0];
  assert.deepEqual([kind, id, props.Status.select.name], ['update', 'pl1', 'Gedaan']);
  assert.equal(s.get().routineLogs().length, 1, 'no new page');
  assert.equal(s.get().routineLogs()[0].state, 'done');
  await s.undos[0]();
  const back = s.get().routineLogs()[0];
  assert.deepEqual([back.state, back.day, back.time], ['planned', today, '23:58']);
  assert.equal(s.writes[1][2].Status.select.name, 'Ingepland');
});

test('the move waits for routines just loaded from Notion, then does every point once', async () => {
  const events = [
    { calId: 'ik@x', id: 'e1', routineId: 'aaaabbbb', start: new Date(2030, 0, 1, 8), end: new Date(2030, 0, 1, 8, 15) },
    { calId: 'ik@x', id: 'old', routineId: 'aaaabbbb', start: new Date(2020, 0, 1, 8), end: new Date(2020, 0, 1, 8, 15) },
  ];
  const s = store({ pages: [page('aaaa-bbbb', 'Gezondheid')], events });
  // From the offline copy only: nothing yet.
  s.get().restoreRoutines({ key: 'db|log', list: [{ id: 'aaaa-bbbb', name: 'Pil', times: ['08:00'], repeat: 'daily', category: 'Gezondheid' }], logs: [] });
  assert.equal(s.get().routines.list[0].project, 'Gezondheid', 'an older copy\'s category is the project');
  await s.get().runRoutineMove();
  assert.equal(s.get().settings.v, 1);
  await s.get().loadRoutines();
  await s.get().runRoutineMove();
  const st = s.get().settings;
  assert.equal(st.v, 2);
  assert.deepEqual(st.projects.map((p) => p.id), ['p1', 'r-gezondheid']);
  assert.equal('cats' in st.routines, false);
  assert.deepEqual(s.writes[0], ['props', { Categorie: { name: 'Project' } }]);
  // The future event became an Ingepland page; both events are gone.
  assert.equal(s.writes.length, 2);
  assert.equal(s.writes[1][0], 'create');
  assert.equal(s.writes[1][2].Status.select.name, 'Ingepland');
  assert.deepEqual(s.removed, ['e1', 'old']);
  // Done: running it again does nothing.
  await s.get().runRoutineMove();
  assert.equal(s.writes.length, 2);
});

test('routines without a category: asked once; cancelled, the move stops and v stays 1', async () => {
  const s = store({ pages: [page('aaaa-bbbb', 'Gezondheid'), page('cccc-dddd', '')], answer: null });
  await s.get().loadRoutines();
  await s.get().runRoutineMove();
  assert.equal(s.asked.length, 1);
  assert.equal(s.get().settings.v, 1);
  // The new projects are there already, so the question offered them.
  assert.ok(s.get().settings.projects.some((p) => p.id === 'r-gezondheid'));
  assert.deepEqual(s.asked[0].pick.options.map((o) => o.value), ['Werk', 'Gezondheid']);
  // Answered (on a later start): its name is written on the routine.
  const t = store({ pages: [page('aaaa-bbbb', 'Gezondheid'), page('cccc-dddd', '')], answer: 'Werk' });
  await t.get().loadRoutines();
  await t.get().runRoutineMove();
  assert.equal(t.get().settings.v, 2);
  assert.ok(t.writes.some((w) => w[0] === 'update' && w[1] === 'cccc-dddd' && w[2].Project.select.name === 'Werk'));
  assert.equal(t.get().routines.list.find((r) => r.id === 'cccc-dddd').project, 'Werk');
});

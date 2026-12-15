// The one-time move (docs/redesign/step3.md section 2). The cases are named after the spec's
// numbered points; Android's RoutineMoveTest.kt has the same ones.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MOVED_VERSION, categoriesToProjects, categoryNames, columnRename, eventsToPages, finishSettings, moveDone, planRoutineMove, routineCalendarsToSearch, routinesWithoutProject, slug, snapCalendarColor, snapProjectColor } from './routineMove.js';
import { PROJECT_COLORS } from './settings.js';

const settings = (extra = {}) => ({
  v: 1,
  projects: [{ id: 'p1', name: 'Werk', color: '#039BE5', sources: [{ type: 'notion', db: 'd' }], time: null, toggl: null, slotCal: 'werk@x', slotFree: false }],
  routines: { acct: '0', db: 'db', log: 'log', cats: { Gezondheid: { cal: 'ik@x', free: true, color: '#ff0000', minutes: 10 }, werk: { cal: 'other@x', free: true, color: '#000000', minutes: 30 }, '': { cal: 'ik@x', free: false, color: null, minutes: 20 } } },
  routineCatOrder: ['Planten', 'Gezondheid'],
  notify: { events: true, routinesMuted: ['Planten'] },
  cal: { 'ik@x': { on: true, color: '#123456' }, 'werk@x': { on: true, color: null } },
  ...extra,
});
const routine = (id, project) => ({ id, name: id, project });

test('the move is done once the settings are version 2; 1 or missing is not done', () => {
  assert.equal(moveDone({ v: 2 }), true);
  assert.equal(moveDone({ v: 1 }), false);
  assert.equal(moveDone({}), false);
  assert.equal(moveDone(null), false);
  assert.equal(MOVED_VERSION, 2);
});

test('1. categories: the keys of routines.cats except "" and every value on a routine, in routineCatOrder then name order', () => {
  const names = categoryNames(settings(), [routine('a', 'Planten'), routine('b', 'Auto'), routine('c', ''), routine('d', 'gezondheid')]);
  assert.deepEqual(names, ['Planten', 'Gezondheid', 'Auto', 'werk']);
});

test('1. a project with the category\'s name (any case) keeps everything and only gets routineMinutes when it has none', () => {
  const out = categoriesToProjects(settings(), []);
  const werk = out.projects.find((p) => p.id === 'p1');
  assert.equal(werk.name, 'Werk');
  assert.equal(werk.slotCal, 'werk@x');
  assert.equal(werk.slotFree, false);
  assert.equal(werk.color, '#039BE5');
  assert.equal(werk.routineMinutes, 30);
  const again = categoriesToProjects({ ...settings(), projects: [{ ...settings().projects[0], routineMinutes: 45 }] }, []);
  assert.equal(again.projects[0].routineMinutes, 45);
});

test('1. any other category becomes a new project at the end, the same on every device', () => {
  const out = categoriesToProjects(settings(), [routine('a', 'Planten')]);
  assert.deepEqual(out.projects.map((p) => p.id), ['p1', 'r-planten', 'r-gezondheid']);
  const g = out.projects.find((p) => p.id === 'r-gezondheid');
  assert.deepEqual(g, { id: 'r-gezondheid', name: 'Gezondheid', color: '#D50000', sources: [], time: null, toggl: null, slotCal: 'ik@x', slotFree: true, routineMinutes: 10 });
  // No colour of its own: the next free colour; muted: notify off.
  const planten = out.projects.find((p) => p.id === 'r-planten');
  assert.equal(PROJECT_COLORS.includes(planten.color), true);
  assert.notEqual(planten.color, '#039BE5');
  assert.equal(planten.notify, false);
  assert.equal(planten.slotCal, null);
  // Two devices make the same ids.
  assert.deepEqual(categoriesToProjects(settings(), [routine('a', 'Planten')]).projects.map((p) => p.id), out.projects.map((p) => p.id));
  assert.equal(slug(' Één & twee! '), 'een-twee');
  assert.equal(slug('***'), 'x');
});

test('1. an id "r-<slug>" taken by a project with another name gets "-2", "-3"…', () => {
  const taken = settings({ projects: [...settings().projects, { id: 'r-planten', name: 'Tuin', sources: [] }, { id: 'r-planten-2', name: 'Bloemen', sources: [] }] });
  const out = categoriesToProjects({ ...taken, routines: { db: 'db', log: 'log' } }, [routine('a', 'Planten'), routine('b', 'Auto')]);
  assert.deepEqual(out.projects.map((p) => [p.id, p.name]).slice(3), [['r-planten-3', 'Planten'], ['r-auto', 'Auto']]);
  // The same name: no new project, so no new id either.
  assert.equal(categoriesToProjects({ ...taken, routines: { db: 'db', log: 'log' } }, [routine('c', 'tuin')]).projects.length, 3);
});

test('1. running it again adds nothing', () => {
  const once = categoriesToProjects(settings(), [routine('a', 'Planten')]);
  assert.deepEqual(categoriesToProjects(once, [routine('a', 'Planten')]).projects, once.projects);
});

test('2. routines without a category ask once; until answered the move stops after point 1', () => {
  const routines = [routine('a', 'Planten'), routine('b', '')];
  const first = planRoutineMove({ settings: settings(), routines, columns: ['Naam', 'Categorie'], projectColumn: 'Project', events: [{ calId: 'ik@x', id: 'e1', routineId: 'a', start: new Date(2030, 0, 1, 8), end: new Date(2030, 0, 1, 8, 15) }] });
  assert.deepEqual(first.ask.map((r) => r.id), ['b']);
  assert.equal(first.settings.v, 1);
  assert.equal(first.settings.projects.length, 3);
  assert.deepEqual([first.writes, first.rename, first.pages, first.deletes], [[], null, [], []]);
  const answered = planRoutineMove({ settings: settings(), routines, columns: ['Naam', 'Categorie'], projectColumn: 'Project', assignTo: 'werk' });
  assert.deepEqual(answered.ask, []);
  assert.deepEqual(answered.writes, [{ id: 'b', project: 'Werk' }]);
  assert.deepEqual(routinesWithoutProject([routine('x', 'Gone'), routine('y', 'werk')], settings().projects).map((r) => r.id), ['x']);
});

test('3. the column Categorie (any language) is renamed to Project in the database\'s language; skipped without it', () => {
  assert.deepEqual(columnRename(['Naam', 'Categorie'], 'Project'), { from: 'Categorie', to: 'Project' });
  assert.deepEqual(columnRename(['Nombre', 'Categoría'], 'Proyecto'), { from: 'Categoría', to: 'Proyecto' });
  assert.equal(columnRename(['Naam', 'Project'], 'Project'), null);
  assert.equal(columnRename(['Naam'], 'Project'), null);
  assert.equal(columnRename(['Naam', 'Categorie', 'Project'], 'Project'), null);
});

test('4. routine events: single moments ending today or later become Ingepland pages, unless one holds the moment; every event is deleted', () => {
  const today = new Date(2026, 11, 15, 12);
  const events = [
    { calId: 'ik@x', id: 'past', routineId: 'aa-bb', start: new Date(2026, 11, 14, 8), end: new Date(2026, 11, 14, 8, 15) },
    { calId: 'ik@x', id: 'morning', routineId: 'aa-bb', start: new Date(2026, 11, 15, 8), end: new Date(2026, 11, 15, 8, 15) },
    { calId: 'ik@x', id: 'later', routineId: 'aa-bb', start: new Date(2026, 11, 16, 9), end: new Date(2026, 11, 16, 9, 30) },
    { calId: 'ik@x', id: 'day', routineId: 'cc', start: new Date(2026, 11, 15), end: new Date(2026, 11, 16), allDay: true },
    { calId: 'ik@x', id: 'rtaabb0800', routineId: 'aabb', series: '08:00', start: new Date(2026, 11, 1, 8), end: new Date(2026, 11, 1, 8, 15) },
    { calId: 'ik@x', id: 'later', routineId: 'aa-bb', start: new Date(2026, 11, 16, 9), end: new Date(2026, 11, 16, 9, 30) },
    { calId: 'ik@x', id: 'held', routineId: 'cc', start: new Date(2026, 11, 17, 10), end: new Date(2026, 11, 17, 10, 15) },
  ];
  // An Ingepland page already holds cc on the 17th at 10:00; a done page holds nothing.
  const logs = [
    { id: 'p1', routine: 'cc', day: '2026-12-17', time: '10:00', state: 'planned' },
    { id: 'p2', routine: 'aabb', day: '2026-12-16', time: '09:00', state: 'done' },
  ];
  const { pages, deletes } = eventsToPages(events, logs, today);
  assert.deepEqual(pages, [
    { routine: 'aabb', day: '2026-12-15', time: '08:00', minutes: 15 },
    { routine: 'aabb', day: '2026-12-16', time: '09:00', minutes: 30 },
    { routine: 'cc', day: '2026-12-15', time: null, minutes: null },
  ]);
  assert.deepEqual(deletes.map((d) => d.id), ['past', 'morning', 'later', 'day', 'rtaabb0800', 'held']);
  assert.deepEqual(routineCalendarsToSearch(settings()), ['ik@x', 'other@x']);
  // Existing Ingepland pages stay: the move never archives them.
  const out = planRoutineMove({ settings: settings(), routines: [routine('cc', 'Werk')], columns: [], projectColumn: 'Project', events, logs, today });
  assert.equal('archive' in out, false);
  assert.equal(out.pages.length, 3);
});

test('5. settings: colours snapped to Google\'s, cats, routineCatOrder and routinesMuted gone, v 2', () => {
  const out = finishSettings(categoriesToProjects(settings({ projects: [{ ...settings().projects[0], color: '#0000ff' }] }), []));
  assert.equal(out.v, 2);
  assert.equal(out.projects[0].color, '#3F51B5');
  assert.equal(out.cal['ik@x'].color, snapCalendarColor('#123456'));
  assert.equal(out.cal['werk@x'].color, null);
  assert.equal('cats' in out.routines, false);
  assert.equal(out.routines.db, 'db');
  assert.equal('routineCatOrder' in out, false);
  assert.deepEqual(out.notify, { events: true });
  assert.equal(snapProjectColor('#d50001'), '#D50000');
  assert.equal(snapProjectColor('nope'), null);
});

test('the whole move: everything at once when nothing needs asking', () => {
  const routines = [routine('a', 'Planten'), routine('b', 'Werk')];
  const out = planRoutineMove({ settings: settings(), routines, columns: ['Naam', 'Categorie'], projectColumn: 'Project', events: [{ calId: 'ik@x', id: 'e1', routineId: 'a', start: new Date(2030, 0, 1, 8), end: new Date(2030, 0, 1, 8, 15) }], today: new Date(2026, 11, 15) });
  assert.equal(out.settings.v, 2);
  assert.deepEqual(out.writes, []);
  assert.deepEqual(out.rename, { from: 'Categorie', to: 'Project' });
  assert.deepEqual(out.pages, [{ routine: 'a', day: '2030-01-01', time: '08:00', minutes: 15 }]);
  assert.deepEqual(out.deletes, [{ calId: 'ik@x', id: 'e1' }]);
});

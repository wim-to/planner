import { test } from 'node:test';
import assert from 'node:assert/strict';
import { NO_PROJECT, addRoutineSource, anyRoutines, materialize, moveRoutineSource, normalizeRoutineSource, normalizeRoutineSources, projectOf, removeRoutineSource, routinePairs, routineSourcesOf, setSourceCats } from './routineSources.js';

const shared = { acct: '1', db: 'D', log: 'L', dbTitle: 'Routines', logTitle: 'Log', cats: { Werk: { cal: 'c', free: false, color: null, minutes: null } } };
const P = (id, extra = {}) => ({ id, name: id, color: '#039BE5', ...extra });

test('normalize: ids as strings, cats only when a list, other keys kept', () => {
  assert.deepEqual(normalizeRoutineSource({ db: 'D', log: 'L', cats: [' a', 'a', 3, ''], x: 1 }), { db: 'D', log: 'L', acct: '0', dbTitle: '', logTitle: '', cats: ['a', ''], x: 1 });
  assert.equal('cats' in normalizeRoutineSource({ db: 'D', cats: 'no' }), false);
  assert.equal(normalizeRoutineSource(null), null);
  assert.deepEqual(normalizeRoutineSources('x'), []);
});

test('legacy: the shared pair split by routineCats, the first project the rest', () => {
  const s = { routines: shared, projects: [P('a', { routineCats: ['Werk'] }), P('b', { routineCats: ['Thuis', ''] })] };
  const all = routineSourcesOf(s);
  assert.deepEqual(all.map((x) => [x.project.id, x.source.cats || null]), [['b', ['Thuis', '']], ['a', null]]);
  assert.equal(projectOf(all, 'D|L', 'Thuis').id, 'b');
  assert.equal(projectOf(all, 'D|L', '').id, 'b');
  assert.equal(projectOf(all, 'D|L', 'Werk').id, 'a');
  assert.equal(projectOf(all, 'X|Y', 'Werk'), null);
  assert.deepEqual(routinePairs(s).map((x) => x.key), ['D|L']);
});

test('legacy without projects: the routines still load, under no project', () => {
  const all = routineSourcesOf({ routines: shared, projects: [] });
  assert.equal(all[0].project, NO_PROJECT);
  assert.equal(anyRoutines({ routines: { db: 'D' }, projects: [] }), false);
});

test('own sources: per project, pairs loaded once, a source with cats takes only those', () => {
  const s = { routines: shared, projects: [P('a', { routineSources: [{ db: 'D', log: 'L', cats: ['Werk'] }] }), P('b', { routineSources: [{ db: 'D', log: 'L' }, { db: 'E', log: 'M', acct: '2' }] }), P('c')] };
  const all = routineSourcesOf(s);
  assert.deepEqual(all.map((x) => x.project.id), ['a', 'b', 'b']);
  assert.deepEqual(routinePairs(s).map((x) => [x.key, x.acct]), [['D|L', '0'], ['E|M', '2']]);
  assert.equal(projectOf(all, 'D|L', 'Werk').id, 'a');
  assert.equal(projectOf(all, 'D|L', 'Thuis').id, 'b');
  // Only sources with categories: a routine in another category still shows, in the first one's project.
  const only = routineSourcesOf({ projects: [P('a', { routineSources: [{ db: 'D', log: 'L', cats: ['Werk'] }] })] });
  assert.equal(projectOf(only, 'D|L', 'Thuis').id, 'a');
});

test('materialize, add, cats, move, remove; the shared pair follows the first source', () => {
  const s = { routines: shared, projects: [P('a'), P('b', { routineCats: ['Thuis'] })] };
  const m = materialize(s);
  assert.deepEqual(m.projects.map((p) => p.routineSources.map((x) => x.cats || null)), [[null], [['Thuis']]]);
  const added = addRoutineSource(s, 'a', { acct: '2', db: 'E', log: 'M', dbTitle: 'R2', logTitle: 'L2' });
  assert.equal(added.projects[0].routineSources.length, 2);
  assert.equal(added.routines.db, 'D');
  const moved = moveRoutineSource(added, 'a', 1, 0);
  assert.equal(moved.projects[0].routineSources[0].db, 'E');
  const cats = setSourceCats(moved, 'a', 0, ['Werk']);
  assert.deepEqual(cats.projects[0].routineSources[0].cats, ['Werk']);
  assert.equal('cats' in setSourceCats(cats, 'a', 0, []).projects[0].routineSources[0], false);
  // D|L goes from both projects: the shared pair moves to E|M and keeps its category settings.
  const gone = removeRoutineSource(removeRoutineSource(moved, 'a', 1), 'b', 0);
  assert.equal(gone.routines.db, 'E');
  assert.deepEqual(gone.routines.cats, shared.cats);
  // The last one goes: the category settings stay, the databases go.
  const none = removeRoutineSource(gone, 'a', 0);
  assert.equal(none.routines.db, null);
  assert.deepEqual(none.routines.cats, shared.cats);
  assert.equal(anyRoutines(none), false);
});

test('a first source of its own becomes the shared pair', () => {
  const s = addRoutineSource({ projects: [P('a')] }, 'a', { db: 'D', log: 'L', dbTitle: 'R', logTitle: 'Lg' });
  assert.deepEqual(s.routines, { acct: '0', db: 'D', log: 'L', dbTitle: 'R', logTitle: 'Lg', cats: {} });
});

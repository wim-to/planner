import test from 'node:test';
import assert from 'node:assert/strict';
import { NO_PROJECT, normalizeSource, projectOf, routinePairs, routineSources } from './routinesources.js';

const shared = { acct: '1', db: 'DB', log: 'LOG', cats: { Sport: { color: '#123456' } } };

test('projects with their own routine databases: every source in project order', () => {
  const settings = {
    routines: shared,
    projects: [
      { id: 'p1', name: 'Werk', routineSources: [{ db: 'A', log: 'AL' }] },
      { id: 'p2', name: 'Thuis', routineSources: [{ acct: '2', db: 'B', log: 'BL', cats: ['Sport', ' '] }, { db: 'A', log: 'AL', cats: ['Huis'] }] },
      { id: 'p3', name: 'Leeg' },
    ],
  };
  const all = routineSources(settings);
  assert.deepEqual(all.map((s) => `${s.project.id}:${s.source.db}`), ['p1:A', 'p2:B', 'p2:A']);
  assert.equal(all[0].source.acct, '0');
  assert.equal(all[0].source.cats, null);
  assert.deepEqual(all[1].source.cats, ['Sport', '']);
  // The same databases are loaded once.
  assert.deepEqual(routinePairs(all).map((p) => `${p.acct}:${p.key}`), ['0:A|AL', '2:B|BL']);
  // A category one source names goes to it; the rest to the source that takes all.
  assert.equal(projectOf(all, 'A|AL', 'Huis').id, 'p2');
  assert.equal(projectOf(all, 'A|AL', 'Sport').id, 'p1');
  assert.equal(projectOf(all, 'B|BL', 'Sport').id, 'p2');
  // A category no source of those databases names: the first of them, as in the apps.
  assert.equal(projectOf(all, 'B|BL', 'Huis').id, 'p2');
  assert.equal(projectOf(all, 'X|XL', 'Huis'), null);
});

test('no project has its own: the shared pair, split by the projects\' categories', () => {
  const settings = { routines: shared, projects: [{ id: 'p1', name: 'Werk' }, { id: 'p2', name: 'Thuis', routineCats: ['Sport'] }] };
  const all = routineSources(settings);
  assert.deepEqual(all.map((s) => [s.project.id, s.source.cats]), [['p2', ['Sport']], ['p1', null]]);
  assert.equal(projectOf(all, 'DB|LOG', 'Sport').id, 'p2');
  assert.equal(projectOf(all, 'DB|LOG', '').id, 'p1');
  assert.deepEqual(routinePairs(all).map((p) => p.key), ['DB|LOG']);
});

test('the first project holding categories takes the rest too: one pair, not twice', () => {
  const all = routineSources({ routines: shared, projects: [{ id: 'p1', name: 'Werk', routineCats: ['Sport'] }] });
  assert.deepEqual(all.map((s) => [s.project.id, s.source.cats]), [['p1', null]]);
});

test('without projects the shared pair still loads, under no project; without databases nothing', () => {
  const all = routineSources({ routines: shared });
  assert.equal(all[0].project, NO_PROJECT);
  assert.deepEqual(routineSources({ routines: { db: 'DB' } }), []);
  assert.deepEqual(routineSources({}), []);
  // A project's source still missing its log is not loaded.
  assert.deepEqual(routinePairs(routineSources({ projects: [{ id: 'p', routineSources: [{ db: 'X' }] }] })), []);
  assert.equal(normalizeSource(null).acct, '0');
});

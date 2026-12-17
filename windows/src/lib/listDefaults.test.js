import { test } from 'node:test';
import assert from 'node:assert/strict';
import { LIST_TABS, applyDefault, decodeFacets, decodeIds, decodeRoutinesFilter, defaultOf, differs, encodeFacets, encodeIds, encodeRoutinesFilter, snapshot, withDefault } from './listDefaults.js';

const fresh = () => ({ ...applyDefault('tasks'), ...applyDefault('routines'), ...applyDefault('time') });

test('a fresh device shows every list at its factory default', () => {
  for (const tab of LIST_TABS) assert.equal(differs(tab, fresh(), {}), false, tab);
});

test('the factory defaults are the texts a fresh phone keeps', () => {
  assert.deepEqual(defaultOf('tasks', {}), { dates: '{"field":"deadline","range":"any","from":"","to":""}', group: 'deadline' });
  // Routines' period is only the summary's; every list shows all time, grouped by time (Wim, 2026-12-16, 2026-12-17).
  assert.deepEqual(defaultOf('routines', {}), {});
  assert.deepEqual(defaultOf('time', {}), { period: 'all', group: 'date' });
});

test('changing the period or grouping differs from the default; saving makes it the default', () => {
  const v = { ...fresh(), timePeriod: { kind: 'lastWeek' }, timeGroup: 'project' };
  assert.equal(differs('time', v, {}), true);
  const saved = withDefault({}, 'time', v);
  assert.deepEqual(saved.listDefaults.time, { period: 'lastWeek', group: 'project' });
  assert.equal(differs('time', v, saved), false);
  // The other lists keep their own default.
  assert.equal(differs('tasks', v, saved), false);
  // Wissen goes back to the saved default, not the factory one.
  assert.deepEqual(applyDefault('time', defaultOf('time', saved)).timePeriod, { kind: 'lastWeek' });
});

test('a snapshot reads back the same choices', () => {
  const v = { ...fresh(), tasksGroup: 'project', tasksHidden: ['p2', 'p1'], tasksScope: 'unplanned', tasksFilter: { status: ['Bezig'] }, routinesGroup: 'category', routinesScope: 'unplanned', routinesFilter: { hidden: ['Huis'], paused: false }, timeInvoiced: false, timePeriod: { kind: 'custom', from: '2026-12-01', to: '2026-12-10' } };
  for (const tab of LIST_TABS) assert.deepEqual(snapshot(tab, { ...fresh(), ...applyDefault(tab, snapshot(tab, v)) }), snapshot(tab, v), tab);
  assert.deepEqual(snapshot('tasks', v), {
    hidden: 'p1\np2',
    filter: '{"status":["Bezig"]}',
    dates: '{"field":"deadline","range":"any","from":"","to":""}',
    group: 'project',
    unplanned: '1',
  });
  assert.deepEqual(snapshot('routines', v), { filter: '0\nHuis', group: 'category', unplanned: '1' });
  assert.deepEqual(snapshot('time', v), { period: 'custom:2026-12-01:2026-12-10', group: 'date', invoiced: '0' });
});

test('a default saved on the phone reads on the PC (ListDefaultsTest, PanelFilterTest, FacetsTest, RoutinesTest)', () => {
  const s = { listDefaults: { tasks: { group: 'project', unplanned: '1' } } };
  const d = applyDefault('tasks', defaultOf('tasks', s));
  assert.equal(d.tasksGroup, 'project');
  assert.equal(d.tasksScope, 'unplanned');
  assert.deepEqual(d.tasksDates.range, 'any');
  assert.deepEqual(decodeIds('a\nb'), ['a', 'b']);
  assert.equal(encodeIds([]), null);
  assert.deepEqual(decodeFacets('{"rel:Klant":["aaaabbbb"],"status":["Bezig"]}'), { status: ['Bezig'] });
  assert.deepEqual(decodeFacets('not json'), {});
  assert.equal(encodeFacets({}), null);
  assert.equal(encodeRoutinesFilter({ hidden: [], paused: true }), null);
  assert.deepEqual(decodeRoutinesFilter('1\nHuis\n'), { hidden: ['Huis', ''], paused: true });
  assert.deepEqual(decodeRoutinesFilter(null), { hidden: [], paused: true });
});

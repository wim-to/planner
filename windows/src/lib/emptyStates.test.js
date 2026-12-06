import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mergeLoadErrors, taskListState, timeBoardState } from './emptyStates.js';

test('Taken: the setup hint only without sources, never while loading or filtered', () => {
  assert.equal(taskListState({ loading: true, hasSources: false, filtersOn: false }), 'setup');
  assert.equal(taskListState({ loading: true, hasSources: true, filtersOn: true }), 'loading');
  assert.equal(taskListState({ loading: false, hasSources: true, filtersOn: true }), 'filtered');
  assert.equal(taskListState({ loading: false, hasSources: true, filtersOn: false }), 'empty');
  // Niet ingepland with nothing left to plan; a filter that is on still says so first.
  assert.equal(taskListState({ loading: false, hasSources: true, filtersOn: false, unplanned: true }), 'allPlanned');
  assert.equal(taskListState({ loading: false, hasSources: true, filtersOn: true, unplanned: true }), 'filtered');
});

test('Tijd: set up, loading, filtered, empty', () => {
  assert.equal(timeBoardState({ tracking: false, loading: true, filtersOn: true }), 'setup');
  assert.equal(timeBoardState({ tracking: true, loading: true, filtersOn: true }), 'loading');
  assert.equal(timeBoardState({ tracking: true, loading: false, filtersOn: true }), 'filtered');
  assert.equal(timeBoardState({ tracking: true, loading: false, filtersOn: false }), 'empty');
});

test('every source failed: one message', () => {
  const errors = [{ text: 'A kon niet geladen worden.' }, { text: 'B kon niet geladen worden.' }, { text: 'C kon niet geladen worden.' }];
  assert.deepEqual(mergeLoadErrors(errors, 3), { all: true, errors: [] });
});

test('some sources failed: each error once', () => {
  const errors = [{ text: 'Taken kon niet geladen worden.' }, { text: 'Taken kon niet geladen worden.' }];
  assert.deepEqual(mergeLoadErrors(errors, 3), { all: false, errors: [{ text: 'Taken kon niet geladen worden.' }] });
});

test('one source, or one that needs a new sign-in, keeps its own line', () => {
  assert.equal(mergeLoadErrors([{ text: 'A' }], 1).all, false);
  const r = mergeLoadErrors([{ text: 'A' }, { text: 'Meld je opnieuw aan', reauth: true }], 2);
  assert.equal(r.all, false);
  assert.equal(r.errors.length, 2);
});

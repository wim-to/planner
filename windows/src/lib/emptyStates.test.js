import { test } from 'node:test';
import assert from 'node:assert/strict';
import { calendarEmpty, loadErrorShown, mergeLoadErrors, setupState, taskListState, timeBoardState, numbersUnknown, searchState } from './emptyStates.js';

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

test('offline is told once: no load error under it, except on an empty list or for an expired sign-in', () => {
  assert.equal(loadErrorShown({ online: true }), true);
  assert.equal(loadErrorShown({ online: false }), false);
  assert.equal(loadErrorShown({ online: false, empty: true }), true);
  assert.equal(loadErrorShown({ online: false, reauth: true }), true);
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

test('a summary says nothing it does not know, and the search is empty only when all was loaded', () => {
  assert.equal(numbersUnknown({ count: 0, loading: true, failed: false }), true);
  assert.equal(numbersUnknown({ count: 0, loading: false, failed: true }), true);
  assert.equal(numbersUnknown({ count: 0, loading: false, failed: false }), false);
  assert.equal(numbersUnknown({ count: 3, loading: true, failed: true }), false);
  assert.equal(searchState({ query: ' ', found: 0, loading: true }), null);
  assert.equal(searchState({ query: 'a', found: 2, loading: true }), null);
  assert.equal(searchState({ query: 'a', found: 0, loading: true, failed: true }), 'loading');
  assert.equal(searchState({ query: 'a', found: 0, loading: false, failed: true }), 'failed');
  assert.equal(searchState({ query: 'a', found: 0, loading: false, failed: false }), 'none');
});

test('the first pull of the settings on a new device: loading, not "nothing is set up"', () => {
  assert.equal(taskListState({ loading: false, hasSources: false, filtersOn: false, settingsPending: true }), 'loading');
  assert.equal(timeBoardState({ tracking: false, loading: false, filtersOn: false, settingsPending: true }), 'loading');
  assert.equal(setupState(true), 'loading');
  // The pull has its answer (or none, offline) and there is still nothing: the way to the settings.
  assert.equal(taskListState({ loading: false, hasSources: false, filtersOn: false, settingsPending: false }), 'setup');
  assert.equal(timeBoardState({ tracking: false, loading: false, filtersOn: false, settingsPending: false }), 'setup');
  assert.equal(setupState(false), 'setup');
  // With sources it changes nothing.
  assert.equal(taskListState({ loading: false, hasSources: true, filtersOn: false, settingsPending: true }), 'empty');
});

test('the calendar has nothing to show when every calendar failed for the days on screen (audit 2026-12-29, round 6)', () => {
  const range = { start: new Date(2027, 5, 1), end: new Date(2027, 6, 1) };
  const calendars = [{ id: 'a' }, { id: 'b' }];
  const june = { start: new Date(2027, 5, 3, 9), end: new Date(2027, 5, 3, 10) };
  const now = { start: new Date(2026, 11, 3, 9), end: new Date(2026, 11, 3, 10) };
  const is = (eventErrors, events, cals = calendars) => calendarEmpty({ calendars: cals, eventErrors, events, range });
  assert.equal(is({ a: 'x', b: 'x' }, [now]), true);
  assert.equal(is({ a: 'x', b: 'x' }, [now, june]), false);
  assert.equal(is({ a: 'x' }, []), false);
  assert.equal(is({}, [], []), true);
  // The first half of the month was loaded before, the rest never: its days are not free.
  const half = (loaded) => calendarEmpty({ calendars, eventErrors: { a: 'x', b: 'x' }, events: [june], range, loaded });
  assert.equal(half({ from: new Date(2027, 4, 1), to: new Date(2027, 5, 15) }), true);
  assert.equal(half({ from: new Date(2027, 4, 1), to: new Date(2027, 6, 1) }), false);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { createTaskEdits, timesWithDone } from './taskEdits.js';
import { googleOnlyTasks } from './gtasktimes.js';

const task = (key, status = 'Todo') => ({ key, id: key, title: key, status: { name: status } });
const MIN = 60 * 1000;

test('a delete made while a load ran keeps the task away', () => {
  const edits = createTaskEdits();
  edits.record('a', null, 100);
  assert.deepEqual(edits.apply([task('a'), task('b')], 50, 30 * MIN).map((x) => x.key), ['b']);
});

test("a load that starts just after a delete can't bring it back, a later one can", () => {
  // Notion's query can still give a page that was just moved to the trash.
  const edits = createTaskEdits();
  edits.record('a', null, 0);
  const loaded = [task('a'), task('b')];
  assert.deepEqual(edits.apply(loaded, 10000, 30000).map((x) => x.key), ['b']);
  // After that it is the service's answer: a page restored from Notion's trash comes back.
  assert.deepEqual(edits.apply(loaded, 3 * MIN, 3 * MIN + 5000).map((x) => x.key), ['a', 'b']);
});

test('a status ticked off here is kept over an older answer; a task the load lacks is not added', () => {
  const edits = createTaskEdits();
  edits.record('a', { status: { name: 'Done' }, done: true }, 100);
  const out = edits.apply([task('a'), task('b')], 50, 200);
  assert.deepEqual(out.map((x) => x.status.name), ['Done', 'Todo']);
  assert.equal(out[0].done, true);
  assert.deepEqual(edits.apply([task('b')], 50, 200).map((x) => x.key), ['b']);
});

test('an undo puts the task back; clear forgets every change', () => {
  const edits = createTaskEdits();
  edits.record('a', null, 100);
  edits.record('a', { done: false }, 200);
  assert.deepEqual(edits.apply([task('a')], 50, 300).map((x) => x.key), ['a']);
  edits.record('b', null, 300);
  edits.clear();
  assert.deepEqual(edits.apply([task('b')], 50, 350).map((x) => x.key), ['b']);
});

test("timesWithDone: a repeating occurrence deleted or ticked off here doesn't come back from Google's times read before", () => {
  const times = {
    a1: { raw: 'r1', title: 'Afval', list: 'L', date: '2026-12-06', recurring: true, series: 'S1' },
    a2: { title: 'Afval', list: 'L', date: '2026-12-13', recurring: true, series: 'S1' },
    x: { title: 'Ander', list: 'L', date: '2026-12-07', recurring: true, series: 'S2' },
  };
  // The Tasks API no longer gives occurrence r1 (deleted): the next one of the series shows.
  assert.deepEqual(googleOnlyTasks([], timesWithDone(times, 'r1'), 'L').map((x) => x.id), ['x', 'a2']);
  assert.equal(timesWithDone(times, 'a2').a2.done, true);
  assert.equal(timesWithDone(times, 'nope'), times);
  // Opened again: the first one shows, not the next.
  assert.deepEqual(googleOnlyTasks([], timesWithDone(timesWithDone(times, 'r1'), 'r1', false), 'L').map((x) => x.id), ['a1', 'x']);
});

test('two changes of a task right after each other are both kept over an older answer', () => {
  const edits = createTaskEdits();
  edits.record('a', { title: 'Nieuw' }, 100);
  edits.record('a', { deadline: '2026-12-24' }, 200);
  const [a] = edits.apply([task('a')], 300, 400);
  assert.equal(a.title, 'Nieuw');
  assert.equal(a.deadline, '2026-12-24');
});

test('a change of one property leaves the others as the load gives them', () => {
  const edits = createTaskEdits();
  edits.record('a', (x) => ({ properties: { ...x.properties, Prio: 'Hoog' } }), 100);
  const [a] = edits.apply([{ ...task('a'), properties: { Prio: 'Laag', Wie: 'Elders' } }], 300, 400);
  assert.deepEqual(a.properties, { Prio: 'Hoog', Wie: 'Elders' });
});

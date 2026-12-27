import { test } from 'node:test';
import assert from 'node:assert/strict';
import { normalizeRoutine } from './routines.js';
import { momentsTick, routineTick, taskTick } from './tickState.js';

const NOW = new Date(2026, 11, 16, 10, 0);

test('a routine with moments fills per moment done or skipped, then shows the check', () => {
  const r = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'] });
  assert.deepEqual(routineTick(r, [], NOW), { progress: 0, done: false, skipped: false, canTick: true, canSkip: true, count: false });
  const one = [{ routine: 'r1', day: '2026-12-16', time: '08:00', state: 'done', count: 1 }];
  assert.equal(routineTick(r, one, NOW).progress, 0.5);
  const both = [...one, { routine: 'r1', day: '2026-12-16', time: '20:00', state: 'skipped', count: 1 }];
  assert.deepEqual(routineTick(r, both, NOW), { progress: 1, done: true, skipped: false, canTick: false, canSkip: false, count: false });
  // Everything skipped is no check but a cross (Wim, 2026-12-27).
  assert.equal(routineTick(r, both.map((l) => ({ ...l, state: 'skipped' })), NOW).skipped, true);
  assert.equal(momentsTick([]).canTick, false);
});

test('a count routine fills per +1 and can always add one more', () => {
  const r = normalizeRoutine({ id: 's1', name: 'Sporten', repeat: 'count', count: 2, period: 'week' });
  const logs = [{ routine: 's1', day: '2026-12-15', time: null, state: 'done', count: 1 }];
  assert.deepEqual(routineTick(r, logs, NOW), { progress: 0.5, done: false, skipped: false, canTick: true, canSkip: false, count: true });
  const full = routineTick(r, [{ ...logs[0], count: 3 }], NOW);
  assert.equal(full.progress, 1);
  assert.equal(full.done, true);
  assert.equal(full.canTick, true);
  assert.equal(routineTick({ ...r, paused: true }, logs, NOW).canTick, false);
});

test('a task is half full while in progress, checked when done', () => {
  assert.deepEqual(taskTick({ done: false }), { progress: 0, done: false });
  assert.deepEqual(taskTick({ done: false, status: { type: 'custom' } }), { progress: 0.5, done: false });
  assert.deepEqual(taskTick({ done: true, status: { type: 'closed' } }), { progress: 0, done: true });
});

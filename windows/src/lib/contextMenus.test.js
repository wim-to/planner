import { test } from 'node:test';
import assert from 'node:assert/strict';
import { eventMenu, momentMenu, routineMenu, taskMenu } from './contextMenus.js';

test('eventMenu: open first, then the timer, Google Calendar and delete where they apply', () => {
  assert.deepEqual(eventMenu({ link: 'https://g', timer: true, writable: true }), ['open', 'timer', 'openGoogle', 'delete']);
  assert.deepEqual(eventMenu({}), ['open']);
  // An invitation of someone else's calendar: no delete.
  assert.deepEqual(eventMenu({ link: 'https://g', writable: false }), ['open', 'openGoogle']);
});

test('taskMenu: only what the task allows', () => {
  assert.deepEqual(
    taskMenu({ canPlan: true, planned: true, canUnplan: true, canTime: true, canTick: true, link: 'https://notion.so/x' }),
    ['open', 'plan', 'unplan', 'timer', 'complete', 'openSource'],
  );
  assert.deepEqual(taskMenu({ canPlan: true, planned: false, canUnplan: true }), ['open', 'plan']);
  assert.deepEqual(taskMenu({}), ['open']);
});

test('routineMenu: tick off and skip only when there is a moment for it', () => {
  assert.deepEqual(routineMenu({ canTick: true, canSkip: true }), ['open', 'done', 'skip', 'plan']);
  assert.deepEqual(routineMenu({}), ['open', 'plan']);
});

test('momentMenu: a planned routine in the calendar has its card\'s actions and can leave the plan (Wim, 2026-12-24)', () => {
  const daily = { repeat: 'daily' };
  const planned = { state: 'planned' };
  assert.deepEqual(momentMenu({ routine: daily, state: 'planned', log: planned }), ['open', 'done', 'skip', 'plan', 'unplan']);
  assert.deepEqual(momentMenu({ routine: daily, state: 'missed', log: planned }), ['open', 'done', 'skip', 'plan', 'unplan']);
  // Ticked off or skipped: it is no longer waiting in the plan.
  assert.deepEqual(momentMenu({ routine: daily, state: 'done', log: { state: 'done' } }), ['open', 'plan']);
  assert.deepEqual(momentMenu({ routine: daily, state: 'skipped', log: { state: 'skipped' } }), ['open', 'done', 'plan']);
  // "Altijd inplannen" without an event: nothing to take out.
  assert.deepEqual(momentMenu({ routine: daily, state: 'open', log: null }), ['open', 'done', 'skip', 'plan']);
  // X times a day: +1, no Overslaan; X times a week can be skipped.
  assert.deepEqual(momentMenu({ routine: { repeat: 'count', period: 'day' }, state: 'planned', log: planned }), ['open', 'done', 'plan', 'unplan']);
  assert.ok(momentMenu({ routine: { repeat: 'count', period: 'week' }, state: 'planned', log: planned }).includes('skip'));
});

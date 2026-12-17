import { test } from 'node:test';
import assert from 'node:assert/strict';
import { eventMenu, routineMenu, taskMenu } from './contextMenus.js';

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

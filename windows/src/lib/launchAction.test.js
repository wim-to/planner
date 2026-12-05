import { test } from 'node:test';
import assert from 'node:assert/strict';
import { launchPanel, waitsForData } from './launchAction.js';

test('the tray and jump list open the same forms as "+"', () => {
  assert.deepEqual(launchPanel('new-event'), { type: 'new', kind: 'event' });
  assert.deepEqual(launchPanel('new-task'), { type: 'new', kind: 'task' });
  assert.deepEqual(launchPanel('start'), { type: 'new', kind: 'timer' });
  assert.equal(launchPanel('tasks'), null);
  assert.equal(launchPanel('stop'), null);
  assert.equal(launchPanel('anything'), null);
});

test('only stop waits for the loaded timer', () => {
  assert.equal(waitsForData('stop'), true);
  assert.equal(waitsForData('new-task'), false);
});

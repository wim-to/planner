import { test } from 'node:test';
import assert from 'node:assert/strict';
import { stopPanelThen } from './timerSwitch.js';

const next = { projectId: 'p1', description: 'Mail beantwoorden' };

test('the stop panel of the timer being switched keeps the next timer', () => {
  assert.deepEqual(stopPanelThen({ type: 'stop', entryId: 'e1', end: null }, 'e1', next), { type: 'stop', entryId: 'e1', end: null, then: next });
});

test('another panel or another timer is left alone', () => {
  assert.equal(stopPanelThen({ type: 'task', key: 'x' }, 'e1', next), null);
  assert.equal(stopPanelThen({ type: 'stop', entryId: 'e2' }, 'e1', next), null);
  assert.equal(stopPanelThen(null, 'e1', next), null);
});

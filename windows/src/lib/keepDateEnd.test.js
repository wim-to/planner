import { test } from 'node:test';
import assert from 'node:assert/strict';
import { keepDateEnd } from './notion.js';

// Android: TaskPropsTest.
test('the end of a date moves along with its start', () => {
  const was = { start: '2026-12-14', end: '2026-12-18' };
  assert.deepEqual(keepDateEnd(was, { start: '2026-12-15' }), { start: '2026-12-15', end: '2026-12-19' });
  assert.equal(keepDateEnd(was, null), null);
  assert.deepEqual(keepDateEnd({ start: '2026-12-14', end: null }, { start: '2026-12-15' }), { start: '2026-12-15' });
  assert.deepEqual(keepDateEnd(was, { start: '2026-12-15', end: null }), { start: '2026-12-15', end: null });
  // Both ends have a time, or neither.
  assert.deepEqual(keepDateEnd(was, { start: '2026-12-15T09:00:00+01:00' }), { start: '2026-12-15T09:00:00+01:00', end: '2026-12-19T09:00:00+01:00' });
  const hours = { start: '2026-12-14T10:00:00.000+01:00', end: '2026-12-14T12:30:00.000+01:00' };
  assert.deepEqual(keepDateEnd(hours, { start: '2026-12-16T09:00:00+01:00' }), { start: '2026-12-16T09:00:00+01:00', end: '2026-12-16T10:30:00.000Z' });
  assert.deepEqual(keepDateEnd(hours, { start: '2026-12-16' }), { start: '2026-12-16' });
});

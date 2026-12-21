import { test } from 'node:test';
import assert from 'node:assert/strict';
import { localJson } from './storage.js';

test('a full storage gives up the offline copy for what waits to be sent', () => {
  const m = new Map();
  const size = () => [...m.values()].join('').length;
  const store = {
    getItem: (k) => m.get(k) ?? null,
    removeItem: (k) => m.delete(k),
    setItem(k, v) {
      if (size() - (m.get(k) || '').length + v.length > 60) throw new Error('QuotaExceededError');
      m.set(k, v);
    },
  };
  const s = localJson(store);
  assert.equal(s.set('planner.cache', 'x'.repeat(50)), true);
  assert.equal(s.set('planner.outbox', { ops: ['a change'] }), true);
  assert.deepEqual(s.get('planner.outbox'), { ops: ['a change'] });
  assert.equal(s.get('planner.cache'), null);
  assert.equal(s.set('planner.cache', 'x'.repeat(80)), false, 'the copy itself never pushes the rest out');
  assert.deepEqual(s.get('planner.outbox'), { ops: ['a change'] });
  assert.equal(s.set('planner.outbox', 'y'.repeat(80)), false);
});

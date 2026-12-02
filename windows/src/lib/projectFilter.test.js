import { test } from 'node:test';
import assert from 'node:assert/strict';
import { filterActive, setShown, withoutHidden } from './projectFilter.js';

test('withoutHidden leaves out the hidden projects and keeps items without a project', () => {
  const items = [{ id: 1, projectId: 'a' }, { id: 2, projectId: 'b' }, { id: 3, projectId: null }];
  assert.deepEqual(withoutHidden(items, ['a']).map((x) => x.id), [2, 3]);
  assert.equal(withoutHidden(items, []), items);
  assert.equal(withoutHidden(items, undefined), items);
});

test('setShown hides and shows a project once', () => {
  assert.deepEqual(setShown([], 'a', false), ['a']);
  assert.deepEqual(setShown(['a'], 'a', false), ['a']);
  assert.deepEqual(setShown(['a', 'b'], 'a', true), ['b']);
  assert.deepEqual(setShown(undefined, 'a', true), []);
});

test('filterActive only counts projects that still exist', () => {
  const projects = [{ id: 'a' }, { id: 'b' }];
  assert.equal(filterActive([], projects), false);
  assert.equal(filterActive(['gone'], projects), false);
  assert.equal(filterActive(['b'], projects), true);
});

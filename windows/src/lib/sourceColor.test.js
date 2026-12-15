import test from 'node:test';
import assert from 'node:assert/strict';
import { sourceColor, taskColorOf, taskSourceColors, withSourceColor } from './sourceColor.js';

// Android: SourceColorsTest.kt.
test('a task takes its source colour, else its project colour', () => {
  const projects = [{ id: 'p1', color: '#111111', sources: [{ type: 'notion', db: 'a', color: '#E67C73' }, { type: 'notion', db: 'b' }] }];
  const tasks = { 'p1#0': { list: [{ key: 'n:1', projectId: 'p1' }] }, 'p1#1': { list: [{ key: 'n:2', projectId: 'p1' }] } };
  const colors = taskSourceColors(projects, tasks);
  assert.equal(taskColorOf({ key: 'n:1' }, projects[0], colors), '#E67C73');
  assert.equal(taskColorOf({ key: 'n:2' }, projects[0], colors), '#111111');
  assert.equal(taskColorOf({ key: 'n:3' }, null, colors), '#6B7280');
});

test('a source colour is set and taken off', () => {
  const src = withSourceColor({ type: 'notion', db: 'a' }, '#E67C73');
  assert.equal(sourceColor(src), '#E67C73');
  assert.equal('color' in withSourceColor(src, null), false);
  assert.equal(sourceColor({ color: 'red' }), null);
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { eventTimer } from './eventTimer.js';

const projects = [
  { id: 'a', name: 'Alpha', time: { db: 'x' } },
  { id: 'b', name: 'Beta', time: null },
  { id: 't', name: 'Toggl', time: null, toggl: { workspaceId: 1 } },
];
const ev = (x = {}) => ({ id: 'e', title: 'Overleg', ...x });
const task = (x) => ({ key: `notion:${x.id}`, src: 'notion', done: false, ...x });

test('an event with a project that tracks time starts a timer with its title', () => {
  assert.deepEqual(eventTimer(ev({ projectId: 'a' }), { projects }), { projectId: 'a', description: 'Overleg', task: null });
  assert.equal(eventTimer(ev({ projectId: 't' }), { projects }).projectId, 't');
});

test('no timer without a project, or for a project without time tracking', () => {
  assert.equal(eventTimer(ev(), { projects }), null);
  assert.equal(eventTimer(ev({ projectId: 'b' }), { projects }), null);
  assert.equal(eventTimer(ev({ projectId: 'gone' }), { projects }), null);
  assert.equal(eventTimer(null, { projects }), null);
});

test('the first open Notion task of the project among the linked tasks is linked', () => {
  const tasks = [task({ id: '1', projectId: 'b', title: 'Other' }), task({ id: '2', projectId: 'a', title: 'Done', done: true }), task({ id: '3', projectId: 'a', title: 'Mine' })];
  const r = eventTimer(ev({ projectId: 'a' }), { projects, tasks });
  assert.equal(r.task.id, '3');
  assert.equal(r.description, 'Overleg');
});

test('an event without its own project takes the project of its first linked task that tracks time', () => {
  const tasks = [task({ id: '1', projectId: 'b', title: 'B' }), task({ id: '2', projectId: 'a', title: 'A' })];
  const r = eventTimer(ev(), { projects, tasks });
  assert.equal(r.projectId, 'a');
  assert.equal(r.task.id, '2');
  assert.equal(eventTimer(ev(), { projects, tasks: [task({ id: '9', projectId: 'a', done: true })] }), null);
});

test('a slot uses its project and its first open task as the description', () => {
  const tasks = [task({ id: '1', projectId: 'a', title: 'First', done: true }), task({ id: '2', projectId: 'a', title: 'Second' })];
  assert.deepEqual(eventTimer(ev({ title: 'Alpha' }), { projects, slotProject: 'alpha ', tasks }), { projectId: 'a', description: 'Second', task: tasks[1] });
  assert.deepEqual(eventTimer(ev({ title: 'Alpha' }), { projects, slotProject: 'Alpha' }), { projectId: 'a', description: '', task: null });
  assert.equal(eventTimer(ev({ title: 'Beta' }), { projects, slotProject: 'Beta' }), null);
});

test('a Toggl project links no task', () => {
  const tasks = [task({ id: '1', projectId: 't', title: 'T' })];
  assert.equal(eventTimer(ev({ projectId: 't' }), { projects, tasks }).task, null);
});

test('out of office and a working location never start a timer; focus time does', () => {
  assert.equal(eventTimer(ev({ projectId: 'a', eventType: 'outOfOffice' }), { projects }), null);
  assert.equal(eventTimer(ev({ projectId: 'a', eventType: 'workingLocation' }), { projects }), null);
  assert.equal(eventTimer(ev({ projectId: 'a', eventType: 'focusTime' }), { projects }).projectId, 'a');
});

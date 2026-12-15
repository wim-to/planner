import test from 'node:test';
import assert from 'node:assert/strict';
import { anyPrivate, privateProjects, eventPrivate, routinePrivate, maskEvent, maskTask, panelPrivate, taskPrivate, entryPrivate } from './privateMode.js';

// Android: PrivateModeTest.kt.
const settings = {
  projects: [
    { id: 'p1', name: 'Huis', private: true, routineCats: ['Medicatie'] },
    { id: 'p2', name: 'Werk' },
  ],
  cal: { 'prive@x': { on: true, private: true }, 'werk@x': { on: true } },
};

test('private comes from the project or the calendar', () => {
  assert.equal(anyPrivate(settings), true);
  assert.equal(anyPrivate({ projects: [], cal: {} }), false);
  assert.deepEqual([...privateProjects(settings)], ['p1']);
  assert.equal(eventPrivate({ calId: 'prive@x', id: 'e1', title: 'Tandarts' }, settings), true);
  assert.equal(eventPrivate({ calId: 'werk@x', id: 'e2', title: 'Klus', projectId: 'p1' }, settings), true);
  assert.equal(eventPrivate({ calId: 'werk@x', id: 'e3', title: 'Overleg', projectId: 'p2' }, settings), false);
  assert.equal(routinePrivate({ id: 'r', category: 'Medicatie' }, settings), true);
  assert.equal(routinePrivate({ id: 'r2', category: 'Sport' }, settings), false);
  const priv = privateProjects(settings);
  assert.equal(taskPrivate({ projectId: 'p1' }, priv), true);
  assert.equal(entryPrivate({ projectId: 'p2' }, priv), false);
});

test('mask keeps the time and hides the details', () => {
  const ev = maskEvent({ calId: 'prive@x', id: 'e1', title: 'Tandarts', description: 'Gaatje', location: 'Gent', start: 1 }, 'Privé');
  assert.equal(ev.title, 'Privé');
  assert.equal(ev.description, '');
  assert.equal(ev.location, '');
  assert.equal(ev.start, 1);
  assert.equal(ev.private, true);
  assert.equal(maskTask({ title: 'Kast' }, 'Privé').title, 'Privé');
});

test('a private item does not open', () => {
  const find = {
    event: (calId, id) => ({ calId, id }),
    task: (key) => ({ key, projectId: key === 'a' ? 'p1' : 'p2' }),
    routine: (id) => ({ id, category: id === 'r1' ? 'Medicatie' : 'Sport' }),
  };
  assert.equal(panelPrivate({ type: 'event', calId: 'prive@x', id: 'e' }, settings, find), true);
  assert.equal(panelPrivate({ type: 'event', calId: 'werk@x', id: 'e' }, settings, find), false);
  assert.equal(panelPrivate({ type: 'task', key: 'a' }, settings, find), true);
  assert.equal(panelPrivate({ type: 'task', key: 'b' }, settings, find), false);
  assert.equal(panelPrivate({ type: 'routine', id: 'r1' }, settings, find), true);
  assert.equal(panelPrivate({ type: 'new' }, settings, find), false);
});

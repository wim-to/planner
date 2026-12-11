import test from 'node:test';
import assert from 'node:assert/strict';
import { askFor, canComplete, clickUpDone, notionChoices, notionDone } from './taskCompletion.js';

const schema = {
  props: [
    {
      name: 'Status',
      type: 'status',
      options: [
        { id: 'a', name: 'Te doen' },
        { id: 'b', name: 'Bezig' },
        { id: 'c', name: 'Klaar' },
        { id: 'd', name: 'Geannuleerd' },
      ],
      groups: [
        { name: 'To-do', optionIds: ['a'] },
        { name: 'In progress', optionIds: ['b'] },
        { name: 'Complete', optionIds: ['c', 'd'] },
      ],
    },
  ],
};

const held = {
  props: [
    {
      name: 'Status',
      type: 'status',
      options: [
        { id: 'a', name: 'Niet gestart', color: 'default' },
        { id: 'b', name: 'In uitvoering', color: 'blue' },
        { id: 'c', name: 'On hold', color: 'gray' },
        { id: 'd', name: 'Gereed', color: 'green' },
      ],
      groups: [
        { name: 'To-do', optionIds: ['a'] },
        { name: 'In progress', optionIds: ['b'] },
        { name: 'Complete', optionIds: ['c', 'd'] },
      ],
    },
  ],
};

test('Notion ticks off with the status chosen for the database, never a guess', () => {
  assert.deepEqual(notionChoices(held), ['On hold', 'Gereed']);
  assert.equal(notionDone(held, 'Gereed'), 'Gereed');
  // Several in the Complete group and none chosen: Planner asks.
  assert.equal(notionDone(held, null), null);
  // A choice the database no longer has counts as none.
  assert.equal(notionDone(held, 'Klaar'), null);
  assert.equal(notionDone(null, 'Gereed'), null);
  assert.equal(notionDone({ props: [] }, null), null);
});

test('a Complete group with one status needs no choice', () => {
  const one = { props: [{ ...schema.props[0], groups: [{ name: 'To-do', optionIds: ['a'] }, { name: 'Complete', optionIds: ['c'] }] }] };
  assert.equal(notionDone(one, null), 'Klaar');
});

test('ticking off asks which status only while none is chosen', () => {
  const task = { src: 'notion' };
  assert.deepEqual(askFor(task, held, { doneStatus: null }), ['On hold', 'Gereed']);
  assert.deepEqual(askFor(task, held, null), ['On hold', 'Gereed']);
  assert.deepEqual(askFor(task, held, { doneStatus: 'Gereed' }), []);
  assert.deepEqual(askFor(task, held, { doneStatus: 'Weg' }), ['On hold', 'Gereed']);
  assert.deepEqual(askFor({ src: 'clickup' }, held, null), []);
  // Asking still lets it be ticked off.
  assert.equal(canComplete(task, held), true);
});

test('ClickUp ticks off with the done status, else the closed one', () => {
  const open = { name: 'to do', type: 'open' };
  assert.equal(clickUpDone([open, { name: 'complete', type: 'done' }, { name: 'closed', type: 'closed' }]).name, 'complete');
  assert.equal(clickUpDone([open, { name: 'closed', type: 'closed' }]).name, 'closed');
  assert.equal(clickUpDone([open]), null);
});

test('only open tasks whose service can hold done get the tick', () => {
  assert.equal(canComplete({ src: 'notion' }, schema), true);
  assert.equal(canComplete({ src: 'notion' }, { props: [] }), false);
  assert.equal(canComplete({ src: 'notion' }, undefined), false);
  assert.equal(canComplete({ src: 'notion', done: true }, schema), false);
  assert.equal(canComplete({ src: 'clickup', listId: 'l1' }), true);
  assert.equal(canComplete({ src: 'clickup', listId: 'l1', done: true }), false);
  assert.equal(canComplete({ src: 'gtasks', listId: 'l1' }), true);
  assert.equal(canComplete({ src: 'gtasks', listId: 'l1', gOnly: true }), false);
  assert.equal(canComplete({ src: 'gtasks' }), false);
});

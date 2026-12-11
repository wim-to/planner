import test from 'node:test';
import assert from 'node:assert/strict';
import { canComplete, clickUpDone, notionDone, pickDone } from './taskCompletion.js';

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

test('Notion ticks off with the first status of the Complete group', () => {
  assert.equal(notionDone(schema), 'Klaar');
  assert.equal(notionDone({ props: [] }), null);
  assert.equal(notionDone(null), null);
});

test('Notion ticks off with the done status even when "On hold" comes first in the Complete group', () => {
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
  assert.equal(notionDone(held), 'Gereed');
});

test('the done status: a done name, else green, else the first that is not on hold or cancelled', () => {
  assert.equal(pickDone([{ name: 'Geannuleerd' }, { name: 'Done' }]), 'Done');
  assert.equal(pickDone([{ name: 'Archived', color: 'gray' }, { name: 'Shipped', color: 'green' }]), 'Shipped');
  assert.equal(pickDone([{ name: 'Cancelled' }, { name: 'Paused' }, { name: 'Shipped' }]), 'Shipped');
  assert.equal(pickDone([{ name: 'On hold' }, { name: 'Wacht' }]), 'On hold');
  assert.equal(pickDone([{ name: 'Erledigt' }]), 'Erledigt');
  assert.equal(pickDone([]), null);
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

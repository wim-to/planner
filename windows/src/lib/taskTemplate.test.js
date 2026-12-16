import { test } from 'node:test';
import assert from 'node:assert/strict';
import { taskDbProps, templateSource } from './taskTemplate.js';

const n = { name: 'Naam', status: 'Status', planning: 'Planning', deadline: 'Deadline' };

test('the template: a title, a status and two dates, in the app language', () => {
  assert.deepEqual(taskDbProps(n), { Naam: { title: {} }, Status: { status: {} }, Planning: { date: {} }, Deadline: { date: {} } });
});

test('its source has the dates chosen; the first account is not written', () => {
  assert.deepEqual(templateSource('db1', 'Taken', n, '0'), { type: 'notion', db: 'db1', title: 'Taken', planning: 'Planning', deadline: 'Deadline', manual: true });
  assert.equal(templateSource('db1', 'Taken', n, '2').acct, '2');
});

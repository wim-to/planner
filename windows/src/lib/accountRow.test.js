import test from 'node:test';
import assert from 'node:assert/strict';
import { accountRowAction } from './accountRow.js';

test('an expired extra Google account offers to sign in again, like the phone', () => {
  assert.equal(accountRowAction('google', { acct: 'b', expired: true }), 'signInAgain');
  assert.equal(accountRowAction('google', { acct: 'b' }), null);
});

test('Notion rows choose pages unless expired; other services only when expired', () => {
  assert.equal(accountRowAction('notion', { acct: 'n' }), 'choosePages');
  assert.equal(accountRowAction('notion', { acct: 'n', expired: true }), 'signInAgain');
  assert.equal(accountRowAction('clickup', { acct: 'c' }), null);
  assert.equal(accountRowAction('clickup', { acct: 'c', expired: true }), 'signInAgain');
});

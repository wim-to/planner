import { test } from 'node:test';
import assert from 'node:assert/strict';
import { sameProperty } from './outboxFields.js';

test('a text with a mention that arrived is recognized without the words Notion shows for it', () => {
  const mention = { type: 'mention', mention: { type: 'user', user: { id: 'u' } } };
  const sent = { rich_text: [{ type: 'text', text: { content: 'Bel ' } }, mention] };
  const got = (first) => ({ type: 'rich_text', rich_text: [{ type: 'text', text: { content: first }, plain_text: first }, { ...mention, plain_text: '@An' }] });
  assert.equal(sameProperty(sent, got('Bel ')), true);
  assert.equal(sameProperty(sent, got('Mail ')), false);
});

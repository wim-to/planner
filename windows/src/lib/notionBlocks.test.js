import test from 'node:test';
import assert from 'node:assert/strict';
import { pageBody } from './notionBlocks.js';

const rt = (t) => [{ plain_text: t }];
const block = (type, text, extra = {}) => ({ type, [type]: { rich_text: rt(text), ...extra } });

test('text blocks become plain lines of their kind', () => {
  const { lines, more } = pageBody([
    block('heading_2', 'Doel'),
    block('paragraph', 'Offerte maken'),
    block('bulleted_list_item', 'Prijzen'),
    block('numbered_list_item', 'Eerst'),
    block('numbered_list_item', 'Dan'),
    block('to_do', 'Bellen', { checked: true }),
  ]);
  assert.deepEqual(lines, [
    { kind: 'heading', text: 'Doel' },
    { kind: 'text', text: 'Offerte maken' },
    { kind: 'item', text: 'Prijzen' },
    { kind: 'number', text: 'Eerst', n: 1 },
    { kind: 'number', text: 'Dan', n: 2 },
    { kind: 'todo', text: 'Bellen', checked: true },
  ]);
  assert.equal(more, false);
});

test('empty paragraphs are skipped; an image or a next page means there is more', () => {
  assert.deepEqual(pageBody([block('paragraph', ''), { type: 'image', image: {} }]), { lines: [], more: true });
  assert.equal(pageBody([block('paragraph', 'a')], true).more, true);
});

test('stops after the maximum and says there is more', () => {
  const blocks = Array.from({ length: 5 }, (_, i) => block('paragraph', `r${i}`));
  const { lines, more } = pageBody(blocks, false, 3);
  assert.equal(lines.length, 3);
  assert.equal(more, true);
  assert.equal(pageBody(blocks.slice(0, 3), false, 3).more, false);
});

test('dividers only between lines', () => {
  const { lines } = pageBody([{ type: 'divider', divider: {} }, block('paragraph', 'a'), { type: 'divider', divider: {} }]);
  assert.deepEqual(lines, [{ kind: 'text', text: 'a' }]);
});

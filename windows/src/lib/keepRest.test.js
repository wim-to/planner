import test from 'node:test';
import assert from 'node:assert/strict';
import { changedText, keepRest, restoredProps } from './keepRest.js';
import { sentProps } from './notionText.js';

const plain = (s) => ({ type: 'text', text: { content: s, link: null }, annotations: { bold: false }, plain_text: s, href: null });
const link = (s, url) => ({ type: 'text', text: { content: s, link: { url } }, annotations: { bold: false }, plain_text: s, href: url });
const was = [plain('Call Jan.\nSee '), link('contract', 'https://x.example'), { ...plain('URGENT'), annotations: { bold: true } }];
const text = (runs) => runs.map((r) => r.plain_text).join('');

test('a changed text keeps its links, looks and line breaks', () => {
  const out = changedText(was, 'Call Jan.\nSee contractURGENT!');
  assert.equal(text(out), 'Call Jan.\nSee contractURGENT!');
  assert.equal(out[1].text.link.url, 'https://x.example');
  assert.equal(out[2].annotations.bold, true);
  assert.equal(text(changedText(was, 'Call An.\nSee contractURGENT')), 'Call An.\nSee contractURGENT');
  assert.equal(changedText(was, 'Call An.\nSee contractURGENT').find((r) => r.text.link)?.text.content, 'contract');
  assert.deepEqual(changedText(was, ''), []);
});

test('any change gives exactly the new text', () => {
  const words = ['a', 'b', 'ab', '\n', 'contract', '😀', '😁', ''];
  let seed = 1;
  const rnd = (n) => (seed = (seed * 48271) % 2147483647) % n;
  for (let i = 0; i < 3000; i += 1) {
    const next = Array.from({ length: rnd(6) }, () => words[rnd(words.length)]).join('');
    const old = Array.from({ length: rnd(4) }, () => (rnd(2) ? plain(words[rnd(6)]) : link(words[rnd(6)], 'https://x.example')));
    assert.equal(text(changedText(old, next)), next);
    assert.ok(changedText(old, next).every((r) => r.plain_text.isWellFormed()));
  }
});

test('mentions stay mentions, and one Notion does not take back becomes text', () => {
  const user = { type: 'mention', mention: { type: 'user', user: { object: 'user', id: 'u1', name: 'An' } }, plain_text: '@An' };
  const preview = { type: 'mention', mention: { type: 'link_preview', link_preview: { url: 'https://y.example' } }, plain_text: 'https://y.example', href: 'https://y.example' };
  const out = changedText([plain('Ask '), user, plain(' '), preview], 'Ask @An https://y.example now');
  assert.deepEqual(out[1].mention, { type: 'user', user: { id: 'u1' } });
  assert.deepEqual(out[3].text, { content: 'https://y.example', link: { url: 'https://y.example' } });
});

test('the people, pages and files a form does not show stay', () => {
  const page = { P: { people: [{ id: 'a' }, { id: 'b' }] }, R: { relation: [{ id: 'r-1' }, { id: 'r-2' }] }, F: { files: [{ name: 'x', type: 'external', external: { url: 'https://x' } }, { name: 'y', type: 'file', file: { url: 'https://n', expiry_time: 't' } }] } };
  assert.deepEqual(keepRest({ P: { people: [{ id: 'c' }] } }, page).P.people, [{ id: 'c' }, { id: 'b' }]);
  assert.deepEqual(keepRest({ P: { people: [{ id: 'b' }] } }, page).P.people, [{ id: 'b' }]);
  assert.deepEqual(keepRest({ R: { relation: [] } }, page).R.relation, [{ id: 'r-2' }]);
  assert.equal(keepRest({ F: { files: [{ name: 'z', type: 'external', external: { url: 'https://z' } }] } }, page).F.files[1].name, 'y');
  // An undo has all of it.
  assert.deepEqual(keepRest(restoredProps(['P'], page), { P: { people: [{ id: 'c' }, { id: 'b' }] } }).P.people, [{ id: 'a' }, { id: 'b' }]);
});

test('a date keeps its end, and a page without the property is written as given', () => {
  assert.deepEqual(keepRest({ D: { date: { start: '2026-12-02' } } }, { D: { date: { start: '2026-12-01', end: '2026-12-05' } } }).D.date, { start: '2026-12-02', end: '2026-12-06' });
  assert.deepEqual(keepRest({ D: { date: { start: '2026-12-02' } } }, {}), { D: { date: { start: '2026-12-02' } } });
  assert.deepEqual(keepRest({ N: { number: 3 } }, { N: { number: 1 } }), { N: { number: 3 } });
});

test('a long text goes to Notion in pieces it takes', () => {
  const s = `${'x'.repeat(1999)}😀${'y'.repeat(2500)}`;
  const { T } = sentProps({ T: { rich_text: [{ type: 'text', text: { content: s }, plain_text: s, href: null }] } });
  assert.ok(T.rich_text.every((r) => r.text.content.length <= 2000 && !('plain_text' in r) && !('href' in r)));
  assert.equal(T.rich_text.map((r) => r.text.content).join(''), s);
  assert.ok(T.rich_text.every((r) => !/[\uD800-\uDBFF]$/.test(r.text.content)));
});

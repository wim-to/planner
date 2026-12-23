import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readableText, storedText } from './readableText.js';

test("Google's markup in a description reads as text (Android: ReadableTextTest)", () => {
  assert.equal(readableText('<p>Hallo <b>team</b></p><p>Tot straks &amp; groeten</p>'), 'Hallo team\n\nTot straks & groeten');
  assert.equal(readableText('Agenda:<br><ul><li>Een</li><li>Twee</li></ul>Klaar'), 'Agenda:\n\n• Een\n• Twee\nKlaar');
  assert.equal(readableText('Zie <a href="https://x.com/a?b=1&amp;c=2" target="_blank">het <b>plan</b></a>.'), 'Zie het plan (https://x.com/a?b=1&c=2).');
  assert.equal(readableText('<a href="https://x.com/a?b=1&amp;c=2">https://x.com/a?b=1&amp;c=2</a>'), 'https://x.com/a?b=1&c=2');
  assert.equal(readableText('<a href="https://www.x.com/">www.x.com</a>'), 'https://www.x.com/');
});

test('text without markup stays as it is', () => {
  for (const s of ['', 'Gewoon\n\n\n  tekst ', 'a < b en c > d', '<3 en Menu > Instellingen', 'https://x.com/?a=1&b=2']) assert.equal(readableText(s), s);
  assert.equal(readableText(undefined), '');
  assert.equal(readableText('Q &amp; A'), 'Q & A');
});

test('a link over two lines or in single quotes keeps its address', () => {
  assert.equal(readableText('<a href="https://t.co/1">Join\nmeeting</a>'), 'Join meeting (https://t.co/1)');
  assert.equal(readableText("<a\nclass='x' href='https://t.co/1'>Join</a><br>x"), 'Join (https://t.co/1)\nx');
});

test('a changed description that had markup is written as markup and reads back the same', () => {
  const before = 'Join: &lt;https://t.co/1&gt;<br>John &lt;john@x.com&gt;';
  const text = `${readableText(before)}\nR&D, &lt; en <b>`;
  assert.equal(storedText(text, before), 'Join: &lt;https://t.co/1&gt;<br>John &lt;john@x.com&gt;<br>R&amp;D, &amp;lt; en &lt;b&gt;');
  assert.equal(readableText(storedText(text, before)), text);
  assert.equal(storedText('', before), '');
  // Text without markup is written as it is typed.
  assert.equal(storedText('a & b < c\nd', 'a & b'), 'a & b < c\nd');
  assert.equal(storedText('nieuw', undefined), 'nieuw');
});

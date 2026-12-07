import { test } from 'node:test';
import assert from 'node:assert/strict';
import { hasLinks, splitLinks } from './links.js';

test('web addresses in a text are split out, the rest stays as it is', () => {
  assert.deepEqual(splitLinks('Agenda: https://docs.example.com/a?b=1#c\nZaal 2'), [
    { text: 'Agenda: ' },
    { text: 'https://docs.example.com/a?b=1#c', url: 'https://docs.example.com/a?b=1#c' },
    { text: '\nZaal 2' },
  ]);
  assert.deepEqual(splitLinks('https://a.be'), [{ text: 'https://a.be', url: 'https://a.be' }]);
});

test('a www. address opens over https', () => {
  assert.deepEqual(splitLinks('zie www.wim.to.'), [
    { text: 'zie ' },
    { text: 'www.wim.to', url: 'https://www.wim.to' },
    { text: '.' },
  ]);
});

test('punctuation after an address is not part of it; a bracket the address opened is', () => {
  assert.deepEqual(splitLinks('(https://a.be/x), en'), [
    { text: '(' },
    { text: 'https://a.be/x', url: 'https://a.be/x' },
    { text: '), en' },
  ]);
  assert.equal(splitLinks('https://en.wikipedia.org/wiki/A_(b)')[0].url, 'https://en.wikipedia.org/wiki/A_(b)');
  assert.equal(splitLinks('<a href="https://a.be/x">x</a>')[1].url, 'https://a.be/x');
});

test('other kinds of links and bare schemes are plain text', () => {
  for (const s of ['http://a.be', 'mailto:a@b.be', 'javascript:alert(1)', 'https://.', 'www.', '', null]) {
    assert.equal(hasLinks(s), false, String(s));
  }
  assert.deepEqual(splitLinks('http://a.be'), [{ text: 'http://a.be' }]);
  assert.equal(hasLinks('Meet: HTTPS://meet.google.com/abc'), true);
});

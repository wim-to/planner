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

test('a text being typed stays a field, also once it holds an address', async () => {
  const { showsAsLinks } = await import('./links.js');
  assert.equal(showsAsLinks('', {}), false);
  assert.equal(showsAsLinks('www.g', {}), true, 'not being typed in: shown with its link');
  assert.equal(showsAsLinks('www.g', { typing: true }), false, 'the address appears while typing: the field stays');
  assert.equal(showsAsLinks('www.google.com is de link', { typing: true }), false);
  assert.equal(showsAsLinks('geen link', { readOnly: true }), true);
  assert.equal(showsAsLinks('www.google.com', { readOnly: true, typing: true }), true);
});

test('thousands of brackets after an address take no time (audit 2026-12-23, round 3)', () => {
  const started = performance.now();
  const parts = splitLinks(`https://a.be/x${')'.repeat(100000)}`);
  assert.ok(performance.now() - started < 1000);
  assert.equal(parts[0].url, 'https://a.be/x');
  assert.equal(parts[1].text.length, 100000);
});

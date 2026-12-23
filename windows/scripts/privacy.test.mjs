import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { PAGE, SOURCE, privacyPage } from './privacy.mjs';

const read = (path) => readFileSync(path, 'utf8').replace(/\r\n/g, '\n');

test("the website's privacy page has the text of PRIVACY.md (node scripts/privacy.mjs makes it)", () => {
  assert.equal(read(PAGE), privacyPage(read(SOURCE)));
});

test('lists nest, wrapped lines join and code stays as it is', () => {
  const html = privacyPage('# A\n\nOne\ntwo **b** `x_y*`.\n\n- a\n  more\n  - b\n- c\n\nSee https://a.be/x.\n');
  assert.match(html, /<p>One two <strong>b<\/strong> <code>x_y\*<\/code>\.<\/p>/);
  assert.match(html, /<ul>\n<li>a more\n<ul>\n<li>b<\/li>\n<\/ul>\n<\/li>\n<li>c<\/li>\n<\/ul>/);
  assert.match(html, /See <a href="https:\/\/a\.be\/x">https:\/\/a\.be\/x<\/a>\./);
});

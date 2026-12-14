import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { generate, parseCatalog } from './gen-icons.mjs';

test('gen-icons: the generated icon files are up to date (run npm run icons)', () => {
  for (const [file, text] of Object.entries(generate())) assert.equal(readFileSync(file, 'utf8'), text, file);
});

test('gen-icons: a broken catalog line is refused', () => {
  assert.throws(() => parseCatalog('a\thealth\tX\tY'), /columns/);
  const line = (k, g) => [k, g, 'M', 'F', 'a', 'b', 'c', 'd', 'e', 'f'].join('\t');
  assert.throws(() => parseCatalog(`${line('a', 'health')}\n${line('a', 'home')}`), /double/);
  assert.throws(() => parseCatalog(line('a', 'other')), /group/);
  assert.equal(parseCatalog(`# note\n${line('a', 'home')}`)[0].terms.nl[0], 'b');
});

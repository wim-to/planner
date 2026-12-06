// A required field is marked one way everywhere (Wim, 2026-12-06; Material 3): an asterisk after
// its name, from the shared <Field required> / <RequiredMark> / <TitleInput required> in ui.jsx.
// No form writes its own "*", "verplicht" placeholder or required label.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const dir = fileURLToPath(new URL('.', import.meta.url));
const sources = readdirSync(dir)
  .filter((f) => f.endsWith('.jsx') && f !== 'ui.jsx' && f !== 'Select.jsx')
  .map((f) => [f, readFileSync(dir + f, 'utf8')]);

/** Hand-built marks: a "*" string, the req class or the screen-reader word outside RequiredMark. */
export function handMarks(src) {
  const found = [];
  for (const re of [/["'`]\s*\*\s*["'`]/g, /className=["']req["']/g, /extra\.requiredMark/g, /RequiredField/g]) {
    for (const m of src.matchAll(re)) found.push(m[0]);
  }
  return found;
}

/** Inputs with `required` whose <Field> does not say `required` (the mark would be missing). */
export function unmarked(src) {
  const out = [];
  for (const m of src.matchAll(/<(input|select|Select|textarea)\b[^>]*?\srequired(\s|=|\/|>)/g)) {
    const field = src.lastIndexOf('<Field', m.index);
    const close = src.lastIndexOf('</Field>', m.index);
    if (field < 0 || close > field) {
      out.push(m[0].slice(0, 40));
      continue;
    }
    const tag = src.slice(field, src.indexOf('>', field));
    if (!/\srequired(\s|=|$)/.test(tag)) out.push(m[0].slice(0, 40));
  }
  return out;
}

test('no form marks a required field by hand', () => {
  for (const [f, src] of sources) assert.deepEqual(handMarks(src), [], `${f}: use <Field required>, <RequiredMark> or <TitleInput required>`);
});

test('every required input has a marked field', () => {
  for (const [f, src] of sources) assert.deepEqual(unmarked(src), [], `${f}: give its <Field> the required prop`);
});

test('the rules see a hand-built mark and an unmarked input', () => {
  assert.equal(handMarks('<span>{name} {"*"}</span>').length, 1);
  assert.equal(unmarked('<Field label="a"><input className="input" required /></Field>').length, 1);
  assert.equal(unmarked('<Field label="a" required><input className="input" required /></Field>').length, 0);
  assert.equal(unmarked('<Field label="a" required={x}><select required={x}></select></Field>').length, 0);
  assert.equal(unmarked('<Field label="a"><Select options={o} required /></Field>').length, 1);
  assert.equal(unmarked('<Field label="a" required><Select options={o} required /></Field>').length, 0);
});

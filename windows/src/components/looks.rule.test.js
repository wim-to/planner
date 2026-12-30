// What the visual review of 2026-12-30 made the same everywhere on the PC and the website
// (docs/design.md, "Cards, rows and names").
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const dir = fileURLToPath(new URL('.', import.meta.url));
const read = (f) => readFileSync(dir + f, 'utf8');
const css = read('../index.css');
const rule = (selector) => {
  const at = css.indexOf(`\n${selector} {`);
  assert.notEqual(at, -1, `no rule for ${selector}`);
  return css.slice(at, css.indexOf('}', at));
};

test('a bin in a row or on a card is neutral; red is for the panel and the question', () => {
  // The one that is left in each file is the open item's own, at the bottom of its panel.
  for (const f of ['Time.jsx', 'Routines.jsx']) assert.equal(read(f).split('icon-btn danger').length - 1, 1, f);
});

test('a switch inside a card has no border of its own', () => {
  assert.match(rule('.form-card-body .setting-row,\n.source-card .setting-row'), /border: 0;/);
});

test('a field has its name in the text weight', () => {
  assert.doesNotMatch(css, /\.field > span,/);
});

test('the 4-week grid of a routine has the letter of the day above each column, on the phone too', () => {
  assert.match(read('Routines.jsx'), /cells\.slice\(0, 7\)\.map/);
  const kt = read('../../../android/app/src/main/kotlin/to/wim/planner/ui/routines/RoutineDialog.kt');
  assert.match(kt, /cells\.take\(7\)\.forEach/);
  assert.match(kt, /Format\.dayLetter/);
});

test('the list under the calendar starts folded on a narrow window, as on the phone', () => {
  const store = read('../store/useStore.js');
  assert.match(store, /dockOpen: d\.dockOpen === true/);
  assert.doesNotMatch(store, /dockOpen: true/);
});

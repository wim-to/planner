// A field that belongs to the field above it sits inside the shared <Nested> (components/ui.jsx),
// indented as on Android (Wim, 2026-12-06): a status field's running and done values, an extra
// field's default value, the assignee of "Alleen mijn taken" and Toggl's client or project.
// "Titel verplicht" is the time database's first setting.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const settings = readFileSync(fileURLToPath(new URL('./Settings.jsx', import.meta.url)), 'utf8');
const DEPENDENT = ["t('settings.timeRunning')", "t('settings.timeDone')", "t('settings.assigneeProp')", 't(`toggl.scope.${scope}`)', "t('extra.default')", "t('extra.defaultOn')"];

/** Where each <Nested>…</Nested> block of a source starts and ends. */
export function nestedBlocks(src) {
  const out = [];
  let at = 0;
  for (;;) {
    const start = src.indexOf('<Nested>', at);
    if (start < 0) return out;
    const end = src.indexOf('</Nested>', start);
    out.push([start, end < 0 ? src.length : end]);
    at = start + 1;
  }
}

const inside = (blocks, i) => blocks.some(([a, b]) => i > a && i < b);

test('dependent fields are nested', () => {
  const blocks = nestedBlocks(settings);
  const loose = DEPENDENT.filter((key) => {
    let i = settings.indexOf(key);
    if (i < 0) return true;
    for (; i >= 0; i = settings.indexOf(key, i + 1)) if (!inside(blocks, i)) return true;
    return false;
  });
  assert.deepEqual(loose, [], 'wrap these in <Nested>');
});

test('the rule sees a field outside <Nested>', () => {
  const src = "<Nested><Field label={t('a')} /></Nested><Field label={t('b')} />";
  const blocks = nestedBlocks(src);
  assert.equal(inside(blocks, src.indexOf("t('a')")), true);
  assert.equal(inside(blocks, src.indexOf("t('b')")), false);
});

test('title required comes first', () => {
  assert.ok(settings.indexOf("t('settings.descriptionRequired')") < settings.indexOf('<TimeFieldsEditor cfg='));
});

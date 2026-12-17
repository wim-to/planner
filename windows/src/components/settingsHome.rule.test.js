// Instellingen starts with Agenda's and Projecten as two big tiles side by side, the other pages
// below them as cards (Wim, 2026-12-17), as on the phone (SettingsHome in SettingsScreen.kt).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const settings = readFileSync(fileURLToPath(new URL('./Settings.jsx', import.meta.url)), 'utf8');
/** The source of `function name(…) { … }`, up to the next top-level function. */
function body(src, name) {
  const start = src.indexOf(`function ${name}(`);
  if (start < 0) return '';
  const next = src.indexOf('\nfunction ', start + 1);
  return src.slice(start, next < 0 ? src.length : next);
}
const phone = readFileSync(fileURLToPath(new URL('../../../android/app/src/main/kotlin/to/wim/planner/ui/settings/SettingsScreen.kt', import.meta.url)), 'utf8');

test('the tiles on top are Agenda\u2019s and Projecten, in that order', () => {
  const tiles = [...settings.matchAll(/\{ id: '(\w+)', tile: true/g)].map((m) => m[1]);
  assert.deepEqual(tiles, ['calendars', 'projects']);
});

test('the projects are on the Projecten page, not on the start page', () => {
  assert.equal(settings.includes('<ProjectsHub'), false);
  assert.match(body(settings, 'ProjectsList'), /MoveArrows/);
  assert.match(body(settings, 'ProjectsList'), /set-project-add/);
});

test('the phone has the same two tiles', () => {
  const home = phone.slice(phone.indexOf('private fun SettingsHome('), phone.indexOf('private fun AccountsExtras('));
  const tiles = [...home.matchAll(/HomeTile\(\s*title = stringResource\(R\.string\.(\w+)\)/g)].map((m) => m[1]);
  assert.deepEqual(tiles, ['settings_calendars', 'settings_projects']);
  assert.equal(home.includes('MoveArrows'), false, 'the projects belong on the Projecten page');
});

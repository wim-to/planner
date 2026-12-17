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

test('Back-up is its own page right after Weergave, on the PC, the website and the phone (Wim, 2026-12-17)', () => {
  const ids = [...settings.matchAll(/\{ id: '(\w+)'/g)].map((m) => m[1]).filter((id) => id !== 'windows' && id !== 'routines');
  assert.equal(ids[ids.indexOf('display') + 1], 'backup');
  const home = phone.slice(phone.indexOf('private fun SettingsHome('), phone.indexOf('private fun AccountsExtras('));
  const rows = [...home.matchAll(/onOpen\(SettingsPage\.(\w+)\)/g)].map((m) => m[1]);
  assert.equal(rows[rows.indexOf('DISPLAY') + 1], 'BACKUP');
  const extras = phone.slice(phone.indexOf('private fun AccountsExtras('), phone.indexOf('private fun BackupPage('));
  assert.ok(extras.length > 0);
  assert.equal(extras.includes('action_export'), false, 'the backup is no longer under Accounts');
});

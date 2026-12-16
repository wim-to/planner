// A project's task sources and its time tracking (a Notion database or Toggl Track) sit in the same
// card, <SourceCard> in Settings.jsx (Wim, 2026-12-06: "De taken staan in een kader maar de
// tijdsregistraties niet"), under their own heading, as on Android. The time slot settings too
// (Wim, 2026-12-08: "Hoort hier geen wit kader").
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const settings = readFileSync(fileURLToPath(new URL('./Settings.jsx', import.meta.url)), 'utf8');

/** The source of `function name(…) { … }`, up to the next top-level function. */
export function body(src, name) {
  const start = src.indexOf(`function ${name}(`);
  if (start < 0) return '';
  const next = src.indexOf('\nfunction ', start + 1);
  return src.slice(start, next < 0 ? src.length : next);
}

test('time slots, task sources and time tracking use SourceCard', () => {
  const loose = ['SlotFields', 'SourceRow', 'TimeTracking', 'TogglTime'].filter((name) => !body(settings, name).includes('<SourceCard'));
  assert.deepEqual(loose, [], 'put these in <SourceCard>');
});

test('only SourceCard draws the card', () => {
  const outside = settings.replace(body(settings, 'SourceCard'), '');
  assert.equal(outside.includes('className="card-s" style={{ padding: 10'), false, 'use <SourceCard>');
});

test('time tracking has its own heading, as task sources do (each part its own page, titled by its name)', () => {
  assert.match(settings, /PART_TITLES = \{ slots: 'settings\.slots', sources: 'settings\.sources', routines: 'main\.routines', time: 'settings\.timeTracking', notes: 'notes\.title' \}/);
  assert.match(body(settings, 'PartPage'), /<TimeTracking /);
  assert.match(body(settings, 'PartPage'), /<MeetingNotes /);
  assert.match(body(settings, 'PartPage'), /<ProjectSources /);
});

test('the rule sees a function without the card', () => {
  const src = 'function A() { return <SourceCard />; }\nfunction B() { return <div />; }\n';
  assert.equal(body(src, 'A').includes('<SourceCard'), true);
  assert.equal(body(src, 'B').includes('<SourceCard'), false);
});

test('a project\'s routine databases and categories use SourceCard and the Add menu, as its task sources (Wim, 2026-12-16)', () => {
  const routines = readFileSync(fileURLToPath(new URL('./RoutineSettings.jsx', import.meta.url)), 'utf8');
  for (const name of ['ProjectRoutines', 'ProjectRoutineCats']) assert.ok(body(routines, name).includes('<SourceCard'), `${name} puts its cards in <SourceCard>`);
  assert.match(body(routines, 'ProjectRoutines'), /<BlockMenu/);
  assert.equal(routines.includes('className="card-s'), false, 'use <SourceCard>');
});

test('a task source has its own Kleur with the project colour as default, as a routine category (Wim, 2026-12-16)', () => {
  const row = body(settings, 'SourceRow');
  assert.match(row, /<ColorPicker[\s\S]*fallback=\{\{ color: project\.color, label: t\('color\.project'\) \}\}/);
  assert.match(row, /withSourceColor\(/);
  // First on the card, above the service's own fields.
  assert.ok(row.indexOf('<ColorPicker') < row.indexOf('<NotionFields'));
  const routines = readFileSync(fileURLToPath(new URL('./RoutineSettings.jsx', import.meta.url)), 'utf8');
  assert.equal(body(routines, 'ProjectRoutines').includes('<MultiSelect'), false, 'a routine database has no category filter (Wim, 2026-12-16)');
});

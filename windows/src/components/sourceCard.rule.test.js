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

test('one project page: Agenda, Taken, Tijd, Vergaderverslagen, Meldingen, each under its heading (redesign 2026-12-15)', () => {
  const page = body(settings, 'ProjectEditor');
  const at = ['<SlotFields ', '<ProjectSources ', '<TimeTracking ', '<WeekGoalField ', '<MeetingNotes ', "t('settings.projectNotify')", "t('settings.deleteProject')"].map((x) => page.lastIndexOf(x));
  assert.ok(at.every((i) => i > 0), 'every section is on the project page');
  assert.deepEqual([...at].sort((a, b) => a - b), at, 'in this order');
  for (const id of ['pp-calendar', 'pp-sources', 'pp-time', 'pp-notes', 'pp-notify']) assert.match(page, new RegExp(`<h3 id="${id}">`));
  // The detours are gone: no page per part, no list of projects per part.
  assert.equal(body(settings, 'PartPage'), '');
  assert.equal(body(settings, 'ProjectList'), '');
});

test('the rule sees a function without the card', () => {
  const src = 'function A() { return <SourceCard />; }\nfunction B() { return <div />; }\n';
  assert.equal(body(src, 'A').includes('<SourceCard'), true);
  assert.equal(body(src, 'B').includes('<SourceCard'), false);
});

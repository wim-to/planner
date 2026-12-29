// An event or time slot shown as free (Beschikbaar) looks like any other in the calendar; only its
// details say it (Wim, 2026-12-29).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const read = (f) => readFileSync(fileURLToPath(new URL(f, import.meta.url)), 'utf8');

test('the calendar does not mark what is shown as free', () => {
  assert.doesNotMatch(read('./Calendar.jsx'), /showsFree|transparency === ["']transparent["']/);
  assert.doesNotMatch(read('../index.css'), /\.(block|chip-ev|sched-item)\.free\b/);
});

test('its details say it', () => {
  assert.match(read('./Panels.jsx'), /\["transparent", t\("event\.free"\)\]/);
});

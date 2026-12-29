// A planned routine whose moment passed undone is no overdue item (Wim, 2026-12-20: "Planned routines
// should not be treated as overdue tasks and get highlighted in the calendar"): it is
// never drawn in the overdue colour, on PC/web and on the phone. Only done and skipped are lighter (Wim, 2026-12-29).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const read = (f) => readFileSync(fileURLToPath(new URL(f, import.meta.url)), 'utf8');

test('PC/web: a routine block or chip has no missed class and is lighter through calendarSettled', () => {
  const src = read('./RoutineCalendar.jsx');
  assert.doesNotMatch(src, /'missed'/);
  assert.match(src, /calendarSettled\(m\.state\) \? 'settled'/);
  assert.match(src, /calendarSettled\(m\.state\) \? ' settled'/);
  assert.doesNotMatch(read('../index.css'), /\.routine-(block|chip)\.missed/);
});

test('phone: the calendar draws no routine in the error colour', () => {
  const src = read('../../../android/app/src/main/kotlin/to/wim/planner/ui/calendar/RoutineCalendar.kt');
  assert.doesNotMatch(src, /colorScheme\.error/);
  assert.match(src, /Routines\.calendarSettled\(m\.state\)/);
});

// A planned routine in the Dag and Week grid behaves as any planned item (Wim, 2026-12-16: "Fitness"
// 10:00–11:30 was drawn as a thin bar at 10:00, without a handle to change its length): it is as
// long as dayBlocks makes it, has a bottom edge to drag, and a dragged one keeps its length.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { body } from './sourceCard.rule.test.js';

const read = (f) => readFileSync(fileURLToPath(new URL(f, import.meta.url)), 'utf8');
const block = body(read('./RoutineCalendar.jsx'), 'RoutineBlock');
const calendar = read('./Calendar.jsx');

test('a routine block is as long as its block, not always one row', () => {
  assert.match(block, /block\.end/);
  assert.doesNotMatch(block, /height: rowH,/);
});

test('a routine block with a length has a bottom edge to resize it', () => {
  assert.match(block, /resize-edge/);
  assert.match(block, /moveRoutineMoment\(/);
});

test('a dragged routine lands with its own length, not a fixed half hour', () => {
  const at = calendar.indexOf('if (p.type === "routine") {');
  const routine = calendar.slice(at, calendar.indexOf('if (p.type === "event")', at));
  assert.match(routine, /p\.duration/);
});

test('a planned routine has a right-click menu in every calendar view, by mouse and keyboard (Wim, 2026-12-24)', () => {
  const src = read('./RoutineCalendar.jsx');
  for (const name of ['RoutineBlock', 'RoutineChip']) {
    const item = body(src, name);
    assert.match(item, /useMomentMenu\(m\)/, name);
    assert.match(item, /\{ctx\.menu\}/, name);
    assert.match(item, /onContextMenu=\{ctx\.props\.onContextMenu\}/, name);
    assert.match(item, /onKeyDown=\{ctx\.props\.onKeyDown\}/, name);
  }
});

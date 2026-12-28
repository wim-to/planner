// The one tick circle of tasks and routines (Wim, 2026-12-16; Android ui/components/TickCircle.kt and
// Routines.tickState): how full the ring is (0..1), whether it shows the check, and what a click does.
import { countProgress, momentStates } from './routines.js';

/**
 * A routine's tick circle today: a count routine fills per +1 (a click adds one, also past the
 * target), a routine with moments per moment done or skipped (a click ticks the next one off, Skip
 * beside it skips it). {progress, done, skipped (all of today: a cross), canTick, canSkip, count}.
 */
export function routineTick(r, logs, now = new Date(), weekStart = 1) {
  const count = r.repeat === 'count';
  if (r.paused) return { progress: 0, done: false, skipped: false, canTick: false, canSkip: false, count };
  if (count) {
    const p = countProgress(r, now, logs, weekStart);
    return { progress: Math.min(1, p.done / Math.max(1, p.target)), done: p.done >= p.target, skipped: false, canTick: true, canSkip: false, count };
  }
  return momentsTick(momentStates(r, now, logs, now));
}

/** The tick circle of a routine's moments today ([states] of momentStates). */
export function momentsTick(states) {
  if (!states.length) return { progress: 0, done: false, skipped: false, canTick: false, canSkip: false, count: false };
  const closed = states.filter((s) => s.state === 'done' || s.state === 'skipped').length;
  const left = closed < states.length;
  return { progress: closed / states.length, done: !left, skipped: states.every((s) => s.state === 'skipped'), canTick: left, canSkip: left, count: false };
}

/**
 * A task's ring: half full while in progress (a ClickUp status of type custom, or a status group
 * in_progress where the task carries one), full with a check when done.
 */
export function taskTick(task) {
  const group = task.statusGroup || (task.status && task.status.type) || '';
  return { progress: !task.done && (group === 'in_progress' || group === 'custom') ? 0.5 : 0, done: !!task.done };
}

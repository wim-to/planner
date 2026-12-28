// The one calendar view (Wim, 2026-12-28): the same calendar in stages, from the full month to the week
// with hours, moved between with the grip on its edge instead of view buttons. Android: CalendarStage.kt.
//
// The stages keep the names of the views they grew out of, so the "Default view" of the synced settings
// and the view kept on a device stay readable for every version: `month` (the full month with titles),
// `schedule` (a small month over the list of days) and `week` (the hours, the chosen day wide).

/** From this window width the small month and the list stand beside the week, so they are one stage. */
export const WIDE = 1200;
/** The width of the small month and the list beside the week (px). */
export const SIDE = 280;
/** How far the grip must be pulled before it lets go in another stage (px). */
export const PULL = 30;

/** The stages a window has, from the most days to the fewest. */
export const stagesFor = (width) => (width >= WIDE ? ['month', 'week'] : ['month', 'schedule', 'week']);

/** The stage for a kept or chosen `view`: Dag and 3 dagen of older versions are the week, and so is the list where it stands beside it. */
export function stageOf(view, width) {
  if (view === 'month') return 'month';
  return view === 'schedule' && width < WIDE ? 'schedule' : 'week';
}

/** The stage on screen: the one chosen on this device, else the default view of the settings. */
export const currentStage = (deviceView, settingView, width) => stageOf(deviceView || settingView, width);

/** Where a click on the grip (or Enter) goes: one stage on, and from the last back to the month. */
export function nextStage(stage, width) {
  const all = stagesFor(width);
  return all[(all.indexOf(stage) + 1) % all.length];
}

/** Where an arrow key on the grip goes: `dir` -1 towards the month, 1 towards the week; it stops at the ends. */
export function stepStage(stage, dir, width) {
  const all = stagesFor(width);
  return all[Math.min(all.length - 1, Math.max(0, all.indexOf(stage) + dir))];
}

/**
 * The stage a pulled grip lets go in: `stops` says where its edge is in every stage ({month: 600, week: 280}),
 * `at` where it is now. Pulled a little it stays (`pull` px, or half the way in a window so low that a stage is
 * nearer than that); further it takes the nearest stage in that direction.
 */
export function releaseStage(stops, from, at, pull = PULL) {
  const moved = at - stops[from];
  const ahead = Object.keys(stops).filter((s) => (stops[s] - stops[from]) * moved > 0);
  if (Math.abs(moved) <= Math.min(pull, ...ahead.map((s) => Math.abs(stops[s] - stops[from]) / 2))) return from;
  return ahead.reduce((best, s) => (best === null || Math.abs(stops[s] - at) < Math.abs(stops[best] - at) ? s : best), null) || from;
}

/**
 * How much wider the chosen day of the week is than the others: twice, and four times on a phone-width
 * calendar, where seven equal days leave no room for a title.
 */
export const chosenWeight = (width) => (width < 600 ? 4 : 2);

/** The week's columns as parts of the width: [{left, width}] from 0 to 1, with day `chosen` wide. */
export function dayParts(count, chosen, weight) {
  const weights = Array.from({ length: count }, (_, i) => (i === chosen ? weight : 1));
  const total = weights.reduce((a, b) => a + b, 0);
  let left = 0;
  return weights.map((w) => {
    const part = { left: left / total, width: w / total };
    left += w;
    return part;
  });
}

/**
 * Minutes planned on a day: its timed `blocks` (planning.js dayBlocks), overlapping ones counted once.
 * A task or routine without an end counts the half hour it is drawn as; what is shown as free
 * (`isFree(block)`) doesn't count.
 */
export function plannedMinutes(blocks, isFree = () => false) {
  let sum = 0;
  let until = -Infinity;
  for (const b of [...blocks].filter((x) => !isFree(x)).sort((x, y) => x.start - y.start)) {
    const end = b.shownEnd ?? b.end;
    if (end <= until) continue;
    sum += end - Math.max(b.start, until);
    until = end;
  }
  return sum;
}

/** Hours from which a day gets the next darker tint. */
const TINTS = [3, 5.5, 8, 10];

/** The tint of a day in the month: 0 with nothing planned, else 1 (light) to 5 (dark) by its planned hours. */
export const tintLevel = (minutes) => (minutes > 0 ? 1 + TINTS.filter((h) => minutes >= h * 60).length : 0);

/** The top week of the small month (`rows` weeks high) that shows `day`: its month's first week, or later when the day would be under the edge. */
export const smallMonthTop = (firstWeek, dayWeek, rows) => Math.max(firstWeek, dayWeek - rows + 1);

/**
 * Where a block stands in its day column, as CSS {left, width}. Overlapping blocks lie side by side; in a
 * narrow day that leaves nothing to read, so there each one lies over the one before it, `shift` px in.
 * `room`: what stays free at the right (px), for the logged time.
 */
export function blockPlace({ col, cols }, { narrow = false, shift = 14, room = 10 } = {}) {
  if (!narrow || cols < 2) {
    const width = 100 / cols;
    return { left: `calc(${col * width}% + 2px)`, width: `calc(${width}% - ${room}px)` };
  }
  // With many of them the steps get smaller, so the last one keeps half the day.
  const step = `min(${shift}px, ${50 / (cols - 1)}%)`;
  return { left: `calc(${col} * ${step} + 2px)`, width: `calc(100% - ${cols - 1} * ${step} - ${room}px)` };
}

/** The longest stretch loaded at once for the small month, the list and the week together (days). */
export const FAR_DAYS = 366;

/**
 * What is on screen from the first to the last day, for loading: the small month `month` over (or beside)
 * the other `parts` ({start, end}, days). A month scrolled more than a year from them is left out, or
 * everything in between would load; it loads once a day in it is chosen.
 */
export function spanOf(month, parts) {
  const over = (all) => ({ start: new Date(Math.min(...all.map((x) => x.start))), end: new Date(Math.max(...all.map((x) => x.end))) });
  const all = over([month, ...parts]);
  return all.end - all.start <= FAR_DAYS * 86400000 ? all : over(parts);
}

/** Whether the list (`len` days from `from`) goes on with day `date`: it holds it already and hasn't grown long; else it starts on it. */
export const keepsList = (from, len, date) => date >= from && date < new Date(from.getFullYear(), from.getMonth(), from.getDate() + len) && len <= 84;

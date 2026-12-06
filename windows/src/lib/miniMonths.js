import { viewRange, ymd } from './dates.js';

/** Width of one month in the date picker (7 × 40px; 7 × 44px on a touch screen) and the gap between two. */
export const MONTH_WIDTH = 280;
export const MONTH_GAP = 32;
/** The most months the picker shows side by side, on a very wide window. */
export const MAX_MONTHS = 6;

/**
 * How many months fit side by side in the date picker: as many as the width allows (Wim,
 * 2026-12-06: "minstens drie maanden", fewer on a narrow window), at least one, at most six.
 */
export function monthsThatFit(width, monthWidth = MONTH_WIDTH, gap = MONTH_GAP, max = MAX_MONTHS) {
  if (!(width > 0) || !(monthWidth > 0)) return 1;
  // The last month needs no gap after it.
  return Math.max(1, Math.min(max, Math.floor((width + gap) / (monthWidth + gap))));
}

/** The first day of each month shown, starting with `first`'s month. */
export function shownMonths(first, count) {
  return Array.from({ length: count }, (_, i) => new Date(first.getFullYear(), first.getMonth() + i, 1));
}

/**
 * The days the calendar shows now, as `ymd` keys, for the band in the date picker: the week in
 * Week, three days in 3 dagen. Day and Planning mark only the chosen day, so no band.
 */
export function shownRange(view, anchor, weekStart = 1) {
  if (view !== 'week' && view !== '3day') return new Set();
  return new Set(viewRange(view, anchor, weekStart).days.map(ymd));
}

/**
 * Where a picker day sits in the band: `null` outside it, else whether the band starts or ends on
 * it, so it can round its ends. A band also ends at the edge of a week row (`col` 0 and 6).
 */
export function bandPart(days, i, range) {
  const key = ymd(days[i]);
  if (!range.has(key)) return null;
  const col = i % 7;
  const prev = col > 0 && range.has(ymd(days[i - 1]));
  const next = col < 6 && i + 1 < days.length && range.has(ymd(days[i + 1]));
  return { start: !prev, end: !next };
}

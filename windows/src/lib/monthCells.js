/**
 * How many items a month cell shows (as the Android app's MonthGrid): as many chips as fit its
 * height, with the last line kept for "+N more" when there are more. Plain, so it is unit tested.
 */

/** Room a week row takes besides its chips: the cell padding (4 px top and bottom) and the day number (20 px) with 4 px under it. */
export const CELL_CHROME = 32;
/** One chip line: the chip (20 px) and the 2 px gap; the last line needs no gap. */
export const CHIP_LINE = 22;
export const CHIP_GAP = 2;

/**
 * The sizes of a month week. [top]: where the first chip line starts, [line]: a chip and its gap,
 * [gap]: that gap, [chrome]: all a cell takes besides its chips.
 */
export const MONTH_WIDE = { top: 28, line: CHIP_LINE, gap: CHIP_GAP, chrome: CELL_CHROME };
/**
 * A phone-width window (under 600 px): chips of 14 px with 1 px between, as the Android app's Maand
 * (Wim, 2026-12-24), so a day shows as many items as can be read. Page: index.css, `.mcell` and `.mbar` there.
 */
export const MONTH_NARROW = { top: 24, line: 15, gap: 1, chrome: 26 };

/** Item lines that fit a cell [height] px high (3 when it is not measured yet), in a month of these [sizes]. */
export function linesThatFit(height, sizes = MONTH_WIDE) {
  if (!(height > 0)) return 3;
  return Math.max(0, Math.floor((height - sizes.chrome + sizes.gap) / sizes.line));
}

/** Top of chip line [line] in a month week. */
export function barTop(line, sizes = MONTH_WIDE) {
  return sizes.top + line * sizes.line;
}

/** How many of [count] items a cell with room for [fit] lines shows: all, or one less to leave a line for "+N more". */
export function itemsShown(count, fit) {
  return count <= fit ? count : Math.max(0, fit - 1);
}

/**
 * Where the items of a row of days go (the month's weeks, the all-day row), as Google Calendar and
 * the Android app's MonthLayout: an item on more than one of the days is one bar across them, the
 * rest a chip on their day; each takes the lowest free line. A day whose items need more lines
 * than [fit] shows one line less and "+N more" on the line after its last shown item.
 * [days]: per day its items in their own order; the same item on several days has the same [key].
 * Returns { bars: [{ item, first, last, line }], hidden: [n per day], moreLine: [line per day] }.
 */
export function weekLayout(days, fit, key) {
  const n = days.length;
  const spans = new Map();
  days.forEach((items, col) =>
    items.forEach((item, order) => {
      const k = key(item);
      const s = spans.get(k);
      if (s) s.last = col;
      else spans.set(k, { item, first: col, last: col, order });
    }),
  );
  const sorted = [...spans.values()].sort((a, b) => b.last - b.first - (a.last - a.first) || a.first - b.first || a.order - b.order);
  const taken = Array.from({ length: n }, () => new Set());
  const cols = (b) => Array.from({ length: b.last - b.first + 1 }, (_, i) => b.first + i);
  const placed = sorted.map((s) => {
    let line = 0;
    while (cols(s).some((c) => taken[c].has(line))) line++;
    cols(s).forEach((c) => taken[c].add(line));
    return { item: s.item, first: s.first, last: s.last, line };
  });
  const short = Math.max(0, fit - 1);
  const limit = taken.map((t) => (t.size === 0 || Math.max(...t) < fit ? fit : short));
  let shown;
  for (;;) {
    shown = placed.filter((b) => cols(b).every((c) => b.line < limit[c]));
    let changed = false;
    placed.filter((b) => !shown.includes(b)).forEach((b) => cols(b).forEach((c) => {
      if (limit[c] !== short) { limit[c] = short; changed = true; }
    }));
    if (!changed) break;
  }
  const on = (list, c) => list.filter((b) => c >= b.first && c <= b.last);
  const hidden = Array.from({ length: n }, (_, c) => on(placed, c).length - on(shown, c).length);
  const moreLine = Array.from({ length: n }, (_, c) => (hidden[c] ? Math.max(0, ...on(shown, c).map((b) => b.line + 1)) : 0));
  return { bars: shown, hidden, moreLine };
}

/** Item lines the all-day row of Dag, 3 dagen and Week shows on a narrow window before "+N" (PC-04). */
export const ALLDAY_LINES = 3;

/**
 * The all-day row of the day views: every item (an item on several days as one bar, weekLayout),
 * or, [folded], at most ALLDAY_LINES lines and "+N" on the line under them for a day with more.
 * Returns weekLayout's { bars, hidden, moreLine } and [lines]: the lines the row takes;
 * [foldable]: whether the items need more lines than a folded row has.
 */
export function allDayRow(days, folded, key) {
  const all = weekLayout(days, Infinity, key);
  const need = all.bars.reduce((n, b) => Math.max(n, b.line + 1), 0);
  const foldable = need > ALLDAY_LINES + 1;
  const layout = folded && foldable ? weekLayout(days, ALLDAY_LINES + 1, key) : all;
  const lines = Math.max(
    0,
    ...layout.bars.map((b) => b.line + 1),
    ...layout.hidden.map((n, c) => (n ? layout.moreLine[c] + 1 : 0)),
  );
  return { ...layout, lines, foldable };
}

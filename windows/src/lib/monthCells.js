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
 * rest a chip on their day. Each goes under all that is already on its days, so every day keeps the
 * same order (the calendars'; Wim, 2026-12-29). A day whose items need more lines
 * than [fit] shows one line less and "+N more" on the line after its last shown item.
 * [days]: per day its items; the same item on several days has the same [key]. [compare]: which goes
 * first. [whole]: an item for the whole day; of the others the ones that run over midnight go before
 * those of one day, or they would leave empty lines on their second day. [folds]: what makes room first
 * on a day with too much (all-day events; Wim, 2026-12-29): one line less at a time, the last in the order
 * first, until the rest fits or one is left. Only then do the others fold.
 * Returns { bars: [{ item, first, last, line }], hidden: [n per day], moreLine: [line per day] }.
 */
export function weekLayout(days, fit, key, { compare = () => 0, whole = () => true, folds = () => false } = {}) {
  const n = days.length;
  const spans = new Map();
  days.forEach((items, col) =>
    items.forEach((item) => {
      const k = key(item);
      const s = spans.get(k);
      if (s) s.last = col;
      else spans.set(k, { item, first: col, last: col });
    }),
  );
  const group = (s) => (whole(s.item) ? 0 : s.first < s.last ? 1 : 2);
  // With times: by their first day, then as [compare] says (it only knows the clock's time).
  const day = (s) => (whole(s.item) ? 0 : s.first);
  const sorted = [...spans.values()].sort((a, b) => group(a) - group(b) || day(a) - day(b) || compare(a.item, b.item));
  const cols = (b) => Array.from({ length: b.last - b.first + 1 }, (_, i) => b.first + i);
  const on = (list, c) => list.filter((b) => c >= b.first && c <= b.last);
  const folded = Array(n).fill(0);
  let used;
  let placed;
  for (let left = sorted; ;) {
    const lines = Array(n).fill(0);
    placed = left.map((s) => {
      const line = Math.max(...cols(s).map((c) => lines[c]));
      cols(s).forEach((c) => { lines[c] = line + 1; });
      return { ...s, line };
    });
    used = lines;
    // A day with too much (its "+N more" takes a line too) that still has more than one to fold.
    const drop = lines
      .map((need, c) => (need + (folded[c] ? 1 : 0) > fit ? on(left, c).filter((s) => folds(s.item)) : []))
      .find((list) => list.length > 1)?.at(-1);
    if (!drop) break;
    left = left.filter((s) => s !== drop);
    cols(drop).forEach((c) => { folded[c] += 1; });
  }
  const short = Math.max(0, fit - 1);
  const limit = used.map((lines, c) => (lines <= fit && !folded[c] ? fit : short));
  let shown;
  for (;;) {
    shown = placed.filter((b) => cols(b).every((c) => b.line < limit[c]));
    let changed = false;
    placed.filter((b) => !shown.includes(b)).forEach((b) => cols(b).forEach((c) => {
      if (limit[c] !== short) { limit[c] = short; changed = true; }
    }));
    if (!changed) break;
  }
  const hidden = Array.from({ length: n }, (_, c) => folded[c] + on(placed, c).length - on(shown, c).length);
  const moreLine = Array.from({ length: n }, (_, c) => (hidden[c] ? Math.max(0, ...on(shown, c).map((b) => b.line + 1)) : 0));
  return { bars: shown, hidden, moreLine };
}

/**
 * The lines the all-day row of Dag, 3 dagen and Week shows on a narrow window before "+N" (PC-04; three
 * until Wim, 2026-12-29: "show more of them before it folds"): six, fewer in a calendar so low ([height]) that
 * they would take more than two fifths of it. Android: HeaderLines.maxLines.
 */
export const allDayMax = (height, line = CHIP_LINE) => Math.min(6, Math.max(3, Math.floor((height * 0.4) / line)));

/** The most room the all-day row takes, in px, before it scrolls by itself: the folded lines with "+N", or two fifths of the calendar. */
export const allDayRoom = (height, line = CHIP_LINE) => Math.max((allDayMax(height, line) + 1) * line + 4, Math.floor(height * 0.4));

/**
 * The all-day row of the day views: every item (an item on several days as one bar, weekLayout),
 * or, folded to [max] lines, at most that many and "+N" on the line under them for a day with more
 * ([max] Infinity: never folded). Returns weekLayout's { bars, hidden, moreLine } and [lines]: the
 * lines the row takes.
 */
export function allDayRow(days, max, key, order) {
  const all = weekLayout(days, Infinity, key, order);
  const need = all.bars.reduce((n, b) => Math.max(n, b.line + 1), 0);
  const layout = need > max + 1 ? weekLayout(days, max + 1, key, order) : all;
  const lines = Math.max(
    0,
    ...layout.bars.map((b) => b.line + 1),
    ...layout.hidden.map((n, c) => (n ? layout.moreLine[c] + 1 : 0)),
  );
  return { ...layout, lines };
}

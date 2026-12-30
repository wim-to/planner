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
 * rest a chip on their day. The bars go on top, the one-day items under them, each of the two in the
 * order of the calendars (Wim, 2026-12-30: a birthday above a week-long bar left an empty line on the six
 * other days). Each goes under all that is already on its days. A day whose items need more lines
 * than [fit] shows one line less and "+N more" on the line after its last shown item.
 * [days]: per day its items; the same item on several days has the same [key]. [compare]: which goes
 * first, among the bars and then among the others. [whole]: an item for the whole day, before the ones
 * with a time. [folds]: what makes room first
 * on a day with too much (all-day events; Wim, 2026-12-29): one line less at a time, the last in the order
 * first, until the rest fits or one is left. Only then do the others fold.
 * The one-day items make room before a bar does: a long event that is gone on one of its days looks wrong
 * (Wim, 2026-12-30). Only where the bars alone are too many one makes room, on the days that are too full, and
 * goes on beside them, so no day says "+1 more" while it has room. A line left
 * free above a bar is used only by what would not fit otherwise.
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
  const group = (s) => (s.first < s.last ? 0 : 2) + (whole(s.item) ? 0 : 1);
  // With times: by their first day, then as [compare] says (it only knows the clock's time).
  const day = (s) => (whole(s.item) ? 0 : s.first);
  const sorted = [...spans.values()].sort((a, b) => group(a) - group(b) || day(a) - day(b) || compare(a.item, b.item));
  const single = new Set(sorted.filter((s) => s.first === s.last).map((s) => s.item));
  // Per day, which of [sorted] made room there.
  const out = Array.from({ length: n }, () => new Set());
  // The lines for items: "+N more" takes one too.
  const room = (c) => (out[c].size ? fit - 1 : fit);
  for (;;) {
    const taken = Array.from({ length: n }, () => new Set());
    const under = (c) => Math.max(-1, ...taken[c]) + 1;
    const bars = [];
    const place = (s, first, last) => {
      const cols = Array.from({ length: last - first + 1 }, (_, i) => first + i);
      let line = Math.max(...cols.map(under));
      if (cols.some((c) => line >= room(c))) {
        const free = Array.from({ length: line }, (_, l) => l).find((l) => cols.every((c) => !taken[c].has(l)));
        line = free ?? line;
      }
      cols.forEach((c) => taken[c].add(line));
      bars.push({ ...s, first, last, line });
    };
    sorted.forEach((s) => {
      let from = s.first;
      for (let c = s.first; c <= s.last; c += 1) {
        if (!out[c].has(s.item)) continue;
        if (from < c) place(s, from, c - 1);
        from = c + 1;
      }
      if (from <= s.last) place(s, from, s.last);
    });
    const on = days.map((_, c) => bars.filter((b) => c >= b.first && c <= b.last));
    // A day with too many items first, then one where a bar's other days push it too low.
    const full = on.findIndex((list, c) => list.length > 0 && list.length > room(c));
    const low = on.findIndex((list, c) => list.some((b) => b.line >= room(c)));
    if (full >= 0) {
      // All-day items of that one day first, down to one all-day line; then what comes last. The bars stay longest.
      const allDay = on[full].filter((b) => folds(b.item));
      const first = allDay.length > 1 ? allDay.filter((b) => single.has(b.item)) : [];
      out[full].add((first.length ? first : on[full]).at(-1).item);
    } else if (low >= 0) {
      out[low].add(on[low].reduce((a, b) => (b.line > a.line ? b : a)).item);
    } else {
      return { bars, hidden: out.map((o) => o.size), moreLine: out.map((o, c) => (o.size ? under(c) : 0)) };
    }
  }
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

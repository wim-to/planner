// What the day, 3-day and week view put under the weekday and date (Wim, 2026-12-16): only as many
// lines as the days on screen need. Android: ui/calendar/HeaderLines.kt.

/**
 * Everything under the dates stacked per day, each item on the first free line of its day(s), so
 * there is no line per kind ("a fixed line per type leaves needless white space"). `top`: per
 * column the one-day items that go first (the day line); `bars`: the all-day bars as weekLayout
 * placed them ({item, first, last, line}), kept in that order; `after`: per column the one-day
 * items that go last. Returns [{item, first, last, line}].
 */
export function stackLines(top, bars, after = []) {
  const n = Math.max(top.length, after.length, ...bars.map((b) => b.last + 1), 0);
  const taken = Array.from({ length: n }, () => new Set());
  const put = (item, first, last) => {
    let line = 0;
    const busy = (l) => {
      for (let c = first; c <= last; c++) if (taken[c].has(l)) return true;
      return false;
    };
    while (busy(line)) line++;
    for (let c = first; c <= last; c++) taken[c].add(line);
    return { item, first, last, line };
  };
  const out = [];
  top.forEach((items, col) => (items || []).forEach((it) => out.push(put(it, col, col))));
  [...bars].sort((a, b) => a.line - b.line || a.first - b.first).forEach((b) => out.push(put(b.item, b.first, b.last)));
  after.forEach((items, col) => (items || []).forEach((it) => out.push(put(it, col, col))));
  return out;
}

/** The lines `stacked` takes in column `col` (0 when nothing is there). */
export function linesIn(stacked, col) {
  return stacked.reduce((n, s) => (s.first <= col && col <= s.last ? Math.max(n, s.line + 1) : n), 0);
}

/** The lines the whole row needs: the busiest day on screen. */
export const rowLines = (stacked) => stacked.reduce((n, s) => Math.max(n, s.line + 1), 0);

/**
 * The all-day row: 'none' (nothing all day and nothing dragged: no row at all), 'drop' (nothing
 * all day while something is dragged: the dates take a whole-day drop) or 'items'.
 */
export function allDayState(lines, dragging) {
  if (lines > 0) return 'items';
  return dragging ? 'drop' : 'none';
}

// Moving rows with the up and down arrows (Wim, 2026-12-16: no order pages, MoveArrows on the row).
// Android: data/model/ListReorder.kt (move, within).

/** [list] with the item at [from] moved to [to]; the same list when either is out of range. */
export function move(list, from, to) {
  const l = list || [];
  if (from === to || from < 0 || to < 0 || from >= l.length || to >= l.length) return l;
  const out = [...l];
  const [x] = out.splice(from, 1);
  out.splice(to, 0, x);
  return out;
}

/**
 * [all] with the items of [part] put in [part]'s order, in the places they already held (a
 * project's own routines or categories within the order of all of them). Items of [part] that
 * [all] lacks go at the end.
 */
export function within(all, part) {
  const set = new Set(part);
  const have = new Set(all);
  const queue = part.filter((x) => have.has(x));
  return [...all.map((x) => (set.has(x) ? queue.shift() : x)), ...part.filter((x) => !have.has(x))];
}

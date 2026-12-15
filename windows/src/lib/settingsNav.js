// The way back inside Settings (PC and website): the pages opened inside a settings page, deepest
// last, each with where the page under it was scrolled to and the row that opened it. Forward opens
// at the top; back returns to that spot with the focus on that row (Wim, 2026-12-14). Android:
// PageScroll.

/** The stack after opening `next` from the row `from` while the page under it was at `scroll`. */
export function pushPage(stack, next, from, scroll) {
  return [...(stack || []), { ...next, from: from || null, scroll: Math.max(0, Number(scroll) || 0) }];
}

/** The stack after going back, and the spot to return to: {scroll, from}. */
export function popPage(stack) {
  const list = stack || [];
  if (!list.length) return { stack: [], spot: null };
  const top = list[list.length - 1];
  return { stack: list.slice(0, -1), spot: { scroll: top.scroll, from: top.from } };
}

// The right-click menus on the PC and the website (Wim, 2026-12-17: "look at useful right-click
// options for the desktop"). Each holds the actions people reach for most on that item, every one
// also in its side panel. A time slot adds its Opsplitsen and Lengte aanpassen (lib/planning.js
// blockMenu, the phone's long-press menu); Omzetten naar projecttijd and Kopiëren als projecttijd
// are gone on every platform (Wim, 2026-12-17).

/**
 * An event or time slot in the calendar. `e`: {link (Google Calendar address), timer (a timer can
 * start from it), writable (it may be deleted)}.
 */
export function eventMenu(e) {
  return ['open', e.timer && 'timer', e.link && 'openGoogle', e.writable && 'delete'].filter(Boolean);
}

/**
 * A task (a card in the lists or a block in the calendar). `x`: {canPlan, planned, canUnplan,
 * canTime (its project tracks time), canTick (open and its service can hold done), link (its page)}.
 */
export function taskMenu(x) {
  return [
    'open',
    x.canPlan && 'plan',
    x.planned && x.canUnplan && 'unplan',
    x.canTime && 'timer',
    x.canTick && 'complete',
    x.link && 'openSource',
  ].filter(Boolean);
}

/** A routine's card. `r`: {canTick (a moment to tick off or a +1), canSkip}. */
export function routineMenu(r) {
  return ['open', r.canTick && 'done', r.canSkip && 'skip', 'plan'].filter(Boolean);
}

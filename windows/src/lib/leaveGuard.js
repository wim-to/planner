// "Wijzigingen weggooien?" (docs/planner-spec.md, "Forms"; Android's DiscardDialog): the open side
// panel with a form registers a guard that says whether it holds changes that are not saved. Closing
// that panel by hand (its cross, Escape) or opening another panel asks first while it does. Closing it
// after a save or create does not ask: that goes straight to the store.

/** One guard at a time, the open panel's; `dirty()` is false without one. */
export function createLeaveGuard() {
  let current = null;
  return {
    /** Registers `isDirty` (a function); returns the function that takes it off again. */
    set(isDirty) {
      const guard = { isDirty };
      current = guard;
      return () => {
        if (current === guard) current = null;
      };
    },
    /** Whether leaving now would lose changes. */
    dirty() {
      if (!current) return false;
      try {
        return !!current.isDirty();
      } catch {
        return false;
      }
    },
    /** Forgets the guard (the changes were discarded or saved). */
    clear() {
      current = null;
    },
  };
}

/**
 * Whether [now] still is the panel [was]: an answer that comes late closes only the panel that asked,
 * never the one opened after it (audit 2026-12-22, round 18). A panel object that was only filled in
 * further (its kind shown, its plan) is the same one.
 */
export function samePanel(was, now) {
  if (!was || !now) return false;
  return ['type', 'calId', 'id', 'key', 'entryId', 'kind', 'start', 'day', 'page', 'tab', 'seq'].every((k) => was[k] === now[k]) && (was.moment?.id ?? null) === (now.moment?.id ?? null);
}

/**
 * Leaves through `go` when nothing would be lost, or after `ask()` resolves truthy (the person chose
 * Weggooien). Resolves whether it left.
 */
export async function leaveWith(guard, ask, go) {
  if (guard.dirty()) {
    if (!(await ask())) return false;
    guard.clear();
  }
  go();
  return true;
}

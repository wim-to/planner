/**
 * Wraps an async action so a second call while the first still runs is ignored (answers
 * `whileBusy`). A double click on ▶ starts one timer, not two (audit 2026-12-16).
 */
export function oneAtATime(fn, whileBusy = false) {
  let busy = false;
  return async (...args) => {
    if (busy) return whileBusy;
    busy = true;
    try {
      return await fn(...args);
    } finally {
      busy = false;
    }
  };
}

/**
 * As [oneAtATime], but per key ([keyOf] of the arguments): a routine ticked from its circle and its
 * right-click menu at once logs once, while other routines go on (audit 2026-12-17).
 */
export function oneAtATimePer(keyOf, fn, whileBusy = false) {
  const busy = new Set();
  return async (...args) => {
    const key = keyOf(...args);
    if (busy.has(key)) return whileBusy;
    busy.add(key);
    try {
      return await fn(...args);
    } finally {
      busy.delete(key);
    }
  };
}

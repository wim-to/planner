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

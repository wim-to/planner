// What was asked for one main account never lands in the next one's screen or cache: when the
// account's data is forgotten (main sign-out, another account), every request still running fails at
// once with SESSION_ENDED, and a load of several parts asks `mark()` before it shows its answer.

export const SESSION_ENDED = 'planner:session-ended';

export function createSessionGate() {
  let count = 0;
  const waiting = new Set();
  let ending = false;
  return {
    /** The promise's answer, or SESSION_ENDED as soon as the session ends. */
    run(promise) {
      return new Promise((resolve, reject) => {
        waiting.add(reject);
        const settle = (fn) => (value) => {
          waiting.delete(reject);
          fn(value);
        };
        Promise.resolve(promise).then(settle(resolve), settle(reject));
      });
    },
    /** A check, for after a wait: whether the session is still the one of now. */
    mark() {
      const at = count;
      return () => at === count;
    },
    /** Whether the session ended just now, and what it was doing still carries on. */
    ended: () => ending,
    end() {
      count += 1;
      // What was running carries on right after this (its request just failed): `ended()` tells it apart.
      ending = true;
      setTimeout(() => { ending = false; }, 0);
      for (const reject of waiting) reject(new Error(SESSION_ENDED));
      waiting.clear();
    },
  };
}

export const isSessionEnded = (e) => String((e && e.message) || e).includes(SESSION_ENDED);

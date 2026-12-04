// A time limit on every request the website makes (to its own server, and through it to Notion,
// ClickUp and Toggl, and to Google). Without one a service that never answers keeps the page
// waiting forever. A request that runs out of time fails like one without a connection, so the page
// shows the last known data and keeps a change to send later, as the Android app does
// (docs/architecture.md, "Time limits"). The Windows app has the same in electron/timeoutFetch.cjs.

/** As the Android app: 30 seconds for an answer. */
export const REQUEST_TIMEOUT_MS = 30 * 1000;

const timeoutSignal = (ms) => (typeof AbortSignal !== 'undefined' && typeof AbortSignal.timeout === 'function' ? AbortSignal.timeout(ms) : undefined);

/** `fetch` that gives up after `ms`. A call that brings its own signal keeps it. */
export function withTimeout(fetchImpl, ms = REQUEST_TIMEOUT_MS, signalFor = timeoutSignal) {
  return (input, init = {}) => {
    if (init && init.signal) return fetchImpl(input, init);
    const signal = signalFor(ms);
    return fetchImpl(input, signal ? { ...init, signal } : init);
  };
}

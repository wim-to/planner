// A time limit on the worker's own calls to Google, Notion, ClickUp, Toggl and Firebase. Without
// one a service that never answers keeps the request open, and the app that asked keeps waiting.

/** As the Android app: 30 seconds for an answer. */
export const REQUEST_TIMEOUT_MS = 30 * 1000;

/** `fetch` that gives up after `ms`. A call that brings its own signal keeps it. */
export function withTimeout(fetchImpl, ms = REQUEST_TIMEOUT_MS, signalFor = (limit) => AbortSignal.timeout(limit)) {
  return (input, init = {}) => fetchImpl(input, init && init.signal ? init : { ...init, signal: signalFor(ms) });
}

/** True for the error a timed-out call throws (AbortSignal.timeout: TimeoutError; an abort: AbortError). */
export const isTimeout = (error) => !!error && (error.name === 'TimeoutError' || error.name === 'AbortError');

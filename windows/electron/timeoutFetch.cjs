// A time limit on every request the Windows app makes to Google, Notion, ClickUp, Toggl and the
// Planner server. Without one a service that never answers keeps the app waiting forever. A request
// that runs out of time fails like one without a connection, so the app shows the last known data
// and keeps a change to send later, as the Android app does (docs/architecture.md, "Time limits").

/** As the Android app: 30 seconds for an answer. */
const REQUEST_TIMEOUT_MS = 30 * 1000;

/** `fetch` that gives up after `ms`. A call that brings its own signal keeps it. */
function withTimeout(fetchImpl, ms = REQUEST_TIMEOUT_MS, signalFor = (limit) => AbortSignal.timeout(limit)) {
  return (input, init = {}) => fetchImpl(input, init && init.signal ? init : { ...init, signal: signalFor(ms) });
}

module.exports = { REQUEST_TIMEOUT_MS, withTimeout };

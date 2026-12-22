// Trying again when a service says there are too many calls at once (the Windows app).

const MAX_RETRIES = 2;
const MAX_WAIT_S = 8;
const SERVICES = ['google', 'gtasks', 'contacts', 'notion', 'clickup'];
const RATE_REASONS = ['rateLimitExceeded', 'userRateLimitExceeded'];

/**
 * How long to wait (ms) before a refused call is sent once more; null: not again. Only "too many
 * calls" answers count (429, Notion's 529, Google's 403 for it): the service did nothing with those,
 * so a write can be repeated too. The service's own wait is used (header, or Notion's body) when it
 * is short; Toggl's limit lasts an hour and ClickUp's a minute unless it says otherwise.
 * The same rule in windows/electron/retry.cjs, windows/src/lib/retry.js, worker/src/retry.js and
 * Android's data/api/Retry.kt.
 */
function retryWait(service, { status, data, retryAfter }, attempt) {
  if (!SERVICES.includes(service) || attempt >= MAX_RETRIES) return null;
  const errors = Array.isArray(data?.error?.errors) ? data.error.errors : [];
  const busy = status === 429 || status === 529 || (status === 403 && errors.some((e) => RATE_REASONS.includes(e?.reason)));
  if (!busy) return null;
  const given = retryAfter ?? data?.additional_data?.retry_after;
  const seconds = given == null || given === '' ? NaN : Number(given);
  if (Number.isFinite(seconds)) return seconds >= 0 && seconds <= MAX_WAIT_S ? seconds * 1000 : null;
  return service === 'clickup' ? null : (attempt + 1) * 1000;
}

module.exports = { retryWait };

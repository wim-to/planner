import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import * as web from './retry.js';
import * as worker from '../../../worker/src/retry.js';

const desktop = createRequire(import.meta.url)('../../electron/retry.cjs');
const rate = { error: { errors: [{ reason: 'rateLimitExceeded' }] } };

const CASES = [
  ['the header says how long', 'notion', { status: 429, retryAfter: '3' }, 0, 3000],
  ['Notion repeats it in the body', 'notion', { status: 529, data: { additional_data: { retry_after: '2' } } }, 1, 2000],
  ['no time given: a second, then two', 'notion', { status: 429, data: null }, 0, 1000],
  ['no time given: a second, then two', 'google', { status: 403, data: rate }, 1, 2000],
  ['twice at most', 'google', { status: 403, data: rate }, 2, null],
  ['a long wait is not worth it', 'notion', { status: 429, retryAfter: '60' }, 0, null],
  ['no access is not "too busy"', 'google', { status: 403, data: { error: { errors: [{ reason: 'forbidden' }] } } }, 0, null],
  ['a server error may have done something', 'notion', { status: 502 }, 0, null],
  ['Toggl counts per hour', 'toggl', { status: 429 }, 0, null],
  ['ClickUp counts per minute', 'clickup', { status: 429 }, 0, null],
  ['unless it says otherwise', 'clickup', { status: 429, retryAfter: '1' }, 0, 1000],
  ["Planner's server answers for itself", 'sync', { status: 429 }, 0, null],
];

for (const [where, { retryWait }] of Object.entries({ web, worker, desktop })) {
  test(`trying again when a service is too busy (${where})`, () => {
    for (const [name, service, result, attempt, wait] of CASES) assert.equal(retryWait(service, result, attempt), wait, name);
  });
}

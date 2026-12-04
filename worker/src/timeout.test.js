import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { isTimeout, REQUEST_TIMEOUT_MS, withTimeout } from './timeout.js';

/** A service that never answers: the call only ends when its signal says so. */
const hanging = (url, init = {}) =>
  new Promise((resolve, reject) => {
    init.signal.addEventListener('abort', () => reject(init.signal.reason));
  });

/** As AbortSignal.timeout, with a timer that keeps the test alive until it fires. */
const soon = (ms) => {
  const controller = new AbortController();
  setTimeout(() => controller.abort(new DOMException('The operation timed out', 'TimeoutError')), ms);
  return controller.signal;
};

test('a call gets a time limit, and one that brings its own signal keeps it', async () => {
  const seen = [];
  const limits = [];
  const fetchImpl = async (url, init) => {
    seen.push(init);
    return new Response('ok');
  };
  const marker = { aborted: false };
  const timed = withTimeout(fetchImpl, undefined, (ms) => {
    limits.push(ms);
    return marker;
  });
  await timed('https://api.notion.com/v1/users/me', { method: 'POST', body: '{}' });
  await timed('https://api.notion.com/v1/users/me');
  const own = new AbortController().signal;
  await timed('https://api.notion.com/v1/users/me', { signal: own });
  assert.deepEqual(seen[0], { method: 'POST', body: '{}', signal: marker });
  assert.deepEqual(seen[1], { signal: marker });
  assert.equal(seen[2].signal, own);
  assert.deepEqual(limits, [REQUEST_TIMEOUT_MS, REQUEST_TIMEOUT_MS]);
  assert.equal(REQUEST_TIMEOUT_MS, 30000);
});

test('a service that never answers ends in a timeout error', async () => {
  const timed = withTimeout(hanging, 10, soon);
  await assert.rejects(timed('https://api.notion.com/v1/users/me'), (error) => isTimeout(error));
  assert.equal(isTimeout(new Error('other')), false);
  assert.equal(isTimeout(null), false);
});

test('the server answers 504 when a service takes too long, and still fails loudly on other errors', async () => {
  const request = () =>
    new Request('https://planner.example.dev/api/notion/users/me', {
      headers: { Authorization: 'Bearer t', 'Sec-Fetch-Site': 'same-origin' },
    });
  const slow = await handleRequest(request(), {}, withTimeout(hanging, 10, soon));
  assert.equal(slow.status, 504);
  assert.deepEqual(await slow.json(), { error: 'timeout' });
  await assert.rejects(handleRequest(request(), {}, async () => { throw new Error('boom'); }), /boom/);
});

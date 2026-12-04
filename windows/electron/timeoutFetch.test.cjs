const { test } = require('node:test');
const assert = require('node:assert/strict');
const { REQUEST_TIMEOUT_MS, withTimeout } = require('./timeoutFetch.cjs');
const { createApi } = require('./apiRequest.cjs');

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

test('a request gets a 30 second limit, and one that brings its own signal keeps it', async () => {
  const seen = [];
  const limits = [];
  const marker = { aborted: false };
  const timed = withTimeout(
    async (url, init) => {
      seen.push(init);
      return new Response('ok');
    },
    undefined,
    (ms) => {
      limits.push(ms);
      return marker;
    },
  );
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

test('a service that never answers makes the request fail instead of waiting forever', async () => {
  const auth = { token: async () => 'tok', refresh: async () => null };
  const api = createApi({ auth, fetchImpl: withTimeout(hanging, 10, soon) });
  await assert.rejects(api.request('notion', { method: 'GET', path: 'users/me', acct: '0' }), (error) => error.name === 'TimeoutError');
});

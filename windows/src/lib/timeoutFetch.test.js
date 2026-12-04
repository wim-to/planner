import { test } from 'node:test';
import assert from 'node:assert/strict';
import { REQUEST_TIMEOUT_MS, withTimeout } from './timeoutFetch.js';
import { createWebPlatform } from '../platform/web.js';
import { isNetworkError } from './google.js';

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
  const fetchImpl = async (url, init) => {
    seen.push(init);
    return new Response('ok');
  };
  const timed = withTimeout(fetchImpl, undefined, (ms) => {
    limits.push(ms);
    return marker;
  });
  await timed('/api/notion/users/me', { method: 'POST', body: '{}' });
  await timed('/api/notion/users/me');
  const own = new AbortController().signal;
  await timed('/api/notion/users/me', { signal: own });
  assert.deepEqual(seen[0], { method: 'POST', body: '{}', signal: marker });
  assert.deepEqual(seen[1], { signal: marker });
  assert.equal(seen[2].signal, own);
  assert.deepEqual(limits, [REQUEST_TIMEOUT_MS, REQUEST_TIMEOUT_MS]);
  assert.equal(REQUEST_TIMEOUT_MS, 30000);
});

test('a browser without AbortSignal.timeout sends the request as before', async () => {
  const seen = [];
  const timed = withTimeout(
    async (url, init) => {
      seen.push(init);
      return new Response('ok');
    },
    10,
    () => undefined,
  );
  await timed('/api/notion/users/me', { method: 'GET' });
  assert.deepEqual(seen, [{ method: 'GET' }]);
});

test('a service that never answers is treated as no connection, not as an endless wait', async () => {
  const memory = new Map();
  const storage = { get: (key) => memory.get(key), set: (key, value) => memory.set(key, value) };
  storage.set('planner.auth.google', { accessToken: 'g-token', expiresAt: Date.now() + 3600 * 1000 });
  const pending = { getItem: () => null, setItem: () => {}, removeItem: () => {} };
  const platform = createWebPlatform({
    storage,
    pending,
    location: { origin: 'https://planner.example.dev', href: 'https://planner.example.dev/', search: '', hash: '' },
    history: { replaceState: () => {} },
    fetchImpl: withTimeout(hanging, 10, soon),
  });
  const answer = await platform.request('google', { method: 'GET', path: 'users/me/calendarList' });
  assert.equal(answer.status, 0);
  assert.equal(isNetworkError(answer), true);
});

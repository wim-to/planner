import { test } from 'node:test';
import assert from 'node:assert/strict';
import { signInReason, startUrl } from './pkce.js';

test('a failed sign-in shows the short error code, nothing else', () => {
  assert.equal(signInReason(new Error('Sign-in failed (invalid_client)')), 'invalid_client');
  assert.equal(signInReason(new Error('Sign-in failed (HTTP 502)')), 'HTTP 502');
  assert.equal(signInReason('access_denied'), 'access_denied');
  assert.equal(signInReason('verifier_missing'), 'verifier_missing');
  assert.equal(signInReason(new Error('<script>alert(1)</script>')), null);
  assert.equal(signInReason(null), null);
});

test('the start page marks an extra Google account, and only that', () => {
  const origin = 'https://planner.wim.to';
  assert.equal(startUrl(origin, 'google', 'abc'), 'https://planner.wim.to/auth/google/start?platform=web&challenge=abc');
  assert.equal(startUrl(origin, 'google', 'abc', { extra: true }), 'https://planner.wim.to/auth/google/start?platform=web&challenge=abc&extra=1');
  assert.equal(startUrl(origin, 'notion', 'abc', { extra: true }), 'https://planner.wim.to/auth/notion/start?platform=web&challenge=abc');
});

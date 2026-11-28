import { test } from 'node:test';
import assert from 'node:assert/strict';
import { signInReason } from './pkce.js';

test('a failed sign-in shows the short error code, nothing else', () => {
  assert.equal(signInReason(new Error('Sign-in failed (invalid_client)')), 'invalid_client');
  assert.equal(signInReason(new Error('Sign-in failed (HTTP 502)')), 'HTTP 502');
  assert.equal(signInReason('access_denied'), 'access_denied');
  assert.equal(signInReason('verifier_missing'), 'verifier_missing');
  assert.equal(signInReason(new Error('<script>alert(1)</script>')), null);
  assert.equal(signInReason(null), null);
});

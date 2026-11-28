import { test } from 'node:test';
import assert from 'node:assert/strict';
import { STEPS, advance, currentStep, skip } from './onboarding.js';

const signedIn = { google: { connected: true } };
const signedOut = { google: { connected: false } };

test('a new device starts at the Google step', () => {
  assert.equal(currentStep(null, signedOut), 0);
  assert.equal(currentStep({}, signedIn), 0);
});

test('later steps need Google; without it the setup goes back to step one', () => {
  assert.equal(currentStep({ step: 2 }, signedIn), 2);
  assert.equal(currentStep({ step: 2 }, signedOut), 0);
});

test('a broken step number starts over', () => {
  assert.equal(currentStep({ step: 99 }, signedIn), 0);
  assert.equal(currentStep({ step: -1 }, signedIn), 0);
});

test('skipping or finishing hides the setup for good', () => {
  assert.equal(currentStep(skip(), signedOut), null);
  assert.deepEqual(advance(0), { step: 1 });
  assert.deepEqual(advance(STEPS.length - 1), { done: true });
  assert.equal(currentStep(advance(STEPS.length - 1), signedIn), null);
});

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { STEPS, advance, currentStep, returningUser, skip } from './onboarding.js';

const signedIn = { google: { connected: true } };
const signedOut = { google: { connected: false } };

test('9 first run: Google, Agenda\'s, Koppelingen, the first project, Startscherm', () => {
  assert.deepEqual(STEPS, ['google', 'calendars', 'tasks', 'project', 'home']);
});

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

test('signing in with an account that already has projects skips the setup', () => {
  const settings = { projects: [{ id: 'p1', name: 'Werk' }] };
  assert.equal(returningUser(settings), true);
  assert.equal(returningUser({ projects: [] }), false);
  assert.equal(currentStep({}, signedIn, settings), null);
  // Not before the sign-in, and not halfway a new setup.
  assert.equal(currentStep({}, signedOut, settings), 0);
  assert.equal(currentStep({ step: 3 }, signedIn, settings), 3);
  assert.equal(currentStep({}, signedIn, { projects: [] }), 0);
});

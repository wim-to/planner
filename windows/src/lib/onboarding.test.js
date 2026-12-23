import { test } from 'node:test';
import assert from 'node:assert/strict';
import { STEPS, advance, currentStep, expiredSignIn, loadPart, returningUser, setupFinished, setupProgress, setupRows, skip } from './onboarding.js';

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

test('the setup screen lists settings, the connected services and the parts a project needs, as the phone', () => {
  const rows = setupRows({
    projects: 3,
    accounts: { google: [{}, {}], notion: [{}], clickup: [], toggl: [] },
    parts: { calendar: 'done', tasks: 'busy', routines: 'none', time: 'busy' },
  });
  assert.deepEqual(rows.map((r) => r.item), ['settings', 'google', 'notion', 'calendar', 'tasks', 'time']);
  assert.equal(rows[0].count, 3);
  assert.equal(rows[1].count, 2);
  assert.equal(rows[2].count, null);
  assert.equal(setupFinished(rows), false);
  assert.equal(setupProgress(rows), 4 / 6);
});

test('an expired sign-in or a failed part does not hold the setup screen up', () => {
  const rows = setupRows({ projects: 1, accounts: { google: [{}], notion: [{ expired: true }] }, parts: { calendar: 'done', tasks: 'failed' } });
  assert.equal(rows.find((r) => r.item === 'notion').state, 'expired');
  assert.equal(rows.find((r) => r.item === 'tasks').state, 'failed');
  assert.equal(setupFinished(rows), true);
});

test('a part of the first load', () => {
  assert.equal(loadPart(false, false, false), 'none');
  assert.equal(loadPart(true, false, false), 'busy');
  assert.equal(loadPart(true, true, true), 'failed');
  assert.equal(loadPart(true, true, false), 'done');
});

test('an expired extra Google account is added again, the main one signs in as main', () => {
  const main = { acct: 'main', main: true };
  assert.deepEqual(expiredSignIn('google', { google: [main, { acct: '1', expired: true }] }), { add: true });
  assert.equal(expiredSignIn('google', { google: [{ ...main, expired: true }, { acct: '1', expired: true }] }), undefined);
  assert.equal(expiredSignIn('google', { google: [{ acct: '1', expired: true }] }), undefined);
  assert.equal(expiredSignIn('notion', { google: [main] }), undefined);
});

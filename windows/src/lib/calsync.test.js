import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createCalsyncClient, findTag, needsReauth, newJob, normalizeCalsync, randomTag, tagForDestination, tokenAction } from './calsync.js';

test('a new label is Sync- with five digits', () => {
  assert.equal(randomTag(() => 0.00042), 'Sync-00042:');
  assert.match(newJob().SYNC_TAG, /^Sync-\d{5}:$/);
});

test('the label already in the destination is adopted', async () => {
  assert.equal(findTag([{ description: 'Hallo' }, { description: 'Sync-12345: abc@google.com' }]), 'Sync-12345:');
  assert.equal(findTag([]), null);
  const job = { SYNC_TAG: 'Sync-99999:' };
  const searched = [];
  assert.equal(await tagForDestination(job, 'dest', async (id) => (searched.push(id), [{ description: 'x\nSync-4711: uid' }])), 'Sync-4711:');
  assert.deepEqual(searched, ['dest']);
  assert.equal(await tagForDestination(job, 'empty', async () => []), 'Sync-99999:');
  assert.equal(await tagForDestination(job, 'broken', async () => {
    throw new Error('offline');
  }), 'Sync-99999:');
  // In a shared calendar another person's copies keep their label to themselves.
  const theirs = async () => [{ description: 'Sync-4711: uid', creator: 'b@x.com' }];
  assert.equal(await tagForDestination(job, 'shared', theirs, ['A@x.com']), 'Sync-99999:');
  assert.equal(await tagForDestination(job, 'shared', theirs, ['A@x.com', 'B@x.com']), 'Sync-4711:');
});

test('settings are cleaned with the Apps Script field names', () => {
  const c = normalizeCalsync({ frequency: '30', jobs: [{ DESTINATION_CALENDAR_ID: 'd', SYNC_DAYS: 900, SYNC_TAG: 'Sync-1:', SOURCES: [{ id: 's', syncMode: 'weird', color: 3, bufferBeforeM: 75 }, { nope: 1 }] }, null] });
  assert.equal(c.frequency, 30);
  assert.equal(c.jobs.length, 1);
  assert.equal(c.jobs[0].SYNC_DAYS, 365);
  assert.equal(c.jobs[0].SYNC_TAG, 'Sync-1:');
  assert.deepEqual([c.jobs[0].SOURCES.length, c.jobs[0].SOURCES[0].syncMode, c.jobs[0].SOURCES[0].color, c.jobs[0].SOURCES[0].bufferBeforeM], [1, 'full', '3', 59]);
  assert.deepEqual(normalizeCalsync(undefined), { frequency: 0, jobs: [] });
});

test('frequency on hands the token to the server; off takes it back', () => {
  assert.equal(tokenAction(0, 15), 'enable');
  assert.equal(tokenAction(15, 60), null);
  assert.equal(tokenAction(60, 0), 'disable');
  assert.equal(tokenAction(undefined, 0), null);
});

test('the app-side calls: token, status, run, clear repeated while more', async () => {
  const calls = [];
  const answers = [{ status: 200, data: { enabled: true } }, { status: 200, data: { enabled: false } }, { status: 200, data: { enabled: true, lastRun: 5, result: { error: 'reauth' } } }, { status: 200, data: { created: 2, updated: 1, deleted: 0, incomplete: true } }, { status: 200, data: { deleted: 40, more: true } }, { status: 200, data: { deleted: 3, more: false } }, { status: 409, data: { error: 'busy' } }];
  const cs = createCalsyncClient(async (service, req) => (calls.push([service, req.method, req.path, req.body]), answers.shift()));
  await cs.enable();
  await cs.disable();
  assert.equal(needsReauth(await cs.status()), true);
  assert.equal((await cs.run()).incomplete, true);
  assert.deepEqual(await cs.clear('dest'), { deleted: 43, more: false });
  await assert.rejects(cs.run(), (e) => e.code === 'busy');
  assert.deepEqual(calls.slice(0, 6), [
    ['calsync', 'PUT', 'token', undefined],
    ['calsync', 'DELETE', 'token', undefined],
    ['calsync', 'GET', 'status', undefined],
    ['calsync', 'POST', 'run', undefined],
    ['calsync', 'POST', 'clear', { calendarId: 'dest' }],
    ['calsync', 'POST', 'clear', { calendarId: 'dest' }],
  ]);
});

test('clearing keeps its count when a later round fails', async () => {
  const run = (answers) => createCalsyncClient(async () => answers.shift()).clear('dest');
  const failed = { status: 502, data: { error: 'calendar_unreachable' } };
  assert.deepEqual(await run([{ status: 200, data: { deleted: 4, more: true } }, failed]), { deleted: 4, more: true });
  await assert.rejects(run([failed]));
});

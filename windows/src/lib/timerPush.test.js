import { test } from 'node:test';
import assert from 'node:assert/strict';
import { activeEvent, createTimerPush, stoppedEvent } from './timerPush.js';

const entry = {
  id: 'e1',
  projectId: 'p1',
  start: new Date('2026-11-29T08:00:00.000Z'),
  description: 'Meeting',
  running: true,
  taskIds: ['t1'],
  opdrachtIds: [],
};

test('an active event carries the running entry; a stop only its id', () => {
  assert.deepEqual(activeEvent(entry), {
    event: 'active',
    entry: { id: 'e1', projectId: 'p1', start: '2026-11-29T08:00:00.000Z', description: 'Meeting', taskIds: ['t1'], opdrachtIds: [] },
  });
  assert.equal(activeEvent(entry, 'e0').previousEntryId, 'e0');
  assert.equal('previousEntryId' in activeEvent(entry, 'e1'), false);
  assert.deepEqual(stoppedEvent('e1'), { event: 'stopped', entryId: 'e1' });
});

test('a switch sends the stop, then the start naming the stopped entry, in that order', async () => {
  const sent = [];
  let release;
  const slow = new Promise((r) => (release = r));
  const push = createTimerPush({
    send: async (body) => {
      if (body.event === 'stopped') await slow;
      sent.push(body);
    },
  });
  push.stopped('e0');
  const done = push.started(entry);
  release();
  await done;
  assert.deepEqual(sent.map((b) => b.event), ['stopped', 'active']);
  assert.equal(sent[1].previousEntryId, 'e0');
  // The next start no longer names it.
  await push.started({ ...entry, id: 'e2' });
  assert.equal('previousEntryId' in sent[2], false);
});

test('edits are only sent for a running entry', async () => {
  const sent = [];
  const push = createTimerPush({ send: async (b) => sent.push(b) });
  await push.changed({ ...entry, running: false });
  await push.changed(null);
  await push.changed({ ...entry, description: 'New' });
  assert.equal(sent.length, 1);
  assert.equal(sent[0].entry.description, 'New');
});

test('nothing is sent while not enabled, and a failed send does not stop the next one', async () => {
  const sent = [];
  let on = false;
  let fail = true;
  const push = createTimerPush({
    enabled: () => on,
    send: async (b) => {
      if (fail) {
        fail = false;
        throw new Error('offline');
      }
      sent.push(b);
    },
  });
  await push.started(entry);
  assert.equal(sent.length, 0);
  on = true;
  await push.stopped('e1');
  await push.started(entry);
  assert.deepEqual(sent.map((b) => b.event), ['active']);
});

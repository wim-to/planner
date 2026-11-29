// Timer notifications on the phones (spec section 5): a timer started, changed, stopped or
// discarded here is told to the Planner server (POST /push/timer, worker/src/push.js), which
// passes it on to the phones signed in with the same Google account (Firebase Cloud Messaging).
// Only actions on this device are sent, never what a refresh brings in, so two open devices don't
// echo each other. Sending is best effort: a failure changes nothing in the app.

const iso = (d) => (d instanceof Date ? d : new Date(d)).toISOString();

/** The request body for a running entry (started now or edited). */
export function activeEvent(entry, previousEntryId = null) {
  return {
    event: 'active',
    entry: {
      id: entry.id,
      projectId: entry.projectId,
      start: iso(entry.start),
      description: entry.description || '',
      taskIds: entry.taskIds || [],
      opdrachtIds: entry.opdrachtIds || [],
    },
    ...(previousEntryId && previousEntryId !== entry.id ? { previousEntryId } : {}),
  };
}

export const stoppedEvent = (entryId) => ({ event: 'stopped', entryId });

/**
 * createTimerPush({send, enabled}): `send(body)` posts one event; `enabled()` says whether this
 * device may send (signed in with Google, which is also what settings sync needs). Events go out
 * one after another in the order they happened. Push messages can still arrive out of order, so
 * the entry stopped last is named in the next start (`previousEntryId`): a phone that still shows
 * it follows the new timer.
 */
export function createTimerPush({ send, enabled = () => true }) {
  let queue = Promise.resolve();
  let lastStopped = null;
  const post = (body) => {
    if (!enabled()) return queue;
    queue = queue.then(() => send(body)).catch(() => {});
    return queue;
  };
  return {
    started(entry) {
      const previous = lastStopped;
      lastStopped = null;
      return post(activeEvent(entry, previous));
    },
    changed(entry) {
      return entry && entry.running ? post(activeEvent(entry)) : queue;
    },
    stopped(entryId) {
      lastStopped = entryId;
      return post(stoppedEvent(entryId));
    },
  };
}

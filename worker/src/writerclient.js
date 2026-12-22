// How the rest of the worker talks to an account's Durable Object (AccountWriter, writer.js).

/** On every answer of a writer that keeps the data itself; one from before that has no such header. */
export const WRITER_HEADER = 'X-Planner-Writer';
export const WRITER_VERSION = '2';

/**
 * Sends `message` to the writer of account `sub`. Its Response, or null when it can't be reached or
 * is still the version from before the storage moved (for a moment after a deploy). A question that
 * changes nothing (`op: 'get'`) is asked once more: an object that just restarted refuses the first.
 */
export async function askWriter(env, sub, message) {
  for (let attempt = 0; attempt < (message.op === 'get' ? 2 : 1); attempt += 1) {
    try {
      const stub = env.WRITER.get(env.WRITER.idFromName(sub));
      const answer = await stub.fetch('https://writer/', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(message),
      });
      if (answer.headers.get(WRITER_HEADER) === WRITER_VERSION) return answer;
    } catch {
      // Asked again, or null below.
    }
  }
  return null;
}

/**
 * What is kept under one key of an account (`<kind>:<googleSub>[:…]`), with the calls of Workers KV:
 * in the account's writer, or in Workers KV itself without the WRITER binding.
 */
export function accountKv(env, key) {
  if (!env.WRITER) return env.SYNC;
  const sub = key.split(':')[1];
  const ask = async (message) => {
    const answer = await askWriter(env, sub, message);
    if (!answer || answer.status !== 200) throw new Error('writer_unavailable');
    return answer.json();
  };
  return {
    get: async (name) => (await ask({ op: 'get', key: name })).value ?? null,
    put: async (name, value) => void (await ask({ op: 'set', key: name, value })),
    delete: async (name) => void (await ask({ op: 'set', key: name, value: null })),
  };
}

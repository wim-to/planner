// Shared by the tests: the storage of a Durable Object and the WRITER binding, in memory.

import { AccountWriter } from './writer.js';

/** ctx.storage as Cloudflare gives it: copies in and out, keys in order, one alarm. */
export function memoryStorage() {
  const map = new Map();
  let alarm = null;
  return {
    map,
    get alarmAt() {
      return alarm;
    },
    get: async (key) => (map.has(key) ? structuredClone(map.get(key)) : undefined),
    put: async (key, value) => void map.set(key, structuredClone(value)),
    delete: async (key) => map.delete(key),
    list: async () => new Map([...map].sort(([a], [b]) => (a < b ? -1 : 1)).map(([k, v]) => [k, structuredClone(v)])),
    getAlarm: async () => alarm,
    setAlarm: async (time) => void (alarm = Number(time)),
    /** Runs the alarm as Cloudflare does: it is no longer set while it runs. */
    async fire(writer) {
      alarm = null;
      await writer.alarm();
    },
  };
}

/** The WRITER binding: one AccountWriter per name, as Cloudflare keeps one object per id. */
export function memoryWriters(env, options = {}) {
  const made = new Map();
  const storages = new Map();
  return {
    made,
    storages,
    idFromName: (name) => name,
    get: (id) => {
      if (!storages.has(id)) storages.set(id, memoryStorage());
      if (!made.has(id)) made.set(id, new AccountWriter({ storage: storages.get(id) }, env, options));
      return { fetch: (url, init) => made.get(id).fetch(new Request(url, init)) };
    },
    /** Cloudflare puts every object to sleep: only what is in storage is left. */
    restart: () => made.clear(),
  };
}

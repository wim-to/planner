// Where one Google account's settings, planning and sign-ins are kept: the storage of that account's
// Durable Object (writer.js). It always answers with the last thing saved, everywhere in the world;
// Workers KV, where all of this lived before, can keep answering with an older version for a minute.
//
// AccountStore looks like Workers KV (get, put, delete), so the code that keeps documents and
// sign-ins is the same with and without it. Per key:
//   - The first read takes what Workers KV holds over (`imported`). For IMPORT_MS after that KV is
//     read again: at the moment of the change it may still have shown an older version, or a worker
//     from before this file may still have been saving. Something saved here always wins.
//   - Every change is also written to Workers KV, as a copy nobody reads: going back to an older
//     version of this worker then loses nothing. A copy that failed is written later (`owed`).
//   - A deleted key leaves a mark for DELETED_MS, so KV's old copy isn't taken over again.
// Going back to an older worker and then forward again: raise GENERATION, or the changes saved in
// between (in KV) are not seen.

const OWN = /^(u|tk|tki|tkr|tko|gtt):/;
/** The keys this storage holds; every other key goes to Workers KV as it is (shared lists such as `nw:`). */
export const isAccountKey = (key) => typeof key === 'string' && OWN.test(key);

export const GENERATION = 1;
export const IMPORT_MS = 10 * 60 * 1000;
export const DELETED_MS = 24 * 60 * 60 * 1000;
const OWED_MS = 60 * 1000;

export class AccountStore {
  /** `storage`: the Durable Object's. `kv`: the KV namespace. */
  constructor(storage, kv, clock = Date.now) {
    this.storage = storage;
    this.kv = kv;
    this.clock = clock;
  }

  async record(key) {
    const record = await this.storage.get(key);
    return record && record.gen === GENERATION ? record : null;
  }

  async read(key) {
    const known = await this.record(key);
    if (known && !(known.imported && this.clock() - known.at < IMPORT_MS)) return known;
    let value;
    try {
      value = await this.kv.get(key);
    } catch (error) {
      // Thrown on, never read as "nothing there"; with a copy here that one does.
      if (known) return known;
      throw error;
    }
    // Saved or deleted here while KV was answering: that is newer.
    const now = await this.record(key);
    if (now && !now.imported) return now;
    if (value == null || (now && now.value === value)) return now;
    const record = { gen: GENERATION, value, at: now ? now.at : this.clock(), imported: true };
    await this.storage.put(key, record);
    return record;
  }

  async get(key, type) {
    if (!isAccountKey(key)) return this.kv.get(key, type);
    const record = await this.read(key);
    if (!record || record.value == null || (record.expires && record.expires <= this.clock())) return null;
    return type === 'json' ? JSON.parse(record.value) : record.value;
  }

  async put(key, value, options = {}) {
    if (!isAccountKey(key)) return this.kv.put(key, value, options);
    const record = { gen: GENERATION, value, at: this.clock() };
    if (options.expirationTtl) record.expires = record.at + options.expirationTtl * 1000;
    await this.storage.put(key, record);
    if (record.expires) await this.wakeAt(record.expires);
    await this.copy(key, record);
  }

  async delete(key) {
    if (!isAccountKey(key)) return this.kv.delete(key);
    const record = { gen: GENERATION, value: null, at: this.clock() };
    await this.storage.put(key, record);
    await this.wakeAt(record.at + DELETED_MS);
    await this.copy(key, record);
  }

  /** Brings Workers KV up to date with a record; false when that has to be tried again later. */
  async copy(key, record) {
    try {
      if (record.value == null) await this.kv.delete(key);
      else if (record.expires) {
        // KV takes no time to live under a minute.
        const left = Math.ceil((record.expires - this.clock()) / 1000);
        if (left > 60) await this.kv.put(key, record.value, { expirationTtl: left });
      } else await this.kv.put(key, record.value);
      return true;
    } catch {
      const now = await this.record(key);
      if (now && now.at === record.at && now.value === record.value && !now.owed) await this.storage.put(key, { ...now, owed: true });
      await this.wakeAt(this.clock() + OWED_MS);
      return false;
    }
  }

  async wakeAt(time) {
    const set = await this.storage.getAlarm();
    if (set == null || set > time) await this.storage.setAlarm(time);
  }

  /** The alarm: writes the copies still owed and clears deleted and expired keys. */
  async sweep() {
    const now = this.clock();
    let next = Infinity;
    for (const key of [...(await this.storage.list()).keys()]) {
      const record = await this.storage.get(key);
      if (!record) continue;
      if (record.owed && (await this.copy(key, record))) {
        const current = await this.storage.get(key);
        if (current && current.owed && current.at === record.at) {
          const { owed: _owed, ...rest } = current;
          await this.storage.put(key, rest);
        } else if (current && current.at !== record.at) {
          // Saved or deleted meanwhile: this older copy may have reached KV last, so it is written again.
          await this.storage.put(key, { ...current, owed: true });
          next = Math.min(next, now + OWED_MS);
          continue;
        }
      } else if (record.owed) {
        next = Math.min(next, now + OWED_MS);
        continue;
      }
      const until = record.value == null ? record.at + DELETED_MS : record.expires || Infinity;
      if (until > now) {
        next = Math.min(next, until);
        continue;
      }
      // The mark of a deleted key goes only once KV's copy is surely gone: the object may have
      // stopped between the two, and the old copy would be read as the account's again.
      if (record.value == null && !(await this.copy(key, record))) {
        next = Math.min(next, now + OWED_MS);
        continue;
      }
      const current = await this.storage.get(key);
      if (current && current.at === record.at) await this.storage.delete(key);
    }
    if (next < Infinity) await this.wakeAt(next);
  }
}

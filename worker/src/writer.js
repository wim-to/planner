// The Durable Object of one Google account (binding WRITER, one per account): it keeps the account's
// settings, planning and sign-ins in its own storage (accountstore.js) and lets changes in one at a
// time. So every device gets the version saved last, two devices saving at once can't overwrite each
// other, and two devices renewing the same sign-in can't use up each other's refresh token.
//
// It answers only the rest of this worker (writerclient.js), one JSON message per request:
//   {key, data, base, now}        a save of a document (sync.js, saveDoc)
//   {erase: [key]}                deletes documents
//   {op: 'get', key}              -> {value}
//   {op: 'set', key, value}       value null: deletes
//   {op: 'tokens', sub, ...}      a request for the sign-ins (tokens.js, tokensRoute)
//   {op: 'places', sub}           -> 200, or 429 after PLACES_PER_MINUTE in this minute or PLACES_PER_DAY today (counted in memory, never kept)
//   {op: 'serviceAccounts' | 'serviceToken' | 'removeTokens', sub, ...}  the same functions of tokens.js

import { AccountStore, isAccountKey } from './accountstore.js';
import { saveDoc } from './sync.js';
import { removeAllTokens, serviceAccounts, serviceToken, tokensRoute } from './tokens.js';
import { isTimeout, withTimeout } from './timeout.js';
import { WRITER_HEADER, WRITER_VERSION } from './writerclient.js';

const json = (status, body) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } });

/** More than anyone types: the place suggestions one account may ask per minute. */
export const PLACES_PER_MINUTE = 100;
/** And per day, so one account can't run up the bill of the Maps key. */
export const PLACES_PER_DAY = 2000;

export class AccountWriter {
  /** Cloudflare passes `ctx` and `env`; the rest is for the tests. */
  constructor(ctx, env, { fetchImpl = withTimeout(fetch), wait, clock = Date.now } = {}) {
    this.store = new AccountStore(ctx.storage, env.SYNC, clock);
    this.fetchImpl = fetchImpl;
    this.wait = wait;
    this.queues = new Map();
    this.places = { minute: 0, count: 0, day: 0, today: 0 };
    // What the rest of the worker's code sees: this storage in place of KV, and no writer to ask.
    this.env = { ...env, SYNC: this.store, WRITER: undefined, lock: (name, work) => this.lock(name, work) };
  }

  /** One piece of work at a time per name (the documents, or one service's sign-ins). */
  lock(name, work) {
    const run = (this.queues.get(name) || Promise.resolve()).then(work);
    this.queues.set(
      name,
      run.catch(() => {}),
    );
    return run;
  }

  async answer(message) {
    const { op, key, sub } = message;
    if (Array.isArray(message.erase)) {
      if (!message.erase.every(isAccountKey)) return null;
      await this.lock('docs', async () => {
        for (const name of message.erase) await this.store.delete(name);
      });
      return json(200, {});
    }
    if (!op) {
      if (!isAccountKey(key) || !message.data || typeof message.data !== 'object') return null;
      const result = await this.lock('docs', () => saveDoc(this.env, key, message.data, Number(message.base) || 0, Number(message.now) || this.store.clock()));
      return json(result.status, result.body);
    }
    if (op === 'get') return isAccountKey(key) ? json(200, { value: await this.store.get(key) }) : null;
    if (op === 'set') {
      if (!isAccountKey(key) || !(message.value === null || typeof message.value === 'string')) return null;
      if (message.value === null) await this.store.delete(key);
      else await this.store.put(key, message.value);
      return json(200, {});
    }
    if (typeof sub !== 'string' || !sub) return null;
    if (op === 'places') {
      const minute = Math.floor(this.store.clock() / 60_000);
      const day = Math.floor(minute / 1440);
      if (this.places.minute !== minute) Object.assign(this.places, { minute, count: 0 });
      if (this.places.day !== day) Object.assign(this.places, { day, today: 0 });
      this.places.count += 1;
      this.places.today += 1;
      return this.places.count > PLACES_PER_MINUTE || this.places.today > PLACES_PER_DAY ? json(429, { error: 'busy' }) : json(200, {});
    }
    if (op === 'tokens') return tokensRoute(this.env, sub, message, this.fetchImpl, message.now, this.wait);
    if (op === 'serviceAccounts') return json(200, { accounts: await serviceAccounts(this.env, sub, message.service) });
    if (op === 'serviceToken') return json(200, { token: await serviceToken(this.env, sub, message.service, message.acct, this.fetchImpl, message.now, this.wait) });
    if (op === 'removeTokens') {
      await removeAllTokens(this.env, sub);
      return json(200, {});
    }
    return null;
  }

  async fetch(request) {
    let answer;
    try {
      const message = await request.json().catch(() => null);
      answer = (message && typeof message === 'object' && (await this.answer(message))) || json(400, { error: 'invalid_request' });
    } catch (error) {
      answer = isTimeout(error) ? json(504, { error: 'timeout' }) : json(500, { error: 'storage_error' });
    }
    answer.headers.set(WRITER_HEADER, WRITER_VERSION);
    return answer;
  }

  async alarm() {
    await this.store.sweep();
  }
}

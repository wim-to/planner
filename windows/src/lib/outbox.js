// Offline writes (spec section 6, "Offline"): a write to Google Calendar, Google Tasks, Notion or
// ClickUp that gets no answer is kept in a queue on this device and sent again later, in order.
// The app goes on with an answer made up from the request (a new item gets a temporary id), so it
// works the same offline. Android: data/model/Outbox.kt with the same rules.
//
// Rules (the same on every platform):
// - Only writes to items are queued: create, change and delete of events, tasks and pages. Reads,
//   searches, queries and everything else go straight to the service.
// - While an account of a service has queued writes, new writes with that account join the queue,
//   so the order is kept.
// - A change to an item that waits in the queue is merged into the waiting write (a change of an
//   item created offline goes into its create; deleting it drops both).
// - Sending again: before a queued change or delete, the item is read. When it was changed
//   elsewhere after the change was made here, the other change wins (last change wins) and the
//   user is told; a gone item drops the change. A new item's real id replaces its temporary id in
//   the writes behind it and in the app (onRemap).
// - No answer, 401, 429, Google's "rate limit exceeded" (a 403) or a server error keeps the write
//   for the next try: that account of that service waits, every other account goes on. Any other
//   refusal drops it and the user is told, and so does a write for an account that is no longer
//   connected on this device.

const TEMP = 'local-';
export const isTempId = (id) => typeof id === 'string' && id.startsWith(TEMP);

const ENDPOINTS = [
  { service: 'google', method: 'POST', rx: /^calendars\/([^/]+)\/events$/, action: 'create', idFrom: 'body' },
  { service: 'google', method: 'PATCH', rx: /^calendars\/([^/]+)\/events\/([^/]+)$/, action: 'update', stamp: 'updated' },
  { service: 'google', method: 'DELETE', rx: /^calendars\/([^/]+)\/events\/([^/]+)$/, action: 'delete', stamp: 'updated' },
  { service: 'google', method: 'POST', rx: /^calendars\/([^/]+)\/events\/([^/]+)\/move$/, action: 'move', stamp: 'updated' },
  { service: 'gtasks', method: 'POST', rx: /^lists\/([^/]+)\/tasks$/, action: 'create' },
  { service: 'gtasks', method: 'PATCH', rx: /^lists\/([^/]+)\/tasks\/([^/]+)$/, action: 'update', stamp: 'updated' },
  { service: 'gtasks', method: 'DELETE', rx: /^lists\/([^/]+)\/tasks\/([^/]+)$/, action: 'delete', stamp: 'updated' },
  { service: 'notion', method: 'POST', rx: /^pages$/, action: 'create' },
  { service: 'notion', method: 'PATCH', rx: /^pages\/([^/]+)$/, action: 'update', stamp: 'last_edited_time' },
  { service: 'clickup', method: 'POST', rx: /^list\/([^/]+)\/task$/, action: 'create' },
  { service: 'clickup', method: 'PUT', rx: /^task\/([^/]+)$/, action: 'update', stamp: 'date_updated' },
];

const dec = (s) => {
  try {
    return decodeURIComponent(s);
  } catch {
    return s;
  }
};

/**
 * What a request does to which item, or null when it is not queued: {action, target, check, stamp}.
 * `target` is the item's id; `check` the path that reads the item before a change is sent again.
 */
export function describe(service, req) {
  const method = (req.method || 'GET').toUpperCase();
  const path = String(req.path || '');
  for (const e of ENDPOINTS) {
    if (e.service !== service || e.method !== method) continue;
    const m = path.match(e.rx);
    if (!m) continue;
    if (e.action === 'create') return { action: 'create', target: e.idFrom === 'body' ? (req.body && req.body.id) || null : null, check: null, stamp: null };
    const target = dec(m[m.length - 1]);
    const archive = service === 'notion' && req.body && req.body.archived === true;
    const check = e.action === 'move' ? path.replace(/\/move$/, '') : path;
    return { action: archive ? 'delete' : e.action, target, check, stamp: e.stamp };
  }
  return null;
}

/** A new Google event id (base32hex, as Google allows ids chosen by the app): an offline insert sent twice stays one event. */
/**
 * The queued create `req` of the Google event `id` as a patch of that event: every field the
 * create holds (the changes merged into it too), with its own query (sendUpdates).
 */
export function existingEventPatch(req, id) {
  const { id: bodyId, ...body } = req.body || {};
  const eventId = id || bodyId || '';
  return { ...req, method: 'PATCH', path: `${req.path.replace(/\/+$/, '')}/${encodeURIComponent(eventId)}`, body };
}

export function newEventId(random = Math.random) {
  const chars = '0123456789abcdefghijklmnopqrstuv';
  let id = '';
  for (let i = 0; i < 26; i++) id += chars[Math.floor(random() * 32)];
  return id;
}

/** A Notion property as written (title: [{text}]) in the form Notion reads it back (with plain_text and type). */
export function readProperty(value) {
  if (!value || typeof value !== 'object') return value;
  const type = Object.keys(value).find((k) => k !== 'type' && k !== 'id');
  if (!type) return value;
  const rich = (arr) => (Array.isArray(arr) ? arr.map((r) => ({ type: 'text', ...r, plain_text: r.plain_text ?? r.text?.content ?? '' })) : arr);
  const v = type === 'title' || type === 'rich_text' ? rich(value[type]) : value[type];
  return { type, [type]: v };
}
export const readProperties = (props) => Object.fromEntries(Object.entries(props || {}).map(([k, v]) => [k, readProperty(v)]));

/** The answer the app gets for a queued write. `current` is the item as this device knows it (raw), or null. */
export function optimisticAnswer(service, req, d, { tempId, current, now }) {
  const body = req.body || {};
  const iso = new Date(now).toISOString();
  if (d.action === 'delete' && service !== 'notion') return null;
  if (service === 'google') {
    if (d.action === 'create') return { status: 'confirmed', organizer: { self: true }, htmlLink: '', ...body, id: body.id, updated: iso };
    return { ...mergeBodies(current, d.action === 'move' ? {} : body), id: d.target, updated: iso };
  }
  if (service === 'notion') {
    if (d.action === 'create') return { object: 'page', id: tempId, url: '', archived: false, parent: body.parent, created_time: iso, last_edited_time: iso, properties: readProperties(body.properties) };
    const cur = current || {};
    return { object: 'page', ...cur, id: d.target, archived: body.archived ?? cur.archived ?? false, last_edited_time: iso, properties: { ...(cur.properties || {}), ...readProperties(body.properties) } };
  }
  if (d.action === 'create') return { ...body, id: tempId };
  return { ...(current || {}), ...body, id: d.target };
}

/** Two queued bodies for the same item as one: the later wins per field (Notion: per property). */
export function mergeBodies(a, b) {
  const out = { ...(a || {}), ...(b || {}) };
  if ((a && a.properties) || (b && b.properties)) out.properties = { ...((a && a.properties) || {}), ...((b && b.properties) || {}) };
  // Google merges a patch's extendedProperties key by key (an event's Planner project and colour).
  const ext = (x) => (x && x.extendedProperties) || null;
  if (ext(a) && ext(b)) {
    out.extendedProperties = { ...ext(a), ...ext(b) };
    for (const k of ['private', 'shared']) if (ext(a)[k] || ext(b)[k]) out.extendedProperties[k] = { ...(ext(a)[k] || {}), ...(ext(b)[k] || {}) };
  }
  return out;
}

const STAMPS = { google: 'updated', gtasks: 'updated', notion: 'last_edited_time', clickup: 'date_updated' };

const STAMP_MS = (service, raw) => {
  if (raw == null || raw === '') return null;
  const n = typeof raw === 'number' || /^\d+$/.test(String(raw)) ? Number(raw) : Date.parse(raw);
  return Number.isFinite(n) ? n : null;
};

/**
 * True when the item changed elsewhere after `since` (ms). Notion keeps the edit time to the
 * minute, so there only a later minute counts.
 */
export function changedAfter(service, stamp, since) {
  if (stamp == null || since == null) return false;
  if (service === 'notion') return Math.floor(stamp / 60000) > Math.floor(since / 60000);
  return stamp > since;
}

const GOOGLE_SERVICES = ['google', 'gtasks'];
const RATE_REASONS = ['rateLimitExceeded', 'userRateLimitExceeded'];

/** Google answers "too many calls" with a 403 whose reason says so. */
export function isGoogleRateLimit(service, status, data) {
  if (!GOOGLE_SERVICES.includes(service) || status !== 403) return false;
  const errors = data && data.error && Array.isArray(data.error.errors) ? data.error.errors : [];
  return errors.some((e) => e && RATE_REASONS.includes(e.reason));
}

/** No answer, a refused sign-in, too many calls or a server error: try again later. */
export const isTransient = (status, service, data) => status === 0 || status === 401 || status === 408 || status === 429 || status >= 500 || isGoogleRateLimit(service, status, data);

/** The account a request is made with: the main Google account, or account "0", when none is named. */
export const accountOf = (service, req) => {
  const acct = req && req.acct;
  if (GOOGLE_SERVICES.includes(service)) return acct == null ? 'main' : acct;
  return acct == null ? '0' : acct;
};

/** The queue a write waits in: one per account of a service, so one account that fails never holds up another. */
export const queueKey = (service, req) => `${service}:${accountOf(service, req)}`;

/**
 * True when the account of a queued write is still on this device (`accounts`: the platform's
 * accounts() answer). An expired account counts: it can be connected again. Without account
 * lists nothing is known, so the write stays.
 */
export function accountKnown(accounts, service, acct) {
  const name = GOOGLE_SERVICES.includes(service) ? 'google' : service;
  if (name === 'google' && acct === 'main') return true;
  const list = accounts && accounts.list && accounts.list[name];
  if (!Array.isArray(list)) return true;
  return list.some((a) => a && a.acct === acct);
}

// Longer than a write with its check can take (lib/timeoutFetch.js), so a window that closed halfway doesn't hold it for long.
const SENDING_MS = 2 * 60000;

const replaceIn = (value, from, to) => (value == null ? value : JSON.parse(JSON.stringify(value).split(from).join(to)));

const errorOf = (data) => (data && (data.error?.message || data.message || data.err || (typeof data.error === 'string' ? data.error : null))) || null;

/**
 * The queue. `send(service, req)` is the platform door ({status, data}); `current(service, d)`
 * gives the item as the app has it (raw, for the made-up answer) and `label(service, req, d)` a
 * name for messages. `onChange(count)` after every change of the queue, `onRemap(tempId,
 * realId, service, data)` when an item made offline got its real id. `accountExists(service,
 * acct)` says whether a write's account is still on this device (see accountKnown).
 */
export function createOutbox({ storage, key = 'planner.outbox', send, current = () => null, label = () => '', onChange = () => {}, onRemap = () => {}, accountExists = () => true, alone = (_name, fn) => fn(), now = Date.now, random = Math.random }) {
  // `k` names a write: the same one in every window that shares this storage (two tabs, the mini
  // timer). Writes kept before `k` existed are named after their number.
  const read = () => {
    const s = storage.get(key);
    return { ops: (Array.isArray(s && s.ops) ? s.ops : []).map((o) => (o.k ? o : { ...o, k: `n${o.n}` })), written: { ...(s && s.written) }, ...(s && s.sending ? { sending: s.sending } : {}) };
  };
  let state = read();
  // The storage is full or blocked: from then on only this window's memory counts.
  let memoryOnly = false;
  /** Takes the queue as another window left it; every change starts with it, so none is overwritten. */
  const load = () => {
    if (memoryOnly) return;
    const before = state.ops.length;
    state = read();
    // Another window sent or added writes: the number shown here follows.
    if (state.ops.length !== before) onChange(state.ops.length);
  };
  let seq = state.ops.reduce((m, o) => Math.max(m, o.n || 0), 0);
  let flushing = null;
  // The write being sent right now, by its name: nothing is merged into it. `state.sending` tells
  // the other windows, for as long as a request can take.
  let inflight = null;
  const isSending = (o) => o.k === inflight || (!!state.sending && state.sending.k === o.k && Math.abs(now() - state.sending.at) < SENDING_MS);
  const save = () => {
    if (!state.ops.length) {
      state.written = {};
      delete state.sending;
    }
    if (storage.set(key, state.ops.length ? state : null) === false) memoryOnly = true;
    onChange(state.ops.length);
  };
  const tempId = () => `${TEMP}${Date.now().toString(36)}${Math.floor(random() * 1e9).toString(36)}`;
  const sameTarget = (op, service, target) => op.service === service && target != null && (op.d.target === target || op.temp === target);

  function enqueue(service, req, d) {
    load();
    const at = now();
    const cur = d.target ? current(service, d) : null;
    const name = label(service, req, d) || '';
    let temp = null;
    if (d.action === 'create' && !d.target) temp = tempId();
    const answer = optimisticAnswer(service, req, d, { tempId: temp, current: cur, now: at });
    // The last queued write for the same item: merge into it where possible.
    const idx = d.target == null ? -1 : state.ops.findLastIndex((o) => sameTarget(o, service, d.target));
    const last = idx === -1 || isSending(state.ops[idx]) ? null : state.ops[idx];
    if (last && last.d.action === 'create') {
      if (d.action === 'delete') {
        state.ops = state.ops.filter((o) => isSending(o) || !sameTarget(o, service, d.target));
        save();
        return { status: 200, data: answer, queued: true };
      }
      const merged = { ...last, at, req: { ...last.req, body: mergeBodies(last.req.body, d.action === 'move' ? {} : req.body) } };
      // Moving an event that is not sent yet: create it in the other calendar.
      if (d.action === 'move' && req.query && req.query.destination) merged.req.path = `calendars/${encodeURIComponent(req.query.destination)}/events`;
      if (service === 'notion' && req.body && 'archived' in req.body) delete merged.req.body.archived;
      state.ops[idx] = merged;
      save();
      return { status: 200, data: answer, queued: true };
    }
    if (last && d.action === 'update' && last.d.action === 'update' && last.req.method === req.method && last.req.path === req.path && JSON.stringify(last.req.query || {}) === JSON.stringify(req.query || {})) {
      state.ops[idx] = { ...last, at, label: name || last.label, req: { ...last.req, body: mergeBodies(last.req.body, req.body) } };
      save();
      return { status: 200, data: answer, queued: true };
    }
    // A create holds the whole event: changes to it that still wait add nothing (Undo of a delete).
    if (d.action === 'create' && d.target) state.ops = state.ops.filter((o) => isSending(o) || o.d.action !== 'update' || !sameTarget(o, service, d.target));
    seq += 1;
    state.ops.push({ k: `${at.toString(36)}${Math.floor(random() * 1e9).toString(36)}`, n: seq, service, req, d, at, temp, label: name });
    save();
    return { status: 200, data: answer, queued: true };
  }

  const pending = (service) => (service ? state.ops.filter((o) => o.service === service).length : state.ops.length);

  async function request(service, req) {
    let d = describe(service, req);
    if (!d) return send(service, req);
    // A new Google event gets its id here, so sending it twice never makes two events.
    if (service === 'google' && d.action === 'create' && !d.target) {
      req = { ...req, body: { ...(req.body || {}), id: newEventId(random) } };
      d = { ...d, target: req.body.id };
    }
    const queue = queueKey(service, req);
    load();
    if (state.ops.some((o) => queueKey(o.service, o.req) === queue)) return enqueue(service, req, d);
    const res = await send(service, req);
    if (res && res.status === 0) return enqueue(service, req, d);
    return res;
  }

  /** Takes a write out of the queue; a create that will never be sent takes the writes for its item along. */
  function drop(op, withDependents) {
    load();
    state.ops = state.ops.filter((o) => o.k !== op.k && !(withDependents && op.temp && JSON.stringify(o.req).includes(op.temp)));
  }

  async function replay() {
    const report = { sent: 0, conflicts: [], gone: [], failed: [] };
    const blocked = new Set();
    const done = new Set();
    let next;
    const ask = () => {
      load();
      return state.ops.find((o) => !done.has(o.k) && !blocked.has(queueKey(o.service, o.req)));
    };
    // Writes queued while this runs are sent in the same run.
    while ((next = ask())) {
      const op = next;
      done.add(op.k);
      inflight = op.k;
      state.sending = { k: op.k, at: now() };
      save();
      try {
        await replayOne(op, report, blocked);
      } finally {
        inflight = null;
      }
    }
    if (state.sending) {
      delete state.sending;
      save();
    }
    report.remaining = state.ops.length;
    return report;
  }

  async function replayOne(op, report, blocked) {
    const { d } = op;
    const queue = queueKey(op.service, op.req);
    if (!accountExists(op.service, accountOf(op.service, op.req))) {
      drop(op, true);
      save();
      report.failed.push({ service: op.service, label: op.label, error: null, accountGone: true });
      return;
    }
    if (d.check && !isTempId(d.target)) {
      const res = await send(op.service, { path: d.check, ...(op.req.acct ? { acct: op.req.acct } : {}) });
      if (isTransient(res.status, op.service, res.data)) {
        blocked.add(queue);
        return;
      }
      if (res.status === 404 || res.status === 410) {
        drop(op, false);
        save();
        if (d.action !== 'delete') report.gone.push({ service: op.service, label: op.label });
        return;
      }
      if (res.status >= 200 && res.status < 300) {
        const stamp = STAMP_MS(op.service, res.data && res.data[d.stamp]);
        const own = state.written[`${op.service}:${d.target}`];
        if (changedAfter(op.service, stamp, Math.max(op.at, own || 0))) {
          drop(op, false);
          save();
          report.conflicts.push({ service: op.service, label: op.label || (res.data && (res.data.summary || res.data.name || res.data.title)) || '' });
          return;
        }
      }
    }
    let res = await send(op.service, op.req);
    // A Google event already made (409): the first try reached Google but its answer was lost.
    // Changes made since then were merged into this create, so they still have to be written:
    // they go to the event as a patch (Wim, 2026-12-07: an event moved to 19:40 stayed at 20:00).
    const made = op.service === 'google' && d.action === 'create' && res.status === 409;
    if (made) res = await send(op.service, existingEventPatch(op.req, d.target));
    if (isTransient(res.status, op.service, res.data)) {
      blocked.add(queue);
      return;
    }
    if (made && (res.status === 404 || res.status === 410)) {
      // Deleted in Google meanwhile.
      drop(op, true);
      save();
      report.gone.push({ service: op.service, label: op.label });
      return;
    }
    const ok = (res.status >= 200 && res.status < 300) || (d.action === 'delete' && (res.status === 404 || res.status === 410));
    drop(op, !ok);
    if (!ok) {
      save();
      report.failed.push({ service: op.service, label: op.label, error: errorOf(res.data) || `HTTP ${res.status}` });
      return;
    }
    report.sent += 1;
    const data = res.data || {};
    const realId = d.action === 'create' ? data.id || d.target : d.target;
    if (op.temp && realId && realId !== op.temp) {
      state.ops = state.ops.map((o) => {
        if (!JSON.stringify(o).includes(op.temp)) return o;
        const req = replaceIn(o.req, op.temp, realId);
        const nd = describe(o.service, req) || o.d;
        return { ...o, req, d: { ...nd, target: nd.target ?? o.d.target } };
      });
      onRemap(op.temp, realId, op.service, data);
    }
    const stamp = STAMP_MS(op.service, data[STAMPS[op.service]]);
    if (realId) state.written[`${op.service}:${realId}`] = Math.max(stamp || 0, now());
    save();
  }

  const nothing = () => ({ sent: 0, conflicts: [], gone: [], failed: [], remaining: state.ops.length });

  /** Sends the queue again; one run at a time, also with several windows open (`alone`). Returns {sent, conflicts, gone, failed, remaining}. */
  function flush() {
    load();
    if (!state.ops.length) return Promise.resolve(nothing());
    if (!flushing) flushing = Promise.resolve(alone('planner.outbox', replay, nothing())).finally(() => (flushing = null));
    return flushing;
  }

  /** The items with a queued write for a service: id → 'create' | 'update' | 'delete' (the last one). */
  function targets(service) {
    load();
    const m = new Map();
    for (const o of state.ops) if (o.service === service) m.set(o.d.target ?? o.temp, o.d.action === 'move' ? 'update' : o.d.action);
    return m;
  }

  /** Empties the queue without sending (main sign-out: the writes belong to the account that left). */
  function clear() {
    state = { ops: [], written: {} };
    save();
  }

  return { request, flush, pending, targets, clear, count: () => (load(), state.ops.length), list: () => state.ops.map((o) => ({ ...o })), flushing: () => !!flushing };
}

/** A copy of `value` with every `from` in its strings replaced by `to` (dates and other objects kept as they are). */
export function replaceId(value, from, to) {
  if (typeof value === 'string') return value.includes(from) ? value.split(from).join(to) : value;
  if (Array.isArray(value)) return value.map((v) => replaceId(v, from, to));
  if (value && typeof value === 'object' && Object.getPrototypeOf(value) === Object.prototype) {
    return Object.fromEntries(Object.entries(value).map(([k, v]) => [replaceId(k, from, to), replaceId(v, from, to)]));
  }
  return value;
}

/**
 * Loaded items with the local version of every item that has a queued write (`targets`, see
 * outbox.targets): a refresh never undoes a change that waits to be sent. `idOf` gives an item's id.
 */
export function overlay(loaded, local, targets, idOf = (x) => x.id) {
  if (!targets || !targets.size) return loaded;
  const kept = loaded.filter((x) => !targets.has(idOf(x)));
  const mine = local.filter((x) => targets.has(idOf(x)) && targets.get(idOf(x)) !== 'delete');
  return [...kept, ...mine];
}

/** Data for the offline copy in JSON: dates become {$d: ms}. */
export function packDates(value) {
  if (value instanceof Date) return { $d: value.getTime() };
  if (Array.isArray(value)) return value.map(packDates);
  if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, packDates(v)]));
  return value;
}
export function unpackDates(value) {
  if (Array.isArray(value)) return value.map(unpackDates);
  if (value && typeof value === 'object') {
    if (typeof value.$d === 'number' && Object.keys(value).length === 1) return new Date(value.$d);
    return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, unpackDates(v)]));
  }
  return value;
}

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
// - A create whose answer was lost (`tried`) may have reached the service. Notion, ClickUp and
//   Google Tasks give no way to send it twice safely, so the item is looked for first and used
//   when it is there; deleting such an item offline deletes the one that was made after all.
// - Writes to one item that are sent straight away go one after another, so an older one that gets
//   no answer never ends up over a newer one.
import { SESSION_ENDED } from './sessionGate.js';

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

/**
 * The queued create `req` of the Google event `id` as a patch of that event: every field the
 * create holds (the changes merged into it too), with its own query (sendUpdates).
 */
export function existingEventPatch(req, id) {
  const { id: bodyId, ...body } = req.body || {};
  const eventId = id || bodyId || '';
  return { ...req, method: 'PATCH', path: `${req.path.replace(/\/+$/, '')}/${encodeURIComponent(eventId)}`, body };
}

/** A new Google event id (base32hex, as Google allows ids chosen by the app): an offline insert sent twice stays one event. */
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
 * lists, or while the main Google sign-in is out, nothing is known, so the write stays (signing out
 * of the main account empties the queue itself).
 */
export function accountKnown(accounts, service, acct) {
  const name = GOOGLE_SERVICES.includes(service) ? 'google' : service;
  if (name === 'google' && acct === 'main') return true;
  // The main sign-in expired: the lists are empty until it is back, which says nothing about them.
  if (accounts && accounts.google && accounts.google.connected === false) return true;
  const list = accounts && accounts.list && accounts.list[name];
  if (!Array.isArray(list)) return true;
  return list.some((a) => a && a.acct === acct);
}

/** No answer: also when the Planner server gave up waiting for the service (docs/architecture.md, "Time limits"). */
const isNoAnswer = (res) => !!res && (res.status === 0 || (res.status === 504 && !!res.data && res.data.error === 'timeout'));

/** An answer that leaves open whether the write was done; a refused sign-in or "too many calls" means it was not. */
const isUnknown = (status) => status === 0 || status === 408 || status >= 500;

// The item of a create whose answer was lost is looked for among the items made around that try:
// this much earlier (this device's clock may be ahead) and later (behind, or a slow service).
const LOOK_BEFORE_MS = 2 * 60000;
const LOOK_AFTER_MS = 5 * 60000;
// A service needs a moment before a new item shows up in its lists.
const SETTLE_MS = 5000;
const LOOK_PAGES = 5;
// Temporary ids remembered with their real one.
const IDS_MAX = 50;

/** The request that lists the items made around `at`, where a create `req` may have landed; null when there is no such list. */
export function lookupRequest(service, req, at) {
  const from = at - LOOK_BEFORE_MS;
  const to = at + LOOK_AFTER_MS;
  const acct = req.acct ? { acct: req.acct } : {};
  if (service === 'notion') {
    const db = req.body && req.body.parent && req.body.parent.database_id;
    if (!db) return null;
    const created = (op, ms) => ({ timestamp: 'created_time', created_time: { [op]: new Date(ms).toISOString() } });
    return { method: 'POST', path: `databases/${db}/query`, body: { filter: { and: [created('on_or_after', from), created('on_or_before', to)] }, page_size: 100 }, ...acct };
  }
  if (service === 'clickup') return { path: req.path, query: { include_closed: true, subtasks: true, date_created_gt: from, date_created_lt: to, page: 0 }, ...acct };
  if (service === 'gtasks') return { path: req.path, query: { updatedMin: new Date(from).toISOString(), showCompleted: true, showHidden: true, maxResults: 100 }, ...acct };
  return null;
}

/** The next page of a lookup, or null after the last one. */
function nextLookup(service, req, data) {
  if (service === 'notion') return data.has_more && data.next_cursor ? { ...req, body: { ...req.body, start_cursor: data.next_cursor } } : null;
  if (service === 'clickup') return data.last_page === false ? { ...req, query: { ...req.query, page: req.query.page + 1 } } : null;
  return data.nextPageToken ? { ...req, query: { ...req.query, pageToken: data.nextPageToken } } : null;
}

const plainText = (arr) => (Array.isArray(arr) ? arr.map((x) => x.plain_text ?? x.text?.content ?? '').join('') : '');
const bareId = (id) => String(id ?? '').replace(/-/g, '').toLowerCase();
const sameSet = (a, b) => a.length === b.length && [...a].sort().join('\n') === [...b].sort().join('\n');
const DATE_ONLY = /^\d{4}-\d{2}-\d{2}$/;
/** One moment, however it is written (Notion drops the seconds of a time); a date without a time only equals that same date. */
const sameMoment = (a, b) => (a || null) === (b || null) || (!!a && !!b && !DATE_ONLY.test(a) && !DATE_ONLY.test(b) && Math.abs(Date.parse(a) - Date.parse(b)) < 60000);

/** A Notion property as written against the same property as read. */
function sameProperty(written, readBack) {
  const type = written && typeof written === 'object' ? Object.keys(written).find((k) => k !== 'type' && k !== 'id') : null;
  if (!type) return true;
  if (!readBack || !(type in readBack)) return false;
  const w = written[type];
  const g = readBack[type];
  if (type === 'title' || type === 'rich_text') return plainText(w) === plainText(g);
  if (type === 'date') return sameMoment(w && w.start, g && g.start) && sameMoment(w && w.end, g && g.end);
  if (type === 'select' || type === 'status') return !w === !g && (!w || (w.id ? w.id === g.id : w.name === g.name));
  if (type === 'multi_select') return sameSet((w || []).map((x) => x.name ?? ''), (g || []).map((x) => x.name ?? ''));
  if (type === 'relation' || type === 'people') return sameSet((w || []).map((x) => bareId(x.id)), (g || []).map((x) => bareId(x.id)));
  if (type === 'number' || type === 'checkbox' || type === 'url' || type === 'email' || type === 'phone_number') return (w ?? null) === (g ?? null);
  return true;
}

/**
 * True when `item` (as the service lists it) is what the create `body` made: everything written
 * that reads back the same way must match. Too strict only means an item is made again; too loose
 * would hand a new item's changes to another one.
 */
export function isMadeFrom(service, body, item) {
  const b = body || {};
  if (!item || !item.id) return false;
  if (service === 'notion') return item.archived !== true && item.in_trash !== true && Object.entries(b.properties || {}).every(([k, v]) => sameProperty(v, (item.properties || {})[k]));
  if (service === 'clickup') {
    if (String(b.name ?? '').trim() !== String(item.name ?? '').trim()) return false;
    // ClickUp moves a date without a time to an hour of its own on that day.
    const near = (k) => (b[k] == null) === (item[k] == null || item[k] === '') && (b[k] == null || Math.abs(Number(b[k]) - Number(item[k])) < (b[`${k}_time`] ? 60000 : 24 * 3600000));
    if (!near('due_date') || !near('start_date')) return false;
    return !b.status || String(b.status).toLowerCase() === String(item.status?.status ?? '').toLowerCase();
  }
  if (service === 'gtasks') {
    const day = (x) => (x ? String(x).slice(0, 10) : '');
    return String(b.title ?? '').trim() === String(item.title ?? '').trim() && day(b.due) === day(item.due) && String(b.notes ?? '') === String(item.notes ?? '') && (b.status || 'needsAction') === item.status;
  }
  return false;
}

/** What was merged into a create after the try that made the item: {method, path, body} for the item `id`, or null. */
function laterChanges(service, req, sentBody, id) {
  const now = req.body || {};
  const sent = sentBody || {};
  const diff = (a, b) => Object.fromEntries(Object.entries(a || {}).filter(([k, v]) => JSON.stringify(v) !== JSON.stringify((b || {})[k])));
  const acct = req.acct ? { acct: req.acct } : {};
  if (service === 'notion') {
    const properties = diff(now.properties, sent.properties);
    return Object.keys(properties).length ? { method: 'PATCH', path: `pages/${id}`, body: { properties }, ...acct } : null;
  }
  const body = diff(now, sent);
  if (!Object.keys(body).length) return null;
  return service === 'clickup' ? { method: 'PUT', path: `task/${id}`, body, ...acct } : { method: 'PATCH', path: `${req.path}/${encodeURIComponent(id)}`, body, ...acct };
}

/** The delete of the item `id` that a create `req` made after all. */
function deleteRequest(service, req, id) {
  const acct = req.acct ? { acct: req.acct } : {};
  if (service === 'notion') return { method: 'PATCH', path: `pages/${id}`, body: { archived: true }, ...acct };
  return { method: 'DELETE', path: `${req.path}/${encodeURIComponent(id)}`, ...acct };
}

// Longer than a write with its check can take (lib/timeoutFetch.js), so a window that closed halfway doesn't hold it for long.
const SENDING_MS = 2 * 60000;

const without = (o, ...keys) => Object.fromEntries(Object.entries(o).filter(([k]) => !keys.includes(k)));

const replaceIn = (value, from, to) => (value == null ? value : JSON.parse(JSON.stringify(value).split(from).join(to)));

const errorOf = (data) => (data && (data.error?.message || data.message || data.err || (typeof data.error === 'string' ? data.error : null))) || null;

/**
 * The queue. `send(service, req)` is the platform door ({status, data}); `current(service, d)`
 * gives the item as the app has it (raw, for the made-up answer) and `label(service, req, d)` a
 * name for messages. `onChange(count)` after every change of the queue, `onRemap(tempId,
 * realId, service, data)` when an item made offline got its real id. `accountExists(service,
 * acct)` says whether a write's account is still on this device (see accountKnown).
 */
export function createOutbox({ storage, key = 'planner.outbox', send, current = () => null, label = () => '', onChange = () => {}, onRemap = () => {}, accountExists = () => true, alone = (_name, fn) => fn(), now = Date.now, random = Math.random, pause = (ms) => new Promise((done) => setTimeout(done, ms)) }) {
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
    tellIds();
  };
  let seq = state.ops.reduce((m, o) => Math.max(m, o.n || 0), 0);
  let flushing = null;
  // The write being sent right now, by its name: nothing is merged into it. `state.sending` tells
  // the other windows, for as long as a request can take.
  let inflight = null;
  // Items this window made and got the answer of: never the lost one of another create.
  const known = new Set();
  // The last write per item that was sent straight away, while it runs (see request).
  const turns = new Map();
  // Goes up when the queue is emptied (main sign-out).
  let session = 0;
  // Temporary ids and the real ones they became, in the storage too: another window made the item,
  // this one sent it. `told` are the ones this window passed on (or found when it started).
  const idsKey = `${key}.ids`;
  const readIds = () => storage.get(idsKey) || {};
  let ids = readIds();
  const told = new Set(Object.keys(ids));
  const tellIds = () => {
    ids = { ...ids, ...readIds() };
    for (const [temp, x] of Object.entries(ids)) {
      if (told.has(temp)) continue;
      told.add(temp);
      onRemap(temp, x.id, x.service);
    }
  };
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

  /** `triedAt`: the write was sent then, and nobody knows whether it arrived. */
  function enqueue(service, req, d, triedAt = null) {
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
      if (d.action === 'delete' && last.tried && service !== 'google') {
        // It may exist: it is looked for when the queue is sent, and deleted when it is there.
        state.ops = state.ops.filter((o) => isSending(o) || o.k === last.k || !sameTarget(o, service, d.target)).map((o) => (o.k === last.k ? { ...o, at, deleted: true } : o));
        save();
        return { status: 200, data: answer, queued: true };
      }
      if (d.action === 'delete') {
        state.ops = state.ops.filter((o) => isSending(o) || !sameTarget(o, service, d.target));
        // The event may exist, under the id it got here: the delete is sent then.
        if (last.tried) push(service, req, { ...d, check: null }, at, null, last.label || name);
        save();
        return { status: 200, data: answer, queued: true };
      }
    }
    // An event that may exist already is moved after its create: made again in the other calendar it would be there twice.
    if (last && last.d.action === 'create' && !(d.action === 'move' && last.tried)) {
      const merged = { ...without(last, 'deleted'), at, req: { ...last.req, body: mergeBodies(last.req.body, d.action === 'move' ? {} : req.body) } };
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
    push(service, req, d, at, temp, name, d.action === 'create' && triedAt != null ? { at: triedAt, body: req.body } : null);
    save();
    return { status: 200, data: answer, queued: true };
  }

  function push(service, req, d, at, temp, name, tried = null) {
    seq += 1;
    state.ops.push({ k: `${at.toString(36)}${Math.floor(random() * 1e9).toString(36)}`, n: seq, service, req, d, at, temp, label: name, ...(tried ? { tried } : {}) });
  }

  const pending = (service) => (service ? state.ops.filter((o) => o.service === service).length : state.ops.length);

  /**
   * Sends a write, or keeps it when there is no answer. Writes to one item go one after another:
   * an older one that gets no answer is kept first, and the newer one then comes behind it instead
   * of being undone by it when the queue is sent.
   */
  async function request(service, req) {
    const item = describe(service, req)?.target;
    if (!item) return requestNow(service, req);
    const turn = `${service}:${item}`;
    const before = turns.get(turn);
    const at = session;
    const mine = before
      ? before.catch(() => {}).then(() => {
          if (at !== session) throw new Error(SESSION_ENDED);
          return requestNow(service, req);
        })
      : requestNow(service, req);
    turns.set(turn, mine);
    try {
      return await mine;
    } finally {
      if (turns.get(turn) === mine) turns.delete(turn);
    }
  }

  async function requestNow(service, req) {
    let d = describe(service, req);
    if (!d) return send(service, req);
    // Asked with the temporary id of an item that was sent meanwhile.
    if (isTempId(d.target)) {
      load();
      if (ids[d.target]) {
        req = replaceIn(req, d.target, ids[d.target].id);
        d = describe(service, req);
      }
    }
    // A new Google event gets its id here, so sending it twice never makes two events.
    if (service === 'google' && d.action === 'create' && !d.target) {
      req = { ...req, body: { ...(req.body || {}), id: newEventId(random) } };
      d = { ...d, target: req.body.id };
    }
    const queue = queueKey(service, req);
    load();
    if (state.ops.some((o) => queueKey(o.service, o.req) === queue)) return enqueue(service, req, d);
    const sentAt = now();
    const res = await send(service, req);
    if (isNoAnswer(res)) return enqueue(service, req, d, sentAt);
    if (d.action === 'create' && res && res.data && res.data.id) remember(service, res.data.id);
    return res;
  }

  const remember = (service, id) => {
    known.add(`${service}:${id}`);
    if (known.size > 200) known.delete(known.values().next().value);
  };

  /** Changes a queued write in place: other windows may have merged into it meanwhile. */
  function update(op, change) {
    load();
    state.ops = state.ops.map((o) => (o.k === op.k ? change(o) : o));
    if (state.sending) state.sending = { k: op.k, at: now() };
    save();
    return state.ops.find((o) => o.k === op.k);
  }

  /** The item a create whose answer was lost made after all: {item} (null: it isn't there), or {wait} when that can't be told now. */
  async function findMade(op) {
    const first = lookupRequest(op.service, op.req, op.tried.at);
    if (!first) return { item: null };
    for (let again = false; ; again = true) {
      let req = first;
      for (let page = 0; req && page < LOOK_PAGES; page += 1) {
        const res = await send(op.service, req);
        if (isTransient(res.status, op.service, res.data)) return { wait: true };
        // The list can't be read (no access any more): the create itself gets the service's answer.
        if (res.status < 200 || res.status >= 300) return { item: null };
        const data = res.data || {};
        const item = (data.results || data.tasks || data.items || []).find((x) => !known.has(`${op.service}:${x && x.id}`) && isMadeFrom(op.service, op.tried.body, x));
        if (item) return { item };
        req = nextLookup(op.service, req, data);
      }
      const young = SETTLE_MS - (now() - op.tried.at);
      if (again || young <= 0) return { item: null };
      await pause(Math.min(young, SETTLE_MS));
    }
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
        await replayOne(op, report, blocked, done);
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

  /** The real id of an item made here replaces its temporary one in the waiting writes and in the app. */
  function remap(op, realId, data) {
    if (!op.temp || !realId || realId === op.temp) return;
    state.ops = state.ops.map((o) => {
      if (!JSON.stringify(o).includes(op.temp)) return o;
      const req = replaceIn(o.req, op.temp, realId);
      const nd = describe(o.service, req) || o.d;
      return { ...o, req, d: { ...nd, target: nd.target ?? o.d.target } };
    });
    const list = Object.entries({ ...ids, ...readIds(), [op.temp]: { id: realId, service: op.service } });
    ids = Object.fromEntries(list.slice(-IDS_MAX));
    told.add(op.temp);
    storage.set(idsKey, ids);
    onRemap(op.temp, realId, op.service, data);
  }

  /** The item of `op` exists: what is left of the create is its later changes, or its delete. */
  function adopt(op, item, report, done) {
    load();
    remember(op.service, item.id);
    const mine = state.ops.find((o) => o.k === op.k) || op;
    const req = mine.deleted ? deleteRequest(op.service, mine.req, item.id) : laterChanges(op.service, mine.req, op.tried.body, item.id);
    if (req) {
      const rest = without(mine, 'temp', 'tried', 'deleted');
      state.ops = state.ops.map((o) => (o.k === op.k ? { ...rest, req, d: describe(op.service, req) || { action: 'delete', target: item.id, check: null, stamp: null } } : o));
      // Sent in this same run.
      done.delete(op.k);
    } else {
      state.ops = state.ops.filter((o) => o.k !== op.k);
      report.sent += 1;
    }
    remap(op, item.id, item);
    // The item as it was found is this device's own write, not a change made elsewhere.
    state.written[`${op.service}:${item.id}`] = Math.max(STAMP_MS(op.service, item[STAMPS[op.service]]) || 0, now());
    save();
  }

  async function replayOne(op, report, blocked, done) {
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
    if (d.action === 'create') {
      if (op.tried && op.service !== 'google') {
        const made = await findMade(op);
        if (made.wait) {
          blocked.add(queue);
          return;
        }
        load();
        // Emptied meanwhile (signed out of the main account): nothing of it is sent or shown any more.
        if (!state.ops.some((o) => o.k === op.k)) return;
        if (made.item) {
          adopt(op, made.item, report, done);
          return;
        }
        if (op.deleted) {
          // Never made, and not wanted any more.
          drop(op, false);
          save();
          return;
        }
      }
      // Kept before it is sent: a window that closes before the answer leaves a try behind.
      op = update(op, (o) => ({ ...o, tried: { at: now(), body: o.req.body } })) || op;
    }
    let res = await send(op.service, op.req);
    // A Google event already made (409): the first try reached Google but its answer was lost.
    // Changes made since then were merged into this create, so they still have to be written:
    // they go to the event as a patch (Wim, 2026-12-07: an event moved to 19:40 stayed at 20:00).
    const made = op.service === 'google' && d.action === 'create' && res.status === 409;
    if (made) res = await send(op.service, existingEventPatch(op.req, d.target));
    if (isTransient(res.status, op.service, res.data)) {
      // Refused without being done (too many calls, sign in again): the next try is a first one.
      if (d.action === 'create' && !made && !isUnknown(res.status)) update(op, (o) => without(o, 'tried'));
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
    if (d.action === 'create' && realId) remember(op.service, realId);
    remap(op, realId, data);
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
    for (const o of state.ops) if (o.service === service) m.set(o.d.target ?? o.temp, o.deleted ? 'delete' : o.d.action === 'move' ? 'update' : o.d.action);
    return m;
  }

  /** Empties the queue without sending (main sign-out: the writes belong to the account that left). */
  function clear() {
    session += 1;
    turns.clear();
    ids = {};
    storage.set(idsKey, null);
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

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
// - Sending again: before a queued change, the item is read and compared field by field
//   (lib/outboxFields.js). A field nobody else touched is written, whatever else changed; for one
//   that was changed elsewhere after it was asked for here, the other change stays and the user is
//   told. A delete gives way to any later change elsewhere. A gone item drops the change.
// - Every write keeps, before it is sent, what was tried (`tried`). When its answer got lost, the
//   next run recognises its own change on the item instead of taking it for somebody else's.
// - A new item's real id replaces its temporary id in the writes behind it and in the app
//   (onRemap). A write to another item that names a temporary id waits until that item is made.
// - No answer, 401, 429, Google's "rate limit exceeded" (a 403) or a server error keeps the write
//   for the next try: that account of that service waits, every other account goes on. Any other
//   refusal drops it and the user is told, and so does a write for an account that is no longer
//   connected on this device.
// - A create whose answer was lost may have reached the service. An event is made under an id of
//   this device, so it is simply there; only what changed here since is written then. Notion, ClickUp and
//   Google Tasks give no way to send it twice safely, so the item is looked for first and used
//   when it is there; deleting such an item offline deletes the one that was made after all.
// - Writes to one item that are sent straight away go one after another, so an older one that gets
//   no answer never ends up over a newer one.
import { baseOf, fieldKey, fieldTimes, fieldsOf, holds, madeBy, onlyFields, sameField, sameMoment, sameProperty, seenBase, settle, triedAgain, withPair } from './outboxFields.js';
import { SESSION_ENDED } from './sessionGate.js';

const TEMP = 'local-';
export const isTempId = (id) => typeof id === 'string' && id.startsWith(TEMP);
/** Whether `text` names the item with temporary id `temp`, also without its dash (a routine's id in its events). */
export const namesTemp = (text, temp) => text.includes(temp) || text.includes(temp.replace(/-/g, ''));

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
  { service: 'clickup', method: 'DELETE', rx: /^task\/([^/]+)$/, action: 'delete', stamp: 'date_updated' },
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

/** The calendar a Google request is about; null for another service's. */
export const calendarOf = (req) => {
  const m = /^calendars\/([^/]+)\/events/.exec(String((req && req.path) || ''));
  return m ? dec(m[1]) : null;
};
const movedTo = (op) => (op.d.action === 'move' && op.req.query && op.req.query.destination) || null;
/** An event as `eventTargets` names it. */
export const eventKey = (calId, id) => `${calId}|${id}`;

/**
 * What `written`, `elsewhere` and `own` name an item by: a Google event by its calendar too, because a
 * meeting two accounts of one person are invited to has one id in both. `after`: where a move leaves it.
 */
const stampKey = (service, req, id, after = false) => {
  const cal = service === 'google' ? (after && req.query && /\/move$/.test(req.path) && req.query.destination) || calendarOf(req) : null;
  return `${service}:${cal ? eventKey(cal, id) : id}`;
};

/** The clocks of a device and of Google may differ this much. */
const CLOCK_MS = 2 * 60000;

/**
 * An "Altijd inplannen" series (its id is fixed per time, lib/routineEvents.js) that was ended after
 * the change `op` was made here: another device gave the routine other times, and this change would
 * bring the old series back beside the new one (audit 2026-12-22, round 12). Android: Outbox.endedSince.
 */
const endedSince = (op, id, event) => /^rt[0-9a-f]+\d{4}$/.test(id || '') && Date.parse(event.updated) > op.at + CLOCK_MS;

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
    if (d.action === 'create') return { object: 'page', id: tempId, url: `https://www.notion.so/${tempId}`, archived: false, parent: body.parent, created_time: iso, last_edited_time: iso, properties: readProperties(body.properties) };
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

/** No answer, a refused sign-in, too many calls, Notion busy with another change (409) or a server error: try again later. */
export const isTransient = (status, service, data) => status === 0 || (service === 'notion' && status === 409) || status === 401 || status === 408 || status === 429 || status >= 500 || isGoogleRateLimit(service, status, data);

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
export function accountKnown(accounts, service, acct, who = '') {
  const name = GOOGLE_SERVICES.includes(service) ? 'google' : service;
  if (name === 'google' && acct === 'main') return true;
  // The main sign-in expired: the lists are empty until it is back, which says nothing about them.
  if (accounts && accounts.google && accounts.google.connected === false) return true;
  const list = accounts && accounts.list && accounts.list[name];
  if (!Array.isArray(list)) return true;
  // `who`: the person it was made as (accountWho). Another one can have got the same id since.
  return list.some((a) => a && a.acct === acct && (!who || !a.name || a.name === who));
}

/** The name of an account (an e-mail address or a workspace), '' when it isn't known. */
export function accountName(accounts, service, acct) {
  const list = (accounts && accounts.list && accounts.list[service]) || [];
  return list.find((a) => a && a.acct === acct)?.name || '';
}

/** No answer, or one from a server on the way (Cloudflare's own codes are 520-524) that says nothing about the write: it may have been done. */
export const isNoAnswer = (res) => !!res && (res.status === 0 || res.status === 408 || (res.status >= 502 && res.status <= 504) || (res.status >= 520 && res.status <= 524));

/** A Google event that nobody changed since it was made, by Google's own clock (this device's may be off). */
const isUntouched = (service, item) => service === 'google' && !!item && !!item.created && Math.abs(Date.parse(item.updated) - Date.parse(item.created)) < 2000;

/** An answer that leaves open whether the write was done; a refused sign-in or "too many calls" means it was not. */
const isUnknown = (status) => status === 0 || status === 408 || status >= 500;

// The item of a create whose answer was lost is looked for among the items made around that try:
// this much earlier (this device's clock may be ahead) and later (behind, or a slow service).
const LOOK_BEFORE_MS = 2 * 60000;
const LOOK_AFTER_MS = 5 * 60000;
// A request is given up after 30 seconds; one that arrived did so within this time.
const TRY_MS = 35000;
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

/**
 * True when `item` (as the service lists it) is what the create `body` made: everything written
 * that reads back the same way must match. Too strict only means an item is made again; too loose
 * would hand a new item's changes to another one.
 */
export function isMadeFrom(service, body, item) {
  const b = body || {};
  if (!item || !item.id) return false;
  if (service === 'notion') return item.archived !== true && item.in_trash !== true && Object.entries(b.properties || {}).every(([k, v]) => sameProperty(v, (item.properties || {})[k]) !== false);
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

/**
 * True when `item` is most likely what the create `body` made and somebody changed it since: it was
 * made around that try (the lookup) and still has its title, or the moment it started at. By its
 * title alone only when somebody did change it: else it is another item with the same name.
 */
export function isLikelyFrom(service, body, item) {
  const b = body || {};
  if (!item || !item.id) return false;
  if (service === 'notion') {
    if (item.archived === true || item.in_trash === true) return false;
    const props = Object.entries(b.properties || {});
    const read = (k) => (item.properties || {})[k];
    const title = props.find(([, v]) => v && Array.isArray(v.title) && v.title.some((x) => x.text?.content));
    const starts = props.filter(([, v]) => v && v.date && /T/.test(v.date.start || ''));
    const sameStart = ([k, v]) => sameMoment(v.date.start, read(k)?.date?.start);
    // Two entries of the same work, one after the other, have the same title: the start tells them apart.
    // Another title and never changed: another item at the same moment, and ours was never made (audit 2026-12-23, round 8).
    const sameTitle = !!title && sameProperty(title[1], read(title[0])) === true;
    const changed = changedAfter(service, STAMP_MS(service, item.last_edited_time), STAMP_MS(service, item.created_time));
    if (starts.length) return starts.some(sameStart) && (!title || sameTitle || changed);
    return sameTitle && changed;
  }
  const name = service === 'clickup' ? 'name' : 'title';
  if (!String(b[name] ?? '').trim() || !sameField(service, [name], b, item)) return false;
  // Google Tasks lists what was changed around that time, older tasks too: one more thing must match.
  if (service === 'clickup') return STAMP_MS(service, item.date_updated) - STAMP_MS(service, item.date_created) > TRY_MS;
  return sameField(service, ['due'], b, item) || (!!b.notes && b.notes === item.notes);
}

/** `body` as a change of the item `id` that a create `req` made. */
function changeRequest(service, req, body, id) {
  const rest = { ...(req.acct ? { acct: req.acct } : {}) };
  if (service === 'notion') return { method: 'PATCH', path: `pages/${id}`, body, ...rest };
  if (service === 'clickup') return { method: 'PUT', path: `task/${id}`, body, ...rest };
  return { ...req, method: 'PATCH', path: `${req.path.replace(/\/+$/, '')}/${encodeURIComponent(id)}`, body };
}

/** The fields of a create that a change can write too. */
const changeable = (service, body) => (service === 'notion' ? { properties: { ...(body && body.properties) } } : without(body || {}, 'id'));

// Mails to the guests: the widest of two writes that become one.
const MAILS = ['none', 'externalOnly', 'all'];
function mergeQuery(a, b) {
  const q = { ...(b || {}), ...(a || {}) };
  delete q.destination;
  const mail = Math.max(MAILS.indexOf(a && a.sendUpdates), MAILS.indexOf(b && b.sendUpdates));
  if (mail >= 0) q.sendUpdates = MAILS[mail];
  return Object.keys(q).length ? q : undefined;
}

/** The item is gone at the service: Google keeps a deleted event and task readable, Notion a deleted page. */
const isGone = (service, item) => !!item && (service === 'google' ? item.status === 'cancelled' : service === 'gtasks' ? item.deleted === true : service === 'notion' ? item.archived === true || item.in_trash === true : false);

/** The delete of the item `id` that a create `req` made after all. */
function deleteRequest(service, req, id) {
  const acct = req.acct ? { acct: req.acct } : {};
  if (service === 'notion') return { method: 'PATCH', path: `pages/${id}`, body: { archived: true }, ...acct };
  // A ClickUp task is made in a list and deleted by its own id.
  if (service === 'clickup') return { method: 'DELETE', path: `task/${encodeURIComponent(id)}`, ...acct };
  return { method: 'DELETE', path: `${req.path}/${encodeURIComponent(id)}`, ...acct };
}

// Longer than a write with its check can take (lib/timeoutFetch.js), so a window that closed halfway doesn't hold it for long.
const SENDING_MS = 2 * 60000;

const without = (o, ...keys) => Object.fromEntries(Object.entries(o).filter(([k]) => !keys.includes(k)));

const replaceIn = (value, from, to) => (value == null ? value : replaceId(JSON.parse(JSON.stringify(value)), from, to));

const errorOf = (data) => (data && (data.error?.message || data.message || data.err || (typeof data.error === 'string' ? data.error : null))) || null;

/**
 * The queue. `send(service, req)` is the platform door ({status, data}); `current(service, d)`
 * gives the item as the app has it (raw, for the made-up answer), `seen(service, d)` the fields the
 * service said when it was last read (what the item was before a change) and `label(service, req, d)` a
 * name for messages. `onChange(count)` after every change of the queue, `onRemap(tempId,
 * realId, service, data)` when an item made offline got its real id. `accountExists(service,
 * acct)` says whether a write's account is still on this device (see accountKnown).
 */
export function createOutbox({ storage, key = 'planner.outbox', send, current = () => null, seen = () => null, label = () => '', onChange = () => {}, onRemap = () => {}, accountExists = () => true, accountWho = () => '', alone = (_name, fn) => fn(), now = Date.now, random = Math.random, pause = (ms) => new Promise((done) => setTimeout(done, ms)) }) {
  // `k` names a write: the same one in every window that shares this storage (two tabs, the mini
  // timer). Writes kept before `k` existed are named after their number.
  const read = () => {
    const s = storage.get(key);
    return { ops: (Array.isArray(s && s.ops) ? s.ops : []).map((o) => (o.k ? o : { ...o, k: `n${o.n}` })), written: { ...(s && s.written) }, elsewhere: { ...(s && s.elsewhere) }, known: [...((s && s.known) || [])], ...(s && s.sending ? { sending: s.sending } : {}) };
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
  // The time of the last write per item that was sent straight away, by the service's clock.
  const own = new Map();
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
      state.elsewhere = {};
      state.known = [];
      delete state.sending;
    }
    if (storage.set(key, state.ops.length ? state : null) === false) memoryOnly = true;
    onChange(state.ops.length);
  };
  const tempId = () => `${TEMP}${Date.now().toString(36)}${Math.floor(random() * 1e9).toString(36)}`;
  const sameTarget = (op, service, target) => op.service === service && target != null && (op.d.target === target || op.temp === target);

  /**
   * The names of the queued writes to one item. A Google event is an id in a calendar: a meeting two
   * accounts of one person are invited to has one id in both, and a change of one copy says nothing
   * about the other. Read from the last write back, because a move takes the event along.
   */
  const writesTo = (ops, service, target, calendar) => {
    const names = new Set();
    let at = calendar;
    for (const o of [...ops].reverse()) {
      if (!sameTarget(o, service, target)) continue;
      if (service === 'google' && at != null) {
        if ((movedTo(o) ?? calendarOf(o.req)) !== at) continue;
        at = calendarOf(o.req);
      }
      names.add(o.k);
    }
    return names;
  };

  /** `at`: when it was asked for. `triedAt`: it was sent then, and nobody knows whether it arrived. */
  function enqueue(service, req, d, at = now(), triedAt = null) {
    load();
    const cur = d.target ? current(service, d) : null;
    const key = stampKey(service, req, d.target);
    if (own.has(key)) state.written[key] = Math.max(state.written[key] || 0, own.get(key));
    const name = label(service, req, d) || '';
    let temp = null;
    if (d.action === 'create' && !d.target) temp = tempId();
    const answer = optimisticAnswer(service, req, d, { tempId: temp, current: cur, now: now() });
    const answered = () => (save(), { status: 200, data: answer, queued: true });
    const times = fieldTimes(req.body, at);
    const tried = triedAt != null ? { at: triedAt, body: req.body || {} } : null;
    // What the item said before this change.
    const base = d.action === 'update' ? seenBase(req.body, seen(service, d)) || baseOf(req.body, cur) : null;
    // The last queued write for the same item: merge into it where possible.
    const item = writesTo(state.ops, service, d.target, calendarOf(req));
    const mine = (o) => item.has(o.k);
    const idx = state.ops.findLastIndex(mine);
    const last = idx === -1 || isSending(state.ops[idx]) ? null : state.ops[idx];
    if (last && last.d.action === 'create') {
      if (d.action === 'delete' && service !== 'google' && (last.tried || service === 'notion')) {
        // It may exist: it is looked for when the queue is sent, and deleted when it is there. A Notion page
        // that never was sent is kept as deleted too: its Undo brings back the page, not a new one.
        state.ops = state.ops.filter((o) => isSending(o) || o.k === last.k || !mine(o)).map((o) => (o.k === last.k ? { ...o, at, deleted: true } : o));
        return answered();
      }
      if (d.action === 'delete') {
        // Brought back after a delete that still waited: the event is there as it was, so its delete is
        // sent, after a move to the calendar it is deleted from (audit 2026-12-23).
        state.ops = state.ops.filter((o) => isSending(o) || !mine(o) || (last.restore && o.d.action === 'move'));
        // The event may exist, under the id it got here: the delete is sent then.
        if (last.tried || last.restore) push({ service, req, d, at, label: last.label || name, made: last });
        return answered();
      }
    }
    // An event that may exist already is moved after its create: made again in the other calendar it would be there twice.
    if (last && last.d.action === 'create' && !(d.action === 'move' && (last.tried || last.restore))) {
      const body = d.action === 'move' ? {} : req.body;
      // Only its Undo brings back a page that was deleted before it was sent, not a field saved late.
      // The event exists as it was: only what is changed after the Undo is written then.
      const changed = last.restore && d.action === 'update' ? { changes: joined(last.changes, { body, times: fieldTimes(body, at), base: base || baseOf(body, last.req.body) }) } : {};
      const merged = { ...(service === 'notion' && last.deleted && body?.archived !== false ? last : without(last, 'deleted')), ...changed, at, times: { ...timesOf(last), ...fieldTimes(body, at) }, req: { ...last.req, body: mergeBodies(last.req.body, body) } };
      const query = mergeQuery(last.req.query, req.query);
      if (query) merged.req.query = query;
      // Moving an event that is not sent yet: create it in the other calendar.
      if (d.action === 'move' && req.query && req.query.destination) merged.req.path = `calendars/${encodeURIComponent(req.query.destination)}/events`;
      if (service === 'notion' && req.body && 'archived' in req.body) delete merged.req.body.archived;
      state.ops[idx] = merged;
      return answered();
    }
    if (last && d.action === 'update' && last.d.action === 'update' && last.req.method === req.method && last.req.path === req.path && JSON.stringify(last.req.query || {}) === JSON.stringify(req.query || {})) {
      state.ops[idx] = {
        ...last,
        at,
        label: name || last.label,
        req: { ...last.req, body: mergeBodies(last.req.body, req.body) },
        times: { ...timesOf(last), ...times },
        // What was there before the first of them, per field.
        ...(last.base || base ? { base: mergeBodies(base, last.base) } : {}),
        ...(last.tried || tried ? { tried: { at: (tried || last.tried).at, body: mergeBodies(last.tried && last.tried.body, tried && tried.body) } } : {}),
      };
      return answered();
    }
    let undone = false;
    const back = service === 'notion' && d.action === 'update' && req.body && req.body.archived === false;
    if (last && last.d.action === 'delete' && (back || (d.action === 'create' && last.req.path === `${req.path}/${encodeURIComponent(d.target)}`))) {
      // Undo of a delete that still waits: the delete goes. What follows tells whether it had arrived.
      state.ops = state.ops.filter((o) => o.k !== last.k);
      undone = true;
      if (last.made) {
        // It was made here and may not have arrived: that create waits again, with what the Undo says.
        state.ops.push({ ...last.made, at, times: { ...timesOf(last.made), ...times }, req: { ...last.made.req, body: mergeBodies(last.made.req.body, req.body) } });
        return answered();
      }
    }
    // A create holds the whole event, so the changes to it that still wait go into it (Undo of a
    // delete). When the event turns out to be there, only those are written (`changes`).
    let changes = null;
    let restore = undone;
    if (d.action === 'create' && d.target && !d.own) {
      const changing = (o) => !isSending(o) && o.d.action === 'update' && mine(o);
      restore = restore || state.ops.some((o) => o.d.action === 'delete' && mine(o));
      // An event brought back whose delete had arrived: the write that says so may have arrived too.
      restore = restore || (!req.body.recurrence && state.ops.some((o) => changing(o) && o.req.body && o.req.body.status === 'confirmed'));
      if (restore) for (const o of state.ops.filter(changing)) changes = joined(changes, { body: o.req.body, times: timesOf(o), base: o.base });
      state.ops = state.ops.filter((o) => !changing(o));
    }
    // Which items this window made, for when it is closed before the queue is sent.
    if (d.action === 'create') state.known = [...known];
    push({ service, req, d, at, temp, label: name, times, ...(base ? { base } : {}), ...(tried ? { tried } : {}), ...(changes ? { changes } : {}), ...(d.own ? { own: true } : {}), ...(restore ? { restore: true } : {}) });
    return answered();
  }

  /** Changes to one item as one: the later value, with what was there before the first. */
  const joined = (a, b) => ({ body: mergeBodies(a && a.body, b.body), times: { ...(a && a.times), ...b.times }, base: mergeBodies(b.base, a && a.base) });

  /** The time each field of a write was asked for; writes kept by an older version have one time for all. */
  const timesOf = (op) => ({ ...fieldTimes(op.req.body, op.at), ...(op.times || {}) });

  function push(op) {
    seq += 1;
    state.ops.push({ k: `${op.at.toString(36)}${Math.floor(random() * 1e9).toString(36)}`, n: seq, temp: null, who: accountWho(op.service, accountOf(op.service, op.req)), ...op });
  }

  const pending = (service) => (service ? state.ops.filter((o) => o.service === service).length : state.ops.length);

  /**
   * Sends a write, or keeps it when there is no answer. Writes to one item go one after another:
   * an older one that gets no answer is kept first, and the newer one then comes behind it instead
   * of being undone by it when the queue is sent.
   */
  async function request(service, req) {
    const item = describe(service, req)?.target;
    const asked = now();
    if (!item) return requestNow(service, req, asked);
    const turn = `${service}:${item}`;
    const before = turns.get(turn);
    const at = session;
    const mine = before
      ? before.catch(() => {}).then(() => {
          if (at !== session) throw new Error(SESSION_ENDED);
          return requestNow(service, req, asked);
        })
      : requestNow(service, req, asked);
    turns.set(turn, mine);
    try {
      return await mine;
    } finally {
      if (turns.get(turn) === mine) turns.delete(turn);
    }
  }

  async function requestNow(service, req, asked) {
    let d = describe(service, req);
    if (!d) return send(service, req);
    // Asked with the temporary id of an item that was sent meanwhile: anywhere in it.
    if (JSON.stringify(req).includes('local')) {
      load();
      for (const [temp, x] of Object.entries(ids)) if (namesTemp(JSON.stringify(req), temp)) req = replaceIn(req, temp, x.id);
      d = describe(service, req);
    }
    // A new Google event gets its id here, so sending it twice never makes two events.
    if (service === 'google' && d.action === 'create' && !d.target) {
      req = { ...req, body: { ...(req.body || {}), id: newEventId(random) } };
      d = { ...d, target: req.body.id, own: true };
    }
    const queue = queueKey(service, req);
    load();
    const text = JSON.stringify(req);
    if (state.ops.some((o) => queueKey(o.service, o.req) === queue || (o.temp && namesTemp(text, o.temp)))) return enqueue(service, req, d, asked);
    const sentAt = now();
    const res = await send(service, req);
    if (isNoAnswer(res)) return enqueue(service, req, d, asked, sentAt);
    if (d.action === 'create' && res && res.data && res.data.id) remember(service, res.data.id);
    // How new the item is with this change in it, so a later one that has to wait isn't held against it.
    const item = d.target || (d.action === 'create' && res && res.data && res.data.id);
    if (item && res && res.status >= 200 && res.status < 300) {
      own.set(stampKey(service, req, item, true), STAMP_MS(service, res.data && res.data[STAMPS[service]]) || now());
      if (own.size > 200) own.delete(own.keys().next().value);
    }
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
      let likely = null;
      const mine = new Set([...known, ...state.known]);
      for (let page = 0; req && page < LOOK_PAGES; page += 1) {
        const res = await send(op.service, req);
        if (isTransient(res.status, op.service, res.data)) return { wait: true };
        // The list can't be read (no access any more): the create itself gets the service's answer.
        if (res.status < 200 || res.status >= 300) return { item: null };
        const data = res.data || {};
        const items = (data.results || data.tasks || data.items || []).filter((x) => !mine.has(`${op.service}:${x && x.id}`));
        const item = items.find((x) => isMadeFrom(op.service, op.tried.body, x));
        if (item) return { item };
        likely = likely || items.find((x) => isLikelyFrom(op.service, op.tried.body, x)) || null;
        req = nextLookup(op.service, req, data);
      }
      // Changed on another device meanwhile.
      if (likely) return { item: likely, likely: true };
      const young = SETTLE_MS - (now() - op.tried.at);
      if (again || young <= 0) return { item: null };
      await pause(Math.min(young, SETTLE_MS));
    }
  }

  /**
   * Takes a write out of the queue. A create that will never be sent takes the writes for its item
   * along; a write to another item only loses the fields that name it.
   */
  function drop(op, withDependents) {
    load();
    const names = (x) => !!op.temp && namesTemp(JSON.stringify(x ?? null), op.temp);
    state.ops = state.ops
      .filter((o) => o.k !== op.k && !(withDependents && names(o.d.target)))
      .map((o) => {
        if (!withDependents || !names(o.req)) return o;
        const body = onlyFields(o.req.body, (p) => !names(p.reduce((x, k) => x && x[k], o.req.body)));
        return fieldsOf(body).length || o.d.action === 'create' ? { ...o, req: { ...o.req, body } } : null;
      })
      .filter(Boolean);
  }

  /** A move the service refused: the event is still in its old calendar, so what waits for it goes there. */
  function stayed(op) {
    const root = (path) => path.match(/^calendars\/[^/]+\/events/)[0];
    const to = root(op.req.path);
    const from = `calendars/${encodeURIComponent(op.req.query?.destination || '')}/events`;
    const back = (path) => (path && (path === from || path.startsWith(`${from}/`)) ? to + path.slice(from.length) : path);
    state.ops = state.ops
      .map((o) => (sameTarget(o, op.service, op.d.target) ? { ...o, req: { ...o.req, path: back(o.req.path) }, d: { ...o.d, ...(o.d.check ? { check: back(o.d.check) } : {}) } } : o))
      // Moved on to the calendar it never left.
      .filter((o) => !(sameTarget(o, op.service, op.d.target) && o.d.action === 'move' && `calendars/${encodeURIComponent(o.req.query?.destination || '')}/events` === root(o.req.path)));
  }

  async function replay() {
    const report = { sent: 0, conflicts: [], gone: [], failed: [] };
    const blocked = new Set();
    const done = new Set();
    let next;
    const ask = () => {
      load();
      const temps = state.ops.filter((o) => o.temp).map((o) => [o.k, o.temp]);
      const waits = new Set();
      return state.ops.find((o) => {
        if (done.has(o.k) || blocked.has(queueKey(o.service, o.req))) return false;
        // It names an item that isn't made yet: it waits, and so do the later writes to its own item.
        const item = `${o.service}:${o.d.target}`;
        const text = JSON.stringify(o.req);
        if (!waits.has(item) && !temps.some(([k, temp]) => k !== o.k && namesTemp(text, temp))) return true;
        if (o.d.target) waits.add(item);
        return false;
      });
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
      if (!namesTemp(JSON.stringify(o), op.temp)) return o;
      const next = { ...replaceIn(o, op.temp, realId), k: o.k };
      const nd = describe(o.service, next.req) || next.d;
      return { ...next, d: { ...nd, ...(o.d.check === null ? { check: null, recheck: nd.check } : {}), target: nd.target ?? next.d.target } };
    });
    const list = Object.entries({ ...ids, ...readIds(), [op.temp]: { id: realId, service: op.service } });
    ids = Object.fromEntries(list.slice(-IDS_MAX));
    told.add(op.temp);
    storage.set(idsKey, ids);
    onRemap(op.temp, realId, op.service, data);
  }

  /**
   * Tells per field whether `item` changed elsewhere after it was asked for. A change made elsewhere
   * is remembered: once a write of our own goes over it, the item's time no longer shows it.
   */
  const newerThan = (op, item, times) => {
    if ((op.own || op.made) && isUntouched(op.service, item)) return () => false;
    const ids = [item && item.id, op.d.target];
    // Kept by an older version: without the calendar.
    const keys = [...ids.map((id) => stampKey(op.service, op.req, id)), ...ids.map((id) => `${op.service}:${id}`)];
    const stamp = STAMP_MS(op.service, item && item[STAMPS[op.service]]);
    const own = Math.max(...keys.map((k) => state.written[k] || 0));
    const arrived = op.tried && op.tried.body && holds(op.service, op.tried.body, item) ? op.tried.at + TRY_MS : 0;
    if (changedAfter(op.service, stamp, Math.max(own, arrived))) {
      state.elsewhere[keys[0]] = stamp;
      save();
    }
    const other = Math.max(...keys.map((k) => state.elsewhere[k] || 0));
    return (path, ours) => {
      const asked = times[fieldKey(path)] ?? op.at;
      return changedAfter(op.service, stamp, Math.max(asked, own, ours ? arrived : 0)) || changedAfter(op.service, other, asked);
    };
  };

  /** The item of the create `op` exists: what is left of it is what changed here since, or its delete. */
  function adopt(op, item, report, done) {
    load();
    remember(op.service, item.id);
    const mine = state.ops.find((o) => o.k === op.k) || op;
    let req = null;
    let then = {};
    if (mine.deleted) req = deleteRequest(op.service, mine.req, item.id);
    else {
      const full = changeable(op.service, mine.req.body);
      const get = (o, p) => JSON.stringify(p.reduce((x, k) => (x == null ? undefined : x[k]), o) ?? null);
      // Made here: what changed since the try that made it. Brought back (Undo) and never gone: what
      // changed after that. Anything else (a series under an id of its own, a queue kept by an older
      // version) is written as a whole.
      const ours = op.tried && (op.own || op.service !== 'google');
      const body = mine.restore ? mine.changes && mine.changes.body : ours ? onlyFields(full, (p) => withPair(p).some((x) => get(full, x) !== get(op.tried.body, x))) : full;
      const times = { ...timesOf(mine), ...(mine.changes && mine.changes.times) };
      const left = settle(op.service, item, { body, tried: op.tried && op.tried.body, base: mine.restore ? mine.changes && mine.changes.base : ours ? baseOf(full, op.tried.body) : null, newer: newerThan(op, item, times) });
      then = { times, base: baseOf(left.body, item) };
      if (left.lost) report.conflicts.push({ service: op.service, label: op.label || '' });
      if (!left.written && fieldsOf(left.body).length) req = changeRequest(op.service, mine.req, left.body, item.id);
    }
    if (req) {
      const rest = { ...without(mine, 'temp', 'tried', 'deleted', 'changes', 'times', 'base', 'own', 'restore'), ...then };
      const d = describe(op.service, req);
      state.ops = state.ops.map((o) => (o.k === op.k ? { ...rest, req, d: { ...d, check: null, recheck: d.check } } : o));
      // Sent in this same run.
      done.delete(op.k);
    } else {
      state.ops = state.ops.filter((o) => o.k !== op.k);
      report.sent += 1;
    }
    remap(op, item.id, item);
    // The item as it was found is this device's own write, not a change made elsewhere.
    state.written[stampKey(op.service, mine.req, item.id)] = STAMP_MS(op.service, item[STAMPS[op.service]]) || now();
    save();
  }

  async function replayOne(op, report, blocked, done) {
    const { d } = op;
    const queue = queueKey(op.service, op.req);
    if (!accountExists(op.service, accountOf(op.service, op.req), op.who)) {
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
      const item = res.data || {};
      const back = op.req.body && (op.req.body.status === 'confirmed' || op.req.body.archived === false);
      if (res.status === 404 || res.status === 410 || (res.status < 300 && isGone(op.service, item) && !back)) {
        if (d.action === 'move' && op.tried) {
          // Not here any more: the lost try may have moved it.
          const there = await send(op.service, { path: `calendars/${encodeURIComponent(op.req.query.destination)}/events/${encodeURIComponent(d.target)}`, ...(op.req.acct ? { acct: op.req.acct } : {}) });
          if (isTransient(there.status, op.service, there.data)) {
            blocked.add(queue);
            return;
          }
          if (there.status >= 200 && there.status < 300 && !isGone(op.service, there.data)) {
            finish(op, there.data, report);
            return;
          }
        }
        drop(op, false);
        save();
        if (d.action === 'delete') report.sent += 1;
        else report.gone.push({ service: op.service, label: op.label });
        return;
      }
      if (res.status >= 200 && res.status < 300) {
        load();
        if (!state.ops.some((o) => o.k === op.k)) return;
        const conflict = () => report.conflicts.push({ service: op.service, label: op.label || item.summary || item.name || item.title || '' });
        if (d.action === 'update') {
          const left = settle(op.service, item, { body: op.req.body, tried: op.tried && op.tried.body, base: op.base, newer: newerThan(op, item, timesOf(op)) });
          if (left.lost) conflict();
          if (op.tried && left.written && !left.lost) {
            // The lost try did arrive.
            finish(op, item, report);
            return;
          }
          if (!fieldsOf(left.body).length && fieldsOf(op.req.body).length) {
            drop(op, false);
            save();
            return;
          }
          if (left.lost) op = update(op, (o) => ({ ...o, req: { ...o.req, body: left.body } })) || op;
        } else if (newerThan(op, item, {})(['*']) && d.action !== 'move') {
          // A move takes nothing away from what was changed elsewhere, so it is always sent; what was
          // changed is still remembered (newerThan), for the changes of this item that wait behind it.
          drop(op, false);
          save();
          conflict();
          return;
        }
      }
    }
    if (d.action === 'create') {
      if (op.deleted && !op.tried) {
        // Never sent, and not wanted any more. What was made with it (tracked time) goes without it.
        drop(op, true);
        save();
        return;
      }
      if (op.tried && op.service !== 'google') {
        const made = await findMade(op);
        if (made.wait) {
          blocked.add(queue);
          return;
        }
        load();
        // Emptied meanwhile (signed out of the main account): nothing of it is sent or shown any more.
        if (!state.ops.some((o) => o.k === op.k)) return;
        if (made.item && op.deleted && made.likely) {
          // Somebody changed it since, or it is another one: it stays.
          report.conflicts.push({ service: op.service, label: op.label || '' });
          drop(op, false);
          save();
          return;
        }
        if (made.item) {
          adopt(op, made.item, report, done);
          return;
        }
        if (op.deleted) {
          // Never made, and not wanted any more.
          drop(op, true);
          save();
          return;
        }
        // It never arrived: the next try is a first one.
        op = update(op, (o) => ({ ...o, tried: undefined })) || op;
      }
    }
    // Kept before it is sent: a window that closes before the answer leaves a try behind. An event
    // keeps every try that said something else: any of them may be the one that made it (madeBy).
    const before = op.tried;
    const google = op.service === 'google';
    op = update(op, (o) => ({ ...o, tried: o.tried && google && d.action === 'create' ? triedAgain(o.tried, o.req.body || {}, now()) : { at: now(), body: o.req.body || {} } })) || op;
    let res = await send(op.service, op.req);
    if (google && d.action === 'create' && res.status === 409) {
      // It is there: an earlier try made it and its answer was lost, or a delete that was undone
      // never arrived (Wim, 2026-12-07: an event moved to 19:40 stayed at 20:00).
      const there = await send(op.service, { path: `${op.req.path}/${encodeURIComponent(d.target)}`, ...(op.req.acct ? { acct: op.req.acct } : {}) });
      if (isTransient(there.status, op.service, there.data)) {
        if (!before) update(op, (o) => without(o, 'tried'));
        blocked.add(queue);
        return;
      }
      load();
      if (!state.ops.some((o) => o.k === op.k)) return;
      const cancelled = isGone(op.service, there.data);
      if (there.status >= 300 || (cancelled && (op.req.body.status !== 'confirmed' || endedSince(op, d.target, there.data)))) {
        // Deleted in Google meanwhile.
        drop(op, true);
        save();
        report.gone.push({ service: op.service, label: op.label });
        return;
      }
      if (!cancelled) {
        adopt({ ...op, tried: madeBy(op.service, before, there.data) }, { ...there.data, id: d.target }, report, done);
        return;
      }
      // Deleted here and brought back: as a whole.
      res = await send(op.service, existingEventPatch(op.req, d.target));
    }
    if (isTransient(res.status, op.service, res.data)) {
      // Refused without being done (too many calls, sign in again): the next try is a first one.
      if (!isUnknown(res.status)) update(op, (o) => (before ? { ...o, tried: before } : without(o, 'tried')));
      // It was looked at just before this try; before the next one it is looked at again.
      if (op.d.recheck) update(op, (o) => ({ ...o, d: { ...without(o.d, 'recheck'), check: o.d.recheck } }));
      blocked.add(queue);
      return;
    }
    const ok = (res.status >= 200 && res.status < 300) || (d.action === 'delete' && (res.status === 404 || res.status === 410));
    if (!ok) {
      drop(op, true);
      if (d.action === 'move') stayed(op);
      save();
      report.failed.push({ service: op.service, label: op.label, error: errorOf(res.data) || `HTTP ${res.status}` });
      return;
    }
    finish(op, res.data || {}, report);
  }

  /** The write is done; `data` is the item as the service has it now. */
  function finish(op, data, report) {
    drop(op, false);
    report.sent += 1;
    const realId = op.d.action === 'create' ? data.id || op.d.target : op.d.target;
    if (op.d.action === 'create' && realId) remember(op.service, realId);
    remap(op, realId, data);
    if (realId) {
      const key = stampKey(op.service, op.req, realId, true);
      state.written[key] = STAMP_MS(op.service, data[STAMPS[op.service]]) || now();
      // A move takes along what is known of changes made elsewhere.
      const from = state.elsewhere[stampKey(op.service, op.req, realId)];
      if (from) state.elsewhere[key] = Math.max(state.elsewhere[key] || 0, from);
    }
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

  /**
   * `targets` for Google events, by calendar and id (eventKey): see writesTo. A waiting move hides the
   * event in the calendar it leaves. Android: Outbox.eventTargets.
   */
  function eventTargets() {
    load();
    const m = new Map();
    for (const o of state.ops) {
      if (o.service !== 'google') continue;
      const id = o.d.target ?? o.temp;
      const dest = o.deleted ? null : movedTo(o);
      m.set(eventKey(calendarOf(o.req), id), dest != null || o.deleted ? 'delete' : o.d.action);
      if (dest != null) m.set(eventKey(dest, id), 'update');
    }
    return m;
  }

  /** Empties the queue without sending (main sign-out: the writes belong to the account that left). */
  function clear() {
    session += 1;
    turns.clear();
    ids = {};
    storage.set(idsKey, null);
    state = { ops: [], written: {}, elsewhere: {}, known: [] };
    save();
  }

  return { request, flush, pending, targets, eventTargets, clear, count: () => (load(), state.ops.length), list: () => state.ops.map((o) => ({ ...o })), flushing: () => !!flushing };
}

/**
 * A copy of `value` with every `from` in its strings replaced by `to` (dates and other objects kept
 * as they are). A temporary id also stands in links (a page's address, which has no dashes) and,
 * without its dash, in the key of a Notion task (lib/planning.js taskKey).
 */
export function replaceId(value, from, to) {
  const bare = (x) => x.replace(/-/g, '');
  const swap = (s) => {
    if (!isTempId(from)) return s.split(from).join(to);
    if (!s.includes('local')) return s;
    return s.split(`notion.so/${from}`).join(`notion.so/${bare(to)}`).split(from).join(to).split(bare(from)).join(bare(to));
  };
  if (typeof value === 'string') return swap(value);
  if (Array.isArray(value)) return value.map((v) => replaceId(v, from, to));
  if (value && typeof value === 'object' && Object.getPrototypeOf(value) === Object.prototype) {
    return Object.fromEntries(Object.entries(value).map(([k, v]) => [swap(k), replaceId(v, from, to)]));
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

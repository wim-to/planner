// A synced document (spec section 3): a local copy that works offline, a debounced save, a pull
// on start / focus / every minute, and the 409 merge. Two kinds:
//   'settings': conflicts are merged per top-level key;
//   'planning': {plans, deadlines, meetings}, merged per key inside each of them.
// No DOM imports: storage, the request function and the timers are passed in.
//
// A conflict is merged three ways (merge3.js) against `baseData`, the version this device last
// synced: only what this device changed goes on top of the newer remote copy, per key as deep as
// it goes. A local copy saved before `baseData` existed falls back to the per-key merge below.
//
// `baseData` is the server's document as it is, `data` the form this version of the app uses
// (`normalize`). Both sides of a comparison are always brought into that form, so what a newer or
// older app writes differently is no change of this device; and what this version doesn't know (a
// setting of a newer app) goes back to the server as it was (withUnknown).
//
// Tabs of the website share the stored copy: each save first takes in what another tab wrote.

import { deepEqual, merge3 } from './merge3.js';

/**
 * How long the server must say that this device's document is gone before it is made again. "Delete
 * your data" on another device ends every sign-in, but the server may still know one for 5 minutes
 * (worker/src/sync.js CACHE_MS): a device that hasn't signed in again must not bring the data back.
 */
const GONE_MS = 6 * 60000;

const SECTIONS = ['plans', 'deadlines', 'meetings'];
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

/** The keys that differ between two versions of a document. */
export function changedKeys(kind, before, after) {
  const a = before || {};
  const b = after || {};
  const out = [];
  if (kind === 'planning') {
    for (const section of SECTIONS) {
      const sa = a[section] || {};
      const sb = b[section] || {};
      for (const k of new Set([...Object.keys(sa), ...Object.keys(sb)])) {
        if (!same(sa[k], sb[k])) out.push(`${section}:${k}`);
      }
    }
    return out;
  }
  for (const k of new Set([...Object.keys(a), ...Object.keys(b)])) {
    if (!same(a[k], b[k])) out.push(k);
  }
  return out;
}

/** The remote document with the local values of the dirty keys put back on top. */
export function mergeDoc(kind, remote, local, dirty) {
  const r = remote && typeof remote === 'object' ? remote : {};
  const l = local || {};
  if (kind === 'planning') {
    const out = { ...r };
    for (const section of SECTIONS) if (r[section] || l[section] || section !== 'deadlines') out[section] = { ...(r[section] || {}) };
    for (const key of dirty) {
      const i = key.indexOf(':');
      const section = key.slice(0, i);
      const k = key.slice(i + 1);
      if (!SECTIONS.includes(section)) continue;
      const v = (l[section] || {})[k];
      if (v === undefined) delete out[section][k];
      else out[section][k] = v;
    }
    return out;
  }
  const out = { ...r };
  for (const k of dirty) {
    if (l[k] === undefined) delete out[k];
    else out[k] = l[k];
  }
  return out;
}

/**
 * `data` as it is sent: this device's changes on top of the server's own document `raw`, so what
 * `normalize` leaves out (a newer app's) stays. Only when it reads back as exactly `data`: an old
 * key that this version replaced must not come back.
 */
export function withUnknown(raw, data, normalize) {
  if (!raw || typeof raw !== 'object') return data;
  const known = normalize(structuredClone(raw));
  const out = merge3(raw, data, known);
  return deepEqual(normalize(structuredClone(out)), data) ? out : data;
}

export const emptyPlanning = () => ({ plans: {}, deadlines: {}, meetings: {} });

export const SYNC_DOCS = ['settings', 'planning'];
/** Where a synced document keeps its local copy ({data, base, dirty}). */
export const syncKey = (name) => `planner.sync.${name}`;

/**
 * Forgets the local copy of every synced document (data, base and unsent changes). For signing
 * out of the main Google account: the documents belong to that account, and the next account
 * must not get them, or upload them as its own.
 */
export function clearSyncState(storage, names = SYNC_DOCS) {
  for (const name of names) storage.set(syncKey(name), null);
}

/**
 * request(method, body) -> {status, data}: GET/PUT /sync/<name>.
 * storage: {get(key), set(key, value)}. onData(data, {remote}) after a pull or merge changed it.
 * onStatus('saved'|'saving'|'offline'|'error').
 */
export function createSyncDoc({ name, kind, request, storage, initial, normalize = (x) => x, onData = () => {}, onStatus = () => {}, debounceMs = 1000, setTimer = setTimeout, clearTimer = clearTimeout, now = Date.now }) {
  const key = syncKey(name);
  const saved = storage.get(key);
  const state = {
    data: normalize(saved && saved.data ? saved.data : initial),
    base: (saved && saved.base) || 0,
    dirty: (saved && saved.dirty) || {},
    // The document as it was at the last sync (null: not known, an older local copy).
    baseData: (saved && saved.baseData) || null,
    // Since when the server says it has no document (GONE_MS); null: it has one, or nothing was sent.
    gone: (saved && saved.gone) || null,
    // Documents sent without an answer (the first and the last one): the server may have them.
    lost: (saved && saved.lost) || [],
  };
  // What the app shows: behind `data` for a moment when another tab's change was just taken in.
  let shown = state.data;
  const tell = () => {
    shown = state.data;
    onData(state.data, { remote: true });
  };
  let rev = Object.values(state.dirty).reduce((m, r) => Math.max(m, r), 0);
  let timer = null;
  let busy = null;
  // Goes up with every reset: an answer for the account before it is not taken.
  let generation = 0;

  /** The stored copy as this tab last read or wrote it. */
  let seen = JSON.stringify(saved ?? null);

  /** Takes in what another tab stored since; false when it signed out there (nothing is stored then). */
  function takeStored() {
    const stored = storage.get(key);
    const text = JSON.stringify(stored ?? null);
    if (text === seen) return true;
    const before = JSON.parse(seen);
    if (!stored || !stored.data) return !before;
    const theirs = normalize(stored.data);
    const merged = normalize(merge3(theirs, state.data, normalize(structuredClone((before && before.data) || initial))));
    const changed = !same(merged, state.data);
    state.data = merged;
    if ((stored.base || 0) > state.base) {
      state.base = stored.base;
      state.baseData = stored.baseData || null;
    }
    for (const k of Object.keys(stored.dirty || {})) {
      if (k in state.dirty) continue;
      rev += 1;
      state.dirty[k] = rev;
    }
    seen = text;
    // After the caller is done with its own change.
    if (changed) queueMicrotask(tell);
    return true;
  }

  function persist() {
    if (!takeStored()) return;
    storage.set(key, stored());
    seen = JSON.stringify(storage.get(key) ?? null);
  }
  const stored = () => ({ data: state.data, base: state.base, dirty: state.dirty, baseData: state.baseData, ...(state.gone ? { gone: state.gone } : {}), ...(state.lost.length ? { lost: state.lost } : {}) });
  /** Notes since when the document is gone on the server, or (null) that it isn't. */
  const setGone = (at) => {
    if (state.gone === at) return;
    state.gone = at;
    persist();
  };
  const dirtyKeys = () => Object.keys(state.dirty);

  function change(wanted) {
    const keys = changedKeys(kind, shown, wanted);
    if (!keys.length) return;
    // Made from what the app shows: only the difference with that is this device's change.
    const next = shown === state.data ? wanted : normalize(merge3(state.data, wanted, shown));
    shown = wanted;
    rev += 1;
    for (const k of keys) state.dirty[k] = rev;
    state.data = next;
    persist();
    schedule();
  }

  function schedule() {
    if (timer) clearTimer(timer);
    timer = setTimer(() => {
      timer = null;
      push();
    }, debounceMs);
  }

  function adopt(remoteData, updatedAt) {
    // Another tab may be further than this answer.
    takeStored();
    if ((updatedAt || 0) < state.base) return;
    const remote = normalize(remoteData && typeof remoteData === 'object' ? remoteData : structuredClone(initial));
    const dirty = dirtyKeys();
    // The server has what this device sent itself, only the answer got lost: what changed here since
    // (undone, say) is the difference with that (audit 2026-12-22, round 10).
    const from = state.lost.find((x) => deepEqual(x, remoteData)) || state.baseData;
    let merged;
    if (!dirty.length) merged = remote;
    else if (from) merged = normalize(merge3(remote, state.data, normalize(structuredClone(from))));
    // Never synced on this device: the empty document is where its changes started from. Taking the
    // changed keys whole would put a new device's empty project list over the account's.
    else if (!state.base) merged = normalize(merge3(remote, state.data, normalize(structuredClone(initial))));
    else merged = normalize(mergeDoc(kind, remoteData, state.data, dirty));
    const changed = !same(merged, state.data);
    state.data = merged;
    state.baseData = remoteData && typeof remoteData === 'object' ? remoteData : remote;
    state.base = updatedAt || 0;
    state.lost = [];
    persist();
    if (changed) tell();
  }

  async function run(fn) {
    while (busy) await busy.catch(() => {});
    busy = fn();
    try {
      return await busy;
    } finally {
      busy = null;
    }
  }

  async function pushOnce() {
    for (let attempt = 0; attempt < 3; attempt += 1) {
      const sentRev = rev;
      const gen = generation;
      const sent = withUnknown(state.baseData, state.data, normalize);
      onStatus('saving');
      const res = await request('PUT', { data: sent, baseUpdatedAt: state.base });
      if (gen !== generation) return false;
      if (res.status === 503 && res.data && res.data.error === 'no_document') {
        if (!state.gone) setGone(now());
        if (now() - state.gone >= GONE_MS) {
          state.base = 0;
          setGone(null);
          continue;
        }
      } else if (res.status > 0) setGone(null);
      if (res.status === 200 && res.data && res.data.updatedAt) {
        state.base = res.data.updatedAt;
        state.baseData = structuredClone(sent);
        state.lost = [];
        for (const [k, r] of Object.entries(state.dirty)) if (r <= sentRev) delete state.dirty[k];
        persist();
        onStatus('saved');
        return true;
      }
      if (res.status === 409 && res.data) {
        adopt(res.data.data, res.data.updatedAt);
        continue;
      }
      const unanswered = res.status === 0 || res.status >= 500;
      if (unanswered) {
        state.lost = [...state.lost.slice(0, 1), structuredClone(sent)].filter((x, i, all) => !i || !deepEqual(x, all[0]));
        persist();
      }
      onStatus(unanswered ? 'offline' : 'error');
      return false;
    }
    onStatus('error');
    return false;
  }

  function push() {
    if (!dirtyKeys().length) return Promise.resolve(true);
    return run(pushOnce).catch(() => {
      onStatus('offline');
      return false;
    });
  }

  function pull() {
    return run(async () => {
      const gen = generation;
      const res = await request('GET');
      if (gen !== generation) return false;
      if (res.status === 200 && res.data) {
        // Only a newer copy: a server copy that is not caught up yet never takes this device back.
        takeStored();
        if (res.data.updatedAt > state.base) adopt(res.data.data, res.data.updatedAt);
      } else if (res.status !== 404) {
        if (res.status === 401) setGone(null);
        onStatus(res.status === 401 ? 'error' : 'offline');
        return false;
      }
      if (dirtyKeys().length) return pushOnce();
      onStatus('saved');
      return true;
    }).catch(() => {
      onStatus('offline');
      return false;
    });
  }

  return {
    get: () => state.data,
    change,
    pull,
    push,
    flush: () => {
      if (timer) clearTimer(timer);
      timer = null;
      return push();
    },
    isDirty: () => dirtyKeys().length > 0,
    /** Back to the empty document with nothing to send (main sign-out); the stored copy is removed. */
    reset() {
      if (timer) clearTimer(timer);
      timer = null;
      generation += 1;
      state.data = normalize(structuredClone(initial));
      shown = state.data;
      state.base = 0;
      state.dirty = {};
      state.baseData = null;
      state.gone = null;
      state.lost = [];
      storage.set(key, null);
      seen = JSON.stringify(storage.get(key) ?? null);
      onStatus('saved');
      return state.data;
    },
  };
}

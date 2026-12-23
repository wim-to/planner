// Three-way merge of a synced document (spec section 3): `remote` is what the server has now,
// `local` what this device has, `base` what both started from (the last version this device
// synced). Only what this device changed since `base` is put on top of `remote`, as deep as it
// goes: objects per key, lists per item, by what names the item (`idOf`). Where both
// changed the same value, this device's value wins (it is the last one to save). A value that is
// missing (`undefined`) is a removed key. A plan's start and end, and the calendar and event of a
// meeting link, are one value together (UNITS). Android: data/model/SyncMerge.kt, the same rules.

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);

/** Equal content, whatever the key order. */
export function deepEqual(a, b) {
  if (a === b) return true;
  if (Array.isArray(a)) return Array.isArray(b) && a.length === b.length && a.every((x, i) => deepEqual(x, b[i]));
  if (isObj(a) && isObj(b)) {
    const ka = Object.keys(a).filter((k) => a[k] !== undefined);
    const kb = Object.keys(b).filter((k) => b[k] !== undefined);
    return ka.length === kb.length && ka.every((k) => deepEqual(a[k], b[k]));
  }
  return false;
}

const named = (v) => (typeof v === 'string' && v !== '') || typeof v === 'number';

/**
 * What names an item of a list, on every device the same: a text itself (an order, muted routines),
 * a task source by where its tasks come from, an extra field by its property, a routine source by its
 * databases, anything else by its `id`. Null: nothing does, and the list is one value. Until
 * 2026-12-22 only an `id` counted, so of two devices that each changed the sources of a project one lost.
 */
export function idOf(x) {
  if (typeof x === 'string') return `text|${x}`;
  if (!isObj(x)) return null;
  if (named(x.propName)) return `field|${x.propName}`;
  if (named(x.type) && (named(x.db) || named(x.id))) {
    return ['source', x.type, x.acct || (x.type === 'gtasks' ? 'main' : '0'), x.level || '', x.db ?? '', x.id ?? ''].join('|');
  }
  if (named(x.id)) return `id|${x.id}`;
  if (named(x.db) || named(x.log)) return ['routines', x.acct || '0', x.db || '', x.log || ''].join('|');
  return null;
}

/** A list whose items each have a name of their own: merged per item. */
function isIdList(v) {
  if (!Array.isArray(v) || !v.length) return Array.isArray(v);
  const ids = v.map(idOf);
  return ids.every((x) => x !== null) && new Set(ids).size === ids.length;
}

/** Texts that only mean something together: a planning's start and end, the event a task is linked to. */
const UNITS = [['ps', 'pe'], ['cal', 'ev']];

function mergeObjects(r, l, b) {
  // Of two devices that each planned a task, one's start with the other's end is nobody's plan.
  const whole = new Map();
  for (const unit of UNITS) {
    if ([r, l, b].some((x) => unit.some((k) => x[k] != null && typeof x[k] === 'object'))) continue;
    const from = unit.every((k) => (l[k] ?? null) === (b[k] ?? null)) ? r : l;
    for (const k of unit) whole.set(k, from);
  }
  const out = {};
  for (const k of new Set([...Object.keys(r), ...Object.keys(l), ...Object.keys(b)])) {
    const v = whole.has(k) ? whole.get(k)[k] : merge3(r[k], l[k], b[k]);
    if (v !== undefined) out[k] = v;
  }
  return out;
}

function mergeLists(r, l, b) {
  const map = (list) => new Map(list.map((x) => [idOf(x), x]));
  const rm = map(r);
  const lm = map(l);
  const bm = map(b);
  const ids = (list) => list.map(idOf);
  // The order this device gave the list wins when it reordered; else the server's order.
  const reordered = !deepEqual(ids(l).filter((id) => bm.has(id)), ids(b).filter((id) => lm.has(id)));
  const [first, second] = reordered ? [l, r] : [r, l];
  const order = [...new Set([...ids(first), ...ids(second)])];
  const out = [];
  for (const id of order) {
    const v = merge3(rm.get(id), lm.get(id), bm.get(id));
    if (v !== undefined) out.push(v);
  }
  return out;
}

/** `remote` with this device's changes since `base` put on top. */
export function merge3(remote, local, base) {
  if (deepEqual(local, base)) return remote;
  if (deepEqual(remote, base) || deepEqual(remote, local)) return local;
  if (isObj(remote) && isObj(local) && (base === undefined || isObj(base))) return mergeObjects(remote, local, base || {});
  if (isIdList(remote) && isIdList(local) && (base === undefined || isIdList(base))) return mergeLists(remote, local, base || []);
  return local;
}

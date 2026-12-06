// Three-way merge of a synced document (spec section 3): `remote` is what the server has now,
// `local` what this device has, `base` what both started from (the last version this device
// synced). Only what this device changed since `base` is put on top of `remote`, as deep as it
// goes: objects per key, lists of items with an `id` (projects, sources) per item. Where both
// changed the same value, this device's value wins (it is the last one to save). A value that is
// missing (`undefined`) is a removed key. Android: data/model/SyncMerge.kt, the same rules.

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

const idOf = (x) => (isObj(x) && (typeof x.id === 'string' || typeof x.id === 'number') ? String(x.id) : null);

/** A list whose items all have their own id (projects, task sources): merged per item. */
function isIdList(v) {
  if (!Array.isArray(v) || !v.length) return Array.isArray(v);
  const ids = v.map(idOf);
  return ids.every((x) => x !== null) && new Set(ids).size === ids.length;
}

function mergeObjects(r, l, b) {
  const out = {};
  for (const k of new Set([...Object.keys(r), ...Object.keys(l), ...Object.keys(b)])) {
    const v = merge3(r[k], l[k], b[k]);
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

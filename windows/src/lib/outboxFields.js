// What a queued write says about each field of an item, and which of its fields may still be
// written (docs/decisions.md, 2026-12-22, "The offline queue compares fields"). The queue compares
// the item as it is now with three things: what this write says, what an earlier try of it said and
// what the item said before the change. Only when none of those match did somebody else change that
// field, and only then the times decide. Android: data/model/OutboxFields.kt with the same rules.

const plainText = (arr) => (Array.isArray(arr) ? arr.map((x) => x.plain_text ?? x.text?.content ?? '').join('') : '');
const ownText = (arr) => (Array.isArray(arr) ? arr.map((x) => (x.text ? x.text.content ?? '' : '\uFFFC')).join('') : '');
const bareId = (id) => String(id ?? '').replace(/-/g, '').toLowerCase();
const sameSet = (a, b) => a.length === b.length && [...a].sort().join('\n') === [...b].sort().join('\n');
const DATE_ONLY = /^\d{4}-\d{2}-\d{2}$/;
/** One moment, however it is written (Notion drops the seconds of a time); a date without a time only equals that same date. */
export const sameMoment = (a, b) => (a || null) === (b || null) || (!!a && !!b && !DATE_ONLY.test(a) && !DATE_ONLY.test(b) && Math.abs(Date.parse(a) - Date.parse(b)) < 60000);

/** A Notion property as written (or read) against the same property as read; null when that can't be told. */
export function sameProperty(written, readBack) {
  // It had nothing: is it still empty?
  if (written === null) return nothing(readBack && readBack[readBack.type]);
  const type = written && typeof written === 'object' ? Object.keys(written).find((k) => k !== 'type' && k !== 'id') : null;
  if (!type) return null;
  if (!readBack || !(type in readBack)) return false;
  const w = written[type];
  const g = readBack[type];
  if (type === 'title' || type === 'rich_text') {
    // A mention or formula goes to Notion without the words it shows: then both sides are read without them.
    const bare = Array.isArray(w) && w.some((x) => !x.text && x.plain_text === undefined);
    return bare ? ownText(w) === ownText(g) : plainText(w) === plainText(g);
  }
  if (type === 'date') return sameMoment(w && w.start, g && g.start) && sameMoment(w && w.end, g && g.end);
  if (type === 'select' || type === 'status') return !w === !g && (!w || (w.id && g.id ? w.id === g.id : w.name === g.name));
  if (type === 'multi_select') return sameSet((w || []).map((x) => x.name ?? ''), (g || []).map((x) => x.name ?? ''));
  if (type === 'relation' || type === 'people') return sameSet((w || []).map((x) => bareId(x.id)), (g || []).map((x) => bareId(x.id)));
  if (type === 'number' || type === 'checkbox' || type === 'url' || type === 'email' || type === 'phone_number') return (w ?? null) === (g ?? null);
  return null;
}

const NESTED = ['properties', 'extendedProperties'];

/** The fields of a body, as paths: Notion per property, an event's hidden properties per key. */
export function fieldsOf(body) {
  const out = [];
  for (const [k, v] of Object.entries(body || {})) {
    if (k === 'properties') for (const p of Object.keys(v || {})) out.push(['properties', p]);
    else if (k === 'extendedProperties') for (const [scope, x] of Object.entries(v || {})) for (const p of Object.keys(x || {})) out.push([k, scope, p]);
    else out.push([k]);
  }
  return out;
}
export const fieldKey = (path) => path.join('\n');
const at = (o, path) => path.reduce((x, k) => (x == null ? undefined : x[k]), o);

/** Only the fields of `body` for which `keep(path)` is true. */
export function onlyFields(body, keep) {
  const out = Object.fromEntries(Object.entries(body || {}).filter(([k]) => !NESTED.includes(k)));
  for (const path of fieldsOf(body)) {
    if (path.length === 1) {
      if (!keep(path)) delete out[path[0]];
    } else if (keep(path)) {
      let to = out;
      for (const k of path.slice(0, -1)) to = to[k] = to[k] || {};
      to[path.at(-1)] = at(body, path);
    }
  }
  return out;
}

/** Every field of `body` with the time it was asked for. */
export const fieldTimes = (body, ms) => Object.fromEntries(fieldsOf(body).map((p) => [fieldKey(p), ms]));

const nothing = (x) => x == null || x === '' || x === false || (Array.isArray(x) && !x.length);

/** Every key that `a` names has the same value in `b` (Google adds keys of its own). */
function within(a, b) {
  if (nothing(a) && nothing(b)) return true;
  if (Array.isArray(a)) return Array.isArray(b) && a.length === b.length && a.every((x, i) => within(x, b[i]));
  if (a && typeof a === 'object') return !!b && typeof b === 'object' && Object.entries(a).every(([k, v]) => within(v, b[k]));
  return a === b;
}
const isTime = (x) => !!x && !!(x.date || x.dateTime);
const sameTime = (a, b, zones) => (isTime(a) && isTime(b) ? (a.date || null) === (b.date || null) && sameMoment(a.dateTime, b.dateTime) && (!zones || !a.timeZone || !b.timeZone || a.timeZone === b.timeZone) : a === b || (nothing(a) && nothing(b)));
const day = (x) => (x ? String(x).slice(0, 10) : '');
const clickupStatus = (x) => String((x && typeof x === 'object' ? x.status : x) ?? '').toLowerCase();

/**
 * Whether the field at `path` of `body` (as written, or as read earlier) is what `item` says; null
 * when that can't be told. Without `zones` only the moment of a time counts: what the app knows of
 * an event has one time zone, the event may have another one for its end.
 */
export function sameField(service, path, body, item, zones = true) {
  const w = at(body, path);
  const g = at(item, path);
  const k = path[0];
  if (service === 'notion') return k === 'properties' ? sameProperty(w, g) : k === 'archived' ? !!w === !!(item && (item.archived || item.in_trash)) : null;
  if (service === 'google') return k === 'start' || k === 'end' ? sameTime(w, g, zones) : k === 'reminders' && nothing(w) ? nothing(g) || (!!g.useDefault && nothing(g.overrides)) : within(w, g);
  if (service === 'gtasks') {
    if (k === 'title') return String(w ?? '').trim() === String(g ?? '').trim();
    if (k === 'due') return day(w) === day(g);
    return within(w, g);
  }
  if (k === 'name') return String(w ?? '').trim() === String(g ?? '').trim();
  if (k === 'status') return clickupStatus(w) === clickupStatus(g);
  // ClickUp moves a date without a time to an hour of its own on that day.
  if (k === 'due_date' || k === 'start_date') return nothing(w) ? nothing(g) : !nothing(g) && Math.abs(Number(w) - Number(g)) < (body[`${k}_time`] ? 60000 : 24 * 3600000);
  if (k === 'time_estimate') return Number(w || 0) === Number(g || 0);
  if (k === 'priority') return String((w && typeof w === 'object' ? w.id : w) ?? '') === String((g && typeof g === 'object' ? g.id : g) ?? '');
  return null;
}

/** The item says everything of `body` that can be compared. */
export const holds = (service, body, item) => fieldsOf(body).every((p) => sameField(service, p, body, item) !== false);

/**
 * Which try made `item`: the one it contradicts least, then the one it says most of. An event keeps every try of
 * its create that said something else (`tried.later`), because any of them may be the one that arrived.
 */
export function madeBy(service, tried, item) {
  if (!tried || !tried.later) return tried;
  const count = (t, as) => fieldsOf(t.body).filter((p) => sameField(service, p, t.body, item) === as).length;
  const better = (a, b) => count(b, false) - count(a, false) || count(a, true) - count(b, true);
  return [tried, ...tried.later].reduce((best, t) => (better(t, best) > 0 ? t : best));
}

/** `tried` with one more try of the same create at `ms`; one that says the same as an earlier one adds nothing. */
export function triedAgain(tried, body, ms) {
  const all = [tried, ...(tried.later || [])];
  return all.some((t) => JSON.stringify(t.body) === JSON.stringify(body)) ? tried : { ...tried, later: [...(tried.later || []), { at: ms, body }] };
}

/** What `item` says now about the fields of `body`, null for one that it doesn't have; null when the item isn't known. */
export function baseOf(body, item) {
  if (!item) return null;
  const out = {};
  for (const path of fieldsOf(body)) {
    let to = out;
    for (const k of path.slice(0, -1)) to = to[k] = to[k] || {};
    to[path.at(-1)] = at(item, path) ?? null;
  }
  return out;
}

/** As baseOf, from what the app last read of the item (`seen`): a field it didn't keep stays unknown. */
export const seenBase = (body, seen) => (seen ? baseOf(onlyFields(body, (p) => at(seen, p) !== undefined), seen) : null);

// ClickUp never says whether a date has a time, so these fields follow the date they belong to.
const FOLLOWERS = ['due_date_time', 'start_date_time'];
// Fields that only make sense together.
const PAIRS = [['start', 'end'], ['due_date', 'due_date_time'], ['start_date', 'start_date_time']];
/** The fields that go along with the one at `path`, itself included: a date and whether it has a time. */
export const withPair = (path) => (path.length === 1 && PAIRS.find((x) => x.includes(path[0]))?.map((k) => [k])) || [path];

/**
 * What is left to write of `body` now that the item is `item`: {body, lost}. `tried` is what an
 * earlier try said, `base` what the item said before the change, and `newer(path)` tells whether the
 * item changed elsewhere after that field was asked for (`newer(path, true)`: when that try is known
 * to have arrived, so its own time doesn't count). A field that nobody else touched is
 * written; one that somebody else changed later is left as it is (`lost` counts those).
 */
export function settle(service, item, { body, tried = null, base = null, newer }) {
  const ours = !!tried && fieldsOf(tried).length > 0 && holds(service, tried, item);
  const lost = new Set();
  let open = 0;
  for (const p of fieldsOf(body)) {
    const same = sameField(service, p, body, item);
    if (same !== true) open += 1;
    if (same === true || FOLLOWERS.includes(p[0])) continue;
    if (tried && at(tried, p) !== undefined && (ours || sameField(service, p, tried, item) === true)) continue;
    if (base && at(base, p) !== undefined && sameField(service, p, base, item, false) === true) continue;
    if (newer(p, ours)) lost.add(fieldKey(p));
  }
  for (const pair of PAIRS) if (pair.some((k) => lost.has(k))) for (const k of pair) if (body && k in body) lost.add(k);
  return { body: onlyFields(body, (p) => !lost.has(fieldKey(p))), lost: lost.size, written: open === 0 };
}

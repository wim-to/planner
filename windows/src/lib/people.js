// The names of the people in Notion's people properties (Wim, 2026-12-05: never a raw user id).
// A page carries a person's name only when Notion shares it; the workspace's users list names the
// rest. Who is in neither shows as "Onbekend". Same rules as the Android app.

/** A filter value for a person whose name the page doesn't carry: this prefix and the person's id. */
export const PERSON_PREFIX = 'person:';

/** {id: name} of the people the page's people properties carry a name for. */
export function pagePeople(properties) {
  const out = {};
  for (const p of Object.values(properties || {})) {
    if (!p || p.type !== 'people') continue;
    for (const u of p.people || []) if (u && u.id && u.name) out[u.id] = u.name;
  }
  return out;
}

/** {id: name} of a workspace's users list ([{id, name}]); users without a name are left out. */
export function usersMap(users) {
  const out = {};
  for (const u of users || []) if (u && u.id && u.name) out[u.id] = u.name;
  return out;
}

/** Every known name: the users lists first, then the names pages carry (a page's own name wins). */
export function knownPeople(users = {}, pages = []) {
  const out = { ...users };
  for (const map of pages) Object.assign(out, map);
  return out;
}

/** A person's name: the one given, else the known one, else `unknown`. */
export const personName = (id, names, unknown, given = '') => given || (id && names && names[id]) || unknown;

/** A people property's names, joined with ", " ('' when nobody is in it). */
export function peopleText(prop, names, unknown) {
  return ((prop && prop.people) || []).map((u) => personName(u && u.id, names, unknown, u && u.name)).join(', ');
}

/**
 * The choices of a people picker: the workspace's users, then the people known only from pages,
 * sorted by name, then the current value when it is neither (shown as `unknown`). Each {id, name}.
 */
export function peopleOptions(users, names, value, unknown) {
  const out = [];
  const seen = new Set();
  for (const u of users || []) {
    if (!u || !u.id || seen.has(u.id)) continue;
    seen.add(u.id);
    out.push({ id: u.id, name: personName(u.id, names, unknown, u.name) });
  }
  const extra = Object.entries(names || {})
    .filter(([id]) => !seen.has(id))
    .map(([id, name]) => ({ id, name }))
    .sort((a, b) => a.name.localeCompare(b.name));
  for (const x of extra) {
    seen.add(x.id);
    out.push(x);
  }
  if (value && !seen.has(value)) out.push({ id: value, name: unknown });
  return out;
}

/** A people filter value (a name, or PERSON_PREFIX + id) as shown: the name, or the known name, else `unknown`. */
export function personFacetText(value, names, unknown) {
  const v = String(value || '');
  return v.startsWith(PERSON_PREFIX) ? personName(v.slice(PERSON_PREFIX.length), names, unknown) : v;
}

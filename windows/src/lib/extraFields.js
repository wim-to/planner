// Extra fields of a project's time database (Time Tracker's "extra properties", the same shape in
// the synced settings: `project.time.extraProps = [{propName, type, required, defaultValue}]`).
// Each is a Notion property the user picks in Settings; it is shown on the timer forms, written at
// start, saved while the timer runs and read back from Notion. Same rules as the Android app
// (data/model/ExtraFields.kt) and as Time Tracker (windows/src/lib/notionValues.js).

import { offsetISO } from './dates.js';

export const MAX_EXTRA_PROPS = 5;

/** Property types Notion can write and Planner offers as extra fields (not computed ones, not the title). */
export const WRITABLE_EXTRA_TYPES = ['rich_text', 'number', 'select', 'multi_select', 'status', 'date', 'checkbox', 'url', 'email', 'phone_number', 'people', 'relation', 'files'];

/** One stored extra field, or null. A bare string (old Time Tracker settings) is a field name. Unknown keys are kept. */
export function normalizeExtraProp(ep) {
  const x = typeof ep === 'string' ? { propName: ep } : ep;
  if (!x || typeof x !== 'object' || typeof x.propName !== 'string' || !x.propName) return null;
  const out = { ...x, propName: x.propName, type: typeof x.type === 'string' && x.type ? x.type : null, required: x.required === true };
  out.defaultValue = typeof x.defaultValue === 'string' ? x.defaultValue : null;
  return out;
}

/** The stored list: valid fields, each property once, at most five. */
export function normalizeExtraProps(list) {
  const seen = new Set();
  return (Array.isArray(list) ? list : [])
    .map(normalizeExtraProp)
    .filter((ep) => ep && !seen.has(ep.propName) && seen.add(ep.propName))
    .slice(0, MAX_EXTRA_PROPS);
}

/** The properties a field can be: writable types, not one the time tracking itself uses. */
export function extraPropChoices(schema, cfg) {
  const own = new Set([cfg.title, cfg.date, cfg.status, cfg.taskRelation, cfg.opdracht].filter(Boolean));
  return ((schema && schema.props) || []).filter((p) => WRITABLE_EXTRA_TYPES.includes(p.type) && !own.has(p.name)).map((p) => ({ name: p.name, type: p.type }));
}

/**
 * The fields that can be shown, with their live type from the schema (the schema wins over the
 * stored type), and how many configured fields can't be shown (renamed, deleted or no longer
 * writable in Notion). `options` are filled in later (select/status/people/relation).
 */
export function extraFieldDefs(extraProps, schema) {
  const props = new Map(((schema && schema.props) || []).map((p) => [p.name, p]));
  const defs = [];
  let missing = 0;
  for (const ep of extraProps || []) {
    const p = props.get(ep.propName);
    if (!p || !WRITABLE_EXTRA_TYPES.includes(p.type)) {
      missing += 1;
      continue;
    }
    const options = ['select', 'multi_select', 'status'].includes(p.type) ? (p.options || []).map((o) => ({ id: o.name, name: o.name })) : [];
    defs.push({ name: ep.propName, type: p.type, required: ep.required === true, defaultValue: ep.defaultValue ?? null, options, relationDb: p.relationDb || null });
  }
  return { defs, missing };
}

/** The neutral input value for a type. */
export function emptyValueFor(type) {
  if (type === 'checkbox') return false;
  if (type === 'multi_select') return [];
  return '';
}

/**
 * A stored value in the input shape of `type`. Values synced from Android (a default value) are
 * strings: multi-select and people as comma-separated names/ids, a checkbox as "true"/"false".
 */
export function coerceInputValue(type, value) {
  if (value == null) return emptyValueFor(type);
  const list = () => (Array.isArray(value) ? value : String(value).split(',')).map((v) => String(v).trim()).filter(Boolean);
  switch (type) {
    case 'multi_select':
      return list();
    case 'checkbox':
      return typeof value === 'boolean' ? value : String(value).trim().toLowerCase() === 'true';
    case 'people':
    case 'relation':
      return list()[0] ?? '';
    default:
      return Array.isArray(value) ? value.join(',') : String(value);
  }
}

/** An input value as a stored default value (text, as Android stores it), or null when empty. */
export function defaultString(type, value) {
  if (type === 'checkbox') return value === true ? 'true' : null;
  if (type === 'multi_select') return Array.isArray(value) && value.length ? value.join(',') : null;
  const s = String(value ?? '').trim();
  return s || null;
}

// "3,5" is three and a half, as on the phone.
const numberOf = (value) => parseFloat(String(value ?? '').replace(',', '.'));

/** True when a value counts as "not filled in" (a required field blocks Stop). A checkbox is never empty. */
export function isEmptyValue(type, value) {
  if (type === 'checkbox') return false;
  if (type === 'multi_select') return !Array.isArray(value) || value.length === 0;
  if (type === 'number') return !Number.isFinite(numberOf(value));
  return String(value ?? '').trim() === '';
}

/** The address Notion gives a file that is uploaded to it: signed, and good for an hour only, so never a link to write. */
export const isNotionFile = (url) => /[?&]X-Amz-(Signature|Expires|Credential)=/i.test(String(url || ''));

/** A Notion property value for an input value, or null when it is empty. */
export function buildPropertyValue(type, value) {
  const text = String(value ?? '').trim();
  switch (type) {
    case 'rich_text':
      return text ? { rich_text: [{ type: 'text', text: { content: text } }] } : null;
    case 'number': {
      const n = numberOf(value);
      return Number.isFinite(n) ? { number: n } : null;
    }
    case 'select':
      return text ? { select: { name: text } } : null;
    case 'status':
      return text ? { status: { name: text } } : null;
    case 'multi_select':
      return Array.isArray(value) && value.length ? { multi_select: value.map((name) => ({ name })) } : null;
    case 'date': {
      // From <input type="datetime-local"> (local time) or a date "YYYY-MM-DD".
      if (!text) return null;
      if (/^\d{4}-\d{2}-\d{2}$/.test(text)) return { date: { start: text } };
      const d = new Date(text);
      return Number.isNaN(d.getTime()) ? null : { date: { start: offsetISO(d) } };
    }
    case 'checkbox':
      return { checkbox: value === true || String(value).toLowerCase() === 'true' };
    case 'url':
      return text ? { url: text } : null;
    case 'email':
      return text ? { email: text } : null;
    case 'phone_number':
      return text ? { phone_number: text } : null;
    case 'people':
      return text ? { people: [{ id: text }] } : null;
    case 'relation':
      return text ? { relation: [{ id: text }] } : null;
    case 'files':
      // Notion needs a name; the URL itself is the clearest one.
      return text ? { files: [{ name: text.slice(0, 100), type: 'external', external: { url: text } }] } : null;
    default:
      return null;
  }
}

/** The value that empties a property in Notion (an edit that clears a field). */
export function emptyPropertyValue(type) {
  switch (type) {
    case 'rich_text':
      return { rich_text: [] };
    case 'multi_select':
      return { multi_select: [] };
    case 'people':
      return { people: [] };
    case 'relation':
      return { relation: [] };
    case 'files':
      return { files: [] };
    case 'checkbox':
      return { checkbox: false };
    case 'select':
    case 'status':
    case 'url':
    case 'email':
    case 'phone_number':
    case 'number':
    case 'date':
      return { [type]: null };
    default:
      return null;
  }
}

const pad = (n) => String(n).padStart(2, '0');
function isoToLocalInput(iso) {
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) return iso;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** A page's property value in the input shape (the reverse of buildPropertyValue). */
export function parsePropertyValue(type, prop) {
  if (!prop) return emptyValueFor(type);
  const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');
  switch (type) {
    case 'rich_text':
      return plain(prop.rich_text);
    case 'number':
      return typeof prop.number === 'number' ? String(prop.number) : '';
    case 'select':
      return prop.select?.name ?? '';
    case 'status':
      return prop.status?.name ?? '';
    case 'multi_select':
      return (prop.multi_select || []).map((o) => o.name);
    case 'date':
      return prop.date?.start ? isoToLocalInput(prop.date.start) : '';
    case 'checkbox':
      return !!prop.checkbox;
    case 'url':
      return prop.url ?? '';
    case 'email':
      return prop.email ?? '';
    case 'phone_number':
      return prop.phone_number ?? '';
    case 'people':
      return prop.people?.[0]?.id ?? '';
    case 'relation':
      return prop.relation?.[0]?.id ?? '';
    case 'files': {
      const f = prop.files?.[0];
      return f?.external?.url ?? f?.file?.url ?? '';
    }
    default:
      return emptyValueFor(type);
  }
}

/** The extra values on a Notion page, for the configured fields (by the property's own type on the page). */
export function extraValuesFromPage(page, extraProps) {
  const p = (page && page.properties) || {};
  const out = {};
  for (const ep of extraProps || []) {
    const prop = p[ep.propName];
    if (prop && WRITABLE_EXTRA_TYPES.includes(prop.type)) out[ep.propName] = parsePropertyValue(prop.type, prop);
  }
  return out;
}

/** The start values of the fields of a new timer: the default value when one is set, else empty. */
export function initialExtraValues(defs, given = {}) {
  const out = {};
  for (const d of defs) out[d.name] = d.name in given ? given[d.name] : d.defaultValue != null ? coerceInputValue(d.type, d.defaultValue) : emptyValueFor(d.type);
  return out;
}

/**
 * The Notion properties for the extra values. At start (`clear` false) empty fields are left out
 * so Notion keeps its own defaults; an edit (`clear` true) writes an emptied field as empty.
 */
export function extraProperties(defs, values, { clear = false } = {}) {
  const props = {};
  for (const d of defs) {
    if (!values || !(d.name in values) || (d.type === 'files' && isNotionFile(values[d.name]))) continue;
    const v = buildPropertyValue(d.type, values[d.name]);
    if (v) props[d.name] = v;
    else if (clear) {
      const empty = emptyPropertyValue(d.type);
      if (empty) props[d.name] = empty;
    }
  }
  return props;
}

/**
 * A Notion task's simple properties edited in the task panel: the Notion values of the fields
 * whose value differs from `saved` (an emptied field clears the property). Same as Android's
 * TaskProps.diff.
 */
export function changedProperties(defs, saved, values) {
  const changed = defs.filter((d) => JSON.stringify((saved || {})[d.name] ?? null) !== JSON.stringify((values || {})[d.name] ?? null));
  return extraProperties(changed, values, { clear: true });
}

/** A task's `properties` with Notion values written over them (each keeps its type). */
export function withProperties(properties, written) {
  const out = { ...(properties || {}) };
  for (const [name, v] of Object.entries(written || {})) out[name] = { ...(out[name] || {}), ...v, type: Object.keys(v)[0] };
  return out;
}

/** The names of required fields that are empty (they block Stop). */
export function missingRequired(defs, values) {
  return defs.filter((d) => d.required && isEmptyValue(d.type, (values || {})[d.name])).map((d) => d.name);
}

/**
 * Values with every required, empty relation field filled in when it has exactly one option (an
 * active "opdracht", say): the stop then needs no question. `defs` carry their options.
 */
export function autoFillRelations(defs, values) {
  const out = { ...(values || {}) };
  for (const d of defs) {
    if (d.type !== 'relation' || !d.required || !isEmptyValue(d.type, out[d.name])) continue;
    if (Array.isArray(d.options) && d.options.length === 1) out[d.name] = d.options[0].id;
  }
  return out;
}

/** Pause after the last change of an extra field before it is saved to Notion. */
export const EXTRA_AUTOSAVE_DELAY_MS = 600;

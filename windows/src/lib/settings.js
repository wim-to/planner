// The synced settings document (docs/planner-spec.md, section 3) and its migration. Every device
// reads and writes the same shape; unknown keys (for example `calsync`, or keys a newer app adds)
// are kept as they are so no device throws away another device's settings.

import { normalizeExtraProps } from './extraFields.js';
import { DATE_FORMATS, TIME_FORMATS } from './format.js';
import { normalizeLang } from './language.js';
import { normalizeToggl } from './toggl.js';
import { normalizeNotes } from './meetingNotes.js';
import { normalizeWeekGoal } from './weekGoal.js';
import { normalizeRoutineCats } from './routineEvents.js';
import { normalizeRoutineSources } from './routineSources.js';

/** The calendar's views, in the order every list of them has. */
export const VIEWS = ['month', 'week', '3day', 'day', 'schedule'];
export const ROUNDING = [0, 5, 10, 15, 30];
/** Google Calendar's event colours, in Google's order, so the Planner looks like the calendar it writes to. */
export const GOOGLE_COLORS = [
  ['tomato', '#D50000'],
  ['flamingo', '#E67C73'],
  ['tangerine', '#F4511E'],
  ['banana', '#F6BF26'],
  ['sage', '#33B679'],
  ['basil', '#0B8043'],
  ['peacock', '#039BE5'],
  ['blueberry', '#3F51B5'],
  ['lavender', '#7986CB'],
  ['grape', '#8E24AA'],
  ['graphite', '#616161'],
];
/**
 * Google Calendar's 24 calendar colours, in the order of Google's own picker: the name, the colour
 * Google shows, its `colorId` in the calendar list and the old colour the API still reports for it
 * (`backgroundColor`). The eleven event colours are among them, with the same colour.
 */
export const CALENDAR_COLORS = [
  ['radicchio', '#AD1457', '21', '#CCA6AC'],
  ['cherryBlossom', '#D81B60', '22', '#F691B2'],
  ['tomato', '#D50000', '3', '#F83A22'],
  ['flamingo', '#E67C73', '2', '#D06B64'],
  ['tangerine', '#F4511E', '4', '#FA573C'],
  ['pumpkin', '#EF6C00', '5', '#FF7537'],
  ['mango', '#F09300', '6', '#FFAD46'],
  ['banana', '#F6BF26', '12', '#FAD165'],
  ['citron', '#E4C441', '11', '#FBE983'],
  ['avocado', '#C0CA33', '10', '#B3DC6C'],
  ['pistachio', '#7CB342', '9', '#7BD148'],
  ['sage', '#33B679', '13', '#92E1C0'],
  ['basil', '#0B8043', '8', '#16A765'],
  ['eucalyptus', '#009688', '7', '#42D692'],
  ['peacock', '#039BE5', '14', '#9FE1E7'],
  ['cobalt', '#4285F4', '15', '#9FC6E7'],
  ['blueberry', '#3F51B5', '16', '#4986E7'],
  ['lavender', '#7986CB', '17', '#9A9CFF'],
  ['wisteria', '#B39DDB', '18', '#B99AFF'],
  ['amethyst', '#9E69AF', '24', '#A47AE2'],
  ['grape', '#8E24AA', '23', '#CD74E6'],
  ['graphite', '#616161', '19', '#C2C2C2'],
  ['birch', '#A79B8E', '20', '#CABDBF'],
  ['cocoa', '#795548', '1', '#AC725E'],
];
/** The colours new projects get in turn: neighbours differ clearly. */
export const PROJECT_COLORS = ['#039BE5', '#0B8043', '#F4511E', '#8E24AA', '#D50000', '#3F51B5', '#F6BF26', '#E67C73', '#33B679', '#7986CB', '#616161'];

export function defaultSettings() {
  return {
    v: 1,
    theme: 'system',
    lang: 'nl',
    weekStart: 1,
    hours: { from: 7, to: 20 },
    view: 'week',
    cal: {},
    projects: [],
    groupByProject: false,
    dateFormat: DATE_FORMATS[0],
    timeFormat: TIME_FORMATS[0],
    showNotionLink: true,
    showArchiveAction: true,
    showStats: true,
  };
}

const isHex = (v) => typeof v === 'string' && /^#[0-9a-f]{6}$/i.test(v);
const str = (v, fallback = '') => (typeof v === 'string' ? v : fallback);
const strOrNull = (v) => (typeof v === 'string' && v ? v : null);
const int = (v, min, max, fallback) => (Number.isInteger(v) && v >= min && v <= max ? v : fallback);

/**
 * The account a source, time database or Toggl setting uses (spec section 3, `acct`): "0" or an id
 * the Planner server gave out ("a" + 10 lowercase letters and digits); Google Tasks also "main".
 */
export const isAcct = (v, allowMain = false) => v === '0' || (typeof v === 'string' && /^a[a-z0-9]{10}$/.test(v)) || (allowMain && v === 'main');
/** `x` with a valid `acct` kept and an invalid one dropped (missing = account "0", or the main Google account). */
export function withAcct(x, allowMain = false) {
  if (!('acct' in x) || isAcct(x.acct, allowMain)) return x;
  const { acct: _acct, ...rest } = x;
  return rest;
}
/** The account of a Notion, ClickUp or Toggl thing: its `acct`, else "0". */
export const acctOf = (x) => (x && isAcct(x.acct) ? x.acct : '0');
/** The Google account of a Google Tasks source: its extra account, or "main". */
export const googleAcctOf = (x) => (x && isAcct(x.acct) ? x.acct : 'main');

/**
 * What ClickUp's due date is: the deadline (default) or the planning. Since 2026-12-28 `planFrom`
 * and `dueFrom` say it for every source (lib/taskDates.js); this stays for older versions of the app.
 */
const dateIs = (v) => (v === 'planning' ? 'planning' : 'deadline');
/** `openOnly` ("Alleen onvoltooide taken"): load only open tasks; on unless switched off. */
const openOnly = (s) => s.openOnly !== false;

function normalizeSource(s) {
  if (!s || typeof s !== 'object') return null;
  if (s.type === 'notion' && typeof s.db === 'string' && s.db) {
    // `manual`: the planning and deadline are exactly the ones chosen (no guess).
    // `mine`: only tasks whose people property `assignee` holds the signed-in Notion user.
    // `doneStatus` ("Status bij voltooien"): the Complete group's status a ticked-off task gets (lib/taskCompletion.js).
    return withAcct({ ...s, type: 'notion', db: s.db, title: str(s.title), planning: strOrNull(s.planning), deadline: strOrNull(s.deadline), manual: s.manual === true, mine: s.mine === true, assignee: strOrNull(s.assignee), openOnly: openOnly(s), doneStatus: strOrNull(s.doneStatus) });
  }
  if (s.type === 'clickup' && ['workspace', 'space', 'folder', 'list'].includes(s.level) && s.id != null) {
    return withAcct({ ...s, type: 'clickup', level: s.level, id: String(s.id), title: str(s.title), mine: s.mine !== false, dateIs: dateIs(s.dateIs), openOnly: openOnly(s) });
  }
  if (s.type === 'gtasks' && typeof s.id === 'string' && s.id) {
    return withAcct({ ...s, type: 'gtasks', id: s.id, title: str(s.title), dateIs: 'planning', openOnly: openOnly(s) }, true);
  }
  return null;
}

function normalizeTime(t) {
  if (!t || typeof t !== 'object' || typeof t.db !== 'string' || !t.db) return null;
  // "Opdracht" is no longer a field of its own: an old one becomes a required
  // extra field of type relation, first in the list.
  let extraProps = normalizeExtraProps(t.extraProps);
  const opdracht = strOrNull(t.opdracht);
  if (opdracht && !extraProps.some((ep) => ep.propName === opdracht)) extraProps = normalizeExtraProps([{ propName: opdracht, type: 'relation', required: true, defaultValue: null }, ...extraProps]);
  return withAcct({
    ...t,
    db: t.db,
    title: str(t.title),
    date: str(t.date),
    status: str(t.status),
    running: str(t.running),
    done: str(t.done),
    taskRelation: strOrNull(t.taskRelation),
    opdracht: null,
    roundingMinutes: ROUNDING.includes(t.roundingMinutes) ? t.roundingMinutes : 15,
    descriptionRequired: t.descriptionRequired === true,
    // Only kept once it was set, so an older document stays as it was.
    ...(t.taskRequired !== undefined ? { taskRequired: t.taskRequired === true } : {}),
    // "Gefactureerd" and "mark completed entries invoiced at once" (Wim, 2026-12-08), only once set.
    ...(t.invoiced !== undefined ? { invoiced: str(t.invoiced) } : {}),
    ...(t.invoiceOnStop !== undefined ? { invoiceOnStop: t.invoiceOnStop === true } : {}),
    extraProps,
  });
}

/** A list of routine category names: trimmed, each once, "" (Geen categorie) allowed. */
export function normalizeCatNames(x) {
  return [...new Set((Array.isArray(x) ? x : []).filter((c) => typeof c === 'string').map((c) => c.trim()))];
}

/**
 * `legacySlotCal` is the one time slot calendar of before 2026-12-08 (top-level `slotCal`): a
 * project that has no `slotCal` key of its own yet keeps its slots there.
 */
function normalizeProject(p, i, legacySlotCal = null) {
  if (!p || typeof p !== 'object' || typeof p.id !== 'string' || !p.id) return null;
  // `hidden` (before 2026-12-05) is gone: the project filters of Taken and Tijd replaced it.
  const { hidden: _hidden, ...rest } = p;
  const out = {
    ...rest,
    id: p.id,
    name: str(p.name).trim() || `Project ${i + 1}`,
    color: isHex(p.color) ? p.color : PROJECT_COLORS[i % PROJECT_COLORS.length],
    sources: (Array.isArray(p.sources) ? p.sources : []).map(normalizeSource).filter(Boolean),
    time: normalizeTime(p.time),
    slotCal: 'slotCal' in p ? strOrNull(p.slotCal) : legacySlotCal,
    slotFree: p.slotFree === true,
  };
  // Either a Notion time database or Toggl Track (read only), never both: Notion wins.
  out.toggl = out.time ? null : normalizeToggl(p.toggl);
  // The meeting notes database (2026-12-10), only once set, so an older document stays as it was.
  if ('notes' in p) out.notes = normalizeNotes(p.notes);
  // The weekly goal in hours (2026-12-15, lib/weekGoal.js), only once set; null = no goal.
  if ('weekGoal' in p) out.weekGoal = normalizeWeekGoal(p.weekGoal);
  // The routine categories this project holds (2026-12-15, lib/routineEvents.js routineProject), only once set.
  if ('routineCats' in p) out.routineCats = normalizeCatNames(p.routineCats);
  // The project's own routine databases (2026-12-16, lib/routineSources.js), only once set.
  if ('routineSources' in p) out.routineSources = normalizeRoutineSources(p.routineSources);
  return out;
}

/**
 * The first day of the week as stored: 0 = Sunday, 1 = Monday … 6 = Saturday. 7 is read as Sunday
 * (Android wrote it that way before); anything else is Monday.
 */
export function normalizeWeekStart(value) {
  if (value === 7) return 0;
  return Number.isInteger(value) && value >= 0 && value <= 6 ? value : 1;
}

/** Any stored, synced or imported value -> a valid settings document (v1). */
export function normalizeSettings(input) {
  const d = defaultSettings();
  const x = input && typeof input === 'object' && !Array.isArray(input) ? input : {};
  const out = { ...x, v: 1 };
  out.theme = ['system', 'light', 'dark'].includes(x.theme) ? x.theme : d.theme;
  out.lang = normalizeLang(x.lang);
  out.weekStart = normalizeWeekStart(x.weekStart);
  const from = int(x.hours?.from, 0, 23, d.hours.from);
  const to = int(x.hours?.to, 1, 24, d.hours.to);
  out.hours = to > from ? { from, to } : d.hours;
  out.view = VIEWS.includes(x.view) ? x.view : d.view;
  out.cal = {};
  if (x.cal && typeof x.cal === 'object') {
    for (const [id, c] of Object.entries(x.cal)) {
      if (!c || typeof c !== 'object') continue;
      out.cal[id] = { ...c, on: c.on !== false, color: isHex(c.color) ? c.color : null };
    }
  }
  // The one time slot calendar of before 2026-12-08 (top-level `slotCal`) goes to each project that
  // has none of its own yet, and is then no longer kept (Wim, 2026-12-15, structure analysis 7).
  const legacySlotCal = strOrNull(x.slotCal);
  delete out.slotCal;
  const seen = new Set();
  out.projects = (Array.isArray(x.projects) ? x.projects : [])
    .map((p, i) => normalizeProject(p, i, legacySlotCal))
    .filter((p) => p && !seen.has(p.id) && seen.add(p.id));
  out.groupByProject = x.groupByProject === true;
  // Time Tracker's display settings: date and time format. "Openen in Notion" and delete are always
  // on time entries (Wim, 2026-12-16: the two switches are gone); the keys stay for older apps.
  out.dateFormat = DATE_FORMATS.includes(x.dateFormat) ? x.dateFormat : d.dateFormat;
  out.timeFormat = TIME_FORMATS.includes(x.timeFormat) ? x.timeFormat : d.timeFormat;
  out.showNotionLink = true;
  out.showArchiveAction = true;
  // The summary strip on top of Routines, Taken and Tijd (Weergave › Overzicht bovenaan, lib/stats.js).
  out.showStats = x.showStats !== false;
  // Written by versions before 2026-12-29, for their Compact list; kept for those, no longer used.
  if ('compactOrder' in x) out.compactOrder = Array.isArray(x.compactOrder) ? x.compactOrder.filter((k) => typeof k === 'string') : [];
  // The user's order of the calendars (Settings › Agenda's › Volgorde, lib/calendars.js): ids.
  if ('calOrder' in x) out.calOrder = Array.isArray(x.calOrder) ? x.calOrder.filter((k) => typeof k === 'string') : [];
  // The user's order of the routines and their categories (Settings › Routines › Volgorde, lib/routines.js): ids and names.
  if ('routineOrder' in x) out.routineOrder = Array.isArray(x.routineOrder) ? x.routineOrder.filter((k) => typeof k === 'string') : [];
  if ('routineCatOrder' in x) out.routineCatOrder = Array.isArray(x.routineCatOrder) ? x.routineCatOrder.filter((k) => typeof k === 'string' && k) : [];
  // The home location: the weather's place for an item without one (lib/weather.js); only once set.
  if ('home' in x) out.home = str(x.home).trim();
  // Save as default of Taken, Routines and Tijd (lib/listDefaults.js): per list its texts, as the
  // phone writes them; only once one was saved.
  if ('listDefaults' in x) out.listDefaults = normalizeListDefaults(x.listDefaults);
  // Routines (lib/routines.js): the Notion account and the two databases; nothing else about them is
  // kept here, the routines and their log live in Notion.
  if ('routines' in x) out.routines = normalizeRoutinesConf(x.routines);
  return out;
}

/** Settings' `listDefaults`: {list: {key: text}}, text values only (any list, so a newer app's stay). */
export function normalizeListDefaults(x) {
  const out = {};
  if (!x || typeof x !== 'object' || Array.isArray(x)) return out;
  for (const [tab, m] of Object.entries(x)) {
    if (!m || typeof m !== 'object' || Array.isArray(m)) continue;
    out[tab] = Object.fromEntries(Object.entries(m).filter(([, v]) => typeof v === 'string'));
  }
  return out;
}

/**
 * Settings' `routines`: {acct, db, log, dbTitle, logTitle, cats} with the ids as strings, or null when
 * unset. `cats`: per category its calendar, busy/free, colour and length (lib/routineEvents.js).
 */
export function normalizeRoutinesConf(r) {
  if (!r || typeof r !== 'object') return null;
  const str = (v) => (typeof v === 'string' && v ? v : null);
  const out = { acct: str(r.acct) || '0', db: str(r.db), log: str(r.log), dbTitle: str(r.dbTitle) || '', logTitle: str(r.logTitle) || '', cats: normalizeRoutineCats(r.cats) };
  // Without databases the category settings stay (the last routine source went, lib/routineSources.js).
  return out.db || out.log || Object.keys(out.cats).length ? out : null;
}

const PLAN_RE = /plan|gepland|inplan|schedul|werkdatum|do date/i;
const DEADLINE_RE = /deadline|due|vervaldatum|einddatum|uiterlijk/i;

/** Guesses the planning and deadline date properties from their names (spec section 3). */
export function guessDateProps(dateProps) {
  const planning = dateProps.find((n) => PLAN_RE.test(n)) || dateProps[0] || null;
  const deadline = dateProps.find((n) => n !== planning && DEADLINE_RE.test(n)) || null;
  return { planning, deadline };
}

/** The service a source's tasks come from: Google Tasks uses a Google sign-in. */
export const sourceAccount = (src) => (src && src.type === 'gtasks' ? 'google' : src && src.type);

/**
 * True when the account a source (or time database, Toggl setting: pass its service) uses is
 * connected. `accounts` is the platform's accounts() answer (with `list`).
 */
export function accountConnected(accounts, service, acct) {
  if (!accounts) return false;
  if (service === 'google') {
    if (!accounts.google?.connected) return false;
    if (!acct || acct === 'main') return true;
  }
  const list = accounts.list && accounts.list[service];
  // Without account lists (an older answer), the connection itself counts.
  if (!Array.isArray(list)) return !!accounts[service]?.connected;
  return list.some((a) => a.acct === (acct || '0') && !a.expired);
}

/**
 * True when that account's sign-in ran out: it is still the user's, so what was loaded with it stays
 * until it signs in again. An expired main Google account takes the others' sign-ins along.
 */
export function accountExpired(accounts, service, acct) {
  if (!accounts) return false;
  if (!accounts.google?.connected) return !!accounts.google?.expired;
  return !!(accounts.list?.[service] || []).find((a) => a.acct === (acct || '0'))?.expired;
}

/** True when that account was disconnected (here or on another device): nothing of it belongs here. */
export function accountGone(accounts, service, acct) {
  if (!accounts?.google?.connected || (service === 'google' && (!acct || acct === 'main'))) return false;
  const list = accounts.list?.[service];
  return Array.isArray(list) && !list.some((a) => a.acct === (acct || '0'));
}

/** True when a source's account is connected. */
export const sourceConnected = (accounts, src) => (src.type === 'gtasks' ? accountConnected(accounts, 'google', googleAcctOf(src)) : accountConnected(accounts, src.type, acctOf(src)));

/** The planning and deadline properties a Notion source uses: the chosen ones, else the guess. */
export function sourceFields(source, dateProps) {
  if (source.manual) {
    const planning = source.planning && dateProps.includes(source.planning) ? source.planning : null;
    const deadline = source.deadline && dateProps.includes(source.deadline) && source.deadline !== planning ? source.deadline : null;
    return { planning, deadline };
  }
  // A source from before the choice was manual: the stored names, else the guess.
  const guess = guessDateProps(dateProps);
  const planning = source.planning && dateProps.includes(source.planning) ? source.planning : guess.planning;
  let deadline = source.deadline && dateProps.includes(source.deadline) ? source.deadline : guess.deadline;
  if (deadline === planning) deadline = null;
  return { planning, deadline };
}

/** The chosen planning or deadline property of a Notion source that the database no longer has, or null. */
export function missingDateProp(source, dateProps) {
  if (!source.manual) return null;
  return [source.planning, source.deadline].find((name) => name && !dateProps.includes(name)) || null;
}

export const newId = () => Math.random().toString(36).slice(2, 10);

/**
 * The colour the next new project gets: the first of PROJECT_COLORS no project has yet, so a new
 * project never looks like an existing one (AI testers, 2026-12-11); once all are taken, they
 * come round again in turn (Android `SettingsCodec.nextProjectColor`).
 */
export function nextProjectColor(projects) {
  const used = new Set(projects.map((p) => String(p.color || '').toUpperCase()));
  return PROJECT_COLORS.find((c) => !used.has(c)) || PROJECT_COLORS[projects.length % PROJECT_COLORS.length];
}

export function newProject(settings, name) {
  return {
    id: newId(),
    name,
    color: nextProjectColor(settings.projects),
    sources: [],
    time: null,
    toggl: null,
    slotCal: null,
    slotFree: false,
  };
}

/** The JSON for "Exporteren". */
export const exportSettings = (settings) => JSON.stringify({ planner: 'settings', exportedAt: new Date().toISOString(), data: settings }, null, 2);

/** Reads an "Importeren" file: the export format, or a bare settings document. Throws on garbage. */
export function importSettings(text) {
  const parsed = JSON.parse(text);
  const data = parsed && parsed.planner === 'settings' ? parsed.data : parsed;
  if (!data || typeof data !== 'object' || Array.isArray(data) || (data.v !== undefined && data.v !== 1)) throw new Error('Not a Planner settings file');
  if (!Array.isArray(data.projects) && !data.cal && !data.theme) throw new Error('Not a Planner settings file');
  return normalizeSettings(data);
}

/** The default view on this screen: a phone (under 600 px) shows 3 days instead of a week, which
 *  would be too narrow to read. A view the user picked on this device always wins. */
export function defaultView(view, width) {
  return width < 600 && view === 'week' ? '3day' : view;
}

// The day line (Wim, 2026-12-09; redesigned 2026-12-10): all-day events of compact calendars, a
// whole day out of office and the working location show on one quiet line at the date, as an icon
// and a name, instead of taking a row in the all-day row.
//
// Every calendar can be compact (`compact` on `cal.<id>`; on by default for Google's holiday
// calendars and the birthdays calendars) with an icon of its own (`icon`, one of COMPACT_ICONS).
// Out of office and working location are Google event types of a person's calendar: each has its
// own switch on that calendar's page (`away`, `location`, on unless false). Every compact calendar
// and every switched-on type of a calendar is one entry of the Compact list in Settings ›
// Agenda's; its order (`compactOrder`, entry keys) is the order of the icons everywhere. One icon
// per entry and day; nothing merges across entries (Wim, 2026-12-10). Spec section 3.
// Android: data/model/DayLabels.kt.

import { isBirthdays } from './google.js';
import { AWAY, WORK_LOCATION } from './statusEvents.js';

/** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
export const HOLIDAYS = '#holiday@group.v.calendar.google.com';

export const isHolidays = (calId) => typeof calId === 'string' && calId.endsWith(HOLIDAYS);

/** Compact without a choice of the user's: Google's holiday calendars and the birthdays calendars. */
export const compactByDefault = (calId) => isHolidays(calId) || isBirthdays(calId);

/** "Compact tonen" for calendar `id`: the user's choice (`cal.<id>.compact`), else the default. */
export function compactOn(settings, id) {
  const c = settings?.cal?.[id]?.compact;
  return typeof c === 'boolean' ? c : compactByDefault(id);
}

/**
 * The icons a compact calendar can take, by their key in the settings (the same keys on Android;
 * the plane and the house are kept for out of office and working location).
 */
export const COMPACT_ICONS = [
  'cake', 'flag', 'celebration', 'gift', 'school', 'beach', 'recycle', 'trash',
  'sport', 'fitness', 'music', 'ticket', 'star', 'heart', 'pets', 'people',
  'health', 'money', 'food', 'leaf', 'tree', 'car', 'luggage', 'event',
];

/** The icon of a compact calendar the user didn't choose one for. */
export const defaultIcon = (calId) => (isBirthdays(calId) ? 'cake' : isHolidays(calId) ? 'flag' : 'event');

/** A calendar's icon on the day line: its `icon` when it is a known one, else the default. */
export function calIcon(settings, id) {
  const i = settings?.cal?.[id]?.icon;
  return COMPACT_ICONS.includes(i) ? i : defaultIcon(id);
}

/** The event types with a switch of their own on a calendar's page. */
export const TYPES = ['away', 'location'];

/**
 * Whether a calendar can hold out of office and working location. Google keeps them on primary
 * calendars of some accounts only (Google Workspace) and the Calendar API has no flag for it (Wim,
 * 2026-12-10): `seen` (such an event of the calendar was loaded) always counts; otherwise only the
 * account's own primary calendar with an address that isn't a personal Gmail one.
 */
export function hasTypes(cal, seen = false) {
  if (!cal || cal.birthdays || cal.device) return false;
  if (seen) return true;
  return cal.primary === true && !/@(gmail|googlemail)\.com$/i.test(String(cal.id || ''));
}

/** The ids of the calendars with an out of office or working location among `events`. */
export const typeCalendars = (events) => new Set((events || []).filter((e) => e.eventType === AWAY || e.eventType === WORK_LOCATION).map((e) => e.calId));

/** Whether `type` ('away' or 'location') of calendar `id` is compact: on unless switched off. */
export const typeOn = (settings, id, type) => settings?.cal?.[id]?.[type] !== false;

/** The key of an entry of the Compact list: the calendar's id, with "::away" or "::location" for a type. */
export const entryKey = (calId, kind) => (kind === 'away' || kind === 'location' ? `${calId}::${kind}` : calId);

/**
 * The entries of the Compact list, in their order: every compact calendar (shown or not: its row
 * has the switch to show it), and out of office and working location of every shown calendar that
 * has them and has them on. Each is {key, calId, kind ('calendar', 'away' or 'location'), cal}.
 * `calendars` are the calendars Settings lists, `shown(id)` whether one is on, `seen` the ids from typeCalendars. Entries not in `compactOrder` yet follow the listed ones:
 * birthdays, holidays, out of office, other calendars, working location, each in the list's order.
 */
export function compactEntries(settings, calendars, shown = () => true, seen = new Set()) {
  const out = [];
  for (const cal of calendars || []) {
    if (compactOn(settings, cal.id)) out.push({ key: cal.id, calId: cal.id, kind: 'calendar', cal });
    if (hasTypes(cal, seen.has(cal.id)) && shown(cal.id)) for (const t of TYPES) if (typeOn(settings, cal.id, t)) out.push({ key: entryKey(cal.id, t), calId: cal.id, kind: t, cal });
  }
  const rank = entryRank(settings);
  return out.map((e, i) => ({ e, i })).sort((a, b) => rank(a.e.key) - rank(b.e.key) || a.i - b.i).map((x) => x.e);
}

/** Where an entry not in `compactOrder` goes: after the listed ones, by kind. */
function defaultRank(key) {
  const [calId, kind] = String(key).split('::');
  if (kind === 'location') return 4;
  if (kind === 'away') return 2;
  if (isBirthdays(calId)) return 0;
  if (isHolidays(calId)) return 1;
  return 3;
}

/** A function giving an entry key's place in the icon order (`compactOrder` first, then by kind). */
export function entryRank(settings) {
  const order = Array.isArray(settings?.compactOrder) ? settings.compactOrder : [];
  const at = new Map(order.map((k, i) => [k, i]));
  return (key) => (at.has(key) ? at.get(key) : order.length + defaultRank(key));
}

/** The settings with the Compact list in the order of `keys` (the entries' keys after a move). */
export const withOrder = (settings, keys) => ({ ...settings, compactOrder: [...keys] });

/**
 * The kind of label `ev` makes on the day [d0, d1), or null when it stays an ordinary block:
 * 'location' and 'away' (out of office only when it covers the whole day; for some hours it stays a
 * striped block) when that type of its calendar is compact, 'calendar' for an all-day event of a
 * compact calendar. `compact(calId, type)` says whether a calendar (no type) or one of its types is
 * compact (without it: every type, and the calendars that are compact by default).
 */
export function labelKind(ev, d0, d1, compact = (id, type) => (type ? true : compactByDefault(id))) {
  if (!ev) return null;
  if (ev.eventType === WORK_LOCATION) return compact(ev.calId, 'location') ? 'location' : null;
  if (ev.eventType === AWAY) return (ev.allDay || (ev.start <= d0 && ev.end >= d1)) && compact(ev.calId, 'away') ? 'away' : null;
  if (ev.allDay && compact(ev.calId)) return 'calendar';
  return null;
}

/** Whether a label shows with a compact calendar's own icon (not out of office or a place). */
export const isCalendarLabel = (kind) => kind !== 'away' && kind !== 'location';

/**
 * A day's labels as groups in the icon order, one per entry of the Compact list: [{key, kind,
 * calId, items}]. Two birthdays of one calendar share its cake; out of office of two calendars are
 * two planes, each in its place in the order (Wim, 2026-12-10). `rank` from entryRank.
 */
export function labelGroups(labels, rank = (k) => defaultRank(k)) {
  const byKey = new Map();
  for (const l of labels) {
    const calId = l.event?.calId;
    const kind = isCalendarLabel(l.kind) ? 'calendar' : l.kind;
    const key = entryKey(calId, kind);
    if (!byKey.has(key)) byKey.set(key, { key, kind, calId, items: [] });
    byKey.get(key).items.push(l);
  }
  const groups = [...byKey.values()];
  const first = new Map(groups.map((g, i) => [g, i]));
  return groups.sort((a, b) => rank(a.key) - rank(b.key) || first.get(a) - first.get(b));
}

/**
 * How many of a day's `n` icons show where only icons fit `max`, and how many more there are: the
 * first `max`, and a small dot after them for the rest (Wim, 2026-12-12: hidden icons must be
 * visible, "+n" took a whole place and no counts beside icons). Android: DayLabels.iconsShown.
 */
export function iconsShown(n, max) {
  if (n <= max) return { shown: n, rest: 0 };
  return { shown: max, rest: n - max };
}

/** The room the dot after the icons takes: its gap and its own width (Android: DayLine's DOT). */
export const MORE_DOT = 4;

/**
 * How many of a day's `n` icons fit on one line `width` px wide with the dot after them when some
 * don't fit. At least one icon, so a day with something always shows it, and the dot whenever one
 * is hidden: the last icon makes room for it. Android: DayLine's iconsThatFit.
 */
export function iconsThatFit(width, n, { icon = 14, gap = 4, dot = MORE_DOT } = {}) {
  if (n === 0) return { fit: 0, dot: false };
  if (icon * n + gap * (n - 1) <= width) return { fit: n, dot: false };
  let k = 1;
  while (k < n - 1 && icon * (k + 1) + gap * (k + 1) + dot <= width) k++;
  return { fit: k, dot: true };
}

/**
 * The icons-only line never wraps (as on Android, Wim 2026-12-09): how many of `n` icons show in
 * `width` with at most `max` places, and how many are hidden behind the dot. iconsShown, or where
 * even that is too wide for the column, iconsThatFit. Android: DayLine's iconSlots.
 */
export function iconSlots(width, n, max, sizes = {}) {
  const { icon = 14, gap = 4, dot = MORE_DOT } = sizes;
  const { shown, rest } = iconsShown(n, max);
  const need = icon * shown + gap * Math.max(0, shown - 1) + (rest > 0 ? gap + dot : 0);
  if (need <= width) return { shown, rest };
  const { fit } = iconsThatFit(width, n, { icon, gap, dot });
  return { shown: fit, rest: n - fit };
}

/**
 * Whether `day` is over: before the day of `now`. Its day line's icons then fade as past events do
 * (Wim, 2026-12-10). Android: DayLine's `past`.
 */
export function pastDay(day, now = new Date()) {
  const d = new Date(day);
  const n = new Date(now);
  return new Date(d.getFullYear(), d.getMonth(), d.getDate()) < new Date(n.getFullYear(), n.getMonth(), n.getDate());
}

/**
 * A calendar's settings with "Compact tonen" `on`: the choice is kept only where it differs from
 * the default (`compact` on `cal.<id>`), so the default can still follow Google's calendars.
 */
export function withCompact(pref, id, on) {
  const { compact: _old, ...rest } = pref || { on: true, color: null };
  return on === compactByDefault(id) ? rest : { ...rest, compact: on };
}

/** A calendar's settings with `type` ('away' or 'location') compact `on`: kept only when off. */
export function withType(pref, type, on) {
  const { [type]: _old, ...rest } = pref || { on: true, color: null };
  return on ? rest : { ...rest, [type]: false };
}

/** A calendar's settings with `icon`: kept only when it differs from the calendar's default. */
export function withIcon(pref, id, icon) {
  const { icon: _old, ...rest } = pref || { on: true, color: null };
  return icon === defaultIcon(id) || !COMPACT_ICONS.includes(icon) ? rest : { ...rest, icon };
}

/**
 * The sample day on a calendar's settings page (Wim, 2026-12-12: a live preview instead of help
 * text). `compact` is "Compact tonen"; `away` and `location` are the types' switches, or null when
 * the calendar has no such types. Returns which icons stand at the date, which samples sit in the
 * all-day row and which timed blocks stay in the grid (a meeting at 10:00 always does; out of office
 * at 11:00 is a striped block when not compact). Android: DayLabels.preview.
 */
export function compactPreview({ compact, away = null, location = null }) {
  const icons = [];
  const allDay = [];
  const timed = [{ kind: 'meeting', hour: 10 }];
  (compact ? icons : allDay).push('calendar');
  if (away === true) icons.push('away');
  if (away === false) timed.push({ kind: 'away', hour: 11 });
  if (location === true) icons.push('location');
  if (location === false) allDay.push('location');
  return { icons, allDay, timed };
}

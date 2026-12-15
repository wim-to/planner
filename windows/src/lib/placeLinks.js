// The three places (docs/redesign/step4-6.md section 2): Vandaag, Plannen, Overzicht, the pages
// inside them (Alle taken, Alle routines, Alle registraties, a project page) and the links that open
// them from outside (notifications, the tray, the jump list, the website's app shortcuts). Android:
// the same links in MainActivity and the widgets.

/** The places, in the navigation's order. */
export const PLACES = ['today', 'plan', 'overview'];

/** Overzicht's three full pages, in the app's order (Taken, Routines, Tijd). */
export const ALL_PAGES = ['tasks', 'routines', 'time'];

/** A place as stored: one of PLACES, else Vandaag. */
export const normalizePlace = (x) => (PLACES.includes(x) ? x : 'today');

/**
 * Where a link goes: {place, page} with page null (the place itself), {type: 'all', which} (an
 * Overzicht page) or {type: 'project', id}; a day ("day:YYYY-MM-DD") also gives {day}. Links:
 * `place:today|plan|overview`, `overview:tasks|routines|time`, `project:<id>`, `day:<YYYY-MM-DD>`.
 * Old ones map as mobile-proposal.md 3.6 item 10: Taken → Overzicht › Alle taken, Tijd → Overzicht,
 * Routines → Vandaag, Kalender → Plannen (`main:<tab>`, and a bare tab name). Null when unknown.
 */
export function parseLink(link) {
  const s = String(link || '').trim();
  const i = s.indexOf(':');
  const kind = i < 0 ? s : s.slice(0, i);
  const rest = i < 0 ? '' : s.slice(i + 1);
  if (kind === 'place' && PLACES.includes(rest)) return { place: rest, page: null };
  if (kind === 'overview' && ALL_PAGES.includes(rest)) return { place: 'overview', page: { type: 'all', which: rest } };
  if (kind === 'overview' && !rest) return { place: 'overview', page: null };
  if (kind === 'project' && rest) return { place: 'overview', page: { type: 'project', id: rest } };
  if (kind === 'day' && /^\d{4}-\d{2}-\d{2}$/.test(rest)) return { place: 'plan', page: null, day: rest };
  const old = kind === 'main' ? rest : i < 0 ? s : null;
  if (old === 'tasks') return { place: 'overview', page: { type: 'all', which: 'tasks' } };
  if (old === 'time') return { place: 'overview', page: null };
  if (old === 'routines' || old === 'today') return { place: 'today', page: null };
  if (old === 'calendar' || old === 'plan') return { place: 'plan', page: null };
  return null;
}

/** The key that opens a place (PC): 1 Vandaag, 2 Plannen, 3 Overzicht. */
export const placeOfKey = (key) => PLACES[['1', '2', '3'].indexOf(key)] || null;

/** The translation key of the top bar's title: the place ("nav.<place>"), or the Overzicht page open in it. */
export function pageTitleKey(place, page) {
  if (page && page.type === 'all') return `all.${page.which}`;
  return `nav.${normalizePlace(place)}`;
}

/**
 * The "+" panel's kind in each place (step4-6.md section 2): Vandaag a task, Overzicht a timer (when
 * time tracking is set up), Plannen an appointment (null: Afspraak).
 */
export function plusKindOf(place, canTrack) {
  if (place === 'today') return 'task';
  if (place === 'overview' && canTrack) return 'timer';
  return null;
}

/** Whether "Te plannen" beside the calendar starts folded: from 900 to 1199 px, unless the user chose. */
export const planPanelFolded = (choice, width) => (typeof choice === 'boolean' ? choice : width < 1200);

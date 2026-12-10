// Meeting notes (Wim, 2026-12-10): a project can name a Notion database for its meeting notes, and
// an event of that project links one note from it, or makes a new one (Android: MeetingNotes).
//
// The link lives on your own copy of the Google event, as its project does (lib/eventStyle.js):
// - `extendedProperties.private.plannerNote`: the Notion page id ('' = none);
// - `extendedProperties.private.plannerNoteTitle`: its title when it was linked, shown without
//   asking Notion.
// Guests never see it, every device reads the same link, and nothing is written into the note.

import { offsetISO, sameDay, ymd, dayStart } from './dates.js';

export const NOTE_PROP = 'plannerNote';
export const NOTE_TITLE_PROP = 'plannerNoteTitle';

/** At most this many guests go into a new note's body (Notion takes 100 blocks per request). */
export const MAX_GUESTS = 90;

/** What Planner reads from a Google event: its linked note, or nulls. */
export function noteOf(item) {
  const priv = (item && item.extendedProperties && item.extendedProperties.private) || {};
  const id = priv[NOTE_PROP] || null;
  return { noteId: id, noteTitle: id ? priv[NOTE_TITLE_PROP] || '' : null };
}

/** The Google fields that link `note` ({id, title}) to an event, or unlink it (null). */
export function noteFields(note) {
  return { extendedProperties: { private: { [NOTE_PROP]: note ? note.id : '', [NOTE_TITLE_PROP]: note ? note.title || '' : '' } } };
}

/** A project's meeting notes database as kept in the settings (spec section 3, `notes`), or null. */
export function normalizeNotes(n) {
  if (!n || typeof n !== 'object' || typeof n.db !== 'string' || !n.db) return null;
  const s = (v) => (typeof v === 'string' && v ? v : null);
  return {
    ...n,
    db: n.db,
    dbTitle: typeof n.dbTitle === 'string' ? n.dbTitle : '',
    title: s(n.title) || 'Name',
    date: s(n.date),
    people: s(n.people),
  };
}

const DATE_NAME = /^(date|datum|when|wanneer|meeting date|vergaderdatum|created|aangemaakt)$/i;
const PEOPLE_NAME = /^(attendees|participants|deelnemers|aanwezigen|aanwezig|people|personen|teilnehmer|participants?|asistentes|partecipanti)$/i;

/**
 * The fields of a meeting notes database, guessed from its schema: the title, the date (the
 * property named like a date first, else the first date property) and the attendees (a people
 * property named like that, else none). The user can change them in Settings.
 */
export function detectNotesConfig(schema) {
  const props = (schema && schema.props) || [];
  const dates = props.filter((p) => p.type === 'date');
  const people = props.filter((p) => p.type === 'people');
  const date = dates.find((p) => DATE_NAME.test(p.name.trim())) || dates[0] || null;
  const who = people.find((p) => PEOPLE_NAME.test(p.name.trim())) || null;
  return { title: (schema && schema.titleProp) || 'Name', date: date ? date.name : null, people: who ? who.name : null };
}

/** The choices for the date and attendees fields in Settings. */
export function notesFieldOptions(schema) {
  const props = (schema && schema.props) || [];
  return { date: props.filter((p) => p.type === 'date').map((p) => p.name), people: props.filter((p) => p.type === 'people').map((p) => p.name) };
}

/** The meeting notes database of project `projectId`, or null. */
export function notesOfProject(projects, projectId) {
  if (!projectId) return null;
  const p = (projects || []).find((x) => x.id === projectId);
  return (p && p.notes) || null;
}

/**
 * Whether an event can link a meeting note: a timed or all-day event (no time slot, no out of
 * office or working location) in a calendar you can write, also an invitation (the link is on your
 * own copy), whose project has a meeting notes database.
 */
export function canLinkNote({ writable, isSlot, status, notes }) {
  return !!writable && !isSlot && !status && !!notes;
}

/** A guest's name as shown in a note: the name Google has, else the address. */
const guestName = (a) => (a.displayName || a.email || '').trim();

/** The guests of `ev` for a note: everyone but rooms, you included, each once, in Google's order. */
export function noteGuests(ev) {
  const seen = new Set();
  const out = [];
  for (const a of (ev && ev.attendees) || []) {
    if (a.resource) continue;
    const key = (a.email || a.displayName || '').toLowerCase();
    if (!key || seen.has(key)) continue;
    seen.add(key);
    out.push({ name: guestName(a), email: (a.email || '').toLowerCase() });
  }
  return out;
}

/** The Notion people among `guests`, by address (`users`: [{id, email}]), each once. */
export function peopleForGuests(guests, users) {
  const byEmail = new Map((users || []).filter((u) => u.email).map((u) => [u.email.toLowerCase(), u.id]));
  return [...new Set(guests.map((g) => byEmail.get(g.email)).filter(Boolean))];
}

/** A note's date value: the event's day (all-day) or its start and end with their offset. */
export function noteDate(ev) {
  if (ev.allDay) {
    const last = new Date(ev.end.getTime() - 1);
    return sameDay(ev.start, last) || last < ev.start ? { start: ymd(ev.start) } : { start: ymd(ev.start), end: ymd(last) };
  }
  return { start: offsetISO(ev.start), end: offsetISO(ev.end) };
}

/**
 * The properties of a new note for `ev`: its title, its date (when the database has one) and the
 * guests who are people in the Notion workspace (when it has an attendees field).
 */
export function noteProperties(cfg, ev, peopleIds = [], untitled = '') {
  const props = { [cfg.title]: { title: [{ text: { content: (ev.title || untitled).slice(0, 2000) } }] } };
  if (cfg.date) props[cfg.date] = { date: noteDate(ev) };
  if (cfg.people && peopleIds.length) props[cfg.people] = { people: peopleIds.map((id) => ({ id })) };
  return props;
}

const text = (content, url = null) => ({ type: 'text', text: { content: content.slice(0, 2000), ...(url ? { link: { url } } : {}) } });

/**
 * The body of a new note: a link to the event in Google Calendar, then the guests under a small
 * heading. `labels`: {event, guests} in the user's language.
 */
export function noteBody(ev, labels) {
  const blocks = [];
  if (ev.htmlLink && /^https:\/\//.test(ev.htmlLink)) blocks.push({ object: 'block', type: 'paragraph', paragraph: { rich_text: [text(labels.event, ev.htmlLink)] } });
  const guests = noteGuests(ev).slice(0, MAX_GUESTS);
  if (guests.length) {
    blocks.push({ object: 'block', type: 'heading_3', heading_3: { rich_text: [text(labels.guests)] } });
    for (const g of guests) blocks.push({ object: 'block', type: 'bulleted_list_item', bulleted_list_item: { rich_text: [text(g.name)] } });
  }
  return blocks;
}

/** The query for the notes to link: newest date first (or newest made, without a date field). */
export function notesQuery(cfg) {
  return { page_size: 100, sorts: cfg.date ? [{ property: cfg.date, direction: 'descending' }] : [{ timestamp: 'created_time', direction: 'descending' }] };
}

const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');

/** A note page as a choice: {id, title, date (Date or null)}. */
export function noteFromPage(page, cfg) {
  const props = page.properties || {};
  const t = props[cfg.title];
  const titleProp = t && t.type === 'title' ? t : Object.values(props).find((p) => p && p.type === 'title');
  const d = cfg.date && props[cfg.date] && props[cfg.date].date ? props[cfg.date].date.start : null;
  const date = d ? (d.length === 10 ? new Date(`${d}T00:00:00`) : new Date(d)) : page.created_time ? new Date(page.created_time) : null;
  return { id: page.id, title: plain(titleProp && titleProp.title), date: date && !Number.isNaN(date.getTime()) ? date : null };
}

/**
 * The notes to offer for an event on `day`: not archived, the ones of that day first, then by how
 * many days they are away from it, then by title. Notes without a date come last.
 */
export function rankNotes(pages, cfg, day) {
  const d0 = dayStart(day).getTime();
  const away = (n) => (n.date ? Math.abs(dayStart(n.date).getTime() - d0) : Infinity);
  return pages
    .filter((p) => !p.archived && !p.in_trash)
    .map((p) => noteFromPage(p, cfg))
    .sort((a, b) => away(a) - away(b) || a.title.localeCompare(b.title));
}

/** The address of a Notion page. */
export const noteUrl = (id) => `https://www.notion.so/${String(id).replace(/-/g, '')}`;

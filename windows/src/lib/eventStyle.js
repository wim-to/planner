import { guestsChanged, guestsOf } from './guests.js';
import { GOOGLE_EVENT_COLORS, nearestEventColor } from './planning.js';

/**
 * An event's Planner project and colour, kept on the Google event itself (Android: EventStyle),
 * so every device and Google Calendar see the same:
 * - `extendedProperties.private.plannerProject`: the id of the Planner project ('' = none);
 * - `colorId`: the event's colour in Google Calendar. With a project and no colour of its own,
 *   Planner writes the Google colour nearest to the project's and notes it in
 *   `extendedProperties.private.plannerAutoColor`, so that colour still counts as the project's
 *   (also after the project's colour changes) and a colour picked in Google Calendar counts as
 *   the event's own.
 * Which colour shows: the event's own colour, else its project's, else its calendar's.
 */
export const PROJECT_PROP = 'plannerProject';
export const AUTO_COLOR_PROP = 'plannerAutoColor';

/** The colour the event was given itself (a colorId 1-11), or null when it follows its project or calendar. */
export function ownColor(ev) {
  const id = ev && ev.colorId ? String(ev.colorId) : null;
  if (!id || !GOOGLE_EVENT_COLORS[id]) return null;
  return id === (ev.autoColor || null) ? null : id;
}

/** The colour an event shows in Planner. */
export function eventColor(ev, projectColor, calendarColor) {
  const own = ownColor(ev);
  if (own) return GOOGLE_EVENT_COLORS[own];
  if (projectColor) return projectColor;
  if (ev && ev.colorId && GOOGLE_EVENT_COLORS[ev.colorId]) return GOOGLE_EVENT_COLORS[ev.colorId];
  return calendarColor;
}

/**
 * The Google fields that give `ev` (null for a new event) the project `projectId` and the own
 * colour `color` (a colorId, or null to follow the project or calendar). Only what changes, so a
 * change made elsewhere since loading stays. `projectColorOf(id)` gives a project's colour.
 */
export function styleFields(ev, { projectId, color }, projectColorOf) {
  const was = ev || {};
  const project = projectId || null;
  const priv = {};
  if (project !== (was.projectId || null)) priv[PROJECT_PROP] = project || '';
  const auto = color ? null : project ? nearestEventColor(projectColorOf(project)) : null;
  const want = color || auto || null;
  const body = {};
  if (want !== (was.colorId || null)) body.colorId = want;
  if ((auto || '') !== (was.autoColor || '')) priv[AUTO_COLOR_PROP] = auto || '';
  if (Object.keys(priv).length) body.extendedProperties = { private: priv };
  return body;
}

/** For a new event: the same fields, without empty values (nothing to clear yet). */
export function newStyleFields(style, projectColorOf) {
  const body = styleFields(null, style, projectColorOf);
  if (body.colorId === null) delete body.colorId;
  if (body.extendedProperties) {
    const priv = Object.fromEntries(Object.entries(body.extendedProperties.private).filter(([, v]) => v));
    if (Object.keys(priv).length) body.extendedProperties = { private: priv };
    else delete body.extendedProperties;
  }
  return body;
}

/** What Planner reads from a Google event: its project and the colour Planner wrote for it. */
export function styleOf(item) {
  const priv = (item && item.extendedProperties && item.extendedProperties.private) || {};
  return { projectId: priv[PROJECT_PROP] || null, autoColor: priv[AUTO_COLOR_PROP] || null };
}

/**
 * Whether the project and colour of an event can be set: in a calendar you can write, also on an
 * invitation (Android: EventStyle.canSet). Both live on your own copy of the event (a private
 * extended property and `colorId`), so the organizer and the other guests never see the change.
 * A slot takes its project from its name instead.
 */
export const canStyle = ({ writable, isSlot }) => !!writable && !isSlot;

/**
 * Whether `changes` (saveEvent's) only set the project, colour or reminders of `ev` (Android:
 * EventStyle.onlyStyle): nothing the guests see, so they are not told and an invitation can take it.
 */
export function onlyStyle(ev, changes) {
  const keys = Object.keys(changes).filter((k) => k !== 'noUndo' && !(k === 'calId' && changes.calId === ev.calId));
  return keys.length > 0 && keys.every((k) => k === 'style' || k === 'reminders');
}

/**
 * Whether `changes` (saveEvent's) change anything on `ev`: Opslaan is greyed out when not
 * (Android: the event screen compares the form with how it opened). The unchanged calendar and
 * the same guests don't count.
 */
export function hasChanges(ev, changes) {
  return Object.keys(changes).some((k) => {
    if (k === 'noUndo' || k === 'guestsBefore') return false;
    if (k === 'calId') return changes.calId !== ev.calId;
    if (k === 'guests') return guestsChanged(guestsOf(ev.rawAttendees), changes.guests);
    return true;
  });
}

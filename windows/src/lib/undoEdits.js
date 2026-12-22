// "Ongedaan maken" after Opslaan (Wim, 2026-12-09: the same for every item on every platform):
// the changes that put an event, a task or a time entry back as it was before a save. Only the
// fields the save changed are written back, so a change made elsewhere to another field stays.
// Android: data/model/UndoEdits.kt.

import { guestsChanged, guestsOf } from './guests.js';
import { ownColor } from './eventStyle.js';
import { visibilityOf, zoneOf } from './eventExtras.js';
import { ownMinutes } from './eventReminders.js';
import { NO_REPEAT } from './eventRepeat.js';

const TIME_KEYS = ['start', 'end', 'allDay'];

/**
 * What puts `ev` back after `changes` were saved, or null when there is nothing to undo or it
 * can't be undone quietly: a changed guest list has already been emailed by Google.
 */
export function eventRevert(ev, changes) {
  if (!ev || !changes) return null;
  if (changes.guests && guestsChanged(guestsOf(ev.rawAttendees), changes.guests)) return null;
  const back = {};
  if (changes.title !== undefined) back.title = ev.title || '';
  if (changes.description !== undefined) back.description = ev.description || '';
  if (changes.location !== undefined) back.location = ev.location || '';
  if (changes.reminders !== undefined) back.reminders = ownMinutes(ev.reminders);
  if (changes.transparency !== undefined) back.transparency = ev.transparency || 'opaque';
  if (changes.start) Object.assign(back, { start: ev.start, end: ev.end, allDay: !!ev.allDay });
  // Only an event that didn't repeat gets here: a changed series has no undo.
  if (changes.repeat) Object.assign(back, { repeat: NO_REPEAT, start: ev.start, end: ev.end, allDay: !!ev.allDay });
  if (changes.zone) back.zone = zoneOf(ev);
  if (changes.visibility !== undefined) back.visibility = visibilityOf(ev);
  // A new Meet link goes again; one taken away comes back as it was.
  if (changes.conferenceData !== undefined) back.conferenceData = ev.conferenceData || null;
  if (changes.guestRights) back.guestRights = ev.guestRights;
  if (changes.attachments) back.attachments = ev.attachments || [];
  if (changes.calId && changes.calId !== ev.calId) back.calId = ev.calId;
  if (changes.style) back.style = { projectId: ev.projectId || null, color: ownColor(ev) };
  if (changes.status)
    back.status = { autoDecline: !!ev.autoDecline, declineMessage: ev.declineMessage || '', place: ev.place || 'home', placeLabel: ev.placeLabel || '' };
  return Object.keys(back).length ? back : null;
}

/** "Verplaatst" when only the time changed (a drag), else "Afspraak opgeslagen". */
export const eventUndoLabel = (changes) => (Object.keys(changes || {}).every((k) => TIME_KEYS.includes(k) || k === 'noUndo') ? 'undo.moved' : 'undo.eventSaved');

/**
 * What puts a task back after `changes` were saved. `before`: the task's fields as they were
 * (title, notes, status, deadline) and `props`, the Notion properties that were changed, with their
 * old values. A status without an old one is left as it is.
 */
export function taskRevert(changes, before) {
  if (!changes || !before) return null;
  const back = {};
  if (changes.title !== undefined) back.title = before.title || '';
  if (changes.notes !== undefined) back.notes = before.notes || '';
  if (changes.deadline !== undefined) back.deadline = before.deadline || null;
  if (changes.status !== undefined && before.status) back.status = before.status;
  if (changes.props && before.props && Object.keys(before.props).length) back.props = before.props;
  return Object.keys(back).length ? back : null;
}

/**
 * What puts a Notion time entry back after `saved` (saveEntry's fields) was written: its old
 * description, times, opdracht (only when the save set one) and the extra fields the save touched.
 */
export function entryRevert(entry, saved) {
  if (!entry || !saved) return null;
  const back = {};
  if (saved.description !== undefined) back.description = entry.description || '';
  if (saved.start) Object.assign(back, { start: entry.start, end: entry.end || null });
  if (saved.opdrachtId !== undefined) back.opdrachtId = (entry.opdrachtIds && entry.opdrachtIds[0]) || null;
  if (saved.extraValues) {
    const was = entry.extraValues || {};
    back.extraValues = Object.fromEntries(Object.keys(saved.extraValues).map((k) => [k, was[k] === undefined ? null : was[k]]));
  }
  return back;
}

/** What puts a Toggl Track entry back (saveTogglEntry's fields). */
export function togglRevert(entry) {
  if (!entry) return null;
  return {
    description: entry.description || '',
    togglProjectId: entry.togglProjectId ?? null,
    taskId: entry.togglTaskId ?? null,
    billable: entry.billable,
    start: entry.start,
    end: entry.running ? null : entry.end,
  };
}

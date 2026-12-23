// Google Calendar's status events: out of office, focus time and working location (Google's
// eventType). Google allows them only on the primary calendar of a work or school account
// (Google Workspace); Planner reads them on every calendar and offers to make them only there.
// Android: data/model/StatusEvents.kt.

import { addDays, dayStart } from './dates.js';

export const AWAY = 'outOfOffice';
export const FOCUS = 'focusTime';
export const WORK_LOCATION = 'workingLocation';
export const STATUS_TYPES = [AWAY, FOCUS, WORK_LOCATION];

/** The block kind of a status event in the calendar ('away', 'focus', 'location'), or null. */
export function statusKind(ev) {
  const type = ev && ev.eventType;
  if (type === AWAY) return 'away';
  if (type === FOCUS) return 'focus';
  if (type === WORK_LOCATION) return 'location';
  return null;
}

export const isStatus = (ev) => statusKind(ev) !== null;

/** Places of a working location: Google's homeOffice, officeLocation and customLocation. */
export const PLACES = ['home', 'office', 'custom'];
const PLACE_TYPE = { home: 'homeOffice', office: 'officeLocation', custom: 'customLocation' };

/** What Planner keeps of a Google event's status fields (merged into fromGoogle's event). */
export function statusFromGoogle(item) {
  const props = item.eventType === AWAY ? item.outOfOfficeProperties : item.eventType === FOCUS ? item.focusTimeProperties : null;
  const out = {};
  if (props) {
    out.autoDecline = !!props.autoDeclineMode && props.autoDeclineMode !== 'declineNone';
    out.declineMessage = props.declineMessage || '';
    // Chosen in Google Calendar, where there is more to choose: kept when another field is changed here.
    if (props.autoDeclineMode === 'declineAllConflictingInvitations') out.declineMode = props.autoDeclineMode;
    if (props.chatStatus && props.chatStatus !== 'doNotDisturb') out.chatStatus = props.chatStatus;
  }
  if (item.eventType === WORK_LOCATION) {
    const w = item.workingLocationProperties || {};
    out.place = w.type === 'officeLocation' || w.officeLocation ? 'office' : w.type === 'customLocation' || w.customLocation ? 'custom' : 'home';
    out.placeLabel = (w.officeLocation && w.officeLocation.label) || (w.customLocation && w.customLocation.label) || '';
  }
  return out;
}

/**
 * True when Google takes status events on this calendar: your own primary calendar of a work or
 * school account. A personal account's address ends in gmail.com or googlemail.com.
 */
export function canHoldStatus(cal) {
  if (!cal || !cal.primary || cal.accessRole !== 'owner' || cal.birthdays) return false;
  return !/@(gmail|googlemail)\.com$/i.test(String(cal.id || ''));
}

/**
 * The words a working location shows: its own label, else its title, else the word for the place
 * (`words`: {home, office, custom}).
 */
export function placeName(ev, words) {
  return (ev.place !== 'home' && ev.placeLabel) || ev.title || words[ev.place || 'home'] || '';
}

/** Google's status fields of an event of `type` with these settings. `declineMode` and `chatStatus`: what the event has at Google, kept where it still fits. `edit`: for an event that exists, where only null empties a text. */
export function statusProps(type, { autoDecline = false, declineMessage = '', place = 'home', placeLabel = '', declineMode = '', chatStatus = '' } = {}, edit = false) {
  if (type === AWAY || type === FOCUS) {
    const props = { autoDeclineMode: autoDecline ? declineMode || 'declineOnlyNewConflictingInvitations' : 'declineNone', ...(declineMessage.trim() || edit ? { declineMessage: declineMessage.trim() || null } : {}) };
    return type === AWAY ? { outOfOfficeProperties: props } : { focusTimeProperties: { ...props, chatStatus: chatStatus || 'doNotDisturb' } };
  }
  if (type === WORK_LOCATION) {
    const p = PLACES.includes(place) ? place : 'home';
    const label = placeLabel.trim();
    const inner = p !== 'home' && (label || edit) ? { label: label || null } : {};
    return { workingLocationProperties: { type: PLACE_TYPE[p], [PLACE_TYPE[p]]: inner } };
  }
  return {};
}

/**
 * The times Google takes for a status event: out of office and focus time are never all-day
 * events (a whole day is midnight to midnight), an all-day working location is one day.
 * Returns {start, end, allDay}.
 */
export function statusTimes(type, { start, end, allDay }) {
  if (!allDay) return { start, end, allDay: false };
  if (type === WORK_LOCATION) return { start: dayStart(start), end: addDays(dayStart(start), 1), allDay: true };
  if (type === AWAY || type === FOCUS) return { start: dayStart(start), end: dayStart(end), allDay: false };
  return { start, end, allDay };
}

/** The fixed fields Google asks of a new status event of `type`. */
export function statusFixed(type) {
  if (type === AWAY || type === FOCUS) return { eventType: type, transparency: 'opaque' };
  if (type === WORK_LOCATION) return { eventType: type, transparency: 'transparent', visibility: 'public' };
  return {};
}

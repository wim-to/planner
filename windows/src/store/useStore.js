// The app state and every action (zustand). Data comes from the external services; the store keeps
// a local cache so the app opens and works offline, and writes go to the service of record
// (Notion, Google Calendar, Google Tasks, ClickUp) or to the synced Planner documents. A write that
// gets no answer waits in the outbox (lib/outbox.js) and is sent once the connection is back.
import { ME_KEY, loadMe as loadMeFrom, readMe } from '../lib/profile.js';
import { pageBody } from '../lib/notionBlocks.js';
import { remindersBody } from '../lib/eventReminders.js';
import { stopPanelThen } from '../lib/timerSwitch.js';
import { backToToday } from '../lib/startView.js';
import { oneAtATime, sharedPer } from '../lib/oneAtATime.js';
import { isDragging } from '../dnd.js';
import { askFor, canComplete, clickUpDone, notionDone } from '../lib/taskCompletion.js';
import { create } from 'zustand';
import { FOLD_LISTS, setFolded } from '../lib/fold.js';
import { changeZone, ownZone, rebaseAttachments, rezone, rightsBody, seriesInZone } from '../lib/eventExtras.js';
import { validZone } from '../lib/zones.js';
import { asDates, createGoogle, isBirthdays, isNetworkError, isScopeError, toGoogleRaw, toGoogleTimes, withAccount } from '../lib/google.js';
import { isStatus, statusFixed, statusProps, statusTimes } from '../lib/statusEvents.js';
import { accountKnown, accountName, calendarOf, createOutbox, eventKey, isNoAnswer, isTempId, overlay, packDates, replaceId, unpackDates } from '../lib/outbox.js';
import { createGoogleTasks, dueToGoogle, taskFromGoogleTasks } from '../lib/gtasks.js';
import { doneSince, normalizeRoutinesPeriod, normalizeStatsPeriod, statsPeriodsOf, statsWindow } from '../lib/stats.js';
import { createNotion, dateProps, dateValue, isMultiSource, keepDateEnd, pageTitle, statusInfo, taskFromPage, withMeAssigned } from '../lib/notion.js';
import { dateChoice, sourceDateModel, withDateModel } from '../lib/taskDates.js';
import { linkedMap, missingLinked, normalizeFilter, notionFacets, pageKey } from '../lib/facets.js';
import { usersMap } from '../lib/people.js';
import { normalizeDates, normalizeScope } from '../lib/taskRange.js';
import { createClickUp, dateToClickUp, isDoneStatus, taskFromClickUp, assignedToMe } from '../lib/clickup.js';
import { clickUpDetails } from '../lib/clickupDetails.js';
import { createSyncDoc, emptyPlanning, syncKey } from '../lib/syncDoc.js';
import { slotCalOf } from '../lib/slotCal.js';
import { accountConnected, accountExpired, accountGone, acctOf, defaultSettings, defaultView, googleAcctOf, newProject, normalizeSettings, sourceAccount, sourceConnected, sourceFields, missingDateProp } from '../lib/settings.js';
import { nearCache } from '../lib/nearCache.js';
import { addDays, addMinutes, dayStart, hm, isDateOnly, loadWindow, offsetISO, parseAny, parseYMD, rangeInside, viewRange, ymd } from '../lib/dates.js';
import { currentZone, followZone } from '../lib/allDayZone.js';
import { monthSpan } from '../lib/monthScroll.js';
import { AHEAD_WEEKS, EVENT_AHEAD_WEEKS, EVENT_DAYS, REFILL_DAYS, createLoadGuard, loadedSpan, mergeLoaded, nearEdge, withSoon } from '../lib/loadedSpan.js';
import { createTaskEdits, timesWithDone } from '../lib/taskEdits.js';
import { createJustSent } from '../lib/justSent.js';
import { scheduleFollow } from '../lib/scheduleFollow.js';
import { checkMeetingLink, isSlot, openFirst, slotTaskOpen, slotTransparency, dropIntoList, linkToMeeting, meetingLinkStep, moveMeetingLinks, orderMeeting, slotSequence, parseSlot, placeInMeeting, planRange, rebaseSlotItems, withSlotNotes, nearestEventColor, taskKey, pruneDeadlines, prunePlans, restoreLinks, slotAfterLeave, slotDescription, slotProject, inSlotWindow, slotOwnTime, followBack, slotProjectProp, taskMinutes, taskTimes, unlinkFromMeeting } from '../lib/planning.js';
import { changedValues, createEntryEdits, writtenMeanwhile, currentRunning, deleteConfirmKeys, dropStale, editProperties, stoppedMeanwhile, entryAtStop, entryFromPage, isPageGone, mergeRecent, onePerPage, ownTimer, newEntryTitle, pickOpdracht, recentQuery, reconcileEntries, resumeProperties, restartDetails, roundEntry, panelAfterStart, startProperties, stopBlocker, handoverEnd, sameTimer, shownRunning, stopProperties, stoppedStatus, taskMissing, RECENT_MS } from '../lib/timeTracking.js';
import { formatTime, plannedWhen } from '../lib/format.js';
import { extraFieldDefs, extraProperties, initialExtraValues, missingRequired, autoFillRelations, withProperties } from '../lib/extraFields.js';
import { createCalsyncClient, normalizeCalsync, tokenAction } from '../lib/calsync.js';
import { createPlacesClient, placesLocale } from '../lib/places.js';
import { createWeather } from '../lib/weather.js';
import { askAgain, createGtaskTimesClient, deadlineAccess, errorKey as gttErrorKey, googleEntry, googleOnlyTasks, googleTimeWritable, nextTimesState, planAccess, timesEmailOf, timesIndex, withGoogleTime, withoutTimes } from '../lib/gtasktimes.js';
import { signInReason } from '../lib/pkce.js';
import { createUndo, revertAll, rsvpAttendees } from '../lib/commands.js';
import { createLeaveGuard, leaveWith } from '../lib/leaveGuard.js';
import { keepRest, restoredProps } from '../lib/keepRest.js';
import { entryRevert, eventRevert, eventUndoLabel, togglRevert } from '../lib/undoEdits.js';
import { guestsChanged, guestsOf, mergeAttendees } from '../lib/guests.js';
import { CONTACTS_TTL_MS, createContacts, mergeGuestLists } from '../lib/contacts.js';
import { calendarAcct, mergeAccountCalendars, withBusyTitles } from '../lib/calendars.js';
import { deleteAnswer, deleteQuestion, deleteSeries, panelAfterDelete, endSeriesBefore, followingSeriesBody, followingTimes, hasCount, isFirst, occurrenceBody, scopeQuestion, moveRecurrence, seriesZone, shiftSeriesTimes, splitRecurrence, withSkipped } from '../lib/recurring.js';
import { formatStock, normalizeRoutinesFilter, reminderState, remapRoutines, routineReminders } from '../lib/routines.js';
import { SLEPT_MS, buildSchedule, lateRoutines, LATE_ROUTINE_MS, markRun, firedIds, firedSince, startFired, markFired, shownIds, combineSchedule, createNotifier, daysUntil, notificationBody, notificationParts, rememberTarget, replacedNotifications, normalizeNotify, remindsFromCalendar, routineNotifyOn } from '../lib/notify.js';
import { deviceMutedTaskKeys, deviceNotifyOf, effectiveNotify, listOn, normalizeDeviceNotify } from '../lib/deviceNotify.js';
import { createTimerPush } from '../lib/timerPush.js';
import { launchPanel, waitsForData } from '../lib/launchAction.js';
import { createToggl, createTogglEdits, entryFromToggl, isMadeFrom, isTogglLimit, mapTogglEntries, replaceTogglEntry, shouldLoad, startBillable, startProjectId, togglChanges, togglEntryBody, togglStartBody, TOGGL_PROJECTS_MS } from '../lib/toggl.js';
import { intlLocale, resolveLang, translate } from '../i18n.js';
import { MAX_EVENTS, parseIcs, parseLink } from '../lib/calendarImport.js';
import { newStyleFields, onlyStyle, styleFields } from '../lib/eventStyle.js';
import { followingRepeat, instanceId, occurrenceAt, renamedInstance, withRepeat, withoutCreated } from '../lib/eventRepeat.js';
import { noteBody, noteFields, noteGuests, noteProperties, notesOfProject, notesQuery, peopleForGuests, rankNotes } from '../lib/meetingNotes.js';
import { POLL_MS, focusRefresh, pollTick } from '../lib/poll.js';
import { STATS_FILTER_FIELD, normalizeStatsFilter } from '../lib/statsFilter.js';
import { TIME_BACK_STEP, loadRange, normalizePeriod, normalizeTimeGroup, periodQuery, togglFrom } from '../lib/timePeriod.js';
import { dayBackTo, dayOpenTarget } from '../lib/dayOpen.js';
import { clampZoom } from '../lib/gridZoom.js';
import { SESSION_ENDED, createSessionGate, isSessionEnded } from '../lib/sessionGate.js';
import { routinesSlice } from './routinesSlice.js';
import { clearFilter, filterHidden, saveCalendarDefault, saveDrawerDefault } from '../lib/drawerFilter.js';
import { applyDefault, defaultOf, withDefault } from '../lib/listDefaults.js';

let docs = { settings: null, planning: null };
let api = null;
let pollTimer = null;
// Minimized, closed to the tray or a background tab (platform onAway until onFocus).
let away = false;
// When poll or refreshAll last loaded everything (lib/poll.js focusRefresh).
let lastFullLoadAt = null;
/** How long a Notion database's columns count as known: a rename there shows after this at the latest. */
const SCHEMA_MS = 10 * 60 * 1000;
/** Per ClickUp account: when its user and workspaces were last read. */
const clickUpRead = new Map();
/** When a load of the tasks and of the events last ended, also one without an answer. */
const triedAt = { tasks: 0, events: 0 };
/** When each database's columns were read since the start, and the reads that are under way. */
const schemasRead = new Map();
const schemasAsked = new Map();
const undo = createUndo();
const sessionGate = createSessionGate();
const leaveGuard = createLeaveGuard();
let notifier = null;
/** The reminders shown lately on this device ({id: time}), so one missed while Planner was closed comes late, once. */
// Pages of 100 entries read for the Time tab's period: a year or all of them passes ten.
const PERIOD_PAGES = 100;
const FIRED_KEY = 'planner.notifyFired';
/** When this device last planned its reminders, and when it was off (lib/notify.js markRun). */
const RUN_KEY = 'planner.notifyRun';
const readFired = (key = FIRED_KEY) => {
  try {
    return JSON.parse(globalThis.localStorage?.getItem(key) || 'null');
  } catch {
    return null;
  }
};
const writeFired = (kept, key = FIRED_KEY) => {
  try {
    globalThis.localStorage?.setItem(key, JSON.stringify(kept));
  } catch {
    // Storage full or unavailable: a late reminder may then show once more.
  }
};
let timerPush = null;
const notifyTargets = new Map();
// The reminder ids of each shown notification, so a "Blijven herinneren" repeat can replace it.
const notifyParts = new Map();
// The slices of the state kept in the offline copy (saved a second after they change).
const CACHED = ['calendars', 'tasks', 'cu', 'events', 'entries', 'recent', 'togglEntries', 'schemas', 'timeStatusType', 'routines'];
// Toggl Track: per Toggl account the last load {key, at}, and each workspace's projects {at, list}
// (by "<acct>:<wid>"), against Toggl's hourly limit (lib/toggl.js shouldLoad).
const togglLast = new Map();
// Calendar colours waiting to go to Google: calendar id -> {before, timer, cancel}.
const colorWrites = new Map();
const togglProjectsCache = new Map();
/** How long a task ticked off here counts as done while its service doesn't say so yet. */
const JUST_DONE_MS = 10 * 60 * 1000;
const togglBoardLast = new Map();
/** Related pages whose title was asked for (the relation filters), so a slow answer is not asked twice. */
const titlesAsked = new Set();
// The Notion, ClickUp, Google Tasks and Toggl clients per account (spec section 3, "Several
// accounts per connection"): every request of a client carries its account.
const clientCache = new Map();
const FACTORIES = { notion: createNotion, clickup: createClickUp, gtasks: createGoogleTasks, toggl: createToggl };
const client = (kind, acct) => {
  const key = `${kind}:${acct}`;
  if (!clientCache.has(key)) clientCache.set(key, FACTORIES[kind](withAccount(api.request, acct)));
  return clientCache.get(key);
};
/** Notion, ClickUp and Toggl: account "0" when none is named. Google Tasks: the main Google account. */
const N = (acct) => client('notion', acct || '0');
const CU = (acct) => client('clickup', acct || '0');
const GT = (acct) => client('gtasks', acct || 'main');
// Google Contacts for the guest field: the last load {key, at, busy}; `key` names the Google accounts.
let contactsLoad = null;
const TG = (acct) => client('toggl', acct || '0');
/** The signed-in person of a Notion account (for "assigned to me"), asked once per account and run. */
const notionMeCache = new Map();
/** Who that was the last time Notion said so (kept with the offline copy), for a start without a connection. */
const notionMeKnown = new Map();
const notionMe = (acct, name = '') => {
  // With the workspace's name: another workspace can get the same id.
  const key = `${acct || '0'}|${name}`;
  if (!notionMeCache.has(key)) notionMeCache.set(key, N(acct).me().then(
    (me) => (me && notionMeKnown.set(key, me), me),
    () => (notionMeCache.delete(key), notionMeKnown.get(key) || null),
  ));
  return notionMeCache.get(key);
};
/** The ClickUp user and workspaces of an older cache (one account) as the per-account shape. */
const cuCache = (cu) => (cu && typeof cu === 'object' && !('user' in cu) ? cu : cu && cu.user ? { 0: cu } : {});

const normalizePlanning = (x) => ({ ...(x && typeof x === 'object' ? x : {}), plans: { ...(x && x.plans) }, deadlines: { ...(x && x.deadlines) }, meetings: { ...(x && x.meetings) } });
export const sourceId = (project, i) => `${project.id}#${i}`;
/**
 * An event's guest list as Google has it now (null when it can't be read, e.g. offline): a list built
 * from the loaded copy would put back answers and guests changed since (docs/decisions.md, 2026-12-06).
 */
const freshAttendees = async (calId, id) => {
  // While a change of it waits here, the copy shown is the newest (audit 2026-12-22, round 17).
  if (isTempId(id) || (outbox && outbox.targets('google').has(id))) return null;
  const ev = await api.google.event(calId, id).catch(() => null);
  return ev ? ev.rawAttendees : null;
};
const rawErrText = (e) => (e && e.message) || String(e);
const SERVICE_NAMES = ['google', 'notion', 'clickup', 'toggl'];
const DEVICE_KEY = 'planner.device';
/** The tabs of the top bar: Kalender, Taken, Routines and Tijd. */
export const MAIN_TABS = ['calendar', 'tasks', 'time', 'routines'];
/** The lists beside the calendar, in their order everywhere (Wim, 2026-12-15): Taken, Tijd, Routines. */
/** The lists in the drawer beside or under the calendar; Tijd is a page of its own (Wim, 2026-12-15). */
export const SIDE_TABS = ['tasks', 'routines'];
// Planning: four weeks at first, four more each time it is scrolled to either end (endless in
// practice: ten years at most, so a stuck observer can't load without end).
const SCHEDULE_DAYS = 28;
const SCHEDULE_MAX_DAYS = 3650;
/** The project of the last timer started on this device (device-only, never synced). */
export const LAST_TIME_PROJECT_KEY = 'planner.lastTimeProject';
// The last 'opdracht' picked per task (this device).
const OPDRACHT_KEY = 'planner.opdracht';
// Set while signing out of the main account, until its data is gone from this device too.
export const SIGNING_OUT_KEY = 'planner.signingOut';
/** The running timer chosen with "Hier verdergaan" when several run (device-only, never synced). */
const ACTIVE_TIMER_KEY = 'planner.activeTimer';
// What this device just started or stopped, against Notion's query lag (lib/timeTracking.js reconcileEntries).
const recentlyStarted = new Map();
const recentlyStopped = new Map();
// Items made offline whose create was just sent: a load that doesn't have them yet keeps them (lib/justSent.js).
const justSent = createJustSent();
// Options of extra fields (people, relation pages): fetched once per 5 minutes.
const OPTIONS_TTL_MS = 5 * 60000;
const optionCache = new Map();
const CACHE_KEY = 'planner.cache';
// The time zone the events in the store were placed in (lib/allDayZone.js).
let eventsZone = currentZone();
/** When this device last got an answer from a service (device-only): "Laatst bijgewerkt". */
const LAST_ONLINE_KEY = 'planner.lastOnline';
const OPTIONS_KEY = 'planner.options';
// The services whose answers tell whether this device is online.
const NET_SERVICES = new Set(['google', 'gtasks', 'notion', 'clickup', 'sync']);
let outbox = null;
// An older load never overwrites a newer one, or what was written here meanwhile (lib/loadedSpan.js).
const eventsGuard = createLoadGuard();
const tasksGuard = createLoadGuard();
/** The loads of the Notion times asked so far, and the newest one that answered ({asked, from, to}). */
let entriesAsked = 0;
let entriesAnswer = null;
// Tasks deleted, ticked off or changed here, laid over every load's answer (lib/taskEdits.js).
const taskEdits = createTaskEdits();
// The same for what a running timer's form saved during a load of the times.
const entryEdits = createEntryEdits();
const togglEdits = createTogglEdits();
/** The lists with the Toggl entry `id` as it is now (null: gone); `others`: what it did to the rest. */
const showToggl = (id, entry, others = (l) => l) => (s) => ({ togglEntries: replaceTogglEntry(others(s.togglEntries), id, entry), timeBoard: { ...s.timeBoard, entries: replaceTogglEntry(others(s.timeBoard.entries), id, entry) } });
/** The same, and no load that asked before now takes it back. */
const putToggl = (id, entry, others) => {
  togglEdits.record(id, entry);
  return showToggl(id, entry, others);
};
/** Toggl runs one timer per account: `entry` was started, so another one there ended: at its start, or now when it goes on from before that. */
const stopOthers = (entry) => (l) =>
  l.map((e) => {
    if (!e.running || e.source !== 'toggl' || (e.acct || '0') !== (entry.acct || '0') || e.id === entry.id) return e;
    const stopped = { ...e, running: false, end: entry.start > e.start ? entry.start : new Date() };
    togglEdits.record(e.id, stopped);
    return stopped;
  });
/**
 * Whether a task has no time of its own but its slot's: it lies in the slot as it is shown (`known`)
 * or as Google has it now (`cur`, maybe moved there since), without a time of its own in it.
 */
const followsSlot = (task, known, cur) => [known, cur].some((ev) => inSlotWindow(task, ev) && !slotOwnTime(task, ev));
// Google Tasks times (lib/gtasktimes.js): Google's tasks indexed for matching, and when they were read.
let gttIndex = null;
/** The answer Google Tasks times gave last (its `tasks`), for the tasks only Google's sync service shows. */
let gttTimes = null;
/** How many times were written to Google: a read that began before one doesn't put the old time back. */
let gttWrites = 0;

/** A Google Tasks source's tasks that the Tasks API leaves out (repeating ones), as Planner tasks. */
function googleOnlyOf(list, src, p, planning) {
  if (!gttTimes) return [];
  return googleOnlyTasks(list, gttTimes, src.id)
    .map((x) => taskFromGoogleTasks(x, { projectId: p.id, listId: src.id, listName: src.title, plans: planning.plans }))
    .map((x) => withGoogleTime(withDateModel(x, sourceDateModel(src), planning), gttIndex));
}
let gttAt = 0;
/** Tasks Google's times didn't know, and how often they were read again for it (lib/gtasktimes.js `askAgain`). */
const gttAsked = new Map();
const GTT_EVERY_MS = 5 * 60 * 1000;
let cacheTimer = null;
let reconnecting = false;
let flushRun = null;
let zoomSave = null;
let monthLoad = null;

/** Where each tab's summary period is kept on this device. */
export const STATS_PERIOD_FIELD = { tasks: 'tasksStatsPeriod', routines: 'routinesPeriod', time: 'timeStatsPeriod' };

function readDevice(storage) {
  const d = storage.get(DEVICE_KEY) || {};
  // tasksHidden / timeHidden: the projects Taken and Tijd leave out (their own filters, this device only).
  // calHidden: the calendars the calendar's filter leaves out on this device (Wim, 2026-12-07, #171).
  const ids = (x) => (Array.isArray(x) ? x.filter((v) => typeof v === 'string') : []);
  // main: the tab of the top bar (Kalender, Taken, Tijd); timePeriod: the period the Tijd tab shows.
  // Planner opens on today, in the place (Kalender, Taken, Routines, Tijd) chosen last on this device (pc-shell, 2026-12-16).
  // calFilter: the keys the calendar's and the side panel's filters leave out on this device; null: the defaults (lib/drawerFilter.js).
  const { tasksDates, tasksStatsPeriod, timeStatsPeriod, timePeriod } = statsPeriodsOf(d);
  return { main: MAIN_TABS.includes(d.main) ? d.main : 'calendar', calFilter: Array.isArray(d.calFilter) ? ids(d.calFilter) : null, side: SIDE_TABS.includes(d.side) ? d.side : 'tasks', view: d.view || null, anchor: ymd(new Date()), dockOpen: d.dockOpen === true, tasksHidden: ids(d.tasksHidden), timeHidden: ids(d.timeHidden), calHidden: ids(d.calHidden), listTasks: true, listRoutines: true, timeGroup: normalizeTimeGroup(d.timeGroup), timeCollapsed: ids(d.timeCollapsed), tasksCollapsed: ids(d.tasksCollapsed), routinesCollapsed: ids(d.routinesCollapsed), timePeriod, timeStatsPeriod, tasksStatsPeriod, tasksFilter: normalizeFilter(d.tasksFilter), timeFilter: normalizeFilter(d.timeFilter), tasksGroup: d.tasksGroup === 'project' ? 'project' : 'deadline', tasksDates, tasksScope: normalizeScope(d.tasksScope), timeInvoiced: d.timeInvoiced !== false, routinesFilter: normalizeRoutinesFilter(d.routinesFilter), routinesGroup: d.routinesGroup === 'category' ? 'category' : 'period', routinesScope: normalizeScope(d.routinesScope), routinesPeriod: normalizeRoutinesPeriod(d.routinesPeriod), tasksStats: normalizeStatsFilter(d.tasksStats), timeStats: normalizeStatsFilter(d.timeStats), routinesStats: normalizeStatsFilter(d.routinesStats), gridZoom: clampZoom(d.gridZoom), notify: d.notify && typeof d.notify === 'object' ? normalizeDeviceNotify(d.notify) : null };
}

/**
 * The tasks in the lists [had] of source [src], kept while its account can't load: lists are kept by the source's place in the
 * project, and removing a source before it moves it to another's place.
 */
function ofSource(had, sid, src, acct, projectId) {
  const own = Object.values(had).flatMap((x) => x.list || []).filter((x) => x.srcId === (src.db || src.id) && x.acct === acct && x.projectId === projectId && x.src === src.type);
  const here = (had[sid]?.list || []).filter((x) => !x.srcId && x.acct === acct && x.src === src.type);
  return [...new Map([...own, ...here].map((x) => [x.key, x])).values()];
}

export const useStore = create((set, get) => {
  const t = (key, vars) => translate(get().settings.lang, key, vars);
  // "Wijzigingen weggooien?" (Weggooien / Verder bewerken), as Android's DiscardDialog.
  const askDiscard = () => get().ask({ title: t('discard.title'), options: [{ value: true, label: t('discard.confirm'), danger: true }], cancel: t('discard.keep') });
  // A birthday notification says when: today, tomorrow or in n days.
  const birthdayText = (day) => {
    const n = daysUntil(day, new Date());
    return n <= 0 ? t('notifyMsg.birthdayToday') : n === 1 ? t('notifyMsg.birthdayTomorrow') : t('notifyMsg.birthdayIn', { n });
  };
  // A request that never reached the service gets one translated line instead of the browser's own text ("Failed to fetch").
  const errText = (e) => (isSessionEnded(e) ? SESSION_ENDED : isNetworkError(e) ? t('error.offline') : isMultiSource(e) ? t('error.multiSource') : rawErrText(e));
  /** Why Google's calendars could not be read; without the permission, what to do about it. */
  const calErrText = (e) => (isScopeError(e) ? t('calendar.noAccess') : errText(e));
  const signInFailedText = (service, error) => {
    const reason = signInReason(error);
    const vars = { service: t(`service.${service}`), reason };
    return reason ? t('toast.signInFailedReason', vars) : t('toast.signInFailed', vars);
  };
  // Another Google account as main, an extra Google account that is the main account, or an 11th account, gets its own line.
  const signInErrorText = (service, error) => {
    const text = rawErrText(error);
    const other = /OTHER_MAIN_ACCOUNT ([^\s)]+)/.exec(text);
    if (other) return t('account.otherMain', { email: other[1] });
    if (/MAIN_ACCOUNT/.test(text)) return t('account.mainAlready');
    if (/TOO_MANY_ACCOUNTS/.test(text)) return t('account.tooMany');
    return signInFailedText(service, error);
  };
  // A toast with an `action` ({label, run}, for example Retry) stays until it is used or closed.
  const toast = (text, kind = 'info', action = null) => {
    // Stopped by signing out: nothing went wrong.
    if (isSessionEnded(text)) return;
    const id = Math.random().toString(36).slice(2);
    set((s) => ({ toasts: [...s.toasts, { id, text, kind, action }] }));
    if (!action) setTimeout(() => set((s) => ({ toasts: s.toasts.filter((x) => x.id !== id) })), kind === 'error' ? 8000 : 4500);
  };
  const cachedOption = (key, load) => {
    const hit = optionCache.get(key);
    if (hit && Date.now() - hit.at < OPTIONS_TTL_MS) return hit.promise;
    const promise = load();
    optionCache.set(key, { at: Date.now(), promise });
    promise.catch(() => optionCache.delete(key));
    return promise;
  };
  // Option lists (opdrachten, people, related pages): the last list that loaded is kept on this
  // device and used when there is no connection, so a timer can be stopped offline.
  const lastKnown = async (key, load) => {
    const storage = get().platform?.storage;
    try {
      const list = await load();
      storage?.set(OPTIONS_KEY, { ...(storage.get(OPTIONS_KEY) || {}), [key]: list });
      return list;
    } catch (e) {
      const kept = isNetworkError(e) && (storage?.get(OPTIONS_KEY) || {})[key];
      if (kept) return kept;
      throw e;
    }
  };
  const saveDevice = () => {
    const s = get();
    s.platform?.storage.set(DEVICE_KEY, { main: s.device.main, side: s.device.side, calFilter: s.device.calFilter, view: s.viewBefore ? s.viewBefore.view : s.device.view, anchor: s.device.anchor, dockOpen: s.device.dockOpen, tasksHidden: s.device.tasksHidden, timeHidden: s.device.timeHidden, calHidden: s.device.calHidden, listTasks: s.device.listTasks, listRoutines: s.device.listRoutines, timeGroup: s.device.timeGroup, timeCollapsed: s.device.timeCollapsed, tasksCollapsed: s.device.tasksCollapsed, routinesCollapsed: s.device.routinesCollapsed, timePeriod: s.device.timePeriod, timeStatsPeriod: s.device.timeStatsPeriod, tasksStatsPeriod: s.device.tasksStatsPeriod, tasksFilter: s.device.tasksFilter, timeFilter: s.device.timeFilter, tasksGroup: s.device.tasksGroup, tasksDates: s.device.tasksDates, tasksScope: s.device.tasksScope, timeInvoiced: s.device.timeInvoiced, routinesFilter: s.device.routinesFilter, routinesGroup: s.device.routinesGroup, routinesScope: s.device.routinesScope, routinesPeriod: s.device.routinesPeriod, tasksStats: s.device.tasksStats, timeStats: s.device.timeStats, routinesStats: s.device.routinesStats, gridZoom: s.device.gridZoom, notify: s.device.notify });
  };
  // The whole offline copy didn't fit in this session: it isn't tried again every minute.
  let cacheTooBig = false;
  // The offline copy: everything needed to open and work without a connection.
  const saveCache = () => {
    clearTimeout(cacheTimer);
    cacheTimer = null;
    const s = get();
    if (!s.platform) return;
    const copy = (events, loadedRange) =>
      packDates({
        calendars: s.calendars,
        tasks: Object.fromEntries(Object.entries(s.tasks).map(([k, v]) => [k, { list: v.list }])),
        cu: s.cu,
        notionMe: Object.fromEntries(notionMeKnown),
        events,
        loadedRange,
        timeRange: s.timeRange,
        entries: s.entries,
        recent: s.recent.list,
        togglEntries: s.togglEntries,
        schemas: s.schemas,
        timeStatusType: s.timeStatusType,
        // The routines and their log (Notion), with the names of their columns.
        routines: s.routinesCache(),
        // The zone the all-day events were placed in: a start in another zone moves them back to their dates.
        zone: eventsZone,
        // Google's times as read last, so the next start shows Google tasks with their time at once.
        gtaskTimes: s.gtaskTimes && s.gtaskTimes.connected ? { connected: true, email: s.gtaskTimes.email || null, ...(s.gtaskTimes.accounts ? { accounts: s.gtaskTimes.accounts } : {}), tasks: s.gtaskTimes.tasks || {} } : null,
      });
    // A browser holds about 5 million characters: with a large account the weeks around today stay readable offline.
    if (!cacheTooBig && s.platform.storage.set(CACHE_KEY, copy(s.events, s.loadedRange)) !== false) return;
    cacheTooBig = true;
    const near = nearCache(s.events, s.loadedRange);
    s.platform.storage.set(CACHE_KEY, copy(near.events, near.loadedRange));
  };
  const saveCacheSoon = () => {
    if (!cacheTimer) cacheTimer = setTimeout(saveCache, 1000);
  };
  /** The Notion account of a database in the settings (a task source or time database), else "0". */
  const dbAcct = (dbId) => {
    for (const p of get().settings.projects) {
      if (p.time && p.time.db === dbId) return acctOf(p.time);
      const src = p.sources.find((x) => x.type === 'notion' && x.db === dbId);
      if (src) return acctOf(src);
    }
    return '0';
  };
  /** The Notion client of a project's time database. */
  const timeN = (projectOrId) => {
    const p = typeof projectOrId === 'string' ? get().settings.projects.find((x) => x.id === projectOrId) : projectOrId;
    return N(acctOf(p && p.time));
  };
  /** A time entry as Notion has it now; null when that can't be told within 4 s or a change of it waits here. */
  const freshEntry = async (project, id) => {
    if (isTempId(id) || (outbox && outbox.targets('notion').has(id))) return null;
    const read = timeN(project).page(id).then((page) => (page && page.properties ? entryFromPage(page, project.time, project.id) : null), () => null);
    return Promise.race([read, new Promise((done) => { setTimeout(done, 4000, null); })]);
  };
  // One read, check and write of a time entry or a slot at a time: an edit that still checks the page would
  // otherwise land after a Stop pressed later and take its end away (audit 2026-12-22, round 8).
  const entryTurns = new Map();
  const inTurn = (id, run) => {
    const mine = (entryTurns.get(id) || Promise.resolve()).then(run);
    const tail = mine.then(() => {}, () => {});
    entryTurns.set(id, tail);
    tail.then(() => entryTurns.get(id) === tail && entryTurns.delete(id));
    return mine;
  };
  /** The tasks whose planning is being written: { prev: as the service has it, n: how many writes } by key. */
  const planTurns = new Map();
  /** The entry as it is shown here: the days on screen, the recent ones or the Tijd tab's own list. */
  const shownEntry = (id) => [...get().entries, ...get().recent.list, ...get().timeBoard.entries].find((e) => e.id === id) || null;
  const editShown = (edit) => set((s) => ({ entries: s.entries.map(edit), recent: { ...s.recent, list: s.recent.list.map(edit) }, timeBoard: { ...s.timeBoard, entries: s.timeBoard.entries.map(edit) } }));
  /** `props` for `entry`'s page with what its fields hold beside what the form shows (lib/keepRest.js); its times are written whole. */
  const withRest = (entry, cfg, props) => {
    const { [cfg.date]: _times, ...was } = entry.seen?.properties || {};
    return keepRest(props, was);
  };
  /** The page as Notion has it after a write, for the next change of it; a write that waits here leaves it as Notion had it. */
  const seenAfter = (page, project) => {
    const queued = !page || !page.properties || isTempId(page.id) || (outbox && outbox.targets('notion').has(page.id));
    const seen = queued ? null : entryFromPage(page, project.time, project.id).seen;
    return seen && Object.keys(seen.properties).length ? { seen } : {};
  };
  /** lib/timeTracking.js stoppedMeanwhile for `entry`: stopped here since it was opened, or on another device. */
  const stoppedSince = async (project, entry, start) => {
    if (!entry.running || !start) return null;
    const here = get().entries.find((e) => e.id === entry.id);
    return stoppedMeanwhile(entry, start, here && !here.running && here.end ? here : await freshEntry(project, entry.id));
  };
  /** Closes the panel when it shows `ev` or another day of its series; the form of something else stays open (audit 2026-12-22, round 15). */
  const closeEvent = (ev) => {
    const series = ev.recurringEventId || ev.id;
    set((s) => ({ panel: panelAfterDelete(s.panel, (p) => p.id === ev.id || p.id === series || p.id.startsWith(`${series}_`)) }));
  };
  /** `panel`, or none when it shows the time entry that is deleted. */
  const withoutEntry = (panel, entry) => (panel && ['time', 'stop'].includes(panel.type) && (!panel.id || panel.id === entry.id) ? null : panel);
  /** `ev` (a slot, or any event) as Google has it now; as shown while a change of it waits here or Google gives no answer. */
  const freshSlot = async (ev) => {
    if (isTempId(ev.id) || (outbox && outbox.targets('google').has(ev.id))) return ev;
    const read = api.google.event(ev.calId, ev.id).catch(() => null);
    const now = await Promise.race([read, new Promise((done) => { setTimeout(done, 4000, null); })]);
    return now && now.status !== 'cancelled' && now.start ? now : ev;
  };
  /** Saves an edit of a timer another device stopped meanwhile (lib/timeTracking.js stoppedMeanwhile): its end stays. */
  const saveStopped = ({ entry, start }, fields) => {
    recentlyStarted.delete(entry.id);
    set((s) => ({ entries: s.entries.map((e) => (e.id === entry.id ? entry : e)) }));
    timerPush?.stopped(entry.id);
    return get().saveEntryNow(entry, { ...fields, start, end: entry.end });
  };
  const patchTask = (key, changes) => {
    tasksGuard.wrote();
    set((s) => {
      const tasks = {};
      for (const [sid, v] of Object.entries(s.tasks)) tasks[sid] = { ...v, list: v.list.map((x) => (x.key === key ? { ...x, ...changes } : x)) };
      return { tasks };
    });
  };
  /**
   * A change the service took: shown, and laid over the loads that don't know it yet (Notion's query
   * catches up a little later, so the poll just after put the old day back; audit 2026-12-23).
   * `put`: the fields, or a function of the task.
   */
  const savedTask = (key, put) => {
    taskEdits.record(key, put);
    const task = findTask(key);
    patchTask(key, typeof put === 'function' ? (task ? put(task) : {}) : put);
  };
  /**
   * The Toggl projects of workspace [wid], to read the entries of [projects] with. Not given: thrown when
   * one of them is a Toggl client's, whose entries would silently be missing; else only names are.
   */
  const togglNames = (wid, acct, projects) =>
    get().togglWorkspaceProjects(wid, { acct }).catch((e) => {
      if (projects.some((p) => p.toggl.workspaceId === wid && p.toggl.scope === 'client')) throw e;
      return [];
    });
  const allTasks = () => Object.values(get().tasks).flatMap((v) => v.list);
  /** Taken's summary counts [task] as done from now on, or no longer (a Notion task still at its deadline, lib/stats.js). */
  const countDone = (task, done) => {
    const now = new Date();
    const entry = { ...task, done: true, justDone: true, doneAt: task.src === 'notion' ? null : String(now.getTime()), edited: now.toISOString() };
    set((s) => ({ doneTasks: { ...s.doneTasks, list: [...s.doneTasks.list.filter((x) => x.key !== task.key), ...(done ? [entry] : [])] } }));
  };
  /** Puts a task whose tick is undone back in the list it was in: a load meanwhile left it out as done. */
  const putBack = (task, sid) => {
    tasksGuard.wrote();
    set((s) => (s.tasks[sid] && !s.tasks[sid].list.some((x) => x.key === task.key) ? { tasks: { ...s.tasks, [sid]: { ...s.tasks[sid], list: [...s.tasks[sid].list, task] } } } : {}));
  };
  /** Takes a deleted or ticked-off task out of the lists; loads don't bring it back (lib/taskEdits.js). */
  const dropTask = (task) => {
    taskEdits.record(task.key);
    set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).map(([k, v]) => [k, { ...v, list: v.list.filter((x) => x.key !== task.key) }])) }));
  };
  /**
   * A Google task deleted or ticked off here: done in Google's times as read last too, so they
   * don't bring it back as a task only Google's sync service shows until they are read again (`done`
   * false: opened again). Answers Google's id for it, which opening again needs: the index keeps no done ones.
   */
  const gttDone = (task, done = true, known = null) => {
    // The Tasks API can name an occurrence otherwise than Google's times do: then by title and day.
    const entry = known ? null : googleEntry(gttIndex, task, task.serviceDate);
    const id = known || (entry && Object.keys(gttTimes).find((k) => gttTimes[k] === entry)) || task.id;
    const next = timesWithDone(gttTimes, id, done);
    if (next === gttTimes) return id;
    gttTimes = next;
    gttIndex = timesIndex(next);
    set((s) => (s.gtaskTimes ? { gtaskTimes: { ...s.gtaskTimes, tasks: next } } : {}));
    // A repeating task's next occurrence shows at once, not with the next load.
    get().applyGoogleOnly();
    return id;
  };
  /**
   * Every change of the planning document. Not while signing out: what an action was still doing
   * for the account that left must not become the start of the next one's planning.
   */
  const savePlanning = (planning) => {
    if (signedOut()) return;
    set({ planning });
    docs.planning.change(planning);
  };
  /** Nobody is signed in (an expired sign-in still is someone's), or the session ended just now. */
  const signedOut = () => {
    const { google } = get().accounts;
    return sessionGate.ended() || (!google.connected && !google.expired);
  };
  /** A task's plan in Planner's synced plans document (sources without a planning date of their own). */
  const planInPlanner = (id, ps, pe) => {
    const planning = structuredClone(get().planning);
    planning.plans[id] = { ps, pe: pe || null };
    savePlanning(planning);
  };
  /** The same for a deadline kept in Planner (null: none). */
  const deadlineInPlanner = (id, value) => {
    const planning = structuredClone(get().planning);
    if (value) planning.deadlines[id] = value;
    else delete planning.deadlines[id];
    savePlanning(planning);
  };
  const findTask = (key) => allTasks().find((x) => x.key === key) || null;
  const shownRange = () => {
    const s = get();
    const view = s.device.view || defaultView(s.settings.view, window.innerWidth);
    const r = viewRange(view, parseYMD(s.device.anchor), s.settings.weekStart);
    // Maand scrolls: the weeks around its month can be on screen too (lib/monthScroll.js).
    if (view === 'month') return monthSpan(parseYMD(s.device.anchor), s.settings.weekStart);
    // Planning scrolls on without end: it shows (and loads) as many days as scrolled to.
    return view === 'schedule' ? { ...r, end: addDays(r.start, s.scheduleLen) } : r;
  };
  // For the outbox: the item as this device has it (raw, for the answer to a queued change) and its name.
  const currentRaw = (service, { target: id, check }) => {
    if (!id) return null;
    if (service === 'google') {
      // The same meeting can be in two calendars, under one id.
      const calId = calendarOf({ path: check });
      const ev = get().events.find((x) => x.id === id && x.calId === calId) || get().events.find((x) => x.id === id);
      return ev ? toGoogleRaw(ev) : null;
    }
    if (service === 'notion') {
      const task = allTasks().find((x) => x.src === 'notion' && x.id === id);
      return task ? { id, url: task.url, properties: task.properties } : null;
    }
    return null;
  };
  // What the service said about the item when it was last read, before any change made here.
  const seenRaw = (service, id) => {
    const src = service === 'google' ? null : service;
    const task = src && allTasks().find((x) => x.src === src && x.id === id);
    if (task) return task.seen || (task.properties ? { properties: task.properties } : null);
    return (src === 'notion' && [...get().entries, ...get().recent.list].find((x) => x.id === id)?.seen) || null;
  };
  const labelOf = (service, req, id) => {
    const body = req.body || {};
    if (service === 'google') return (id && get().events.find((x) => x.id === id)?.title) || body.summary || '';
    const task = id && allTasks().find((x) => x.id === id);
    if (task) return task.title;
    const entry = id && [...get().entries, ...get().recent.list].find((x) => x.id === id);
    if (entry) return entry.description || formatTime(entry.start, get().settings.timeFormat);
    if (service === 'notion') {
      const title = Object.values(body.properties || {}).find((v) => v && Array.isArray(v.title));
      return title ? title.title.map((r) => r.text?.content || '').join('') : '';
    }
    return body.name || body.title || '';
  };
  // Loaded items keep the local version while a write for them waits in the outbox.
  const withQueuedEvents = (loaded, local) => (outbox ? overlay(loaded, local, outbox.eventTargets(), (x) => eventKey(x.calId, x.id)) : loaded);
  const withQueued = (service, loaded, local) => (outbox ? overlay(loaded, local, outbox.targets(service)) : loaded);

  // Everything loads for the whole month(s) around what is shown (see loadWindow); `ahead` reaches
  // `weeks` further either way, for the weeks the next steps go to.
  const range = (ahead = false, weeks = AHEAD_WEEKS) => {
    const r = shownRange();
    const days = 7 * weeks;
    return loadWindow(ahead ? { start: addDays(r.start, -days), end: addDays(r.end, days) } : r, get().settings.weekStart);
  };
  // What a load keeps from before next to the stretch it loaded (lib/loadedSpan.js); `fresh` keeps nothing.
  const spanAfter = (from, to, fresh) => (fresh ? { from, to } : loadedSpan(get().loadedRange, from, to, EVENT_DAYS));
  const timeSpanAfter = (from, to, fresh) => (fresh ? { from, to } : loadedSpan(get().timeRange, from, to));
  const eventsThere = () => {
    const { loadedRange, eventsKnown } = get();
    return rangeInside(shownRange(), loadedRange) && (!eventsKnown || rangeInside(shownRange(), eventsKnown));
  };
  // The events of the months around what is shown, in the background: scrolling there finds them loaded.
  let ahead = null;
  const loadAhead = () => {
    if (ahead || !eventsThere() || !nearEdge(shownRange(), get().eventsKnown || get().loadedRange, REFILL_DAYS)) return;
    const mine = get().loadEvents({ quiet: true, ahead: true }).finally(() => {
      if (ahead === mine) ahead = null;
    });
    ahead = mine;
  };
  // A view or date change loads only when the shown days are not loaded yet; close to the edge of
  // what is loaded, the weeks beyond are loaded meanwhile. The tracked time has its own, shorter stretch.
  const loadShown = () => {
    if (eventsThere()) loadAhead();
    else get().loadEvents();
    const { timeRange } = get();
    if (!rangeInside(shownRange(), timeRange)) get().loadTime();
    else if (nearEdge(shownRange(), timeRange)) get().loadTime({ ahead: true });
  };

  return {
    platform: null,
    ready: false,
    settings: defaultSettings(),
    planning: emptyPlanning(),
    syncStatus: 'saved',
    viewBefore: null,
    /** The view and day a clicked day was opened from, for Back; null when Back has nothing to return to. */
    backTo: null,
    device: { main: 'calendar', calFilter: null, side: 'tasks', view: null, anchor: ymd(new Date()), dockOpen: false, tasksHidden: [], timeHidden: [], calHidden: [], listTasks: true, listRoutines: true, timeGroup: 'date', timeCollapsed: [], tasksCollapsed: [], routinesCollapsed: [], timePeriod: { kind: 'all' }, timeStatsPeriod: { kind: 'week' }, tasksStatsPeriod: { kind: 'week' }, tasksFilter: {}, timeFilter: {}, tasksGroup: 'deadline', tasksDates: normalizeDates(null), tasksScope: 'all', timeInvoiced: true, routinesFilter: normalizeRoutinesFilter(null), routinesGroup: 'period', routinesScope: 'all', routinesPeriod: { kind: 'week' }, tasksStats: normalizeStatsFilter(null), timeStats: normalizeStatsFilter(null), routinesStats: normalizeStatsFilter(null), gridZoom: 1, notify: null },
    /** The main Google account's name and photo (lib/profile.js), for the account button; this device only. */
    me: null,
    accounts: { google: { connected: false }, notion: { connected: false }, clickup: { connected: false }, toggl: { connected: false }, list: { google: [], notion: [], clickup: [], toggl: [] } },
    signingIn: null,
    calendars: [],
    calError: null,
    calAccountErrors: {},
    calReauth: null,
    events: [],
    eventErrors: {},
    loadingEvents: false,
    /** The parts of the full load that finished since the setup screen began (calendar, tasks, time, routines). */
    loadParts: {},
    // The synced settings are pulled for the first time on this device: "nothing is set up" waits for the answer (lib/emptyStates.js).
    settingsPending: false,
    resetLoadParts: () => set({ loadParts: {} }),
    // The range of the last event load; planned tasks of a day wait for it (planning.js eventsLoadedOn).
    loadedRange: null,
    // The stretch the tracked time is loaded for: shorter than the events', which load further ahead.
    timeRange: null,
    /** The part a calendar has answered for: other days are asked for again when shown, and the calendar says it. */
    eventsKnown: null,
    // Google Contacts as guest suggestions (lib/contacts.js), every Google account together. Kept
    // in memory only, never in the offline copy. `reauth`: the main sign-in lacks the contacts scopes.
    contacts: { list: [], reauth: false },
    /** Google Tasks times: the server's answer ({connected, email, tasks}), null before the first read. */
    gtaskTimes: null,
    tasks: {},
    // The done tasks of the summary strip on Taken (lib/stats.js), since `since` (ms): loaded apart
    // from Taken's own tasks, which are only the open ones unless a source asks for more.
    doneTasks: { key: null, list: [], loading: false },
    schemas: {},
    // ClickUp's user and workspaces per ClickUp account: {<acct>: {user, teams}}.
    cu: {},
    entries: [],
    // Toggl Track's entries, apart from the Notion entries so timers never touch them.
    togglEntries: [],
    togglErrors: {},
    // "Recent": the last 15 stopped entries over all time projects.
    recent: { list: [], loading: false, error: null },
    // The Tijd tab: the Notion and Toggl Track entries of its period (lib/timePeriod.js).
    timeBoard: { key: null, from: null, to: null, entries: [], loading: false, errors: {} },
    timeBack: TIME_BACK_STEP,
    /** Notion task pages Tijd's filter loaded itself (tasks not in Taken, e.g. complete ones): page key -> facets. */
    linkedTasks: {},
    /** Titles of related Notion pages (the relation filters and the task panel): page key -> title. */
    pageTitles: {},
    /** Names of the Notion workspaces' people (their users lists): user id -> name (lib/people.js). */
    notionPeople: {},
    activeTimerId: null,
    // Windows: the window shows only the mini timer.
    mini: false,
    timeErrors: {},
    timeStatusType: {},
    panel: null,
    // The month folded out under the period title (as Google Calendar); this window only.
    monthOpen: false,
    /** Narrow window: the top bar and the tab's header rows have scrolled away (lib/scrollAway.js). */
    scrolledAway: false,
    // Planning's list: whether today's row is on screen, so Vandaag shows only while it is not.
    scheduleToday: true,
    /** Whether today's week is on screen in Maand; null while Maand isn't open. */
    monthToday: null,
    /** Maand is asked to go to the chosen day: `n` counts the times, `show` when that very day must be in sight (lib/monthScroll.js). */
    monthJump: { n: 0, show: false },
    /** Days the Planning list shows from the chosen day; grows as it is scrolled (moreSchedule). */
    scheduleLen: SCHEDULE_DAYS,
    /** The view and day a clicked day was opened from, for Back (lib/dayOpen.js); null when none. */
    confirm: null,
    toasts: [],
    updateReady: null,
    now: Date.now(),
    // Offline (spec section 6): whether the last request got an answer, when one last did, and how
    // many writes wait in the outbox.
    online: true,
    lastOnline: null,
    pending: 0,
    // Refreshing on the button's ask: it shows a spinner until all is loaded.
    refreshing: false,
    toast,
    ...routinesSlice(set, get, { N, toast, t, errText, justSent, google: () => api.google, pullSettings: () => docs.settings.pull(), waits: (id) => isTempId(id) && !!outbox && outbox.targets('notion').has(id), unsent: (id) => isTempId(id) || (!!outbox && outbox.targets('notion').has(id)), queued: () => (outbox ? outbox.targets('notion') : new Map()) }),

    /** Every answer (or none) of a service: online state; back online sends the waiting writes and refreshes. */
    netResult(ok) {
      if (!ok) {
        if (get().online) set({ online: false });
        return;
      }
      const at = Date.now();
      if (!get().lastOnline || at - get().lastOnline > 30000) get().platform?.storage.set(LAST_ONLINE_KEY, at);
      const wasOffline = !get().online;
      set({ online: true, lastOnline: at });
      if (wasOffline && !reconnecting && get().ready) {
        reconnecting = true;
        Promise.resolve()
          .then(() => get().refreshAll({ quiet: true }))
          .finally(() => (reconnecting = false));
      }
    },
    /** Sends the writes made offline; says what was saved, and what was not and why. */
    flushOutbox() {
      if (!outbox || !outbox.count()) return Promise.resolve(null);
      // One run at a time, and its messages once (a refresh and a reconnect may both ask).
      if (!flushRun) flushRun = get().reportFlush().finally(() => (flushRun = null));
      return flushRun;
    },
    async reportFlush() {
      const r = await outbox.flush().catch((e) => {
        if (isSessionEnded(e)) return null;
        throw e;
      });
      if (!r) return null;
      const name = (x) => x.label || t('event.untitled');
      if (r.sent) toast(r.sent === 1 ? t('offline.synced1') : t('offline.synced', { n: r.sent }));
      for (const c of r.conflicts) toast(t('offline.conflict', { title: name(c) }), 'error');
      for (const g of r.gone) toast(t('offline.gone', { title: name(g) }), 'error');
      for (const f of r.failed) toast(t('offline.refused', { title: name(f), error: f.accountGone ? t('account.gone') : f.error }), 'error');
      return r;
    },
    /** An item made offline got its real id: use it everywhere this device keeps the temporary one. */
    remapId(temp, real) {
      const s = get();
      const wasActive = s.activeTimerId === temp;
      justSent.note(real);
      set({
        events: replaceId(s.events, temp, real),
        tasks: replaceId(s.tasks, temp, real),
        entries: replaceId(s.entries, temp, real),
        recent: replaceId(s.recent, temp, real),
        timeBoard: replaceId(s.timeBoard, temp, real),
        routines: { ...s.routines, ...remapRoutines(s.routines, temp, real) },
        panel: replaceId(s.panel, temp, real),
        activeTimerId: wasActive ? real : s.activeTimerId,
      });
      if (wasActive) s.platform.storage.set(ACTIVE_TIMER_KEY, real);
      if (recentlyStarted.has(temp)) {
        recentlyStarted.set(real, recentlyStarted.get(temp));
        recentlyStarted.delete(temp);
      }
      const planning = replaceId(s.planning, temp, real);
      if (JSON.stringify(planning) !== JSON.stringify(s.planning)) {
        savePlanning(planning);
      }
      // A timer started offline: now the phones can be told about it.
      const entry = get().entries.find((e) => e.id === real && e.running);
      if (entry) timerPush?.started(entry);
      saveCache();
    },

    // Start.
    async init(platform) {
      clientCache.clear();
      contactsLoad = null;
      const device = readDevice(platform.storage);
      const cache = unpackDates(platform.storage.get(CACHE_KEY) || {});
      notionMeKnown.clear();
      for (const [k, v] of Object.entries(cache.notionMe || {})) notionMeKnown.set(k, v);
      gttTimes = cache.gtaskTimes && cache.gtaskTimes.connected ? cache.gtaskTimes.tasks || {} : null;
      gttIndex = gttTimes ? timesIndex(gttTimes) : null;
      gttAt = 0;
      set({
        gtaskTimes: gttTimes ? cache.gtaskTimes : null,
        platform,
        device,
        activeTimerId: platform.storage.get(ACTIVE_TIMER_KEY) || null,
        calendars: cache.calendars || [],
        tasks: Object.fromEntries(Object.entries(cache.tasks || {}).map(([k, v]) => [k, { list: v.list || [], error: null, loading: false }])),
        cu: cuCache(cache.cu),
        events: followZone(cache.events || [], cache.zone),
        loadedRange: cache.loadedRange || null,
        timeRange: cache.timeRange || cache.loadedRange || null,
        eventsKnown: cache.loadedRange || null,
        entries: cache.entries || [],
        recent: { list: cache.recent || [], loading: false, error: null },
        togglEntries: cache.togglEntries || [],
        schemas: cache.schemas || {},
        timeStatusType: cache.timeStatusType || {},
        lastOnline: platform.storage.get(LAST_ONLINE_KEY) || null,
        me: readMe(platform.storage.get(ME_KEY)),
      });
      // Every request goes through here: answers tell whether this device is online, and writes
      // that get no answer wait in the outbox (the request keeps its account, req.acct).
      const send = async (service, req) => {
        const res = await sessionGate.run(platform.request(service, req));
        if (NET_SERVICES.has(service)) get().netResult(res.status !== 0);
        return res;
      };
      outbox = createOutbox({
        storage: platform.storage,
        send,
        current: (service, d) => currentRaw(service, d),
        seen: (service, d) => seenRaw(service, d.target),
        label: (service, req, d) => labelOf(service, req, d.target),
        onChange: (pending) => set({ pending }),
        onRemap: (temp, real) => get().remapId(temp, real),
        accountExists: (service, acct, who) => accountKnown(get().accounts, service, acct, who),
        accountWho: (service, acct) => (service === 'clickup' ? accountName(get().accounts, service, acct) : ''),
        alone: platform.alone,
      });
      set({ pending: outbox.count() });
      const request = outbox.request;
      // Every event call goes with the account of its calendar (the main account when unknown).
      const google = createGoogle(request, { acctOf: (calId) => { const a = calendarAcct(get().calendars, calId); return a === 'main' ? undefined : a; } });
      // Google answers a write of a deleted event as if it went well (audit 2026-12-22, round 15).
      const patch = async (calId, id, body, sendUpdates) => {
        const saved = await google.patch(calId, id, body, sendUpdates);
        if (saved.status === 'cancelled' && body.status === undefined) throw Object.assign(new Error(t('event.gone')), { status: 410 });
        return saved;
      };
      // An event load that started before a write may miss it: every write counts for eventsGuard.
      const writing = (fn) => async (...args) => {
        try {
          return await fn(...args);
        } finally {
          eventsGuard.wrote();
        }
      };
      const where = () => placesLocale(resolveLang(get().settings.lang), typeof navigator === 'undefined' ? '' : navigator.language);
      api = {
        request,
        google: { ...google, insert: writing(google.insert), patch: writing(patch), remove: writing(google.remove), move: writing(google.move) },
        calsync: createCalsyncClient(request),
        gtasktimes: createGtaskTimesClient(request),
        places: createPlacesClient(request, { where }),
        weather: createWeather(request, { where }),
      };
      // Timer notifications on the phones: tied to the Google sign-in, which settings sync uses too.
      timerPush = createTimerPush({ send: (body) => platform.request('push', { method: 'POST', path: 'timer', body }), enabled: () => get().accounts.google.connected });
      const docOpts = (name, kind, initial, normalize, key) => ({
        name,
        kind,
        initial,
        normalize,
        storage: platform.storage,
        request: (method, body) => send('sync', { method, path: name, ...(body ? { body } : {}) }),
        onData: (data) => {
          set({ [key]: data });
          if (key === 'settings') platform.setTheme(data.theme);
        },
        onStatus: (syncStatus) => set({ syncStatus }),
      });
      docs.settings = createSyncDoc(docOpts('settings', 'settings', defaultSettings(), normalizeSettings, 'settings'));
      docs.planning = createSyncDoc(docOpts('planning', 'planning', emptyPlanning(), normalizePlanning, 'planning'));
      set({ settings: docs.settings.get(), planning: docs.planning.get() });
      platform.setTheme(get().settings.theme);

      // A sign-out that was cut short (the window closed in between) is finished first.
      if (platform.storage.get(SIGNING_OUT_KEY)) await get().signOut('google');
      // Nobody signed in and no sign-in to renew: whatever is still loaded here belongs to no one.
      const before = await platform.accounts();
      if (!before.google.connected && !before.google.expired) get().forgetLoaded();
      const signIn = await platform.completeSignIn();
      if (signIn && signIn.error) toast(signInErrorText(signIn.service, signIn.error), 'error');
      else if (signIn) get().claimDevice(signIn.owner);
      set({ accounts: await platform.accounts() });
      // The routines as loaded last, for the databases chosen in these settings and an account that is connected.
      if (!(signIn && !signIn.error && signIn.owner && signIn.owner !== 'same')) get().restoreRoutines(cache.routines);
      platform.onAuthChanged(async (change) => {
        const accounts = await platform.accounts();
        set({ accounts });
        if (change && change.reason === 'expired' && SERVICE_NAMES.includes(change.service)) toast(t('toast.expired', { service: t(`service.${change.service}`) }), 'error');
      });
      // Back after being out of sight for a while: Kalender on today again, as on a fresh start
      // (lib/startView.js). An open side panel keeps its place, so nothing typed is lost.
      let awayAt = null;
      platform.onAway?.(() => {
        awayAt = Date.now();
        away = true;
      });
      platform.onFocus(() => {
        if (backToToday(awayAt, Date.now()) && !get().panel) {
          get().setMain('calendar');
          get().setAnchor(new Date());
        }
        awayAt = null;
        away = false;
        if (focusRefresh({ lastAt: lastFullLoadAt, now: Date.now() })) get().refreshAll({ quiet: true });
      });
      if (typeof window !== 'undefined') {
        window.addEventListener('online', () => get().refreshAll({ quiet: true }));
        // The browser's Back or closing the tab: the browser asks before a form with unsaved changes is lost.
        if (platform.kind === 'web') {
          window.addEventListener('beforeunload', (e) => {
            if (leaveGuard.dirty() && !platform.restarting?.()) e.preventDefault();
          });
        }
        window.addEventListener('offline', () => set({ online: false }));
      }
      // The tray menu and the taskbar's jump list (also when Planner was started from it).
      const windowAction = (action) => {
        // A stop that needs input (required fields) opens the stop dialog in the window.
        if (action === 'stop') get().stopShown();
        if (action === 'tasks') get().setMain('tasks');
        const panel = launchPanel(action);
        // A form with unsaved changes asks first, as any other panel that replaces it.
        if (panel) get().openPanel(panel);
      };
      platform.onTrayAction(windowAction);
      // Started from the jump list: forms open at once, a stop waits until the timer is loaded.
      const launched = await platform.launchAction?.().catch(() => null);
      if (launched && !waitsForData(launched)) windowAction(launched);
      platform.onUpdateReady((version) => set({ updateReady: version }));
      platform.onMiniChanged((mini) => set({ mini: mini === true }));
      platform.getMini().then((mini) => set({ mini: mini === true }), () => {});
      platform.updateReady().then((version) => version && set({ updateReady: version }), () => {});
      set({ ready: true, settingsPending: get().accounts.google.connected && !platform.storage.get(syncKey('settings')) });
      if (get().accounts.google.connected) await get().afterGoogle();
      if (launched && waitsForData(launched)) windowAction(launched);
      // An .ics file or webcal link Planner was opened with (Windows), now and later.
      const takeOpened = () =>
        platform.takeCalendarOpen().then(
          (items) => (items || []).forEach((item) => get().openCalendar(item)),
          () => {},
        );
      platform.onCalendarPending(takeOpened);
      takeOpened();
      clearInterval(pollTimer);
      // In sight everything each minute; out of sight the calendars every few minutes (lib/poll.js).
      let lastPollAt = null;
      let tasksAt = null;
      pollTimer = setInterval(() => {
        const tick = pollTick({ away, lastAt: lastPollAt, tasksAt, now: Date.now() });
        if (!tick.run) return;
        lastPollAt = Date.now();
        get().poll();
        if (tick.tasks && get().accounts.google.connected) {
          tasksAt = lastPollAt;
          if (!away) lastFullLoadAt = lastPollAt;
          get().loadTasks({ quiet: true });
        }
      }, POLL_MS);
      let lastTickAt = Date.now();
      let shownToday = ymd(new Date());
      setInterval(() => {
        // The PC slept (or the tab was frozen): the data is loaded again and the reminders planned
        // again, so what was missed comes late ([buildSchedule]'s fired).
        const tickAt = Date.now();
        const slept = tickAt - lastTickAt > SLEPT_MS;
        lastTickAt = tickAt;
        // Loaded first: what changed elsewhere meanwhile (a moved meeting, a routine ticked off on
        // the phone) must not come late. Planned again after it either way.
        if (slept) {
          tasksAt = tickAt;
          const tasks = get().accounts.google.connected ? get().loadTasks({ quiet: true }).catch(() => {}) : null;
          Promise.all([get().poll().catch(() => {}), tasks]).finally(() => get().scheduleNotifications());
        }
        // Travelling: all-day events back on their own dates, the notifications planned again and
        // the shown days loaded in the new zone.
        const zone = currentZone();
        if (zone !== eventsZone) {
          set({ events: followZone(get().events, eventsZone, zone) });
          eventsZone = zone;
          get().scheduleNotifications();
          get().poll();
        }
        set({ now: Date.now() });
        // Left open past midnight on today: the calendar goes along to the new day (as the phone does), once
        // no form or drag is busy with the old one.
        const today = ymd(new Date());
        if (today !== shownToday) {
          const { device, panel, monthShown } = get();
          if (device.anchor !== shownToday || monthShown) shownToday = today;
          else if (!panel && !isDragging()) {
            shownToday = today;
            get().setAnchor(new Date());
          }
        }
      }, 15000);
    },

    /** Every other account follows the main Google account: take them from the Planner server. */
    async syncAccounts() {
      const googleIds = (a) => (a.list?.google || []).filter((x) => !x.expired).map((x) => x.acct).join(',');
      const before = googleIds(get().accounts);
      const accounts = await get().platform.syncAccounts();
      set({ accounts });
      // An extra Google account connected or disconnected on another device: its calendars come or go.
      if (get().ready && accounts.google.connected && googleIds(accounts) !== before && get().calendars.length) await get().loadCalendars();
    },

    async afterGoogle() {
      get().loadMe();
      // No copy of the settings on this device yet (a sign-in on a new one): they may still come.
      if (!get().platform.storage.get(syncKey('settings'))) set({ settingsPending: true });
      try {
        await Promise.all([docs.settings.pull(), docs.planning.pull(), get().syncAccounts()]);
      } finally {
        set({ settingsPending: false });
      }
      await get().loadCalendars();
      await get().refreshAll();
    },

    async poll({ fresh = false } = {}) {
      if (!get().accounts.google.connected) return;
      await get().flushOutbox();
      await Promise.all([docs.settings.pull(), docs.planning.pull()]);
      // An extra account that didn't answer a moment ago is asked again; one that must sign in again isn't.
      if (Object.keys(get().calAccountErrors).length && !get().calReauth) await get().loadCalendars();
      await Promise.all([get().loadTime({ fresh }), get().loadRecent(), get().loadEvents({ quiet: true, fresh }), get().loadRoutines()]);
      if (Object.keys(get().timeBoard.errors || {}).length) await get().renewTimeBoard();
      get().ensureRoutineSeries();
      get().migratePlannedRoutines();
      get().scheduleNotifications();
    },
    /** The refresh button: the sign-ins from the server again, then calendars, events, tasks, time entries and Recent. */
    async refreshNow() {
      if (!get().accounts.google.connected || get().refreshing) return;
      set({ refreshing: true });
      try {
        get().loadMe();
        await get().syncAccounts();
        await get().loadCalendars();
        await Promise.all([get().poll({ fresh: true }), get().loadTasks({ fresh: true }), get().loadToggl({ force: true }), get().loadRoutines(), get().reloadDoneTasks()]);
        await get().renewTimeBoard();
      } finally {
        set({ refreshing: false });
      }
    },
    /** The Tijd tab's period again, when it was opened: an entry changed elsewhere can be older than Recent goes. */
    renewTimeBoard: async () => {
      if (get().timeBoard.key) await get().loadTimeBoard();
    },

    async refreshAll({ quiet = false } = {}) {
      if (!get().accounts.google.connected) return;
      lastFullLoadAt = Date.now();
      await get().flushOutbox();
      if (quiet) await Promise.all([docs.settings.pull(), docs.planning.pull(), get().syncAccounts()]);
      // The calendar list too: a colour or name changed in Google shows without a restart.
      await get().loadCalendars();
      // Each part marks itself loaded for the setup screen (lib/onboarding.js setupRows).
      const part = (name) => () => set((st) => ({ loadParts: { ...st.loadParts, [name]: true } }));
      await Promise.all([
        get().loadEvents({ quiet, fresh: true }).finally(part('calendar')),
        get().loadTasks().finally(part('tasks')),
        get().loadTime({ fresh: true }).finally(part('time')),
        get().loadRecent(),
        get().loadRoutines().finally(part('routines')),
        get().reloadDoneTasks(),
        get().renewTimeBoard(),
      ]);
      await get().reconcileMeetings();
      get().ensureRoutineSeries();
      get().migratePlannedRoutines();
      get().scheduleNotifications();
    },

    // Accounts.
    /**
     * Signs in: `signIn('google')` is the main account; `signIn(service, {add: true})` adds an
     * account (an extra Google account, or another Notion or ClickUp account).
     */
    async signIn(service, { add = false } = {}) {
      const { platform } = get();
      const main = service === 'google' && !add;
      // The website leaves for the sign-in: the form's own question first, as staying after the browser's would hang the sign-in.
      if (platform.kind === 'web' && !(await get().leavePanel(leaveGuard.dirty() ? undefined : () => {}))) return;
      set({ signingIn: service });
      try {
        const signed = await platform.signIn(service, main ? undefined : { add: true });
        if (main) get().claimDevice(signed && signed.owner);
        set({ accounts: await platform.accounts() });
        if (main) await get().afterGoogle();
        else if (service === 'google') {
          await get().loadCalendars();
          await Promise.all([get().loadEvents({ quiet: true }), get().loadTasks()]);
        } else await Promise.all([get().loadTasks(), get().loadTime()]);
      } catch (e) {
        if (!/CANCELLED/.test(errText(e))) toast(signInErrorText(service, e), 'error');
      } finally {
        set({ signingIn: null });
      }
    },
    /** Toggl Track: adds a Toggl account with the API token the user typed. Returns true when connected. */
    async connectToggl(key) {
      set({ signingIn: 'toggl' });
      try {
        await get().platform.connectKey('toggl', key);
        set({ accounts: await get().platform.accounts() });
        get().loadToggl({ force: true });
        return true;
      } catch (e) {
        toast(/KEY_REFUSED/.test(errText(e)) ? t('toggl.keyRefused') : signInErrorText('toggl', e), 'error');
        return false;
      } finally {
        set({ signingIn: null });
      }
    },
    cancelSignIn: () => get().platform.cancelSignIn(),
    /** Before signing out: sends what still waits; how many changes would be lost (0: none). */
    async unsentChanges() {
      await Promise.all([get().flushOutbox(), docs.settings.flush(), docs.planning.flush()]).catch(() => {});
      return (outbox ? outbox.count() : 0) + [docs.settings, docs.planning].filter((d) => d && d.isDirty()).length;
    },
    /**
     * `signOut('google')`: out of the main account (this device). `signOut(service, acct)`:
     * disconnects that account on every device; what was loaded with it is cleared here.
     */
    async signOut(service, acct) {
      const main = service === 'google' && (acct == null || acct === 'main');
      // Changes of the last second still go to the account they were made with.
      if (main) await Promise.all([docs.settings.flush(), docs.planning.flush()]).catch(() => {});
      // Marked until the data is gone too, so a sign-out that is cut short is finished at the next start.
      if (main) get().platform.storage.set(SIGNING_OUT_KEY, true);
      await get().platform.signOut(service, main ? undefined : acct);
      const accounts = await get().platform.accounts();
      set({ accounts });
      if (service === 'google') {
        contactsLoad = null;
        set({ contacts: { list: [], reauth: false } });
      }
      if (main || service === 'toggl') {
        togglLast.clear();
        set((s) => ({ togglEntries: main ? [] : s.togglEntries.filter((e) => e.acct !== acct), togglErrors: {} }));
      }
      if (main) {
        get().forgetAccountData();
        get().platform.storage.set(SIGNING_OUT_KEY, null);
        return;
      }
      // Tasks of the sources that used the account that is gone now.
      set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).filter(([sid]) => { const src = get().sourceOf(sid); return !src || sourceAccount(src) !== service || sourceConnected(accounts, src); })) }));
      if (service === 'google') {
        await get().loadCalendars();
        await get().loadEvents({ quiet: true });
      }
      if (service === 'notion') await get().loadTime();
      saveCache();
    },
    /**
     * "Delete your data from Planner's server": everything the server keeps for this account goes
     * (worker/src/forget.js), then this device signs out. False when the server didn't do it:
     * nothing changes here then.
     */
    async deleteServerData() {
      const res = await get()
        .platform.request('sync', { method: 'DELETE', path: 'all' })
        .catch(() => null);
      if (!res || res.status !== 200) {
        toast(t('forget.failed'), 'error');
        return false;
      }
      // Nothing is left to send: the sign-out's last save would only be refused.
      docs.settings.reset();
      docs.planning.reset();
      await get().signOut('google');
      toast(t('forget.done'));
      return true;
    },
    /**
     * After signing out of the main Google account: everything that belongs to it leaves this
     * device (the synced documents with their unsent changes, the offline copy, the writes that
     * waited, what is in memory and this device's choices that name its projects), so the next
     * account starts empty and uploads none of it.
     */
    forgetAccountData() {
      const { platform } = get();
      const settings = docs.settings.reset();
      const planning = docs.planning.reset();
      set({ settings, planning, syncStatus: 'saved' });
      platform.setTheme(settings.theme);
      get().forgetLoaded();
      for (const key of [LAST_TIME_PROJECT_KEY, OPDRACHT_KEY, ME_KEY]) platform.storage.set(key, null);
      set({ me: null });
      set((s) => ({ device: { ...s.device, calFilter: null, tasksHidden: [], timeHidden: [], calHidden: [], tasksFilter: normalizeFilter(null), timeFilter: normalizeFilter(null), timeInvoiced: true, timeCollapsed: [], tasksCollapsed: [], routinesCollapsed: [], routinesFilter: normalizeRoutinesFilter(null), tasksStats: normalizeStatsFilter(null), timeStats: normalizeStatsFilter(null), routinesStats: normalizeStatsFilter(null), notify: null } }));
      saveDevice();
    },
    /**
     * A main Google sign-in takes over this device (`owner` from the sign-in, see `mainOwner`):
     * a first sign-in after a sign-out drops what is still loaded, a renewed sign-in that is not
     * known to be the same account drops everything, and the same account keeps what is here.
     */
    claimDevice(owner) {
      if (owner === 'new') get().forgetLoaded();
      else if (owner === 'unknown') get().forgetAccountData();
    },
    /** Drops what was loaded with the accounts: the offline copy, the writes that waited and what is in memory. */
    forgetLoaded() {
      const { platform } = get();
      sessionGate.end();
      clearTimeout(cacheTimer);
      cacheTimer = null;
      outbox.clear();
      for (const w of colorWrites.values()) {
        clearTimeout(w.timer);
        w.cancel();
      }
      colorWrites.clear();
      // The reminders that still would come, and what a click on a shown one opens.
      notifier?.clear();
      notifyTargets.clear();
      notifyParts.clear();
      for (const key of [CACHE_KEY, OPTIONS_KEY, ACTIVE_TIMER_KEY, FIRED_KEY, RUN_KEY]) platform.storage.set(key, null);
      clientCache.clear();
      notionMeCache.clear();
      notionMeKnown.clear();
      optionCache.clear();
      togglProjectsCache.clear();
      togglBoardLast.clear();
      togglLast.clear();
      titlesAsked.clear();
      contactsLoad = null;
      undo.clear();
      recentlyStarted.clear();
      justSent.clear();
      recentlyStopped.clear();
      eventsGuard.wrote();
      tasksGuard.wrote();
      taskEdits.clear();
      entryEdits.clear();
      togglEdits.clear();
      gttIndex = null;
      gttTimes = null;
      gttAt = 0;
      gttAsked.clear();
      set({
        gtaskTimes: null,
        calendars: [],
        calError: null,
        calAccountErrors: {},
        calReauth: null,
        events: [],
        eventErrors: {},
        loadingEvents: false,
        loadedRange: null,
        timeRange: null,
        eventsKnown: null,
        tasks: {},
        doneTasks: { key: null, list: [], loading: false },
        togglEntries: [],
        togglErrors: {},
        contacts: { list: [], reauth: false },
        schemas: {},
        cu: {},
        entries: [],
        timeErrors: {},
        timeStatusType: {},
        recent: { list: [], loading: false, error: null },
        timeBoard: { key: null, from: null, to: null, entries: [], loading: false, errors: {} },
        timeBack: TIME_BACK_STEP,
        linkedTasks: {},
        pageTitles: {},
        notionPeople: {},
        activeTimerId: null,
        panel: null,
        undoEntry: null,
        routines: { list: [], logs: [], loading: false, error: null, loaded: false },
      });
    },
    sourceOf(sid) {
      const [pid, i] = sid.split('#');
      const p = get().settings.projects.find((x) => x.id === pid);
      return p ? p.sources[Number(i)] : null;
    },

    // Settings.
    updateSettings(fn) {
      const before = get().settings;
      // Signing out: a change that was still under way is not the next account's.
      if (sessionGate.ended()) return before;
      const next = normalizeSettings(fn(structuredClone(before)));
      set({ settings: next });
      docs.settings.change(next);
      if (next.theme !== before.theme) get().platform.setTheme(next.theme);
      return next;
    },
    flushSettings: () => docs.settings.flush(),
    addProject(name) {
      let id;
      get().updateSettings((s) => {
        const p = newProject(s, name);
        id = p.id;
        s.projects.push(p);
        return s;
      });
      return id;
    },

    // View.
    setView(view) {
      // Beside a board the calendar is folded to Planning: the choice (Instellingen) waits until the
      // calendar is back.
      if (get().viewBefore) {
        set({ viewBefore: { view } });
        saveDevice();
        return;
      }
      // A view chosen by hand: Back no longer returns, and Maand opens on its own place again.
      const from = get().device.view || defaultView(get().settings.view, window.innerWidth);
      const day = (from === 'schedule' && view !== from && scheduleFollow.topDay()) || get().device.anchor;
      set((s) => ({ device: { ...s.device, view, anchor: day }, scheduleLen: SCHEDULE_DAYS, backTo: null, ...(view !== from ? { monthJump: { n: s.monthJump.n + 1, show: false } } : {}) }));
      saveDevice();
      loadShown();
    },
    /** A day clicked in another view opens in Dag (lib/dayOpen.js); Back returns to that view ([back], Wim, 2026-12-17). */
    openDay(date) {
      const s = get();
      // Beside a board the folded calendar stays Planning: the day only becomes the first one shown.
      if (s.viewBefore) {
        set((st) => ({ device: { ...st.device, anchor: ymd(date) }, scheduleLen: SCHEDULE_DAYS, monthJump: { n: st.monthJump.n + 1, show: false } }));
        saveDevice();
        loadShown();
        return;
      }
      const from = s.device.view || defaultView(s.settings.view, window.innerWidth);
      const view = dayOpenTarget(from);
      const backTo = dayBackTo(from, s.device.anchor, s.backTo, ymd(date));
      set((st) => ({ device: { ...st.device, view, anchor: ymd(date) }, scheduleLen: SCHEDULE_DAYS, backTo }));
      saveDevice();
      loadShown();
    },
    /** Back after a clicked day: the view and day it was opened from. */
    back() {
      const to = get().backTo;
      if (!to) return;
      set((st) => ({ device: { ...st.device, view: to.view, anchor: to.anchor }, scheduleLen: SCHEDULE_DAYS, backTo: null }));
      saveDevice();
      loadShown();
    },
    /** Goes to `date`. `show`: that day itself must be in sight in Maand (a search result), not just its month. */
    setAnchor(date, { show = false } = {}) {
      set((s) => ({ device: { ...s.device, anchor: ymd(date) }, scheduleLen: SCHEDULE_DAYS, monthJump: { n: s.monthJump.n + 1, show } }));
      saveDevice();
      loadShown();
    },
    /** Maand was scrolled into another month: the title follows; loaded once the scrolling slows down. */
    monthScrolled(date) {
      set((s) => ({ device: { ...s.device, anchor: ymd(date) } }));
      clearTimeout(monthLoad);
      monthLoad = setTimeout(() => {
        saveDevice();
        loadShown();
      }, 150);
    },
    setDevice(patch) {
      set((s) => ({ device: { ...s.device, ...patch } }));
      saveDevice();
    },
    /** Changes which notifications come on this device (lib/deviceNotify.js) and reschedules them. */
    setDeviceNotify(change) {
      const s = get();
      get().setDevice({ notify: normalizeDeviceNotify(change(deviceNotifyOf(s.device.notify, s.settings))) });
      get().scheduleNotifications();
    },
    /** The hour grid's zoom (Dag, 3 dagen, Week; this device): at once on screen, saved once it rests. */
    setGridZoom(zoom) {
      set((s) => ({ device: { ...s.device, gridZoom: clampZoom(zoom) } }));
      clearTimeout(zoomSave);
      zoomSave = setTimeout(saveDevice, 400);
    },
    /** Folds a project or category group of Taken, Routines or Tijd shut or open (this device; lib/fold.js). */
    setFolded(list, key, shut) {
      const field = FOLD_LISTS[list];
      if (!field) return;
      get().setDevice({ [field]: setFolded(get().device[field], key, shut) });
    },
    range,
    saveCacheSoon,
    /** Planning scrolled near its top: four weeks earlier, the list keeps its place (Calendar.jsx). */
    earlierSchedule() {
      if (get().scheduleLen >= SCHEDULE_MAX_DAYS || !rangeInside(shownRange(), get().loadedRange)) return false;
      set((s) => ({ device: { ...s.device, anchor: ymd(addDays(parseYMD(s.device.anchor), -SCHEDULE_DAYS)) }, scheduleLen: s.scheduleLen + SCHEDULE_DAYS }));
      saveDevice();
      loadShown();
      return true;
    },
    /**
     * Planning scrolled near its end: four more weeks, loaded through the normal range loading. Only
     * once the days shown so far are loaded, and at most ten years in all.
     */
    moreSchedule() {
      if (get().scheduleLen >= SCHEDULE_MAX_DAYS || !rangeInside(shownRange(), get().loadedRange)) return false;
      set((s) => ({ scheduleLen: Math.min(SCHEDULE_MAX_DAYS, s.scheduleLen + SCHEDULE_DAYS) }));
      loadShown();
      return true;
    },
    toggleMonth: () => set((s) => ({ monthOpen: !s.monthOpen })),
    setScrolledAway: (away) => get().scrolledAway !== away && set({ scrolledAway: away }),
    setMonthToday: (v) => set((s) => (s.monthToday === v ? s : { monthToday: v })),
    setScheduleToday: (v) => set((s) => (s.scheduleToday === v ? s : { scheduleToday: v })),
    // Another panel replaces the open one; one with unsaved changes asks first (lib/leaveGuard.js).
    openPanel: (panel) => {
      leaveWith(leaveGuard, askDiscard, () => set({ panel }));
    },
    closePanel: () => set({ panel: null }),
    /** The open panel closed by hand (its cross, Escape): asks first while it holds unsaved changes. */
    leavePanel: (close = () => set({ panel: null })) => leaveWith(leaveGuard, askDiscard, close),
    /** The open panel's "unsaved changes" check; returns the function that takes it off. */
    setLeaveGuard: (isDirty) => leaveGuard.set(isDirty),
    /** Asks one question; one that was still open counts as cancelled, so what waits for it goes on. */
    ask: (confirm) =>
      new Promise((resolve) => {
        const open = get().confirm;
        set({ confirm: { ...confirm, seq: (open?.seq || 0) + 1, resolve } });
        open?.resolve(undefined);
      }),
    answer(value) {
      const c = get().confirm;
      set({ confirm: null });
      if (c) c.resolve(value);
    },

    // Calendars and events.
    /**
     * Every Google account's calendar list (the main account first): a calendar is read and written
     * with the account that owns it, else the first account that lists it. An extra account that
     * fails keeps its calendars, and says so (`calAccountErrors`, by account).
     */
    async loadCalendars() {
      const extra = (get().accounts.list?.google || []).filter((a) => !a.main && !a.expired);
      const before = get().calendars;
      const same = sessionGate.mark();
      const [mainResult, ...extraResults] = await Promise.all([undefined, ...extra.map((a) => a.acct)].map((acct) => api.google.calendars(acct).then((calendars) => ({ calendars }), (error) => ({ error }))));
      if (!same()) return;
      if (mainResult.error) {
        set({ calError: calErrText(mainResult.error), calReauth: isScopeError(mainResult.error) ? 'main' : null });
        return;
      }
      const lists = [{ acct: 'main', calendars: mainResult.calendars }, ...extra.map((a, i) => ({ acct: a.acct, calendars: extraResults[i].error ? before.filter((c) => c.acct === a.acct) : extraResults[i].calendars }))];
      const calAccountErrors = Object.fromEntries(extra.flatMap((a, i) => (extraResults[i].error ? [[a.acct, `${a.name || t('service.google')}: ${calErrText(extraResults[i].error)}`]] : [])));
      // The birthdays calendar is named in the app's language (Google names it after nothing).
      set({ calendars: mergeAccountCalendars(lists).map((c) => (c.birthdays ? { ...c, name: t('calendar.birthdays') } : c)), calError: null, calAccountErrors, calReauth: extraResults.some((r) => isScopeError(r.error)) ? 'extra' : null });
      saveCache();
    },
    calOn(id) {
      const c = get().settings.cal[id];
      return c ? c.on !== false : true;
    },
    /**
     * A calendar's colour, changed in Planner: written to the Google account's calendar list (Wim,
     * 2026-12-05), so Google and every device show it. Planner keeps no copy of its own, except for
     * the birthdays calendar, which has no entry in that list.
     */
    async setCalendarColor(id, color) {
      const drop = (s) => ({ ...s, cal: { ...s.cal, [id]: { ...(s.cal[id] || {}), color: null } } });
      if (isBirthdays(id)) {
        get().updateSettings((s) => ({ ...s, cal: { ...s.cal, [id]: { ...(s.cal[id] || {}), color } } }));
        return true;
      }
      const before = colorWrites.get(id)?.before ?? (get().calendars.find((c) => c.id === id) || {}).color;
      set((x) => ({ calendars: x.calendars.map((c) => (c.id === id ? { ...c, color } : c)) }));
      // The colour wheel reports every step of a drag: only where it stops goes to Google.
      const prev = colorWrites.get(id);
      if (prev) {
        clearTimeout(prev.timer);
        prev.cancel();
      }
      const settled = await new Promise((resolve) => colorWrites.set(id, { before, timer: setTimeout(() => resolve(true), 600), cancel: () => resolve(false) }));
      if (!settled) return false;
      colorWrites.delete(id);
      try {
        const cal = await api.google.setCalendarColor(id, color);
        set((x) => ({ calendars: x.calendars.map((c) => (c.id === id ? { ...c, color: cal.color } : c)) }));
        if (get().settings.cal[id]?.color) get().updateSettings(drop);
        saveCache();
        return true;
      } catch (e) {
        set((x) => ({ calendars: x.calendars.map((c) => (c.id === id ? { ...c, color: before } : c)) }));
        toast(t('calendar.colorFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /** A Planner project's colour by its id, or null. */
    projectColorOf(id) {
      return (get().settings.projects.find((p) => p.id === id) || {}).color || null;
    },

    calColor(id) {
      const c = get().settings.cal[id];
      return (c && c.color) || (get().calendars.find((x) => x.id === id) || {}).color || '#2D7FF9';
    },
    /**
     * Events of the stretch around what is shown; the weeks loaded before stay next to it unless
     * `fresh`. The coming days always come along for the reminders (lib/loadedSpan.js withSoon): they
     * are in `events` too, outside `loadedRange` when they don't touch what is shown.
     */
    async loadEvents({ quiet = false, ahead: further = false, fresh = false } = {}) {
      const { calendars } = get();
      // No calendars to wait for (the list failed to load): show the planned tasks anyway.
      if (!calendars.length) {
        triedAt.events = Date.now();
        if (get().calError) set({ loadedRange: { from: new Date(-8.64e15), to: new Date(8.64e15) } });
        return;
      }
      const r = range(further, EVENT_AHEAD_WEEKS);
      const { from, to, soon } = withSoon(addDays(r.start, -1), addDays(r.end, 1), new Date());
      if (!quiet) set({ loadingEvents: true });
      const ticket = eventsGuard.begin();
      // Its answer is dropped now (superseded): this load asks for the weeks around again.
      if (!further) ahead = null;
      // Every calendar of every account loads (pc-shell, as the phone): the calendar's filter only chooses what shows.
      const stretch = (a, b) => Promise.all(calendars.map((c) => api.google.events(c.id, a, b).then((list) => ({ id: c.id, list }), (e) => ({ id: c.id, error: errText(e) }))));
      const [results, soonResults] = await Promise.all([stretch(from, to), soon ? stretch(soon.from, soon.to) : []]);
      const verdict = eventsGuard.verdict(ticket);
      // A newer load answers instead; after a write here, this answer may miss it: load once more.
      if (verdict === 'superseded') return;
      if (verdict === 'outdated') return get().loadEvents({ quiet, ahead: further, fresh });
      const events = [];
      const eventErrors = {};
      for (const res of results) {
        if (res.error) {
          eventErrors[res.id] = res.error;
          events.push(...get().events.filter((ev) => ev.calId === res.id));
        } else events.push(...res.list);
      }
      const span = spanAfter(from, to, fresh);
      // Nothing answered (offline, Google is down): the planned tasks show, but these days' events are not known.
      const answered = results.some((res) => !res.error);
      const eventsKnown = !answered ? get().eventsKnown : fresh ? { from, to } : loadedSpan(get().eventsKnown, from, to, EVENT_DAYS);
      const key = (e) => `${e.calId}|${e.id}`;
      let all = mergeLoaded(get().events, withBusyTitles(events, calendars, t('event.busy')), from, to, span, { key });
      if (soon) {
        const coming = [];
        for (const res of soonResults) {
          if (res.error) {
            eventErrors[res.id] = eventErrors[res.id] || res.error;
            coming.push(...get().events.filter((ev) => ev.calId === res.id && ev.end > soon.from && ev.start < soon.to));
          } else coming.push(...res.list);
        }
        all = mergeLoaded(all, withBusyTitles(coming, calendars, t('event.busy')), soon.from, soon.to, { from: -Infinity, to: Infinity }, { key });
      }
      set({ events: withQueuedEvents(all, get().events), eventErrors, loadingEvents: false, loadedRange: span, eventsKnown });
      triedAt.events = Date.now();
      // Not after its own answer, nor without one: that would ask again and again.
      if (!further && answered) loadAhead();
    },

    eventWrite: async (fn) => {
      try {
        return await fn();
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        await get().loadEvents({ quiet: true });
        return null;
      }
    },

    /**
     * A new event; with `guests`, Google emails them an invitation only when `sendUpdates` is 'all'.
     * `status`: {type, autoDecline, declineMessage, place, placeLabel} for out of office, focus time
     * or a working location (lib/statusEvents.js), with the times and fields Google asks of it.
     */
    async createEvent({ calId, title, start, end, allDay = false, transparency, description, location, recurrence, guests, colorId, style, status, reminders, extendedProperties, sendUpdates = 'none', reload = true, timeZone, visibility, conferenceData, guestRights, attachments }) {
      return get().eventWrite(async () => {
        const attendees = guests && guests.length && !status ? { attendees: mergeAttendees([], guests) } : {};
        const extra = { ...(location && !status ? { location } : {}), ...(recurrence && recurrence.length ? { recurrence } : {}), ...(Array.isArray(reminders) && !status ? { reminders: remindersBody(reminders, null) } : {}), ...(status ? {} : { ...(visibility && visibility !== 'default' ? { visibility } : {}), ...(conferenceData ? { conferenceData } : {}), ...(guestRights ? rightsBody(guestRights) : {}), ...(attachments && attachments.length ? { attachments } : {}) }) };
        const times = status ? statusTimes(status.type, { start, end, allDay }) : { start, end, allDay };
        const statusFields = status ? { ...statusFixed(status.type), ...statusProps(status.type, status) } : {};
        const ev = await api.google.insert(calId, { summary: title, ...toGoogleTimes(times.start, times.end, times.allDay, timeZone), ...(transparency ? { transparency } : {}), ...(description ? { description } : {}), ...(colorId ? { colorId } : {}), ...(style ? newStyleFields(style, get().projectColorOf) : {}), ...(extendedProperties ? { extendedProperties } : {}), ...attendees, ...extra, ...statusFields }, sendUpdates);
        set((s) => ({ events: [...s.events, ev] }));
        // A repeating event's other occurrences come from Google.
        if (recurrence && recurrence.length && reload) await get().loadEvents({ quiet: true });
        return ev;
      });
    },

    /**
     * A calendar file or link opened with, dropped on or pasted into Planner ({kind: 'ics', text} or
     * {kind: 'link', url}): one event opens the new-event panel filled in, several open the list to
     * add, a Google Calendar event link opens that event, a webcal feed Google Calendar's subscribe page.
     */
    async openCalendar(item) {
      if (!item) return false;
      const link = item.kind === 'link' ? parseLink(item.url) : null;
      if (item.kind === 'link' && !link) return false;
      if (link && link.kind === 'subscribe') {
        get().platform.openExternal(link.url);
        return true;
      }
      if (link && link.kind === 'existing') return get().openEventById(link.eventId, link.calendarId);
      // One more than the list holds tells that the file has more.
      const found = link ? link.events : parseIcs(item.text, MAX_EVENTS + 1);
      const events = found.slice(0, MAX_EVENTS);
      if (found.length > MAX_EVENTS) toast(t('import.more', { n: MAX_EVENTS }));
      if (!events.length) {
        toast(t('import.none'), 'error');
        return false;
      }
      get().openPanel(events.length === 1 ? { type: 'new', kind: 'event', prefill: events[0], seq: Date.now() } : { type: 'import', events, seq: Date.now() });
      return true;
    },

    /** Opens a Google Calendar event by its id: loaded, or read from its calendar (or each primary calendar). */
    async openEventById(eventId, calendarId) {
      const { events, calendars } = get();
      const loaded = events.find((e) => e.id === eventId && (!calendarId || e.calId === calendarId)) || events.find((e) => e.id === eventId);
      if (loaded) {
        get().openPanel({ type: 'event', calId: loaded.calId, id: loaded.id });
        return true;
      }
      const tryCals = [...new Set([calendarId, ...calendars.filter((c) => c.primary).map((c) => c.id)].filter((id) => id && calendars.some((c) => c.id === id)))];
      for (const calId of tryCals) {
        const ev = await api.google.event(calId, eventId).catch(() => null);
        if (ev) {
          set((s) => ({ events: s.events.some((x) => x.calId === ev.calId && x.id === ev.id) ? s.events : [...s.events, ev] }));
          get().openPanel({ type: 'event', calId: ev.calId, id: ev.id });
          return true;
        }
      }
      toast(t('import.notFound'), 'error');
      return false;
    },

    /** Adds the chosen events of a calendar file to one calendar, without guests. */
    /** Answers the events that could not be added, so trying again doesn't add the others twice. */
    async addImported(calId, events) {
      const left = [];
      for (const ev of events) {
        if (!(await get().createEvent({ calId, title: ev.title || t('event.untitled'), start: ev.start, end: ev.end, allDay: ev.allDay, description: ev.description || undefined, location: ev.location || undefined, recurrence: ev.recurrence, timeZone: ev.timeZone, reload: false }))) left.push(ev);
      }
      const made = events.length - left.length;
      if (made && events.some((ev) => ev.recurrence && ev.recurrence.length)) await get().loadEvents({ quiet: true });
      if (made) toast(t('import.added', { n: made }));
      return left;
    },

    /** The series an occurrence belongs to, or null when it can't be read now (its form then shows no repeat). */
    async loadSeries(calId, id) {
      try {
        const series = await api.google.event(calId, id);
        return series && series.recurrence ? series : null;
      } catch {
        return null;
      }
    },

    /** For a repeating event: 'this' | 'following' | 'all', or null when cancelled. */
    askScope(ev, verb, { self = true, following = true } = {}) {
      if (!ev.recurringEventId) return Promise.resolve('this');
      return get().ask(scopeQuestion(verb, { self, following }, t));
    },

    /** Asks whether Google should email the guests about a new or changed guest list: 'all', 'none' or null (cancel). */
    askInvite(isNew) {
      return get().ask({ title: t('invite.title'), body: t(isNew ? 'invite.bodyNew' : 'invite.bodyChanged'), options: [{ value: 'all', label: t('notify.yes'), primary: true }, { value: 'none', label: t('notify.no') }], cancel: true });
    },

    /** Your own addresses (never added as a guest): the primary calendar of that Google account and the given one. */
    ownAddresses(calId) {
      const { calendars } = get();
      const acct = calendarAcct(calendars, calId);
      const primary = calendars.find((c) => c.primary && (c.acct || 'main') === acct);
      return [primary && primary.id, calId].filter((x) => x && x.includes('@'));
    },

    /** Saves an event change; for an event with guests, asks whether to notify them first. */
    async saveEvent(ev, changes) {
      // The project or colour alone stays on your own copy: the guests aren't told, and on an
      // invitation the series can't be split into a new event of your own (lib/eventStyle.js).
      const styleOnly = onlyStyle(ev, changes);
      const invitation = ev.hasGuests && !ev.organizerSelf;
      const scope = changes.noUndo ? 'this' : await get().askScope(ev, 'edit', { self: !changes.repeat && changes.visibility === undefined, following: !(styleOnly && invitation) });
      if (!scope) return null;
      let sendUpdates = 'none';
      const newGuests = changes.guests && guestsChanged(guestsOf(ev.rawAttendees), changes.guests) ? changes.guests : null;
      // The guests as they were before the first change in the form: one added elsewhere meanwhile stays.
      const guestsBefore = changes.guestsBefore || ev.rawAttendees;
      if (newGuests) {
        const choice = await get().askInvite(false);
        if (!choice) return null;
        sendUpdates = choice;
      } else if (ev.hasGuests && !styleOnly) {
        const choice = await get().ask({ title: t('notify.title'), body: t('notify.body'), options: [{ value: 'all', label: t('notify.yes'), primary: true }, { value: 'none', label: t('notify.no') }], cancel: true });
        if (!choice) return null;
        sendUpdates = choice;
      }
      return get().eventWrite(async () => {
        const body = {};
        const moves = !!changes.calId && changes.calId !== ev.calId;
        if (changes.title !== undefined) body.summary = changes.title;
        if (changes.description !== undefined) body.description = changes.description;
        if (changes.location !== undefined) body.location = changes.location;
        // Its own reminders or the calendar's defaults; e-mail reminders stay (lib/eventReminders.js).
        if (changes.reminders !== undefined) body.reminders = remindersBody(changes.reminders, ev.reminders);
        if (changes.transparency !== undefined) body.transparency = changes.transparency;
        // Google Meet, who sees it, what guests may do, Drive files (lib/eventExtras.js).
        if (changes.visibility !== undefined) body.visibility = changes.visibility;
        if (changes.conferenceData !== undefined) body.conferenceData = changes.conferenceData;
        if (changes.guestRights) Object.assign(body, rightsBody(changes.guestRights));
        if (changes.attachments) body.attachments = changes.attachments;
        // Out of office, focus time, working location: their own settings (lib/statusEvents.js).
        if (changes.status) Object.assign(body, statusProps(ev.eventType, { declineMode: ev.declineMode, chatStatus: ev.chatStatus, ...changes.status }, true));
        // The event's project and own colour live on the Google event (lib/eventStyle.js).
        if (changes.style) Object.assign(body, styleFields(ev, changes.style, get().projectColorOf));
        let allDay = changes.allDay ?? ev.allDay;
        if (changes.start && isStatus(ev)) {
          const times = statusTimes(ev.eventType, { start: changes.start, end: changes.end, allDay });
          changes = { ...changes, start: times.start, end: times.end };
          allDay = times.allDay;
        }
        // An event Google keeps from 0:00 to 0:00 with times keeps times (shown as all-day).
        allDay = asDates(ev, allDay);
        // It keeps its own time zone, or gets the one chosen here (always with its times).
        const zone = (!allDay && changes.start && validZone(changes.zone)) || null;
        if (changes.start) Object.assign(body, toGoogleTimes(changes.start, changes.end, allDay, zone || seriesZone(ev)));
        // An event that starts repeating (or, undone, stops): its rule, with the times and time zone Google needs beside it.
        if (changes.repeat && !ev.recurringEventId) {
          const at = withRepeat(zone ? { ...ev, timeZone: zone } : ev, changes.start ? changes : ev, changes.repeat, (changes.start ? changes : ev).start, allDay);
          Object.assign(body, toGoogleTimes(at.start, at.end, allDay, zone || seriesZone(ev)), { recurrence: at.recurrence });
        }
        // A repeating event that still waits here (made offline) is its own series: its days move along.
        if (changes.start && !changes.repeat && !ev.recurringEventId && ev.recurrence?.length) {
          const was = seriesZone(ev) || ownZone();
          const to = zone || was;
          const lines = moveRecurrence(ev.recurrence, ev.start, rezone(changes.start, to, was), allDay, was);
          body.recurrence = to === was ? lines : seriesInZone(body, was, to, lines).recurrence;
        }
        // The guest list as Google has it now: an answer or guest added since loading is kept.
        // The files too: one attached elsewhere since loading is kept (audit 2026-12-22, round 12).
        // While a change of it waits here, the copy shown is the newest (audit 2026-12-22, round 13).
        if (body.attachments && scope === 'this') body.attachments = rebaseAttachments(ev.attachments, changes.attachments, (await freshSlot(ev)).attachments);
        if (newGuests && scope === 'this') body.attendees = mergeAttendees((await freshAttendees(ev.calId, ev.id)) ?? ev.rawAttendees, newGuests, guestsBefore);
        if (scope !== 'this') {
          let series = await api.google.event(ev.calId, ev.recurringEventId);
          if (!series) throw new Error(t('recurring.seriesGone'));
          const rules = series.recurrence;
          if (body.attachments) body.attachments = rebaseAttachments(ev.attachments, changes.attachments, (outbox && outbox.targets('google').has(series.id) ? ev : series).attachments);
          // One that stops repeating is the occurrence that was open, with its own text, guests and time.
          const stops = changes.repeat?.kind === 'none';
          const attendees = newGuests ? mergeAttendees(stops || (outbox && outbox.targets('google').has(series.id)) ? ev.rawAttendees : series.rawAttendees, newGuests, guestsBefore) : null;
          // Google names occurrences after their moment: what links to one is renamed with it.
          const rename = async (calId, plan, open) => {
            const next = (id) => (id === ev.id ? open : id === series.id && calId !== ev.calId ? plan.to.id : renamedInstance(id, series, plan));
            get().moveMeetings((l) => l.cal === ev.calId && !!next(l.ev), (l) => ({ cal: calId, ev: next(l.ev) }));
            // Its own meeting note was on the occurrence that Google drops with the old name.
            if (!stops && open !== ev.id && ev.noteId && ev.noteId !== series.noteId) await api.google.patch(calId, open, noteFields({ id: ev.noteId, title: ev.noteTitle || '' }), 'none').catch(() => {});
          };
          // Another time zone: worked out at the same clock times in the series' own, then written in the new one.
          const was = seriesZone(series) || ownZone();
          const rezoned = !!zone && zone !== was;
          // Its tasks go along with this occurrence, as with a single event (Android does the same); before `rename`, which gives their links another id.
          const there = changes.start ? { ...ev, start: changes.start, end: changes.end, allDay } : null;
          const takeTasks = async () => {
            if (!there) return;
            if (parseSlot(ev.description).keys.length && get().isSlotEvent(ev)) await get().planSlotTasks(ev, there, changes.went);
            else if (!allDay) await get().planEventTasks(ev, there, changes.went);
          };
          if (rezoned) changes = { ...changes, ...changeZone({ start: changes.start, end: changes.end }, zone, was) };
          if (scope === 'all' || isFirst(series, ev)) {
            if (attendees) body.attendees = attendees;
            const shifted = changes.start ? shiftSeriesTimes(series, ev, changes.start, changes.end, allDay) : series;
            const days = changes.start ? allDay : asDates(stops ? ev : series);
            if (!stops && (rezoned || +shifted.start !== +series.start || days !== asDates(series))) series = withSkipped(series, await api.google.skipped(ev.calId, series.id));
            // This occurrence's place in the series, before and after.
            const place = ev.originalStart || ev.start;
            const goes = occurrenceAt(series, ev, (changes.start ? changes : ev).start, days);
            let open = goes;
            if (changes.start) {
              Object.assign(body, toGoogleTimes(shifted.start, shifted.end, allDay, seriesZone(series)));
              // The days in the repeat rule move along with the first date.
              const recurrence = moveRecurrence(series.recurrence, place, goes, allDay, seriesZone(series));
              if (recurrence.length && JSON.stringify(recurrence) !== JSON.stringify(rules)) body.recurrence = recurrence;
            }
            if (changes.repeat) {
              // Another rule for the whole series, without the days that were left out before.
              const now = changes.start ? changes : ev;
              const moved = { ...series, recurrence: moveRecurrence(series.recurrence, place, goes, days, seriesZone(series)) };
              const at = withRepeat(moved, stops ? now : shifted, changes.repeat, open, days);
              if (stops) Object.assign(body, occurrenceBody(series, ev, body));
              Object.assign(body, toGoogleTimes(at.start, at.end, days, seriesZone(series)), { recurrence: at.recurrence });
              // Its first day under the new rule may be a later one.
              open = withRepeat(moved, { start: open, end: open }, changes.repeat, open, days).start;
            }
            if (rezoned) Object.assign(body, seriesInZone(body, was, zone, series.recurrence));
            // To the other calendar first: when Google refuses that, nothing has changed yet.
            const calId = moves ? (await api.google.move(ev.calId, series.id, changes.calId)).calId : ev.calId;
            if (Object.keys(body).length) {
              await api.google.patch(calId, series.id, body, sendUpdates).catch(async (e) => {
                // "Niet opgeslagen" has to be true: back to its own calendar.
                if (moves) await api.google.move(calId, series.id, ev.calId).catch(() => {});
                throw e;
              });
            }
            await takeTasks();
            await rename(calId, { from: place, to: { id: series.id, start: goes, asDays: days, zone: rezoned ? zone : null } }, stops ? series.id : instanceId(series.id, rezoned ? rezone(open, was, zone) : open, days));
          } else {
            // Where the instance stood in the series, also when it was moved on its own before.
            const splitAt = ev.originalStart || ev.start;
            const instances = hasCount(series.recurrence) ? await api.google.instances(ev.calId, series.id) : null;
            if (!stops) series = withSkipped(series, await api.google.skipped(ev.calId, series.id));
            const times = changes.start ? changes : stops ? ev : followingTimes(series, splitAt);
            const asDays = changes.start ? allDay : asDates(stops ? ev : series);
            const rest = splitRecurrence(series, splitAt, instances);
            const moved = moveRecurrence(rest, splitAt, times.start, asDays, seriesZone(series));
            const { start, end, recurrence } = changes.repeat ? withRepeat({ timeZone: series.timeZone, recurrence: moved }, times, followingRepeat(series, ev, changes.repeat, rest), times.start, asDays) : { ...times, recurrence: moved };
            // The new series first: when that fails, the old one still holds every occurrence.
            const next = followingSeriesBody(stops ? { ...ev, timeZone: series.timeZone } : series, { changes: { ...body, ...(attendees ? { attendees } : {}) }, start, end, allDay: asDays, recurrence });
            const made = await api.google.insert(changes.calId || ev.calId, rezoned ? seriesInZone(next, was, zone) : next, sendUpdates);
            try {
              await api.google.patch(ev.calId, series.id, { recurrence: endSeriesBefore(rules, splitAt, asDates(series)) }, sendUpdates);
            } catch (e) {
              // The old series still runs on: take the new one away again, so nothing shows twice.
              await api.google.remove(made.calId, made.id, sendUpdates).catch(() => {});
              throw e;
            }
            await takeTasks();
            await rename(made.calId, { from: splitAt, after: splitAt, to: { id: made.id, start: times.start, asDays, zone: rezoned ? zone : null } }, recurrence ? instanceId(made.id, rezoned ? rezone(start, was, zone) : start, asDays) : made.id);
          }
          await get().loadEvents({ quiet: true });
          closeEvent(ev);
          return true;
        }
        let saved = ev;
        if (moves && ev.recurringEventId) {
          // Google moves a series, never one of its occurrences: a single copy in the other calendar takes its place.
          saved = await api.google.insert(changes.calId, followingSeriesBody(zone ? { ...ev, timeZone: zone } : ev, { changes: body, start: changes.start || ev.start, end: changes.end || ev.end, allDay }), sendUpdates);
          try {
            await api.google.remove(ev.calId, ev.id, sendUpdates);
          } catch (e) {
            await api.google.remove(saved.calId, saved.id, sendUpdates).catch(() => {});
            throw e;
          }
        } else {
          const showAs = (from, to) => set((s) => ({ events: s.events.map((x) => (x.calId === from.calId && x.id === from.id ? to : x)) }));
          // To the other calendar first: when Google refuses that, nothing has changed yet.
          if (moves) {
            saved = await api.google.move(ev.calId, ev.id, changes.calId);
            showAs(ev, saved);
          }
          if (Object.keys(body).length) {
            const there = saved;
            saved = await api.google.patch(there.calId, there.id, body, sendUpdates).catch(async (e) => {
              if (moves && (await api.google.move(there.calId, there.id, ev.calId).catch(() => null))) showAs(there, ev);
              else if (moves) get().moveMeetings((l) => l.cal === ev.calId && l.ev === ev.id, () => ({ cal: there.calId, ev: there.id }));
              throw e;
            });
          }
        }
        if (moves) get().moveMeetings((l) => l.cal === ev.calId && l.ev === ev.id, () => ({ cal: saved.calId, ev: saved.id }));
        // The tasks that moved along, for the undo.
        let went = null;
        set((s) => ({ events: s.events.map((x) => ((x.calId === ev.calId || x.calId === saved.calId) && x.id === ev.id ? saved : x)) }));
        if (get().panel && get().panel.type === 'event' && get().panel.id === ev.id) set({ panel: { type: 'event', calId: saved.calId, id: saved.id } });
        if (changes.start && parseSlot(ev.description).keys.length && get().isSlotEvent(saved)) went = await get().planSlotTasks(ev, saved, changes.went);
        else if (changes.start && !saved.allDay) went = await get().planEventTasks(ev, saved, changes.went);
        // "Ongedaan maken" after a drag or Opslaan: the changed fields go back (lib/undoEdits.js).
        const back = changes.noUndo ? null : eventRevert(ev, changes);
        // An all-day event lets its tasks go; undo gives back those that were left alone since.
        const freed =
          back && saved.allDay && !ev.allDay
            ? Object.entries(get().planning.meetings || {})
                .filter(([, l]) => l && l.cal === saved.calId && l.ev === saved.id)
                .map(([key, link]) => ({ key, link, was: findTask(key) }))
            : [];
        if (changes.repeat) {
          // Its occurrences come from Google, each with its own id: the linked tasks go to the first, and back on undo.
          const was = ev.recurrence ? instanceId(ev.id, ev.start, asDates(ev)) : ev.id;
          const is = changes.repeat.kind === 'none' ? saved.id : instanceId(saved.id, saved.start, allDay);
          get().moveMeetings((l) => l.cal === saved.calId && (l.ev === was || l.ev === saved.id), () => ({ ev: is }));
          await get().loadEvents({ quiet: true });
          closeEvent(ev);
        }
        if (back) {
          get().pushUndo(t(eventUndoLabel(changes)), () => {
            const now = get().currentEvent(saved) || saved;
            // Takes back only the files added or taken out here.
            const files = back.attachments ? { attachments: rebaseAttachments(changes.attachments, back.attachments, now.attachments) } : {};
            const links = freed.filter(({ key, was }) => {
              const task = findTask(key);
              return !was || !task || (task.ps === was.ps && task.pe === was.pe);
            });
            if (links.length) savePlanning({ ...get().planning, meetings: restoreLinks(get().planning.meetings, links.map(({ key, link }) => [key, link])) });
            return get().saveEvent(now, { ...back, ...files, noUndo: true, ...(went ? { went } : {}) });
          });
        }
        await get().reconcileMeetings();
        return saved;
      });
    },

    /** Your own answer to an invitation (Google sends the update, as it does for RSVPs). */
    async respond(ev, response) {
      return get().eventWrite(async () => {
        const saved = await api.google.patch(ev.calId, ev.id, { attendees: rsvpAttendees((await freshAttendees(ev.calId, ev.id)) ?? ev.rawAttendees, response) }, 'all');
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        return saved;
      });
    },

    /** The meeting notes `ev` can link: from the database of project `projectId`, that day first (lib/meetingNotes.js). */
    async meetingNoteChoices(ev, projectId) {
      const cfg = notesOfProject(get().settings.projects, projectId);
      if (!cfg) return [];
      return rankNotes(await N(acctOf(cfg)).query(cfg.db, notesQuery(cfg)), cfg, ev.start);
    },

    /**
     * Links `note` ({id, title}) to `ev`, or unlinks it (null). It lives on your own copy of the
     * event, so the guests are never told; "Ongedaan maken" puts the old link back.
     */
    async setMeetingNote(ev, note, { noUndo = false } = {}) {
      const before = ev.noteId ? { id: ev.noteId, title: ev.noteTitle || '' } : null;
      return get().eventWrite(async () => {
        const saved = await api.google.patch(ev.calId, ev.id, noteFields(note), 'none');
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        if (!noUndo) get().pushUndo(t(note ? 'note.linked' : 'note.unlinked'), () => get().setMeetingNote(get().currentEvent(saved) || saved, before, { noUndo: true }));
        return saved;
      });
    },

    /**
     * A new meeting note for `ev` in the database of project `projectId`: its title, date, the
     * guests who are Notion people, and in the body a link to the event and the guest list. Then
     * linked to the event. "Ongedaan maken" archives the note and puts the old link back.
     */
    async createMeetingNote(ev, projectId) {
      const cfg = notesOfProject(get().settings.projects, projectId);
      if (!cfg) return null;
      const before = ev.noteId ? { id: ev.noteId, title: ev.noteTitle || '' } : null;
      return get().eventWrite(async () => {
        const n = N(acctOf(cfg));
        const guests = noteGuests(ev);
        const people = cfg.people && guests.length ? peopleForGuests(guests, await n.users().catch(() => [])) : [];
        const page = await n.create(cfg.db, noteProperties(cfg, ev, people, t('event.untitled')), noteBody(ev, { event: t('note.eventLink'), guests: t('note.guests') }));
        const note = { id: page.id, title: ev.title || t('event.untitled') };
        const saved = await api.google.patch(ev.calId, ev.id, noteFields(note), 'none').catch(async (e) => {
          // Not linked: a note nobody can reach stays behind otherwise, one more at every try.
          await n.archive(page.id).catch(() => {});
          throw e;
        });
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        get().pushUndo(t('note.created'), async () => {
          await n.archive(page.id);
          return get().setMeetingNote(get().currentEvent(saved) || saved, before, { noUndo: true });
        });
        return saved;
      });
    },

    async deleteEvent(ev) {
      // One question: the scope for a repeating event, with "Email the guests" when it has guests.
      const answer = await get().ask(deleteQuestion(ev, t));
      if (!answer) return;
      const { scope, notify } = deleteAnswer(answer);
      const sendUpdates = notify ? 'all' : 'none';
      await get().eventWrite(async () => {
        if (scope === 'this') {
          // Already deleted elsewhere (404/410): it only leaves the view.
          await api.google.remove(ev.calId, ev.id, sendUpdates).catch((e) => {
            if (e?.status !== 404 && e?.status !== 410) throw e;
          });
        } else await deleteSeries(api.google, ev, scope, sendUpdates, t('recurring.seriesGone'));
        const links = Object.entries(get().planning.meetings || {}).filter(([, l]) => l.cal === ev.calId && l.ev === ev.id);
        // The occurrence, and the series' other occurrences that went with it.
        const went = (x) => (x.calId === ev.calId && x.id === ev.id) || (scope !== 'this' && x.calId === ev.calId && x.recurringEventId === ev.recurringEventId && (scope === 'all' || (x.originalStart || x.start) >= (ev.originalStart || ev.start)));
        // Another item's panel stays open (a delete from a chip's menu), with its edits.
        set((s) => ({ events: s.events.filter((x) => !went(x)), panel: panelAfterDelete(s.panel, (p) => (p.calId === ev.calId && p.id === ev.id) || s.events.some((x) => x.calId === p.calId && x.id === p.id && went(x))) }));
        if (scope !== 'this') await get().loadEvents({ quiet: true });
        // Undo only puts back a single event without guests (a new copy); otherwise only a toast confirms it.
        if (scope === 'this' && !ev.recurringEventId && !ev.hasGuests) get().pushUndo(t('undo.deleted'), () => get().reviveEvent(ev, links));
        else toast(t('undo.deleted'));
      });
    },

    /**
     * A deleted event comes back as it was, with everything Google knows about it and under its own
     * id, so the task `links` ([task key, link]) to it still fit. Only when Google has really lost it a
     * new copy is made, and the links go to that one. `fields`: changes to write with it. When the
     * change has to wait (offline), the whole event waits under its own id: Google may never have had
     * it (made and deleted offline), and the outbox writes it over the one that is there otherwise.
     */
    async reviveEvent(ev, links = [], fields = {}) {
      return get().eventWrite(async () => {
        let back;
        const whole = { ...followingSeriesBody(ev, { start: ev.start, end: ev.end, allDay: asDates(ev), recurrence: ev.recurrence }), ...fields };
        try {
          back = await api.google.patch(ev.calId, ev.id, { status: 'confirmed', ...fields }, 'none');
          if (outbox.targets('google').has(ev.id)) back = await api.google.insert(ev.calId, { ...whole, id: ev.id, status: 'confirmed' }, 'none');
        } catch (e) {
          if (e?.status !== 404 && e?.status !== 410) throw e;
          back = await api.google.insert(ev.calId, whole, 'none');
        }
        set((s) => ({ events: [...s.events.filter((x) => !(x.calId === back.calId && x.id === back.id)), back] }));
        if (links.length) {
          const planning = { ...get().planning, meetings: { ...get().planning.meetings, ...Object.fromEntries(links.map(([k, l]) => [k, { ...l, cal: back.calId, ev: back.id }])) } };
          savePlanning(planning);
        }
        return back;
      });
    },

    /** Ongedaan maken of a new event: it goes again without asking; guests hear of it only when they were invited. */
    async removeCreated(ev, sendUpdates = 'none') {
      return get().eventWrite(async () => {
        await api.google.remove(ev.calId, ev.id, sendUpdates);
        set((s) => ({ events: withoutCreated(s.events, ev) }));
        return true;
      });
    },

    // Undo.
    undoEntry: null,
    pushUndo(label, revert) {
      const e = undo.push(label, revert);
      set({ undoEntry: { id: e.id, label } });
      setTimeout(() => {
        if (get().undoEntry && get().undoEntry.id === e.id) set({ undoEntry: null });
      }, 6000);
    },
    /**
     * Runs `fn`, a Save that writes in steps (a task's fields, then its planning), with the `tell` its
     * steps give what they can undo to (in place of pushUndo): one "Ongedaan maken" puts all of them
     * back, the last one first. What else is done meanwhile keeps an undo of its own.
     */
    async undoTogether(fn) {
      const steps = [];
      try {
        return await fn((label, revert) => steps.push({ label, revert }));
      } finally {
        if (steps.length) get().pushUndo(steps.at(-1).label, () => revertAll(steps));
      }
    },
    async undo() {
      const e = get().undoEntry;
      set({ undoEntry: null });
      if (!e) return;
      try {
        if (!(await undo.undo(e.id))) return;
      } catch (error) {
        toast(t('toast.saveFailed', { error: errText(error) }), 'error');
        return;
      }
      // Like every finished action, the undo itself is confirmed (AI testers, 2026-12-11; Android too).
      toast(t('undo.done'));
    },

    // Notifications.
    notifySettings: () => normalizeNotify(get().settings.notify),
    scheduleNotifications() {
      const { platform } = get();
      if (!platform) return;
      if (!notifier) {
        notifier = createNotifier({
          show: (item) => {
            writeFired(markFired(readFired(), shownIds(item), Date.now()));
            rememberTarget(notifyTargets, item.id, item.target);
            // "Blijven herinneren": the earlier notification of the same routine moment goes.
            const parts = notificationParts(item);
            const replaces = replacedNotifications(notifyParts, item.id, parts);
            replaces.forEach((id) => notifyParts.delete(id));
            rememberTarget(notifyParts, item.id, parts);
            // Several tasks of a project or routines of a category at the same moment: one notification.
            if (item.parts) {
              const n = item.parts.length;
              const title = item.kind === 'tasks' ? t('notifyMsg.groupTasks', { n, name: item.title }) : item.title ? t('notifyMsg.groupRoutines', { n, name: item.title }) : t('notifyMsg.groupRoutinesPlain', { n });
              platform.notify({ id: item.id, title, body: item.parts.map((p) => p.title || t('event.untitled')).join(', '), replaces });
              return;
            }
            const when = new Date(item.when || item.at);
            const time = formatTime(when, get().settings.timeFormat);
            const date = when.toLocaleDateString(intlLocale(get().settings.lang), { weekday: 'short', day: 'numeric', month: 'short' }).replace(/\./g, '');
            const body = notificationBody(item, { t, time, date, birthday: item.kind === 'birthday' ? birthdayText(when) : '' });
            rememberTarget(notifyTargets, item.id, item.target);
            platform.notify({ id: item.id, title: item.title || t('event.untitled'), body, replaces });
          },
        });
        platform.onNotificationClick((id) => {
          const target = notifyTargets.get(id);
          if (target?.type === 'main') get().setMain(target.main);
          else if (target) get().openPanel(target);
        });
      }
      const s = get();
      const now = Date.now();
      const dn = deviceNotifyOf(s.device.notify, s.settings);
      const notify = effectiveNotify(s.settings, dn);
      // Routine moments remind too (their own "Herinneren"), with the reminders of the calendar and tasks.
      const toItem = (r) => ({ id: r.id, group: r.routine.category || '', at: r.at, kind: r.supply ? 'routineSupply' : r.count ? 'routineCount' : 'routine', left: r.supply ? `${formatStock(r.routine.supply.stock, intlLocale(s.settings.lang))} ${r.routine.supply.unit}`.trim() : r.left, title: r.routine.name, when: new Date(`${r.day}T${r.time}:00`).getTime(), allDay: false, target: { type: 'routine', id: r.routine.id } });
      // The very first time (a new device or version) only what passes from now on can come late.
      const kept = startFired(readFired(), now);
      if (readFired() === null) writeFired(kept);
      const run = markRun(readFired(RUN_KEY), now);
      writeFired(run, RUN_KEY);
      const fired = firedIds(kept);
      const since = firedSince(kept);
      const routinesOn = s.routines.loaded && s.settings.routines;
      const remindersFrom = (from, horizon) => routineReminders(s.routines.list, s.routineLogs(), new Date(from), horizon, s.settings.weekStart).filter((r) => routineNotifyOn(notify, r));
      const coming = routinesOn ? remindersFrom(now, undefined).map(toItem) : [];
      // A routine's reminder missed while the PC slept or Planner was closed comes now, while its moment is still open.
      const stillOpen = (x) => {
        const r = s.routines.list.find((y) => y.id === x.target.id);
        const state = r && reminderState(r, x.day, x.time, s.routineLogs(), new Date(now));
        return state === 'open' || state === 'planned';
      };
      const routineItems = routinesOn
        ? [...coming, ...lateRoutines(remindersFrom(now - LATE_ROUTINE_MS, LATE_ROUTINE_MS).filter((r) => !r.supply && !r.count).map((r) => ({ ...toItem(r), day: r.day, time: r.time })), coming, fired, now, stillOpen, since)]
        : [];
      // A task source switched off on its own card gives no task notifications (Wim, 2026-12-16).
      // What comes on this device is this device's choice (Wim, 2026-12-18; lib/deviceNotify.js).
      const muted = deviceMutedTaskKeys(s.settings.projects, s.tasks, dn);
      const items = buildSchedule({ events: s.events, tasks: muted.size ? allTasks().filter((x) => !muted.has(x.key)) : allTasks(), entries: [...s.entries, ...s.togglEntries], calendars: s.calendars, isVisible: (id, ev) => remindsFromCalendar(s.settings, ev), calNotify: (id) => listOn(dn, 'cal', id), projectNotify: (id) => listOn(dn, 'project', id), notify, now, fired, since, gap: run.to && Math.min(triedAt.tasks, triedAt.events) > run.from ? run : null });
      const projectName = (id) => s.settings.projects.find((p) => p.id === id)?.name || '';
      notifier.update(combineSchedule([...items, ...routineItems].sort((a, b) => a.at - b.at), projectName));
    },

    // Tasks.
    /** ClickUp's user and workspaces of a ClickUp account (kept). */
    async ensureClickUp(acct = '0') {
      const cu = get().cu[acct];
      // Another ClickUp account can have got the same id: `user` must be the one that is connected now.
      const name = accountName(get().accounts, 'clickup', acct);
      const known = cu && cu.user && cu.teams.length && (!name || [cu.user.email, cu.user.name].includes(name));
      // Read again now and then: a workspace joined later, or another time zone.
      if (known && Date.now() - (clickUpRead.get(acct) || 0) < SCHEMA_MS) return cu;
      let answer;
      try {
        answer = await Promise.all([CU(acct).user(), CU(acct).teams()]);
      } catch (e) {
        if (known) return cu;
        throw e;
      }
      const [user, teams] = answer;
      clickUpRead.set(acct, Date.now());
      set((s) => ({ cu: { ...s.cu, [acct]: { user, teams } } }));
      return { user, teams };
    },
    /** A Notion database's schema, read with the Notion account of that database (default: from the settings). */
    async schemaFor(dbId, force = false, acct = dbAcct(dbId)) {
      const cached = get().schemas[dbId];
      // The copy kept on this device is read again now and then, else a column added or renamed in
      // Notion never showed for a time or notes database (audit 2026-12-23, round 4).
      if (cached && !force && Date.now() - (schemasRead.get(dbId) || 0) < SCHEMA_MS) return cached;
      const key = `${acct}|${dbId}`;
      if (!schemasAsked.has(key)) {
        const same = sessionGate.mark();
        const asked = N(acct)
          .schema(dbId)
          .then((schema) => {
            if (same()) {
              schemasRead.set(dbId, Date.now());
              set((s) => ({ schemas: { ...s.schemas, [dbId]: schema } }));
            }
            return schema;
          })
          .finally(() => schemasAsked.delete(key));
        schemasAsked.set(key, asked);
      }
      try {
        return await schemasAsked.get(key);
      } catch (e) {
        // Not answered (offline, Notion busy): the copy still says how the pages are read. Asked
        // again in a minute, not at every load. A refusal (no access any more) is told.
        if (!cached || force === true || (e?.status >= 400 && e.status < 500 && e.status !== 429)) throw e;
        schemasRead.set(dbId, Date.now() - SCHEMA_MS + POLL_MS);
        return cached;
      }
    },
    /** `quiet` (the minute timer): no loading state, and the Notion schemas as they were read. */
    async loadTasks({ quiet = false, fresh = false } = {}) {
      const { settings, accounts } = get();
      const ticket = tasksGuard.begin();
      const startedAt = Date.now();
      const current = () => tasksGuard.verdict(ticket) === 'use';
      const had = get().tasks;
      const jobs = [];
      // Whether every source answered: only then can old plannings of tasks that are gone be cleared.
      let complete = true;
      // Google's real times first (at most every 5 minutes, `fresh` the refresh button: now), so a
      // Google task never shows without its time first.
      const hasGtasks = settings.projects.some((p) => p.sources.some((x) => x.type === 'gtasks'));
      const gttReady = hasGtasks ? get().loadGtaskTimes(fresh).catch(() => null) : null;
      // A task made in Google since then: the times once more, one read for every source together.
      let gttAgain = null;
      const timesFor = async (list) => {
        await gttReady;
        const ids = withoutTimes(list, gttIndex);
        if (!gttAgain && gttAt < startedAt && askAgain(ids, gttAsked)) gttAgain = get().loadGtaskTimes(true).catch(() => null);
        await gttAgain;
      };
      for (const p of settings.projects) {
        p.sources.forEach((src, i) => {
          const sid = sourceId(p, i);
          const acct = src.type === 'gtasks' ? googleAcctOf(src) : acctOf(src);
          if (!sourceConnected(accounts, src)) {
            complete = false;
            // Disconnected, here or on another device: its tasks go. An expired sign-in keeps them (audit 2026-12-23, round 4).
            if (accountGone(accounts, sourceAccount(src), acct)) set((s) => ({ tasks: { ...s.tasks, [sid]: { list: [], error: t('account.gone'), loading: false } } }));
            else if (accountExpired(accounts, sourceAccount(src), acct)) set((s) => ({ tasks: { ...s.tasks, [sid]: { list: ofSource(had, sid, src, acct, p.id), error: t('account.expired'), loading: false } } }));
            return;
          }
          jobs.push(
            (async () => {
              if (!quiet || !get().tasks[sid]) set((s) => ({ tasks: { ...s.tasks, [sid]: { list: s.tasks[sid]?.list || [], error: null, loading: true } } }));
              try {
                let list;
                let note = null;
                const { planning } = get();
                const { plans } = planning;
                if (src.type === 'notion') {
                  const schema = await get().schemaFor(src.db, !quiet, acct);
                  const meId = src.mine ? await notionMe(acct, accountName(accounts, 'notion', acct)) : null;
                  const model = sourceDateModel(src, sourceFields(src, dateProps(schema)));
                  // Renamed or deleted in Notion: said, else the dates are just gone (audit 2026-12-23, round 4).
                  const gone = missingDateProp(src, dateProps(schema));
                  if (gone) note = t('tasks.propMissing', { name: gone, source: src.title || t('service.notion') });
                  list = (await N(acct).tasks(src, schema, p.id, meId)).map((x) => withDateModel(x, model, planning));
                } else if (src.type === 'gtasks') {
                  const raw = await GT(acct).tasks(src.id, src.openOnly !== false);
                  const base = raw
                    .map((x) => taskFromGoogleTasks(x, { projectId: p.id, listId: src.id, listName: src.title, plans }))
                    .filter((x) => !x.done || src.openOnly === false)
                    .map((x) => withDateModel(x, sourceDateModel(src), planning));
                  await timesFor(base);
                  list = base.map((x) => withGoogleTime(x, gttIndex));
                  list = [...list, ...googleOnlyOf(list, src, p, planning)];
                } else {
                  const { user, teams } = await get().ensureClickUp(acct);
                  const raw = await CU(acct).tasks(src, { userId: user.id, teams });
                  list = raw
                    .map((x) => taskFromClickUp(x, { projectId: p.id, plans, tz: user.timezone }))
                    .filter((x) => !x.done || src.openOnly === false)
                    .map((x) => withDateModel(x, sourceDateModel(src), planning));
                }
                // Every write to a task goes with the account it was read with.
                list = taskEdits.apply(list.map((x) => ({ ...x, acct, srcId: src.db || src.id })), startedAt);
                if (!current()) return;
                set((s) => ({ tasks: { ...s.tasks, [sid]: { list: withQueued(src.type, justSent.keep(list, s.tasks[sid]?.list || []), s.tasks[sid]?.list || []), error: null, note, loading: false } } }));
                // The planning document can have changed while the source answered (another device's plan).
                if (get().planning !== planning) get().applyPlans();
              } catch (e) {
                // A Google sign-in from before the Tasks scope: sign in to Google again (spec section 4).
                const reauth = src.type === 'gtasks' && isScopeError(e);
                complete = false;
                if (!current()) return;
                set((s) => ({ tasks: { ...s.tasks, [sid]: { list: s.tasks[sid]?.list || [], error: reauth ? t('gtasks.reauth') : errText(e), reauth, loading: false } } }));
              }
            })(),
          );
        });
      }
      await Promise.all(jobs);
      const verdict = tasksGuard.verdict(ticket);
      // A newer load answers instead; after a change here, these answers may miss it: load once more.
      if (verdict === 'superseded') return;
      if (verdict === 'outdated') return get().loadTasks({ quiet });
      const valid = new Set(settings.projects.flatMap((p) => p.sources.map((_, i) => sourceId(p, i))));
      set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).filter(([k]) => valid.has(k))) }));
      saveCache();
      triedAt.tasks = Date.now();
      // The reminders follow the tasks at once (a task done, moved or new elsewhere), not a poll later.
      get().scheduleNotifications();
      // Plannings and deadlines Planner keeps for tasks that are done or gone and long past (lib/planning.js prunePlans).
      if (complete) {
        const { planning } = get();
        const ids = allTasks().map((x) => x.id);
        const plans = prunePlans(planning.plans, ids, new Date());
        const deadlines = pruneDeadlines(planning.deadlines, ids, new Date());
        if (plans !== planning.plans || deadlines !== planning.deadlines) savePlanning({ ...planning, plans, deadlines });
      }
    },
    allTasks,
    findTask,
    /**
     * The done tasks since [since] (Date) of every source, for Taken's summary strip: Notion by
     * deadline (or last change), ClickUp by last change, Google Tasks by completion. A source that
     * fails keeps what it had; `force` loads again even for the same day.
     */
    async loadDoneTasks(since, { force = false } = {}) {
      const { settings, accounts, planning } = get();
      const key = since.getTime();
      const withDeadline = (x, model) => ({ ...x, deadline: withDateModel(x, model, planning).deadline });
      if (!force && get().doneTasks.key === key && (get().doneTasks.loading || get().doneTasks.list.length)) return;
      set((s) => ({ doneTasks: { key, list: s.doneTasks.key === key ? s.doneTasks.list : [], loading: true } }));
      const lists = await Promise.all(
        settings.projects.flatMap((p) =>
          p.sources.map(async (src) => {
            if (!accounts[sourceAccount(src)]?.connected || !sourceConnected(accounts, src)) return [];
            const acct = src.type === 'gtasks' ? googleAcctOf(src) : acctOf(src);
            try {
              if (src.type === 'notion') {
                const schema = await get().schemaFor(src.db, false, acct);
                const meId = src.mine ? await notionMe(acct, accountName(accounts, 'notion', acct)) : null;
                const model = sourceDateModel(src, sourceFields(src, dateProps(schema)));
                return (await N(acct).doneTasks(src, schema, p.id, meId, since)).map((x) => withDeadline(x, model));
              }
              if (src.type === 'gtasks') {
                const raw = await GT(acct).doneTasks(src.id, since);
                const model = sourceDateModel(src);
                return raw
                  .map((x) => taskFromGoogleTasks(x, { projectId: p.id, listId: src.id, listName: src.title, plans: {} }))
                  .filter((x) => x.done && x.doneAt)
                  // Google's own deadline is not in this list: its date stands in for it.
                  .map((x) => (model.dueField === 'deadline' ? x : withDeadline(x, model)));
              }
              const { user, teams } = await get().ensureClickUp(acct);
              const raw = await CU(acct).doneTasks(src, { userId: user.id, teams }, since);
              return raw.map((x) => taskFromClickUp(x, { projectId: p.id, plans: {}, tz: user.timezone })).filter((x) => x.done).map((x) => withDeadline(x, sourceDateModel(src)));
            } catch {
              return get().doneTasks.list.filter((x) => x.projectId === p.id && x.src === src.type);
            }
          }),
        ),
      );
      if (get().doneTasks.key !== key) return;
      // Ticked off here and not given by the service yet: kept for a while, once.
      const loaded = lists.flat();
      const have = new Set(loaded.map((x) => x.key));
      const recent = (x) => x.justDone && !have.has(x.key) && Date.now() - Date.parse(x.edited) < JUST_DONE_MS;
      set((s) => ({ doneTasks: { key, list: [...loaded, ...s.doneTasks.list.filter(recent)], loading: false } }));
    },
    /** The done tasks again for the period shown (another device may have ticked some off since). */
    async reloadDoneTasks() {
      const { key, loading } = get().doneTasks;
      if (key != null && !loading) await get().loadDoneTasks(new Date(key), { force: true });
    },
    /** The Google Tasks tasks only Google's sync service shows, again after reading Google's times. */
    applyGoogleOnly() {
      const { planning } = get();
      const updates = {};
      for (const p of get().settings.projects) {
        p.sources.forEach((src, i) => {
          if (src.type !== 'gtasks') return;
          const sid = sourceId(p, i);
          const cur = get().tasks[sid];
          if (!cur || cur.error) return;
          const base = cur.list.filter((x) => !x.gOnly);
          const acct = base[0]?.acct || googleAcctOf(src);
          // Google's times can be older than a delete or a tick made here.
          updates[sid] = { ...cur, list: taskEdits.apply([...base, ...googleOnlyOf(base, src, p, planning).map((x) => ({ ...x, acct, srcId: src.id }))], Date.now()) };
        });
      }
      if (Object.keys(updates).length) set((s) => ({ tasks: { ...s.tasks, ...updates } }));
    },
    /** The dates Planner keeps come from the synced document: keep the task list in step with it. */
    applyPlans() {
      const { plans, deadlines } = get().planning;
      set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).map(([k, v]) => [k, { ...v, list: v.list.map((x) => {
        const own = { ...x, ...(x.planWhere === 'planner' && { ps: plans[x.id]?.ps || null, pe: plans[x.id]?.pe || null }), ...(x.dueWhere === 'planner' && { deadline: deadlines[x.id] || null }) };
        return x.src === 'gtasks' ? withGoogleTime(own, gttIndex) : own;
      }) }])) }));
    },

    /** The address Google Tasks times writes the account `acct`'s lists with; null when it can't (lib/gtasktimes.js). */
    timesEmail: (acct) => timesEmailOf(get().gtaskTimes, get().accounts.list?.google, acct, get().calendars.find((c) => c.primary && (c.acct || 'main') === 'main')?.id),
    /** What Planner can change of a task's planning: 'all', 'day' or 'none' (lib/gtasktimes.js). */
    planAccess: (task) => planAccess(task, { timesConnected: !!get().gtaskTimes?.connected, index: gttIndex }),
    /** What Planner can change of a task's deadline: 'all', 'day' or 'none'. */
    deadlineAccess: (task) => deadlineAccess(task, { timesConnected: !!get().gtaskTimes?.connected, index: gttIndex }),
    /** Writes Google's own deadline of a task (`day`, null: none) through Google Tasks times; the Tasks API ignores it. */
    async writeGoogleDeadline(task, day) {
      const entry = gttIndex && gttIndex.byId.get(task.id);
      await api.gtasktimes.setDeadline(task.id, day, Intl.DateTimeFormat().resolvedOptions().timeZone, entry && entry.email);
      // What Google holds now, so the next match doesn't put the old deadline back.
      const now = gttIndex && gttIndex.byId.get(task.id);
      if (now) now.deadline = day;
      gttWrites += 1;
    },
    /** Writes a task's planning where it lives: Notion's planning property or Planner's plan. */
    async setPlanning(task, ps, pe) {
      // What the service can't hold is read-only (Wim, 2026-12-04): a read-only planning stays as
      // it is, and where only a day can be written a time is left off.
      const access = get().planAccess(task);
      if (access === 'none') {
        toast(t('task.readOnlyPlanning'), 'error');
        return false;
      }
      if (access === 'day' && ps && !isDateOnly(ps)) {
        ps = ymd(parseAny(ps));
        pe = null;
      }
      // One turn per task: moved twice quickly, the second day is written after the first, not over it
      // or before it (audit 2026-12-23, round 3). `prev`: as the service has it.
      const turn = `plan:${task.key}`;
      const waiting = planTurns.get(task.key) || { prev: { ps: task.ps, pe: task.pe, ...(task.src === 'gtasks' && { serviceDate: task.serviceDate ?? null, gDeadline: task.gDeadline ?? null, gTime: (findTask(task.key) || task).gTime ?? null }) }, n: 0 };
      planTurns.set(task.key, waiting);
      waiting.n += 1;
      patchTask(task.key, { ps, pe });
      // Refused: back to what the service has, unless it was planned again since.
      const back = () => {
        const shown = findTask(task.key);
        if (shown && shown.ps === ps && (shown.pe || null) === (pe || null)) patchTask(task.key, waiting.prev);
      };
      // Saved: kept over older answers, and shown again when a load brought the old day meanwhile. Planned
      // again since (that write waits its turn), the newer day stays in view.
      const planned = (fields) => {
        taskEdits.record(task.key, fields);
        waiting.prev = { ...waiting.prev, ...fields };
        if (waiting.n === 1) patchTask(task.key, fields);
      };
      try {
        return await inTurn(turn, async () => {
          if (task.planWhere === 'notion' || (!task.planWhere && task.src === 'notion')) {
            if (!task.planningProp) throw new Error(t('task.noPlanningProp'));
            await N(task.acct).update(task.id, { [task.planningProp]: dateValue(ps, pe) });
            planned({ ps, pe });
          } else if (task.planWhere === 'service') {
            // A date field of the service is the planning: a day, or the start moment.
            if (task.src === 'gtasks') {
              // Google's API keeps the day; the time goes to Google through Google Tasks times
              // (planAccess 'all'), or not at all. A plan left from before goes.
              // Google Tasks times writes the day and time together (also a day that drops a time).
              if (task.planField === 'deadline') await get().writeGoogleDeadline(task, ps);
              else if (ps && (!isDateOnly(ps) || waiting.prev.gTime)) {
                if (!(await get().writeGoogleTime(task, ps))) {
                  back();
                  return false;
                }
              } else await GT(task.acct).patch(task.listId, task.id, { due: dueToGoogle(ps || null) });
              if (get().planning.plans[task.id]) {
                const planning = structuredClone(get().planning);
                delete planning.plans[task.id];
                savePlanning(planning);
              }
              if (task.planField === 'deadline') planned({ ps, pe: null, gDeadline: ps });
              else planned(!ps || isDateOnly(ps) ? { ps, serviceDate: ps || null, pe: null, gTime: null } : { ps, serviceDate: ymd(parseAny(ps)), pe: offsetISO(addMinutes(parseAny(ps), 60)), gTime: hm(parseAny(ps)) });
            }
            else {
              await CU(task.acct).update(task.id, dateToClickUp(task.planField || 'due_date', ps || null, get().cu[task.acct || '0']?.user?.timezone));
              planned({ ps, pe });
            }
          } else {
            const planning = structuredClone(get().planning);
            if (ps) planning.plans[task.id] = { ps, pe: pe || null };
            else delete planning.plans[task.id];
            savePlanning(planning);
            waiting.prev = { ...waiting.prev, ps, pe };
          }
          return true;
        });
      } catch (e) {
        back();
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      } finally {
        waiting.n -= 1;
        if (!waiting.n && planTurns.get(task.key) === waiting) planTurns.delete(task.key);
      }
    },
    /**
     * Plans a task at a time or day of its own (a drop on the grid, the task panel): it also
     * leaves the slot and meeting it was in, so it stands on its own (Android: planTask without a host).
     */
    /** `minutes` null: only a start, no end. `days`: how many whole days, with `allDay`. */
    /** `leave`: out of its slot also when the new time still lies inside it ("None" picked as its time slot). */
    async planAt(task, start, minutes, allDay = false, days = 1, tell = get().pushUndo, leave = false) {
      const r = allDay ? planRange(start, addDays(start, days), true) : planRange(start, minutes == null ? null : addMinutes(start, minutes));
      const before = get().captureUndo([task.key]);
      const now = get().hostsOf(task);
      // Planned at another time inside its slot's or event's window it stays in it (Wim, 2026-12-19
      // and 2026-12-20); anywhere else it leaves it.
      const inside = (ev) => !!ev && !allDay && !ev.allDay && inSlotWindow({ ...task, ps: r.ps, pe: r.pe }, ev);
      const linked = now.link && get().events.find((x) => x.calId === now.link.cal && x.id === now.link.ev);
      const hosts = { slots: now.slots.filter(({ ev }) => leave || !inside(ev)), link: inside(linked) ? null : now.link };
      const ok = await get().setPlanning(task, r.ps, r.pe);
      if (ok) {
        await get().leaveHosts(task, hosts);
        // "Mail beantwoorden ingepland op vr 19 dec 10:30", as Android's snackbar: also a changed
        // end time in the task panel says what was saved (AI testers, 2026-12-19).
        const when = plannedWhen(new Date(start), r.pe && !allDay ? new Date(r.pe) : null, allDay, intlLocale(get().settings.lang), get().settings.timeFormat);
        tell(t('undo.plannedAt', { title: task.title || t('event.untitled'), when }), () => get().restoreUndo(before));
      }
      return ok;
    },
    /** Off the calendar: no planning, out of its slot and meeting. */
    async unplan(task, tell = get().pushUndo) {
      const before = get().captureUndo([task.key]);
      const { slots, link } = get().hostsOf(task);
      // Out of its meeting first, so nothing plans it back at the meeting's time; out of its slot only
      // once the service took it: refused, the slot is as it was (audit 2026-12-22, round 15).
      if (link) get().unlinkMeeting(task.key);
      if (await get().setPlanning(findTask(task.key) || task, null, null)) {
        await get().leaveHosts(task, { slots });
        tell(t('undo.unplanned'), () => get().restoreUndo(before));
      } else if (link && !get().planning.meetings[task.key]) {
        savePlanning({ ...get().planning, meetings: { ...get().planning.meetings, [task.key]: link } });
      }
    },
    /** The slots (with the task's place in each) and the meeting link a task is in now. */
    hostsOf(task) {
      const slots = get()
        .events.filter((x) => get().isSlotEvent(x))
        .map((ev) => ({ ev, index: parseSlot(ev.description).keys.indexOf(task.key) }))
        .filter((x) => x.index !== -1);
      return { slots, link: get().planning.meetings[task.key] || null };
    },
    async leaveHosts(task, hosts) {
      for (const { ev } of hosts.slots) await get().leaveSlot(task, ev);
      if (hosts.link) get().unlinkMeeting(task.key);
    },
    async updateTask(task, changes, tell = get().pushUndo) {
      /** The Notion dates written, and what they were: with their end. */
      const dates = {};
      const datesWere = {};
      /** The other properties as written, and as they were. */
      const written = {};
      const were = {};
      /** What the chosen status is: its colour, and whether it is a done one (null: not known). */
      let chosen = { color: null, done: null };
      // A deadline Planner keeps itself goes into the planning document, none of it to the service.
      const own = changes.deadline !== undefined && task.dueWhere === 'planner' ? { deadline: changes.deadline || null } : null;
      if (own || (changes.deadline !== undefined && task.dueWhere === 'none')) {
        changes = { ...changes };
        delete changes.deadline;
      }
      const forService = ['title', 'notes', 'status', 'deadline', 'props'].some((k) => changes[k] !== undefined);
      try {
        if (!forService) {
          // Only the deadline Planner keeps.
        } else if (task.src === 'notion') {
          const props = {};
          if (changes.title !== undefined) {
            const schema = await get().schemaFor(task.db, false, task.acct || dbAcct(task.db));
            props[schema.titleProp] = { title: [{ type: 'text', text: { content: changes.title } }] };
            Object.assign(were, restoredProps([schema.titleProp], (findTask(task.key) || task).properties));
          }
          if (changes.status !== undefined) {
            const schema = await get().schemaFor(task.db, false, task.acct || dbAcct(task.db));
            const st = schema.props.find((p) => p.type === 'status');
            if (st) {
              props[st.name] = { status: { name: changes.status } };
              const opt = (st.options || []).find((o) => o.name === changes.status);
              chosen = { color: opt ? opt.color : null, done: statusInfo(schema).done.includes(changes.status) };
            }
          }
          if (changes.deadline !== undefined && task.deadlineProp) dates[task.deadlineProp] = dateValue(changes.deadline || null, null);
          // The other simple properties edited in the task panel, as Notion values.
          for (const [name, v] of Object.entries(changes.props || {})) (v && 'date' in v ? dates : props)[name] = v;
          // A date that runs over several days keeps its length (audit 2026-12-22, round 12).
          for (const [name, v] of Object.entries(dates)) {
            const was = task.properties?.[name]?.date;
            dates[name] = { date: keepDateEnd(was, v.date) };
            if (was !== undefined) datesWere[name] = { date: was && { ...was, end: was.end || null } };
          }
          // What a field holds beside what the form shows stays (lib/keepRest.js), and an undo puts all of it back.
          const now = (findTask(task.key) || task).properties;
          for (const name of Object.keys(changes.props || {})) if (!(name in dates)) Object.assign(were, restoredProps([name], now));
          Object.assign(written, keepRest(props, now));
          for (const name of changes.exact || []) if (props[name]) written[name] = props[name];
          await N(task.acct).update(task.id, { ...written, ...dates });
          // The status is kept on the task itself, with its colour.
          if (changes.status !== undefined) for (const [name, v] of Object.entries(written)) if (v.status) delete written[name];
        } else if (task.src === 'gtasks') {
          const body = {};
          if (changes.title !== undefined) body.title = changes.title;
          if (changes.notes !== undefined) body.notes = changes.notes;
          // Nothing of a task the Tasks API can't change is written (Wim, 2026-12-04: what can't
          // be written to the service is read-only).
          if (task.gOnly) throw new Error(t('gtasks.repeatingOnly'));
          if (changes.deadline !== undefined) {
            changes = { ...changes };
            const access = get().deadlineAccess(task);
            if (task.dueField === 'date' && access !== 'none') {
              // Google's date is the deadline: the day through the Tasks API, with a time (or taking
              // one off) through Google Tasks times.
              const value = changes.deadline && access === 'day' && !isDateOnly(changes.deadline) ? ymd(parseAny(changes.deadline)) : changes.deadline || null;
              const timed = !!value && !isDateOnly(value);
              if (value && (timed || (findTask(task.key) || task).gTime)) {
                if (!(await inTurn(`plan:${task.key}`, () => get().writeGoogleTime(task, value)))) return false;
              } else body.due = dueToGoogle(value);
              Object.assign(changes, { deadline: value, serviceDate: value && ymd(parseAny(value)), gTime: timed ? hm(parseAny(value)) : null });
            } else if (task.dueField !== 'date' && access === 'day') {
              // Google's deadline is a day, written through Google Tasks times (the Tasks API ignores it).
              const day = changes.deadline ? (isDateOnly(changes.deadline) ? changes.deadline : ymd(parseAny(changes.deadline))) : null;
              await inTurn(`plan:${task.key}`, () => get().writeGoogleDeadline(task, day));
              changes.deadline = day;
              changes.gDeadline = day;
            } else delete changes.deadline;
          }
          if (Object.keys(body).length) await GT(task.acct).patch(task.listId, task.id, body);
        } else {
          const body = {};
          if (changes.title !== undefined) body.name = changes.title;
          if (changes.status !== undefined) body.status = changes.status;
          if (changes.deadline !== undefined) Object.assign(body, dateToClickUp(task.dueField || 'due_date', changes.deadline || null, get().cu[task.acct || '0']?.user?.timezone));
          await CU(task.acct).update(task.id, body);
          if (changes.status !== undefined) {
            const opt = (await CU(task.acct).statuses(task.listId).catch(() => [])).find((x) => x.name === changes.status);
            if (opt) chosen = { color: opt.color || null, done: isDoneStatus(opt.type) };
          }
        }
        if (own) deadlineInPlanner(task.id, own.deadline);
        const patch = { ...changes, ...own };
        delete patch.props;
        delete patch.undo;
        delete patch.exact;
        const hasProps = Object.keys(written).length || Object.keys(dates).length;
        savedTask(task.key, (x) => ({
          ...patch,
          ...(hasProps && { properties: withProperties(x.properties, { ...written, ...dates }) }),
          ...(changes.status !== undefined && { status: { ...(x.status || {}), name: changes.status, ...(chosen.color && { color: chosen.color }) }, ...(chosen.done !== null && { done: chosen.done }) }),
        }));
        if (chosen.done !== null) {
          countDone({ ...task, ...patch, status: { ...(task.status || {}), name: changes.status } }, chosen.done);
          get().scheduleNotifications();
        }
        // "Ongedaan maken": the task panel passes what puts every saved field back (lib/undoEdits.js);
        // a status changed elsewhere (a board's menu) goes back on its own.
        const undo = changes.noUndo ? null : changes.undo !== undefined ? changes.undo : changes.status !== undefined && task.status ? { status: task.status.name } : null;
        const back = undo && Object.keys({ ...datesWere, ...were }).length ? { ...undo, props: { ...undo.props, ...were, ...datesWere }, exact: Object.keys(were) } : undo;
        if (back) tell(t(changes.undo !== undefined ? 'undo.taskSaved' : 'undo.status'), () => get().updateTask(findTask(task.key) || task, { ...back, noUndo: true }));
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /** Whether `task` can be ticked off from Planner (`lib/taskCompletion.js`). */
    canComplete(task) {
      return canComplete(task, task && task.src === 'notion' ? get().schemas[task.db] : null);
    },
    /**
     * Ticking off, from every place (Wim, 2026-12-06): asks "Taak voltooien?" first, then
     * `completeTask`. Resolves true when the task was ticked off.
     */
    /** `first`: what has to be saved before it, once the question was answered; false stops it. */
    async tickOff(task, first = null) {
      if (!get().canComplete(task)) return false;
      const complete = async (more) => (first && !(await first()) ? false : get().completeTask(findTask(task.key) || task, more));
      // A Notion database without "Status bij voltooien" and several Complete statuses: ask which, once (Wim, 2026-12-11).
      const choices = task.src === 'notion' ? askFor(task, get().schemas[task.db], get().notionSourceOf(task)) : [];
      if (choices.length) {
        const status = await get().ask({ title: t('task.completeTitle'), body: task.title || t('task.untitled'), note: t('task.completePick'), pick: { options: choices.map((c) => ({ value: c, label: c })), confirm: t('gtasks.complete') }, cancel: true });
        if (!status) return false;
        return complete({ status });
      }
      const ok = await get().ask({ title: t('task.completeTitle'), body: task.title || t('task.untitled'), options: [{ value: true, label: t('gtasks.complete'), primary: true }], cancel: true });
      if (!ok) return false;
      return complete();
    },
    /** The Notion source of the project that `task` comes from (its database). */
    notionSourceOf(task) {
      const bare = (id) => String(id || '').replace(/-/g, '');
      const project = get().settings.projects.find((p) => p.id === task.projectId);
      return (project?.sources || []).find((s) => s.type === 'notion' && bare(s.db) === bare(task.db)) || null;
    },
    /** Keeps `done` as the "Status bij voltooien" of `task`'s Notion source (synced settings). */
    rememberDoneStatus(task, done) {
      const src = get().notionSourceOf(task);
      if (!src || src.doneStatus === done) return;
      get().updateSettings((s) => ({
        ...s,
        projects: s.projects.map((p) => (p.id !== task.projectId ? p : { ...p, sources: p.sources.map((x) => (x === src || (x.type === 'notion' && x.db === src.db) ? { ...x, doneStatus: done } : x)) })),
      }));
    },
    /**
     * Ticks a task off in its service (after `tickOff`'s confirmation): Google Tasks completed,
     * Notion the status chosen for the database (`status`, asked when none was set, is kept as its
     * "Status bij voltooien"), ClickUp the list's done (else closed) status. It leaves the lists at
     * once; undo sets the old status back.
     */
    async completeTask(task, { noUndo = false, status = null } = {}) {
      if (task.done) return false;
      // Where Ongedaan maken puts it back; a load while it is sent can already leave it out.
      const sid = Object.keys(get().tasks).find((k) => get().tasks[k].list.some((x) => x.key === task.key));
      try {
        if (task.gOnly) {
          // An occurrence the Tasks API leaves out: the Planner server ticks off just this one.
          const entry = gttIndex && gttIndex.byId.get(task.id);
          const email = entry && entry.email;
          let answer;
          // Off the screen at once, as on the phone; Google's answer takes a few seconds.
          dropTask(task);
          try {
            answer = await api.gtasktimes.setDone(task.id, true, email);
          } catch (e) {
            taskEdits.record(task.key, {});
            putBack(task, sid);
            // Google may have taken it all the same: show what it holds.
            if (!isSessionEnded(e)) get().loadGtaskTimes(true);
            throw e.status ? new Error(t(gttErrorKey(e))) : e;
          }
          gttDone(task);
          if (!noUndo)
            get().pushUndo(t('gtasks.completed'), async () => {
              try {
                await api.gtasktimes.setDone(task.id, false, email, answer.version);
              } catch (e) {
                throw e.status ? new Error(t(gttErrorKey(e))) : e;
              }
              taskEdits.record(task.key, {});
              gttDone(task, false);
              putBack(task, sid);
              await get().loadGtaskTimes(true);
            });
        } else if (task.src === 'gtasks') {
          await GT(task.acct).patch(task.listId, task.id, { status: 'completed' });
          dropTask(task);
          const gid = gttDone(task);
          if (!noUndo)
            get().pushUndo(t('gtasks.completed'), async () => {
              await GT(task.acct).patch(task.listId, task.id, { status: 'needsAction', completed: null });
              taskEdits.record(task.key, {});
              gttDone(task, false, gid);
              // In view at once, also when the list can't be read now.
              putBack(task, sid);
              await get().loadTasks({ fresh: true });
            });
        } else {
          let done;
          if (task.src === 'notion') {
            const schema = await get().schemaFor(task.db, false, task.acct || dbAcct(task.db));
            const name = notionDone(schema, status || get().notionSourceOf(task)?.doneStatus);
            if (!name) return false;
            if (status) get().rememberDoneStatus(task, name);
            const st = schema.props.find((p) => p.type === 'status');
            await N(task.acct || dbAcct(task.db)).update(task.id, { [st.name]: { status: { name } } });
            const opt = (st.options || []).find((o) => o.name === name);
            done = { name, color: (opt && opt.color) || (task.status && task.status.color) };
          } else {
            const st = clickUpDone(await lastKnown(`cust:${task.acct || '0'}:${task.listId}`, () => CU(task.acct).statuses(task.listId)));
            if (!st) return false;
            await CU(task.acct).update(task.id, { status: st.name });
            done = { ...(task.status || {}), name: st.name, color: st.color || (task.status && task.status.color) };
          }
          patchTask(task.key, { status: done, done: true });
          taskEdits.record(task.key, { status: done, done: true });
          const before = task.status;
          if (!noUndo && before)
            get().pushUndo(t('gtasks.completed'), async () => {
              const cur = findTask(task.key) || { ...task, status: done, done: true };
              const ok = await get().updateTask(cur, { status: before.name, noUndo: true });
              if (ok) {
                putBack({ ...cur, done: false, status: before }, sid);
                patchTask(task.key, { done: false, status: before });
                taskEdits.record(task.key, { done: false, status: before });
              }
              return ok;
            });
        }
        // Taken's summary strip counts it at once (a Notion task still at its deadline, lib/stats.js).
        countDone(task, true);
        saveCache();
        // A done task's coming reminder goes at once (done tasks never notify).
        get().scheduleNotifications();
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /**
     * Deletes a task (after the panel's confirmation), and its plan, slot place and meeting link:
     * Google Tasks and ClickUp delete it, Notion archives the page (its trash, where it can be restored).
     */
    async deleteTask(task) {
      if (task.gOnly) return false;
      try {
        // The service first: a refused delete leaves the task in its slot (audit 2026-12-22, round 8).
        const hosts = get().hostsOf(task);
        if (task.src === 'notion') await N(task.acct || dbAcct(task.db)).archive(task.id);
        else if (task.src === 'clickup') await CU(task.acct).remove(task.id);
        else {
          await GT(task.acct).remove(task.listId, task.id);
          gttDone(task);
        }
        await get().leaveHosts(task, hosts);
        dropTask(task);
        if (get().planning.plans[task.id] || get().planning.deadlines[task.id]) {
          const planning = structuredClone(get().planning);
          delete planning.plans[task.id];
          delete planning.deadlines[task.id];
          savePlanning(planning);
        }
        saveCache();
        toast(t('gtasks.deleted'));
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /** "+ Taak": a new task in a project's Notion database, ClickUp list or Google Tasks list. */
    async createTask({ projectId, sourceIndex, title, deadline = null, ps = null, pe = null, properties = {}, notes = '' }, tell = get().pushUndo) {
      const project = get().settings.projects.find((p) => p.id === projectId);
      const src = project && project.sources[sourceIndex];
      if (!src || !title.trim()) return null;
      const sid = sourceId(project, sourceIndex);
      // A task made offline has no list to reload yet: it goes into the list as made here.
      let offlineTask = null;
      // And one the service made, as it answered it.
      let madeTask = null;
      // The new task's key, so the form can put it into a time slot.
      let made = null;
      // What Planner keeps itself of a new task's dates (lib/taskDates.js).
      const keepOwn = (model, id) => {
        if (ps && model.planWhere === 'planner') planInPlanner(id, ps, pe);
        if (deadline && model.dueWhere === 'planner') deadlineInPlanner(id, deadline);
      };
      try {
        if (src.type === 'notion') {
          const schema = await get().schemaFor(src.db, false, acctOf(src));
          const fields = sourceFields(src, schema.props.filter((p) => p.type === 'date').map((p) => p.name));
          // The maker is the assignee (Wim, 2026-12-12), as for ClickUp below.
          const props = { ...withMeAssigned(properties, src, schema, await notionMe(acctOf(src), accountName(get().accounts, 'notion', acctOf(src)))), [schema.titleProp]: { title: [{ type: 'text', text: { content: title.trim() } }] } };
          if (deadline && fields.deadline) props[fields.deadline] = dateValue(deadline, null);
          if (ps && fields.planning) props[fields.planning] = dateValue(ps, pe);
          const page = await N(acctOf(src)).create(src.db, props);
          if (page && page.id) made = taskKey('notion', page.id);
          const model = sourceDateModel(src, fields);
          if (page && page.id) keepOwn(model, page.id);
          const task = page && page.id && page.properties && { ...withDateModel(taskFromPage(page, { schema, fields, projectId, status: statusInfo(schema) }), model, get().planning), acct: acctOf(src) };
          if (task && isTempId(page.id)) offlineTask = task;
          else madeTask = task || null;
        } else if (src.type === 'gtasks') {
          // Google's date is the planning or the deadline. A time and Google's own deadline follow
          // through Google Tasks times.
          const model = sourceDateModel(src);
          const date = model.planField === 'date' ? ps : model.dueField === 'date' ? deadline : null;
          const ownDeadline = model.dueField === 'deadline' ? deadline : model.planField === 'deadline' && ps ? (isDateOnly(ps) ? ps : ymd(parseAny(ps))) : null;
          const created = await GT(googleAcctOf(src)).create(src.id, { title: title.trim(), ...(notes.trim() ? { notes } : {}), ...(date ? { due: dueToGoogle(date) } : {}) });
          if (created && created.id) made = taskKey('gtasks', created.id);
          if (created && created.id) keepOwn(model, created.id);
          // What the Tasks API can't hold goes to Google through Google Tasks times, never into Planner's plans.
          const timed = !!date && !isDateOnly(date);
          let savedDeadline = null;
          if ((timed || ownDeadline) && created && created.id) {
            const email = get().timesEmail(googleAcctOf(src));
            // Made offline: the task waits here with its day; its time and deadline can't wait along.
            if (email && !isTempId(created.id)) {
              const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
              // One after the other: each write goes on from the task's last version in Google.
              if (timed) await api.gtasktimes.setTime(created.id, ymd(parseAny(date)), hm(parseAny(date)), tz, email).catch((e) => toast(t('gtt.writeFailed', { error: t(gttErrorKey(e)) }), 'error'));
              if (ownDeadline) await api.gtasktimes.setDeadline(created.id, ownDeadline, tz, email).then(() => { savedDeadline = ownDeadline; }, (e) => toast(t('gtt.deadlineFailed', { error: t(gttErrorKey(e)) }), 'error'));
              await get().loadGtaskTimes(true);
            } else {
              if (timed) toast(t('gtt.timeNotSaved'), 'error');
              if (ownDeadline) toast(t('gtt.deadlineFailed', { error: t('gtt.errOther') }), 'error');
            }
          }
          const read = created && created.id && taskFromGoogleTasks(created, { projectId, listId: src.id, listName: src.title, plans: get().planning.plans });
          const task = read && withDateModel(savedDeadline ? { ...read, gDeadline: savedDeadline } : read, model, get().planning);
          if (task && isTempId(created.id)) offlineTask = task;
          else madeTask = task ? withGoogleTime(task, gttIndex) : null;
        } else {
          if (src.level !== 'list') throw new Error(t('quickAdd.needList'));
          const { user } = await get().ensureClickUp(acctOf(src));
          const model = sourceDateModel(src);
          const dates = { ...(ps && model.planField && dateToClickUp(model.planField, ps, user.timezone)), ...(deadline && model.dueField && dateToClickUp(model.dueField, deadline, user.timezone)) };
          const created = await CU(acctOf(src)).create(src.id, { name: title.trim(), ...dates, ...assignedToMe(user) });
          if (created && created.id) made = taskKey('clickup', created.id);
          if (created && created.id) keepOwn(model, created.id);
          const task = created && created.id && withDateModel(taskFromClickUp({ ...created, list: { id: src.id, name: src.title } }, { projectId, plans: get().planning.plans, tz: user.timezone }), model, get().planning);
          if (task && isTempId(created.id)) offlineTask = task;
          else madeTask = task || null;
        }
        // The service's list can lag behind a task it just made: shown as it was answered, and kept
        // until a load knows it (lib/justSent.js), else there was no undo and no place in a slot
        // (audit 2026-12-23, round 4).
        const here = madeTask && { ...madeTask, acct: src.type === 'gtasks' ? googleAcctOf(src) : acctOf(src) };
        if (here) justSent.note(here.id);
        if (offlineTask || here) set((s) => ({ tasks: { ...s.tasks, [sid]: { ...(s.tasks[sid] || { error: null, loading: false }), list: [...(s.tasks[sid]?.list || []).filter((x) => x.key !== (offlineTask || here).key), offlineTask || here] } } }));
        if (!offlineTask) await get().loadTasks();
        // Ongedaan maken takes the new task away again (spec 4.4; Android: TaskCreated). A task still
        // waiting to be sent (offline) has nothing to take away yet: only the toast.
        const fresh = made && findTask(made);
        if (fresh && !isTempId(fresh.id)) tell(t('quickAdd.done'), () => { const now = findTask(made); return now ? get().deleteTask(now) : undefined; });
        else toast(t('quickAdd.done'));
        return made || true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return null;
      }
    },
    // For the pickers and panels: each takes the account (missing: account "0", Google Tasks the main account).
    clickupStatuses: (listId, acct) => CU(acct).statuses(listId),
    notionSearch: (q, acct) => N(acct).searchDatabases(q),
    /** A task database from Planner's template (lib/taskTemplate.js) under page [parentId]: {id, title}; throws on failure. */
    createTaskDb: (acct, parentId, title, props) => N(acct).createStatusDatabase(parentId, title, props),
    notionSchema: (db, acct) => get().schemaFor(db, true, acct || dbAcct(db)),
    notionOptions: (db, acct) => lastKnown(`active:${acct || dbAcct(db)}:${db}`, () => N(acct).activeOptions(db)),
    clickupApi: (acct) => CU(acct),
    gtasksLists: (acct) => GT(acct).lists(),
    /**
     * The main Google account's name and photo for the account button (lib/profile.js). Offline or
     * refused, the copy on this device stays.
     */
    async loadMe() {
      if (!api || !get().accounts.google.connected) return;
      try {
        const me = await loadMeFrom(api.request);
        if (!get().accounts.google.connected) return;
        const kept = me.name || me.photo ? me : null;
        set({ me: kept });
        get().platform.storage.set(ME_KEY, kept);
      } catch {
        // Keep what this device has.
      }
    },
    /**
     * Loads the Google Contacts of every Google account for the guest field, at most every half
     * hour, sooner after the Google accounts changed or while the main sign-in lacks the scopes.
     */
    async loadContacts() {
      const accts = ((get().accounts.list || {}).google || []).filter((a) => !a.expired).map((a) => a.acct);
      if (!api || !accts.length) return;
      const key = accts.join(',');
      const now = Date.now();
      if (contactsLoad && contactsLoad.key === key && (contactsLoad.busy || (!get().contacts.reauth && now - contactsLoad.at < CONTACTS_TTL_MS))) return;
      const load = { key, at: now, busy: true };
      contactsLoad = load;
      const results = await Promise.all(accts.map((acct) => createContacts(withAccount(api.request, acct)).load().catch(() => ({ list: [], reauth: false }))));
      load.busy = false;
      if (contactsLoad !== load) return;
      set({ contacts: { list: mergeGuestLists(...results.map((r) => r.list)), reauth: results.some((r, i) => r.reauth && accts[i] === 'main') } });
    },
    googleSearch: (calId, q) => api.google.search(calId, q),

    // Slots.
    /**
     * A slot's tasks as {key, title, url, minutes, task?, done}: the open ones first, then the
     * completed ones (`done`: done, or no longer among the open tasks), which stay in the slot's
     * panel but not in the calendar (Wim, 2026-12-11).
     */
    slotItems(ev) {
      const parsed = parseSlot(ev.description, ev.title);
      const items = parsed.items.map((it) => {
        const task = findTask(it.key);
        const done = !slotTaskOpen(task);
        return task ? { key: it.key, title: task.title, url: task.url, minutes: it.minutes, task, done } : { ...it, done };
      });
      return openFirst(items, (x) => !x.done);
    },
    /** `items` were made from `ev`; what another device changed in the slot meanwhile stays (rebaseSlotItems). */
    async writeSlot(ev, items, projectName, times) {
      return inTurn(ev.id, async () => {
        const now = await freshSlot(ev);
        return get().putSlot(now, now === ev ? items : rebaseSlotItems(parseSlot(ev.description).keys, items, get().slotItems(now)), projectName, times);
      });
    },
    /** Writes `items` on the slot `ev`, read just now (freshSlot). */
    async putSlot(ev, items, projectName, times) {
      // The slot's project: the one chosen now, else the one it has (by id first, lib/planning.js slotProject).
      const project = projectName !== undefined ? get().projectByName(projectName) : slotProject(ev, get().settings.projects);
      const name = project ? project.name : projectName ?? parseSlot(ev.description, ev.title).project;
      // The completed tasks stay in the description, after the open ones.
      const description = withSlotNotes(ev.description, slotDescription(name, openFirst(items, (x) => slotTaskOpen(findTask(x.key)))));
      const colorId = project ? nearestEventColor(project.color) : null;
      // The project's id on the event itself, so a renamed project keeps its slots (spec section 4).
      const prop = project && project.id !== ev.projectId ? slotProjectProp(project) : {};
      return get().eventWrite(async () => {
        const body = { description, ...prop, ...(projectName !== undefined ? { summary: projectName } : {}), ...(colorId && colorId !== ev.colorId ? { colorId } : {}), ...(times ? toGoogleTimes(times.start, times.end, false) : {}) };
        const saved = await api.google.patch(ev.calId, ev.id, body, 'none');
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        if (times) await get().planSlotTasks(ev, saved);
        return saved;
      });
    },
    /** Whether an event is a time slot (lib/planning.js isSlot, with this device's projects). */
    isSlotEvent(ev) {
      return isSlot(ev, get().settings.projects);
    },
    /** The project named `name` (any case), or null. */
    projectByName(name) {
      const want = String(name || '').trim().toLowerCase();
      return (want && get().settings.projects.find((p) => String(p.name || '').trim().toLowerCase() === want)) || null;
    },
    /** The event `ev` as it is shown now (after earlier writes), or null when it is gone. */
    currentEvent(ev) {
      return get().events.find((x) => x.calId === ev.calId && x.id === ev.id) || null;
    },
    /** The length a task brings into a slot: its own length in the slot it is in now, else its planned length. */
    ownMinutes(task) {
      for (const ev of get().events.filter((x) => get().isSlotEvent(x))) {
        const it = parseSlot(ev.description).items.find((x) => x.key === task.key);
        if (it) return it.minutes || taskMinutes(task);
      }
      return taskMinutes(task);
    },
    /**
     * Puts a task into a slot at insertion index `index` (rows as drawn; null = at the end). Already
     * in this slot: it moves there (reorder). Otherwise it leaves any other slot and its meeting
     * link. The slot keeps its length (Wim, 2026-12-08); the task's own length stays on its line in
     * the description.
     */
    async addToSlot(task, ev, index) {
      const already = parseSlot(ev.description).keys.includes(task.key);
      const minutes = get().ownMinutes(task);
      const saved = await inTurn(ev.id, async () => {
        const cur = await freshSlot(get().currentEvent(ev) || ev);
        const now = get().slotItems(cur);
        // `index` counts the rows drawn: the open tasks, which come first; never among the completed ones.
        const open = now.filter((x) => !x.done || x.key === task.key).length;
        const at = index == null ? open : Math.min(index, open);
        const items = dropIntoList(now, { key: task.key, title: task.title, url: task.url, minutes, done: false }, at);
        return get().putSlot(cur, items);
      });
      // The slot gives the task its time, new or moved (Wim, 2026-12-11: a task added from the slot's
      // + row or the new-slot form kept no planning and stayed under Niet ingepland), unless the task's
      // own time already lies inside the slot: then it keeps it (Wim, 2026-12-19). Android: planTask.
      if (saved) {
        const mine = findTask(task.key) || task;
        const plan = get().slotJoinPlan(mine, saved);
        if ((plan.ps !== mine.ps || plan.pe !== (mine.pe || null)) && !(await get().setPlanning(mine, plan.ps, plan.pe)) && !already) {
          await get().takeFromSlot(task, saved);
          return false;
        }
      }
      // Out of its other slot and its meeting only once this slot has it and the service took its time:
      // refused, or deleted on another device, nothing changed (audits 2026-12-22, round 15, and
      // 2026-12-23, round 3).
      if (saved && !already) {
        for (const other of get().events.filter((x) => get().isSlotEvent(x) && x.id !== ev.id)) {
          if (parseSlot(other.description).keys.includes(task.key)) await get().leaveSlot(task, other);
        }
        if (get().planning.meetings[task.key]) get().unlinkMeeting(task.key);
      }
      return !!saved;
    },
    /** Takes a task out of a slot it could not be planned in; the slot stays, also with one task or none. */
    async takeFromSlot(task, ev) {
      await inTurn(ev.id, async () => {
        const cur = await freshSlot(get().currentEvent(ev) || ev);
        await get().putSlot(cur, get().slotItems(cur).filter((x) => x.key !== task.key));
      });
    },
    /** A task added to a slot from the slot's own panel, with Ongedaan maken (spec 4.4). */
    async addToSlotUndoable(task, ev, index) {
      const before = get().captureUndo([task.key]);
      if (!before.slots.some((x) => x.id === ev.id)) before.slots.push(ev);
      if (await get().addToSlot(task, ev, index)) get().pushUndo(t('undo.planned'), () => get().restoreUndo(before));
    },
    async reorderSlot(ev, items) {
      await get().writeSlot(ev, items);
    },
    /**
     * A task leaves a slot (dragged out, planned elsewhere, removed in the panel): the slot keeps its
     * length. With one task left the slot turns back into that planned task: the event
     * is deleted and the task planned at its start for its own length, unless the event holds text
     * somebody wrote in it: that would go with it, so then the slot stays with its one task.
     */
    async leaveSlot(task, ev) {
      const last = await inTurn(ev.id, async () => {
        const known = get().currentEvent(ev);
        if (!known) return null;
        // As it is now: with a task added on another device it isn't down to one.
        const cur = await freshSlot(known);
        const r = slotAfterLeave(cur, get().slotItems(cur), task.key);
        if (r.dissolve && !withSlotNotes(cur.description, '')) {
          await get().removeEventQuietly(cur);
          return { known, cur, dissolve: r.dissolve };
        }
        await get().putSlot(cur, r.items, undefined, r.end.getTime() !== cur.end.getTime() ? { start: cur.start, end: r.end } : null);
        return null;
      });
      if (last) {
        const { known, cur, dissolve } = last;
        const rest = findTask(dissolve.key);
        // A task with a time of its own keeps it, in the slot or planned elsewhere since (audit 2026-12-23, round 9); else it starts at the slot's start for its own length.
        if (slotTaskOpen(rest) && followsSlot(rest, known, cur)) await get().setPlanning(rest, offsetISO(cur.start), offsetISO(addMinutes(cur.start, dissolve.minutes)));
      }
    },
    async removeFromSlot(task, ev) {
      const before = get().captureUndo([task.key]);
      await get().leaveSlot(task, ev);
      get().pushUndo(t('undo.unplanned'), () => get().restoreUndo(before));
    },
    async removeFromAllSlots(task) {
      for (const ev of get().events.filter((x) => get().isSlotEvent(x))) {
        if (parseSlot(ev.description).keys.includes(task.key)) await get().leaveSlot(task, ev);
      }
    },
    /**
     * A slot moved or changed length from `from` to `ev`: the tasks it held move along and stay
     * inside it, each keeping its own time where it can (lib/planning.js followSlot; Android: Slots.follow).
     * A task listed but planned outside the old slot (on another day, say) is left alone. Answers
     * {key: {was, now}} of the tasks in it, also of those that stay as they are; an undo gives that back as `went` (followBack).
     */
    async planSlotTasks(from, ev, went = null) {
      const moved = {};
      for (const key of parseSlot(ev.description).keys) {
        const task = findTask(key);
        if (!slotTaskOpen(task) || !inSlotWindow(task, from)) continue;
        const to = followBack(task, from, ev, went);
        if (!to) continue;
        moved[key] = { was: { ps: task.ps, pe: task.pe || null }, now: to };
        if (to.ps !== task.ps || to.pe !== (task.pe || null)) await get().setPlanning(task, to.ps, to.pe);
      }
      return moved;
    },
    /**
     * An event with tasks moved or changed length from `from` to `ev` in Planner: its tasks move along
     * and stay inside it, each keeping its own time where it can, as in a time slot (Wim, 2026-12-20;
     * Android: moveEvent). A task linked but planned outside the old event is left to reconcileMeetings.
     */
    async planEventTasks(from, ev, went = null) {
      const moved = {};
      for (const [key, link] of Object.entries(get().planning.meetings || {})) {
        if (!link || link.cal !== from.calId || link.ev !== from.id) continue;
        const task = findTask(key);
        if (!task || task.done || from.allDay || !inSlotWindow(task, from)) continue;
        const to = followBack(task, from, ev, went);
        if (!to) continue;
        moved[key] = { was: { ps: task.ps, pe: task.pe || null }, now: to };
        if (to.ps !== task.ps || to.pe !== (task.pe || null)) await get().setPlanning(task, to.ps, to.pe);
      }
      return moved;
    },
    /**
     * The planning a task gets as it joins slot `ev` (Wim, 2026-12-19): its own when that lies inside
     * the slot's window (a task at 15:00 dropped on a slot of 10:00-17:00 stays at 15:00), else the
     * slot's times. Android: Slots.joinPlan.
     */
    slotJoinPlan(task, ev) {
      if (inSlotWindow(task, ev)) return { ps: task.ps, pe: task.pe || null };
      return { ps: offsetISO(ev.start), pe: offsetISO(ev.end) };
    },
    /**
     * The calendar `project` keeps its time slots in (lib/slotCal.js). A project that never chose one
     * gets `first` (the calendar picked for its first slot) or the main account's own calendar, saved
     * on the project now that a slot is made there.
     */
    slotCalFor(project, first = null) {
      const id = (project && project.slotCal) || first || slotCalOf(project, get().calendars);
      // Its routines' series move along with their past, which can't be read offline: then at the next slot.
      if (project && id && !project.slotCal && get().online) get().setProjectSlot(project.id, { slotCal: id }).catch(() => {});
      return id;
    },
    /**
     * A time slot of `projectName` in `calId` or that project's time slot calendar, busy or free as the
     * project says unless `transparency` is given.
     */
    async createSlot({ start, end, projectName, tasks = [], transparency, calId: picked = null }) {
      const project = get().projectByName(projectName);
      // The calendar picked in the new slot's form (Wim, 2026-12-17), else the project's.
      const own = get().slotCalFor(project, picked);
      const calId = picked || own;
      if (!calId) {
        toast(t('slot.noCalendar'), 'error');
        return null;
      }
      const ev = await get().createEvent({ calId, title: projectName || t('slot.title'), start, end, transparency: transparency || slotTransparency(project), description: slotDescription(projectName || '', tasks), colorId: nearestEventColor(project?.color), ...slotProjectProp(project) });
      for (const it of ev ? tasks : []) {
        const task = findTask(it.key);
        if (!task) continue;
        const plan = get().slotJoinPlan(task, ev);
        if ((plan.ps !== task.ps || plan.pe !== (task.pe || null)) && !(await get().setPlanning(task, plan.ps, plan.pe))) await get().takeFromSlot(task, ev);
      }
      return ev;
    },

    /**
     * A project's card (Tijd, beside the calendar) dropped on the calendar: a new time slot of that
     * project at `start` for `minutes`. On a whole day "Nieuw" opens on Tijdslot with the project
     * chosen instead.
     */
    async dropProject({ projectId, minutes = 120 }, start, { allDay = false } = {}) {
      const project = get().settings.projects.find((x) => x.id === projectId);
      if (!project) return null;
      if (allDay) return get().openPanel({ type: 'new', kind: 'slot', day: ymd(start), project: project.name });
      const end = new Date(start.getTime() + minutes * 60000);
      const ev = await get().createSlot({ start, end, projectName: project.name });
      if (ev) get().pushUndo(t('new.createdSlot'), () => get().removeEventQuietly(ev));
      return ev;
    },

    // Undo of slot changes.
    /**
     * What an undo needs to put tasks and their slots back: the slots holding any of `keys` (as they
     * are now), every task in them and those tasks' plannings and meeting links.
     */
    captureUndo(keys) {
      const slots = get().events.filter((x) => get().isSlotEvent(x) && parseSlot(x.description).keys.some((k) => keys.includes(k)));
      const all = new Set(keys);
      for (const ev of slots) parseSlot(ev.description).keys.forEach((k) => all.add(k));
      const tasks = [...all].map((k) => findTask(k)).filter(Boolean).map((x) => ({ key: x.key, ps: x.ps, pe: x.pe }));
      const meetings = Object.fromEntries([...all].map((k) => [k, get().planning.meetings[k] || null]));
      return { keys, slots, tasks, meetings };
    },
    /** Puts back what captureUndo saw; `made`: slots made since, which are deleted. False when a part of it failed (and said so). */
    async restoreUndo(snap, made = []) {
      let ok = true;
      for (const ev of made) if (get().currentEvent(ev) && !(await get().removeEventQuietly(ev))) ok = false;
      for (const ev of snap.slots) {
        const cur = get().currentEvent(ev);
        if (cur) {
          const back = await inTurn(ev.id, () => get().eventWrite(async () => {
            // A task another device added since stays.
            const now = await freshSlot(cur);
            const mine = new Set([...parseSlot(ev.description).keys, ...(snap.keys || [])]);
            const added = now === cur ? [] : get().slotItems(now).filter((x) => !mine.has(x.key));
            const name = (slotProject(ev, get().settings.projects) || {}).name ?? parseSlot(ev.description, ev.title).project;
            const description = added.length ? withSlotNotes(ev.description, slotDescription(name, [...get().slotItems(ev), ...added])) : ev.description;
            const saved = await api.google.patch(ev.calId, ev.id, { description, ...toGoogleTimes(ev.start, ev.end, false) }, 'none');
            set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
            return saved;
          }));
          if (!back) ok = false;
        } else if (!(await get().reviveEvent(ev, [], { description: ev.description, ...toGoogleTimes(ev.start, ev.end, false) }))) ok = false;
      }
      for (const x of snap.tasks) {
        const task = findTask(x.key);
        if (task && (task.ps !== x.ps || task.pe !== x.pe) && !(await get().setPlanning(task, x.ps, x.pe))) ok = false;
      }
      const meetings = { ...get().planning.meetings };
      let changed = false;
      for (const [k, link] of Object.entries(snap.meetings)) {
        if (JSON.stringify(meetings[k] || null) === JSON.stringify(link)) continue;
        changed = true;
        if (link) meetings[k] = link;
        else delete meetings[k];
      }
      if (changed) {
        const planning = { ...get().planning, meetings };
        savePlanning(planning);
      }
      return ok;
    },

    /**
     * A task dropped onto, or right against, a planned task of the same project: the two become one
     * time slot of that project in the slot calendar. It starts at the earlier of the two and lasts
     * as long as both together; both tasks are planned on it, each with its own length on its line.
     * `start`/`minutes`: where the dragged task was dropped and how long it takes.
     */
    async mergeIntoSlot(task, other, start, minutes) {
      if (!get().slotCalFor(get().settings.projects.find((p) => p.id === task.projectId))) {
        toast(t('slot.noCalendar'), 'error');
        return null;
      }
      const otherTimes = taskTimes(other);
      if (!otherTimes) return null;
      const before = get().captureUndo([task.key, other.key]);
      const project = get().settings.projects.find((p) => p.id === task.projectId);
      const name = project ? project.name : '';
      const parts = [
        { task, start, minutes },
        { task: other, start: otherTimes.start, minutes: taskMinutes(other) },
      ].sort((a, b) => a.start - b.start);
      const slotStart = parts[0].start;
      const slotEnd = addMinutes(slotStart, parts[0].minutes + parts[1].minutes);
      // Out of its meeting first, so nothing plans it back at the meeting's time; out of its slot only
      // once the new one is there: refused, all is as it was (audit 2026-12-22, round 16).
      const { slots, link } = get().hostsOf(task);
      if (link) get().unlinkMeeting(task.key);
      const ev = await get().createSlot({ start: slotStart, end: slotEnd, projectName: name, tasks: parts.map((x) => ({ key: x.task.key, title: x.task.title, url: x.task.url, minutes: x.minutes })) });
      if (!ev) {
        if (link && !get().planning.meetings[task.key]) savePlanning({ ...get().planning, meetings: { ...get().planning.meetings, [task.key]: link } });
        return null;
      }
      await get().leaveHosts(task, { slots });
      get().pushUndo(t('undo.merged'), () => get().restoreUndo(before, [ev]));
      return ev;
    },
    /**
     * A task dropped onto or right against a slot of its project: it joins it at `index` (null: at
     * the end) and the slot keeps its length; a task already in it moves there. Undo puts it all back.
     */
    async snapIntoSlot(task, ev, index = null, tell = get().pushUndo) {
      const before = get().captureUndo([task.key]);
      const reorder = parseSlot(ev.description).keys.includes(task.key);
      before.slots.push(...[ev].filter((x) => !before.slots.some((y) => y.id === x.id)));
      if ((await get().addToSlot(task, ev, index)) && !reorder) tell(t('undo.merged'), () => get().restoreUndo(before));
    },
    /** Deletes an event Planner made itself (undo of a merge, a slot turned back into a task), without asking. */
    /** Brings back an occurrence of a series that removeEventQuietly cancelled (its undo). */
    async restoreOccurrence(ev) {
      return get().eventWrite(async () => {
        const saved = await api.google.patch(ev.calId, ev.id, { status: 'confirmed' }, 'none');
        set((s) => ({ events: [...s.events.filter((x) => !(x.calId === ev.calId && x.id === ev.id)), saved] }));
        return true;
      });
    },
    async removeEventQuietly(ev) {
      return get().eventWrite(async () => {
        await api.google.remove(ev.calId, ev.id, 'none');
        set((s) => ({ events: s.events.filter((x) => !(x.calId === ev.calId && x.id === ev.id)) }));
        return true;
      });
    },

    // The block menu (right-click on the PC, long-press on the phone): a slot split or fitted.
    /** A slot goes away; its tasks are planned one after another from its start, each for its own length. */
    async splitSlot(ev) {
      const parts = await inTurn(ev.id, async () => {
        // As it is now: a task or note another device added since would go with it (audit 2026-12-22, round 13).
        const known = get().currentEvent(ev) || ev;
        const cur = await freshSlot(known);
        const items = get().slotItems(cur);
        const before = get().captureUndo(items.map((x) => x.key));
        before.slots = [...before.slots.filter((x) => x.id !== cur.id), cur];
        // Only the open tasks are planned; the completed ones go with the slot. A task with a time of its
        // own keeps it, in the slot or planned elsewhere since; the others follow one another from its start.
        const plan = slotSequence(cur.start, items.filter((x) => !x.done && followsSlot(findTask(x.key), known, cur)), Math.round((cur.end - cur.start) / 60000));
        // Text somebody wrote in it stays, in a slot without tasks.
        const ok = withSlotNotes(cur.description, '') ? await get().putSlot(cur, []) : await get().removeEventQuietly(cur);
        return ok ? { before, plan } : null;
      });
      if (!parts) return;
      const { before, plan } = parts;
      for (const p of plan) {
        const task = findTask(p.key);
        if (task) await get().setPlanning(task, offsetISO(p.start), offsetISO(p.end));
      }
      get().pushUndo(t('undo.split'), () => get().restoreUndo(before));
    },
    /** A slot's length becomes the total of its tasks' own lengths (a task without one keeps its equal share). */
    async fitSlot(ev) {
      const items = get().slotItems(ev);
      // The open tasks' lengths count; one that is completed or planned elsewhere since takes no time any more.
      const plan = slotSequence(ev.start, items.filter((x) => !x.done && inSlotWindow(findTask(x.key), ev)), Math.round((ev.end - ev.start) / 60000));
      const end = plan.length ? plan[plan.length - 1].end : ev.end;
      if (end.getTime() === ev.end.getTime()) return;
      const before = get().captureUndo(items.map((x) => x.key));
      if (await get().writeSlot(ev, items, undefined, { start: ev.start, end })) get().pushUndo(t('undo.fitted'), () => get().restoreUndo(before));
    },

    // Meetings (explicit links in the planning document).
    /**
     * Links a task to a meeting. With `index` (a drop at the insertion line, rows as drawn) every
     * task of the meeting gets its order number; without it the link has none (old order).
     */
    async linkMeeting(task, ev, index) {
      const before = get().captureUndo([task.key]);
      const place = () => {
        const cur = get().planning.meetings;
        return index == null ? linkToMeeting(cur, task, ev) : placeInMeeting(cur, task, ev, index, Object.fromEntries(allTasks().map((x) => [x.key, x])));
      };
      const theirs = place().plan;
      // A task whose own time lies inside the event keeps it (Wim, 2026-12-20, as in a time slot).
      const mine = findTask(task.key) || task;
      const plan = !ev.allDay && inSlotWindow(mine, ev) ? { ps: mine.ps, pe: mine.pe || null } : theirs;
      // The service first: refused, the task stays in its slot or meeting (audit 2026-12-22, round 16).
      if ((plan.ps !== mine.ps || plan.pe !== (mine.pe || null)) && !(await get().setPlanning(mine, plan.ps, plan.pe))) return;
      const { meetings } = place();
      savePlanning({ ...get().planning, meetings });
      await get().removeFromAllSlots(task);
      get().pushUndo(t('undo.planned'), () => get().restoreUndo(before));
    },
    /** A task taken out of a meeting in its panel (✕ on its row), with Ongedaan maken (spec 4.4). */
    leaveMeeting(task) {
      const before = get().captureUndo([task.key]);
      get().unlinkMeeting(task.key);
      get().pushUndo(t('undo.unplanned'), () => get().restoreUndo(before));
    },
    /** Reorders the tasks inside a meeting (keys in their new order): order numbers in the links. */
    reorderMeeting(ev, keys) {
      const planning = { ...get().planning, meetings: orderMeeting(get().planning.meetings, ev, keys) };
      savePlanning(planning);
    },
    unlinkMeeting(key) {
      const planning = { ...get().planning, meetings: unlinkFromMeeting(get().planning.meetings, key) };
      savePlanning(planning);
    },
    /** The links that `match` now go to the calendar and event `to` answers: that event went to another calendar. */
    moveMeetings(match, to) {
      const planning = { ...get().planning, meetings: moveMeetingLinks(get().planning.meetings, match, to) };
      savePlanning(planning);
    },
    /**
     * After loading: planning follows moved meetings; links to gone meetings are dropped. A link
     * whose calendar is not loaded is left alone (planning.js meetingLinkStep).
     */
    async reconcileMeetings() {
      const links = Object.entries(get().planning.meetings || {});
      if (!links.length) return;
      const { eventErrors } = get();
      let sure;
      for (const [key, link] of links) {
        const task = findTask(key);
        const step = meetingLinkStep(link, { events: get().events, calendars: get().calendars, eventErrors });
        if (step.action === 'skip') continue;
        let ev = step.event;
        if (step.action === 'fetch') {
          // Nothing can follow the meeting (done, or gone): not asked, else every old link is, each time.
          if (!task) continue;
          try {
            ev = await api.google.event(link.cal, link.ev);
          } catch {
            continue;
          }
        }
        const check = checkMeetingLink(ev, task);
        if (check.action !== 'drop' && !(check.action === 'move' && task)) continue;
        // Taken out of the meeting, or put in another one, on another device? Without an answer nothing
        // is done: its new time or link would be lost (audit 2026-12-22, round 12).
        if (!(sure ??= await docs.planning.pull())) continue;
        const at = get().planning.meetings[key];
        if (!at || at.cal !== link.cal || at.ev !== link.ev) continue;
        if (check.action === 'drop') get().unlinkMeeting(key);
        else await get().setPlanning(task, check.ps, check.pe);
      }
    },

    // Time tracking.
    timeProjects: () => get().settings.projects.filter((p) => p.time && accountConnected(get().accounts, 'notion', acctOf(p.time))),
    /** The projects whose time account must sign in again: what they showed stays, with the reason. */
    expiredTime: (service) => get().settings.projects.filter((p) => { const x = service === 'toggl' ? p.toggl : p.time; return x && !accountConnected(get().accounts, service, acctOf(x)) && accountExpired(get().accounts, service, acctOf(x)); }),
    async loadTime({ ahead = false, fresh = false } = {}) {
      const r = range(ahead);
      const same = sessionGate.mark();
      const toggl = get().loadToggl({ ahead, fresh });
      await get().loadNotionTime({ ahead, fresh });
      await toggl;
      // A project that failed is asked again when these weeks are shown again.
      if (same() && !Object.keys(get().timeErrors).length) set({ timeRange: timeSpanAfter(dayStart(addDays(r.start, -1)), dayStart(addDays(r.end, 1)), fresh) });
    },
    async loadNotionTime({ ahead = false, fresh = false } = {}) {
      const projects = get().timeProjects();
      const expired = get().expiredTime('notion');
      if (!projects.length && !expired.length) {
        set({ entries: [], timeErrors: {} });
        return;
      }
      const r = range(ahead);
      const perProject = new Map();
      const timeErrors = Object.fromEntries(expired.map((p) => [p.id, t('account.expired')]));
      const same = sessionGate.mark();
      const startedAt = Date.now();
      const asked = ++entriesAsked;
      await Promise.all(
        projects.map(async (p) => {
          const cfg = p.time;
          try {
            const schema = await get().schemaFor(cfg.db, fresh && 'again');
            const statusProp = schema.props.find((x) => x.name === cfg.status);
            const statusType = statusProp ? statusProp.type : 'status';
            set((s) => ({ timeStatusType: { ...s.timeStatusType, [p.id]: statusType } }));
            const filter = {
              or: [
                { and: [{ property: cfg.date, date: { on_or_after: ymd(addDays(r.start, -1)) } }, { property: cfg.date, date: { before: ymd(addDays(r.end, 1)) } }] },
                { property: cfg.status, [statusType]: { equals: cfg.running } },
              ],
            };
            const pages = await timeN(p).queryAll(cfg.db, { filter, sorts: [{ property: cfg.date, direction: 'descending' }] }, PERIOD_PAGES);
            perProject.set(p.id, pages.filter((pg) => !pg.archived && ownTimer(pg, cfg, get().activeTimerId)).map((pg) => entryFromPage(pg, cfg, p.id)).filter((e) => e.start));
          } catch (e) {
            timeErrors[p.id] = errText(e);
          }
        }),
      );
      if (!same()) return;
      const from = dayStart(addDays(r.start, -1));
      const to = dayStart(addDays(r.end, 1));
      // A load asked later that answered first knows more: this one would put back what changed since.
      if (entriesAnswer && entriesAnswer.asked > asked && entriesAnswer.from <= from && entriesAnswer.to >= to) return;
      // Only a complete one: after a failed project the older load can still bring that project's times.
      if (!Object.keys(timeErrors).length) entriesAnswer = { asked, from, to };
      const loaded = onePerPage(projects.map((p) => perProject.get(p.id) || []));
      // A failed query never clears entries (or the running timer); Notion's lag after a start or
      // stop on this device, or after an entry made offline was sent, is covered for a minute.
      const previous = get().entries;
      dropStale(recentlyStarted);
      dropStale(recentlyStopped);
      const { entries, stoppedElsewhere } = reconcileEntries({ loaded: entryEdits.apply(withQueued('notion', justSent.keep(loaded, previous), previous), startedAt), previous, failed: Object.keys(timeErrors), recentlyStarted, recentlyStopped, now: Date.now(), preferredId: get().activeTimerId });
      // The entries of the weeks loaded before stay (never an old running timer).
      set({ entries: mergeLoaded(previous, entries, from, to, timeSpanAfter(from, to, fresh), { keep: (e) => !e.running }), timeErrors });
      if (stoppedElsewhere && projects.some((p) => p.id === stoppedElsewhere.projectId)) toast(t('timer.stoppedElsewhere'));
    },
    running: () => currentRunning(get().entries, get().activeTimerId),
    /** Stops the timer that is shown as running (Notion's or Toggl's); one that needs input opens the stop panel. */
    stopShown() {
      const running = shownRunning(get());
      if (!running) return Promise.resolve(false);
      return running.source === 'toggl' ? get().stopTogglTimer(running) : get().stopTimer(running);
    },

    // Toggl Track (spec section 3, "Toggl Track").
    /** The projects with Toggl whose Toggl account is connected. */
    togglProjects: () => get().settings.projects.filter((p) => p.toggl && accountConnected(get().accounts, 'toggl', acctOf(p.toggl))),
    /** A Toggl workspace's projects, kept 6 hours (names, and which client each belongs to). */
    async togglWorkspaceProjects(wid, { fresh = false, acct = '0' } = {}) {
      const key = `${acct}:${wid}`;
      const cached = togglProjectsCache.get(key);
      if (cached && !fresh && Date.now() - cached.at < TOGGL_PROJECTS_MS) return cached.list;
      try {
        const list = await TG(acct).projects(wid);
        togglProjectsCache.set(key, { at: Date.now(), list });
        return list;
      } catch (e) {
        // Toggl's hourly limit, or no connection: an older list still says whose client a project is of.
        if (cached && !fresh) return cached.list;
        throw e;
      }
    },
    /** The active tasks of a Toggl project (none on a free plan, or when Toggl refuses). */
    togglTasks: (wid, pid, acct = '0') => (pid ? TG(acct).tasks(wid, pid).catch(() => []) : Promise.resolve([])),
    togglWorkspaces: (acct) => TG(acct).workspaces(),
    togglClients: (wid, acct) => TG(acct).clients(wid),
    /**
     * Toggl's entries for the loaded range: one call per Toggl account that a project uses,
     * each throttled for Toggl's hourly limit. An account that isn't loaded now keeps its entries.
     */
    async loadToggl({ force = false, ahead = false, fresh = false } = {}) {
      const projects = get().togglProjects();
      const expired = get().expiredTime('toggl');
      if (!projects.length && !expired.length) {
        if (get().togglEntries.length || Object.keys(get().togglErrors).length) set({ togglEntries: [], togglErrors: {} });
        return;
      }
      const r = range(ahead);
      const from = dayStart(addDays(r.start, -1));
      const to = dayStart(addDays(r.end, 2));
      const byAcct = new Map();
      for (const p of projects) byAcct.set(acctOf(p.toggl), [...(byAcct.get(acctOf(p.toggl)) || []), p]);
      const same = sessionGate.mark();
      const results = await Promise.all(
        [...byAcct].map(async ([acct, list]) => {
          const key = `${from.toISOString()}|${to.toISOString()}|${list.map((p) => `${p.id}:${p.toggl.workspaceId}:${p.toggl.scope}:${p.toggl.id}`).join(',')}`;
          if (!shouldLoad(togglLast.get(acct), key, Date.now(), force)) return { acct, list, skipped: true };
          togglLast.set(acct, { key, at: Date.now() });
          try {
            // Toggl answers no more than three months back; further back it refuses the whole question.
            const start = togglFrom(from);
            const askedAt = Date.now();
            const raws = start < to ? await TG(acct).timeEntries(start, to) : [];
            const byWs = {};
            for (const wid of new Set(list.map((p) => p.toggl.workspaceId))) {
              byWs[wid] = await togglNames(wid, acct, list);
            }
            return { acct, list, entries: mapTogglEntries(raws, list, byWs, acct), askedAt, from: start };
          } catch (e) {
            return { acct, list, error: isTogglLimit(e) ? t('toggl.limit') : errText(e) };
          }
        }),
      );
      if (!same()) return;
      const ids = new Set([...projects, ...expired].map((p) => p.id));
      set((s) => {
        const errors = { ...s.togglErrors, ...Object.fromEntries(expired.map((p) => [p.id, t('account.expired')])) };
        let entries = s.togglEntries.filter((e) => ids.has(e.projectId));
        for (const res of results) {
          if (res.skipped) {
            // Signed in again just now: what it showed is still right.
            for (const p of res.list) if (errors[p.id] === t('account.expired')) delete errors[p.id];
            continue;
          }
          for (const p of res.list) delete errors[p.id];
          // A refused call keeps what is shown.
          if (res.error) for (const p of res.list) errors[p.id] = res.error;
          else {
            // This account's entries of the weeks loaded before stay next to the new ones. Toggl runs one
            // timer at a time: another one running means the one shown was stopped.
            const mine = entries.filter((e) => (e.acct || '0') === res.acct);
            const now = togglEdits.apply(res.entries, res.askedAt, { acct: res.acct, from: res.from, to });
            const kept = mergeLoaded(mine, now, from, to, timeSpanAfter(from, to, fresh), { always: (e) => e.running && !now.some((x) => x.running) });
            entries = [...entries.filter((e) => (e.acct || '0') !== res.acct), ...kept];
          }
        }
        for (const id of Object.keys(errors)) if (!ids.has(id)) delete errors[id];
        return { togglEntries: entries, togglErrors: errors };
      });
    },
    /**
     * Saves an edited Toggl entry (description, Toggl project, start and, when stopped, end). The
     * answer replaces the entry in the list; Toggl is not loaded again (its hourly limit).
     */
    async saveTogglEntry(entry, { description, togglProjectId, taskId = null, billable, start, end, noUndo = false }) {
      try {
        const body = togglChanges(entry, { description, projectId: togglProjectId, taskId, billable, start, end });
        if (!Object.keys(body).length) return true;
        const raw = await TG(entry.acct).updateEntry(entry.workspaceId, entry.togglId, body);
        const list = get().togglProjects().filter((p) => acctOf(p.toggl) === (entry.acct || '0'));
        const names = await get().togglWorkspaceProjects(entry.workspaceId, { acct: entry.acct || '0' }).catch(() => null);
        const [mapped] = mapTogglEntries([raw], list, { [entry.workspaceId]: names || [] }, entry.acct || '0');
        // Without the workspace's projects nothing says that it left its client: it stays where it was.
        const updated = mapped || (names ? null : entryFromToggl(raw, entry.projectId, raw.project_id === entry.togglProjectId ? entry.togglProject : null, entry.acct || '0'));
        set(putToggl(entry.id, updated || null));
        // Moved to a Toggl project outside this Planner project's scope: it leaves the list.
        if (!updated) set((s) => (s.panel?.type === 'toggl' && s.panel.id === entry.id ? { panel: null } : {}));
        // None for a running timer, as on Android: it would undo a stop made elsewhere meanwhile.
        if (!noUndo && !entry.running) get().pushUndo(t('undo.entrySaved'), () => get().saveTogglEntry(updated || entry, { ...togglRevert(entry), noUndo: true }));
        return true;
      } catch (e) {
        toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /**
     * Makes the Toggl entry `body`. Toggl has no offline queue: when no answer comes, its own list
     * says whether it was made, else a second try would count the time twice (audit 2026-12-23, round 8).
     */
    async makeTogglEntry(acct, workspaceId, body) {
      const known = new Set([...get().togglEntries, ...get().timeBoard.entries].map((x) => x.togglId));
      try {
        return await TG(acct).startEntry(workspaceId, body);
      } catch (e) {
        if (!isNoAnswer(e)) throw e;
        const at = new Date(body.start).getTime();
        const list = await TG(acct).timeEntries(new Date(at - 60000), new Date(Math.max(at, Date.now()) + 60000)).catch(() => []);
        const made = list.find((x) => !known.has(x.id) && isMadeFrom(body, x));
        if (!made) throw e;
        return made;
      }
    },
    /** The timer of an event's or slot's menu (lib/eventTimer.js), in the service its project tracks its time in. */
    startEventTimer(timer) {
      const project = get().settings.projects.find((p) => p.id === timer.projectId);
      if (project && !project.time && project.toggl) return get().startTogglTimer({ projectId: timer.projectId, description: timer.description });
      return get().startTimer(timer);
    },
    /**
     * Starts a Toggl timer for a Planner project with Toggl (a running Toggl timer of that account
     * is stopped by Toggl itself; a Notion timer, or one of another Toggl account, after "Timer
     * wisselen?"). The answer goes into the lists; Toggl is not loaded again.
     */
    startTogglTimer: oneAtATime(async (args) => {
      const { projectId, description = '', togglProjectId, taskId = null, billable, tags = [], start, switched = false, stopped = null, fromForm = false } = args;
      const project = get().settings.projects.find((p) => p.id === projectId);
      const cfg = project && project.toggl;
      if (!cfg) return false;
      const acct = acctOf(cfg);
      const current = get().running();
      const others = get().togglEntries.filter((e) => e.running && (e.acct || '0') !== acct);
      if (!switched && (current || others.length) && !(await get().askSwitch(current || others[0]))) return false;
      if (current && !(await get().stopTimer(current, { quiet: true, fromForm, end: handoverEnd(current, start), then: { toggl: args } }))) return false;
      let left = false;
      for (const e of others) if (!(await get().stopTogglTimer(e, { quiet: true, end: handoverEnd(e, start) }))) left = true;
      // Toggl stops this account's own running timer now; with an earlier start the time in between would count twice.
      const own = get().togglEntries.find((e) => e.running && (e.acct || '0') === acct && handoverEnd(e, start));
      const ownStopped = own && (await get().stopTogglTimer(own, { quiet: true, end: handoverEnd(own, start) })) ? own : null;
      try {
        const wsProjects = await get().togglWorkspaceProjects(cfg.workspaceId, { acct }).catch(() => []);
        const pid = togglProjectId !== undefined ? togglProjectId : startProjectId(cfg, wsProjects);
        const raw = await get().makeTogglEntry(acct, cfg.workspaceId, togglStartBody({ workspaceId: cfg.workspaceId, description, projectId: pid, taskId, billable: startBillable(billable, pid, wsProjects), tags, start: start || new Date() }));
        const list = get().togglProjects().filter((p) => acctOf(p.toggl) === acct);
        const [mapped] = mapTogglEntries([raw], list, { [cfg.workspaceId]: wsProjects }, acct);
        // Started, but Toggl didn't give the workspace's projects: it is this project's.
        const entry = mapped || (wsProjects.length ? null : entryFromToggl(raw, projectId, null, acct));
        if (entry) {
          // Toggl stops this account's other running timer: show that one as stopped.
          const put = putToggl(entry.id, entry, stopOthers(entry));
          set((s) => ({ ...put(s), panel: panelAfterStart(entry, s.panel, leaveGuard.dirty(), fromForm) }));
        }
        if (left) toast(t('timer.togglRuns'), 'error');
        else if (current || others.length || switched) toast(t('timer.switched'));
        return true;
      } catch (e) {
        toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
        // Toggl has no offline queue: the Notion timer that made way can run on.
        const madeWay = current || stopped || ownStopped;
        if (madeWay) get().pushUndo(t('timer.stopped'), () => get().resumeTimer(madeWay));
        return false;
      }
    }),
    /** "Timer wisselen?": whether the running `entry` may stop for a new timer. */
    askSwitch: (entry) => get().ask({ title: t('timer.switchTitle'), body: t('timer.switchBody', { title: entry.description || t('event.untitled') }), options: [{ value: true, label: t('timer.switch'), primary: true }], cancel: true }),
    /** Saves time that already ended in Toggl Track (the new-timer form with an end). */
    async createTogglEntry({ projectId, description = '', togglProjectId, taskId = null, billable, start, end }) {
      const project = get().settings.projects.find((p) => p.id === projectId);
      const cfg = project && project.toggl;
      if (!cfg) return false;
      const acct = acctOf(cfg);
      try {
        const wsProjects = await get().togglWorkspaceProjects(cfg.workspaceId, { acct }).catch(() => []);
        const pid = togglProjectId !== undefined ? togglProjectId : startProjectId(cfg, wsProjects);
        const body = { created_with: 'Planner', workspace_id: cfg.workspaceId, ...togglEntryBody({ description, projectId: pid, taskId, billable: startBillable(billable, pid, wsProjects), start, end }) };
        const raw = await get().makeTogglEntry(acct, cfg.workspaceId, body);
        const list = get().togglProjects().filter((p) => acctOf(p.toggl) === acct);
        const [mapped] = mapTogglEntries([raw], list, { [cfg.workspaceId]: wsProjects }, acct);
        const entry = mapped || (wsProjects.length ? null : entryFromToggl(raw, projectId, null, acct));
        if (entry) set(putToggl(entry.id, entry));
        return true;
      } catch (e) {
        toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /**
     * Undoes a stop: `entry` (as it ran) gets its start back, no end and the running status. Toggl
     * can't run a stopped entry again, so there the same timer starts anew from the old start and the
     * stopped entry goes. Answers false when it failed.
     */
    async resumeTimer(entry, { stopped = null } = {}) {
      const project = get().settings.projects.find((p) => p.id === entry.projectId);
      if (!project || !(entry.togglId ? project.toggl : project.time)) return false;
      // Another timer started since the stop makes way, as everywhere: one runs at a time. A stop that
      // needs its form leaves everything as it is. In the same Toggl account Toggl stops that one itself.
      const other = get().running();
      let left = false;
      if (other && other.id !== entry.id && other.source !== 'toggl' && !(await get().stopTimer(other, { quiet: true, then: { resume: entry } }))) return false;
      let madeWay = other && other.id !== entry.id && other.source !== 'toggl' ? other : stopped;
      for (const e of get().togglEntries.filter((x) => x.running && x.id !== entry.id && !(entry.togglId && acctOf(x) === acctOf(entry)))) {
        // Toggl can't be reached or refuses: this one runs on all the same, and that one is named (as a start).
        if (await get().stopTogglTimer(e, { quiet: true })) madeWay ||= e;
        else left = true;
      }
      if (left) toast(t('timer.togglRuns'), 'error');
      // Refused: the timer that made way can run on.
      const refused = (e) => {
        toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
        if (madeWay) get().pushUndo(t('timer.stopped'), () => get().resumeTimer(madeWay));
        return false;
      };
      if (entry.togglId) {
        const cfg = project.toggl;
        const acct = acctOf(cfg);
        try {
          const body = togglStartBody({ workspaceId: entry.workspaceId, description: entry.description || '', projectId: entry.togglProjectId, taskId: entry.togglTaskId, billable: typeof entry.billable === 'boolean' ? entry.billable : undefined, tags: entry.tags || [], start: new Date(entry.start) });
          const raw = await get().makeTogglEntry(acct, entry.workspaceId, body);
          let twice = false;
          try {
            await TG(entry.acct).deleteEntry(entry.workspaceId, entry.togglId);
          } catch (e) {
            // The timer runs on all the same, but the stopped entry still counts too: say so, and keep it in view.
            twice = e.status !== 404;
            if (twice) toast(t('toast.saveFailed', { error: errText(e) }), 'error');
          }
          const list = get().togglProjects().filter((p) => acctOf(p.toggl) === acct);
          // A project linked by its Toggl client is only found with the workspace's projects.
          const wsProjects = await get().togglWorkspaceProjects(entry.workspaceId, { acct }).catch(() => []);
          const back = mapTogglEntries([raw], list, { [entry.workspaceId]: wsProjects }, acct)[0] || (wsProjects.length ? null : entryFromToggl(raw, entry.projectId, entry.togglProject, acct));
          if (back) {
            // A timer started since the stop was stopped by Toggl for this one.
            set(putToggl(back.id, back, stopOthers(back)));
            if (!twice) set(putToggl(entry.id, null));
          }
          return true;
        } catch (e) {
          return refused(e);
        }
      }
      const cfg = project.time;
      try {
        const page = await inTurn(entry.id, () => timeN(project).update(entry.id, resumeProperties(cfg, get().timeStatusType[project.id] || 'status', entry.start)));
        const again = { start: entry.start, end: null, running: true, status: entry.status, invoiced: false, ...seenAfter(page, project) };
        const stopped = recentlyStopped.get(entry.id)?.entry || shownEntry(entry.id);
        if (stopped && !stopped.running) entryEdits.saved(stopped, { ...stopped, ...again });
        recentlyStopped.delete(entry.id);
        recentlyStarted.set(entry.id, Date.now());
        const running = { ...entry, ...again };
        set((s) => ({ entries: s.entries.map((e) => (e.id === entry.id ? running : e)) }));
        timerPush?.started(running);
        await Promise.all([get().loadTime(), get().loadRecent()]);
        return true;
      } catch (e) {
        return refused(e);
      }
    },
    /**
     * Stops a running Toggl timer now; `end` is an earlier end and `fields` what its open form holds
     * (saveTogglEntry's), written on it after the stop: before it, they would open an entry that was
     * stopped elsewhere again. One that already ended in Toggl counts as stopped; false: it runs on.
     */
    stopTogglTimer: sharedPer((entry) => entry.id, async (entry, { quiet = false, end: at = null, fields = null } = {}) => {
      try {
        const raw = await TG(entry.acct).stopEntry(entry.workspaceId, entry.togglId);
        const end = raw && raw.stop ? new Date(raw.stop) : new Date();
        const stopped = { ...entry, running: false, end };
        set(putToggl(entry.id, stopped));
        if (at || fields) {
          const kept = { description: entry.description, togglProjectId: entry.togglProjectId, taskId: entry.togglTaskId, billable: !!entry.billable, start: entry.start, ...fields };
          await get().saveTogglEntry(stopped, { ...kept, end: at || (end > kept.start ? end : new Date(kept.start.getTime() + 1000)), noUndo: true });
        }
        if (!quiet) get().pushUndo(t('timer.stopped'), () => get().resumeTimer({ ...(get().togglEntries.find((e) => e.id === entry.id) || entry), running: true, end: null }));
        return true;
      } catch (e) {
        // Deleted (404) or stopped (409) elsewhere since it was loaded: Toggl's list says how it ended.
        if (e.status === 404 || e.status === 409) {
          // The end is a guess, so a load may correct it; gone is gone.
          set(e.status === 404 ? putToggl(entry.id, null) : showToggl(entry.id, { ...entry, running: false, end: new Date() }));
          // Not now: a list read before a new timer starts would take that one away again.
          togglLast.delete(entry.acct || '0');
          togglBoardLast.delete(entry.acct || '0');
          if (!quiet) toast(t('timer.stoppedElsewhere'));
          return true;
        }
        if (!quiet) toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    }),
    /** Deletes a Toggl entry after a yes/no question. */
    async deleteTogglEntry(entry) {
      const ok = await get().ask({ title: t('toggl.deleteTitle'), body: t('toggl.deleteBody', { title: entry.description || t('event.untitled') }), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
      if (!ok) return false;
      try {
        await TG(entry.acct).deleteEntry(entry.workspaceId, entry.togglId);
      } catch (e) {
        // Already gone in Toggl: it leaves the list all the same.
        if (e.status !== 404) {
          toast(isTogglLimit(e) ? t('toggl.limit') : t('toast.saveFailed', { error: errText(e) }), 'error');
          return false;
        }
      }
      const gone = putToggl(entry.id, null);
      set((s) => ({ ...gone(s), panel: withoutEntry(s.panel, entry) }));
      toast(t('timer.entryDeleted'));
      return true;
    },
    /** "Hier verdergaan": with several running timers, this device shows and stops this one. */
    continueHere(entry) {
      get().platform.storage.set(ACTIVE_TIMER_KEY, entry.id);
      set({ activeTimerId: entry.id });
      get().openPanel({ type: 'time', id: entry.id });
    },
    /** The last 15 stopped entries over all time projects (Time Tracker's "Recent"); a failed load keeps the old list. */
    async loadRecent() {
      const expired = get().expiredTime('notion');
      // In Settings' order: a page two projects share is the first one's ([onePerPage]).
      const projects = get().settings.projects.filter((p) => get().timeProjects().includes(p) || expired.includes(p));
      if (!projects.length) {
        set({ recent: { list: [], loading: false, error: null } });
        return;
      }
      set((s) => ({ recent: { ...s.recent, loading: true } }));
      let error = null;
      const same = sessionGate.mark();
      const startedAt = Date.now();
      const lists = await Promise.all(
        projects.map(async (p) => {
          try {
            if (expired.includes(p)) throw new Error(t('account.expired'));
            const schema = await get().schemaFor(p.time.db);
            const statusType = (schema.props.find((x) => x.name === p.time.status) || {}).type || 'status';
            const pages = await timeN(p).query(p.time.db, recentQuery(p.time, statusType));
            return pages.filter((pg) => !pg.archived && ownTimer(pg, p.time, get().activeTimerId)).map((pg) => entryFromPage(pg, p.time, p.id));
          } catch (e) {
            error = errText(e);
            return get().recent.list.filter((x) => x.projectId === p.id);
          }
        }),
      );
      if (!same()) return;
      const list = mergeRecent([withQueued('notion', entryEdits.apply(justSent.keep(onePerPage(lists), get().entries), startedAt), [...get().recent.list, ...get().entries])]);
      const had = get().recent.list;
      // Nothing new: the same list, so the Tijd tab doesn't ask its whole period again.
      set({ recent: { list: JSON.stringify(list) === JSON.stringify(had) ? had : list, loading: false, error } });
    },
    /**
     * The Tijd tab's entries: every Notion time database and Toggl Track project, queried for the
     * chosen period. A failed project keeps what it showed; Toggl's hourly limit is respected.
     */
    async loadTimeBoard({ force = false } = {}) {
      const s = get();
      // The list's period and the summary's, from the stretch before it on: the summary compares with it (lib/stats.js).
      const win = statsWindow(s.device.timeStatsPeriod, new Date(), s.settings.weekStart);
      // Alle loads only the last months; older ones come with "Oudere laden" (loadOlderTime).
      const shown = loadRange(s.device.timePeriod, new Date(), s.settings.weekStart, s.timeBack);
      const to = new Date(Math.max(win.to.getTime(), shown.to.getTime()));
      const from = new Date(Math.min(doneSince(win).getTime(), shown.from.getTime()));
      const key = `${from.getTime()}-${to.getTime()}`;
      const sameKey = s.timeBoard.key === key;
      // A wider stretch keeps what it showed while it loads; any other starts empty (no stale entries).
      const wider = s.timeBoard.from != null && from.getTime() <= s.timeBoard.from && to.getTime() >= s.timeBoard.to;
      const keep = sameKey || wider;
      const before = s.timeBoard.entries;
      const startedAt = Date.now();
      set((x) => ({ timeBoard: { ...x.timeBoard, key, from: from.getTime(), to: to.getTime(), loading: true, entries: keep ? x.timeBoard.entries : [], errors: keep ? x.timeBoard.errors : {} } }));
      const errors = {};
      const expired = get().expiredTime('notion');
      const connected = get().timeProjects();
      const lists = await Promise.all(
        get().settings.projects.filter((p) => connected.includes(p) || expired.includes(p)).map(async (p) => {
          try {
            if (expired.includes(p)) throw new Error(t('account.expired'));
            const pages = await timeN(p).queryAll(p.time.db, periodQuery(p.time, from, to), PERIOD_PAGES);
            return pages.filter((pg) => !pg.archived && ownTimer(pg, p.time, get().activeTimerId)).map((pg) => entryFromPage(pg, p.time, p.id)).filter((e) => e.start);
          } catch (e) {
            errors[p.id] = errText(e);
            return get().timeBoard.entries.filter((x) => x.projectId === p.id);
          }
        }),
      );
      const toggl = get().togglProjects();
      const togglExpired = get().expiredTime('toggl');
      for (const p of togglExpired) errors[p.id] = t('account.expired');
      const byAcct = new Map();
      for (const p of toggl) byAcct.set(acctOf(p.toggl), [...(byAcct.get(acctOf(p.toggl)) || []), p]);
      const togglLists = await Promise.all(
        [...byAcct].map(async ([acct, list]) => {
          // Toggl answers no more than three months back (Altijd, a long Aangepast): loading older
          // months for Notion asks Toggl nothing new.
          const start = togglFrom(from);
          const tkey = `board|${start.getTime()}-${to.getTime()}|${list.map((p) => p.id).join(',')}`;
          const kept = () => (keep ? get().timeBoard.entries : before).filter((x) => x.source === 'toggl' && list.some((p) => p.id === x.projectId) && x.start >= start && x.start < to);
          if (!shouldLoad(togglBoardLast.get(acct), tkey, Date.now(), force)) return kept; // read when all answers are in
          togglBoardLast.set(acct, { key: tkey, at: Date.now() });
          try {
            if (start >= to) return [];
            const askedAt = Date.now();
            const raws = await TG(acct).timeEntries(start, to);
            const byWs = {};
            for (const wid of new Set(list.map((p) => p.toggl.workspaceId))) {
              byWs[wid] = await togglNames(wid, acct, list);
            }
            const got = mapTogglEntries(raws, list, byWs, acct);
            return () => togglEdits.apply(got, askedAt, { acct, from: start, to });
          } catch (e) {
            for (const p of list) errors[p.id] = isTogglLimit(e) ? t('toggl.limit') : errText(e);
            return kept;
          }
        }),
      );
      if (get().timeBoard.key !== key) return;
      set({ timeBoard: { key, from: from.getTime(), to: to.getTime(), entries: [...withQueued('notion', entryEdits.apply(justSent.keep(onePerPage(lists), get().entries.filter((e) => e.start >= from && e.start < to)), startedAt), get().entries), ...togglLists.flatMap((l) => (typeof l === 'function' ? l() : l)), ...get().timeBoard.entries.filter((x) => x.source === 'toggl' && togglExpired.some((p) => p.id === x.projectId))], loading: false, errors } });
      await get().loadLinkedTasks({ fresh: force });
    },
    /** Tijd on Alle: load the next months further back. */
    loadOlderTime() {
      set((s) => ({ timeBack: s.timeBack + TIME_BACK_STEP }));
      return get().loadTimeBoard();
    },
    /**
     * The titles of related Notion pages (`keys`: page key -> the Notion account to read it with)
     * that are not known yet: at most 60 pages a time, 4 at once. One that fails stays unnamed.
     */
    async loadPageTitles(keys) {
      const known = get().pageTitles;
      const missing = [...keys].filter(([k]) => !(k in known) && !titlesAsked.has(k)).slice(0, 60);
      if (!missing.length) return;
      for (const [k] of missing) titlesAsked.add(k);
      const found = {};
      const same = sessionGate.mark();
      for (let i = 0; i < missing.length; i += 4) {
        await Promise.all(
          missing.slice(i, i + 4).map(async ([k, acct]) => {
            try {
              found[k] = pageTitle(await N(acct).page(k));
            } catch {
              titlesAsked.delete(k);
            }
          }),
        );
      }
      if (Object.keys(found).length && same()) set((s) => ({ pageTitles: { ...s.pageTitles, ...found } }));
    },
    /**
     * A Notion task's page text for the task form, read-only (lib/notionBlocks.js): `{ lines, more }`,
     * or null when Notion can't give it (offline, no access).
     */
    async loadPageBody(task) {
      try {
        const data = await N(task.acct || '0').blocks(task.id);
        return pageBody(data.results || [], data.has_more);
      } catch {
        return null;
      }
    },
    /**
     * A ClickUp task's details for the task form, read-only (lib/clickupDetails.js), or null when
     * ClickUp can't give them (offline, no access).
     */
    async loadClickUpDetails(task) {
      try {
        const { user } = await get().ensureClickUp(task.acct || '0');
        return clickUpDetails(await CU(task.acct).details(task.id), user.timezone);
      } catch {
        return null;
      }
    },
    /** A Notion account's people (not bots), once per 5 minutes; their names go into `notionPeople`. */
    async loadPeople(acct = '0') {
      const users = await cachedOption(`users:${acct}`, () => lastKnown(`users:${acct}`, () => N(acct).users()));
      const found = usersMap(users);
      if (Object.entries(found).some(([id, name]) => get().notionPeople[id] !== name)) set((s) => ({ notionPeople: { ...s.notionPeople, ...found } }));
      return users;
    },
    /** The pages a relation property can point to (not complete), for a new task's relation field. */
    relationOptions: (acct, dbId) => cachedOption(`rel:${acct}:${dbId}`, () => lastKnown(`rel:${acct}:${dbId}`, () => N(acct).relationPages(dbId))),
    /**
     * The Notion tasks Tijd's entries are logged on that Taken has not loaded (complete ones, other
     * people's), so Tijd's filter offers their status and properties too. At most 60 pages a time;
     * one that fails is not asked again until a refresh.
     */
    async loadLinkedTasks({ fresh = false } = {}) {
      const fetched = fresh ? {} : get().linkedTasks;
      const entries = [...get().timeBoard.entries, ...get().entries];
      const missing = missingLinked(entries, linkedMap(allTasks(), fetched)).slice(0, 60);
      if (!missing.length) {
        if (fresh) set({ linkedTasks: fetched });
        return;
      }
      const projectOf = new Map();
      for (const e of entries) for (const id of e.taskIds || []) if (!projectOf.has(id)) projectOf.set(id, e.projectId);
      const found = {};
      const same = sessionGate.mark();
      for (let i = 0; i < missing.length; i += 4) {
        await Promise.all(
          missing.slice(i, i + 4).map(async (id) => {
            try {
              const page = await timeN(projectOf.get(id)).page(id);
              found[pageKey(id)] = page && !page.archived ? notionFacets(page.properties) : [];
            } catch {
              found[pageKey(id)] = [];
            }
          }),
        );
      }
      if (same()) set({ linkedTasks: { ...fetched, ...found } });
    },
    /** Save as default on Taken, Routines or Tijd: what the list shows now becomes every device's default (lib/listDefaults.js). */
    saveListDefault(tab) {
      get().updateSettings((s) => withDefault(s, tab, get().device));
    },
    /** Wissen on Taken, Routines or Tijd: back to the list's default (the saved one, else the factory choice). */
    resetList(tab) {
      get().setDevice(applyDefault(tab, defaultOf(tab, get().settings)));
      if (tab === 'time') get().loadTimeBoard();
    },
    /** The Tijd tab's list period (Tijd's filter; Alle unless chosen), then its entries. */
    setTimePeriod(period) {
      get().setDevice({ timePeriod: normalizePeriod(period) });
      get().loadTimeBoard();
    },
    /**
     * The summary's period of `tab` ('tasks', 'routines', 'time'; Wim, 2026-12-16): only what the
     * summary counts. Tijd loads the entries it needs.
     */
    setStatsPeriod(tab, period) {
      const p = normalizeStatsPeriod(period);
      get().setDevice({ [STATS_PERIOD_FIELD[tab]]: p });
      if (tab === 'time') get().loadTimeBoard();
    },
    /** The rest of the summary's own filter of `tab` (Wim, 2026-12-17; lib/statsFilter.js): only what the summary counts. */
    setStatsFilter(tab, f) {
      get().setDevice({ [STATS_FILTER_FIELD[tab]]: normalizeStatsFilter(f) });
    },
    /** Wissen in a summary's filter: Deze week and everything counted. */
    resetStats(tab) {
      get().setStatsFilter(tab, null);
      get().setStatsPeriod(tab, { kind: 'week' });
    },
    /**
     * The calendar ('calendar') or one of its lists opened wide as a board ('tasks', 'time',
     * 'routines'; Wim, 2026-12-15: the main tabs are gone, the list beside the calendar grows into
     * the board). Wide, the calendar folds to one Planning column; back, it shows the view it had.
     */
    setMain(main) {
      if (!MAIN_TABS.includes(main)) return;
      const from = get().device.main;
      // Another place closes the open side panel (Wim, 2026-12-14); unsaved changes ask first.
      if (get().panel && main !== from) {
        leaveWith(leaveGuard, askDiscard, () => {
          set({ panel: null });
          get().setMain(main);
        });
        return;
      }
      // The four places Kalender, Taken, Routines and Tijd (pc-shell, as the phone's bar): each fills
      // the window; the calendar keeps its own view.
      get().setDevice({ main });
      if (main === 'time') get().loadTimeBoard();
      if (main === 'routines' && !get().routines.loading) get().loadRoutines();
    },
    /**
     * The calendar's and the side panel's filter on this device (lib/drawerFilter.js): `hidden` the
     * keys left out, null to follow the defaults again.
     */
    setCalFilter(hidden) {
      get().setDevice({ calFilter: hidden == null ? null : [...hidden] });
    },
    /** "Save as default" of the calendar's filter (`drawer` false) or the side panel's: every device's from now on. */
    saveFilterDefault(drawer) {
      const ids = get().calendars.map((c) => c.id);
      const hidden = filterHidden(get().device.calFilter, get().settings, ids);
      get().updateSettings((s) => (drawer ? saveDrawerDefault(s, hidden) : saveCalendarDefault(s, ids, hidden)));
      const left = clearFilter(get().settings, ids, hidden, drawer);
      get().setCalFilter(left);
    },
    /** The list beside the calendar (Taken or Routines); opened wide, the board follows. */
    setSide(side) {
      if (!SIDE_TABS.includes(side)) return;
      if (get().device.main !== 'calendar') return get().setMain(side);
      get().setDevice({ side });
      if (side === 'routines' && !get().routines.loading && !get().routines.loaded) get().loadRoutines();
      return undefined;
    },
    /** ▶ on an entry: a new timer with the same project, description, task, opdracht and extra values. */
    restartEntry(entry) {
      const d = restartDetails(entry);
      return get().startTimer({ projectId: d.projectId, description: d.description, taskPageId: d.taskPageId, opdrachtId: d.opdrachtId, extraValues: d.extraValues });
    },
    projectOfTask: (task) => get().settings.projects.find((p) => p.id === task.projectId) || null,

    /** The extra fields of a project's time database with their live types (no options), and how many can't be shown. */
    async extraTypes(project) {
      const cfg = project && project.time;
      if (!cfg || !cfg.extraProps || !cfg.extraProps.length) return { defs: [], missing: 0 };
      return extraFieldDefs(cfg.extraProps, await get().schemaFor(cfg.db));
    },
    /** The same with the options of each field: select/status from the schema, people and related pages from Notion. */
    async extraDefs(project) {
      const { defs, missing } = await get().extraTypes(project);
      let optionsFailed = false;
      const full = await Promise.all(
        defs.map(async (d) => {
          try {
            const acct = acctOf(project.time);
            if (d.type === 'people') return { ...d, options: await get().loadPeople(acct) };
            if (d.type === 'relation' && d.relationDb) return { ...d, options: await cachedOption(`rel:${acct}:${d.relationDb}`, () => lastKnown(`rel:${acct}:${d.relationDb}`, () => N(acct).relationPages(d.relationDb))) };
          } catch {
            optionsFailed = true;
          }
          return d;
        }),
      );
      return { defs: full, missing, optionsFailed };
    },

    /** The entry's page is gone in Notion (deleted or no longer shared): say so and forget it here. */
    async pageGone(entry) {
      recentlyStarted.delete(entry.id);
      set((s) => ({ entries: s.entries.filter((e) => e.id !== entry.id), recent: { ...s.recent, list: s.recent.list.filter((e) => e.id !== entry.id) }, panel: s.panel && (s.panel.id === entry.id || s.panel.entryId === entry.id) ? null : s.panel }));
      await get().ask({ title: t('timer.pageGoneTitle'), body: `${t('timer.pageGoneBody')} ${t('timer.pageGoneHint')}`, options: [{ value: true, label: t('common.close'), primary: true }] });
    },

    /** Starts a timer; another running timer is stopped first after "Timer wisselen?". */
    // One start at a time: a double click on ▶ makes one time entry, not two (audit 2026-12-16).
    startTimer: oneAtATime(async ({ projectId, description, task = null, taskPageId: taskPage = null, opdrachtId = null, start = null, extraValues = null, switched = false, fromForm = false }) => {
      const project = get().settings.projects.find((p) => p.id === projectId);
      if (!project || !project.time) {
        toast(t('timer.noConfig'), 'error');
        return false;
      }
      if (taskMissing(project.time, task && task.src === 'notion' ? task.id : taskPage)) {
        toast(t('timer.taskRequired'), 'error');
        return false;
      }
      const current = get().running();
      if (sameTimer(current, projectId, task && task.src === 'notion' ? task.id : taskPage, start)) {
        // ▶ on the task whose timer runs: no "Timer wisselen?" that swaps it for itself.
        toast(t('timer.alreadyRunning'));
        return false;
      }
      // A Toggl timer stops for it too: time is never counted twice (spec: one timer at a time).
      const toggls = get().togglEntries.filter((e) => e.running);
      if ((current || (toggls.length && !switched)) && !(await get().askSwitch(current || toggls[0]))) return false;
      if (current) {
        // The stop is quiet; one "Timer gewisseld" below says both.
        // Needs it input, the stop panel starts this timer once it is saved.
        const stopped = await get().stopTimer(current, { quiet: true, fromForm, end: handoverEnd(current, start), then: { projectId, description, task, taskPageId: taskPage, opdrachtId, start, extraValues } });
        if (!stopped) return false;
      }
      // Toggl can't be reached or refuses: the new timer starts all the same, and that one is named.
      let left = false;
      for (const e of toggls) if (!(await get().stopTogglTimer(e, { quiet: true, end: handoverEnd(e, start) }))) left = true;
      const cfg = project.time;
      const statusType = get().timeStatusType[project.id] || 'status';
      const taskPageId = task && task.src === 'notion' ? task.id : taskPage;
      try {
        // Without values (a start from a task), the fields' default values are written, as on Android.
        let extra = {};
        if (extraValues) extra = extraProperties((await get().extraTypes(project)).defs, extraValues);
        else if ((project.time.extraProps || []).length) extra = await get().extraTypes(project).then((x) => extraProperties(x.defs, initialExtraValues(x.defs)), () => ({}));
        const page = await timeN(project).create(cfg.db, startProperties(cfg, statusType, { description: newEntryTitle(description, task && task.title), start: start || new Date(), taskPageId, opdrachtId, extra }));
        const entry = { ...entryFromPage(page, cfg, project.id), taskKey: task ? task.key : null };
        recentlyStarted.set(entry.id, Date.now());
        get().platform.storage.set(LAST_TIME_PROJECT_KEY, project.id);
        // The new timer is this device's timer, also when other timers still run.
        get().platform.storage.set(ACTIVE_TIMER_KEY, entry.id);
        // Its own panel opens, also when it was started with a single click (Wim, 2026-12-11).
        set((s) => ({ entries: [...s.entries.filter((e) => e.id !== entry.id), entry], activeTimerId: entry.id, panel: panelAfterStart(entry, s.panel, leaveGuard.dirty(), fromForm) }));
        // A timer started offline is told to the phones once it has its real id (remapId).
        if (!isTempId(entry.id)) timerPush?.started(entry);
        // `switched`: started from the stop panel after "Timer wisselen?" (the old timer needed input first).
        if (left) toast(t('timer.togglRuns'), 'error');
        else if (current || toggls.length || switched) toast(t('timer.switched'));
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        // The timer that made way was stopped already: it can run on.
        const madeWay = current || (left ? null : toggls[0]);
        if (madeWay) get().pushUndo(t('timer.stopped'), () => get().resumeTimer(madeWay));
        return false;
      }
    }),
    /**
     * Stops a timer. Returns false when the stop needs input (the stop dialog opens: a required
     * description, an opdracht or a required extra field). `extraValues` are written with the stop.
     */
    stopTimer(given, opts) {
      const at = new Date();
      const shown = get().entries.find((e) => e.id === given.id);
      return inTurn(given.id, () => {
        // A start saved while this waited for its turn is the one it ends with, unless another was typed for the stop.
        const now = get().entries.find((e) => e.id === given.id);
        const typed = !shown?.start || !given.start || given.start.getTime() !== shown.start.getTime();
        return get().stopTimerNow(now?.running && !typed ? { ...given, start: now.start } : given, opts, at);
      });
    },
    /** stopTimer in its turn; `at` is when Stop was pressed. */
    async stopTimerNow(given, { description, opdrachtId, end = null, extraValues, quiet = false, then = null, fromForm = false } = {}, at = new Date()) {
      const project = get().settings.projects.find((p) => p.id === given.projectId);
      if (!project || !project.time) return false;
      const cfg = project.time;
      const stopEnd = end || at;
      const known = get().entries.find((e) => e.id === given.id) || given;
      // Retry stops it when Stop was pressed, not when Retry is (audit 2026-12-22, round 18).
      const again = { description, opdrachtId, end: stopEnd, extraValues };
      // Only what was changed here is written: the page may have changed on another device since the last refresh.
      if (description === known.description) description = undefined;
      extraValues = changedValues(known.extraValues, extraValues);
      const typed = description !== undefined || (opdrachtId && !known.opdrachtIds.includes(opdrachtId)) || Object.keys(extraValues || {}).length > 0;
      const fresh = !known.running && known.end ? known : await freshEntry(project, given.id);
      if (fresh && !fresh.running && fresh.end) {
        // Stopped here or on another device already: that stop stays.
        recentlyStarted.delete(given.id);
        set((s) => ({ entries: s.entries.map((e) => (e.id === given.id ? { ...e, ...fresh } : e)) }));
        timerPush?.stopped(given.id);
        // What was filled in here is still written, beside that stop.
        if (typed) return !!(await get().saveEntryNow(get().entries.find((e) => e.id === given.id) || { ...known, ...fresh }, { description, opdrachtId: opdrachtId || undefined, extraValues, noUndo: true }));
        if (!quiet) toast(t('timer.stopped'));
        return true;
      }
      const entry = entryAtStop(known, given, fresh);
      let opdracht = opdrachtId ?? entry.opdrachtIds[0] ?? null;
      const desc = description ?? entry.description;
      if (cfg.opdracht && !opdracht) {
        try {
          const schema = await get().schemaFor(cfg.db);
          const rel = schema.props.find((x) => x.name === cfg.opdracht);
          if (rel && rel.relationDb) {
            const options = await get().notionOptions(rel.relationDb, acctOf(project.time));
            const remembered = (get().platform.storage.get(OPDRACHT_KEY) || {})[entry.taskIds[0] || 'none'];
            opdracht = pickOpdracht(options, remembered);
          }
        } catch {
          opdracht = null;
        }
      }
      const defs = await get().extraTypes(project).then(
        (x) => x.defs,
        () => [],
      );
      let values = { ...entry.extraValues, ...extraValues };
      // A required relation (an opdracht) with one active page is filled in without asking.
      if (defs.some((d) => d.type === 'relation' && d.required && missingRequired([d], values).length)) {
        const full = await get().extraDefs(project).then(
          (x) => x.defs,
          () => defs,
        );
        const filled = autoFillRelations(full, values);
        const added = Object.fromEntries(Object.entries(filled).filter(([k, v]) => v !== values[k]));
        values = { ...values, ...added };
        extraValues = { ...extraValues, ...added };
      }
      if (stopBlocker(cfg, { description: desc, opdrachtId: opdracht, missingExtra: missingRequired(defs, values) })) {
        // The form stops it when Stop was pressed, not when the form is sent (as Retry; Android too). With a
        // timer to start after it, that one starts once the form is sent, so no minutes fall in between.
        // A half-filled form of something else asks first (audit 2026-12-22, round 16).
        const form = { type: 'stop', entryId: entry.id, end: end || !then ? stopEnd.getTime() : null };
        const panel = then ? stopPanelThen(form, entry.id, then) : form;
        // The form that starts another timer goes on after the stop, with what was filled in.
        if (then && fromForm && get().panel?.type === 'new' && (get().panel.shown || get().panel.kind) === 'timer') set({ panel });
        // Asked again from that same form: it stays as it is filled in.
        else if (get().panel?.type === 'stop' && get().panel.entryId === entry.id) set({ panel });
        else get().openPanel(panel);
        return false;
      }
      try {
        const extra = extraValues ? extraProperties(defs, extraValues, { clear: true }) : {};
        const page = await timeN(project).update(entry.id, withRest(entry, cfg, stopProperties(cfg, get().timeStatusType[project.id] || 'status', { start: entry.start, end: stopEnd, description, opdrachtId: entry.opdrachtIds.includes(opdracht) ? null : opdracht, extra })));
        if (opdracht) {
          const mem = get().platform.storage.get(OPDRACHT_KEY) || {};
          mem[entry.taskIds[0] || 'none'] = opdracht;
          get().platform.storage.set(OPDRACHT_KEY, mem);
        }
        const r = roundEntry(entry.start, stopEnd, cfg.roundingMinutes);
        const stopped = { ...entry, description: desc, start: r.start, end: r.end, running: false, status: stoppedStatus(cfg) || entry.status, invoiced: !!(cfg.invoiced && stoppedStatus(cfg) === cfg.invoiced), opdrachtIds: opdracht && !entry.opdrachtIds.includes(opdracht) ? [opdracht] : entry.opdrachtIds, extraValues: { ...entry.extraValues, ...(extraValues || {}) }, ...seenAfter(page, project) };
        // Its start was changed elsewhere since the list was read: a late list may still have the one before.
        if (+known.start !== +entry.start) entryEdits.saved(known, entry);
        entryEdits.saved(entry, stopped);
        recentlyStarted.delete(entry.id);
        recentlyStopped.set(entry.id, { at: Date.now(), entry: stopped });
        set((s) => ({ entries: s.entries.map((e) => (e.id === entry.id ? stopped : e)) }));
        if (entry.running) timerPush?.stopped(entry.id);
        // "Ongedaan maken" lets the timer run on from its own start (Wim, 2026-12-19; Android too).
        if (!quiet) {
          if (entry.running) get().pushUndo(t('timer.stopped'), () => get().resumeTimer(entry));
          else toast(t('timer.stopped'));
        }
        await Promise.all([get().loadTime(), get().loadRecent()]);
        return true;
      } catch (e) {
        if (isPageGone(e)) {
          await get().pageGone(entry);
          return false;
        }
        // The timer keeps running; Retry tries the same stop again.
        toast(t('timer.stopFailed', { error: errText(e) }), 'error', { label: t('common.retry'), run: () => get().stopTimer(given, again) });
        return false;
      }
    },
    saveEntry(entry, fields) {
      const before = shownEntry(entry.id);
      // What an autosave wrote while this one waited for its turn counts as the old text.
      return inTurn(entry.id, () => get().saveEntryNow(writtenMeanwhile(entry, before, shownEntry(entry.id)), fields));
    },
    async saveEntryNow(entry, { description, start, end, opdrachtId, extraValues, props: back = null, noUndo = false }) {
      const project = get().settings.projects.find((p) => p.id === entry.projectId);
      if (!project || !project.time) return false;
      // Only what was changed here is written: the page may have changed on another device since.
      const same = (a, b) => (a ? a.getTime() : null) === (b ? b.getTime() : null);
      if (description !== undefined && description === (entry.description || '')) description = undefined;
      if (opdrachtId !== undefined && (opdrachtId || null) === (entry.opdrachtIds[0] || null)) opdrachtId = undefined;
      extraValues = changedValues(entry.extraValues, extraValues);
      if (extraValues && !Object.keys(extraValues).length) extraValues = undefined;
      const stopped = await stoppedSince(project, entry, start);
      if (stopped) return saveStopped(stopped, { description, opdrachtId, extraValues, noUndo });
      if (start && same(start, entry.start) && (entry.running || !end || same(end, entry.end))) start = end = undefined;
      if (description === undefined && !start && opdrachtId === undefined && !extraValues) return true;
      try {
        const extra = extraValues ? extraProperties((await get().extraTypes(project)).defs, extraValues, { clear: true }) : {};
        const props = withRest(entry, project.time, editProperties(project.time, { description, start, end: entry.running ? null : end, opdrachtId, extra }));
        // An undo puts back all a field had, also what no form shows.
        for (const name of [...Object.keys(props), ...Object.keys(extraValues || {})]) if (back && back[name]) props[name] = back[name];
        // While an earlier change of it waits here, Notion's copy (`seen`) is older than what this one replaces.
        const behind = !!outbox && outbox.targets('notion').has(entry.id);
        const page = await timeN(project).update(entry.id, props);
        const seen = seenAfter(page, project);
        const edit = (e) => (e.id === entry.id ? { ...e, ...seen, ...(description === undefined ? {} : { description }), ...(start ? { start } : {}), ...(entry.running || !end ? {} : { end }), ...(opdrachtId === undefined ? {} : { opdrachtIds: opdrachtId ? [opdrachtId] : [] }), ...(extraValues ? { extraValues: { ...e.extraValues, ...extraValues } } : {}) } : e);
        entryEdits.saved(entry, edit(entry));
        editShown(edit);
        if (entry.running && shownEntry(entry.id)?.running !== false) timerPush?.changed({ ...entry, description: description ?? entry.description ?? '', start: start || entry.start, opdrachtIds: opdrachtId === undefined ? entry.opdrachtIds : opdrachtId ? [opdrachtId] : [] });
        await Promise.all([get().loadTime(), get().loadRecent()]);
        // "Ongedaan maken": the entry's old fields go back (lib/undoEdits.js).
        if (!noUndo) {
          const { [project.time.date]: _times, ...changed } = props;
          const old = { ...entryRevert(entry, { description, start, end, opdrachtId, extraValues }), props: behind ? {} : restoredProps(Object.keys(changed), entry.seen?.properties) };
          // Compared with what was saved, not with what is shown: a load may still have brought the old text (audit round 9).
          const saved = edit(entry);
          get().pushUndo(t('undo.entrySaved'), () => get().saveEntry(saved, { ...old, noUndo: true }));
        }
        return true;
      } catch (e) {
        if (isPageGone(e)) await get().pageGone(entry);
        else toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /**
     * Saves part of a running timer while it is being edited (description, start and/or extra
     * fields), without reloading, so the form keeps what is being typed.
     */
    autoSaveEntry(entry, fields) {
      return inTurn(entry.id, () => get().autoSaveEntryNow(entry, fields));
    },
    async autoSaveEntryNow(entry, { description, start, opdrachtId, extraValues }) {
      const project = get().settings.projects.find((p) => p.id === entry.projectId);
      if (!project || !project.time) return false;
      const stopped = await stoppedSince(project, entry, start);
      if (stopped) return saveStopped(stopped, { description, opdrachtId, extraValues, noUndo: true });
      try {
        const extra = extraValues ? extraProperties((await get().extraTypes(project)).defs, extraValues, { clear: true }) : {};
        // As it is shown now: an autosave just before this one changed what the page holds.
        const page = await timeN(project).update(entry.id, withRest(shownEntry(entry.id) || entry, project.time, editProperties(project.time, { description, start, opdrachtId, extra })));
        const seen = seenAfter(page, project);
        const put = (e) => ({ ...e, ...seen, ...(description !== undefined ? { description: description.trim() } : {}), ...(start ? { start } : {}), ...(opdrachtId === undefined ? {} : { opdrachtIds: opdrachtId ? [opdrachtId] : [] }), ...(extraValues ? { extraValues: { ...e.extraValues, ...extraValues } } : {}) });
        const was = shownEntry(entry.id) || entry;
        entryEdits.saved(was, put(was));
        editShown((e) => (e.id === entry.id ? put(e) : e));
        return true;
      } catch (e) {
        if (isPageGone(e)) await get().pageGone(entry);
        else toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /**
     * Saves time that already ended (the new-timer form with an end, Wim 2026-12-06): a stopped
     * entry with the linked task, opdracht and extra fields, as a timer started and stopped would have.
     */
    async createEntry({ projectId, description, start, end, task = null, opdrachtId = null, extraValues = null }) {
      const project = get().settings.projects.find((p) => p.id === projectId);
      if (!project || !project.time) return false;
      const cfg = project.time;
      const taskPageId = task && task.src === 'notion' ? task.id : null;
      if (taskMissing(cfg, taskPageId)) {
        toast(t('timer.taskRequired'), 'error');
        return false;
      }
      const statusType = get().timeStatusType[project.id] || 'status';
      try {
        let extra = {};
        if (extraValues) extra = extraProperties((await get().extraTypes(project)).defs, extraValues);
        const title = newEntryTitle(description, task && task.title);
        const props = { ...startProperties(cfg, statusType, { description: title, start, taskPageId, opdrachtId, extra }), ...stopProperties({ ...cfg, roundingMinutes: 0 }, statusType, { start, end, opdrachtId }) };
        const page = await timeN(project).create(cfg.db, props);
        get().platform.storage.set(LAST_TIME_PROJECT_KEY, project.id);
        // Shown as made here: until it is sent when it was made offline, else until Notion's query knows it.
        if (page && page.properties) {
          justSent.note(isTempId(page.id) ? null : page.id);
          const made = { ...entryFromPage(page, cfg, project.id), taskKey: task ? task.key : null };
          set((s) => ({ entries: [...s.entries.filter((e) => e.id !== made.id), made] }));
        }
        if (!page || !isTempId(page.id)) await Promise.all([get().loadTime(), get().loadRecent()]);
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    // Deleting a running timer cancels it; required fields never block this.
    async deleteEntry(entry) {
      const keys = deleteConfirmKeys(entry);
      const ok = await get().ask({ title: t(keys.title), body: t(keys.body), options: [{ value: true, label: t(keys.action), danger: true }], cancel: true });
      if (!ok) return false;
      try {
        await timeN(entry.projectId).archive(entry.id);
        recentlyStarted.delete(entry.id);
        // Notion's query still answers it for a moment.
        entryEdits.record(entry.id, () => null, Date.now() + RECENT_MS);
        if (entry.running) timerPush?.stopped(entry.id);
        set((s) => ({ entries: s.entries.filter((e) => e.id !== entry.id), recent: { ...s.recent, list: s.recent.list.filter((e) => e.id !== entry.id) }, timeBoard: { ...s.timeBoard, entries: s.timeBoard.entries.filter((e) => e.id !== entry.id) }, panel: withoutEntry(s.panel, entry) }));
        toast(t('timer.entryDeleted'));
        return true;
      } catch (e) {
        if (isPageGone(e)) {
          set((s) => ({ entries: s.entries.filter((x) => x.id !== entry.id), recent: { ...s.recent, list: s.recent.list.filter((x) => x.id !== entry.id) }, timeBoard: { ...s.timeBoard, entries: s.timeBoard.entries.filter((x) => x.id !== entry.id) }, panel: withoutEntry(s.panel, entry) }));
          return true;
        }
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },

    // Calendar sync (runs on the server).
    calsync: () => normalizeCalsync(get().settings.calsync),
    async setCalsync(fn) {
      const before = get().calsync();
      const next = normalizeCalsync(fn(structuredClone(before)));
      get().updateSettings((s) => ({ ...s, calsync: next }));
      const action = tokenAction(before.frequency, next.frequency);
      try {
        if (action === 'enable') await api.calsync.enable();
        if (action === 'disable') await api.calsync.disable();
      } catch (e) {
        toast(t('calsync.tokenFailed', { error: errText(e) }), 'error');
      }
      return next;
    },
    calsyncApi: () => api.calsync,
    gtaskTimesApi: () => api.gtasktimes,
    /** Place suggestions for an event's location (lib/places.js); null before the app has started. */
    placesApi: () => (api ? api.places : null),
    /** The weather of an opened item (lib/weather.js); null before the app has started. */
    weatherApi: () => (api ? api.weather : null),
    /** Reads Google's times (at most every 5 minutes unless `force`) and puts them on the tasks. */
    async loadGtaskTimes(force = false) {
      if (!api || !get().accounts.google.connected) return null;
      if (!force && Date.now() - gttAt < GTT_EVERY_MS) return get().gtaskTimes;
      gttAt = Date.now();
      const writes = gttWrites;
      try {
        const answer = await api.gtasktimes.tasks();
        // A time was written while this was read: the answer may still have the old one, so ask again.
        if (writes !== gttWrites) return get().loadGtaskTimes(true);
        gttIndex = answer.connected ? timesIndex(answer.tasks) : null;
        gttTimes = answer.connected ? answer.tasks || {} : null;
        set((s) => ({ gtaskTimes: nextTimesState(s.gtaskTimes, answer) }));
      } catch (e) {
        if (isSessionEnded(e)) return null;
        // 410: Google no longer accepts any of the sign-ins and the server forgot them.
        if (e.status === 410) {
          gttIndex = null;
          gttTimes = null;
        }
        set((s) => ({ gtaskTimes: nextTimesState(s.gtaskTimes, null, e) }));
      }
      get().applyGoogleOnly();
      get().applyPlans();
      return get().gtaskTimes;
    },
    /**
     * Writes a Google Tasks task's day and time (a whole day for a date) to Google through the
     * Planner server, when Google Tasks times is connected and the task doesn't repeat. True when
     * Google now holds it; a failure is shown, and nothing is kept in Planner instead (read-only
     * rule, Wim 2026-12-04).
     */
    async writeGoogleTime(task, ps) {
      const answer = get().gtaskTimes;
      if (!answer || !googleTimeWritable(task, answer.connected, gttIndex)) {
        toast(t('gtt.timeNotSaved'), 'error');
        return false;
      }
      const day = isDateOnly(ps) ? ps : ymd(parseAny(ps));
      const time = isDateOnly(ps) ? null : hm(parseAny(ps));
      try {
        const entry = gttIndex.byId.get(task.id);
        await api.gtasktimes.setTime(task.id, day, time, Intl.DateTimeFormat().resolvedOptions().timeZone, entry && entry.email);
        // What Google holds now, so the next match doesn't put the old time back.
        if (entry) {
          Object.assign(entry, { date: day, time, at: time ? Math.round(parseAny(ps).getTime() / 1000) : null });
          gttIndex = timesIndex(answer.tasks);
        }
        gttWrites += 1;
        return true;
      } catch (e) {
        toast(t('gtt.writeFailed', { error: t(gttErrorKey(e)) }), 'error');
        return false;
      }
    },
    /** After connecting or disconnecting: read again and reload the tasks so no old time stays. */
    async gtaskTimesChanged() {
      await get().loadGtaskTimes(true);
      return get().loadTasks();
    },
    gtasksTasks: () => allTasks().filter((x) => x.src === 'gtasks'),
    gtasksSources: () => get().settings.projects.flatMap((p) => p.sources.filter((x) => x.type === 'gtasks')),
    async runCalsync() {
      const saved = await docs.settings.flush();
      if (!saved) {
        toast(t('calsync.notSaved'), 'error');
        return;
      }
      try {
        const r = await api.calsync.run();
        toast(t('calsync.result', { created: r.created || 0, updated: r.updated || 0, deleted: r.deleted || 0 }) + (r.incomplete ? ` ${t('calsync.incomplete')}` : ''));
      } catch (e) {
        toast(e.code === 'busy' ? t('calsync.busy') : t('calsync.runFailed', { error: errText(e) }), 'error');
      }
    },
  };
});

// The tray (Windows) shows the running timer.
useStore.subscribe((s, prev) => {
  if ((s.entries === prev.entries && s.activeTimerId === prev.activeTimerId && s.togglEntries === prev.togglEntries) || !s.platform) return;
  const r = shownRunning(s);
  s.platform.setTimerState(r ? { running: true, description: r.description, startedAt: r.start.getTime(), color: s.settings.projects?.find((p) => p.id === r.projectId)?.color } : { running: false });
});

// Re-apply the dates Planner keeps whenever the planning document changes (another device saved).
useStore.subscribe((s, prev) => {
  if (s.planning !== prev.planning && (s.planning.plans !== prev.planning.plans || s.planning.deadlines !== prev.planning.deadlines)) s.applyPlans();
});

// A source keeps its dates somewhere else now: what was saved the old way no longer lies over its load.
useStore.subscribe((s, prev) => {
  if (s.settings.projects === prev.settings.projects) return;
  const name = (p, src) => `${p.id}|${src.type}|${src.db || src.id}`;
  const choices = (projects) => new Map((projects || []).flatMap((p) => (p.sources || []).map((src) => [name(p, src), dateChoice(src)])));
  const [now, was] = [choices(s.settings.projects), choices(prev.settings.projects)];
  const other = new Set([...now].filter(([id, choice]) => was.has(id) && was.get(id) !== choice).map(([id]) => id));
  if (!other.size) return;
  taskEdits.forget(Object.values(s.tasks).flatMap((x) => x.list).filter((x) => other.has(`${x.projectId}|${x.src}|${x.srcId}`)).map((x) => x.key));
});

// Keep the offline copy up to date with every change, so the app opens offline as it was left.
useStore.subscribe((s, prev) => {
  if (s.ready && CACHED.some((k) => s[k] !== prev[k])) s.saveCacheSoon();
});

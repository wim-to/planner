// The app state and every action (zustand). Data comes from the external services; the store keeps
// a local cache so the app opens and works offline, and writes go to the service of record
// (Notion, Google Calendar, Google Tasks, ClickUp) or to the synced Planner documents. A write that
// gets no answer waits in the outbox (lib/outbox.js) and is sent once the connection is back.
import { backToToday } from "../lib/startView.js";
import { create } from "zustand";
import {
    createGoogle,
    isNetworkError,
    isScopeError,
    toGoogleRaw,
    toGoogleTimes,
    withAccount,
} from "../lib/google.js";
import {
    accountKnown,
    createOutbox,
    isTempId,
    overlay,
    packDates,
    replaceId,
    unpackDates,
} from "../lib/outbox.js";
import {
    createGoogleTasks,
    dueToGoogle,
    taskFromGoogleTasks,
} from "../lib/gtasks.js";
import {
    createNotion,
    dateProps,
    dateValue,
    pageTitle,
    statusInfo,
    taskFromPage,
} from "../lib/notion.js";
import { sourceDateModel, withDateModel } from "../lib/taskDates.js";
import {
    linkedMap,
    missingLinked,
    normalizeFilter,
    notionFacets,
    pageKey,
} from "../lib/facets.js";
import { usersMap } from "../lib/people.js";
import { normalizeDates } from "../lib/taskRange.js";
import {
    createClickUp,
    dueToClickUp,
    taskFromClickUp,
} from "../lib/clickup.js";
import { createSyncDoc, emptyPlanning } from "../lib/syncDoc.js";
import {
    accountConnected,
    acctOf,
    defaultSettings,
    defaultView,
    googleAcctOf,
    newProject,
    normalizeSettings,
    sourceAccount,
    sourceConnected,
    sourceFields,
} from "../lib/settings.js";
import {
    addDays,
    addMinutes,
    dayStart,
    hm,
    isDateOnly,
    loadWindow,
    offsetISO,
    parseAny,
    parseYMD,
    rangeInside,
    viewRange,
    ymd,
} from "../lib/dates.js";
import {
    AHEAD_WEEKS,
    createLoadGuard,
    loadedSpan,
    mergeLoaded,
    nearEdge,
} from "../lib/loadedSpan.js";
import {
    checkMeetingLink,
    dropIntoList,
    linkToMeeting,
    meetingLinkStep,
    meetingTasks,
    slotSequence,
    orderMeeting,
    parseSlot,
    placeInMeeting,
    planRange,
    nearestEventColor,
    taskKey,
    slotAfterLeave,
    slotDescription,
    taskMinutes,
    taskTimes,
    unlinkFromMeeting,
} from "../lib/planning.js";
import {
    currentRunning,
    deleteConfirmKeys,
    editProperties,
    entryFromPage,
    isPageGone,
    mergeRecent,
    pickOpdracht,
    recentQuery,
    reconcileEntries,
    restartDetails,
    roundEntry,
    startProperties,
    stopBlocker,
    stopProperties,
} from "../lib/timeTracking.js";
import { formatTime } from "../lib/format.js";
import {
    extraFieldDefs,
    extraProperties,
    initialExtraValues,
    missingRequired,
    autoFillRelations,
    withProperties,
} from "../lib/extraFields.js";
import {
    createCalsyncClient,
    normalizeCalsync,
    tokenAction,
} from "../lib/calsync.js";
import {
    createGtaskTimesClient,
    deadlineAccess,
    errorKey as gttErrorKey,
    googleOnlyTasks,
    googleTimeWritable,
    planAccess,
    timesIndex,
    withGoogleTime,
} from "../lib/gtasktimes.js";
import { signInReason } from "../lib/pkce.js";
import { createUndo, rsvpAttendees } from "../lib/commands.js";
import { guestsChanged, guestsOf, mergeAttendees } from "../lib/guests.js";
import {
    CONTACTS_TTL_MS,
    createContacts,
    mergeGuestLists,
} from "../lib/contacts.js";
import {
    calendarAcct,
    eventCopyBody,
    mergeAccountCalendars,
    transferMode,
    withBusyTitles,
} from "../lib/calendars.js";
import {
    endSeriesBefore,
    followingSeriesBody,
    hasCount,
    shiftSeriesTimes,
    splitRecurrence,
} from "../lib/recurring.js";
import {
    buildSchedule,
    createNotifier,
    normalizeNotify,
} from "../lib/notify.js";
import { createTimerPush } from "../lib/timerPush.js";
import { launchPanel, waitsForData } from "../lib/launchAction.js";
import {
    createToggl,
    isTogglLimit,
    mapTogglEntries,
    replaceTogglEntry,
    shouldLoad,
    startBillable,
    startProjectId,
    togglEntryBody,
    togglStartBody,
    TOGGL_PROJECTS_MS,
} from "../lib/toggl.js";
import { translate } from "../i18n.js";
import { parseIcs, parseLink } from "../lib/calendarImport.js";
import { POLL_MS, pollTick } from "../lib/poll.js";
import {
    normalizePeriod,
    periodQuery,
    periodRange,
} from "../lib/timePeriod.js";
import { dayOpenTarget, isDetail } from "../lib/dayOpen.js";

let docs = { settings: null, planning: null };
let api = null;
let pollTimer = null;
// Minimized, closed to the tray or a background tab (platform onAway until onFocus).
let away = false;
const undo = createUndo();
let notifier = null;
let timerPush = null;
const notifyTargets = new Map();
// The slices of the state kept in the offline copy (saved a second after they change).
const CACHED = [
    "calendars",
    "tasks",
    "cu",
    "events",
    "entries",
    "recent",
    "togglEntries",
    "schemas",
    "timeStatusType",
];
// Toggl Track: per Toggl account the last load {key, at}, and each workspace's projects {at, list}
// (by "<acct>:<wid>"), against Toggl's hourly limit (lib/toggl.js shouldLoad).
const togglLast = new Map();
const togglProjectsCache = new Map();
const togglBoardLast = new Map();
/** Related pages whose title was asked for (the relation filters), so a slow answer is not asked twice. */
const titlesAsked = new Set();
// The Notion, ClickUp, Google Tasks and Toggl clients per account (spec section 3, "Several
// accounts per connection"): every request of a client carries its account.
const clientCache = new Map();
const FACTORIES = {
    notion: createNotion,
    clickup: createClickUp,
    gtasks: createGoogleTasks,
    toggl: createToggl,
};
const client = (kind, acct) => {
    const key = `${kind}:${acct}`;
    if (!clientCache.has(key))
        clientCache.set(key, FACTORIES[kind](withAccount(api.request, acct)));
    return clientCache.get(key);
};
/** Notion, ClickUp and Toggl: account "0" when none is named. Google Tasks: the main Google account. */
const N = (acct) => client("notion", acct || "0");
const CU = (acct) => client("clickup", acct || "0");
const GT = (acct) => client("gtasks", acct || "main");
// Google Contacts for the guest field: the last load {key, at, busy}; `key` names the Google accounts.
let contactsLoad = null;
const TG = (acct) => client("toggl", acct || "0");
/** The signed-in person of a Notion account (for "assigned to me"), asked once per account and run. */
const notionMeCache = new Map();
const notionMe = (acct) => {
    const key = acct || "0";
    if (!notionMeCache.has(key))
        notionMeCache.set(
            key,
            N(key)
                .me()
                .catch(() => (notionMeCache.delete(key), null)),
        );
    return notionMeCache.get(key);
};
/** The ClickUp user and workspaces of an older cache (one account) as the per-account shape. */
const cuCache = (cu) =>
    cu && typeof cu === "object" && !("user" in cu)
        ? cu
        : cu && cu.user
          ? { 0: cu }
          : {};

const normalizePlanning = (x) => ({
    ...(x && typeof x === "object" ? x : {}),
    plans: { ...(x && x.plans) },
    meetings: { ...(x && x.meetings) },
});
export const sourceId = (project, i) => `${project.id}#${i}`;
const rawErrText = (e) => (e && e.message) || String(e);
const SERVICE_NAMES = ["google", "notion", "clickup", "toggl"];
const DEVICE_KEY = "planner.device";
/** The tabs of the top bar: Kalender, Taken and Tijd. */
export const MAIN_TABS = ["calendar", "tasks", "time"];
// Planning: four weeks at first, four more each time it is scrolled to either end (endless in
// practice: ten years at most, so a stuck observer can't load without end).
const SCHEDULE_DAYS = 28;
const SCHEDULE_MAX_DAYS = 3650;
/** The project of the last timer started on this device (device-only, never synced). */
export const LAST_TIME_PROJECT_KEY = "planner.lastTimeProject";
// The last 'opdracht' picked per task (this device).
const OPDRACHT_KEY = "planner.opdracht";
// Set while signing out of the main account, until its data is gone from this device too.
export const SIGNING_OUT_KEY = "planner.signingOut";
/** The running timer chosen with "Hier verdergaan" when several run (device-only, never synced). */
const ACTIVE_TIMER_KEY = "planner.activeTimer";
// What this device just started or stopped, against Notion's query lag (lib/timeTracking.js reconcileEntries).
const recentlyStarted = new Map();
const recentlyStopped = new Map();
// Options of extra fields (people, relation pages): fetched once per 5 minutes.
const OPTIONS_TTL_MS = 5 * 60000;
const optionCache = new Map();
const CACHE_KEY = "planner.cache";
/** When this device last got an answer from a service (device-only): "Laatst bijgewerkt". */
const LAST_ONLINE_KEY = "planner.lastOnline";
const OPTIONS_KEY = "planner.options";
// The services whose answers tell whether this device is online.
const NET_SERVICES = new Set(["google", "gtasks", "notion", "clickup", "sync"]);
let outbox = null;
// An older load never overwrites a newer one, or what was written here meanwhile (lib/loadedSpan.js).
const eventsGuard = createLoadGuard();
const tasksGuard = createLoadGuard();
// Google Tasks times (lib/gtasktimes.js): Google's tasks indexed for matching, and when they were read.
let gttIndex = null;
/** The answer Google Tasks times gave last (its `tasks`), for the tasks only Google's sync service shows. */
let gttTimes = null;

/** A Google Tasks source's tasks that the Tasks API leaves out (repeating ones), as Planner tasks. */
function googleOnlyOf(list, src, p, plans) {
    if (!gttTimes) return [];
    return googleOnlyTasks(list, gttTimes)
        .map((x) =>
            taskFromGoogleTasks(x, {
                projectId: p.id,
                listId: src.id,
                listName: src.title,
                plans,
            }),
        )
        .map((x) =>
            withGoogleTime(
                withDateModel(x, sourceDateModel(src), plans),
                gttIndex,
            ),
        );
}
let gttAt = 0;
const GTT_EVERY_MS = 5 * 60 * 1000;
let cacheTimer = null;
let reconnecting = false;
let flushRun = null;

function readDevice(storage) {
    const d = storage.get(DEVICE_KEY) || {};
    // tasksHidden / timeHidden: the projects Taken and Tijd leave out (their own filters, this device only).
    const ids = (x) =>
        Array.isArray(x) ? x.filter((v) => typeof v === "string") : [];
    // main: the tab of the top bar (Kalender, Taken, Tijd); timePeriod: the period the Tijd tab shows.
    // Planner always opens on Kalender, on today (Wim, 2026-12-04), whatever was shown when it closed.
    return {
        main: "calendar",
        view: d.view || null,
        dayView: d.dayView === "schedule" ? "schedule" : "day",
        anchor: ymd(new Date()),
        dockOpen: d.dockOpen !== false,
        tasksHidden: ids(d.tasksHidden),
        timeHidden: ids(d.timeHidden),
        timePeriod: normalizePeriod(d.timePeriod),
        tasksFilter: normalizeFilter(d.tasksFilter),
        timeFilter: normalizeFilter(d.timeFilter),
        tasksGroup: d.tasksGroup === "project" ? "project" : "deadline",
        tasksDates: normalizeDates(d.tasksDates),
    };
}

export const useStore = create((set, get) => {
    const t = (key, vars) => translate(get().settings.lang, key, vars);
    // A request that never reached the service gets one translated line instead of the browser's own text ("Failed to fetch").
    const errText = (e) =>
        isNetworkError(e) ? t("error.offline") : rawErrText(e);
    const signInFailedText = (service, error) => {
        const reason = signInReason(error);
        const vars = { service: t(`service.${service}`), reason };
        return reason
            ? t("toast.signInFailedReason", vars)
            : t("toast.signInFailed", vars);
    };
    // Another Google account as main, an extra Google account that is the main account, or an 11th account, gets its own line.
    const signInErrorText = (service, error) => {
        const text = rawErrText(error);
        const other = /OTHER_MAIN_ACCOUNT ([^\s)]+)/.exec(text);
        if (other) return t("account.otherMain", { email: other[1] });
        if (/MAIN_ACCOUNT/.test(text)) return t("account.mainAlready");
        if (/TOO_MANY_ACCOUNTS/.test(text)) return t("account.tooMany");
        return signInFailedText(service, error);
    };
    // A toast with an `action` ({label, run}, for example Retry) stays until it is used or closed.
    const toast = (text, kind = "info", action = null) => {
        const id = Math.random().toString(36).slice(2);
        set((s) => ({ toasts: [...s.toasts, { id, text, kind, action }] }));
        if (!action)
            setTimeout(
                () =>
                    set((s) => ({
                        toasts: s.toasts.filter((x) => x.id !== id),
                    })),
                kind === "error" ? 8000 : 4500,
            );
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
            storage?.set(OPTIONS_KEY, {
                ...(storage.get(OPTIONS_KEY) || {}),
                [key]: list,
            });
            return list;
        } catch (e) {
            const kept =
                isNetworkError(e) && (storage?.get(OPTIONS_KEY) || {})[key];
            if (kept) return kept;
            throw e;
        }
    };
    const saveDevice = () => {
        const s = get();
        s.platform?.storage.set(DEVICE_KEY, {
            main: s.device.main,
            view: s.device.view,
            dayView: s.device.dayView,
            anchor: s.device.anchor,
            dockOpen: s.device.dockOpen,
            tasksHidden: s.device.tasksHidden,
            timeHidden: s.device.timeHidden,
            timePeriod: s.device.timePeriod,
            tasksFilter: s.device.tasksFilter,
            timeFilter: s.device.timeFilter,
            tasksGroup: s.device.tasksGroup,
            tasksDates: s.device.tasksDates,
        });
    };
    // The offline copy: everything needed to open and work without a connection.
    const saveCache = () => {
        clearTimeout(cacheTimer);
        cacheTimer = null;
        const s = get();
        s.platform?.storage.set(
            CACHE_KEY,
            packDates({
                calendars: s.calendars,
                tasks: Object.fromEntries(
                    Object.entries(s.tasks).map(([k, v]) => [
                        k,
                        { list: v.list },
                    ]),
                ),
                cu: s.cu,
                events: s.events,
                loadedRange: s.loadedRange,
                entries: s.entries,
                recent: s.recent.list,
                togglEntries: s.togglEntries,
                schemas: s.schemas,
                timeStatusType: s.timeStatusType,
                // Google's times as read last, so the next start shows Google tasks with their time at once.
                gtaskTimes:
                    s.gtaskTimes && s.gtaskTimes.connected
                        ? {
                              connected: true,
                              email: s.gtaskTimes.email || null,
                              tasks: s.gtaskTimes.tasks || {},
                          }
                        : null,
            }),
        );
    };
    const saveCacheSoon = () => {
        if (!cacheTimer) cacheTimer = setTimeout(saveCache, 1000);
    };
    /** The Notion account of a database in the settings (a task source or time database), else "0". */
    const dbAcct = (dbId) => {
        for (const p of get().settings.projects) {
            if (p.time && p.time.db === dbId) return acctOf(p.time);
            const src = p.sources.find(
                (x) => x.type === "notion" && x.db === dbId,
            );
            if (src) return acctOf(src);
        }
        return "0";
    };
    /** The Notion client of a project's time database. */
    const timeN = (projectOrId) => {
        const p =
            typeof projectOrId === "string"
                ? get().settings.projects.find((x) => x.id === projectOrId)
                : projectOrId;
        return N(acctOf(p && p.time));
    };
    const patchTask = (key, changes) => {
        tasksGuard.wrote();
        set((s) => {
            const tasks = {};
            for (const [sid, v] of Object.entries(s.tasks))
                tasks[sid] = {
                    ...v,
                    list: v.list.map((x) =>
                        x.key === key ? { ...x, ...changes } : x,
                    ),
                };
            return { tasks };
        });
    };
    const allTasks = () => Object.values(get().tasks).flatMap((v) => v.list);
    /** A task's plan in Planner's synced plans document (sources without a planning date of their own). */
    const planInPlanner = (id, ps, pe) => {
        const planning = structuredClone(get().planning);
        planning.plans[id] = { ps, pe: pe || null };
        set({ planning });
        docs.planning.change(planning);
    };
    const findTask = (key) => allTasks().find((x) => x.key === key) || null;
    const shownRange = () => {
        const s = get();
        const view =
            s.device.view || defaultView(s.settings.view, window.innerWidth);
        const r = viewRange(
            view,
            parseYMD(s.device.anchor),
            s.settings.weekStart,
        );
        // Planning scrolls on without end: it shows (and loads) as many days as scrolled to.
        return view === "schedule"
            ? { ...r, end: addDays(r.start, s.scheduleLen) }
            : r;
    };
    // For the outbox: the item as this device has it (raw, for the answer to a queued change) and its name.
    const currentRaw = (service, id) => {
        if (!id) return null;
        if (service === "google") {
            const ev = get().events.find((x) => x.id === id);
            return ev ? toGoogleRaw(ev) : null;
        }
        if (service === "notion") {
            const task = allTasks().find(
                (x) => x.src === "notion" && x.id === id,
            );
            return task
                ? { id, url: task.url, properties: task.properties }
                : null;
        }
        return null;
    };
    const labelOf = (service, req, id) => {
        const body = req.body || {};
        if (service === "google")
            return (
                (id && get().events.find((x) => x.id === id)?.title) ||
                body.summary ||
                ""
            );
        const task = id && allTasks().find((x) => x.id === id);
        if (task) return task.title;
        const entry =
            id &&
            [...get().entries, ...get().recent.list].find((x) => x.id === id);
        if (entry)
            return (
                entry.description ||
                formatTime(entry.start, get().settings.timeFormat)
            );
        if (service === "notion") {
            const title = Object.values(body.properties || {}).find(
                (v) => v && Array.isArray(v.title),
            );
            return title
                ? title.title.map((r) => r.text?.content || "").join("")
                : "";
        }
        return body.name || body.title || "";
    };
    // Loaded items keep the local version while a write for them waits in the outbox.
    const withQueued = (service, loaded, local) =>
        outbox ? overlay(loaded, local, outbox.targets(service)) : loaded;

    // Everything loads for the whole month(s) around what is shown (see loadWindow); `ahead` reaches
    // a few weeks further either way, for the weeks the next steps go to.
    const range = (ahead = false) => {
        const r = shownRange();
        const days = 7 * AHEAD_WEEKS;
        return loadWindow(
            ahead
                ? { start: addDays(r.start, -days), end: addDays(r.end, days) }
                : r,
            get().settings.weekStart,
        );
    };
    // What a load keeps from before next to the stretch it loaded (lib/loadedSpan.js); `fresh` keeps nothing.
    const spanAfter = (from, to, fresh) =>
        fresh ? { from, to } : loadedSpan(get().loadedRange, from, to);
    let prefetching = false;
    // A view or date change loads only when the shown days are not loaded yet; close to the edge of
    // what is loaded, the weeks beyond are loaded meanwhile.
    const loadShown = () => {
        if (rangeInside(shownRange(), get().loadedRange)) {
            if (!prefetching && nearEdge(shownRange(), get().loadedRange)) {
                prefetching = true;
                Promise.all([
                    get().loadEvents({ quiet: true, ahead: true }),
                    get().loadTime({ ahead: true }),
                ]).finally(() => (prefetching = false));
            }
            return;
        }
        get().loadEvents();
        get().loadTime();
    };

    return {
        platform: null,
        ready: false,
        settings: defaultSettings(),
        planning: emptyPlanning(),
        syncStatus: "saved",
        device: {
            main: "calendar",
            view: null,
            anchor: ymd(new Date()),
            dockOpen: true,
            tasksHidden: [],
            timeHidden: [],
            timePeriod: { kind: "week" },
            tasksFilter: {},
            timeFilter: {},
            tasksGroup: "deadline",
            tasksDates: normalizeDates(null),
        },
        accounts: {
            google: { connected: false },
            notion: { connected: false },
            clickup: { connected: false },
            toggl: { connected: false },
            list: { google: [], notion: [], clickup: [], toggl: [] },
        },
        signingIn: null,
        calendars: [],
        calError: null,
        events: [],
        eventErrors: {},
        loadingEvents: false,
        // The range of the last event load; planned tasks of a day wait for it (planning.js eventsLoadedOn).
        loadedRange: null,
        // Google Contacts as guest suggestions (lib/contacts.js), every Google account together. Kept
        // in memory only, never in the offline copy. `reauth`: the main sign-in lacks the contacts scopes.
        contacts: { list: [], reauth: false },
        /** Google Tasks times: the server's answer ({connected, email, tasks}), null before the first read. */
        gtaskTimes: null,
        tasks: {},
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
        timeBoard: { key: null, entries: [], loading: false, errors: {} },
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
        /** Days the Planning list shows from the chosen day; grows as it is scrolled (moreSchedule). */
        scheduleLen: SCHEDULE_DAYS,
        /** The view and day a clicked day was opened from, for Back (lib/dayOpen.js); null when none. */
        backTo: null,
        confirm: null,
        toasts: [],
        updateReady: null,
        now: Date.now(),
        // Offline (spec section 6): whether the last request got an answer, when one last did, and how
        // many writes wait in the outbox.
        online: true,
        lastOnline: null,
        pending: 0,
        toast,

        /** Every answer (or none) of a service: online state; back online sends the waiting writes and refreshes. */
        netResult(ok) {
            if (!ok) {
                if (get().online) set({ online: false });
                return;
            }
            const at = Date.now();
            if (!get().lastOnline || at - get().lastOnline > 30000)
                get().platform?.storage.set(LAST_ONLINE_KEY, at);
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
            if (!flushRun)
                flushRun = get()
                    .reportFlush()
                    .finally(() => (flushRun = null));
            return flushRun;
        },
        async reportFlush() {
            const r = await outbox.flush();
            const name = (x) => x.label || t("event.untitled");
            if (r.sent)
                toast(
                    r.sent === 1
                        ? t("offline.synced1")
                        : t("offline.synced", { n: r.sent }),
                );
            for (const c of r.conflicts)
                toast(t("offline.conflict", { title: name(c) }), "error");
            for (const g of r.gone)
                toast(t("offline.gone", { title: name(g) }), "error");
            for (const f of r.failed)
                toast(
                    t("offline.refused", {
                        title: name(f),
                        error: f.accountGone ? t("account.gone") : f.error,
                    }),
                    "error",
                );
            return r;
        },
        /** An item made offline got its real id: use it everywhere this device keeps the temporary one. */
        remapId(temp, real) {
            const s = get();
            const wasActive = s.activeTimerId === temp;
            set({
                events: replaceId(s.events, temp, real),
                tasks: replaceId(s.tasks, temp, real),
                entries: replaceId(s.entries, temp, real),
                recent: replaceId(s.recent, temp, real),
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
                set({ planning });
                docs.planning.change(planning);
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
            gttTimes =
                cache.gtaskTimes && cache.gtaskTimes.connected
                    ? cache.gtaskTimes.tasks || {}
                    : null;
            gttIndex = gttTimes ? timesIndex(gttTimes) : null;
            gttAt = 0;
            set({
                gtaskTimes: gttTimes ? cache.gtaskTimes : null,
                platform,
                device,
                activeTimerId: platform.storage.get(ACTIVE_TIMER_KEY) || null,
                calendars: cache.calendars || [],
                tasks: Object.fromEntries(
                    Object.entries(cache.tasks || {}).map(([k, v]) => [
                        k,
                        { list: v.list || [], error: null, loading: false },
                    ]),
                ),
                cu: cuCache(cache.cu),
                events: cache.events || [],
                loadedRange: cache.loadedRange || null,
                entries: cache.entries || [],
                recent: {
                    list: cache.recent || [],
                    loading: false,
                    error: null,
                },
                togglEntries: cache.togglEntries || [],
                schemas: cache.schemas || {},
                timeStatusType: cache.timeStatusType || {},
                lastOnline: platform.storage.get(LAST_ONLINE_KEY) || null,
            });
            // Every request goes through here: answers tell whether this device is online, and writes
            // that get no answer wait in the outbox (the request keeps its account, req.acct).
            const send = async (service, req) => {
                const res = await platform.request(service, req);
                if (NET_SERVICES.has(service))
                    get().netResult(res.status !== 0);
                return res;
            };
            outbox = createOutbox({
                storage: platform.storage,
                send,
                current: (service, d) => currentRaw(service, d.target),
                label: (service, req, d) => labelOf(service, req, d.target),
                onChange: (pending) => set({ pending }),
                onRemap: (temp, real) => get().remapId(temp, real),
                accountExists: (service, acct) =>
                    accountKnown(get().accounts, service, acct),
            });
            set({ pending: outbox.count() });
            const request = outbox.request;
            // Every event call goes with the account of its calendar (the main account when unknown).
            const google = createGoogle(request, {
                acctOf: (calId) => {
                    const a = calendarAcct(get().calendars, calId);
                    return a === "main" ? undefined : a;
                },
            });
            // An event load that started before a write may miss it: every write counts for eventsGuard.
            const writing =
                (fn) =>
                async (...args) => {
                    try {
                        return await fn(...args);
                    } finally {
                        eventsGuard.wrote();
                    }
                };
            api = {
                request,
                google: {
                    ...google,
                    insert: writing(google.insert),
                    patch: writing(google.patch),
                    remove: writing(google.remove),
                    move: writing(google.move),
                },
                calsync: createCalsyncClient(request),
                gtasktimes: createGtaskTimesClient(request),
            };
            // Timer notifications on the phones: tied to the Google sign-in, which settings sync uses too.
            timerPush = createTimerPush({
                send: (body) =>
                    platform.request("push", {
                        method: "POST",
                        path: "timer",
                        body,
                    }),
                enabled: () => get().accounts.google.connected,
            });
            const docOpts = (name, kind, initial, normalize, key) => ({
                name,
                kind,
                initial,
                normalize,
                storage: platform.storage,
                request: (method, body) =>
                    send("sync", {
                        method,
                        path: name,
                        ...(body ? { body } : {}),
                    }),
                onData: (data) => {
                    set({ [key]: data });
                    if (key === "settings") platform.setTheme(data.theme);
                },
                onStatus: (syncStatus) => set({ syncStatus }),
            });
            docs.settings = createSyncDoc(
                docOpts(
                    "settings",
                    "settings",
                    defaultSettings(),
                    normalizeSettings,
                    "settings",
                ),
            );
            docs.planning = createSyncDoc(
                docOpts(
                    "planning",
                    "planning",
                    emptyPlanning(),
                    normalizePlanning,
                    "planning",
                ),
            );
            set({
                settings: docs.settings.get(),
                planning: docs.planning.get(),
            });
            platform.setTheme(get().settings.theme);

            // A sign-out that was cut short (the window closed in between) is finished first.
            if (platform.storage.get(SIGNING_OUT_KEY))
                await get().signOut("google");
            // Nobody signed in and no sign-in to renew: whatever is still loaded here belongs to no one.
            const before = await platform.accounts();
            if (!before.google.connected && !before.google.expired)
                get().forgetLoaded();
            const signIn = await platform.completeSignIn();
            if (signIn && signIn.error)
                toast(signInErrorText(signIn.service, signIn.error), "error");
            else if (signIn) get().claimDevice(signIn.owner);
            set({ accounts: await platform.accounts() });
            platform.onAuthChanged(async (change) => {
                const accounts = await platform.accounts();
                set({ accounts });
                if (
                    change &&
                    change.reason === "expired" &&
                    SERVICE_NAMES.includes(change.service)
                )
                    toast(
                        t("toast.expired", {
                            service: t(`service.${change.service}`),
                        }),
                        "error",
                    );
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
                    get().setMain("calendar");
                    get().setAnchor(new Date());
                }
                awayAt = null;
                away = false;
                get().refreshAll({ quiet: true });
            });
            if (typeof window !== "undefined") {
                window.addEventListener("online", () =>
                    get().refreshAll({ quiet: true }),
                );
                window.addEventListener("offline", () =>
                    set({ online: false }),
                );
            }
            // The tray menu and the taskbar's jump list (also when Planner was started from it).
            const windowAction = (action) => {
                const running = get().running();
                // A stop that needs input (required fields) opens the stop dialog in the window.
                if (action === "stop" && running) get().stopTimer(running);
                const panel = launchPanel(action);
                if (panel) set({ panel });
                if (action === "tasks") get().setMain("tasks");
            };
            platform.onTrayAction(windowAction);
            // Started from the jump list: forms open at once, a stop waits until the timer is loaded.
            const launched = await platform.launchAction?.().catch(() => null);
            if (launched && !waitsForData(launched)) windowAction(launched);
            platform.onUpdateReady((version) => set({ updateReady: version }));
            platform.onMiniChanged((mini) => set({ mini: mini === true }));
            platform.getMini().then(
                (mini) => set({ mini: mini === true }),
                () => {},
            );
            platform.updateReady().then(
                (version) => version && set({ updateReady: version }),
                () => {},
            );
            set({ ready: true });
            if (get().accounts.google.connected) await get().afterGoogle();
            if (launched && waitsForData(launched)) windowAction(launched);
            // An .ics file or webcal link Planner was opened with (Windows), now and later.
            const takeOpened = () =>
                platform.takeCalendarOpen().then(
                    (items) =>
                        (items || []).forEach((item) =>
                            get().openCalendar(item),
                        ),
                    () => {},
                );
            platform.onCalendarPending(takeOpened);
            takeOpened();
            clearInterval(pollTimer);
            // In sight everything each minute; out of sight the calendars every few minutes (lib/poll.js).
            let lastPollAt = null;
            pollTimer = setInterval(() => {
                const tick = pollTick({
                    away,
                    lastAt: lastPollAt,
                    now: Date.now(),
                });
                if (!tick.run) return;
                lastPollAt = Date.now();
                get().poll();
                if (tick.tasks && get().accounts.google.connected)
                    get().loadTasks({ quiet: true });
            }, POLL_MS);
            setInterval(() => set({ now: Date.now() }), 15000);
        },

        /** Every other account follows the main Google account: take them from the Planner server. */
        async syncAccounts() {
            const googleIds = (a) =>
                (a.list?.google || [])
                    .filter((x) => !x.expired)
                    .map((x) => x.acct)
                    .join(",");
            const before = googleIds(get().accounts);
            const accounts = await get().platform.syncAccounts();
            set({ accounts });
            // An extra Google account connected or disconnected on another device: its calendars come or go.
            if (
                get().ready &&
                accounts.google.connected &&
                googleIds(accounts) !== before &&
                get().calendars.length
            )
                await get().loadCalendars();
        },

        async afterGoogle() {
            await Promise.all([
                docs.settings.pull(),
                docs.planning.pull(),
                get().syncAccounts(),
            ]);
            await get().loadCalendars();
            await get().refreshAll();
        },

        async poll({ fresh = false } = {}) {
            if (!get().accounts.google.connected) return;
            await get().flushOutbox();
            await Promise.all([docs.settings.pull(), docs.planning.pull()]);
            await Promise.all([
                get().loadTime({ fresh }),
                get().loadRecent(),
                get().loadEvents({ quiet: true, fresh }),
            ]);
            get().scheduleNotifications();
        },
        /** The refresh button: the sign-ins from the server again, then calendars, events, tasks, time entries and Recent. */
        async refreshNow() {
            if (!get().accounts.google.connected) return;
            await get().syncAccounts();
            await get().loadCalendars();
            await Promise.all([
                get().poll({ fresh: true }),
                get().loadTasks(),
                get().loadToggl({ force: true }),
            ]);
        },

        async refreshAll({ quiet = false } = {}) {
            if (!get().accounts.google.connected) return;
            await get().flushOutbox();
            if (quiet)
                await Promise.all([
                    docs.settings.pull(),
                    docs.planning.pull(),
                    get().syncAccounts(),
                ]);
            // The calendar list too: a colour or name changed in Google shows without a restart.
            await get().loadCalendars();
            await Promise.all([
                get().loadEvents({ quiet, fresh: true }),
                get().loadTasks(),
                get().loadTime({ fresh: true }),
                get().loadRecent(),
            ]);
            await get().reconcileMeetings();
            get().scheduleNotifications();
        },

        // Accounts.
        /**
         * Signs in: `signIn('google')` is the main account; `signIn(service, {add: true})` adds an
         * account (an extra Google account, or another Notion or ClickUp account).
         */
        async signIn(service, { add = false } = {}) {
            const { platform } = get();
            const main = service === "google" && !add;
            set({ signingIn: service });
            try {
                const signed = await platform.signIn(
                    service,
                    main ? undefined : { add: true },
                );
                if (main) get().claimDevice(signed && signed.owner);
                set({ accounts: await platform.accounts() });
                if (main) await get().afterGoogle();
                else if (service === "google") {
                    await get().loadCalendars();
                    await Promise.all([
                        get().loadEvents({ quiet: true }),
                        get().loadTasks(),
                    ]);
                } else await Promise.all([get().loadTasks(), get().loadTime()]);
            } catch (e) {
                if (!/CANCELLED/.test(errText(e)))
                    toast(signInErrorText(service, e), "error");
            } finally {
                set({ signingIn: null });
            }
        },
        /** Toggl Track: adds a Toggl account with the API token the user typed. Returns true when connected. */
        async connectToggl(key) {
            set({ signingIn: "toggl" });
            try {
                await get().platform.connectKey("toggl", key);
                set({ accounts: await get().platform.accounts() });
                get().loadToggl({ force: true });
                return true;
            } catch (e) {
                toast(
                    /KEY_REFUSED/.test(errText(e))
                        ? t("toggl.keyRefused")
                        : signInErrorText("toggl", e),
                    "error",
                );
                return false;
            } finally {
                set({ signingIn: null });
            }
        },
        cancelSignIn: () => get().platform.cancelSignIn(),
        /**
         * `signOut('google')`: out of the main account (this device). `signOut(service, acct)`:
         * disconnects that account on every device; what was loaded with it is cleared here.
         */
        async signOut(service, acct) {
            const main =
                service === "google" && (acct == null || acct === "main");
            // Changes of the last second still go to the account they were made with.
            if (main)
                await Promise.all([
                    docs.settings.flush(),
                    docs.planning.flush(),
                ]).catch(() => {});
            // Marked until the data is gone too, so a sign-out that is cut short is finished at the next start.
            if (main) get().platform.storage.set(SIGNING_OUT_KEY, true);
            await get().platform.signOut(service, main ? undefined : acct);
            const accounts = await get().platform.accounts();
            set({ accounts });
            if (service === "google") {
                contactsLoad = null;
                set({ contacts: { list: [], reauth: false } });
            }
            if (main || service === "toggl") {
                togglLast.clear();
                set((s) => ({
                    togglEntries: main
                        ? []
                        : s.togglEntries.filter((e) => e.acct !== acct),
                    togglErrors: {},
                }));
            }
            if (main) {
                get().forgetAccountData();
                get().platform.storage.set(SIGNING_OUT_KEY, null);
                return;
            }
            // Tasks of the sources that used the account that is gone now.
            set((s) => ({
                tasks: Object.fromEntries(
                    Object.entries(s.tasks).filter(([sid]) => {
                        const src = get().sourceOf(sid);
                        return (
                            !src ||
                            sourceAccount(src) !== service ||
                            sourceConnected(accounts, src)
                        );
                    }),
                ),
            }));
            if (service === "google") {
                await get().loadCalendars();
                await get().loadEvents({ quiet: true });
            }
            if (service === "notion") await get().loadTime();
            saveCache();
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
            set({ settings, planning, syncStatus: "saved" });
            platform.setTheme(settings.theme);
            get().forgetLoaded();
            for (const key of [LAST_TIME_PROJECT_KEY, OPDRACHT_KEY])
                platform.storage.set(key, null);
            set((s) => ({
                device: {
                    ...s.device,
                    tasksHidden: [],
                    timeHidden: [],
                    tasksFilter: normalizeFilter(null),
                    timeFilter: normalizeFilter(null),
                },
            }));
            saveDevice();
        },
        /**
         * A main Google sign-in takes over this device (`owner` from the sign-in, see `mainOwner`):
         * a first sign-in after a sign-out drops what is still loaded, a renewed sign-in that is not
         * known to be the same account drops everything, and the same account keeps what is here.
         */
        claimDevice(owner) {
            if (owner === "new") get().forgetLoaded();
            else if (owner === "unknown") get().forgetAccountData();
        },
        /** Drops what was loaded with the accounts: the offline copy, the writes that waited and what is in memory. */
        forgetLoaded() {
            const { platform } = get();
            clearTimeout(cacheTimer);
            cacheTimer = null;
            outbox.clear();
            for (const key of [CACHE_KEY, OPTIONS_KEY, ACTIVE_TIMER_KEY])
                platform.storage.set(key, null);
            clientCache.clear();
            notionMeCache.clear();
            optionCache.clear();
            togglProjectsCache.clear();
            togglBoardLast.clear();
            recentlyStarted.clear();
            recentlyStopped.clear();
            eventsGuard.wrote();
            tasksGuard.wrote();
            gttIndex = null;
            gttTimes = null;
            gttAt = 0;
            set({
                gtaskTimes: null,
                calendars: [],
                calError: null,
                events: [],
                eventErrors: {},
                loadedRange: null,
                tasks: {},
                schemas: {},
                cu: {},
                entries: [],
                timeErrors: {},
                timeStatusType: {},
                recent: { list: [], loading: false, error: null },
                timeBoard: {
                    key: null,
                    entries: [],
                    loading: false,
                    errors: {},
                },
                linkedTasks: {},
                pageTitles: {},
                notionPeople: {},
                activeTimerId: null,
                panel: null,
                undoEntry: null,
            });
        },
        sourceOf(sid) {
            const [pid, i] = sid.split("#");
            const p = get().settings.projects.find((x) => x.id === pid);
            return p ? p.sources[Number(i)] : null;
        },

        // Settings.
        updateSettings(fn) {
            const before = get().settings;
            const next = normalizeSettings(fn(structuredClone(before)));
            set({ settings: next });
            docs.settings.change(next);
            if (next.theme !== before.theme)
                get().platform.setTheme(next.theme);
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
            // A view chosen by hand: Back no longer returns, and Dag or Planning is where clicked days open.
            set((s) => ({
                device: {
                    ...s.device,
                    view,
                    ...(isDetail(view) ? { dayView: view } : {}),
                },
                scheduleLen: SCHEDULE_DAYS,
                backTo: null,
            }));
            saveDevice();
            loadShown();
        },
        /** A day clicked in another view: Dag or Planning (lib/dayOpen.js); Back returns ([back]). */
        openDay(date) {
            const s = get();
            const from =
                s.device.view ||
                defaultView(s.settings.view, window.innerWidth);
            const view = dayOpenTarget(from, s.device.dayView);
            const backTo =
                from !== view
                    ? { view: from, anchor: s.device.anchor }
                    : s.backTo;
            set((st) => ({
                device: { ...st.device, view, anchor: ymd(date) },
                scheduleLen: SCHEDULE_DAYS,
                backTo,
            }));
            saveDevice();
            loadShown();
        },
        /** Back after a clicked day: the view and day it was opened from; false when there is none. */
        back() {
            const to = get().backTo;
            if (!to) return false;
            set((s) => ({
                device: { ...s.device, view: to.view, anchor: to.anchor },
                scheduleLen: SCHEDULE_DAYS,
                backTo: null,
            }));
            saveDevice();
            loadShown();
            return true;
        },
        setAnchor(date) {
            set((s) => ({
                device: { ...s.device, anchor: ymd(date) },
                scheduleLen: SCHEDULE_DAYS,
            }));
            saveDevice();
            loadShown();
        },
        setDevice(patch) {
            set((s) => ({ device: { ...s.device, ...patch } }));
            saveDevice();
        },
        range,
        saveCacheSoon,
        /** Planning scrolled near its top: four weeks earlier, the list keeps its place (Calendar.jsx). */
        earlierSchedule() {
            if (
                get().scheduleLen >= SCHEDULE_MAX_DAYS ||
                !rangeInside(shownRange(), get().loadedRange)
            )
                return false;
            set((s) => ({
                device: {
                    ...s.device,
                    anchor: ymd(
                        addDays(parseYMD(s.device.anchor), -SCHEDULE_DAYS),
                    ),
                },
                scheduleLen: s.scheduleLen + SCHEDULE_DAYS,
            }));
            saveDevice();
            loadShown();
            return true;
        },
        /**
         * Planning scrolled near its end: four more weeks, loaded through the normal range loading. Only
         * once the days shown so far are loaded, and at most ten years in all.
         */
        moreSchedule() {
            if (
                get().scheduleLen >= SCHEDULE_MAX_DAYS ||
                !rangeInside(shownRange(), get().loadedRange)
            )
                return;
            set((s) => ({
                scheduleLen: Math.min(
                    SCHEDULE_MAX_DAYS,
                    s.scheduleLen + SCHEDULE_DAYS,
                ),
            }));
            loadShown();
        },
        toggleMonth: () => set((s) => ({ monthOpen: !s.monthOpen })),
        openPanel: (panel) => set({ panel }),
        closePanel: () => set({ panel: null }),
        ask: (confirm) =>
            new Promise((resolve) => set({ confirm: { ...confirm, resolve } })),
        answer(value) {
            const c = get().confirm;
            set({ confirm: null });
            if (c) c.resolve(value);
        },

        // Calendars and events.
        /**
         * Every Google account's calendar list (the main account first): a calendar is read and written
         * with the first account that lists it. An extra account that fails keeps its calendars.
         */
        async loadCalendars() {
            const extra = (get().accounts.list?.google || []).filter(
                (a) => !a.main && !a.expired,
            );
            const before = get().calendars;
            const [mainResult, ...extraResults] = await Promise.all(
                [undefined, ...extra.map((a) => a.acct)].map((acct) =>
                    api.google.calendars(acct).then(
                        (calendars) => ({ calendars }),
                        (error) => ({ error }),
                    ),
                ),
            );
            if (mainResult.error) {
                set({ calError: errText(mainResult.error) });
                return;
            }
            const lists = [
                { acct: "main", calendars: mainResult.calendars },
                ...extra.map((a, i) => ({
                    acct: a.acct,
                    calendars: extraResults[i].error
                        ? before.filter((c) => c.acct === a.acct)
                        : extraResults[i].calendars,
                })),
            ];
            set({ calendars: mergeAccountCalendars(lists), calError: null });
            saveCache();
        },
        calOn(id) {
            const c = get().settings.cal[id];
            return c ? c.on !== false : true;
        },
        calColor(id) {
            const c = get().settings.cal[id];
            return (
                (c && c.color) ||
                (get().calendars.find((x) => x.id === id) || {}).color ||
                "#2D7FF9"
            );
        },
        /** Events of the stretch around what is shown; the weeks loaded before stay next to it unless `fresh`. */
        async loadEvents({ quiet = false, ahead = false, fresh = false } = {}) {
            const { calendars, settings } = get();
            // No calendars to wait for (the list failed to load): show the planned tasks anyway.
            if (!calendars.length) {
                if (get().calError)
                    set({
                        loadedRange: {
                            from: new Date(-8.64e15),
                            to: new Date(8.64e15),
                        },
                    });
                return;
            }
            const r = range(ahead);
            const from = addDays(r.start, -1);
            const to = addDays(r.end, 1);
            if (!quiet) set({ loadingEvents: true });
            const ticket = eventsGuard.begin();
            const wanted = calendars.filter(
                (c) => get().calOn(c.id) || c.id === settings.slotCal,
            );
            const results = await Promise.all(
                wanted.map((c) =>
                    api.google.events(c.id, from, to).then(
                        (list) => ({ id: c.id, list }),
                        (e) => ({ id: c.id, error: errText(e) }),
                    ),
                ),
            );
            const verdict = eventsGuard.verdict(ticket);
            // A newer load answers instead; after a write here, this answer may miss it: load once more.
            if (verdict === "superseded") return;
            if (verdict === "outdated")
                return get().loadEvents({ quiet, ahead, fresh });
            const events = [];
            const eventErrors = {};
            for (const res of results) {
                if (res.error) {
                    eventErrors[res.id] = res.error;
                    events.push(
                        ...get().events.filter((ev) => ev.calId === res.id),
                    );
                } else events.push(...res.list);
            }
            const span = spanAfter(from, to, fresh);
            const all = mergeLoaded(
                get().events,
                withBusyTitles(events, calendars, t("event.busy")),
                from,
                to,
                span,
                { key: (e) => `${e.calId}|${e.id}` },
            );
            set({
                events: withQueued("google", all, get().events),
                eventErrors,
                loadingEvents: false,
                loadedRange: span,
            });
        },

        eventWrite: async (fn) => {
            try {
                return await fn();
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                await get().loadEvents({ quiet: true });
                return null;
            }
        },

        /** A new event; with `guests`, Google emails them an invitation only when `sendUpdates` is 'all'. */
        async createEvent({
            calId,
            title,
            start,
            end,
            allDay = false,
            transparency,
            description,
            location,
            recurrence,
            guests,
            colorId,
            sendUpdates = "none",
        }) {
            return get().eventWrite(async () => {
                const attendees =
                    guests && guests.length
                        ? { attendees: mergeAttendees([], guests) }
                        : {};
                const extra = {
                    ...(location ? { location } : {}),
                    ...(recurrence && recurrence.length ? { recurrence } : {}),
                };
                const ev = await api.google.insert(
                    calId,
                    {
                        summary: title,
                        ...toGoogleTimes(start, end, allDay),
                        ...(transparency ? { transparency } : {}),
                        ...(description ? { description } : {}),
                        ...(colorId ? { colorId } : {}),
                        ...attendees,
                        ...extra,
                    },
                    sendUpdates,
                );
                set((s) => ({ events: [...s.events, ev] }));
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
            const link = item.kind === "link" ? parseLink(item.url) : null;
            if (item.kind === "link" && !link) return false;
            if (link && link.kind === "subscribe") {
                get().platform.openExternal(link.url);
                return true;
            }
            if (link && link.kind === "existing")
                return get().openEventById(link.eventId, link.calendarId);
            const events = link ? link.events : parseIcs(item.text);
            if (!events.length) {
                toast(t("import.none"), "error");
                return false;
            }
            set({
                panel:
                    events.length === 1
                        ? {
                              type: "new",
                              kind: "event",
                              prefill: events[0],
                              seq: Date.now(),
                          }
                        : { type: "import", events, seq: Date.now() },
            });
            return true;
        },

        /** Opens a Google Calendar event by its id: loaded, or read from its calendar (or each primary calendar). */
        async openEventById(eventId, calendarId) {
            const { events, calendars } = get();
            const loaded =
                events.find(
                    (e) =>
                        e.id === eventId &&
                        (!calendarId || e.calId === calendarId),
                ) || events.find((e) => e.id === eventId);
            if (loaded) {
                set({
                    panel: {
                        type: "event",
                        calId: loaded.calId,
                        id: loaded.id,
                    },
                });
                return true;
            }
            const tryCals = [
                ...new Set(
                    [
                        calendarId,
                        ...calendars.filter((c) => c.primary).map((c) => c.id),
                    ].filter((id) => id && calendars.some((c) => c.id === id)),
                ),
            ];
            for (const calId of tryCals) {
                const ev = await api.google
                    .event(calId, eventId)
                    .catch(() => null);
                if (ev) {
                    set((s) => ({
                        events: s.events.some(
                            (x) => x.calId === ev.calId && x.id === ev.id,
                        )
                            ? s.events
                            : [...s.events, ev],
                        panel: { type: "event", calId: ev.calId, id: ev.id },
                    }));
                    return true;
                }
            }
            toast(t("import.notFound"), "error");
            return false;
        },

        /** Adds the chosen events of a calendar file to one calendar, without guests. */
        async addImported(calId, events) {
            let made = 0;
            for (const ev of events) {
                if (
                    await get().createEvent({
                        calId,
                        title: ev.title || t("event.untitled"),
                        start: ev.start,
                        end: ev.end,
                        allDay: ev.allDay,
                        description: ev.description || undefined,
                        location: ev.location || undefined,
                        recurrence: ev.recurrence,
                    })
                )
                    made += 1;
            }
            if (made) toast(t("import.added", { n: made }));
            return made === events.length;
        },

        /** For a repeating event: 'this' | 'following' | 'all', or null when cancelled. */
        askScope(ev, verb) {
            if (!ev.recurringEventId) return Promise.resolve("this");
            return get().ask({
                title: t(`recurring.${verb}Title`),
                options: [
                    {
                        value: "this",
                        label: t("recurring.this"),
                        primary: true,
                    },
                    { value: "following", label: t("recurring.following") },
                    { value: "all", label: t("recurring.all") },
                ],
                cancel: true,
            });
        },

        /** Asks whether Google should email the guests about a new or changed guest list: 'all', 'none' or null (cancel). */
        askInvite(isNew) {
            return get().ask({
                title: t("invite.title"),
                body: t(isNew ? "invite.bodyNew" : "invite.bodyChanged"),
                options: [
                    { value: "all", label: t("notify.yes"), primary: true },
                    { value: "none", label: t("notify.no") },
                ],
                cancel: true,
            });
        },

        /** Your own addresses (never added as a guest): the primary calendar of that Google account and the given one. */
        ownAddresses(calId) {
            const { calendars } = get();
            const acct = calendarAcct(calendars, calId);
            const primary = calendars.find(
                (c) => c.primary && (c.acct || "main") === acct,
            );
            return [primary && primary.id, calId].filter(
                (x) => x && x.includes("@"),
            );
        },

        /** Saves an event change; for an event with guests, asks whether to notify them first. */
        async saveEvent(ev, changes) {
            const scope = changes.noUndo
                ? "this"
                : await get().askScope(ev, "edit");
            if (!scope) return null;
            let sendUpdates = "none";
            const newGuests =
                changes.guests &&
                guestsChanged(guestsOf(ev.rawAttendees), changes.guests)
                    ? changes.guests
                    : null;
            if (newGuests) {
                const choice = await get().askInvite(false);
                if (!choice) return null;
                sendUpdates = choice;
            } else if (ev.hasGuests) {
                const choice = await get().ask({
                    title: t("notify.title"),
                    body: t("notify.body"),
                    options: [
                        { value: "none", label: t("notify.no"), primary: true },
                        { value: "all", label: t("notify.yes") },
                    ],
                    cancel: true,
                });
                if (!choice) return null;
                sendUpdates = choice;
            }
            return get().eventWrite(async () => {
                const body = {};
                if (changes.title !== undefined) body.summary = changes.title;
                if (changes.description !== undefined)
                    body.description = changes.description;
                if (changes.transparency !== undefined)
                    body.transparency = changes.transparency;
                const allDay = changes.allDay ?? ev.allDay;
                if (changes.start)
                    Object.assign(
                        body,
                        toGoogleTimes(changes.start, changes.end, allDay),
                    );
                if (newGuests && scope === "this")
                    body.attendees = mergeAttendees(ev.rawAttendees, newGuests);
                if (scope !== "this") {
                    const series = await api.google.event(
                        ev.calId,
                        ev.recurringEventId,
                    );
                    if (!series) throw new Error(t("recurring.seriesGone"));
                    const attendees = newGuests
                        ? mergeAttendees(series.rawAttendees, newGuests)
                        : null;
                    if (scope === "all") {
                        if (attendees) body.attendees = attendees;
                        if (changes.start) {
                            const shifted = shiftSeriesTimes(
                                series,
                                ev,
                                changes.start,
                                changes.end,
                            );
                            Object.assign(
                                body,
                                toGoogleTimes(
                                    shifted.start,
                                    shifted.end,
                                    allDay,
                                ),
                            );
                        }
                        await api.google.patch(
                            ev.calId,
                            series.id,
                            body,
                            sendUpdates,
                        );
                    } else {
                        // Where the instance stood in the series, also when it was moved on its own before.
                        const splitAt = ev.originalStart || ev.start;
                        const instances = hasCount(series.recurrence)
                            ? await api.google.instances(ev.calId, series.id)
                            : null;
                        const recurrence = splitRecurrence(
                            series,
                            splitAt,
                            instances,
                        );
                        // The new series first: when that fails, the old one still holds every occurrence.
                        const made = await api.google.insert(
                            changes.calId || ev.calId,
                            followingSeriesBody(series, {
                                changes: { ...body, attendees },
                                start: changes.start || ev.start,
                                end: changes.end || ev.end,
                                allDay,
                                recurrence,
                            }),
                            sendUpdates,
                        );
                        try {
                            await api.google.patch(
                                ev.calId,
                                series.id,
                                {
                                    recurrence: endSeriesBefore(
                                        series.recurrence,
                                        splitAt,
                                        series.allDay,
                                    ),
                                },
                                sendUpdates,
                            );
                        } catch (e) {
                            // The old series still runs on: take the new one away again, so nothing shows twice.
                            await api.google
                                .remove(made.calId, made.id, sendUpdates)
                                .catch(() => {});
                            throw e;
                        }
                    }
                    await get().loadEvents({ quiet: true });
                    set({ panel: null });
                    return true;
                }
                let saved = Object.keys(body).length
                    ? await api.google.patch(ev.calId, ev.id, body, sendUpdates)
                    : ev;
                if (changes.calId && changes.calId !== ev.calId)
                    saved = await api.google.move(
                        ev.calId,
                        ev.id,
                        changes.calId,
                    );
                set((s) => ({
                    events: s.events.map((x) =>
                        x.calId === ev.calId && x.id === ev.id ? saved : x,
                    ),
                }));
                if (
                    get().panel &&
                    get().panel.type === "event" &&
                    get().panel.id === ev.id
                )
                    set({
                        panel: {
                            type: "event",
                            calId: saved.calId,
                            id: saved.id,
                        },
                    });
                if (
                    changes.start &&
                    parseSlot(ev.description).keys.length &&
                    saved.calId === get().settings.slotCal
                )
                    await get().planSlotTasks(saved);
                if (changes.start && !changes.noUndo)
                    get().pushUndo(t("undo.moved"), () =>
                        get().saveEvent(saved, {
                            start: ev.start,
                            end: ev.end,
                            allDay: ev.allDay,
                            noUndo: true,
                        }),
                    );
                await get().reconcileMeetings();
                return saved;
            });
        },

        /** Your own answer to an invitation (Google sends the update, as it does for RSVPs). */
        async respond(ev, response) {
            return get().eventWrite(async () => {
                const saved = await api.google.patch(
                    ev.calId,
                    ev.id,
                    { attendees: rsvpAttendees(ev.rawAttendees, response) },
                    "all",
                );
                set((s) => ({
                    events: s.events.map((x) =>
                        x.calId === ev.calId && x.id === ev.id ? saved : x,
                    ),
                }));
                return saved;
            });
        },

        async deleteEvent(ev) {
            let scope = "this";
            if (ev.recurringEventId) {
                scope = await get().askScope(ev, "delete");
                if (!scope) return;
            } else {
                const ok = await get().ask({
                    title: t("event.deleteTitle"),
                    body: ev.hasGuests
                        ? t("event.deleteGuests")
                        : t("event.deleteBody", {
                              title: ev.title || t("event.untitled"),
                          }),
                    options: [
                        {
                            value: true,
                            label: t("common.delete"),
                            danger: true,
                        },
                    ],
                    cancel: true,
                });
                if (!ok) return;
            }
            await get().eventWrite(async () => {
                if (scope === "this")
                    await api.google.remove(ev.calId, ev.id, "none");
                else {
                    const series = await api.google.event(
                        ev.calId,
                        ev.recurringEventId,
                    );
                    if (!series) throw new Error(t("recurring.seriesGone"));
                    if (scope === "all")
                        await api.google.remove(ev.calId, series.id, "none");
                    else
                        await api.google.patch(
                            ev.calId,
                            series.id,
                            {
                                recurrence: endSeriesBefore(
                                    series.recurrence,
                                    ev.start,
                                    series.allDay,
                                ),
                            },
                            "none",
                        );
                }
                set((s) => ({
                    events: s.events.filter(
                        (x) => !(x.calId === ev.calId && x.id === ev.id),
                    ),
                    panel: null,
                }));
                if (scope !== "this") await get().loadEvents({ quiet: true });
                else if (!ev.recurringEventId && !ev.hasGuests)
                    get().pushUndo(t("undo.deleted"), () =>
                        get().createEvent({
                            calId: ev.calId,
                            title: ev.title,
                            start: ev.start,
                            end: ev.end,
                            allDay: ev.allDay,
                            transparency: ev.transparency,
                            description: ev.description,
                        }),
                    );
            });
        },

        // Undo.
        undoEntry: null,
        pushUndo(label, revert) {
            const e = undo.push(label, revert);
            set({ undoEntry: { id: e.id, label } });
            setTimeout(() => {
                if (get().undoEntry && get().undoEntry.id === e.id)
                    set({ undoEntry: null });
            }, 6000);
        },
        async undo() {
            const e = get().undoEntry;
            set({ undoEntry: null });
            if (e) await undo.undo(e.id);
        },

        // Notifications.
        notifySettings: () => normalizeNotify(get().settings.notify),
        scheduleNotifications() {
            const { platform } = get();
            if (!platform) return;
            if (!notifier) {
                notifier = createNotifier({
                    show: (item) => {
                        const when = new Date(item.when || item.at);
                        const time = item.allDay
                            ? t("notifyMsg.today")
                            : formatTime(when, get().settings.timeFormat);
                        const body =
                            item.kind === "longRunning"
                                ? t("notifyMsg.longRunning", { n: item.hours })
                                : t(`notifyMsg.${item.kind}`, { time });
                        notifyTargets.set(item.id, item.target);
                        platform.notify({
                            id: item.id,
                            title: item.title || t("event.untitled"),
                            body,
                        });
                    },
                });
                platform.onNotificationClick((id) => {
                    const target = notifyTargets.get(id);
                    if (target) set({ panel: target });
                });
            }
            const s = get();
            notifier.update(
                buildSchedule({
                    events: s.events,
                    tasks: allTasks(),
                    entries: s.entries,
                    calendars: s.calendars,
                    isVisible: (id) => s.calOn(id),
                    notify: s.settings.notify,
                    now: Date.now(),
                }),
            );
        },

        // Tasks.
        /** ClickUp's user and workspaces of a ClickUp account (kept). */
        async ensureClickUp(acct = "0") {
            const cu = get().cu[acct];
            if (cu && cu.user && cu.teams.length) return cu;
            const [user, teams] = await Promise.all([
                CU(acct).user(),
                CU(acct).teams(),
            ]);
            set((s) => ({ cu: { ...s.cu, [acct]: { user, teams } } }));
            return { user, teams };
        },
        /** A Notion database's schema, read with the Notion account of that database (default: from the settings). */
        async schemaFor(dbId, force = false, acct = dbAcct(dbId)) {
            const cached = get().schemas[dbId];
            if (cached && !force) return cached;
            const schema = await N(acct).schema(dbId);
            set((s) => ({ schemas: { ...s.schemas, [dbId]: schema } }));
            return schema;
        },
        /** `quiet` (the minute timer): no loading state, and the Notion schemas as they were read. */
        async loadTasks({ quiet = false } = {}) {
            const { settings, accounts } = get();
            const ticket = tasksGuard.begin();
            const current = () => tasksGuard.verdict(ticket) === "use";
            const jobs = [];
            // Google's real times first (at most every 5 minutes), so a Google task never shows without its time first.
            const hasGtasks = settings.projects.some((p) =>
                p.sources.some((x) => x.type === "gtasks"),
            );
            const gttReady = hasGtasks
                ? get()
                      .loadGtaskTimes()
                      .catch(() => null)
                : null;
            for (const p of settings.projects) {
                p.sources.forEach((src, i) => {
                    const sid = sourceId(p, i);
                    if (!accounts[sourceAccount(src)]?.connected) return;
                    // The service is connected, but not the account this source was chosen with (disconnected or expired).
                    if (!sourceConnected(accounts, src)) {
                        set((s) => ({
                            tasks: {
                                ...s.tasks,
                                [sid]: {
                                    list: [],
                                    error: t("account.gone"),
                                    loading: false,
                                },
                            },
                        }));
                        return;
                    }
                    const acct =
                        src.type === "gtasks" ? googleAcctOf(src) : acctOf(src);
                    jobs.push(
                        (async () => {
                            if (!quiet || !get().tasks[sid])
                                set((s) => ({
                                    tasks: {
                                        ...s.tasks,
                                        [sid]: {
                                            list: s.tasks[sid]?.list || [],
                                            error: null,
                                            loading: true,
                                        },
                                    },
                                }));
                            try {
                                let list;
                                const plans = get().planning.plans;
                                if (src.type === "notion") {
                                    const schema = await get().schemaFor(
                                        src.db,
                                        !quiet,
                                        acct,
                                    );
                                    const meId = src.mine
                                        ? await notionMe(acct)
                                        : null;
                                    const model = sourceDateModel(
                                        src,
                                        sourceFields(src, dateProps(schema)),
                                    );
                                    list = (
                                        await N(acct).tasks(
                                            src,
                                            schema,
                                            p.id,
                                            meId,
                                        )
                                    ).map((x) =>
                                        withDateModel(x, model, plans),
                                    );
                                } else if (src.type === "gtasks") {
                                    const raw = await GT(acct).tasks(
                                        src.id,
                                        src.openOnly !== false,
                                    );
                                    await gttReady;
                                    list = raw
                                        .map((x) =>
                                            taskFromGoogleTasks(x, {
                                                projectId: p.id,
                                                listId: src.id,
                                                listName: src.title,
                                                plans,
                                            }),
                                        )
                                        .filter(
                                            (x) =>
                                                !x.done ||
                                                src.openOnly === false,
                                        )
                                        .map((x) =>
                                            withGoogleTime(
                                                withDateModel(
                                                    x,
                                                    sourceDateModel(src),
                                                    plans,
                                                ),
                                                gttIndex,
                                            ),
                                        );
                                    list = [
                                        ...list,
                                        ...googleOnlyOf(list, src, p, plans),
                                    ];
                                } else {
                                    const { user, teams } =
                                        await get().ensureClickUp(acct);
                                    const raw = await CU(acct).tasks(src, {
                                        userId: user.id,
                                        teams,
                                    });
                                    list = raw
                                        .map((x) =>
                                            taskFromClickUp(x, {
                                                projectId: p.id,
                                                plans,
                                                tz: user.timezone,
                                            }),
                                        )
                                        .filter(
                                            (x) =>
                                                !x.done ||
                                                src.openOnly === false,
                                        )
                                        .map((x) =>
                                            withDateModel(
                                                x,
                                                sourceDateModel(src),
                                                plans,
                                            ),
                                        );
                                }
                                // Every write to a task goes with the account it was read with.
                                list = list.map((x) => ({ ...x, acct }));
                                if (!current()) return;
                                set((s) => ({
                                    tasks: {
                                        ...s.tasks,
                                        [sid]: {
                                            list: withQueued(
                                                src.type,
                                                list,
                                                s.tasks[sid]?.list || [],
                                            ),
                                            error: null,
                                            loading: false,
                                        },
                                    },
                                }));
                            } catch (e) {
                                // A Google sign-in from before the Tasks scope: sign in to Google again (spec section 4).
                                const reauth =
                                    src.type === "gtasks" && isScopeError(e);
                                if (!current()) return;
                                set((s) => ({
                                    tasks: {
                                        ...s.tasks,
                                        [sid]: {
                                            list: s.tasks[sid]?.list || [],
                                            error: reauth
                                                ? t("gtasks.reauth")
                                                : errText(e),
                                            reauth,
                                            loading: false,
                                        },
                                    },
                                }));
                            }
                        })(),
                    );
                });
            }
            await Promise.all(jobs);
            const verdict = tasksGuard.verdict(ticket);
            // A newer load answers instead; after a change here, these answers may miss it: load once more.
            if (verdict === "superseded") return;
            if (verdict === "outdated") return get().loadTasks({ quiet });
            const valid = new Set(
                settings.projects.flatMap((p) =>
                    p.sources.map((_, i) => sourceId(p, i)),
                ),
            );
            set((s) => ({
                tasks: Object.fromEntries(
                    Object.entries(s.tasks).filter(([k]) => valid.has(k)),
                ),
            }));
            saveCache();
        },
        allTasks,
        findTask,
        /** The Google Tasks tasks only Google's sync service shows, again after reading Google's times. */
        applyGoogleOnly() {
            const plans = get().planning.plans;
            const updates = {};
            for (const p of get().settings.projects) {
                p.sources.forEach((src, i) => {
                    if (src.type !== "gtasks") return;
                    const sid = sourceId(p, i);
                    const cur = get().tasks[sid];
                    if (!cur || cur.error) return;
                    const base = cur.list.filter((x) => !x.gOnly);
                    const acct = base[0]?.acct || googleAcctOf(src);
                    updates[sid] = {
                        ...cur,
                        list: [
                            ...base,
                            ...googleOnlyOf(base, src, p, plans).map((x) => ({
                                ...x,
                                acct,
                            })),
                        ],
                    };
                });
            }
            if (Object.keys(updates).length)
                set((s) => ({ tasks: { ...s.tasks, ...updates } }));
        },
        /** ClickUp and Google Tasks plans come from the synced document: keep the task list in step with it. */
        applyPlans() {
            const plans = get().planning.plans;
            set((s) => ({
                tasks: Object.fromEntries(
                    Object.entries(s.tasks).map(([k, v]) => [
                        k,
                        {
                            ...v,
                            list: v.list.map((x) => {
                                if (x.planWhere === "planner")
                                    return {
                                        ...x,
                                        ps: plans[x.id]?.ps || null,
                                        pe: plans[x.id]?.pe || null,
                                    };
                                if (x.src === "gtasks")
                                    return withGoogleTime(x, gttIndex);
                                return x;
                            }),
                        },
                    ]),
                ),
            }));
        },

        /** What Planner can change of a task's planning: 'all', 'day' or 'none' (lib/gtasktimes.js). */
        planAccess: (task) =>
            planAccess(task, {
                timesConnected: !!get().gtaskTimes?.connected,
                index: gttIndex,
            }),
        /** What Planner can change of a task's deadline: 'all', 'day' or 'none'. */
        deadlineAccess: (task) =>
            deadlineAccess(task, {
                timesConnected: !!get().gtaskTimes?.connected,
                index: gttIndex,
            }),
        /** Writes a task's planning where it lives: Notion's planning property or Planner's plan. */
        async setPlanning(task, ps, pe) {
            // What the service can't hold is read-only (Wim, 2026-12-04): a read-only planning stays as
            // it is, and where only a day can be written a time is left off.
            const access = get().planAccess(task);
            if (access === "none") {
                toast(t("task.readOnlyPlanning"), "error");
                return false;
            }
            if (access === "day" && ps && !isDateOnly(ps)) {
                ps = ymd(parseAny(ps));
                pe = null;
            }
            const prev = { ps: task.ps, pe: task.pe };
            patchTask(task.key, { ps, pe });
            try {
                if (
                    task.planWhere === "notion" ||
                    (!task.planWhere && task.src === "notion")
                ) {
                    if (!task.planningProp)
                        throw new Error(t("task.noPlanningProp"));
                    await N(task.acct).update(task.id, {
                        [task.planningProp]: dateValue(ps, pe),
                    });
                } else if (task.planWhere === "service") {
                    // The service's one date is the planning: a day, or the start moment.
                    if (task.src === "gtasks") {
                        // Google's API keeps the day; the time goes to Google through Google Tasks times
                        // (planAccess 'all'), or not at all. A plan left from before goes.
                        // Google Tasks times writes the day and time together (also a day that drops a time).
                        if (ps && (!isDateOnly(ps) || task.gTime)) {
                            if (!(await get().writeGoogleTime(task, ps))) {
                                patchTask(task.key, prev);
                                return false;
                            }
                        } else
                            await GT(task.acct).patch(task.listId, task.id, {
                                due: dueToGoogle(ps || null),
                            });
                        if (get().planning.plans[task.id]) {
                            const planning = structuredClone(get().planning);
                            delete planning.plans[task.id];
                            set({ planning });
                            docs.planning.change(planning);
                        }
                        patchTask(
                            task.key,
                            !ps || isDateOnly(ps)
                                ? {
                                      serviceDate: ps || null,
                                      pe: null,
                                      gTime: null,
                                  }
                                : {
                                      serviceDate: ymd(parseAny(ps)),
                                      pe: offsetISO(
                                          addMinutes(parseAny(ps), 60),
                                      ),
                                      gTime: hm(parseAny(ps)),
                                  },
                        );
                    } else
                        await CU(task.acct).update(
                            task.id,
                            dueToClickUp(
                                ps || null,
                                get().cu[task.acct || "0"]?.user?.timezone,
                            ),
                        );
                } else {
                    const planning = structuredClone(get().planning);
                    if (ps) planning.plans[task.id] = { ps, pe: pe || null };
                    else delete planning.plans[task.id];
                    set({ planning });
                    docs.planning.change(planning);
                }
                return true;
            } catch (e) {
                patchTask(task.key, prev);
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return false;
            }
        },
        /**
         * Plans a task at a time or day of its own (a drop on the grid, the task panel): it also
         * leaves the slot and meeting it was in, so it stands on its own (Android: planTask without a host).
         */
        /** `minutes` null: only a start, no end. */
        async planAt(task, start, minutes, allDay = false) {
            const r = allDay
                ? planRange(start, null, true)
                : planRange(
                      start,
                      minutes == null ? null : addMinutes(start, minutes),
                  );
            const before = get().captureUndo([task.key]);
            const hosts = get().hostsOf(task);
            const ok = await get().setPlanning(task, r.ps, r.pe);
            if (ok) {
                await get().leaveHosts(task, hosts);
                get().pushUndo(t("undo.planned"), () =>
                    get().restoreUndo(before),
                );
            }
            return ok;
        },
        /** Off the calendar: no planning, out of its slot and meeting. */
        async unplan(task) {
            const before = get().captureUndo([task.key]);
            await get().leaveHosts(task, get().hostsOf(task));
            if (await get().setPlanning(findTask(task.key) || task, null, null))
                get().pushUndo(t("undo.unplanned"), () =>
                    get().restoreUndo(before),
                );
        },
        /** The slots (with the task's place in each) and the meeting link a task is in now. */
        hostsOf(task) {
            const slots = get()
                .events.filter((x) => x.calId === get().settings.slotCal)
                .map((ev) => ({
                    ev,
                    index: parseSlot(ev.description).keys.indexOf(task.key),
                }))
                .filter((x) => x.index !== -1);
            return { slots, link: get().planning.meetings[task.key] || null };
        },
        async leaveHosts(task, hosts) {
            for (const { ev } of hosts.slots) await get().leaveSlot(task, ev);
            if (hosts.link) get().unlinkMeeting(task.key);
        },
        async updateTask(task, changes) {
            try {
                if (task.src === "notion") {
                    const props = {};
                    if (changes.title !== undefined) {
                        const schema = await get().schemaFor(
                            task.db,
                            false,
                            task.acct || dbAcct(task.db),
                        );
                        props[schema.titleProp] = {
                            title: [
                                {
                                    type: "text",
                                    text: { content: changes.title },
                                },
                            ],
                        };
                    }
                    if (changes.status !== undefined) {
                        const schema = await get().schemaFor(
                            task.db,
                            false,
                            task.acct || dbAcct(task.db),
                        );
                        const st = schema.props.find(
                            (p) => p.type === "status",
                        );
                        if (st)
                            props[st.name] = {
                                status: { name: changes.status },
                            };
                    }
                    if (changes.deadline !== undefined && task.deadlineProp)
                        props[task.deadlineProp] = dateValue(
                            changes.deadline || null,
                            null,
                        );
                    // The other simple properties edited in the task panel, as Notion values.
                    if (changes.props) Object.assign(props, changes.props);
                    await N(task.acct).update(task.id, props);
                } else if (task.src === "gtasks") {
                    const body = {};
                    if (changes.title !== undefined) body.title = changes.title;
                    if (changes.notes !== undefined) body.notes = changes.notes;
                    // Nothing of a task the Tasks API can't change is written, and Google's deadline is
                    // read-only (Wim, 2026-12-04: what can't be written to the service is read-only).
                    if (task.gOnly) throw new Error(t("gtasks.repeatingOnly"));
                    if (changes.deadline !== undefined) {
                        changes = { ...changes };
                        delete changes.deadline;
                    }
                    if (Object.keys(body).length)
                        await GT(task.acct).patch(task.listId, task.id, body);
                } else {
                    const body = {};
                    if (changes.title !== undefined) body.name = changes.title;
                    if (changes.status !== undefined)
                        body.status = changes.status;
                    if (changes.deadline !== undefined)
                        Object.assign(
                            body,
                            dueToClickUp(
                                changes.deadline || null,
                                get().cu[task.acct || "0"]?.user?.timezone,
                            ),
                        );
                    await CU(task.acct).update(task.id, body);
                }
                const patch = { ...changes };
                delete patch.props;
                if (changes.props)
                    patch.properties = withProperties(
                        task.properties,
                        changes.props,
                    );
                if (changes.status !== undefined)
                    patch.status = {
                        ...(task.status || {}),
                        name: changes.status,
                    };
                patchTask(task.key, patch);
                if (
                    changes.status !== undefined &&
                    !changes.noUndo &&
                    task.status
                )
                    get().pushUndo(t("undo.status"), () =>
                        get().updateTask(findTask(task.key) || task, {
                            status: task.status.name,
                            noUndo: true,
                        }),
                    );
                return true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return false;
            }
        },
        /** Google Tasks: marks a task completed (it leaves the lists); undo opens it again. */
        async completeTask(task, { noUndo = false } = {}) {
            if (task.gOnly) return false;
            try {
                await GT(task.acct).patch(task.listId, task.id, {
                    status: "completed",
                });
                set((s) => ({
                    tasks: Object.fromEntries(
                        Object.entries(s.tasks).map(([k, v]) => [
                            k,
                            {
                                ...v,
                                list: v.list.filter((x) => x.key !== task.key),
                            },
                        ]),
                    ),
                }));
                if (!noUndo)
                    get().pushUndo(t("gtasks.completed"), async () => {
                        await GT(task.acct).patch(task.listId, task.id, {
                            status: "needsAction",
                            completed: null,
                        });
                        await get().loadTasks();
                    });
                saveCache();
                return true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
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
                const hosts = get().hostsOf(task);
                await get().leaveHosts(task, hosts);
                if (task.src === "notion")
                    await N(task.acct || dbAcct(task.db)).archive(task.id);
                else if (task.src === "clickup")
                    await CU(task.acct).remove(task.id);
                else await GT(task.acct).remove(task.listId, task.id);
                set((s) => ({
                    tasks: Object.fromEntries(
                        Object.entries(s.tasks).map(([k, v]) => [
                            k,
                            {
                                ...v,
                                list: v.list.filter((x) => x.key !== task.key),
                            },
                        ]),
                    ),
                }));
                if (get().planning.plans[task.id]) {
                    const planning = structuredClone(get().planning);
                    delete planning.plans[task.id];
                    set({ planning });
                    docs.planning.change(planning);
                }
                saveCache();
                toast(t("gtasks.deleted"));
                return true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return false;
            }
        },
        /** "+ Taak": a new task in a project's Notion database, ClickUp list or Google Tasks list. */
        async createTask({
            projectId,
            sourceIndex,
            title,
            deadline = null,
            ps = null,
            pe = null,
            properties = {},
        }) {
            const project = get().settings.projects.find(
                (p) => p.id === projectId,
            );
            const src = project && project.sources[sourceIndex];
            if (!src || !title.trim()) return null;
            const sid = sourceId(project, sourceIndex);
            // A task made offline has no list to reload yet: it goes into the list as made here.
            let offlineTask = null;
            // The new task's key, so the form can put it into a time slot.
            let made = null;
            try {
                if (src.type === "notion") {
                    const schema = await get().schemaFor(
                        src.db,
                        false,
                        acctOf(src),
                    );
                    const fields = sourceFields(
                        src,
                        schema.props
                            .filter((p) => p.type === "date")
                            .map((p) => p.name),
                    );
                    const props = {
                        ...properties,
                        [schema.titleProp]: {
                            title: [
                                {
                                    type: "text",
                                    text: { content: title.trim() },
                                },
                            ],
                        },
                    };
                    if (deadline && fields.deadline)
                        props[fields.deadline] = dateValue(deadline, null);
                    if (ps && fields.planning)
                        props[fields.planning] = dateValue(ps, pe);
                    const page = await N(acctOf(src)).create(src.db, props);
                    if (page && page.id) made = taskKey("notion", page.id);
                    // No planning property: the plan goes in Planner's plans document.
                    if (ps && !fields.planning && page && page.id)
                        planInPlanner(page.id, ps, pe);
                    if (page && isTempId(page.id))
                        offlineTask = {
                            ...withDateModel(
                                taskFromPage(page, {
                                    schema,
                                    fields,
                                    projectId,
                                    status: statusInfo(schema),
                                }),
                                sourceDateModel(src, fields),
                                get().planning.plans,
                            ),
                            acct: acctOf(src),
                        };
                } else if (src.type === "gtasks") {
                    // Google's date is the planning; its deadline can't be written (Wim, 2026-12-05).
                    const created = await GT(googleAcctOf(src)).create(src.id, {
                        title: title.trim(),
                        ...(ps ? { due: dueToGoogle(ps) } : {}),
                    });
                    if (created && created.id)
                        made = taskKey("gtasks", created.id);
                    // A planned time goes to Google through Google Tasks times, never into Planner's plans.
                    if (
                        ps &&
                        !isDateOnly(ps) &&
                        created &&
                        created.id &&
                        !isTempId(created.id)
                    ) {
                        if (get().gtaskTimes?.connected) {
                            await api.gtasktimes
                                .setTime(
                                    created.id,
                                    ymd(parseAny(ps)),
                                    hm(parseAny(ps)),
                                    Intl.DateTimeFormat().resolvedOptions()
                                        .timeZone,
                                )
                                .catch((e) =>
                                    toast(
                                        t("gtt.writeFailed", {
                                            error: t(gttErrorKey(e)),
                                        }),
                                        "error",
                                    ),
                                );
                            await get().loadGtaskTimes(true);
                        } else toast(t("gtt.timeNotSaved"), "error");
                    }
                    if (created && isTempId(created.id))
                        offlineTask = withDateModel(
                            taskFromGoogleTasks(created, {
                                projectId,
                                listId: src.id,
                                listName: src.title,
                                plans: get().planning.plans,
                            }),
                            sourceDateModel(src),
                            get().planning.plans,
                        );
                } else {
                    if (src.level !== "list")
                        throw new Error(t("quickAdd.needList"));
                    const { user } = await get().ensureClickUp(acctOf(src));
                    const due = src.dateIs === "planning" ? ps : deadline;
                    const created = await CU(acctOf(src)).create(src.id, {
                        name: title.trim(),
                        ...(due ? dueToClickUp(due, user.timezone) : {}),
                        ...(src.mine && user.id
                            ? { assignees: [user.id] }
                            : {}),
                    });
                    if (created && created.id)
                        made = taskKey("clickup", created.id);
                    if (
                        ps &&
                        src.dateIs !== "planning" &&
                        created &&
                        created.id
                    )
                        planInPlanner(created.id, ps, pe);
                    if (created && isTempId(created.id))
                        offlineTask = withDateModel(
                            taskFromClickUp(
                                {
                                    ...created,
                                    list: { id: src.id, name: src.title },
                                },
                                {
                                    projectId,
                                    plans: get().planning.plans,
                                    tz: user.timezone,
                                },
                            ),
                            sourceDateModel(src),
                            get().planning.plans,
                        );
                }
                if (offlineTask)
                    set((s) => ({
                        tasks: {
                            ...s.tasks,
                            [sid]: {
                                ...(s.tasks[sid] || {
                                    error: null,
                                    loading: false,
                                }),
                                list: [
                                    ...(s.tasks[sid]?.list || []),
                                    offlineTask,
                                ],
                            },
                        },
                    }));
                else await get().loadTasks();
                toast(t("quickAdd.done"));
                return made || true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return null;
            }
        },
        // For the pickers and panels: each takes the account (missing: account "0", Google Tasks the main account).
        clickupStatuses: (listId, acct) => CU(acct).statuses(listId),
        notionSearch: (q, acct) => N(acct).searchDatabases(q),
        notionSchema: (db, acct) =>
            get().schemaFor(db, true, acct || dbAcct(db)),
        notionOptions: (db, acct) =>
            lastKnown(`active:${acct || dbAcct(db)}:${db}`, () =>
                N(acct).activeOptions(db),
            ),
        clickupApi: (acct) => CU(acct),
        gtasksLists: (acct) => GT(acct).lists(),
        /**
         * Loads the Google Contacts of every Google account for the guest field, at most every half
         * hour, sooner after the Google accounts changed or while the main sign-in lacks the scopes.
         */
        async loadContacts() {
            const accts = ((get().accounts.list || {}).google || [])
                .filter((a) => !a.expired)
                .map((a) => a.acct);
            if (!api || !accts.length) return;
            const key = accts.join(",");
            const now = Date.now();
            if (
                contactsLoad &&
                contactsLoad.key === key &&
                (contactsLoad.busy ||
                    (!get().contacts.reauth &&
                        now - contactsLoad.at < CONTACTS_TTL_MS))
            )
                return;
            const load = { key, at: now, busy: true };
            contactsLoad = load;
            const results = await Promise.all(
                accts.map((acct) =>
                    createContacts(withAccount(api.request, acct))
                        .load()
                        .catch(() => ({ list: [], reauth: false })),
                ),
            );
            load.busy = false;
            if (contactsLoad !== load) return;
            set({
                contacts: {
                    list: mergeGuestLists(...results.map((r) => r.list)),
                    reauth: results.some(
                        (r, i) => r.reauth && accts[i] === "main",
                    ),
                },
            });
        },
        googleSearch: (calId, q) => api.google.search(calId, q),

        // Slots.
        slotItems(ev) {
            const parsed = parseSlot(ev.description, ev.title);
            return parsed.items.map((it) => {
                const task = findTask(it.key);
                return task
                    ? {
                          key: it.key,
                          title: task.title,
                          url: task.url,
                          minutes: it.minutes,
                          task,
                      }
                    : it;
            });
        },
        async writeSlot(ev, items, projectName, times) {
            const name =
                projectName ?? parseSlot(ev.description, ev.title).project;
            const description = slotDescription(name, items);
            const project = name
                ? get().settings.projects.find(
                      (p) =>
                          p.name.toLowerCase() === String(name).toLowerCase(),
                  )
                : null;
            const colorId = project ? nearestEventColor(project.color) : null;
            return get().eventWrite(async () => {
                const body = {
                    description,
                    ...(projectName !== undefined
                        ? { summary: projectName }
                        : {}),
                    ...(colorId && colorId !== ev.colorId ? { colorId } : {}),
                    ...(times
                        ? toGoogleTimes(times.start, times.end, false)
                        : {}),
                };
                const saved = await api.google.patch(
                    ev.calId,
                    ev.id,
                    body,
                    "none",
                );
                set((s) => ({
                    events: s.events.map((x) =>
                        x.calId === ev.calId && x.id === ev.id ? saved : x,
                    ),
                }));
                if (times) await get().planSlotTasks(saved);
                return saved;
            });
        },
        /** The slot `ev` as it is now (after earlier writes), or null when it is gone. */
        currentEvent(ev) {
            return (
                get().events.find(
                    (x) => x.calId === ev.calId && x.id === ev.id,
                ) || null
            );
        },
        /** The length a task brings into a slot: its own length in the slot it is in now, else its planned length. */
        ownMinutes(task) {
            for (const ev of get().events.filter(
                (x) => x.calId === get().settings.slotCal,
            )) {
                const it = parseSlot(ev.description).items.find(
                    (x) => x.key === task.key,
                );
                if (it) return it.minutes || taskMinutes(task);
            }
            return taskMinutes(task);
        },
        /**
         * Puts a task into a slot at insertion index `index` (rows as drawn; null = at the end). Already
         * in this slot: it moves there (reorder). Otherwise it leaves any other slot and its meeting
         * link, and the slot grows by the task's own length (kept on its line in the description).
         */
        async addToSlot(task, ev, index) {
            const already = parseSlot(ev.description).keys.includes(task.key);
            const minutes = get().ownMinutes(task);
            if (!already) {
                for (const other of get().events.filter(
                    (x) => x.calId === get().settings.slotCal && x.id !== ev.id,
                )) {
                    if (parseSlot(other.description).keys.includes(task.key))
                        await get().leaveSlot(task, other);
                }
                if (get().planning.meetings[task.key])
                    get().unlinkMeeting(task.key);
            }
            const cur = get().currentEvent(ev) || ev;
            const items = dropIntoList(
                get().slotItems(cur),
                { key: task.key, title: task.title, url: task.url, minutes },
                index,
            );
            const saved = await get().writeSlot(
                cur,
                items,
                undefined,
                already
                    ? null
                    : { start: cur.start, end: addMinutes(cur.end, minutes) },
            );
            if (saved && already)
                await get().setPlanning(
                    task,
                    offsetISO(saved.start),
                    offsetISO(saved.end),
                );
        },
        async reorderSlot(ev, items) {
            await get().writeSlot(ev, items);
        },
        /**
         * A task leaves a slot (dragged out, planned elsewhere, removed in the panel): the slot shrinks by
         * the task's own length. With one task left the slot turns back into that planned task: the event
         * is deleted and the task planned at its start for its own length.
         */
        async leaveSlot(task, ev) {
            const cur = get().currentEvent(ev);
            if (!cur) return;
            const r = slotAfterLeave(cur, get().slotItems(cur), task.key);
            if (r.dissolve) {
                const rest = findTask(r.dissolve.key);
                await get().removeEventQuietly(cur);
                if (rest)
                    await get().setPlanning(
                        rest,
                        offsetISO(cur.start),
                        offsetISO(addMinutes(cur.start, r.dissolve.minutes)),
                    );
                return;
            }
            await get().writeSlot(
                cur,
                r.items,
                undefined,
                r.end.getTime() !== cur.end.getTime()
                    ? { start: cur.start, end: r.end }
                    : null,
            );
        },
        async removeFromSlot(task, ev) {
            const before = get().captureUndo([task.key]);
            await get().leaveSlot(task, ev);
            get().pushUndo(t("undo.unplanned"), () =>
                get().restoreUndo(before),
            );
        },
        async removeFromAllSlots(task) {
            for (const ev of get().events.filter(
                (x) => x.calId === get().settings.slotCal,
            )) {
                if (parseSlot(ev.description).keys.includes(task.key))
                    await get().leaveSlot(task, ev);
            }
        },
        /** A slot moved: its tasks follow. */
        async planSlotTasks(ev) {
            for (const key of parseSlot(ev.description).keys) {
                const task = findTask(key);
                if (task)
                    await get().setPlanning(
                        task,
                        offsetISO(ev.start),
                        offsetISO(ev.end),
                    );
            }
        },
        async createSlot({ start, end, projectName, tasks = [] }) {
            const calId = get().settings.slotCal;
            if (!calId) {
                toast(t("slot.noCalendar"), "error");
                return null;
            }
            const project = projectName
                ? get().settings.projects.find(
                      (p) => p.name.toLowerCase() === projectName.toLowerCase(),
                  )
                : null;
            const ev = await get().createEvent({
                calId,
                title: projectName || t("slot.title"),
                start,
                end,
                description: slotDescription(projectName || "", tasks),
                colorId: project ? nearestEventColor(project.color) : undefined,
            });
            if (ev)
                for (const it of tasks)
                    if (findTask(it.key))
                        await get().setPlanning(
                            findTask(it.key),
                            offsetISO(ev.start),
                            offsetISO(ev.end),
                        );
            return ev;
        },

        // Undo of slot changes.
        /**
         * What an undo needs to put tasks and their slots back: the slots holding any of `keys` (as they
         * are now), every task in them and those tasks' plannings and meeting links.
         */
        captureUndo(keys) {
            const slots = get().events.filter(
                (x) =>
                    x.calId === get().settings.slotCal &&
                    parseSlot(x.description).keys.some((k) => keys.includes(k)),
            );
            const all = new Set(keys);
            for (const ev of slots)
                parseSlot(ev.description).keys.forEach((k) => all.add(k));
            const tasks = [...all]
                .map((k) => findTask(k))
                .filter(Boolean)
                .map((x) => ({ key: x.key, ps: x.ps, pe: x.pe }));
            const meetings = Object.fromEntries(
                [...all].map((k) => [k, get().planning.meetings[k] || null]),
            );
            return { slots, tasks, meetings };
        },
        /** Puts back what captureUndo saw; `made`: slots made since, which are deleted. */
        async restoreUndo(snap, made = []) {
            for (const ev of made)
                if (get().currentEvent(ev)) await get().removeEventQuietly(ev);
            for (const ev of snap.slots) {
                const cur = get().currentEvent(ev);
                if (cur) {
                    await get().eventWrite(async () => {
                        const saved = await api.google.patch(
                            ev.calId,
                            ev.id,
                            {
                                description: ev.description,
                                ...toGoogleTimes(ev.start, ev.end, false),
                            },
                            "none",
                        );
                        set((s) => ({
                            events: s.events.map((x) =>
                                x.calId === ev.calId && x.id === ev.id
                                    ? saved
                                    : x,
                            ),
                        }));
                    });
                } else
                    await get().createEvent({
                        calId: ev.calId,
                        title: ev.title,
                        start: ev.start,
                        end: ev.end,
                        description: ev.description,
                        colorId: ev.colorId || undefined,
                    });
            }
            for (const x of snap.tasks) {
                const task = findTask(x.key);
                if (task && (task.ps !== x.ps || task.pe !== x.pe))
                    await get().setPlanning(task, x.ps, x.pe);
            }
            const meetings = { ...get().planning.meetings };
            let changed = false;
            for (const [k, link] of Object.entries(snap.meetings)) {
                if (
                    JSON.stringify(meetings[k] || null) === JSON.stringify(link)
                )
                    continue;
                changed = true;
                if (link) meetings[k] = link;
                else delete meetings[k];
            }
            if (changed) {
                const planning = { ...get().planning, meetings };
                set({ planning });
                docs.planning.change(planning);
            }
        },

        /**
         * A task dropped onto, or right against, a planned task of the same project: the two become one
         * time slot of that project in the slot calendar. It starts at the earlier of the two and lasts
         * as long as both together; both tasks are planned on it, each with its own length on its line.
         * `start`/`minutes`: where the dragged task was dropped and how long it takes.
         */
        async mergeIntoSlot(task, other, start, minutes) {
            if (!get().settings.slotCal) {
                toast(t("slot.noCalendar"), "error");
                return null;
            }
            const otherTimes = taskTimes(other);
            if (!otherTimes) return null;
            const before = get().captureUndo([task.key, other.key]);
            const project = get().settings.projects.find(
                (p) => p.id === task.projectId,
            );
            const name = project ? project.name : "";
            const parts = [
                { task, start, minutes },
                {
                    task: other,
                    start: otherTimes.start,
                    minutes: taskMinutes(other),
                },
            ].sort((a, b) => a.start - b.start);
            const slotStart = parts[0].start;
            const slotEnd = addMinutes(
                slotStart,
                parts[0].minutes + parts[1].minutes,
            );
            // The dragged task leaves the slot or meeting it was in first, so it stands on its own.
            const hosts = get().hostsOf(task);
            for (const { ev } of hosts.slots) await get().leaveSlot(task, ev);
            if (hosts.link) get().unlinkMeeting(task.key);
            const ev = await get().createSlot({
                start: slotStart,
                end: slotEnd,
                projectName: name,
                tasks: parts.map((x) => ({
                    key: x.task.key,
                    title: x.task.title,
                    url: x.task.url,
                    minutes: x.minutes,
                })),
            });
            if (!ev) return null;
            get().pushUndo(t("undo.merged"), () =>
                get().restoreUndo(before, [ev]),
            );
            return ev;
        },
        /**
         * A task dropped onto or right against a slot of its project: it joins it at `index` (null: at
         * the end) and the slot grows; a task already in it moves there. Undo puts it all back.
         */
        async snapIntoSlot(task, ev, index = null) {
            const before = get().captureUndo([task.key]);
            const reorder = parseSlot(ev.description).keys.includes(task.key);
            before.slots.push(
                ...[ev].filter((x) => !before.slots.some((y) => y.id === x.id)),
            );
            await get().addToSlot(task, ev, index);
            if (!reorder)
                get().pushUndo(t("undo.merged"), () =>
                    get().restoreUndo(before),
                );
        },
        /** Deletes an event Planner made itself (undo of a merge, a slot turned back into a task), without asking. */
        async removeEventQuietly(ev) {
            return get().eventWrite(async () => {
                await api.google.remove(ev.calId, ev.id, "none");
                set((s) => ({
                    events: s.events.filter(
                        (x) => !(x.calId === ev.calId && x.id === ev.id),
                    ),
                }));
                return true;
            });
        },

        // The block menu: events into time slots, slots split or fitted.
        /**
         * An event becomes a time slot of `projectName`: it moves to the slot calendar and keeps its time;
         * its title becomes the project name and the tasks linked to it become the slot's tasks.
         */
        async convertToSlot(ev, projectName) {
            const slotCal = get().settings.slotCal;
            if (!slotCal) return toast(t("slot.noCalendar"), "error");
            const byKey = Object.fromEntries(allTasks().map((x) => [x.key, x]));
            const linked = meetingTasks(get().planning.meetings, ev, byKey);
            const before = get().captureUndo(linked.map((x) => x.key));
            const project = get().settings.projects.find(
                (p) =>
                    p.name.toLowerCase() === String(projectName).toLowerCase(),
            );
            const colorId = project ? nearestEventColor(project.color) : null;
            const body = {
                summary: projectName,
                description: slotDescription(
                    projectName,
                    linked.map((x) => ({
                        key: x.key,
                        title: x.title,
                        url: x.url,
                        minutes: null,
                    })),
                ),
                ...(colorId ? { colorId } : {}),
            };
            const saved = await get().eventWrite(async () => {
                const moved = await get().transferEvent(ev, slotCal);
                const out = await api.google.patch(
                    slotCal,
                    moved.id,
                    body,
                    "none",
                );
                set((s) => ({
                    events: [
                        ...s.events.filter(
                            (x) => !(x.calId === ev.calId && x.id === ev.id),
                        ),
                        out,
                    ],
                }));
                return out;
            });
            if (!saved) return null;
            for (const task of linked) get().unlinkMeeting(task.key);
            get().pushUndo(t("undo.converted"), async () => {
                await get().eventWrite(async () => {
                    // A copy is made from the event as it was; a move back keeps the slot's text, which is put right after.
                    const back = await get().transferEvent(saved, ev.calId, ev);
                    const out = await api.google.patch(
                        ev.calId,
                        back.id,
                        {
                            summary: ev.title,
                            description: ev.description || "",
                            colorId: ev.colorId || null,
                        },
                        "none",
                    );
                    set((s) => ({
                        events: [
                            ...s.events.filter(
                                (x) =>
                                    !(x.calId === slotCal && x.id === saved.id),
                            ),
                            out,
                        ],
                    }));
                    // The old links point at the event's id; it is kept by a move, a copy has a new one.
                    if (out.id !== ev.id)
                        for (const k of Object.keys(before.meetings))
                            if (before.meetings[k])
                                before.meetings[k] = {
                                    ...before.meetings[k],
                                    ev: out.id,
                                };
                });
                await get().restoreUndo({ ...before, slots: [] });
            });
            return saved;
        },
        /**
         * Takes an event to another calendar. The same Google account: Google moves it, and a refusal is
         * an error that leaves the event as it is. Another account: it is made again there with every
         * field of `as` (default: the event itself) and then removed here.
         */
        async transferEvent(ev, toCal, as = ev) {
            if (transferMode(get().calendars, ev.calId, toCal) === "move")
                return api.google.move(ev.calId, ev.id, toCal);
            const body = eventCopyBody(as);
            // Google may refuse a meeting link made with another account: the event then goes without it.
            const copy = await api.google
                .insert(toCal, body, "none")
                .catch((e) => {
                    if (!body.conferenceData || ![400, 403].includes(e.status))
                        throw e;
                    return api.google.insert(
                        toCal,
                        { ...body, conferenceData: undefined },
                        "none",
                    );
                });
            try {
                await api.google.remove(ev.calId, ev.id, "none");
            } catch (e) {
                // The original stays: take the copy away again, so the event is not there twice.
                await api.google.remove(toCal, copy.id, "none").catch(() => {});
                throw e;
            }
            return copy;
        },
        /** A new time slot of `projectName` at the event's time; the event itself stays as it is. */
        async cloneAsSlot(ev, projectName) {
            const made = await get().createSlot({
                start: ev.start,
                end: ev.end,
                projectName,
            });
            if (made)
                get().pushUndo(t("undo.cloned"), () =>
                    get().removeEventQuietly(made),
                );
            return made;
        },
        /** A slot goes away; its tasks are planned one after another from its start, each for its own length. */
        async splitSlot(ev) {
            const items = get().slotItems(ev);
            const before = get().captureUndo(items.map((x) => x.key));
            const plan = slotSequence(
                ev.start,
                items,
                Math.round((ev.end - ev.start) / 60000),
            );
            if (!(await get().removeEventQuietly(ev))) return;
            for (const p of plan) {
                const task = findTask(p.key);
                if (task)
                    await get().setPlanning(
                        task,
                        offsetISO(p.start),
                        offsetISO(p.end),
                    );
            }
            get().pushUndo(t("undo.split"), () => get().restoreUndo(before));
        },
        /** A slot's length becomes the total of its tasks' own lengths (a task without one keeps its equal share). */
        async fitSlot(ev) {
            const items = get().slotItems(ev);
            const plan = slotSequence(
                ev.start,
                items,
                Math.round((ev.end - ev.start) / 60000),
            );
            const end = plan.length ? plan[plan.length - 1].end : ev.end;
            if (end.getTime() === ev.end.getTime()) return;
            const before = get().captureUndo(items.map((x) => x.key));
            await get().writeSlot(ev, items, undefined, {
                start: ev.start,
                end,
            });
            get().pushUndo(t("undo.fitted"), () => get().restoreUndo(before));
        },

        // Meetings (explicit links in the planning document).
        /**
         * Links a task to a meeting. With `index` (a drop at the insertion line, rows as drawn) every
         * task of the meeting gets its order number; without it the link has none (old order).
         */
        async linkMeeting(task, ev, index) {
            const cur = get().planning.meetings;
            const { meetings, plan } =
                index == null
                    ? linkToMeeting(cur, task, ev)
                    : placeInMeeting(
                          cur,
                          task,
                          ev,
                          index,
                          Object.fromEntries(allTasks().map((x) => [x.key, x])),
                      );
            const planning = { ...get().planning, meetings };
            set({ planning });
            docs.planning.change(planning);
            await get().removeFromAllSlots(task);
            await get().setPlanning(task, plan.ps, plan.pe);
        },
        /** Reorders the tasks inside a meeting (keys in their new order): order numbers in the links. */
        reorderMeeting(ev, keys) {
            const planning = {
                ...get().planning,
                meetings: orderMeeting(get().planning.meetings, ev, keys),
            };
            set({ planning });
            docs.planning.change(planning);
        },
        unlinkMeeting(key) {
            const planning = {
                ...get().planning,
                meetings: unlinkFromMeeting(get().planning.meetings, key),
            };
            set({ planning });
            docs.planning.change(planning);
        },
        /**
         * After loading: planning follows moved meetings; links to gone meetings are dropped. A link
         * whose calendar is not loaded is left alone (planning.js meetingLinkStep).
         */
        async reconcileMeetings() {
            const links = Object.entries(get().planning.meetings || {});
            if (!links.length) return;
            const { eventErrors } = get();
            for (const [key, link] of links) {
                const task = findTask(key);
                const step = meetingLinkStep(link, {
                    events: get().events,
                    calendars: get().calendars,
                    eventErrors,
                });
                if (step.action === "skip") continue;
                let ev = step.event;
                if (step.action === "fetch") {
                    try {
                        ev = await api.google.event(link.cal, link.ev);
                    } catch {
                        continue;
                    }
                }
                const check = checkMeetingLink(ev, task);
                if (check.action === "drop") get().unlinkMeeting(key);
                else if (check.action === "move" && task)
                    await get().setPlanning(task, check.ps, check.pe);
            }
        },

        // Time tracking.
        timeProjects: () =>
            get().settings.projects.filter(
                (p) =>
                    p.time &&
                    accountConnected(get().accounts, "notion", acctOf(p.time)),
            ),
        async loadTime({ ahead = false, fresh = false } = {}) {
            const toggl = get().loadToggl({ ahead, fresh });
            await get().loadNotionTime({ ahead, fresh });
            await toggl;
        },
        async loadNotionTime({ ahead = false, fresh = false } = {}) {
            const projects = get().timeProjects();
            if (!projects.length) {
                set({ entries: [], timeErrors: {} });
                return;
            }
            const r = range(ahead);
            const loaded = [];
            const timeErrors = {};
            await Promise.all(
                projects.map(async (p) => {
                    const cfg = p.time;
                    try {
                        const schema = await get().schemaFor(cfg.db);
                        const statusProp = schema.props.find(
                            (x) => x.name === cfg.status,
                        );
                        const statusType = statusProp
                            ? statusProp.type
                            : "status";
                        set((s) => ({
                            timeStatusType: {
                                ...s.timeStatusType,
                                [p.id]: statusType,
                            },
                        }));
                        const filter = {
                            or: [
                                {
                                    and: [
                                        {
                                            property: cfg.date,
                                            date: {
                                                on_or_after: ymd(
                                                    addDays(r.start, -1),
                                                ),
                                            },
                                        },
                                        {
                                            property: cfg.date,
                                            date: {
                                                before: ymd(addDays(r.end, 1)),
                                            },
                                        },
                                    ],
                                },
                                {
                                    property: cfg.status,
                                    [statusType]: { equals: cfg.running },
                                },
                            ],
                        };
                        const pages = await timeN(p).queryAll(
                            cfg.db,
                            { filter },
                            5,
                        );
                        loaded.push(
                            ...pages
                                .filter((pg) => !pg.archived)
                                .map((pg) => entryFromPage(pg, cfg, p.id))
                                .filter((e) => e.start),
                        );
                    } catch (e) {
                        timeErrors[p.id] = errText(e);
                    }
                }),
            );
            // A failed query never clears entries (or the running timer); Notion's lag after a start or
            // stop on this device is covered for a minute.
            const previous = get().entries;
            const { entries, stoppedElsewhere } = reconcileEntries({
                loaded: withQueued("notion", loaded, previous),
                previous,
                failed: Object.keys(timeErrors),
                recentlyStarted,
                recentlyStopped,
                now: Date.now(),
                preferredId: get().activeTimerId,
            });
            // The entries of the weeks loaded before stay (never an old running timer).
            const from = dayStart(addDays(r.start, -1));
            const to = dayStart(addDays(r.end, 1));
            set({
                entries: mergeLoaded(
                    previous,
                    entries,
                    from,
                    to,
                    spanAfter(from, to, fresh),
                    { keep: (e) => !e.running },
                ),
                timeErrors,
            });
            if (
                stoppedElsewhere &&
                projects.some((p) => p.id === stoppedElsewhere.projectId)
            )
                toast(t("timer.stoppedElsewhere"));
        },
        running: () => currentRunning(get().entries, get().activeTimerId),

        // Toggl Track (spec section 3, "Toggl Track").
        /** The projects with Toggl whose Toggl account is connected. */
        togglProjects: () =>
            get().settings.projects.filter(
                (p) =>
                    p.toggl &&
                    accountConnected(get().accounts, "toggl", acctOf(p.toggl)),
            ),
        /** A Toggl workspace's projects, kept 6 hours (names, and which client each belongs to). */
        async togglWorkspaceProjects(wid, { fresh = false, acct = "0" } = {}) {
            const key = `${acct}:${wid}`;
            const cached = togglProjectsCache.get(key);
            if (cached && !fresh && Date.now() - cached.at < TOGGL_PROJECTS_MS)
                return cached.list;
            const list = await TG(acct).projects(wid);
            togglProjectsCache.set(key, { at: Date.now(), list });
            return list;
        },
        /** The active tasks of a Toggl project (none on a free plan, or when Toggl refuses). */
        togglTasks: (wid, pid, acct = "0") =>
            pid
                ? TG(acct)
                      .tasks(wid, pid)
                      .catch(() => [])
                : Promise.resolve([]),
        togglWorkspaces: (acct) => TG(acct).workspaces(),
        togglClients: (wid, acct) => TG(acct).clients(wid),
        /**
         * Toggl's entries for the loaded range: one call per Toggl account that a project uses,
         * each throttled for Toggl's hourly limit. An account that isn't loaded now keeps its entries.
         */
        async loadToggl({ force = false, ahead = false, fresh = false } = {}) {
            const projects = get().togglProjects();
            if (!projects.length) {
                if (
                    get().togglEntries.length ||
                    Object.keys(get().togglErrors).length
                )
                    set({ togglEntries: [], togglErrors: {} });
                return;
            }
            const r = range(ahead);
            const from = dayStart(addDays(r.start, -1));
            const to = dayStart(addDays(r.end, 2));
            const byAcct = new Map();
            for (const p of projects)
                byAcct.set(acctOf(p.toggl), [
                    ...(byAcct.get(acctOf(p.toggl)) || []),
                    p,
                ]);
            const results = await Promise.all(
                [...byAcct].map(async ([acct, list]) => {
                    const key = `${from.toISOString()}|${to.toISOString()}|${list.map((p) => `${p.id}:${p.toggl.workspaceId}:${p.toggl.scope}:${p.toggl.id}`).join(",")}`;
                    if (
                        !shouldLoad(togglLast.get(acct), key, Date.now(), force)
                    )
                        return { acct, list, skipped: true };
                    togglLast.set(acct, { key, at: Date.now() });
                    try {
                        const raws = await TG(acct).timeEntries(from, to);
                        const byWs = {};
                        for (const wid of new Set(
                            list.map((p) => p.toggl.workspaceId),
                        )) {
                            byWs[wid] = await get()
                                .togglWorkspaceProjects(wid, { acct })
                                .catch(
                                    () =>
                                        togglProjectsCache.get(`${acct}:${wid}`)
                                            ?.list || [],
                                );
                        }
                        return {
                            acct,
                            list,
                            entries: mapTogglEntries(raws, list, byWs, acct),
                        };
                    } catch (e) {
                        return {
                            acct,
                            list,
                            error: isTogglLimit(e)
                                ? t("toggl.limit")
                                : errText(e),
                        };
                    }
                }),
            );
            const ids = new Set(projects.map((p) => p.id));
            set((s) => {
                const errors = { ...s.togglErrors };
                let entries = s.togglEntries.filter((e) =>
                    ids.has(e.projectId),
                );
                for (const res of results) {
                    if (res.skipped) continue;
                    for (const p of res.list) delete errors[p.id];
                    // A refused call keeps what is shown.
                    if (res.error)
                        for (const p of res.list) errors[p.id] = res.error;
                    else {
                        // This account's entries of the weeks loaded before stay next to the new ones.
                        const mine = entries.filter(
                            (e) => (e.acct || "0") === res.acct,
                        );
                        const kept = mergeLoaded(
                            mine,
                            res.entries,
                            from,
                            to,
                            spanAfter(from, to, fresh),
                            { keep: (e) => !e.running },
                        );
                        entries = [
                            ...entries.filter(
                                (e) => (e.acct || "0") !== res.acct,
                            ),
                            ...kept,
                        ];
                    }
                }
                for (const id of Object.keys(errors))
                    if (!ids.has(id)) delete errors[id];
                return { togglEntries: entries, togglErrors: errors };
            });
        },
        /**
         * Saves an edited Toggl entry (description, Toggl project, start and, when stopped, end). The
         * answer replaces the entry in the list; Toggl is not loaded again (its hourly limit).
         */
        async saveTogglEntry(
            entry,
            {
                description,
                togglProjectId,
                taskId = null,
                billable,
                start,
                end,
            },
        ) {
            try {
                const body = togglEntryBody({
                    description,
                    projectId: togglProjectId,
                    taskId,
                    billable,
                    start,
                    end,
                    running: entry.running,
                });
                const raw = await TG(entry.acct).updateEntry(
                    entry.workspaceId,
                    entry.togglId,
                    body,
                );
                const list = get()
                    .togglProjects()
                    .filter((p) => acctOf(p.toggl) === (entry.acct || "0"));
                const byWs = {
                    [entry.workspaceId]: await get()
                        .togglWorkspaceProjects(entry.workspaceId, {
                            acct: entry.acct || "0",
                        })
                        .catch(() => []),
                };
                const [updated] = mapTogglEntries(
                    [raw],
                    list,
                    byWs,
                    entry.acct || "0",
                );
                set((s) => ({
                    togglEntries: replaceTogglEntry(
                        s.togglEntries,
                        entry.id,
                        updated || null,
                    ),
                    timeBoard: {
                        ...s.timeBoard,
                        entries: replaceTogglEntry(
                            s.timeBoard.entries,
                            entry.id,
                            updated || null,
                        ),
                    },
                }));
                // Moved to a Toggl project outside this Planner project's scope: it leaves the list.
                if (!updated) set({ panel: null });
                return true;
            } catch (e) {
                toast(
                    isTogglLimit(e)
                        ? t("toggl.limit")
                        : t("toast.saveFailed", { error: errText(e) }),
                    "error",
                );
                return false;
            }
        },
        /**
         * Starts a Toggl timer for a Planner project with Toggl (a running Toggl timer of that account
         * is stopped by Toggl itself). The answer goes into the lists; Toggl is not loaded again.
         */
        async startTogglTimer({
            projectId,
            description = "",
            togglProjectId,
            taskId = null,
            billable,
            start,
        }) {
            const project = get().settings.projects.find(
                (p) => p.id === projectId,
            );
            const cfg = project && project.toggl;
            if (!cfg) return false;
            const acct = acctOf(cfg);
            try {
                const wsProjects = await get()
                    .togglWorkspaceProjects(cfg.workspaceId, { acct })
                    .catch(() => []);
                const pid =
                    togglProjectId !== undefined
                        ? togglProjectId
                        : startProjectId(cfg, wsProjects);
                const raw = await TG(acct).startEntry(
                    cfg.workspaceId,
                    togglStartBody({
                        workspaceId: cfg.workspaceId,
                        description,
                        projectId: pid,
                        taskId,
                        billable: startBillable(billable, pid, wsProjects),
                        start: start || new Date(),
                    }),
                );
                const list = get()
                    .togglProjects()
                    .filter((p) => acctOf(p.toggl) === acct);
                const [entry] = mapTogglEntries(
                    [raw],
                    list,
                    { [cfg.workspaceId]: wsProjects },
                    acct,
                );
                if (entry) {
                    // Toggl stops this account's other running timer: show that one as stopped.
                    const stopOthers = (l) =>
                        l.map((e) =>
                            e.running &&
                            e.source === "toggl" &&
                            (e.acct || "0") === acct &&
                            e.id !== entry.id
                                ? { ...e, running: false, end: entry.start }
                                : e,
                        );
                    set((s) => ({
                        togglEntries: replaceTogglEntry(
                            stopOthers(s.togglEntries),
                            entry.id,
                            entry,
                        ),
                        timeBoard: {
                            ...s.timeBoard,
                            entries: replaceTogglEntry(
                                stopOthers(s.timeBoard.entries),
                                entry.id,
                                entry,
                            ),
                        },
                    }));
                }
                return true;
            } catch (e) {
                toast(
                    isTogglLimit(e)
                        ? t("toggl.limit")
                        : t("toast.saveFailed", { error: errText(e) }),
                    "error",
                );
                return false;
            }
        },
        /** Stops a running Toggl timer now. */
        async stopTogglTimer(entry) {
            try {
                const raw = await TG(entry.acct).stopEntry(
                    entry.workspaceId,
                    entry.togglId,
                );
                const end = raw && raw.stop ? new Date(raw.stop) : new Date();
                const stopped = { ...entry, running: false, end };
                set((s) => ({
                    togglEntries: replaceTogglEntry(
                        s.togglEntries,
                        entry.id,
                        stopped,
                    ),
                    timeBoard: {
                        ...s.timeBoard,
                        entries: replaceTogglEntry(
                            s.timeBoard.entries,
                            entry.id,
                            stopped,
                        ),
                    },
                }));
                return true;
            } catch (e) {
                toast(
                    isTogglLimit(e)
                        ? t("toggl.limit")
                        : t("toast.saveFailed", { error: errText(e) }),
                    "error",
                );
                return false;
            }
        },
        /** Deletes a Toggl entry after a yes/no question. */
        async deleteTogglEntry(entry) {
            const ok = await get().ask({
                title: t("toggl.deleteTitle"),
                body: t("toggl.deleteBody", {
                    title: entry.description || t("timer.noDescription"),
                }),
                options: [
                    { value: true, label: t("common.delete"), danger: true },
                ],
                cancel: true,
            });
            if (!ok) return false;
            try {
                await TG(entry.acct).deleteEntry(
                    entry.workspaceId,
                    entry.togglId,
                );
            } catch (e) {
                // Already gone in Toggl: it leaves the list all the same.
                if (e.status !== 404) {
                    toast(
                        isTogglLimit(e)
                            ? t("toggl.limit")
                            : t("toast.saveFailed", { error: errText(e) }),
                        "error",
                    );
                    return false;
                }
            }
            set((s) => ({
                togglEntries: replaceTogglEntry(s.togglEntries, entry.id, null),
                timeBoard: {
                    ...s.timeBoard,
                    entries: replaceTogglEntry(
                        s.timeBoard.entries,
                        entry.id,
                        null,
                    ),
                },
                panel: null,
            }));
            return true;
        },
        /** "Hier verdergaan": with several running timers, this device shows and stops this one. */
        continueHere(entry) {
            get().platform.storage.set(ACTIVE_TIMER_KEY, entry.id);
            set({
                activeTimerId: entry.id,
                panel: { type: "time", id: entry.id },
            });
        },
        /** The last 15 stopped entries over all time projects (Time Tracker's "Recent"); a failed load keeps the old list. */
        async loadRecent() {
            const projects = get().timeProjects();
            if (!projects.length) {
                set({ recent: { list: [], loading: false, error: null } });
                return;
            }
            set((s) => ({ recent: { ...s.recent, loading: true } }));
            let error = null;
            const lists = await Promise.all(
                projects.map(async (p) => {
                    try {
                        const schema = await get().schemaFor(p.time.db);
                        const statusType =
                            (
                                schema.props.find(
                                    (x) => x.name === p.time.status,
                                ) || {}
                            ).type || "status";
                        const pages = await timeN(p).query(
                            p.time.db,
                            recentQuery(p.time, statusType),
                        );
                        return pages
                            .filter((pg) => !pg.archived)
                            .map((pg) => entryFromPage(pg, p.time, p.id));
                    } catch (e) {
                        error = errText(e);
                        return get().recent.list.filter(
                            (x) => x.projectId === p.id,
                        );
                    }
                }),
            );
            set({
                recent: {
                    list: mergeRecent([
                        withQueued("notion", lists.flat(), [
                            ...get().recent.list,
                            ...get().entries,
                        ]),
                    ]),
                    loading: false,
                    error,
                },
            });
        },
        /**
         * The Tijd tab's entries: every Notion time database and Toggl Track project, queried for the
         * chosen period. A failed project keeps what it showed; Toggl's hourly limit is respected.
         */
        async loadTimeBoard({ force = false } = {}) {
            const s = get();
            const { from, to } = periodRange(
                s.device.timePeriod,
                new Date(),
                s.settings.weekStart,
            );
            const key = `${from.getTime()}-${to.getTime()}`;
            const sameKey = s.timeBoard.key === key;
            set((x) => ({
                timeBoard: {
                    ...x.timeBoard,
                    key,
                    loading: true,
                    entries: sameKey ? x.timeBoard.entries : [],
                    errors: sameKey ? x.timeBoard.errors : {},
                },
            }));
            const errors = {};
            const lists = await Promise.all(
                get()
                    .timeProjects()
                    .map(async (p) => {
                        try {
                            const pages = await timeN(p).queryAll(
                                p.time.db,
                                periodQuery(p.time, from, to),
                                10,
                            );
                            return pages
                                .filter((pg) => !pg.archived)
                                .map((pg) => entryFromPage(pg, p.time, p.id))
                                .filter((e) => e.start);
                        } catch (e) {
                            errors[p.id] = errText(e);
                            return get().timeBoard.entries.filter(
                                (x) => x.projectId === p.id,
                            );
                        }
                    }),
            );
            const toggl = get().togglProjects();
            const byAcct = new Map();
            for (const p of toggl)
                byAcct.set(acctOf(p.toggl), [
                    ...(byAcct.get(acctOf(p.toggl)) || []),
                    p,
                ]);
            const togglLists = await Promise.all(
                [...byAcct].map(async ([acct, list]) => {
                    const tkey = `board|${key}|${list.map((p) => p.id).join(",")}`;
                    const kept = () =>
                        get().timeBoard.entries.filter(
                            (x) =>
                                x.source === "toggl" &&
                                list.some((p) => p.id === x.projectId),
                        );
                    if (
                        !shouldLoad(
                            togglBoardLast.get(acct),
                            tkey,
                            Date.now(),
                            force,
                        )
                    )
                        return kept();
                    togglBoardLast.set(acct, { key: tkey, at: Date.now() });
                    try {
                        const raws = await TG(acct).timeEntries(from, to);
                        const byWs = {};
                        for (const wid of new Set(
                            list.map((p) => p.toggl.workspaceId),
                        )) {
                            byWs[wid] = await get()
                                .togglWorkspaceProjects(wid, { acct })
                                .catch(
                                    () =>
                                        togglProjectsCache.get(`${acct}:${wid}`)
                                            ?.list || [],
                                );
                        }
                        return mapTogglEntries(raws, list, byWs, acct);
                    } catch (e) {
                        for (const p of list)
                            errors[p.id] = isTogglLimit(e)
                                ? t("toggl.limit")
                                : errText(e);
                        return kept();
                    }
                }),
            );
            if (get().timeBoard.key !== key) return;
            set({
                timeBoard: {
                    key,
                    entries: [
                        ...withQueued("notion", lists.flat(), get().entries),
                        ...togglLists.flat(),
                    ],
                    loading: false,
                    errors,
                },
            });
            await get().loadLinkedTasks({ fresh: force });
        },
        /**
         * The titles of related Notion pages (`keys`: page key -> the Notion account to read it with)
         * that are not known yet: at most 60 pages a time, 4 at once. One that fails stays unnamed.
         */
        async loadPageTitles(keys) {
            const known = get().pageTitles;
            const missing = [...keys]
                .filter(([k]) => !(k in known) && !titlesAsked.has(k))
                .slice(0, 60);
            if (!missing.length) return;
            for (const [k] of missing) titlesAsked.add(k);
            const found = {};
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
            if (Object.keys(found).length)
                set((s) => ({ pageTitles: { ...s.pageTitles, ...found } }));
        },
        /** A Notion account's people (not bots), once per 5 minutes; their names go into `notionPeople`. */
        async loadPeople(acct = "0") {
            const users = await cachedOption(`users:${acct}`, () =>
                lastKnown(`users:${acct}`, () => N(acct).users()),
            );
            const found = usersMap(users);
            if (
                Object.entries(found).some(
                    ([id, name]) => get().notionPeople[id] !== name,
                )
            )
                set((s) => ({ notionPeople: { ...s.notionPeople, ...found } }));
            return users;
        },
        /** The pages a relation property can point to (not complete), for a new task's relation field. */
        relationOptions: (acct, dbId) =>
            cachedOption(`rel:${acct}:${dbId}`, () =>
                lastKnown(`rel:${acct}:${dbId}`, () =>
                    N(acct).relationPages(dbId),
                ),
            ),
        /**
         * The Notion tasks Tijd's entries are logged on that Taken has not loaded (complete ones, other
         * people's), so Tijd's filter offers their status and properties too. At most 60 pages a time;
         * one that fails is not asked again until a refresh.
         */
        async loadLinkedTasks({ fresh = false } = {}) {
            const fetched = fresh ? {} : get().linkedTasks;
            const entries = [...get().timeBoard.entries, ...get().entries];
            const missing = missingLinked(
                entries,
                linkedMap(allTasks(), fetched),
            ).slice(0, 60);
            if (!missing.length) {
                if (fresh) set({ linkedTasks: fetched });
                return;
            }
            const projectOf = new Map();
            for (const e of entries)
                for (const id of e.taskIds || [])
                    if (!projectOf.has(id)) projectOf.set(id, e.projectId);
            const found = {};
            for (let i = 0; i < missing.length; i += 4) {
                await Promise.all(
                    missing.slice(i, i + 4).map(async (id) => {
                        try {
                            const page = await timeN(projectOf.get(id)).page(
                                id,
                            );
                            found[pageKey(id)] =
                                page && !page.archived
                                    ? notionFacets(page.properties)
                                    : [];
                        } catch {
                            found[pageKey(id)] = [];
                        }
                    }),
                );
            }
            set({ linkedTasks: { ...fetched, ...found } });
        },
        /** The Tijd tab's period (this week, this month, or two chosen days), then its entries. */
        setTimePeriod(period) {
            get().setDevice({ timePeriod: normalizePeriod(period) });
            get().loadTimeBoard();
        },
        /** A tab of the top bar; Tijd loads its period when opened. */
        setMain(main) {
            if (!MAIN_TABS.includes(main)) return;
            get().setDevice({ main });
            if (main === "time") get().loadTimeBoard();
        },
        /** ▶ on an entry: a new timer with the same project, description, task, opdracht and extra values. */
        restartEntry(entry) {
            const d = restartDetails(entry);
            return get().startTimer({
                projectId: d.projectId,
                description: d.description,
                taskPageId: d.taskPageId,
                opdrachtId: d.opdrachtId,
                extraValues: d.extraValues,
            });
        },
        projectOfTask: (task) =>
            get().settings.projects.find((p) => p.id === task.projectId) ||
            null,

        /** The extra fields of a project's time database with their live types (no options), and how many can't be shown. */
        async extraTypes(project) {
            const cfg = project && project.time;
            if (!cfg || !cfg.extraProps || !cfg.extraProps.length)
                return { defs: [], missing: 0 };
            return extraFieldDefs(
                cfg.extraProps,
                await get().schemaFor(cfg.db),
            );
        },
        /** The same with the options of each field: select/status from the schema, people and related pages from Notion. */
        async extraDefs(project) {
            const { defs, missing } = await get().extraTypes(project);
            let optionsFailed = false;
            const full = await Promise.all(
                defs.map(async (d) => {
                    try {
                        const acct = acctOf(project.time);
                        if (d.type === "people")
                            return {
                                ...d,
                                options: await get().loadPeople(acct),
                            };
                        if (d.type === "relation" && d.relationDb)
                            return {
                                ...d,
                                options: await cachedOption(
                                    `rel:${acct}:${d.relationDb}`,
                                    () =>
                                        lastKnown(
                                            `rel:${acct}:${d.relationDb}`,
                                            () =>
                                                N(acct).relationPages(
                                                    d.relationDb,
                                                ),
                                        ),
                                ),
                            };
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
            set((s) => ({
                entries: s.entries.filter((e) => e.id !== entry.id),
                recent: {
                    ...s.recent,
                    list: s.recent.list.filter((e) => e.id !== entry.id),
                },
                panel:
                    s.panel &&
                    (s.panel.id === entry.id || s.panel.entryId === entry.id)
                        ? null
                        : s.panel,
            }));
            await get().ask({
                title: t("timer.pageGoneTitle"),
                body: `${t("timer.pageGoneBody")} ${t("timer.pageGoneHint")}`,
                options: [
                    { value: true, label: t("common.close"), primary: true },
                ],
            });
        },

        /** Starts a timer; another running timer is stopped first after "Timer wisselen?". */
        async startTimer({
            projectId,
            description,
            task = null,
            taskPageId: taskPage = null,
            opdrachtId = null,
            start = null,
            extraValues = null,
        }) {
            const project = get().settings.projects.find(
                (p) => p.id === projectId,
            );
            if (!project || !project.time) {
                toast(t("timer.noConfig"), "error");
                return false;
            }
            const current = get().running();
            if (current) {
                const ok = await get().ask({
                    title: t("timer.switchTitle"),
                    body: t("timer.switchBody", {
                        title: current.description || t("timer.noDescription"),
                    }),
                    options: [
                        {
                            value: true,
                            label: t("timer.switch"),
                            primary: true,
                        },
                    ],
                    cancel: true,
                });
                if (!ok) return false;
                const stopped = await get().stopTimer(current, {});
                if (!stopped) return false;
            }
            const cfg = project.time;
            const statusType = get().timeStatusType[project.id] || "status";
            const taskPageId =
                task && task.src === "notion" ? task.id : taskPage;
            try {
                // Without values (a start from a task), the fields' default values are written, as on Android.
                let extra = {};
                if (extraValues)
                    extra = extraProperties(
                        (await get().extraTypes(project)).defs,
                        extraValues,
                    );
                else if ((project.time.extraProps || []).length)
                    extra = await get()
                        .extraTypes(project)
                        .then(
                            (x) =>
                                extraProperties(
                                    x.defs,
                                    initialExtraValues(x.defs),
                                ),
                            () => ({}),
                        );
                const page = await timeN(project).create(
                    cfg.db,
                    startProperties(cfg, statusType, {
                        description: description ?? (task ? task.title : ""),
                        start: start || new Date(),
                        taskPageId,
                        opdrachtId,
                        extra,
                        dateFormat: get().settings.dateFormat,
                    }),
                );
                const entry = {
                    ...entryFromPage(page, cfg, project.id),
                    taskKey: task ? task.key : null,
                };
                recentlyStarted.set(entry.id, Date.now());
                get().platform.storage.set(LAST_TIME_PROJECT_KEY, project.id);
                // The new timer is this device's timer, also when other timers still run.
                get().platform.storage.set(ACTIVE_TIMER_KEY, entry.id);
                set((s) => ({
                    entries: [
                        ...s.entries.filter((e) => e.id !== entry.id),
                        entry,
                    ],
                    activeTimerId: entry.id,
                }));
                // A timer started offline is told to the phones once it has its real id (remapId).
                if (!isTempId(entry.id)) timerPush?.started(entry);
                return true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return false;
            }
        },
        /**
         * Stops a timer. Returns false when the stop needs input (the stop dialog opens: a required
         * description, an opdracht or a required extra field). `extraValues` are written with the stop.
         */
        async stopTimer(
            entry,
            { description, opdrachtId, end = null, extraValues } = {},
        ) {
            const project = get().settings.projects.find(
                (p) => p.id === entry.projectId,
            );
            if (!project || !project.time) return false;
            const cfg = project.time;
            let opdracht = opdrachtId ?? entry.opdrachtIds[0] ?? null;
            const desc = description ?? entry.description;
            if (cfg.opdracht && !opdracht) {
                try {
                    const schema = await get().schemaFor(cfg.db);
                    const rel = schema.props.find(
                        (x) => x.name === cfg.opdracht,
                    );
                    if (rel && rel.relationDb) {
                        const options = await get().notionOptions(
                            rel.relationDb,
                            acctOf(project.time),
                        );
                        const remembered = (get().platform.storage.get(
                            OPDRACHT_KEY,
                        ) || {})[entry.taskIds[0] || "none"];
                        opdracht = pickOpdracht(options, remembered);
                    }
                } catch {
                    opdracht = null;
                }
            }
            const defs = await get()
                .extraTypes(project)
                .then(
                    (x) => x.defs,
                    () => [],
                );
            let values = extraValues ?? entry.extraValues ?? {};
            // A required relation (an opdracht) with one active page is filled in without asking.
            if (
                defs.some(
                    (d) =>
                        d.type === "relation" &&
                        d.required &&
                        missingRequired([d], values).length,
                )
            ) {
                const full = await get()
                    .extraDefs(project)
                    .then(
                        (x) => x.defs,
                        () => defs,
                    );
                const filled = autoFillRelations(full, values);
                if (Object.keys(filled).some((k) => filled[k] !== values[k])) {
                    values = filled;
                    extraValues = filled;
                }
            }
            if (
                stopBlocker(cfg, {
                    description: desc,
                    opdrachtId: opdracht,
                    missingExtra: missingRequired(defs, values),
                })
            ) {
                set({
                    panel: {
                        type: "stop",
                        entryId: entry.id,
                        end: end ? end.getTime() : null,
                    },
                });
                return false;
            }
            const stopEnd = end || new Date();
            try {
                const extra = extraValues
                    ? extraProperties(defs, extraValues, { clear: true })
                    : {};
                await timeN(project).update(
                    entry.id,
                    stopProperties(
                        cfg,
                        get().timeStatusType[project.id] || "status",
                        {
                            start: entry.start,
                            end: stopEnd,
                            description: desc,
                            opdrachtId: opdracht,
                            extra,
                            dateFormat: get().settings.dateFormat,
                        },
                    ),
                );
                if (opdracht) {
                    const mem = get().platform.storage.get(OPDRACHT_KEY) || {};
                    mem[entry.taskIds[0] || "none"] = opdracht;
                    get().platform.storage.set(OPDRACHT_KEY, mem);
                }
                const r = roundEntry(entry.start, stopEnd, cfg.roundingMinutes);
                const stopped = {
                    ...entry,
                    description: desc,
                    start: r.start,
                    end: r.end,
                    running: false,
                    opdrachtIds: opdracht ? [opdracht] : entry.opdrachtIds,
                    extraValues: {
                        ...entry.extraValues,
                        ...(extraValues || {}),
                    },
                };
                recentlyStarted.delete(entry.id);
                recentlyStopped.set(entry.id, {
                    at: Date.now(),
                    entry: stopped,
                });
                set((s) => ({
                    entries: s.entries.map((e) =>
                        e.id === entry.id ? stopped : e,
                    ),
                }));
                if (entry.running) timerPush?.stopped(entry.id);
                await Promise.all([get().loadTime(), get().loadRecent()]);
                return true;
            } catch (e) {
                if (isPageGone(e)) {
                    await get().pageGone(entry);
                    return false;
                }
                // The timer keeps running; Retry tries the same stop again.
                toast(t("timer.stopFailed", { error: errText(e) }), "error", {
                    label: t("common.retry"),
                    run: () =>
                        get().stopTimer(entry, {
                            description,
                            opdrachtId,
                            end,
                            extraValues,
                        }),
                });
                return false;
            }
        },
        async saveEntry(
            entry,
            { description, start, end, opdrachtId, extraValues },
        ) {
            const project = get().settings.projects.find(
                (p) => p.id === entry.projectId,
            );
            if (!project || !project.time) return false;
            try {
                const extra = extraValues
                    ? extraProperties(
                          (await get().extraTypes(project)).defs,
                          extraValues,
                          { clear: true },
                      )
                    : {};
                await timeN(project).update(
                    entry.id,
                    editProperties(project.time, {
                        description,
                        start,
                        end: entry.running ? null : end,
                        opdrachtId,
                        extra,
                        dateFormat: get().settings.dateFormat,
                    }),
                );
                const edit = (e) =>
                    e.id === entry.id
                        ? {
                              ...e,
                              description,
                              start,
                              ...(entry.running ? {} : { end }),
                              ...(extraValues
                                  ? {
                                        extraValues: {
                                            ...e.extraValues,
                                            ...extraValues,
                                        },
                                    }
                                  : {}),
                          }
                        : e;
                set((s) => ({
                    entries: s.entries.map(edit),
                    recent: { ...s.recent, list: s.recent.list.map(edit) },
                }));
                if (entry.running)
                    timerPush?.changed({
                        ...entry,
                        description: description || "",
                        start: start || entry.start,
                        opdrachtIds:
                            opdrachtId === undefined
                                ? entry.opdrachtIds
                                : opdrachtId
                                  ? [opdrachtId]
                                  : [],
                    });
                await Promise.all([get().loadTime(), get().loadRecent()]);
                return true;
            } catch (e) {
                if (isPageGone(e)) await get().pageGone(entry);
                else
                    toast(
                        t("toast.saveFailed", { error: errText(e) }),
                        "error",
                    );
                return false;
            }
        },
        /**
         * Saves part of a running timer while it is being edited (description, start and/or extra
         * fields), without reloading, so the form keeps what is being typed.
         */
        async autoSaveEntry(entry, { description, start, extraValues }) {
            const project = get().settings.projects.find(
                (p) => p.id === entry.projectId,
            );
            if (!project || !project.time) return false;
            try {
                const extra = extraValues
                    ? extraProperties(
                          (await get().extraTypes(project)).defs,
                          extraValues,
                          { clear: true },
                      )
                    : {};
                await timeN(project).update(
                    entry.id,
                    editProperties(project.time, {
                        description,
                        start,
                        extra,
                        titleStart: start || entry.start,
                        dateFormat: get().settings.dateFormat,
                    }),
                );
                set((s) => ({
                    entries: s.entries.map((e) =>
                        e.id === entry.id
                            ? {
                                  ...e,
                                  ...(description !== undefined
                                      ? { description: description.trim() }
                                      : {}),
                                  ...(start ? { start } : {}),
                                  ...(extraValues
                                      ? {
                                            extraValues: {
                                                ...e.extraValues,
                                                ...extraValues,
                                            },
                                        }
                                      : {}),
                              }
                            : e,
                    ),
                }));
                return true;
            } catch (e) {
                if (isPageGone(e)) await get().pageGone(entry);
                else
                    toast(
                        t("toast.saveFailed", { error: errText(e) }),
                        "error",
                    );
                return false;
            }
        },
        async createEntry({
            projectId,
            description,
            start,
            end,
            opdrachtId = null,
        }) {
            const project = get().settings.projects.find(
                (p) => p.id === projectId,
            );
            if (!project || !project.time) return false;
            const cfg = project.time;
            const statusType = get().timeStatusType[project.id] || "status";
            try {
                const dateFormat = get().settings.dateFormat;
                const props = {
                    ...startProperties(cfg, statusType, {
                        description,
                        start,
                        opdrachtId,
                        dateFormat,
                    }),
                    ...stopProperties(
                        { ...cfg, roundingMinutes: 0 },
                        statusType,
                        { start, end, opdrachtId, dateFormat },
                    ),
                };
                const page = await timeN(project).create(cfg.db, props);
                // Made offline: shown as made here until it is sent.
                if (page && isTempId(page.id))
                    set((s) => ({
                        entries: [
                            ...s.entries,
                            entryFromPage(page, cfg, project.id),
                        ],
                    }));
                else await Promise.all([get().loadTime(), get().loadRecent()]);
                return true;
            } catch (e) {
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
                return false;
            }
        },
        // Deleting a running timer cancels it; required fields never block this.
        async deleteEntry(entry) {
            const keys = deleteConfirmKeys(entry);
            const ok = await get().ask({
                title: t(keys.title),
                body: t(keys.body),
                options: [{ value: true, label: t(keys.action), danger: true }],
                cancel: true,
            });
            if (!ok) return false;
            try {
                await timeN(entry.projectId).archive(entry.id);
                recentlyStarted.delete(entry.id);
                if (entry.running) timerPush?.stopped(entry.id);
                set((s) => ({
                    entries: s.entries.filter((e) => e.id !== entry.id),
                    recent: {
                        ...s.recent,
                        list: s.recent.list.filter((e) => e.id !== entry.id),
                    },
                    timeBoard: {
                        ...s.timeBoard,
                        entries: s.timeBoard.entries.filter(
                            (e) => e.id !== entry.id,
                        ),
                    },
                    panel: null,
                }));
                return true;
            } catch (e) {
                if (isPageGone(e)) {
                    set((s) => ({
                        entries: s.entries.filter((x) => x.id !== entry.id),
                        recent: {
                            ...s.recent,
                            list: s.recent.list.filter(
                                (x) => x.id !== entry.id,
                            ),
                        },
                        panel: null,
                    }));
                    return true;
                }
                toast(t("toast.saveFailed", { error: errText(e) }), "error");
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
                if (action === "enable") await api.calsync.enable();
                if (action === "disable") await api.calsync.disable();
            } catch (e) {
                toast(t("calsync.tokenFailed", { error: errText(e) }), "error");
            }
            return next;
        },
        calsyncApi: () => api.calsync,
        gtaskTimesApi: () => api.gtasktimes,
        /** Reads Google's times (at most every 5 minutes unless `force`) and puts them on the tasks. */
        async loadGtaskTimes(force = false) {
            if (!api || !get().accounts.google.connected) return null;
            if (!force && Date.now() - gttAt < GTT_EVERY_MS)
                return get().gtaskTimes;
            gttAt = Date.now();
            try {
                const answer = await api.gtasktimes.tasks();
                gttIndex = answer.connected ? timesIndex(answer.tasks) : null;
                gttTimes = answer.connected ? answer.tasks || {} : null;
                set({ gtaskTimes: answer });
            } catch (e) {
                // 410: Google no longer accepts the sign-in and the server forgot it.
                if (e.status === 410) {
                    gttIndex = null;
                    gttTimes = null;
                    set({ gtaskTimes: { connected: false, expired: true } });
                } else {
                    set((s) => ({
                        gtaskTimes: {
                            ...(s.gtaskTimes || { connected: false }),
                            error: e,
                        },
                    }));
                }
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
            if (
                !answer ||
                !googleTimeWritable(task, answer.connected, gttIndex)
            ) {
                toast(t("gtt.timeNotSaved"), "error");
                return false;
            }
            const day = isDateOnly(ps) ? ps : ymd(parseAny(ps));
            const time = isDateOnly(ps) ? null : hm(parseAny(ps));
            try {
                await api.gtasktimes.setTime(
                    task.id,
                    day,
                    time,
                    Intl.DateTimeFormat().resolvedOptions().timeZone,
                );
                // What Google holds now, so the next match doesn't put the old time back.
                const entry = gttIndex.byId.get(task.id);
                if (entry) {
                    Object.assign(entry, {
                        date: day,
                        time,
                        at: time
                            ? Math.round(parseAny(ps).getTime() / 1000)
                            : null,
                    });
                    gttIndex = timesIndex(answer.tasks);
                }
                return true;
            } catch (e) {
                toast(
                    t("gtt.writeFailed", { error: t(gttErrorKey(e)) }),
                    "error",
                );
                return false;
            }
        },
        /** After connecting or disconnecting: read again and reload the tasks so no old time stays. */
        async gtaskTimesChanged() {
            await get().loadGtaskTimes(true);
            return get().loadTasks();
        },
        gtasksTasks: () => allTasks().filter((x) => x.src === "gtasks"),
        gtasksSources: () =>
            get().settings.projects.flatMap((p) =>
                p.sources.filter((x) => x.type === "gtasks"),
            ),
        async runCalsync() {
            const saved = await docs.settings.flush();
            if (!saved) {
                toast(t("calsync.notSaved"), "error");
                return;
            }
            try {
                const r = await api.calsync.run();
                toast(
                    t("calsync.result", {
                        created: r.created || 0,
                        updated: r.updated || 0,
                        deleted: r.deleted || 0,
                    }) + (r.incomplete ? ` ${t("calsync.incomplete")}` : ""),
                );
            } catch (e) {
                toast(
                    e.code === "busy"
                        ? t("calsync.busy")
                        : t("calsync.runFailed", { error: errText(e) }),
                    "error",
                );
            }
        },
    };
});

// The tray (Windows) shows the running timer.
useStore.subscribe((s, prev) => {
    if (
        (s.entries === prev.entries &&
            s.activeTimerId === prev.activeTimerId) ||
        !s.platform
    )
        return;
    const r = currentRunning(s.entries, s.activeTimerId);
    s.platform.setTimerState(
        r
            ? {
                  running: true,
                  description: r.description,
                  startedAt: r.start.getTime(),
                  color: s.settings.projects?.find((p) => p.id === r.projectId)
                      ?.color,
              }
            : { running: false },
    );
});

// Re-apply ClickUp plans whenever the planning document changes (another device saved).
useStore.subscribe((s, prev) => {
    if (
        s.planning !== prev.planning &&
        s.planning.plans !== prev.planning.plans
    )
        s.applyPlans();
});

// Keep the offline copy up to date with every change, so the app opens offline as it was left.
useStore.subscribe((s, prev) => {
    if (s.ready && CACHED.some((k) => s[k] !== prev[k])) s.saveCacheSoon();
});

// The one calendar view (lib/calendarStage.js): the full month and one week with its hours, or on a phone
// the small month over the list of days and one day with its hours. Events, slots with their tasks,
// every other event with its linked tasks, loose planned tasks, the now line and the time lane.
import { eventColor } from "../lib/eventStyle.js";
import { dateTap } from "../lib/dateTap.js";
import { placeName, statusKind } from "../lib/statusEvents.js";
import { memo, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import {
    Airplane16Regular,
    Building16Regular,
    CalendarLtr16Regular,
    CheckmarkCircle16Regular,
    Headphones16Regular,
    Home16Regular,
    Location16Regular,
    ChevronDown16Regular,
    ChevronUp16Regular,
    ErrorCircle16Regular,
    People16Regular,
    ReOrderDotsVertical16Regular,
    TaskListLtr20Regular,
    Timer12Regular,
} from "@fluentui/react-icons";
import { useStore } from "../store/useStore.js";
import { slotCalOf } from "../lib/slotCal.js";
import {
    addDays,
    dayStart,
    minutesOfDay,
    sameDay,
    viewRange,
    weekday,
    weekNumber,
    ymd,
    parseYMD,
} from "../lib/dates.js";
import { dayPart, scheduleWeeks, smallWeek } from "../lib/scheduleWeeks.js";
import {
    DEFAULT_TASK_MINUTES,
    blockMenu,
    atMinutes,
    resizeEnd,
    selectionEnd,
    dayBlocks,
    eventsLoadedOn,
    dropStart,
    listDrag,
    overMidnight,
    chipLayout,
    titleLines,
    isTall,
    insertIndex,
    minutesAt,
    moveItem,
    noEnd as startOnlyTask,
    keepTimeOnDay,
    planDays,
    scheduleDays,
    firstFree,
    snapTarget,
    taskMinutes,
    taskTimes,
    showsFree,
    eventShown,
    blockPast,
    eventFadeAt,
    slotOwnTime,
    inSlotWindow,
} from "../lib/planning.js";
import { totalsByDay } from "../lib/timeTracking.js";
import {
    calIcon,
    compactOn,
    entryRank,
    iconsShown,
    iconSlots,
    labelGroups,
    pastDay,
    typeOn,
} from "../lib/dayLabels.js";
import { CompactIcon } from "./compactIcons.jsx";
import { isDragging, onDragStart, retarget, startDrag, useDropTarget } from "../dnd.js";
import { afterTouch } from "../lib/dragHold.js";
import { gestureRunning, pointerGesture } from "../lib/pointerGesture.js";
import { dwelt, edgeStep } from "../lib/edgeScroll.js";
import {
    canDragEvent,
    dropAllDay,
    dropOnDay,
    grabDayInBar,
} from "../lib/eventMove.js";
import {
    IconButton,
    fmtDate,
    fmtTime,
    useDuration,
    useLocale,
    useMedia,
    useT,
} from "./ui.jsx";
import { isKeyboardClick } from "../lib/uiHelpers.js";
import { useContextMenu, useTaskMenu } from "./BlockMenu.jsx";
import { eventMenu } from "../lib/contextMenus.js";
import { eventTimer } from "../lib/eventTimer.js";
import { RoutineBlock, RoutineChip, routineColor } from "./RoutineCalendar.jsx";
import { calendarMoments } from "../lib/routines.js";
import { filterHidden } from "../lib/drawerFilter.js";
import { hourLabel } from "../lib/format.js";
import { blockPlace, dayOfWeek, dayParts, listSpan, plannedMinutes, smallMonthTop } from "../lib/calendarStage.js";
import { HOLD_ARROW, HOLD_DAY, HOLD_PHONE, createDwell } from "../lib/dragDwell.js";
import { createEdgePull } from "../lib/edgePull.js";
import { Grip, useStage } from "./Stages.jsx";
import { MORPH_MS, useStageMorph } from "./stageMorph.js";
import { taskColorOf, taskSourceColors } from "../lib/sourceColor.js";
import { allDayRow, barTop, linesThatFit, weekLayout } from "../lib/monthCells.js";
import {
    COUNT,
    OVERSCAN,
    createMonthFollow,
    middleWeek,
    monthOfWeek,
    placeAt,
    topWeek,
    weekDays,
    weekHeight,
    weekIndex,
    weekInSight,
} from "../lib/monthScroll.js";
import { linesIn, rowLines, stackLines } from "../lib/headerLines.js";
import { createLongPress, weekColumn } from "../lib/longPress.js";
import { anchorScroll, clampZoom, wheelFactor, zoomedHour } from "../lib/gridZoom.js";

/** Pixels: the height of a task with no end, and the least height of any block (one line of text). */
const NO_END_ROW = 20;
// What a drop may change of a task (Wim, 2026-12-04: what the service can't hold is read-only):
// a day needs a writable planning, a time (the grid, a slot or meeting) a writable time too.
const canDay = (task) => useStore.getState().planAccess(task) !== "none";
const canTime = (task) => useStore.getState().planAccess(task) === "all";
/** Room a routine takes while it is dragged over the grid (minutes); it shows one row high. */
const ROUTINE_MINUTES = 30;
/** "HH:MM" of minutes of the day. */
const clockOf = (min) =>
    `${String(Math.floor(min / 60)).padStart(2, "0")}:${String(min % 60).padStart(2, "0")}`;
/**
 * A drop on a day. On the all-day row or a date of the week: a task is planned for the whole day, a routine
 * goes there without a time. On a day of the month or the list (`on`: { timed, loaded }, what the day holds),
 * which show no hours: a task or routine planned at a time keeps that time on the new day (Wim, 2026-12-14),
 * and a task without one gets the first free time (Wim, 2026-12-28), or the whole day when none is left.
 * An all-day event moves as many days as the pointer did, keeping its length; a timed one keeps its times.
 */
const dayDrop = (day, planAt, on = null) => ({
    accepts: (p) =>
        (p.type === "task" && canDay(p.task)) ||
        p.type === "routine" ||
        p.type === "project" ||
        p.type === "event",
    onDrop: (_pt, p) => {
        const st = useStore.getState();
        // A project's card (Tijd): a whole day has no hours, so the slot's form asks them.
        if (p.type === "project") return st.dropProject(p, day, { allDay: true });
        if (p.type === "routine")
            return st.dropRoutine(
                p,
                day,
                on && p.moment ? p.moment.time || null : null,
            );
        if (p.type === "event") {
            const to = p.ev.allDay
                ? dropAllDay(p.ev, p.grabDay || p.ev.start, day)
                : dropOnDay(p.ev, day, p.grabDay);
            if (to.start.getTime() !== new Date(p.ev.start).getTime())
                st.saveEvent(p.ev, to);
            return;
        }
        const timed =
            on && canTime(p.task)
                ? keepTimeOnDay(p.task, day, st.ownMinutes(p.task)) || freeTime(p.task, day, on)
                : null;
        if (timed) planAt(p.task, timed.start, timed.minutes);
        // Whole days keep how many they are, as an all-day event does.
        else planAt(p.task, day, 0, true, planDays(p.task));
    },
});

/** The first free time for `task` on `day`, from the hours the calendar starts at and not before now. Null: no room, or whole days. */
function freeTime(task, day, { timed, loaded }) {
    if (!loaded || task.ps) return null;
    const st = useStore.getState();
    const now = new Date();
    const from = Math.max(st.settings.hours.from * 60, sameDay(day, now) ? minutesOfDay(now) : 0);
    const minutes = st.ownMinutes(task);
    const at = firstFree(timed.filter((b) => !isFree(b)), minutes, from);
    return at === null ? null : { start: atMinutes(day, at), minutes };
}

export function useVisibleData() {
    const events = useStore((s) => s.events);
    const tasksMap = useStore((s) => s.tasks);
    const settings = useStore((s) => s.settings);
    const calFilter = useStore((s) => s.device.calFilter);
    const calendars = useStore((s) => s.calendars);
    const planning = useStore((s) => s.planning);
    const loadedRange = useStore((s) =>
        s.accounts.google.connected ? s.loadedRange : undefined,
    );
    // Today's date only, so the data changes once a day and not with every minute of the clock.
    const todayKey = useStore((s) => ymd(new Date(s.now)));
    const routines = useStore((s) => s.routines);
    const loadRoutines = useStore((s) => s.loadRoutines);
    // The planned routines show in the calendar too: they load once, as on the Routines tab.
    useEffect(() => {
        if (!routines.loaded && !routines.loading) loadRoutines();
    }, [routines.loaded, routines.loading, loadRoutines]);
    return useMemo(() => {
        // The calendar's filter (lib/drawerFilter.js): this device's choice, else the calendars on in
        // Settings. Only calendars count: the side panel's keys stay in the side panel.
        const out = new Set(filterHidden(calFilter, settings, calendars.map((c) => c.id)));
        const tasks = Object.values(tasksMap).flatMap((v) => v.list);
        const seen = new Set();
        const unique = tasks.filter((t) => !seen.has(t.key) && seen.add(t.key));
        const shown = events.filter(
            (e) =>
                !out.has(e.calId) &&
                eventShown(e),
        );
        return {
            events: shown,
            tasks: unique,
            meetings: planning.meetings,
            loadedRange,
            projects: settings.projects,
            // All-day events of compact calendars, and out of office and working location where
            // their calendar has them compact, go on the day line (lib/dayLabels.js).
            compact: (id, type) =>
                type ? typeOn(settings, id, type) : compactOn(settings, id),
            // Open tasks planned before today show on today (lib/planning.js dayBlocks).
            today: parseYMD(todayKey),
            // Only planned routines (and "Altijd inplannen" ones) are in the calendar (lib/routines.js).
            // Planned ones are Google events (lib/routineEvents.js), drawn as the routine.
            routineMoments: (day) =>
                calendarMoments(routines.list, useStore.getState().routineLogs(), day, new Date(), useStore.getState().routineSeries()),
        };
    }, [events, tasksMap, settings, calendars, calFilter, planning, loadedRange, todayKey, routines]);
}

/** The last answer of `fn`, kept while its arguments are the same: every block on screen asks for it. */
function keepLast(fn) {
    let args = null;
    let out;
    return (...next) => {
        if (!args || next.some((x, i) => x !== args[i])) {
            out = fn(...next);
            args = next;
        }
        return out;
    };
}

// A task takes its source's own colour, else its project's (lib/sourceColor.js).
const sourceColorsOf = keepLast(taskSourceColors);

const colorsOf = keepLast((settings, calColor, srcColors) => {
    const byId = Object.fromEntries(settings.projects.map((p) => [p.id, p]));
    const byName = Object.fromEntries(
        settings.projects.map((p) => [p.name.toLowerCase(), p]),
    );
    return {
        project: (id) => byId[id] || null,
        taskColor: (task) => taskColorOf(task, byId[task.projectId], srcColors),
        blockColor: (b) => {
            if (b.type === "routine") return routineColor(b.moment.routine, settings.routines, settings.projects);
            if (b.type === "task") return taskColorOf(b.task, byId[b.task.projectId], srcColors);
            if (b.kind === "slot" && b.project && byName[b.project.toLowerCase()])
                return byName[b.project.toLowerCase()].color;
            // Its own colour, else its project's, else its calendar's (lib/eventStyle.js).
            return eventColor(
                b.event,
                (byId[b.event.projectId] || {}).color,
                calColor(b.event.calId),
            );
        },
    };
});

export function useColors() {
    const settings = useStore((s) => s.settings);
    const calColor = useStore((s) => s.calColor);
    const tasksMap = useStore((s) => s.tasks);
    return colorsOf(settings, calColor, sourceColorsOf(settings.projects, tasksMap));
}

/** The heights of the small month (px): its weekday names and a week. */
const MINI_HEAD = 24;
const MINI_ROW = 46;
/** The height of the dates above the hours of a phone (px): where the edge is there. */
const WEEK_HEAD = 60;

const sizeOf = (el) => ({ width: el ? el.clientWidth : 0, height: el ? el.clientHeight : 0 });

export function Calendar() {
    const stage = useStage();
    const phone = useMedia("(max-width: 599px)");
    return (
        <>
            <LoadBanner />
            {phone ? <Stacked stage={stage} /> : <Full stage={stage} />}
        </>
    );
}

// An item held on a day or an arrow while it is dragged goes there (lib/dragDwell.js).
const dwell = createDwell({
    settle: (done) =>
        setTimeout(() => {
            retarget();
            done();
        }, MORPH_MS + 40),
});
/** The handlers of a drop target that does `go` once an item is held on it for `ms`. */
const holdOn = (key, ms, go) => ({ onHover: () => dwell.over(key, ms, go), onLeave: () => dwell.out(key) });

// Ctrl + scroll that opened or closed a week does nothing more until it rests, or it would go on zooming there.
let zoomed = 0;
const zoomBusy = () => {
    const now = performance.now();
    const busy = now - zoomed < 350;
    if (busy) zoomed = now;
    return busy;
};
const zoomDone = () => (zoomed = performance.now());

/** Wide: the full month, or one week over the whole calendar; the week's arrow goes from one to the other. */
function Full({ stage }) {
    const box = useRef(null);
    useStageMorph(box, stage);
    return (
        <div className="stages-box">
            <div className="stages full" ref={box}>
                {stage === "month" ? (
                    <MonthGrid />
                ) : (
                    <>
                        <WeekHead />
                        <WeekBody />
                    </>
                )}
            </div>
        </div>
    );
}

/**
 * The arrow under a week's number: it opens that week over the whole calendar, and stands in the same
 * place there to close it again (Wim, 2026-12-28). An item held on it while it is dragged does so too.
 */
function WeekToggle({ keys, open = false }) {
    const t = useT();
    const n = weekNumber(parseYMD(keys[0]));
    const go = () => {
        const s = useStore.getState();
        if (open) s.setView("month");
        else s.openDay(parseYMD(dayOfWeek(keys, s.device.anchor, ymd(new Date(s.now)))));
    };
    const ref = useDropTarget({ accepts: () => true, ...holdOn(`${open ? "close" : "open"}:${keys[0]}`, HOLD_ARROW, go) });
    const label = open ? t("cal.toMonth") : t("cal.openWeek", { n });
    return (
        <button
            type="button"
            ref={ref}
            className="week-toggle"
            aria-expanded={open}
            aria-label={label}
            title={label}
            // Holding it makes no new item, as holding a day does.
            onPointerDown={(e) => e.stopPropagation()}
            onClick={go}
        >
            <span aria-hidden="true">{n}</span>
            {open ? <ChevronUp16Regular aria-hidden="true" /> : <ChevronDown16Regular aria-hidden="true" />}
        </button>
    );
}

/** The size of a box, kept up to date. */
function useSize(ref) {
    const [size, setSize] = useState({ width: 0, height: 0 });
    useLayoutEffect(() => {
        const el = ref.current;
        const measure = () =>
            setSize((old) => {
                const now = sizeOf(el);
                return old.width === now.width && old.height === now.height ? old : now;
            });
        measure();
        if (typeof ResizeObserver === "undefined") return undefined;
        const ro = new ResizeObserver(measure);
        ro.observe(el);
        return () => ro.disconnect();
    }, [ref]);
    return size;
}

/** The stage whose edge is nearest to `at`: what shows while the grip is pulled. */
const nearest = (stops, at) =>
    Object.keys(stops).reduce((best, s) => (Math.abs(stops[s] - at) < Math.abs(stops[best] - at) ? s : best));

/**
 * A phone: the small month over the list of days, or a row of dates over the hours of one day (Wim,
 * 2026-12-28), with the grip on the edge between them. A dragged item goes to the hours by itself; held on
 * the grip, it opens the month again.
 */
function Stacked({ stage }) {
    const box = useRef(null);
    const { height } = useSize(box);
    const [pull, setPull] = useState(null);
    // With the Taken dock open there is less room: fewer whole weeks, so the list keeps a part.
    const rows = Math.min(5, Math.max(1, Math.floor((height * 0.6 - MINI_HEAD) / MINI_ROW)));
    const small = MINI_HEAD + rows * MINI_ROW;
    const stops = () => ({ month: small, week: Math.min(WEEK_HEAD, small - 1) });
    const shown = pull === null ? stage : nearest(stops(), pull);
    useEffect(
        () =>
            onDragStart((source) => {
                if (stage !== "month") return;
                const day = source?.closest("[data-day]")?.dataset.day;
                const s = useStore.getState();
                if (day) s.pickDay(parseYMD(day));
                s.setView("week");
            }),
        [stage],
    );
    const ref = useDropTarget({
        accepts: () => stage === "week",
        ...holdOn("grip", HOLD_PHONE, () => useStore.getState().setView("month")),
    });
    return (
        <div className={`stages stacked${pull === null ? "" : " pulled"}`} ref={box}>
            {height > 0 && (
                <div className="stage-month" style={{ height: pull ?? (stage === "month" ? small : "auto") }}>
                    {shown === "month" ? <MonthGrid mini={MINI_ROW} /> : <WeekHead />}
                </div>
            )}
            <div ref={ref} className="grip-target">
                <Grip stage={stage} stops={stops} onPull={setPull} />
            </div>
            {height > 0 && (shown === "month" ? <ScheduleList /> : <WeekBody />)}
        </div>
    );
}

/** Calendars or events that could not be loaded: say so above the grid, with a retry. */
function LoadBanner() {
    const t = useT();
    const calError = useStore((s) => s.calError);
    const accountErrors = useStore((s) => s.calAccountErrors);
    const reauth = useStore((s) => s.calReauth);
    const eventErrors = useStore((s) => s.eventErrors);
    const [busy, setBusy] = useState(false);
    const error = calError || Object.values(accountErrors || {})[0] || Object.values(eventErrors || {})[0];
    if (!error) return null;
    const retry = async () => {
        setBusy(true);
        const s = useStore.getState();
        await s.loadCalendars();
        await useStore.getState().loadEvents();
        setBusy(false);
    };
    return (
        <div className="cal-banner" role="alert">
            <ErrorCircle16Regular aria-hidden="true" />
            <span
                className="grow"
                style={{ minWidth: 0, overflowWrap: "anywhere" }}
            >
                {t("cal.loadError", { error })}
            </span>
            {reauth && (
                <button
                    type="button"
                    className="btn small"
                    onClick={() => useStore.getState().signIn("google", { add: reauth === "extra" })}
                >
                    {t("account.signInAgain")}
                </button>
            )}
            <button
                type="button"
                className="btn small"
                disabled={busy}
                onClick={retry}
            >
                {t("cal.retry")}
            </button>
        </div>
    );
}

/**
 * An event's name in the calendar: a working location shows its place, out of office and focus
 * time without a title their kind (as Google Calendar does).
 */
export function eventTitle(ev, t) {
    const kind = statusKind(ev);
    if (kind === "location")
        return placeName(ev, {
            home: t("place.home"),
            office: t("place.office"),
            custom: t("place.custom"),
        });
    return ev.title || (kind ? t(`kind.${kind}`) : t("event.untitled"));
}

/** The icon of a working location's place. */
function placeIcon(ev) {
    const style = { fontSize: 14, flex: "none" };
    if (ev.place === "office")
        return <Building16Regular style={style} aria-hidden="true" />;
    if (ev.place === "custom")
        return <Location16Regular style={style} aria-hidden="true" />;
    return <Home16Regular style={style} aria-hidden="true" />;
}

/** Every kind icon 14 px: Fluent draws an icon at its own size (16 or 20) whatever its font size. */
const KIND_ICON = { fontSize: 14, width: 14, height: 14, flex: "none" };

function kindIcon(kind) {
    // A narrow block keeps a time slot's icon inside its title and drops an event's (index.css).
    const cls = kind === "slot" ? "kind-icon keep" : "kind-icon";
    if (kind === "slot")
        return (
            <TaskListLtr20Regular className={cls} style={KIND_ICON} aria-hidden="true" />
        );
    if (kind === "meeting")
        return <People16Regular className={cls} style={KIND_ICON} aria-hidden="true" />;
    if (kind === "away")
        return <Airplane16Regular className={cls} style={KIND_ICON} aria-hidden="true" />;
    if (kind === "focus")
        return (
            <Headphones16Regular className={cls} style={KIND_ICON} aria-hidden="true" />
        );
    return <CalendarLtr16Regular className={cls} style={KIND_ICON} aria-hidden="true" />;
}

/**
 * While something is dragged and held near the top or bottom of `scroller` (the hours, the Planning
 * list), it scrolls on, faster the closer to the edge, up to `max` pixels a frame; what lies under
 * the pointer is asked again as it moves under a pointer held still (as on the phone). `gutter`:
 * the hour labels at the left, which don't scroll it. `onScrolled`: told before each step it scrolls.
 */
function useDragEdgeScroll(scroller, max, gutter = 0, onScrolled = null, zone = 48) {
    const scrolled = useRef(onScrolled);
    scrolled.current = onScrolled;
    useEffect(() => {
        let y = null;
        let x = null;
        let frame = 0;
        // When the pointer came into an edge: passing through it doesn't scroll, only staying does.
        let since = null;
        const tick = (now) => {
            frame = 0;
            const el = scroller.current;
            const r = el && el.getBoundingClientRect();
            const step =
                el && y != null && isDragging() && x >= r.left + gutter && x <= r.right
                    ? edgeStep(y, r.top, r.bottom, zone, max)
                    : 0;
            if (!step) {
                since = null;
                return;
            }
            if (since == null) since = now;
            frame = requestAnimationFrame(tick);
            if (!dwelt(since, now)) return;
            const before = el.scrollTop;
            if (scrolled.current) scrolled.current();
            el.scrollTop += step;
            if (el.scrollTop !== before) retarget();
        };
        const move = (e) => {
            x = e.clientX;
            y = e.clientY;
            if (!frame && isDragging()) frame = requestAnimationFrame(tick);
        };
        window.addEventListener("pointermove", move);
        return () => {
            window.removeEventListener("pointermove", move);
            if (frame) cancelAnimationFrame(frame);
        };
    }, [scroller, max, gutter, zone]);
}

function useHourHeight(scroller, hours) {
    const [h, setH] = useState(48);
    useEffect(() => {
        const el = scroller.current;
        if (!el) return;
        const fit = () =>
            setH(
                Math.max(
                    40,
                    Math.floor(
                        (el.clientHeight - 12) /
                            Math.max(1, hours.to - hours.from),
                    ),
                ),
            );
        fit();
        const ro = new ResizeObserver(fit);
        ro.observe(el);
        return () => ro.disconnect();
    }, [scroller, hours.from, hours.to]);
    return h;
}

/**
 * Vertical zoom of the hour grid: Ctrl + scroll and a trackpad pinch (both arrive as a wheel
 * event with Ctrl), Safari's pinch (gesture events) and a two-finger pinch on a touch screen. The
 * time under the pointer stays where it is: the returned ref holds that time until the grid has
 * its new height. One level for this device only (Wim, 2026-12-14). `onOut`: zoomed out past the smallest hours.
 */
function useGridZoom(scroller, hourH, onOut) {
    const anchor = useRef(null);
    const hour = useRef(hourH);
    hour.current = hourH;
    const out = useRef(onOut);
    out.current = onOut;
    useEffect(() => {
        const el = scroller.current;
        if (!el) return;
        const zoomBy = (factor, clientY) => {
            if (zoomBusy()) return;
            const { device, setGridZoom } = useStore.getState();
            const next = clampZoom(device.gridZoom * factor);
            if (next === device.gridZoom) {
                // Zoomed out as far as the hours go: further is the month.
                if (factor < 1 && out.current) {
                    zoomDone();
                    out.current();
                }
                return;
            }
            const focus = clientY - el.getBoundingClientRect().top;
            anchor.current = { scroll: el.scrollTop, focus, hour: hour.current };
            setGridZoom(next);
        };
        const onWheel = (e) => {
            if (!e.ctrlKey) return;
            // Not the page's own zoom: the grid's.
            e.preventDefault();
            zoomBy(wheelFactor(e.deltaY, e.deltaMode), e.clientY);
        };
        let gesture = 1;
        const onGestureStart = (e) => {
            e.preventDefault();
            gesture = 1;
        };
        const onGestureChange = (e) => {
            e.preventDefault();
            zoomBy(e.scale / gesture, e.clientY);
            gesture = e.scale;
        };
        // Two fingers on a touch screen (the grid's touch-action leaves the pinch to the page).
        const touches = new Map();
        let spread = 0;
        const gap = () => {
            const [a, b] = [...touches.values()];
            return Math.abs(a.y - b.y) + Math.abs(a.x - b.x) / 4;
        };
        const middle = () => {
            const [a, b] = [...touches.values()];
            return (a.y + b.y) / 2;
        };
        const onDown = (e) => {
            if (e.pointerType !== "touch") return;
            touches.set(e.pointerId, { x: e.clientX, y: e.clientY });
            if (touches.size === 2) spread = gap();
        };
        const onMove = (e) => {
            if (!touches.has(e.pointerId)) return;
            touches.set(e.pointerId, { x: e.clientX, y: e.clientY });
            if (touches.size !== 2) return;
            // The move still reaches what lies under the fingers: it ends a long press there.
            const now = gap();
            if (spread > 20 && now > 20) zoomBy(now / spread, middle());
            spread = now;
        };
        const onUp = (e) => {
            touches.delete(e.pointerId);
            spread = touches.size === 2 ? gap() : 0;
        };
        el.addEventListener("wheel", onWheel, { passive: false });
        el.addEventListener("gesturestart", onGestureStart);
        el.addEventListener("gesturechange", onGestureChange);
        el.addEventListener("pointerdown", onDown, true);
        el.addEventListener("pointermove", onMove, true);
        el.addEventListener("pointerup", onUp, true);
        el.addEventListener("pointercancel", onUp, true);
        return () => {
            el.removeEventListener("wheel", onWheel);
            el.removeEventListener("gesturestart", onGestureStart);
            el.removeEventListener("gesturechange", onGestureChange);
            el.removeEventListener("pointerdown", onDown, true);
            el.removeEventListener("pointermove", onMove, true);
            el.removeEventListener("pointerup", onUp, true);
            el.removeEventListener("pointercancel", onUp, true);
        };
    }, [scroller]);
    return anchor;
}

const sameDays = keepLast((key, weekStart) => viewRange("week", parseYMD(key), weekStart).days);

/**
 * The week: its days and where every column lies ({left, width} as parts of the width), all equally wide. On
 * a phone only the chosen day has room (`one`, its place); the others stay in the page without it.
 */
function useWeek() {
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const phone = useMedia("(max-width: 599px)");
    const days = sameDays(anchor, weekStart);
    const one = phone ? Math.max(0, days.findIndex((d) => ymd(d) === anchor)) : -1;
    const parts = useMemo(() => dayParts(7, one), [one]);
    const gutter = phone ? 40 : 56;
    const cols = `${gutter}px ${days.map((_, i) => (one < 0 || i === one ? "minmax(0, 1fr)" : "0")).join(" ")}`;
    return { days, one, parts, cols, gutter, phone };
}

/** What shows as free, or is time away, is no planned time. */
const isFree = (b) => b.type === "event" && (b.kind === "away" || showsFree(b.event));

/** The time planned on a day (minutes) and how a screen reader hears it. */
function useDayLoad() {
    const t = useT();
    const dur = useDuration();
    return (timed) => {
        const minutes = plannedMinutes(timed, isFree);
        return { minutes, text: minutes ? t("shell.goalPlanned", { d: dur(minutes) }) : "" };
    };
}

/** All time entries: Toggl Track's (read only) share the lane and the day totals with Notion's. */
function useEntries() {
    const notion = useStore((s) => s.entries);
    const toggl = useStore((s) => s.togglEntries);
    return useMemo(() => (toggl.length ? [...notion, ...toggl] : notion), [notion, toggl]);
}

/** The handlers of an element a finger swipes sideways: `onSwipe(1)` on, `onSwipe(-1)` back. What lies under the finger isn't clicked then. */
function useSwipe(onSwipe) {
    const from = useRef(null);
    const swiped = useRef(false);
    return {
        onPointerDown: (e) => {
            swiped.current = false;
            from.current = e.pointerType === "touch" && e.isPrimary ? { x: e.clientX, y: e.clientY } : null;
        },
        onPointerUp: (e) => {
            const start = from.current;
            from.current = null;
            if (!start || isDragging()) return;
            const dx = e.clientX - start.x;
            if (Math.abs(dx) < 40 || Math.abs(dx) < 2 * Math.abs(e.clientY - start.y)) return;
            swiped.current = true;
            onSwipe(dx < 0 ? 1 : -1);
        },
        onPointerCancel: () => (from.current = null),
        onClickCapture: (e) => {
            if (!swiped.current) return;
            swiped.current = false;
            e.preventDefault();
            e.stopPropagation();
        },
    };
}

/** The dates above the hours, with the arrow back to the month before them. A finger that swipes over them goes a week on or back. */
function WeekHead() {
    const { days, one, cols, phone } = useWeek();
    const now = useStore((s) => s.now);
    const pickDay = useStore((s) => s.pickDay);
    const entries = useEntries();
    const data = useVisibleData();
    const load = useDayLoad();
    const totals = useMemo(() => totalsByDay(entries, new Date(now), ymd), [entries, now]);
    const loads = useMemo(() => days.map((d) => dayBlocks({ day: d, ...data }).timed), [days, data]);
    const swipe = useSwipe((by) => useStore.getState().step(by));
    return (
        <div
            data-open-week={ymd(days[0])}
            className={`grid-head gutter week-head${phone ? " phone" : ""}`}
            style={{ gridTemplateColumns: phone ? "repeat(7, minmax(0, 1fr))" : cols }}
            {...swipe}
        >
            {!phone && <WeekToggle open keys={days.map(ymd)} />}
            {days.map((d, i) => (
                <DayHead
                    key={weekday(d, days[0].getDay())}
                    day={d}
                    today={sameDay(d, new Date(now))}
                    chosen={i === one}
                    phone={phone}
                    load={load(loads[i])}
                    total={totals[ymd(d)]}
                    onOpen={() => pickDay(d)}
                />
            ))}
        </div>
    );
}

/** The week under its dates: what takes whole days, then the hours. */
function WeekBody() {
    const t = useT();
    const { days, one, parts, cols, gutter, phone: narrow } = useWeek();
    const hours = useStore((s) => s.settings.hours);
    const timeFormat = useStore((s) => s.settings.timeFormat);
    const entries = useEntries();
    const now = useStore((s) => s.now);
    const openPanel = useStore((s) => s.openPanel);
    const data = useVisibleData();
    // The day of a phone. The hour labels and the edge of the all-day row belong to it; seven days have no such one.
    const main = narrow ? days[one] : null;
    /** The place of days `first` to `last` over the columns. */
    const over = (first, last) => ({
        left: `calc(${parts[first].left * 100}% + 2px)`,
        width: `calc(${(parts[last].left + parts[last].width - parts[first].left) * 100}% - 4px)`,
    });
    const scroller = useRef(null);
    // A tap on the hour column of a phone makes something at that hour; one on the free part of the
    // all-day row for that whole day (Wim, 2026-12-09).
    const newAtHour = (e) => {
        const min = minutesAt(
            e.clientY - e.currentTarget.getBoundingClientRect().top,
            hourH,
            0,
            60,
        );
        openPanel({
            type: "new",
            start: atMinutes(main, min).getTime(),
            end: atMinutes(main, min + 60).getTime(),
            moment: true,
        });
    };
    // The height that fits the day range, times this device's zoom (Ctrl + scroll, a pinch).
    const zoom = useStore((s) => s.device.gridZoom);
    const hourH = zoomedHour(useHourHeight(scroller, hours), zoom);
    const anchor = useGridZoom(scroller, hourH, narrow ? null : () => useStore.getState().setView("month"));
    useEdgePull(scroller, narrow ? 1 : 7);
    // Held near the top or bottom of the hours while dragging, they scroll on, so an hour off
    // screen can be reached. Not over the hour labels, as on the phone.
    useDragEdgeScroll(scroller, 6, gutter);
    const blocks = useMemo(
        () => days.map((d) => dayBlocks({ day: d, ...data })),
        [days, data],
    );
    // A narrow window shows three lines and "+N" for a day with more; "+N" opens the whole row
    // and the arrow under "Hele dag" folds it again (PC-04).
    const [allDayOpen, setAllDayOpen] = useState(false);
    const allDayBars = useMemo(
        () => allDayRow(blocks.map((b, i) => (narrow && i !== one ? [] : b.allDay)), narrow && !allDayOpen, (b) => b.id),
        [blocks, narrow, one, allDayOpen],
    );
    // Everything under the dates stacks per day (lib/headerLines.js, as the phone): the day line
    // first, then the all-day bars, each on the first free line of its day(s), so a day without a
    // day line lets its bars start at the top and the row is only as high as the busiest day needs.
    const stacked = useMemo(
        () =>
            stackLines(
                blocks.map((b, i) => (b.labels && b.labels.length && (!narrow || i === one) ? [{ dayLine: true, id: `dl:${i}`, labels: b.labels }] : [])),
                allDayBars.bars,
            ),
        [blocks, allDayBars, narrow, one],
    );
    const moreLine = allDayBars.hidden.map((n, col) => (n ? linesIn(stacked, col) : 0));
    const lines = Math.max(rowLines(stacked), ...moreLine.map((l, col) => (allDayBars.hidden[col] ? l + 1 : 0)));
    const today = new Date(now);

    // Opens at the start of the day range; a zoom keeps the time under the pointer instead.
    useLayoutEffect(() => {
        const el = scroller.current;
        if (!el) return;
        const a = anchor.current;
        anchor.current = null;
        el.scrollTop = a
            ? anchorScroll(a.scroll, a.focus, a.hour, hourH)
            : Math.max(0, hours.from * hourH - 10);
    }, [hours.from, hourH, days.length, anchor]);

    return (
        <div
            className="cal-grid"
            style={{
                display: "flex",
                flexDirection: "column",
                minHeight: 0,
                flex: 1,
                "--hour": `${hourH}px`,
            }}
        >
            {/* Only as high as the days on screen need and gone when nothing is there (as the phone): the
                dates then take a whole-day drop. An item on several days is one bar (weekLayout). */}
            {lines > 0 && (
            <div
                className="allday"
                style={{
                    gridTemplateColumns: cols,
                    "--lines": lines,
                }}
            >
                <div
                    className="gutter-label"
                    onClick={() => main && openAllDay(openPanel, main)}
                >
                    {narrow && allDayOpen && allDayBars.foldable && (
                        <IconButton
                            className="icon-btn allday-fold"
                            label={t("common.collapse")}
                            onClick={(e) => {
                                e.stopPropagation();
                                setAllDayOpen(false);
                            }}
                        >
                            <ChevronUp16Regular />
                        </IconButton>
                    )}
                </div>
                {days.map((d, i) => (
                    <AllDayCell key={ymd(d)} day={d} column={i + 2} />
                ))}
                <div className="allday-bars">
                    {stacked.map((bar) => (
                        <div
                            key={bar.item.id}
                            data-item={bar.item.id}
                            className={bar.item.dayLine ? "mbar head-line" : "mbar"}
                            style={{
                                ...over(bar.first, bar.last),
                                top: 2 + bar.line * 22,
                            }}
                        >
                            {bar.item.dayLine ? (
                                <DayLine
                                    labels={bar.item.labels}
                                    past={pastDay(days[bar.first], today)}
                                    max={5}
                                    // No room for the names: the first one opens.
                                    onOpenDay={() => openPanel({ type: "event", calId: bar.item.labels[0].event.calId, id: bar.item.labels[0].event.id })}
                                    className="one-line"
                                />
                            ) : (
                                /* A past event fades as in the other views (issue #229); an open task after its day (2026-12-12). */
                                <BlockChip
                                    block={bar.item}
                                    past={blockPast(bar.item, now)}
                                    firstDay={days[bar.first]}
                                    span={bar.last - bar.first + 1}
                                    part={narrow ? dayPart(bar.item, days[bar.first]) : null}
                                />
                            )}
                        </div>
                    ))}
                    {allDayBars.hidden.map((n, col) =>
                        n ? (
                            <button
                                key={ymd(days[col])}
                                type="button"
                                className="planned-toggle mbar"
                                aria-expanded="false"
                                style={{
                                    ...over(col, col),
                                    top: 2 + moreLine[col] * 22,
                                }}
                                onClick={() => setAllDayOpen(true)}
                            >
                                {t("cal.more", { n })}
                            </button>
                        ) : null,
                    )}
                </div>
            </div>
            )}
            <div className={`scroller${narrow ? " one-day" : ""}`} ref={scroller}>
                <div
                    className="grid-body"
                    style={{ gridTemplateColumns: cols, height: 24 * hourH }}
                >
                    <div
                        className="hours"
                        aria-hidden="true"
                        onClick={main ? newAtHour : undefined}
                    >
                        {Array.from({ length: 23 }, (_, i) => (
                            <div
                                key={i}
                                className="hour-label"
                                style={{ top: (i + 1) * hourH }}
                            >
                                {hourLabel(i + 1, timeFormat)}
                            </div>
                        ))}
                    </div>
                    {days.map((d, i) => (
                        <DayColumn
                            away={narrow && i !== one}
                            key={ymd(d)}
                            day={d}
                            blocks={blocks[i].timed}
                            hourH={hourH}
                            today={sameDay(d, today)}
                            now={today}
                            entries={entries}
                        />
                    ))}
                </div>
            </div>
        </div>
    );
}

/**
 * Scrolled past the end of the hours, the calendar goes on to the next day (`days` 1) or week (7), only after
 * a longer pull (lib/edgePull.js): down at its first hours, up at its last.
 */
function useEdgePull(scroller, days) {
    useEffect(() => {
        const el = scroller.current;
        const pull = createEdgePull();
        const edges = () => ({ top: el.scrollTop <= 0, end: el.scrollTop + el.clientHeight >= el.scrollHeight - 1 });
        const go = (by) => {
            if (!by) return;
            const s = useStore.getState();
            s.pickDay(addDays(parseYMD(s.device.anchor), by * days));
            el.scrollTop = by > 0 ? 0 : el.scrollHeight;
        };
        const onWheel = (e) => !e.ctrlKey && !e.shiftKey && go(pull.wheel(e.deltaMode === 1 ? e.deltaY * 40 : e.deltaY, edges(), e.timeStamp));
        const onTouchMove = (e) => e.touches.length === 1 && !isDragging() && !gestureRunning() && go(pull.touch(e.touches[0].clientY, edges()));
        const lift = () => pull.lift();
        // While the browser scrolls it reports only a few of the finger's moves: where it lets go counts too.
        const onTouchEnd = (e) => {
            if (!e.touches.length && !isDragging() && !gestureRunning()) go(pull.touch(e.changedTouches[0].clientY, edges()));
            lift();
        };
        el.addEventListener("wheel", onWheel, { passive: true });
        el.addEventListener("touchmove", onTouchMove, { passive: true });
        el.addEventListener("touchstart", onTouchMove, { passive: true });
        el.addEventListener("touchend", onTouchEnd);
        el.addEventListener("touchcancel", lift);
        return () => {
            el.removeEventListener("wheel", onWheel);
            el.removeEventListener("touchmove", onTouchMove);
            el.removeEventListener("touchstart", onTouchMove);
            el.removeEventListener("touchend", onTouchEnd);
            el.removeEventListener("touchcancel", lift);
        };
    }, [scroller, days]);
}

/**
 * A day's date above the hours, with the time logged that day under it (as the phone). On a phone a tap
 * chooses the day, and an item held on it brings that day's hours. A click on a date whose hours show makes
 * something for the whole day, as a right-click does; a whole-day drop on it plans for the whole day (when
 * the all-day row is not there, it is the only place for one).
 */
function DayHead({ day, today, chosen, phone, load, total, onOpen }) {
    const t = useT();
    const locale = useLocale();
    const dur = useDuration();
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const ref = useDropTarget({
        ...dayDrop(day, planAt),
        ...(phone && !chosen ? holdOn(`date:${ymd(day)}`, HOLD_PHONE, onOpen) : {}),
    });
    const newHere = dateTap(!phone || chosen) === "newAllDay";
    // Holding the date makes a whole-day item too, as in the month and on the phone (Wim, 2026-12-18).
    const held = useRef(false);
    const touch = useRef(false);
    const press = useMemo(() => createLongPress(() => openAllDay(openPanel, day)), [openPanel, day]);
    useEffect(() => () => press.cancel(), [press]);
    return (
        <div
            ref={ref}
            className={`day-head${today ? " today" : ""}${chosen ? " chosen" : ""}${isWeekend(day) ? " weekend" : ""}`}
            onPointerDownCapture={(e) => {
                touch.current = e.pointerType === "touch";
                held.current = false;
            }}
            onContextMenu={(e) => {
                e.preventDefault();
                // A touch hold on the date already opened it ([press]); the browser's menu comes too.
                if (touch.current && e.target.closest("button")) return;
                openAllDay(openPanel, day);
            }}
        >
            <button
                type="button"
                className="day-tile"
                aria-current={today ? "date" : undefined}
                aria-pressed={phone ? chosen : undefined}
                aria-label={[longDate(day, locale), load.text, newHere ? t("cal.newAllDay") : ""].filter(Boolean).join(", ")}
                title={newHere ? t("cal.newAllDay") : undefined}
                onPointerDown={(e) => e.button === 0 && e.isPrimary && press.down(e.clientX, e.clientY)}
                onPointerMove={(e) => press.move(e.clientX, e.clientY)}
                onPointerUp={() => {
                    held.current = press.up();
                }}
                onPointerCancel={() => press.cancel()}
                onPointerLeave={() => press.cancel()}
                onClick={() => {
                    // The click that ends a hold opens nothing more: the new item is already open.
                    if (held.current) {
                        held.current = false;
                        return;
                    }
                    if (newHere) openAllDay(openPanel, day);
                    else onOpen();
                }}
            >
                <span className="dname">
                    {day.toLocaleDateString(locale, { weekday: "short" })}
                </span>
                <span className="dnum">{day.getDate()}</span>
            </button>
            {total ? (
                <span className="total" title={t("time.loggedToday")}>
                    {/* A timer icon in front, as on the phone, so the length doesn't read as a clock time. */}
                    <Timer12Regular aria-hidden="true" />
                    {dur(total)}
                </span>
            ) : null}
        </div>
    );
}

/** "maandag 28 december", for a screen reader and the list. */
const longDate = (day, locale) => day.toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "long" });

/**
 * The icon of a group on the day line, in its calendar's colour: the compact calendar's own icon,
 * a plane for out of office, the place of a working location (Wim, 2026-12-10).
 */
function labelIcon(group, calColor, settings) {
    const ev = group.items[0].event;
    const color = calColor(ev.calId);
    if (group.kind === "location")
        return <span style={{ color, display: "inline-flex" }}>{placeIcon(ev)}</span>;
    if (group.kind === "away")
        return <Airplane16Regular style={{ fontSize: 14, flex: "none", color }} aria-hidden="true" />;
    return <CompactIcon name={calIcon(settings, ev.calId)} color={color} />;
}

/**
 * The day line (Wim, 2026-12-09, redesigned 2026-12-10): the all-day events of compact calendars,
 * a whole day away and the working location as an icon and a name on one quiet line at the date,
 * instead of rows in the all-day row. One group per entry of Settings' Compact list, in its order
 * (lib/dayLabels.js). A name opens its event. Where the place is too narrow for names (a narrow
 * week column or month cell) only the icons show; the icon then opens the day, or the event when
 * it is the only one. With `max`, at most that many icons; when some don't fit, a small dot after
 * them says so and opens the day (Wim, 2026-12-12, instead of "+n").
 */
export function DayLine({ labels, onOpenDay, past = false, max = Infinity, className = "" }) {
    const t = useT();
    const openPanel = useStore((s) => s.openPanel);
    const calColor = useStore((s) => s.calColor);
    const settings = useStore((s) => s.settings);
    // Where only icons show, the line never wraps (as on Android): as many as fit its width, then
    // the dot. Its width and gap come from the page, so every place (week head, month cell) is covered.
    const lineRef = useRef(null);
    const [room, setRoom] = useState(null);
    const count = labels ? labels.length : 0;
    useLayoutEffect(() => {
        const el = lineRef.current;
        if (!el) return undefined;
        const measure = () => {
            const names = el.querySelector(".dl-names");
            const iconsOnly = !!names && getComputedStyle(names).display === "none";
            const style = getComputedStyle(el);
            const gap = parseFloat(style.columnGap) || 0;
            const icon = parseFloat(style.getPropertyValue("--dl-icon")) || 14;
            const next = iconsOnly ? { width: el.clientWidth, gap, icon } : null;
            setRoom((r) =>
                (r && next && r.width === next.width && r.gap === next.gap && r.icon === next.icon) ||
                (!r && !next)
                    ? r
                    : next,
            );
        };
        measure();
        const ro = new ResizeObserver(measure);
        ro.observe(el);
        return () => ro.disconnect();
    }, [count]);
    if (!labels || !labels.length) return null;
    const open = (ev) =>
        openPanel({ type: "event", calId: ev.calId, id: ev.id });
    const groups = labelGroups(labels, entryRank(settings));
    const { shown, rest } = room
        ? iconSlots(room.width, groups.length, max, { icon: room.icon, gap: room.gap })
        : iconsShown(groups.length, max);
    return (
        <div ref={lineRef} className={`day-line ${past ? "past" : ""} ${className}`}>
            {groups.slice(0, shown).map((g) => {
                const names = g.items.map((l) => eventTitle(l.event, t));
                return (
                    <span key={g.key} className={`dl-group ${g.kind}`}>
                        <button
                            type="button"
                            className="dl-icon"
                            aria-label={names.join(", ")}
                            title={names.join(", ")}
                            onClick={() =>
                                g.items.length === 1
                                    ? open(g.items[0].event)
                                    : onOpenDay && onOpenDay()
                            }
                        >
                            {labelIcon(g, calColor, settings)}
                        </button>
                        <span className="dl-names">
                            {g.items.map((l, i) => (
                                <span key={l.id}>
                                    {i ? ",\u00a0" : ""}
                                    <button
                                        type="button"
                                        className="dl-name"
                                        onClick={() => open(l.event)}
                                    >
                                        {names[i]}
                                    </button>
                                </span>
                            ))}
                        </span>
                    </span>
                );
            })}
            {rest > 0 && (
                <button
                    type="button"
                    className="dl-more"
                    aria-label={t("cal.more", { n: rest })}
                    title={groups
                        .slice(shown)
                        .flatMap((g) => g.items.map((l) => eventTitle(l.event, t)))
                        .join(", ")}
                    onClick={() => onOpenDay && onOpenDay()}
                >
                    <span className="dl-dot" aria-hidden="true" />
                </button>
            )}
        </div>
    );
}

/** "+" for the whole of `day`: Afspraak (all day, free) or Taak (planned for that day). */
function openAllDay(openPanel, day) {
    openPanel({
        type: "new",
        start: dayStart(day).getTime(),
        end: addDays(dayStart(day), 1).getTime(),
        allDay: true,
    });
}

function AllDayCell({ day, column }) {
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const ref = useDropTarget(dayDrop(day, planAt));
    return (
        <div
            className="cell"
            ref={ref}
            style={{ gridColumn: column }}
            onClick={(e) => e.target === e.currentTarget && openAllDay(openPanel, day)}
            // A right-click on a free spot makes something there too (Wim, 2026-12-11).
            onContextMenu={(e) => {
                if (e.target !== e.currentTarget) return;
                e.preventDefault();
                openAllDay(openPanel, day);
            }}
        />
    );
}

/**
 * The old planned day of a task brought to today because it is not done (Wim, 2026-12-08), in the
 * error colour where an item's time would be: "ma 7 dec", with `time` its start time too.
 */
function OverdueMark({ task, locale, time = false }) {
    const tt = taskTimes(task);
    if (!tt) return null;
    const day = fmtDate(tt.start, locale, {
        weekday: "short",
        day: "numeric",
        month: "short",
    });
    return (
        <span className="overdue">
            {time && !tt.allDay ? `${day} ${fmtTime(tt.start)}` : day}
        </span>
    );
}

/**
 * `drag`: a task chip can be dragged to plan it elsewhere; not in the month (Wim, 2026-12-11).
 * In the all-day row (`firstDay`: the day the bar starts on, `span`: its days shown) an all-day
 * event you may move drags to another day too (Wim, 2026-12-14). `part`: which day of several this is
 * (dayPart), on a phone, where only that day shows.
 */
function BlockChip({ block, past = false, drag = true, firstDay, span = 1, part = null }) {
    if (block.type === "routine") return <RoutineChip block={block} drag={drag} />;
    return (
        <ItemChip
            block={block}
            past={past}
            drag={drag}
            firstDay={firstDay}
            span={span}
            part={part}
        />
    );
}

function ItemChip({ block, past, drag, firstDay, span, part }) {
    const colors = useColors();
    const openPanel = useStore((s) => s.openPanel);
    const calendars = useStore((s) => s.calendars);
    const t = useT();
    const locale = useLocale();
    const title =
        block.type === "task"
            ? block.task.title
            : eventTitle(block.event, t);
    const location = block.type === "event" && block.kind === "location";
    const open = () =>
        openPanel(
            block.type === "task"
                ? { type: "task", key: block.task.key }
                : {
                      type: "event",
                      calId: block.event.calId,
                      id: block.event.id,
                  },
        );
    const ev = block.type === "event" ? block.event : null;
    const movable =
        drag &&
        (block.type === "task" ||
            (!!ev &&
                ev.allDay &&
                !!firstDay &&
                canDragEvent(
                    ev,
                    (calendars.find((c) => c.id === ev.calId) || {})
                        .writable !== false,
                )));
    // The right-click menu (and Shift+F10), as on the blocks in the hour grid.
    const writable =
        !!ev &&
        (calendars.find((c) => c.id === ev.calId) || {}).writable !== false &&
        (ev.organizerSelf || !ev.hasGuests);
    const eventCtx = useContextMenu(() => {
        if (!ev) return [];
        const s = useStore.getState();
        const timer = eventTimer(ev, {
            projects: s.settings.projects,
            slotProject: block.kind === "slot" ? block.project || "" : null,
        });
        const label = {
            open: t("menu.open"),
            timer: t("menu.timer"),
            openGoogle: t("event.openGoogle"),
            delete: t("common.delete"),
        };
        const run = {
            open,
            timer: () => s.startEventTimer(timer),
            openGoogle: () => s.platform.openExternal(ev.htmlLink),
            delete: () => s.deleteEvent(ev),
        };
        return eventMenu({ timer: !!timer, link: ev.htmlLink, writable }).map(
            (id) => ({ id, label: label[id], run: run[id] }),
        );
    }, title);
    const taskCtx = useTaskMenu(
        block.type === "task" ? block.task : null,
        open,
    );
    const ctx = ev ? eventCtx : taskCtx;
    return (
        <>
        {ctx.menu}
        <button
            type="button"
            onContextMenu={ctx.props.onContextMenu}
            onKeyDown={ctx.props.onKeyDown}
            className={`chip-ev${past ? " past" : ""}${location ? " loc" : ""}${block.kind === "slot" ? " slot" : ""}${block.kind === "away" ? " away" : ""}`}
            style={{
                "--c": colors.blockColor(block),
                borderStyle: block.type === "task" ? "dashed" : "solid",
            }}
            onPointerDown={(e) => {
                if (!movable) return;
                const rect = e.currentTarget.getBoundingClientRect();
                startDrag(
                    e,
                    block.type === "task"
                        ? { type: "task", task: block.task }
                        : {
                              type: "event",
                              ev: block.event,
                              grabDay: grabDayInBar(
                                  firstDay,
                                  span,
                                  e.clientX,
                                  rect.left,
                                  rect.width,
                              ),
                          },
                    {
                        label: title,
                        onClick: open,
                        source: e.currentTarget,
                    },
                );
            }}
            // A dragged chip opens on pointer release (the drag code); the keyboard and assistive technology click.
            onClick={(e) => (!movable || isKeyboardClick(e)) && open()}
        >
            {location && placeIcon(block.event)}
            {block.overdue && (
                <OverdueMark task={block.task} locale={locale} />
            )}
            {block.kind === "slot" ? (
                <>
                    {kindIcon("slot")}
                    <span className="ellipsis">{title}</span>
                </>
            ) : part ? (
                <>
                    <span className="ellipsis">{title}</span>
                    <span className="chip-part">{partText(part, t)}</span>
                </>
            ) : (
                title
            )}
        </button>
        </>
    );
}

function DayColumn({ day, away, blocks, hourH, today, now, entries }) {
    const t = useT();
    const dropRoutine = useStore((s) => s.dropRoutine);
    const locale = useLocale();
    const planAt = useStore((s) => s.planAt);
    const saveEvent = useStore((s) => s.saveEvent);
    const openPanel = useStore((s) => s.openPanel);
    const project = useColors().project;
    const [hint, setHint] = useState(null);
    const [sel, setSel] = useState(null);
    const colRef = useRef(null);

    // The pointer's place in the column, unrounded: the block's own grab point is taken off before
    // the one rounding to the quarter hour, so it lands exactly where the preview showed it.
    const startFor = (pt, el, p, duration) =>
        dropStart(
            pt.y - el.getBoundingClientRect().top,
            hourH,
            p.offset,
            duration,
            { overMidnight: p.overMidnight },
        );
    const mergeIntoSlot = useStore((s) => s.mergeIntoSlot);
    const snapIntoSlot = useStore((s) => s.snapIntoSlot);
    const ownMinutes = useStore((s) => s.ownMinutes);
    // Where a dragged item would land: {start, duration} in minutes, and for a task the block of its
    // own project it would snap into (a planned task or a slot it overlaps or touches), if any.
    const landing = (pt, p, el) => {
        // A project's card (Tijd): a new slot of the length its card gives.
        if (p.type === "project")
            return {
                start: startFor(pt, el, p, p.minutes),
                duration: p.minutes,
                target: null,
            };
        // A planned routine keeps its own length; one from the list lands as long as it plans.
        if (p.type === "routine") {
            const duration = p.duration || useStore.getState().routinePlace(p.routine).minutes || ROUTINE_MINUTES;
            return {
                start: startFor(pt, el, p, duration),
                duration,
                target: null,
            };
        }
        if (p.type === "event")
            return {
                start: startFor(pt, el, p, p.duration),
                duration: p.duration,
                target: null,
            };
        // A task keeps its own length when it has one (moved on the grid, or out of a slot), else an hour.
        const duration =
            p.task.ps && p.task.pe && p.task.ps.length > 10
                ? ownMinutes(p.task)
                : DEFAULT_TASK_MINUTES;
        const start = startFor(pt, el, p, duration);
        const proj = project(p.task.projectId);
        const target = snapTarget(blocks, {
            projectId: p.task.projectId,
            projectName: proj && proj.name,
            start,
            end: start + duration,
            selfKey: p.task.key,
            // Every project has a slot calendar (its own or the main one), as on the phone.
            newSlot: !!slotCalOf(proj, useStore.getState().calendars),
        });
        return { start, duration, target };
    };
    const ref = useDropTarget({
        accepts: (p) =>
            (p.type === "task" && canTime(p.task)) ||
            // An all-day event moves between days in the all-day row only.
            (p.type === "event" && !p.ev.allDay) ||
            p.type === "project" ||
            p.type === "routine",
        onHover: (pt, p, el) => {
            const { start, duration, target } = landing(pt, p, el);
            if (!target) return setHint({ start, duration, color: p.type === "project" ? p.color : undefined });
            // The merge preview: the slot it would make (or the slot it joins), in the project's colour.
            const color = (project(p.task.projectId) || {}).color;
            if (target.type === "task") {
                const s0 = Math.min(start, target.start);
                setHint({
                    start: s0,
                    duration: duration + taskMinutes(target.task),
                    snap: target.id,
                    color,
                });
            } else
                setHint({
                    start: target.start,
                    duration: target.end - target.start + duration,
                    snap: target.id,
                    color,
                });
        },
        onLeave: () => setHint(null),
        onDrop: (pt, p, el) => {
            setHint(null);
            const { start, duration, target } = landing(pt, p, el);
            const at = atMinutes(day, start);
            if (p.type === "project")
                useStore.getState().dropProject(p, at);
            else if (p.type === "routine")
                dropRoutine(p, dayStart(day), clockOf(start));
            else if (p.type === "event") {
                // Put back where it was: nothing to save.
                if (at.getTime() !== p.ev.start.getTime())
                    saveEvent(p.ev, {
                        start: at,
                        end: new Date(at.getTime() + duration * 60000),
                        allDay: false,
                    });
            }
            else if (target && target.type === "task")
                mergeIntoSlot(p.task, target.task, at, duration);
            else if (target) snapIntoSlot(p.task, target.event);
            // A task with only a start keeps having no end.
            else planAt(p.task, at, startOnlyTask(p.task) ? null : duration);
        },
    });
    const setRefs = (el) => {
        ref.current = el;
        colRef.current = el;
    };

    // A finger on the website scrolls the grid; a tap (no scroll) picks a moment there, as a tap
    // on the phone's grid does (issue #245). The click comes after the pointer events.
    const touched = useRef(false);
    const onClick = (e) => {
        if (!touched.current || e.target !== e.currentTarget) return;
        touched.current = false;
        const min = minutesAt(
            e.clientY - e.currentTarget.getBoundingClientRect().top,
            hourH,
            0,
        );
        openPanel({
            type: "new",
            start: atMinutes(day, min).getTime(),
            end: atMinutes(day, min + 60).getTime(),
            moment: true,
        });
    };
    // A right-click on a free time opens "Nieuw" at that time, as a click does (Wim, 2026-12-11).
    const onContextMenu = (e) => {
        if (e.target !== e.currentTarget) return;
        e.preventDefault();
        const min = minutesAt(
            e.clientY - e.currentTarget.getBoundingClientRect().top,
            hourH,
            0,
        );
        openPanel({
            type: "new",
            start: atMinutes(day, min).getTime(),
            end: atMinutes(day, min + 60).getTime(),
            moment: true,
        });
    };
    // Drag on empty grid: select a range, then "Nieuw" (on Afspraak) for it.
    const onPointerDown = (e) => {
        touched.current = e.pointerType === "touch";
        if (
            e.target !== e.currentTarget ||
            e.button !== 0 ||
            e.pointerType === "touch"
        )
            return;
        const el = e.currentTarget;
        const startMin = minutesAt(
            e.clientY - el.getBoundingClientRect().top,
            hourH,
            0,
        );
        let endMin = startMin + 30;
        // A click (no drag) picks a moment: a task made from it has only a start (Wim, 2026-12-04).
        let dragged = false;
        setSel({ start: startMin, end: endMin });
        // Escape, or a cancelled pointer (the system took it over), drops the selection and opens nothing.
        pointerGesture({
            onMove: (ev) => {
                const y = ev.clientY - el.getBoundingClientRect().top;
                // The day's last quarter has no later one to reach: there the distance tells.
                if (minutesAt(y, hourH, 0) !== startMin || Math.abs(ev.clientY - e.clientY) >= hourH / 4) dragged = true;
                endMin = selectionEnd(startMin, y, hourH);
                setSel({ start: startMin, end: endMin });
            },
            onDone: () => {
                setSel(null);
                openPanel({
                    type: "new",
                    start: atMinutes(day, startMin).getTime(),
                    end: atMinutes(day, endMin).getTime(),
                    moment: !dragged,
                });
            },
            onCancel: () => setSel(null),
        });
    };

    const dayEntries = entries.filter(
        (en) => en.start && sameDay(en.start, day),
    );
    const place = (b) => blockPlace(b);
    return (
        <div
            className={`col${isWeekend(day) ? " weekend" : ""}${away ? " away" : ""}`}
            ref={setRefs}
            onPointerDown={onPointerDown}
            onClick={onClick}
            onContextMenu={onContextMenu}
            aria-label={day.toLocaleDateString(locale, {
                weekday: "long",
                day: "numeric",
                month: "long",
            })}
            role="group"
        >
            {blocks.map((b) =>
                b.type === "routine" ? (
                    <RoutineBlock
                        key={b.id}
                        block={b}
                        place={place(b)}
                        hourH={hourH}
                        rowH={NO_END_ROW}
                    />
                ) : (
                    <Block
                        key={b.id}
                        block={b}
                        place={place(b)}
                        day={day}
                        hourH={hourH}
                        now={now}
                        snap={hint && hint.snap === b.id}
                    />
                ),
            )}
            <div className="time-lane" aria-label={t("time.lane")}>
                {dayEntries.map((en) => {
                    const end = en.end || (en.running ? now : en.start);
                    const top = (minutesOfDay(en.start) / 60) * hourH;
                    const h = Math.max(4, ((end - en.start) / 3600000) * hourH);
                    return (
                        <button
                            key={en.id}
                            type="button"
                            className={`time-bar ${en.running ? "running" : ""}`}
                            style={{
                                top,
                                height: h,
                                "--c": (project(en.projectId) || {}).color,
                            }}
                            title={`${en.description || t("event.untitled")} ${fmtTime(en.start)}`}
                            aria-label={`${t("time.entry")}: ${en.description || t("event.untitled")}`}
                            onClick={() =>
                                openPanel({ type: "time", id: en.id })
                            }
                        />
                    );
                })}
            </div>
            {today && (
                <div
                    className="now-line"
                    style={{ top: (minutesOfDay(now) / 60) * hourH }}
                    aria-hidden="true"
                />
            )}
            {hint && (
                <div
                    className={`drop-hint ${hint.snap ? "merge" : ""}`}
                    style={{
                        top: (Math.max(0, hint.start) / 60) * hourH,
                        height: ((Math.min(1440, hint.start + hint.duration) - Math.max(0, hint.start)) / 60) * hourH,
                        ...(hint.color ? { "--c": hint.color } : {}),
                    }}
                >
                    {hint.snap && (
                        <span className="drop-hint-label">
                            {t("slot.mergeHint")}
                        </span>
                    )}
                </div>
            )}
            {sel && (
                <div
                    className="ghost-sel"
                    style={{
                        top: (sel.start / 60) * hourH,
                        height: ((sel.end - sel.start) / 60) * hourH,
                    }}
                >
                    {fmtTime(atMinutes(day, sel.start))} –{" "}
                    {fmtTime(atMinutes(day, sel.end))}
                </div>
            )}
        </div>
    );
}

function Block({ block, place, day, hourH, now, snap }) {
    const t = useT();
    useLocale();
    const colors = useColors();
    const openPanel = useStore((s) => s.openPanel);
    const snapIntoSlot = useStore((s) => s.snapIntoSlot);
    const linkMeeting = useStore((s) => s.linkMeeting);
    const reorderSlot = useStore((s) => s.reorderSlot);
    const slotItems = useStore((s) => s.slotItems);
    const reorderMeeting = useStore((s) => s.reorderMeeting);
    const saveEvent = useStore((s) => s.saveEvent);
    const calendars = useStore((s) => s.calendars);
    const [ins, setIns] = useState(null);
    const listRef = useRef(null);
    const isEvent = block.type === "event";
    const ev = block.event;
    const title = isEvent ? eventTitle(ev, t) : block.task.title;
    const start = isEvent ? ev.start : new Date(block.task.ps);
    // The end while its bottom edge is dragged (minutes of the day), shown before it is saved.
    const [resizeTo, setResizeTo] = useState(null);
    const savedEnd = isEvent
        ? ev.end
        : block.task.pe
          ? new Date(block.task.pe)
          : new Date(start.getTime() + DEFAULT_TASK_MINUTES * 60000);
    const end =
        resizeTo === null
            ? savedEnd
            : new Date(savedEnd.getTime() + (resizeTo - block.end) * 60000);
    // A task with a start and no end is one row high (dayBlocks gives it NO_END_MINUTES of room).
    const noEnd = !isEvent && !!block.noEnd;
    const short = noEnd || end - start <= 35 * 60000;
    const writable = isEvent
        ? (calendars.find((c) => c.id === ev.calId) || {}).writable !== false &&
          (ev.organizerSelf || !ev.hasGuests)
        : true;
    const style = {
        top: (block.start / 60) * hourH,
        height: noEnd
            ? NO_END_ROW
            : Math.max(
                  NO_END_ROW,
                  (((resizeTo ?? block.end) - block.start) / 60) * hourH - 2,
              ),
        ...place,
        "--c": colors.blockColor(block),
    };
    // Every timed event takes tasks: a slot in its description, any other event (with or without
    // guests) as links in the planning document.
    const host = isEvent
        ? { kind: block.kind, calId: ev.calId, id: ev.id }
        : null;
    // A slot's task list is in its description: only a writable slot takes tasks in or lets them go.
    // Other events' links live in the planning document, so even a read-only event can.
    // Out of office takes no tasks (hostsTasks).
    const listOk =
        !!host &&
        block.kind !== "away" &&
        (block.kind !== "slot" || writable);
    // A slot takes any task, as an event does (Wim, 2026-12-20; it used to take only its own project's).
    const ref = useDropTarget({
        accepts: (p) =>
            p.type === "task" && listOk && canTime(p.task),
        onHover: (pt) => {
            if (!listRef.current)
                return setIns(block.kind === "slot" ? 0 : null);
            const rows = [...listRef.current.querySelectorAll("li")].map(
                (li) => {
                    const r = li.getBoundingClientRect();
                    return {
                        top: r.top,
                        height: r.height,
                        left: r.left,
                        width: r.width,
                    };
                },
            );
            setIns(insertIndex(pt.y, rows, pt.x));
        },
        onLeave: () => setIns(null),
        onDrop: (_pt, p) => {
            const at = ins;
            setIns(null);
            if (block.kind === "slot") snapIntoSlot(p.task, ev, at);
            else linkMeeting(p.task, ev, at);
        },
    });
    // A task inside the event: drag it to reorder, onto another event, or onto the
    // grid to plan it on its own. Alt+Up/Down moves it inside its event from the keyboard.
    const openTask = (task) => openPanel({ type: "task", key: task.key });
    const taskDown = (e, task) => {
        if (task.missing) return; // a task Planner can't find: the event opens, as before
        e.stopPropagation();
        if (listOk)
            startDrag(
                e,
                { type: "task", task, from: host },
                {
                    label: task.title,
                    onClick: () => openTask(task),
                    source: e.currentTarget,
                },
            );
    };
    // A movable task opens on pointer release (the drag code); the keyboard click and a fixed task open here.
    const taskClick = (e, task) => {
        e.stopPropagation();
        if (isKeyboardClick(e) || !listOk) openTask(task);
    };
    const onTaskKey = (e, task, i) => {
        if (
            !e.altKey ||
            (e.key !== "ArrowUp" && e.key !== "ArrowDown") ||
            !listOk
        )
            return;
        e.preventDefault();
        e.stopPropagation();
        const items = block.kind === "slot" ? slotItems(ev) : tasks;
        const to = e.key === "ArrowUp" ? i - 1 : i + 2;
        // A slot's completed tasks come after the rows drawn (its open tasks) and stay there.
        if (to < 0 || to > tasks.length) return;
        if (block.kind === "slot") reorderSlot(ev, moveItem(items, i, to));
        else
            reorderMeeting(
                ev,
                moveItem(items, i, to).map((x) => x.key),
            );
    };
    const open = () =>
        openPanel(
            isEvent
                ? { type: "event", calId: ev.calId, id: ev.id }
                : { type: "task", key: block.task.key },
        );
    // An invitation's time is the organizer's: it doesn't move (as it doesn't resize).
    const dragOk = isEvent
        ? writable && !ev.allDay && (ev.organizerSelf || !ev.hasGuests)
        : canDay(block.task);
    const onPointerDown = (e) => {
        e.stopPropagation();
        if (!dragOk) return;
        const rect = e.currentTarget.getBoundingClientRect();
        // Where in the block it was picked up, in minutes (not rounded: the drop rounds once).
        // The part after midnight counts the hours before it too.
        const before = Math.max(0, (atMinutes(day, block.start) - start) / 60000);
        const offset = before + ((e.clientY - rect.top) / hourH) * 60;
        const duration = Math.round((end - start) / 60000);
        const over = overMidnight(start, end);
        startDrag(
            e,
            isEvent
                ? { type: "event", ev, offset, duration, overMidnight: over, grabDay: day }
                : { type: "task", task: block.task, offset, overMidnight: over },
            { label: title, onClick: open, source: e.currentTarget },
        );
    };
    // Drag the bottom edge of an event or slot to change where it ends, in quarter hours.
    // Over midnight only the last part has the event's own end.
    const resizable = isEvent && dragOk && savedEnd <= atMinutes(day, 1440);
    const onResizeDown = (e) => {
        if (e.button !== 0) return;
        e.stopPropagation();
        e.preventDefault();
        let to = block.end;
        setResizeTo(to);
        // Escape, or a cancelled pointer, changes nothing.
        pointerGesture({
            onMove: (m) => {
                // Read at every move: the hours may have scrolled under the pointer.
                const el = blockRef.current;
                if (!el) return;
                to = resizeEnd(
                    block.start,
                    block.start +
                        ((m.clientY - el.getBoundingClientRect().top) / hourH) * 60,
                );
                setResizeTo(to);
            },
            onDone: () => {
                setResizeTo(null);
                if (to !== block.end)
                    saveEvent(ev, {
                        start: ev.start,
                        end: new Date(ev.end.getTime() + (to - block.end) * 60000),
                        allDay: false,
                    });
                // A click on the edge is a click on the block.
                else if (e.pointerType === "touch") afterTouch(window, open);
                else open();
            },
            onCancel: () => setResizeTo(null),
        });
    };
    // An open task, and a time slot or meeting holding open tasks, stay active until the end of
    // their day and fade after it (Wim, 2026-12-12); a task brought to today doesn't fade.
    const past =
        !block.overdue &&
        eventFadeAt(
            { end },
            block.type === "task" || (block.tasks || []).length > 0,
        ) <= now;
    const tasks = block.tasks || [];
    // A slot keeps its length, so its tasks fit in it: side by side when lines run short (chipLayout).
    const lay = tasks.length ? chipLayout(style.height, tasks.length) : null;
    const inline = !!lay && lay.header > 0;
    const oneLine = lay ? inline : short;
    // The hours beside the grid show the time (Wim, 2026-12-24), so the title takes the block's lines;
    // only a block whose end is dragged says where it lands.
    const sizing = resizeTo !== null;
    const wraps = !lay && !oneLine && !sizing;
    const perRow = lay
        ? inline
            ? tasks.map(() => lay.header)
            : lay.rows.flatMap((n) => Array(n).fill(n))
        : [];
    const side = perRow.some((n) => n > 1);
    // The right-click menu (lib/contextMenus.js): an event's open, timer, Google Calendar and delete;
    // a task's the same menu as its card.
    const blockRef = useRef(null);
    const eventCtx = useContextMenu(() => {
        if (!isEvent) return [];
        const s = useStore.getState();
        const timer = eventTimer(ev, {
            projects: s.settings.projects,
            slotProject: block.kind === "slot" ? block.project || "" : null,
            tasks: tasks.map((x) => x.task || x),
        });
        const label = { open: t("menu.open"), timer: t("menu.timer"), openGoogle: t("event.openGoogle"), delete: t("common.delete"), split: t("menu.split"), fit: t("menu.fit") };
        const run = {
            open: () => openPanel({ type: "event", calId: ev.calId, id: ev.id }),
            timer: () => s.startEventTimer(timer),
            openGoogle: () => s.platform.openExternal(ev.htmlLink),
            delete: () => s.deleteEvent(ev),
            split: () => s.splitSlot(ev),
            fit: () => s.fitSlot(ev),
        };
        // A slot's Opsplitsen and Lengte aanpassen (lib/planning.js blockMenu) before Verwijderen.
        const ids = eventMenu({ timer: !!timer, link: ev.htmlLink, writable });
        const slot = blockMenu({ kind: block.kind, allDay: ev.allDay, writable, tasks: tasks.length });
        const at = ids.includes("delete") ? ids.indexOf("delete") : ids.length;
        return [...ids.slice(0, at), ...slot, ...ids.slice(at)].map((id) => ({ id, label: label[id], run: run[id] }));
    }, title);
    const taskCtx = useTaskMenu(isEvent ? null : block.task, () => openPanel({ type: "task", key: block.task.key }));
    const ctx = isEvent ? eventCtx : taskCtx;
    const openRef = useRef(null);
    const setRefs = (el) => {
        blockRef.current = el;
        ref.current = el;
    };
    const kindName =
        block.kind === "slot"
            ? t("kind.slot")
            : block.kind === "meeting"
              ? t("kind.meeting")
              : block.kind === "away" || block.kind === "focus"
                ? t(`kind.${block.kind}`)
                : "";
    // The block is a group: one button that opens it, then a button per task. The whole block drags.
    return (
        <div
            ref={setRefs}
            data-item={block.id}
            className={`block ${block.type === "task" ? "task" : ""} ${isEvent && block.kind !== "away" ? "takes-tasks" : ""} ${block.kind === "away" ? "away" : ""} ${isEvent && showsFree(ev) ? "free" : ""} ${past ? "past" : ""} ${oneLine ? "short" : ""} ${wraps ? "wraps" : ""} ${isTall(style.height) ? "tall" : ""} ${inline ? "inline-tasks" : ""} ${snap ? "snap-target" : ""}`}
            style={wraps ? { ...style, "--title-lines": titleLines(style.height) } : style}
            role="group"
            aria-label={title}
            onPointerDown={onPointerDown}
            onClick={(e) => !dragOk && !isKeyboardClick(e) && open()}
            onContextMenu={ctx.props.onContextMenu}
        >
            {ctx.menu}
            <button
                type="button"
                ref={openRef}
                className="block-open"
                aria-label={`${title}, ${fmtTime(start)}${noEnd ? "" : ` – ${fmtTime(end)}`}${kindName ? `, ${kindName}` : ""}`}
                onClick={(e) => isKeyboardClick(e) && open()}
                onKeyDown={ctx.props.onKeyDown}
                aria-haspopup="menu"
                aria-keyshortcuts="Shift+F10"
            >
                <span className="bt">
                    {isEvent && kindIcon(block.kind)}
                    <span className="ellipsis">{title}</span>
                </span>
                {sizing && (
                    <span className="bm">
                        {fmtTime(start)}{" "}
                        <span className="bm-end">– {fmtTime(end)}</span>
                    </span>
                )}
            </button>
            {tasks.length > 0 && (
                <ol
                    ref={listRef}
                    className={side && !inline ? "side" : undefined}
                    style={inline ? { "--n": tasks.length } : undefined}
                >
                    {tasks.map((task, i) => (
                        <li
                            key={task.key}
                            className={
                                !task.missing && listOk ? "movable" : undefined
                            }
                            style={
                                perRow[i] > 1 && !inline
                                    ? {
                                          width: `calc((100% - ${(perRow[i] - 1) * 2}px) / ${perRow[i]})`,
                                      }
                                    : undefined
                            }
                            onPointerDown={(e) => taskDown(e, task)}
                            // A movable task opens on pointer release (the drag code), not the slot or meeting.
                            onClick={(e) =>
                                !task.missing && listOk && e.stopPropagation()
                            }
                        >
                            {ins === i && <div className="ins" />}
                            {task.missing ? (
                                <span className="block-task">
                                    <CheckmarkCircle16Regular
                                        className="task-icon"
                                        aria-hidden="true"
                                    />
                                    <span className="ellipsis">
                                        {task.title || t("slot.unknownTask")}
                                    </span>
                                </span>
                            ) : (
                                <button
                                    type="button"
                                    className="block-task"
                                    aria-keyshortcuts={
                                        listOk
                                            ? "Alt+ArrowUp Alt+ArrowDown"
                                            : undefined
                                    }
                                    onClick={(e) => taskClick(e, task)}
                                    onKeyDown={(e) => onTaskKey(e, task, i)}
                                >
                                    {listOk && (
                                        <span
                                            className="grip"
                                            aria-hidden="true"
                                        >
                                            <ReOrderDotsVertical16Regular />
                                        </span>
                                    )}
                                    <CheckmarkCircle16Regular
                                        className="task-icon"
                                        aria-hidden="true"
                                    />
                                    <OwnTime task={task} block={block} />
                                    <span className="ellipsis">
                                        {task.title}
                                    </span>
                                </button>
                            )}
                        </li>
                    ))}
                    {ins === tasks.length && <div className="ins" />}
                </ol>
            )}
            {block.kind === "slot" && !tasks.length && ins !== null && (
                <div className="ins" />
            )}
            {resizable && (
                <div
                    className={`resize-edge${resizeTo !== null ? " active" : ""}`}
                    title={t("menu.resize")}
                    aria-hidden="true"
                    onPointerDown={onResizeDown}
                    onClick={(e) => e.stopPropagation()}
                />
            )}
        </div>
    );
}

/**
 * The time a task in a time slot has of its own, before its title ("15:00"), as on Android; nothing
 * when it simply has the slot's times (lib/planning.js slotOwnTime; Wim, 2026-12-19).
 */
function OwnTime({ task, block }) {
    const own = block.event && !block.event.allDay && inSlotWindow(task, block.event) ? slotOwnTime(task, block.event) : null;
    return own ? <span className="own-time">{fmtTime(own.start)}</span> : null;
}

/** Where the full and the small month are scrolled to; outside them, so Back from a clicked day finds the same weeks. */
const monthFollow = createMonthFollow();
const smallFollow = createMonthFollow();

/**
 * The month: five weeks fill the calendar and the weeks scroll up and down without end (Wim, 2026-12-28, as
 * the phone), with only those on and near the screen drawn. The title follows the month in the middle; the
 * chosen day stays. `mini`: the small month over the list, with weeks of that height (px) and a block per item.
 * A click on a day opens its week; in the small month it only chooses the day.
 */
function MonthGrid({ mini = 0 }) {
    const locale = useLocale();
    const t = useT();
    const weekStart = useStore((s) => s.settings.weekStart);
    const pickDay = useStore((s) => s.pickDay);
    const now = useStore((s) => s.now);
    const jump = useStore((s) => s.monthJump);
    const anchor = useStore((s) => s.device.anchor);
    const scrolledTo = useStore((s) => s.monthShown);
    const shown = scrolledTo || anchor;
    const follow = mini ? smallFollow : monthFollow;
    const data = useVisibleData();
    const scroller = useRef(null);
    const [area, setArea] = useState(0);
    const [top, setTop] = useState(() => follow.place().top);
    const openDay = useStore((s) => s.openDay);
    const weekH = mini ? (area ? mini : 0) : weekHeight(area, 96);
    // As many items per day as fit (as Google Calendar).
    const fit = linesThatFit(weekH);
    const todayKey = ymd(new Date(now));
    useLayoutEffect(() => {
        const el = scroller.current;
        const measure = () => setArea(el.clientHeight);
        measure();
        if (typeof ResizeObserver === "undefined") return undefined;
        const ro = new ResizeObserver(measure);
        ro.observe(el);
        return () => ro.disconnect();
    }, []);
    const reportToday = useCallback(
        () =>
            useStore.getState().setMonthToday(
                weekInSight(weekIndex(parseYMD(todayKey), weekStart), follow.place(), area, weekH),
            ),
        [follow, todayKey, weekStart, area, weekH],
    );
    // Another month chosen from outside (Vandaag, the arrows, a search result) goes there; a new height
    // keeps the same weeks in place. The month's own scrolling changes nothing here.
    const placed = useRef(0);
    const seen = useRef({});
    const aimed = useRef(null);
    useLayoutEffect(() => {
        if (!weekH) return;
        const rows = Math.floor((area + 5) / weekH);
        const day = parseYMD(shown);
        const week = weekIndex(parseYMD(anchor), weekStart);
        const first = weekIndex(new Date(day.getFullYear(), day.getMonth(), 1), weekStart);
        const { day: before, area: room, n } = seen.current;
        const from = follow.place().top;
        let jumps = follow.jumps(shown, jump.n);
        // The list scrolled to a day out of sight, or the small month has more or less room: it comes along.
        const lost = !scrolledTo && ((mini && room !== area) || (before !== anchor && (week < from || week >= from + rows)));
        // Where that is: the month's first week, or later when the day would be under the edge.
        const near = scrolledTo ? first : smallMonthTop(first, week, rows);
        let to = near;
        // Vandaag, a search result and opening the calendar have a place of their own (topWeek). The area
        // can still grow after the first measure: aimed again, as long as nothing was scrolled.
        const at = follow.place();
        const aim = aimed.current;
        const again = !jumps && aim && aim.rows !== rows && aim.shown === shown && at.top === aim.top && !at.part;
        if (again || (jumps && n !== jump.n)) {
            jumps = true;
            to = topWeek(day, parseYMD(todayKey), weekStart, rows, jump.show);
            if (!scrolledTo && (week < to || week >= to + rows)) to = near;
            aimed.current = { rows, shown, top: to };
        }
        seen.current = { day: anchor, area, n: jump.n };
        if (lost) jumps = true;
        if (jumps) follow.jumped(shown, to);
        if (jumps || placed.current !== weekH) {
            const at = follow.place();
            scroller.current.scrollTop = (at.top + at.part) * weekH;
            placed.current = weekH;
            setTop(at.top);
        }
        reportToday();
    }, [follow, mini, anchor, scrolledTo, shown, jump, weekH, area, weekStart, todayKey, reportToday]);
    useLayoutEffect(() => () => useStore.getState().setMonthToday(null), []);
    const onScroll = () => {
        if (!weekH) return;
        const at = placeAt(scroller.current.scrollTop, weekH);
        const day = follow.scrolled(
            at,
            monthOfWeek(middleWeek(at, area, weekH), weekStart),
            new Date(now),
        );
        setTop(at.top);
        if (day) useStore.getState().monthScrolled(day);
        reportToday();
    };
    // The keys that scroll keep working when the day they were pressed on scrolls out of the list;
    // Home and End would go to 1970 and 2161. On a day the arrows choose another one.
    const byKey = useRef(false);
    const onKeyDown = (e) => {
        if (e.altKey || e.ctrlKey || e.metaKey) return;
        const days = e.target.dataset.day && { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }[e.key];
        if (days) {
            e.preventDefault();
            e.stopPropagation();
            byKey.current = true;
            pickDay(addDays(parseYMD(anchor), days));
        } else if (e.key === "Home" || e.key === "End") e.preventDefault();
        else if (["PageUp", "PageDown", "ArrowUp", "ArrowDown"].includes(e.key))
            scroller.current.focus({ preventScroll: true });
    };
    // Ctrl + scroll or a trackpad pinch on a week zooms in on it: its hours.
    useEffect(() => {
        const el = scroller.current;
        if (mini) return undefined;
        const onWheel = (e) => {
            if (!e.ctrlKey) return;
            e.preventDefault();
            if (zoomBusy() || e.deltaY >= 0) return;
            const day = document.elementsFromPoint(e.clientX, e.clientY).find((x) => x.dataset.cell);
            if (!day) return;
            zoomDone();
            openDay(parseYMD(day.dataset.cell));
        };
        el.addEventListener("wheel", onWheel, { passive: false });
        return () => el.removeEventListener("wheel", onWheel);
    }, [mini, openDay]);
    // While a task is dragged and held near the top or bottom edge, the weeks scroll on.
    // Only at the very edge of the small month, so an item can be held on a day of its last row.
    useDragEdgeScroll(scroller, mini ? 3 : 8, 0, null, mini ? 10 : 48);
    // The same day arrays while a week stays drawn, so it isn't worked out again on every scroll.
    const kept = useRef({ weekStart, weeks: new Map() });
    const onScreen = weekH ? Math.ceil(area / weekH) : 0;
    const weeks = useMemo(() => {
        const old = kept.current.weekStart === weekStart ? kept.current.weeks : new Map();
        const out = new Map();
        if (onScreen)
            for (let i = Math.max(0, top - OVERSCAN); i <= Math.min(COUNT - 1, top + onScreen + OVERSCAN); i++)
                out.set(i, old.get(i) || weekDays(i, weekStart));
        kept.current = { weekStart, weeks: out };
        return [...out];
    }, [top, onScreen, weekStart]);
    useEffect(() => {
        if (!byKey.current) return;
        const day = scroller.current.querySelector(`[data-day="${anchor}"]`);
        if (!day) return;
        day.focus({ preventScroll: true });
        // A week that just came into sight can't take the focus yet: tried again once it can.
        if (document.activeElement === day) byKey.current = false;
    }, [anchor, weeks]);
    const heads = useMemo(() => weekDays(0, weekStart), [weekStart]);
    const Week = mini ? SmallWeek : MonthWeek;
    return (
        <div className={`month-box${mini ? " mini" : ""}`}>
            <div className="month-names" aria-hidden="true">
                {heads.map((d) => (
                    <span key={d.getDay()} className={d.getDay() === new Date(now).getDay() ? "today" : undefined}>
                        {d.toLocaleDateString(locale, { weekday: "short" })}
                    </span>
                ))}
            </div>
            <div
                className="month"
                ref={scroller}
                role="region"
                aria-label={t("view.month")}
                tabIndex={0}
                onScroll={onScroll}
                onKeyDown={onKeyDown}
            >
                <div className="month-weeks" style={{ height: COUNT * weekH }}>
                    {weeks.map(([i, week]) => (
                        <Week
                            key={i}
                            week={week}
                            top={i * weekH}
                            height={weekH}
                            away={i < top || i > top + onScreen}
                            fit={fit}
                            month={shown.slice(0, 7)}
                            chosen={week.some((d) => ymd(d) === anchor) ? anchor : null}
                            now={now}
                            data={data}
                            onPickDay={mini ? pickDay : openDay}
                            locale={locale}
                        />
                    ))}
                </div>
            </div>
        </div>
    );
}

/** The number of a day; the 1st says its month too ("1 jan"), as the weeks run on without a heading. */
const dayNumber = (day, locale) =>
    day.getDate() === 1 ? day.toLocaleDateString(locale, { day: "numeric", month: "short" }) : day.getDate();

/** Holding a day of `week` (px place in `row`) starts a new item for that whole day: the handlers for its row. */
function useHoldDay(row, week) {
    const openPanel = useStore((s) => s.openPanel);
    const held = useRef(false);
    const pointer = useRef(null);
    const press = useMemo(
        () =>
            createLongPress(({ x }) => {
                const r = row.current?.getBoundingClientRect();
                if (r) openAllDay(openPanel, week[weekColumn(x, r.left, r.width)]);
            }),
        [openPanel, row, week],
    );
    useEffect(() => () => press.cancel(), [press]);
    return {
        onPointerDown: (e) => {
            pointer.current = e.pointerType;
            if (e.button === 0 && e.isPrimary) press.down(e.clientX, e.clientY);
        },
        onPointerMove: (e) => press.move(e.clientX, e.clientY),
        onPointerUp: () => {
            held.current = press.up();
        },
        onPointerCancel: () => press.cancel(),
        onPointerLeave: () => press.cancel(),
        // The click that ends a hold opens nothing (the new item is already open); a long
        // touch doesn't bring up the browser's menu.
        onClickCapture: (e) => {
            if (!held.current) return;
            held.current = false;
            e.preventDefault();
            e.stopPropagation();
        },
        onContextMenu: (e) => pointer.current === "touch" && e.preventDefault(),
    };
}

/** Saturday or Sunday: its background is tinted in the month and the list, so a week shows where it ends (Wim, 2026-12-28). */
const isWeekend = (day) => day.getDay() % 6 === 0;

/** One week of the small month: seven dates with a block per item, the items of several days as thin lines (smallWeek). */
const SmallWeek = memo(function SmallWeek({ week, top, height, away, month, chosen, now, data, onPickDay, locale }) {
    const row = useRef(null);
    const hold = useHoldDay(row, week);
    const load = useDayLoad();
    const colorOf = useMonthColor();
    const days = useMemo(() => week.map((day) => dayBlocks({ day, ...data })), [week, data]);
    const { lines, blocks } = useMemo(() => smallWeek(days), [days]);
    return (
        <div className={`mweek${chosen ? " chosen" : ""}`} ref={row} style={{ top, height }} inert={away} {...hold}>
            {week.map((d, i) => (
                <SmallDay
                    key={ymd(d)}
                    day={d}
                    other={ymd(d).slice(0, 7) !== month}
                    today={sameDay(d, new Date(now))}
                    chosen={ymd(d) === chosen}
                    load={load(days[i].timed)}
                    // Under the lines of its own day.
                    under={lines.reduce((n, l) => (l.first <= i && i <= l.last ? Math.max(n, l.line + 1) : n), 0)}
                    blocks={blocks[i]}
                    colorOf={colorOf}
                    holds={{ timed: days[i].timed, loaded: eventsLoadedOn(d, data.loadedRange) }}
                    onPickDay={onPickDay}
                    locale={locale}
                />
            ))}
            {lines.map(({ item, first, last, line }) => (
                <span
                    key={item.id}
                    aria-hidden="true"
                    className="mini-line"
                    style={{ "--c": colorOf(item), "--line": line, left: `calc(${(first / 7) * 100}% + 6px)`, width: `calc(${((last - first + 1) / 7) * 100}% - 12px)` }}
                />
            ))}
        </div>
    );
});

/** The colour of an item, also of one of a compact calendar. */
function useMonthColor() {
    const colors = useColors();
    return (b) => colors.blockColor(b.type === "label" ? { ...b, type: "event" } : b);
}

function SmallDay({ day, other, today, chosen, load, under, blocks, colorOf, holds, onPickDay, locale }) {
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const drop = dayDrop(dayStart(day), planAt, holds);
    const ref = useDropTarget({
        ...drop,
        // Held on a day the item brings its hours; dropped at once it takes the first free time.
        ...holdOn(`day:${ymd(day)}`, HOLD_PHONE, () => useStore.getState().openDay(day)),
        onDrop: (pt, p) => {
            drop.onDrop(pt, p);
            const s = useStore.getState();
            s.pickDay(day);
            // With the tasks open the hours come back for the next one.
            if (s.device.dockOpen) s.setDock(true);
        },
    });
    const pointer = useRef(null);
    return (
        <button
            type="button"
            ref={ref}
            data-day={ymd(day)}
            className={`mini-day${other ? " other" : ""}${isWeekend(day) ? " weekend" : ""}${today ? " today" : ""}${chosen ? " chosen" : ""}`}
            // One stop for Tab; the arrow keys go to the other days.
            tabIndex={chosen ? 0 : -1}
            aria-current={today ? "date" : undefined}
            aria-pressed={chosen}
            aria-label={[longDate(day, locale), load.text].filter(Boolean).join(", ")}
            onClick={() => onPickDay(day)}
            onPointerDown={(e) => (pointer.current = e.pointerType)}
            onContextMenu={(e) => {
                e.preventDefault();
                // A finger held on the day already makes something for the whole day.
                if (pointer.current === "touch") return;
                openPanel({ type: "new", day: ymd(day) });
            }}
        >
            <span className="day-tile">{day.getDate()}</span>
            <span className="mini-blocks" style={{ "--under": under }} aria-hidden="true">
                {blocks.map((b) => (
                    <i key={b.id} className={b.type === "event" ? undefined : "todo"} style={{ "--c": colorOf(b) }} />
                ))}
            </span>
        </button>
    );
}

/**
 * One week of the month: the day cells (drop targets; a click on a day or its number opens it) with the items
 * over them, an item on several days as one bar across them (weekLayout, as Google Calendar and
 * the Android app), and "+N meer" where not all fit. Holding a day (on an item too) starts a new
 * item for that whole day, as the phone's month and the all-day row; items don't move in the
 * month (Wim, 2026-12-11). Before the days the week's number and its arrow (WeekToggle).
 */
const MonthWeek = memo(function MonthWeek({ week, top, height, away, fit, month, chosen, now, data, onPickDay, locale }) {
    const t = useT();
    const row = useRef(null);
    const hold = useHoldDay(row, week);
    const load = useDayLoad();
    const days = useMemo(
        () => week.map((day) => dayBlocks({ day, ...data })),
        [week, data],
    );
    const items = useMemo(
        () =>
            days.map(({ allDay, timed }) => [
                ...allDay,
                ...timed.sort((a, b) => a.start - b.start),
            ]),
        [days],
    );
    const layout = useMemo(
        () => weekLayout(items, fit, (b) => b.id),
        [items, fit],
    );
    return (
        <div
            className="mweek"
            data-week={ymd(week[0])}
            ref={row}
            style={{ top, height }}
            // A week off screen is only there for the next scroll: Tab passes it by.
            inert={away}
            {...hold}
        >
            <WeekToggle keys={week.map(ymd)} />
            {week.map((d, i) => (
                <MonthCell
                    key={ymd(d)}
                    day={d}
                    labels={days[i].labels}
                    other={ymd(d).slice(0, 7) !== month}
                    today={sameDay(d, new Date(now))}
                    past={pastDay(d, now)}
                    chosen={ymd(d) === chosen}
                    load={load(days[i].timed)}
                    holds={{ timed: days[i].timed, loaded: eventsLoadedOn(d, data.loadedRange) }}
                    onPickDay={() => onPickDay(d)}
                    locale={locale}
                />
            ))}
            {layout.bars.map((bar) => (
                <div
                    key={bar.item.id}
                    data-item={bar.item.id}
                    className="mbar"
                    style={{
                        left: `calc(${(bar.first / 7) * 100}% + 3px)`,
                        width: `calc(${((bar.last - bar.first + 1) / 7) * 100}% - 6px)`,
                        top: barTop(bar.line),
                    }}
                >
                    {/* A past event fades as in the other views (issue #229); an open task after its day (2026-12-12). */}
                    <BlockChip
                        block={bar.item}
                        past={blockPast(bar.item, now)}
                        drag={false}
                    />
                </div>
            ))}
            {layout.hidden.map((n, col) =>
                n ? (
                    <button
                        key={ymd(week[col])}
                        type="button"
                        className="planned-toggle mbar"
                        style={{
                            left: `calc(${(col / 7) * 100}% + 3px)`,
                            width: `calc(${100 / 7}% - 6px)`,
                            top: barTop(layout.moreLine[col]),
                        }}
                        onClick={() => onPickDay(week[col])}
                    >
                        {t("cal.more", { n })}
                    </button>
                ) : null,
            )}
        </div>
    );
});

function MonthCell({ day, labels, other, today, past, chosen, load, holds, onPickDay, locale }) {
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const ref = useDropTarget({
        ...dayDrop(dayStart(day), planAt, holds),
        // Held on a day the item opens its week, to drop it on an hour; dropped at once it takes the first free time.
        ...holdOn(`day:${ymd(day)}`, HOLD_DAY, onPickDay),
    });
    return (
        <div
            className={`mcell${other ? " other" : ""}${isWeekend(day) ? " weekend" : ""}`}
            data-cell={ymd(day)}
            ref={ref}
            // A click anywhere on the day opens its week; the number stays the button for the keyboard
            // and screen readers.
            onClick={(e) => !e.target.closest("button") && onPickDay()}
            // A right-click on the day makes something on it, as "+" on a day shown (Wim, 2026-12-11).
            onContextMenu={(e) => {
                if (e.target.closest("button")) return;
                e.preventDefault();
                openPanel({ type: "new", day: ymd(day) });
            }}
        >
            {/* The day line sits beside the number, so the chips below keep their place (barTop). */}
            <div className="mhead">
                <button
                    type="button"
                    className={`day-tile${today ? " today" : ""}`}
                    data-day={ymd(day)}
                    // One stop for Tab; the arrow keys go to the other days.
                    tabIndex={chosen ? 0 : -1}
                    onClick={onPickDay}
                    aria-current={today ? "date" : undefined}
                    aria-label={[longDate(day, locale), load.text].filter(Boolean).join(", ")}
                >
                    {dayNumber(day, locale)}
                </button>
                {/* No working location in the month: it is there nearly every day (as on Android). */}
                <DayLine
                    labels={(labels || []).filter((l) => l.kind !== "location")}
                    past={past}
                    max={4}
                    onOpenDay={onPickDay}
                />
            </div>
        </div>
    );
}

/**
 * The list of days under the small month, a block per week (lib/scheduleWeeks.js), without end either
 * way: four weeks first, four more each time its end scrolls into view (moreSchedule) and four earlier ones
 * when its top does (earlierSchedule; the list keeps its place). Every day shows, an empty one too. The day
 * at the top is the chosen one, in the month and the week too. Dragging works as in the week (Wim,
 * 2026-12-14): see ScheduleEntry and dayDrop.
 */
/** With few items the list grows by itself to fill its area, up to this many days; further only by scrolling. */
const SCHEDULE_FILL = 182;
/** The height of a week's heading, which stays at the top of the list while its days scroll under it (px). */
const LIST_HEAD = 40;

function ScheduleList() {
    const locale = useLocale();
    const t = useT();
    const now = useStore((s) => s.now);
    const anchor = useStore((s) => s.device.anchor);
    const openDay = useStore((s) => s.openDay);
    const startKey = useStore((s) => s.listFrom);
    const len = useStore((s) => s.scheduleLen);
    const jump = useStore((s) => s.listJump);
    const moreSchedule = useStore((s) => s.moreSchedule);
    const earlierSchedule = useStore((s) => s.earlierSchedule);
    const listScrolled = useStore((s) => s.listScrolled);
    const data = useVisibleData();
    const load = useDayLoad();
    const todayKey = ymd(new Date(now));
    const weekStart = useStore((s) => s.settings.weekStart);
    const weeks = useMemo(() => {
        const { start, end } = listSpan(startKey, len, weekStart);
        const days = [];
        for (let d = start; d < end; d = addDays(d, 1)) days.push(d);
        return scheduleWeeks(scheduleDays({ days, today: parseYMD(todayKey), ...data }), weekStart);
    }, [startKey, len, weekStart, data, todayKey]);
    const thisWeek = ymd(viewRange("week", parseYMD(todayKey), weekStart).start);
    const nextWeek = ymd(addDays(parseYMD(thisWeek), 7));
    const scroller = useRef(null);
    const end = useRef(null);
    // The day asked for stays at the top while its neighbours load, until the list is scrolled by hand.
    const pinned = useRef(0);
    const byHand = useRef(false);
    // Earlier weeks are added above: the distance to the bottom is kept, so what was in view stays put.
    const keep = useRef(null);
    useLayoutEffect(() => {
        const el = scroller.current;
        if (pinned.current !== jump.n) {
            pinned.current = jump.n;
            byHand.current = false;
        }
        if (!byHand.current) {
            const day = el.querySelector(`[data-day="${jump.day}"]`);
            // The card's own edge stays in sight above the first day.
        if (day) el.scrollTop = day.offsetTop - LIST_HEAD - 1;
        } else if (keep.current != null) el.scrollTop = el.scrollHeight - keep.current;
        keep.current = null;
    });
    const earlier = (el) => {
        if (keep.current != null) return;
        const from = el.scrollHeight - el.scrollTop;
        if (earlierSchedule()) keep.current = from;
    };
    const hand = () => (byHand.current = true);
    // Past half a year one scroll towards the end adds one stretch: with nothing planned there, the end
    // stays in view and the list would go on by itself for years.
    const wants = useRef(false);
    const lastTop = useRef(0);
    const later = useCallback(() => {
        wants.current = !moreSchedule();
    }, [moreSchedule]);
    const onScroll = (e) => {
        const el = e.currentTarget;
        const down = el.scrollTop > lastTop.current;
        lastTop.current = el.scrollTop;
        if (!byHand.current) return;
        if (down && el.scrollTop + el.clientHeight >= el.scrollHeight - 400) later();
        // The day at the top edge; the one before it goes on until its last item is gone.
        const all = [...el.querySelectorAll("[data-day]")];
        const at = all.reduce((best, x) => (x.offsetTop <= el.scrollTop + LIST_HEAD + 8 ? x : best), all[0]);
        if (at && at.dataset.day !== useStore.getState().device.anchor) listScrolled(parseYMD(at.dataset.day));
        if (el.scrollTop < 200) earlier(el);
    };
    // At the very top a scroll gives no scroll event: the wheel (or a finger pulling down) still asks for earlier weeks.
    const onWheel = (e) => {
        hand();
        const el = e.currentTarget;
        if (e.deltaY < 0 && el.scrollTop === 0) earlier(el);
        if (e.deltaY > 0 && el.scrollTop + el.clientHeight >= el.scrollHeight - 1) later();
    };
    const touchY = useRef(null);
    const onTouchMove = (e) => {
        hand();
        const y = e.touches[0].clientY;
        if (
            touchY.current != null &&
            y > touchY.current + 24 &&
            e.currentTarget.scrollTop === 0
        )
            earlier(e.currentTarget);
        const el = e.currentTarget;
        if (touchY.current != null && y < touchY.current - 24 && !wants.current && el.scrollTop + el.clientHeight >= el.scrollHeight - 1) later();
        if (touchY.current == null) touchY.current = y;
    };
    // A new observer after every load or extension: it reports at once whether the end is still in
    // view (few days with items), so the list keeps growing until it fills the screen.
    useEffect(() => {
        if (!end.current || typeof IntersectionObserver === "undefined")
            return undefined;
        const io = new IntersectionObserver(
            (entries) =>
                entries.some((x) => x.isIntersecting) && (wants.current || len < SCHEDULE_FILL) && later(),
            { root: scroller.current, rootMargin: "0px 0px 400px 0px" },
        );
        io.observe(end.current);
        return () => io.disconnect();
    }, [len, data.loadedRange, later]);
    // While something is dragged and held near the top or bottom edge, the list scrolls on, so a
    // later or earlier day can be reached (as on the phone).
    // From then on it no longer goes back to the day asked for.
    useDragEdgeScroll(scroller, 12, 0, hand);
    // One stop for the Tab key, on the chosen day; the arrows go through the list. With every item a stop the
    // list, which goes on without end, would never let the focus out.
    useLayoutEffect(() => {
        const el = scroller.current;
        const inside = el.contains(document.activeElement) ? document.activeElement : null;
        const stop = inside || el.querySelector(".sched-day.chosen .sched-date") || el.querySelector(".sched-date");
        for (const x of el.querySelectorAll("button, [tabindex]")) x.tabIndex = x === stop ? 0 : -1;
    });
    const onFocus = (e) => {
        for (const x of e.currentTarget.querySelectorAll('[tabindex="0"], button:not([tabindex])')) x.tabIndex = -1;
        if (e.target !== e.currentTarget) e.target.tabIndex = 0;
    };
    const onBlur = (e) => {
        const el = e.currentTarget;
        if (el.contains(e.relatedTarget)) return;
        const stop = el.querySelector(".sched-day.chosen .sched-date") || el.querySelector(".sched-date");
        if (!stop) return;
        e.target.tabIndex = -1;
        stop.tabIndex = 0;
    };
    const onKeyDown = (e) => {
        const to = !e.altKey && !e.ctrlKey && !e.metaKey && { ArrowUp: -1, ArrowDown: 1 }[e.key];
        if (to && e.target !== e.currentTarget) {
            e.preventDefault();
            const all = [...e.currentTarget.querySelectorAll("button, [tabindex]")];
            all[all.indexOf(e.target) + to]?.focus();
        }
        if (["PageUp", "PageDown", "ArrowUp", "ArrowDown", "Home", "End", " "].includes(e.key)) hand();
    };
    return (
        <div
            className="schedule"
            ref={scroller}
            onScroll={onScroll}
            onWheel={onWheel}
            onTouchMove={onTouchMove}
            onTouchEnd={() => (touchY.current = null)}
            // Its scrollbar, and the keys that scroll it.
            onPointerDown={(e) => e.target === e.currentTarget && hand()}
            onKeyDown={onKeyDown}
            onFocus={onFocus}
            onBlur={onBlur}
        >
            {weeks.map((week) => (
                <ScheduleWeek
                    key={week.key}
                    week={week}
                    name={week.key === thisWeek ? t("period.week") : week.key === nextWeek ? t("period.nextWeek") : t("cal.weekNumber", { n: weekNumber(week.start) })}
                    current={week.key === thisWeek}
                    todayKey={todayKey}
                    anchor={anchor}
                    load={load}
                    onOpenDay={openDay}
                    t={t}
                    locale={locale}
                />
            ))}
            <div ref={end} aria-hidden="true" className="sched-end" />
        </div>
    );
}

/** "28 dec – 3 jan". */
const dateSpan = (first, last, locale) => {
    const text = (d) => fmtDate(d, locale, { day: "numeric", month: "short" });
    return `${text(first)} – ${text(last)}`;
};

function ScheduleWeek({ week, name, current, todayKey, anchor, load, onOpenDay, t, locale }) {
    const dur = useDuration();
    const loads = week.days.map((d) => load(d.timed));
    const total = loads.reduce((sum, x) => sum + x.minutes, 0);
    const id = `week-${week.key}`;
    return (
        <section className="sched-week" aria-labelledby={id}>
            <h2 className={`sched-week-head${current ? " current" : ""}`} id={id}>
                <span className="ellipsis">{name}</span>
                <small className="ellipsis">{dateSpan(week.start, week.end, locale)}</small>
                {total > 0 && (
                    <small className="sched-total" aria-label={t("shell.goalPlanned", { d: dur(total) })}>
                        {dur(total)}
                    </small>
                )}
            </h2>
            <div className="sched-card">
                {week.days.map((d, i) => (
                    <ScheduleDay
                        key={ymd(d.day)}
                        data={d}
                        load={loads[i]}
                        today={ymd(d.day) === todayKey}
                        chosen={ymd(d.day) === anchor}
                        past={ymd(d.day) < todayKey}
                        onOpen={() => onOpenDay(d.day)}
                        t={t}
                        locale={locale}
                    />
                ))}
            </div>
        </section>
    );
}

function ScheduleDay({ data, load, today, chosen, past, onOpen, t, locale }) {
    const { day, items, labels, long, timed, loaded } = data;
    const planAt = useStore((s) => s.planAt);
    const ref = useDropTarget(dayDrop(dayStart(day), planAt, { timed, loaded }));
    const empty = !items.length && !labels.length && !long.length;
    const cls = [isWeekend(day) && "weekend", today && "today", chosen && "chosen", past && "past", empty && "free"];
    return (
        <div className={["sched-day", ...cls.filter(Boolean)].join(" ")} ref={ref} data-day={ymd(day)}>
            <div className="sched-row">
                <button
                    type="button"
                    className="sched-date"
                    onClick={onOpen}
                    aria-current={today ? "date" : undefined}
                    aria-label={[longDate(day, locale), load.text].filter(Boolean).join(", ")}
                >
                    <span>{fmtDate(day, locale, { weekday: "short" })}</span>
                    <b>{day.getDate()}</b>
                </button>
                <div className="sched-items">
                    {long.map((b) => (
                        <ScheduleEntry
                            key={b.id}
                            block={b.type === "label" ? { ...b, type: "event", tasks: [] } : b}
                            day={day}
                            t={t}
                            part={dayPart(b, day)}
                        />
                    ))}
                    <DayLine labels={labels} past={past} onOpenDay={onOpen} />
                    {items.map((b) => (
                        <ScheduleItem key={b.id} block={b} day={day} t={t} />
                    ))}
                    {/* A day whose events aren't in yet isn't an empty one. */}
                    {empty && <div className="sched-none">{loaded ? t("cal.nothingPlanned") : "…"}</div>}
                </div>
            </div>
        </div>
    );
}

/** "dag 2/5", with when it starts on its first day and ends on its last: "vanaf 18:00 · dag 1/3". */
const partText = ({ n, of, from, until }, t) =>
    [from && t("cal.fromTime", { time: fmtTime(from) }), until && t("cal.untilTime", { time: fmtTime(until) }), t("cal.dayOf", { n, of })].filter(Boolean).join(" · ");

/** "9:00–10:30", or only the start of what has no end. */
const timeSpan = (start, end) => (end ? `${fmtTime(start)}–${fmtTime(end)}` : fmtTime(start));

function ScheduleItem({ block, day, t }) {
    if (block.type === "routine")
        return (
            <RoutineChip
                block={block}
                className="sched-item todo"
                when={block.moment.time ? timeSpan(atMinutes(day, block.start), block.noEnd ? null : atMinutes(day, block.end)) : t("cal.allDay")}
            />
        );
    return <ScheduleEntry block={block} day={day} t={t} />;
}

/**
 * An item of the Planning list. It drags as in Dag and Week (Wim, 2026-12-14): a task or an event you
 * may move goes to another day (keeping its time), back to Taken, or a task into a slot or meeting.
 * A slot or meeting takes a dragged task as its block in the grid does, at the row the pointer is
 * at; its own tasks drag out of it, to another place in it or onto another one. `part`: which day of an item
 * of several days this is (dayPart); it is a slim row then.
 */
function ScheduleEntry({ block, day, t, part = null }) {
    const colors = useColors();
    const now = useStore((s) => s.now);
    // A past event fades as in the other views and on Android's list; an open task after its day (2026-12-12).
    const past = blockPast(block, now);
    const locale = useLocale();
    const openPanel = useStore((s) => s.openPanel);
    const calendars = useStore((s) => s.calendars);
    const snapIntoSlot = useStore((s) => s.snapIntoSlot);
    const linkMeeting = useStore((s) => s.linkMeeting);
    const [ins, setIns] = useState(null);
    const listRef = useRef(null);
    const isTask = block.type === "task";
    const ev = isTask ? null : block.event;
    const title = isTask ? block.task.title : eventTitle(ev, t);
    const open = () =>
        openPanel(
            isTask
                ? { type: "task", key: block.task.key }
                : { type: "event", calId: ev.calId, id: ev.id },
        );
    const writable =
        !!ev &&
        (calendars.find((c) => c.id === ev.calId) || {}).writable !== false;
    // The same rules as a block in the grid: what may move, and which events take tasks.
    const movable = isTask ? canDay(block.task) : canDragEvent(ev, writable);
    const host =
        ev && !ev.allDay && block.kind !== "away"
            ? { kind: block.kind, calId: ev.calId, id: ev.id }
            : null;
    const listOk =
        !!host &&
        (block.kind !== "slot" ||
            (writable && (ev.organizerSelf || !ev.hasGuests)));
    const ref = useDropTarget({
        accepts: (p) =>
            p.type === "task" && listOk && canTime(p.task),
        onHover: (pt) => {
            if (!listRef.current) return setIns(block.kind === "slot" ? 0 : null);
            const rows = [...listRef.current.querySelectorAll("li")].map(
                (li) => {
                    const r = li.getBoundingClientRect();
                    return { top: r.top, height: r.height, left: r.left, width: r.width };
                },
            );
            setIns(insertIndex(pt.y, rows, pt.x));
        },
        onLeave: () => setIns(null),
        onDrop: (_pt, p) => {
            const at = ins;
            setIns(null);
            if (block.kind === "slot") snapIntoSlot(p.task, ev, at);
            else linkMeeting(p.task, ev, at);
        },
    });
    const openTask = (task) => openPanel({ type: "task", key: task.key });
    const taskDown = (e, task) => {
        if (task.missing || !listOk) return;
        e.stopPropagation();
        startDrag(
            e,
            { type: "task", task, from: host },
            { label: task.title, onClick: () => openTask(task), source: e.currentTarget },
        );
    };
    // Timed blocks carry their minutes of the day; all-day ones don't.
    const allDay = block.start === undefined;
    const when = part ? partText(part, t) : (allDay
        ? t("cal.allDay")
        : // Its own times, not this day's part of an event past midnight.
          timeSpan(
              block.event ? block.event.start : atMinutes(day, block.start),
              block.noEnd ? null : block.event ? block.event.end : atMinutes(day, block.end),
          ));
    const tasks = block.tasks || [];
    return (
        <button
            type="button"
            ref={ref}
            className={`sched-item${part ? " long" : ""}${isTask ? " todo" : ""}${past ? " past" : ""}${listOk ? " takes-tasks" : ""}`}
            style={{ "--c": colors.blockColor(block) }}
            onPointerDown={(e) =>
                movable
                    ? startDrag(
                          e,
                          isTask
                              ? { type: "task", task: block.task }
                              : listDrag(ev, day),
                          {
                              label: title,
                              onClick: open,
                              source: e.currentTarget,
                          },
                      )
                    : null
            }
            // A dragged item opens on pointer release (the drag code); the keyboard and assistive technology click.
            onClick={(e) => (!movable || isKeyboardClick(e)) && open()}
        >
            <span className="sched-title">{title}</span>
            {block.overdue ? (
                <span className="sched-when">
                    <OverdueMark task={block.task} locale={locale} time />
                </span>
            ) : (
                <span className="sched-when">{when}</span>
            )}
            {(tasks.length > 0 || (ins !== null && block.kind === "slot")) && (
                <ul className="sched-tasks" ref={listRef}>
                    {tasks.map((task, i) => (
                        <li
                            key={task.key}
                            className={!task.missing && listOk ? "movable" : undefined}
                            onPointerDown={(e) => taskDown(e, task)}
                        >
                            {ins === i && <div className="ins" />}
                            {task.missing ? (
                                task.title || t("slot.unknownTask")
                            ) : (
                                <>
                                    <OwnTime task={task} block={block} />
                                    {task.title}
                                </>
                            )}
                        </li>
                    ))}
                    {ins === tasks.length && tasks.length > 0 && <div className="ins" />}
                    {!tasks.length && <div className="ins" />}
                </ul>
            )}
        </button>
    );
}

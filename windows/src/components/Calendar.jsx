// The calendar: Day / 3 days / Week (time grid) and Month. Events, slots with their tasks,
// every other event with its linked tasks, loose planned tasks, the now line and the time lane.
import { eventColor } from "../lib/eventStyle.js";
import { dateTap } from "../lib/dateTap.js";
import { placeName, statusKind } from "../lib/statusEvents.js";
import { memo, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import {
    Add16Regular,
    Airplane16Regular,
    Building16Regular,
    CalendarLtr16Regular,
    CheckmarkCircle16Regular,
    Headphones16Regular,
    Home16Regular,
    Location16Regular,
    ChevronLeft20Regular,
    ChevronRight20Regular,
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
    ymd,
    parseYMD,
} from "../lib/dates.js";
import {
    DEFAULT_TASK_MINUTES,
    blockMenu,
    atMinutes,
    resizeEnd,
    selectionEnd,
    dayBlocks,
    eventsLoadedOn,
    dropStart,
    overMidnight,
    chipLayout,
    titleLines,
    insertIndex,
    minutesAt,
    moveItem,
    noEnd as startOnlyTask,
    keepTimeOnDay,
    planDays,
    scheduleDays,
    scheduleItemHeight,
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
import { barsOfDay, totalsByDay } from "../lib/timeTracking.js";
import { dotColorsByDay } from "../lib/dayDots.js";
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
import { isDragging, retarget, startDrag, useDropTarget } from "../dnd.js";
import { afterTouch, swallowTouchEnd } from "../lib/dragHold.js";
import { pointerGesture, pullEdge } from "../lib/pointerGesture.js";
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
import { defaultView } from "../lib/settings.js";
import { taskColorOf, taskSourceColors } from "../lib/sourceColor.js";
import { MONTH_NARROW, MONTH_WIDE, allDayRow, barTop, linesThatFit, weekLayout } from "../lib/monthCells.js";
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
import { scheduleFollow } from "../lib/scheduleFollow.js";
import { anchorScroll, clampZoom, gridPlace, wheelFactor, zoomedHour } from "../lib/gridZoom.js";
import {
    bandPart,
    monthsThatFit,
    shownMonths,
    shownRange,
} from "../lib/miniMonths.js";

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
 * A drop on a whole day (the all-day row, a month day, a Planning day): a task is planned for the
 * whole day, a routine goes there without a time. An all-day event moves as many days as the
 * pointer did, keeping its length; a timed one keeps its times on that day (Wim, 2026-12-14, as
 * on the phone). `keepTime` (Planning, which has no hours): a task or routine planned at a time
 * keeps that time on the new day, as a timed event does; one without a time gets the whole day.
 */
const dayDrop = (day, planAt, keepTime = false) => ({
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
                keepTime && p.moment ? p.moment.time || null : null,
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
            keepTime && canTime(p.task)
                ? keepTimeOnDay(p.task, day, st.ownMinutes(p.task))
                : null;
        if (timed) planAt(p.task, timed.start, timed.minutes);
        // Whole days keep how many they are, as an all-day event does.
        else planAt(p.task, day, 0, true, planDays(p.task));
    },
});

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

export function Calendar() {
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    // Kept per view, day and week start: new day arrays each render made every month week rebuild its blocks (audit 2026-12-16).
    const range = useMemo(() => viewRange(view, parseYMD(anchor), weekStart), [view, anchor, weekStart]);
    return (
        <>
            <MiniMonth />
            <LoadBanner />
            {view === "month" ? (
                <MonthGrid anchor={anchor} />
            ) : view === "schedule" ? (
                <ScheduleList start={range.start} />
            ) : (
                <TimeGrid days={range.days} />
            )}
        </>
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
 * the hour labels at the left, which don't scroll it.
 */
function useDragEdgeScroll(scroller, max, gutter = 0) {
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
                    ? edgeStep(y, r.top, r.bottom, 48, max)
                    : 0;
            if (!step) {
                since = null;
                return;
            }
            if (since == null) since = now;
            frame = requestAnimationFrame(tick);
            if (!dwelt(since, now)) return;
            const before = el.scrollTop;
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
    }, [scroller, max, gutter]);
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
 * its new height. One level for Dag, 3 dagen and Week, this device only (Wim, 2026-12-14).
 */
function useGridZoom(scroller, hourH) {
    const anchor = useRef(null);
    const hour = useRef(hourH);
    hour.current = hourH;
    useEffect(() => {
        const el = scroller.current;
        if (!el) return;
        const zoomBy = (factor, clientY) => {
            const { device, setGridZoom } = useStore.getState();
            const next = clampZoom(device.gridZoom * factor);
            if (next === device.gridZoom) return;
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

function TimeGrid({ days }) {
    const t = useT();
    const hours = useStore((s) => s.settings.hours);
    const timeFormat = useStore((s) => s.settings.timeFormat);
    const notionEntries = useStore((s) => s.entries);
    const togglEntries = useStore((s) => s.togglEntries);
    // Toggl Track's entries (read only) share the lane and the day totals.
    const entries = useMemo(
        () =>
            togglEntries.length
                ? [...notionEntries, ...togglEntries]
                : notionEntries,
        [notionEntries, togglEntries],
    );
    const now = useStore((s) => s.now);
    const openDay = useStore((s) => s.openDay);
    const openPanel = useStore((s) => s.openPanel);
    const data = useVisibleData();
    const scroller = useRef(null);
    // A click on the hour column makes something at that hour, on the first day shown; one on the
    // all-day row (its label or a free part of a day) for that whole day (Wim, 2026-12-09).
    const newAtHour = (e) => {
        const min = minutesAt(
            e.clientY - e.currentTarget.getBoundingClientRect().top,
            hourH,
            0,
            60,
        );
        openPanel({
            type: "new",
            start: atMinutes(days[0], min).getTime(),
            end: atMinutes(days[0], min + 60).getTime(),
            moment: true,
        });
    };
    // The height that fits the day range, times this device's zoom (Ctrl + scroll, a pinch).
    const zoom = useStore((s) => s.device.gridZoom);
    const hourH = zoomedHour(useHourHeight(scroller, hours), zoom);
    const anchor = useGridZoom(scroller, hourH);
    // Held near the top or bottom of the hours while dragging, they scroll on, so an hour off
    // screen can be reached. Not over the hour labels (56 px), as on the phone.
    useDragEdgeScroll(scroller, 6, 56);
    const cols = `56px repeat(${days.length}, minmax(0, 1fr))`;
    const totals = useMemo(
        () => totalsByDay(entries, new Date(now), ymd),
        [entries, now],
    );
    const blocks = useMemo(
        () => days.map((d) => dayBlocks({ day: d, ...data })),
        [days, data],
    );
    // A narrow window shows three lines and "+N" for a day with more; "+N" opens the whole row
    // and the arrow under "Hele dag" folds it again (PC-04).
    const narrow = useMedia("(max-width: 599px)");
    const [allDayOpen, setAllDayOpen] = useState(false);
    const allDayBars = useMemo(
        () => allDayRow(blocks.map((b) => b.allDay), narrow && !allDayOpen, (b) => b.id),
        [blocks, narrow, allDayOpen],
    );
    // Everything under the dates stacks per day (lib/headerLines.js, as the phone): the day line
    // first, then the all-day bars, each on the first free line of its day(s), so a day without a
    // day line lets its bars start at the top and the row is only as high as the busiest day needs.
    const stacked = useMemo(
        () =>
            stackLines(
                blocks.map((b, i) => (b.labels && b.labels.length ? [{ dayLine: true, id: `dl:${i}`, labels: b.labels }] : [])),
                allDayBars.bars,
            ),
        [blocks, allDayBars],
    );
    const moreLine = allDayBars.hidden.map((n, col) => (n ? linesIn(stacked, col) : 0));
    const lines = Math.max(rowLines(stacked), ...moreLine.map((l, col) => (allDayBars.hidden[col] ? l + 1 : 0)));
    const today = new Date(now);

    // Opens at the start of the day range; a zoom keeps the time under the pointer. Hours that get another
    // height by themselves (a line more above them, the window resized) keep the time on top.
    const placed = useRef(null);
    useLayoutEffect(() => {
        const el = scroller.current;
        if (!el) return;
        const a = anchor.current;
        anchor.current = null;
        const at = a
            ? { ...placed.current, top: anchorScroll(a.scroll, a.focus, a.hour, hourH) }
            : gridPlace(placed.current, { from: hours.from, count: days.length, hourH });
        el.scrollTop = at.top;
        placed.current = { ...at, from: hours.from, count: days.length, hourH, top: el.scrollTop, untouched: !a && at.untouched };
    }, [hours.from, hourH, days.length, anchor]);
    const onGridScroll = (e) => {
        const p = placed.current;
        const { scrollTop } = e.currentTarget;
        if (p && Math.abs(scrollTop - p.top) > 1) placed.current = { ...p, top: scrollTop, untouched: false };
    };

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
            <div
                className="grid-head gutter"
                style={{ gridTemplateColumns: cols }}
            >
                <div />
                {days.map((d) => (
                    <DayHead
                        key={ymd(d)}
                        day={d}
                        today={sameDay(d, today)}
                        total={totals[ymd(d)]}
                        onOpen={() => openDay(d)}
                        count={days.length}
                    />
                ))}
            </div>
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
                    onClick={() => openAllDay(openPanel, days[0])}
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
                            className={bar.item.dayLine ? "mbar head-line" : "mbar"}
                            style={{
                                left: `calc(${(bar.first / days.length) * 100}% + 2px)`,
                                width: `calc(${((bar.last - bar.first + 1) / days.length) * 100}% - 4px)`,
                                top: 2 + bar.line * 22,
                            }}
                        >
                            {bar.item.dayLine ? (
                                <DayLine
                                    labels={bar.item.labels}
                                    past={pastDay(days[bar.first], today)}
                                    max={5}
                                    onOpenDay={() => openDay(days[bar.first])}
                                    className="one-line"
                                />
                            ) : (
                                /* A past event fades as in the other views (issue #229); an open task after its day (2026-12-12). */
                                <BlockChip
                                    block={bar.item}
                                    past={blockPast(bar.item, now)}
                                    firstDay={days[bar.first]}
                                    span={bar.last - bar.first + 1}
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
                                    left: `calc(${(col / days.length) * 100}% + 2px)`,
                                    width: `calc(${100 / days.length}% - 4px)`,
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
            <div className="scroller" ref={scroller} onScroll={onGridScroll}>
                <div
                    className="grid-body"
                    style={{ gridTemplateColumns: cols, height: 24 * hourH }}
                >
                    <div
                        className="hours"
                        aria-hidden="true"
                        onClick={newAtHour}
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
 * A day's date above the grid, with the time logged that day under it (as the phone); it opens that
 * day. A whole-day drop on it plans for the whole day (when the all-day row is not there, it is the
 * only place for one); a right-click makes something for the whole day.
 */
function DayHead({ day, today, total, onOpen, count = 1 }) {
    const t = useT();
    const locale = useLocale();
    const dur = useDuration();
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const ref = useDropTarget(dayDrop(day, planAt));
    const newHere = dateTap(count) === "newAllDay";
    // Holding the date makes a whole-day item too, as in the month and on the phone (Wim, 2026-12-18).
    const held = useRef(false);
    const touch = useRef(false);
    const press = useMemo(
        () =>
            createLongPress(() => {
                if (touch.current) swallowTouchEnd(window);
                openAllDay(openPanel, day);
            }),
        [openPanel, day],
    );
    useEffect(() => () => press.cancel(), [press]);
    return (
        <div
            ref={ref}
            className={`day-head ${today ? "today" : ""}`}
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
                aria-label={[
                    day.toLocaleDateString(locale, {
                        weekday: "long",
                        day: "numeric",
                        month: "long",
                    }),
                    newHere ? t("cal.newAllDay") : null,
                ]
                    .filter(Boolean)
                    .join(", ")}
                // In Dag the date makes a whole-day item; elsewhere it opens Dag (Wim, 2026-12-18, lib/dateTap.js).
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
            {!newHere && (
                /* Beside the date in 3 dagen and Week, shown on hover or focus: a whole-day item, as a hold on the phone. */
                <IconButton
                    className="icon-btn day-new"
                    label={t("cal.newAllDay")}
                    onClick={() => openAllDay(openPanel, day)}
                >
                    <Add16Regular />
                </IconButton>
            )}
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
 * event you may move drags to another day too (Wim, 2026-12-14).
 */
function BlockChip({ block, past = false, drag = true, firstDay, span = 1 }) {
    if (block.type === "routine") return <RoutineChip block={block} drag={drag} />;
    return (
        <ItemChip
            block={block}
            past={past}
            drag={drag}
            firstDay={firstDay}
            span={span}
        />
    );
}

function ItemChip({ block, past, drag, firstDay, span }) {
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
            ) : (
                title
            )}
        </button>
        </>
    );
}

function DayColumn({ day, blocks, hourH, today, now, entries }) {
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

    // An entry over midnight shows its own part on each day, as the totals count it.
    const dayEntries = barsOfDay(entries, day, now);
    return (
        <div
            className={`col ${today ? "today" : ""}`}
            ref={setRefs}
            onPointerDown={onPointerDown}
            // The second click of a double click would take the focus from the form the first one opened.
            onMouseDown={(e) => e.detail > 1 && e.target === e.currentTarget && e.preventDefault()}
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
                        hourH={hourH}
                        rowH={NO_END_ROW}
                    />
                ) : (
                    <Block
                        key={b.id}
                        block={b}
                        day={day}
                        hourH={hourH}
                        now={now}
                        snap={hint && hint.snap === b.id}
                    />
                ),
            )}
            <div className="time-lane" aria-label={t("time.lane")}>
                {dayEntries.map(({ entry: en, from, to }) => {
                    const top = (from / 60) * hourH;
                    const h = Math.max(4, ((to - from) / 60) * hourH);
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

function Block({ block, day, hourH, now, snap }) {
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
    const width = 100 / block.cols;
    const style = {
        top: (block.start / 60) * hourH,
        height: noEnd
            ? NO_END_ROW
            : Math.max(
                  NO_END_ROW,
                  (((resizeTo ?? block.end) - block.start) / 60) * hourH - 2,
              ),
        left: `calc(${block.col * width}% + 2px)`,
        width: `calc(${width}% - 10px)`,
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
        if (e.pointerType !== "touch") e.preventDefault();
        pullEdge(e, { pull: () => pull(e), tap: open });
    };
    const pull = (e) => {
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
            className={`block ${block.type === "task" ? "task" : ""} ${isEvent && block.kind !== "away" ? "takes-tasks" : ""} ${block.kind === "away" ? "away" : ""} ${isEvent && showsFree(ev) ? "free" : ""} ${past ? "past" : ""} ${oneLine ? "short" : ""} ${wraps ? "wraps" : ""} ${inline ? "inline-tasks" : ""} ${snap ? "snap-target" : ""}`}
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

/** Where Maand is scrolled to; outside the view, so Back from a clicked day finds the same weeks. */
const monthFollow = createMonthFollow();

/**
 * Maand: five weeks fill the calendar and the weeks scroll up and down without end (Wim, 2026-12-28, as
 * the phone), with only those on and near the screen drawn. The title follows the month in the middle.
 */
function MonthGrid({ anchor }) {
    const locale = useLocale();
    const t = useT();
    const weekStart = useStore((s) => s.settings.weekStart);
    const openDay = useStore((s) => s.openDay);
    const now = useStore((s) => s.now);
    const jump = useStore((s) => s.monthJump);
    const data = useVisibleData();
    const scroller = useRef(null);
    const [area, setArea] = useState(0);
    const [top, setTop] = useState(() => monthFollow.place().top);
    // Lower chips under 600 px, as on the phone, so a day shows more items (Wim, 2026-12-24).
    const narrow = useMedia("(max-width: 599px)");
    const sizes = narrow ? MONTH_NARROW : MONTH_WIDE;
    const weekH = weekHeight(area, narrow ? 64 : 96);
    // As many items per day as fit (as Google Calendar).
    const fit = linesThatFit(weekH, sizes);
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
                weekInSight(weekIndex(parseYMD(todayKey), weekStart), monthFollow.place(), area, weekH),
            ),
        [todayKey, weekStart, area, weekH],
    );
    // Another month chosen from outside (Vandaag, the arrows, a search result) goes there; a new height
    // keeps the same weeks in place. The month's own scrolling changes nothing here.
    const placed = useRef(0);
    const aimed = useRef(null);
    useLayoutEffect(() => {
        if (!weekH) return;
        const rows = Math.floor((area + 5) / weekH);
        let jumps = monthFollow.jumps(anchor, jump.n);
        // The area can still grow after the first measure: aimed again, as long as nothing was scrolled.
        const at = monthFollow.place();
        const aim = aimed.current;
        if (!jumps && aim && aim.rows !== rows && aim.anchor === anchor && at.top === aim.top && !at.part) jumps = true;
        if (jumps) {
            const to = topWeek(parseYMD(anchor), parseYMD(todayKey), weekStart, rows, jump.show);
            monthFollow.jumped(anchor, to);
            aimed.current = { rows, anchor, top: to };
        }
        if (jumps || placed.current !== weekH) {
            const at = monthFollow.place();
            scroller.current.scrollTop = (at.top + at.part) * weekH;
            placed.current = weekH;
            setTop(at.top);
        }
        reportToday();
    }, [anchor, jump, weekH, area, weekStart, todayKey, reportToday]);
    useEffect(() => () => useStore.getState().setMonthToday(null), []);
    const onScroll = () => {
        if (!weekH) return;
        const at = placeAt(scroller.current.scrollTop, weekH);
        const day = monthFollow.scrolled(
            at,
            monthOfWeek(middleWeek(at, area, weekH), weekStart),
            new Date(now),
        );
        setTop(at.top);
        if (day) useStore.getState().monthScrolled(day);
        reportToday();
    };
    // The keys that scroll keep working when the day they were pressed on scrolls out of the list;
    // Home and End would go to 1970 and 2161.
    const onKeyDown = (e) => {
        if (e.key === "Home" || e.key === "End") e.preventDefault();
        else if (["PageUp", "PageDown", "ArrowUp", "ArrowDown"].includes(e.key))
            scroller.current.focus({ preventScroll: true });
    };
    // While a task is dragged and held near the top or bottom edge, the weeks scroll on.
    useDragEdgeScroll(scroller, 8);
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
    const heads = useMemo(() => weekDays(0, weekStart), [weekStart]);
    return (
        <div
            style={{
                display: "flex",
                flexDirection: "column",
                flex: 1,
                minHeight: 0,
            }}
        >
            <div
                className="grid-head"
                style={{ gridTemplateColumns: "repeat(7, minmax(0, 1fr))" }}
            >
                {heads.map((d) => (
                    <div key={weekday(d, weekStart)} className="day-head">
                        <div className="dname">
                            {d.toLocaleDateString(locale, { weekday: "short" })}
                        </div>
                    </div>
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
                        <MonthWeek
                            key={i}
                            week={week}
                            top={i * weekH}
                            height={weekH}
                            away={i < top || i > top + onScreen}
                            fit={fit}
                            sizes={sizes}
                            month={anchor.slice(0, 7)}
                            now={now}
                            data={data}
                            onOpenDay={openDay}
                            locale={locale}
                        />
                    ))}
                </div>
            </div>
        </div>
    );
}

/**
 * One week of the month: the day cells (drop targets; a click on a day or its number opens it) with the items
 * over them, an item on several days as one bar across them (weekLayout, as Google Calendar and
 * the Android app), and "+N meer" where not all fit. Holding a day (on an item too) starts a new
 * item for that whole day, as the phone's month and the all-day row; items don't move in the
 * month (Wim, 2026-12-11).
 */
const MonthWeek = memo(function MonthWeek({ week, top, height, away, fit, sizes, month, now, data, onOpenDay, locale }) {
    const t = useT();
    const openPanel = useStore((s) => s.openPanel);
    const row = useRef(null);
    const held = useRef(false);
    const pointer = useRef(null);
    const press = useMemo(
        () =>
            createLongPress(({ x }) => {
                const r = row.current?.getBoundingClientRect();
                if (!r) return;
                if (pointer.current === "touch") swallowTouchEnd(window);
                openAllDay(openPanel, week[weekColumn(x, r.left, r.width)]);
            }),
        [openPanel, week],
    );
    useEffect(() => () => press.cancel(), [press]);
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
            ref={row}
            style={{ top, height }}
            // A week off screen is only there for the next scroll: Tab passes it by.
            inert={away}
            onPointerDown={(e) => {
                pointer.current = e.pointerType;
                if (e.button === 0 && e.isPrimary) press.down(e.clientX, e.clientY);
            }}
            onPointerMove={(e) => press.move(e.clientX, e.clientY)}
            onPointerUp={() => {
                held.current = press.up();
            }}
            onPointerCancel={() => press.cancel()}
            onPointerLeave={() => press.cancel()}
            // The click that ends a hold opens nothing (the new item is already open); a long
            // touch doesn't bring up the browser's menu.
            onClickCapture={(e) => {
                if (!held.current) return;
                held.current = false;
                e.preventDefault();
                e.stopPropagation();
            }}
            onContextMenu={(e) => pointer.current === "touch" && e.preventDefault()}
        >
            {week.map((d, i) => (
                <MonthCell
                    key={ymd(d)}
                    day={d}
                    labels={days[i].labels}
                    other={ymd(d).slice(0, 7) !== month}
                    today={sameDay(d, new Date(now))}
                    past={pastDay(d, now)}
                    onOpenDay={() => onOpenDay(d)}
                    locale={locale}
                />
            ))}
            {layout.bars.map((bar) => (
                <div
                    key={bar.item.id}
                    className="mbar"
                    style={{
                        left: `calc(${(bar.first / 7) * 100}% + 3px)`,
                        width: `calc(${((bar.last - bar.first + 1) / 7) * 100}% - 6px)`,
                        top: barTop(bar.line, sizes),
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
                            top: barTop(layout.moreLine[col], sizes),
                        }}
                        onClick={() => onOpenDay(week[col])}
                        aria-label={t("cal.more", { n })}
                    >
                        {sizes === MONTH_NARROW ? `+${n}` : t("cal.more", { n })}
                    </button>
                ) : null,
            )}
        </div>
    );
});

function MonthCell({ day, labels, other, today, past, onOpenDay, locale }) {
    const planAt = useStore((s) => s.planAt);
    const openPanel = useStore((s) => s.openPanel);
    const ref = useDropTarget(dayDrop(dayStart(day), planAt));
    return (
        <div
            className={`mcell ${other ? "other" : ""} ${today ? "today" : ""}`}
            ref={ref}
            // A click anywhere on the day opens it, as a tap on the phone's month does; the number
            // stays the button for the keyboard and screen readers.
            onClick={(e) => !e.target.closest("button") && onOpenDay()}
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
                    className="mnum"
                    onClick={onOpenDay}
                    aria-label={day.toLocaleDateString(locale, {
                        weekday: "long",
                        day: "numeric",
                        month: "long",
                    })}
                >
                    {day.getDate()}
                </button>
                {/* No working location in the month: it is there nearly every day (as on Android). */}
                <DayLine
                    labels={(labels || []).filter((l) => l.kind !== "location")}
                    past={past}
                    max={4}
                    onOpenDay={onOpenDay}
                />
            </div>
        </div>
    );
}

/**
 * "Planning": the days from the chosen day as one list, as Google Calendar's schedule, without end
 * either way: four weeks first, four more each time the end of the list scrolls into view
 * (moreSchedule) and four earlier ones when its top does (earlierSchedule; the list keeps its
 * place). Days without anything are left out (today always shows); a month heading starts each new
 * month. Dragging works as in Dag and Week (Wim, 2026-12-14): see ScheduleEntry and dayDrop; a
 * task or routine without a time dropped on a day gets the whole day, as in the month view.
 */
/** With few items the list grows by itself to fill the screen, up to this many days. */
const SCHEDULE_FILL = 182;

function ScheduleList({ start }) {
    const locale = useLocale();
    const t = useT();
    const now = useStore((s) => s.now);
    const openDay = useStore((s) => s.openDay);
    const len = useStore((s) => s.scheduleLen);
    const moreSchedule = useStore((s) => s.moreSchedule);
    const earlierSchedule = useStore((s) => s.earlierSchedule);
    const data = useVisibleData();
    const todayKey = ymd(new Date(now));
    const startKey = ymd(start);
    const days = useMemo(
        () =>
            Array.from({ length: len }, (_, i) =>
                addDays(parseYMD(startKey), i),
            ),
        [startKey, len],
    );
    const list = useMemo(
        () => scheduleDays({ days, today: parseYMD(todayKey), ...data }),
        [days, data, todayKey],
    );
    const scroller = useRef(null);
    const end = useRef(null);
    // Today's row on screen or not (a list without today counts as not), for Vandaag in the toolbar.
    const [todayRow, setTodayRow] = useState(null);
    const setScheduleToday = useStore((s) => s.setScheduleToday);
    useEffect(() => {
        if (!todayRow || typeof IntersectionObserver === "undefined") {
            setScheduleToday(!!todayRow);
            return undefined;
        }
        const io = new IntersectionObserver(
            (entries) => setScheduleToday(entries.some((x) => x.isIntersecting)),
            { root: scroller.current },
        );
        io.observe(todayRow);
        return () => io.disconnect();
    }, [todayRow, setScheduleToday]);
    // Earlier weeks are added above: the distance to the bottom is kept, so what was in view stays put.
    const keep = useRef(null);
    // Vandaag, the arrows or a chosen date: the list starts at that day, on top. The scroll event this
    // gives is not the owner's, so it asks for no earlier weeks.
    const jump = useStore((s) => s.monthJump.n);
    const jumped = useRef(jump);
    const ownScroll = useRef(false);
    // The list still begins at the day that was asked for (no earlier weeks added since).
    const atStart = useRef(true);
    useLayoutEffect(() => {
        const el = scroller.current;
        if (jumped.current !== jump) {
            jumped.current = jump;
            keep.current = null;
            ownScroll.current = el.scrollTop > 0;
            atStart.current = true;
            el.scrollTop = 0;
            scheduleFollow.moved();
            return;
        }
        if (el && keep.current != null) {
            el.scrollTop = el.scrollHeight - keep.current;
            keep.current = null;
            scheduleFollow.moved();
        }
    });
    const earlier = (el) => {
        if (keep.current != null || !list.length) return;
        const from = el.scrollHeight - el.scrollTop;
        if (!earlierSchedule()) return;
        keep.current = from;
        atStart.current = false;
    };
    // Another view opens on the day on top of the list: the list also begins weeks before what is on screen.
    useEffect(() => {
        const topDay = () => {
            // Still at its start: the chosen day itself, also when nothing is on it.
            if (atStart.current && scroller.current.scrollTop < 8) return null;
            const { top } = scroller.current.getBoundingClientRect();
            return [...scroller.current.children].find((x) => x.dataset.day && x.getBoundingClientRect().bottom > top + 1)?.dataset.day || null;
        };
        scheduleFollow.topDay = topDay;
        scheduleFollow.moved();
        return () => {
            if (scheduleFollow.topDay !== topDay) return;
            scheduleFollow.topDay = () => null;
            scheduleFollow.moved();
        };
    }, []);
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
        scheduleFollow.moved();
        if (ownScroll.current) {
            ownScroll.current = false;
            return;
        }
        if (down && el.scrollTop + el.clientHeight >= el.scrollHeight - 400) later();
        if (el.scrollTop < 200) earlier(el);
    };
    // At the very top or end a scroll gives no scroll event: the wheel (or a finger) still asks for more weeks.
    const onWheel = (e) => {
        const el = e.currentTarget;
        if (e.deltaY < 0 && el.scrollTop === 0) earlier(el);
        if (e.deltaY > 0 && el.scrollTop + el.clientHeight >= el.scrollHeight - 1) later();
    };
    const touchY = useRef(null);
    const onTouchMove = (e) => {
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
    useDragEdgeScroll(scroller, 12);
    // One stop for the Tab key, on today; the arrows go through the list. With every item a stop the
    // list, which goes on without end, would never let the focus out.
    const tabStop = (el) => el.querySelector(".sched-day.today .sched-date") || el.querySelector(".sched-date");
    useLayoutEffect(() => {
        const el = scroller.current;
        const stop = el.contains(document.activeElement) ? document.activeElement : tabStop(el);
        for (const x of el.querySelectorAll("button, [tabindex]")) x.tabIndex = x === stop ? 0 : -1;
    });
    const onFocus = (e) => {
        for (const x of e.currentTarget.querySelectorAll('[tabindex="0"], button:not([tabindex])')) x.tabIndex = -1;
        if (e.target !== e.currentTarget) e.target.tabIndex = 0;
    };
    const onBlur = (e) => {
        const el = e.currentTarget;
        if (el.contains(e.relatedTarget)) return;
        const stop = tabStop(el);
        if (!stop) return;
        e.target.tabIndex = -1;
        stop.tabIndex = 0;
    };
    const onKeyDown = (e) => {
        const to = !e.altKey && !e.ctrlKey && !e.metaKey && { ArrowUp: -1, ArrowDown: 1 }[e.key];
        if (!to || e.target === e.currentTarget) return;
        e.preventDefault();
        const all = [...e.currentTarget.querySelectorAll("button, [tabindex]")];
        all[all.indexOf(e.target) + to]?.focus();
    };
    return (
        <div
            className="schedule"
            ref={scroller}
            onScroll={onScroll}
            onWheel={onWheel}
            onTouchMove={onTouchMove}
            onTouchEnd={() => (touchY.current = null)}
            onKeyDown={onKeyDown}
            onFocus={onFocus}
            onBlur={onBlur}
        >
            {list.map(({ day, items, labels }, i) => (
                <div
                    key={ymd(day)}
                    data-day={ymd(day)}
                    ref={ymd(day) === todayKey ? setTodayRow : undefined}
                >
                    {(i === 0 ||
                        day.getMonth() !== list[i - 1].day.getMonth()) && (
                        <h3 className="sched-month">
                            {day.toLocaleDateString(locale, {
                                month: "long",
                                year: "numeric",
                            })}
                        </h3>
                    )}
                    <ScheduleDay
                        day={day}
                        items={items}
                        labels={labels}
                        loaded={eventsLoadedOn(day, data.loadedRange)}
                        today={ymd(day) === todayKey}
                        past={ymd(day) < todayKey}
                        onOpenDay={() => openDay(day)}
                        t={t}
                        locale={locale}
                    />
                </div>
            ))}
            <div ref={end} aria-hidden="true" style={{ height: 1 }} />
        </div>
    );
}

function ScheduleDay({ day, items, labels, loaded, today, past, onOpenDay, t, locale }) {
    const planAt = useStore((s) => s.planAt);
    const ref = useDropTarget(dayDrop(dayStart(day), planAt, true));
    return (
        <div className={`sched-day ${today ? "today" : ""}`} ref={ref}>
            <button
                type="button"
                className="sched-date"
                onClick={onOpenDay}
                aria-label={day.toLocaleDateString(locale, {
                    weekday: "long",
                    day: "numeric",
                    month: "long",
                })}
            >
                <span className="dname">
                    {day.toLocaleDateString(locale, { weekday: "short" })}
                </span>
                <span className="mnum">{day.getDate()}</span>
            </button>
            <div className="sched-items">
                <DayLine labels={labels} past={past} onOpenDay={onOpenDay} />
                {items.length ? (
                    items.map((b) => (
                        <ScheduleItem key={b.id} block={b} day={day} t={t} />
                    ))
                ) : labels && labels.length ? null : (
                    // A day whose events aren't in yet isn't an empty one.
                    <div className="sched-none">{loaded ? t("cal.nothingPlanned") : "…"}</div>
                )}
            </div>
        </div>
    );
}

function ScheduleItem({ block, day, t }) {
    if (block.type === "routine")
        return (
            <RoutineChip
                block={block}
                className="sched-item"
                when={block.moment.time ? fmtTime(atMinutes(day, block.start)) : t("cal.allDay")}
            />
        );
    return <ScheduleEntry block={block} day={day} t={t} />;
}

/**
 * An item of the Planning list. It drags as in Dag and Week (Wim, 2026-12-14): a task or an event you
 * may move goes to another day (keeping its time), back to Taken, or a task into a slot or meeting.
 * A slot or meeting takes a dragged task as its block in the grid does, at the row the pointer is
 * at; its own tasks drag out of it, to another place in it or onto another one.
 */
function ScheduleEntry({ block, day, t }) {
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
    const when = allDay
        ? t("cal.allDay")
        : isTask && block.noEnd
          ? fmtTime(atMinutes(day, block.start))
          : block.event
            ? // Its own times, not this day's part of an event past midnight.
              `${fmtTime(block.event.start)} – ${fmtTime(block.event.end)}`
            : `${fmtTime(atMinutes(day, block.start))} – ${fmtTime(atMinutes(day, block.shownEnd ?? block.end))}`;
    const tasks = block.tasks || [];
    return (
        <button
            type="button"
            ref={ref}
            className={`sched-item${past ? " past" : ""}${listOk ? " takes-tasks" : ""}`}
            style={{
                "--c": colors.blockColor(block),
                borderStyle: isTask ? "dashed" : "solid",
                minHeight: scheduleItemHeight(
                    allDay ? null : block.end - block.start,
                ),
            }}
            onPointerDown={(e) =>
                movable
                    ? startDrag(
                          e,
                          isTask
                              ? { type: "task", task: block.task }
                              : { type: "event", ev, grabDay: day },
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
                            // The task opened already: the click would open its event over it.
                            onClick={(e) => !task.missing && listOk && e.stopPropagation()}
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

/**
 * The months folded out under the period title, as in Google Calendar: as many side by side as the
 * width allows, from one on a narrow window up to six (Wim, 2026-12-06), the first one the month
 * of the chosen day. A click on a day goes there and folds it back; the arrows, the mouse wheel
 * over the months (or a sideways trackpad swipe) and PageUp / PageDown move one month. Six weeks
 * each, so it keeps its height. Today has a ring, the chosen day is filled and the days the
 * calendar shows (the week, the three days) lie on a band. Under each day up to three dots in the
 * colours of that day's events and planned tasks.
 */
function MiniMonth() {
    const open = useStore(
        (s) =>
            s.monthOpen &&
            (s.device.view ||
                defaultView(s.settings.view, window.innerWidth)) !== "month",
    );
    const chosen = useStore((s) => s.device.anchor);
    // In Planning the day on top of the list, as the title above it (null in another view).
    const top = useSyncExternalStore(scheduleFollow.subscribe, scheduleFollow.shown);
    const anchor = top || chosen;
    // Mounted fresh each time it opens, so it starts at the chosen day's month.
    return open ? <MiniMonthBody key={anchor} anchor={anchor} /> : null;
}

function MiniMonthBody({ anchor }) {
    const toggleMonth = useStore((s) => s.toggleMonth);
    const setAnchor = useStore((s) => s.setAnchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const now = useStore((s) => s.now);
    const locale = useLocale();
    const t = useT();
    const data = useVisibleData();
    const colors = useColors();
    const [month, setMonth] = useState(() => {
        const a = parseYMD(anchor);
        return new Date(a.getFullYear(), a.getMonth(), 1);
    });
    // How many months fit: measured before the first paint, again when the window changes size.
    const box = useRef(null);
    const [count, setCount] = useState(1);
    useLayoutEffect(() => {
        const el = box.current;
        if (!el) return undefined;
        const fit = () => {
            const cs = getComputedStyle(el);
            const inner =
                el.clientWidth -
                parseFloat(cs.paddingLeft) -
                parseFloat(cs.paddingRight);
            const one = el.querySelector(".mini-one");
            setCount(monthsThatFit(inner, one ? one.offsetWidth : undefined));
        };
        fit();
        if (typeof ResizeObserver === "undefined") return undefined;
        const ro = new ResizeObserver(fit);
        ro.observe(el);
        return () => ro.disconnect();
    }, []);
    const months = useMemo(
        () =>
            shownMonths(month, count).map((m) => ({
                month: m,
                days: viewRange("month", m, weekStart).days.slice(0, 42),
            })),
        [month, count, weekStart],
    );
    const range = useMemo(
        () => shownRange(view, parseYMD(anchor), weekStart),
        [view, anchor, weekStart],
    );
    const todayKey = ymd(new Date(now));
    const dots = useMemo(
        () =>
            dotColorsByDay(
                months.flatMap((m) => m.days),
                data,
                colors.blockColor,
            ),
        [months, data, colors],
    );
    const step = (dir) =>
        setMonth((m) => new Date(m.getFullYear(), m.getMonth() + dir, 1));
    // A trackpad sends many small wheel events for one swipe: add them up and turn one month per
    // swipe, then wait a moment before the next.
    const wheel = useRef({ sum: 0, until: 0 });
    const onWheel = (e) => {
        const w = wheel.current;
        const delta =
            Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
        if (Date.now() < w.until) return;
        w.sum += delta;
        if (Math.abs(w.sum) < 40) return;
        step(w.sum > 0 ? 1 : -1);
        w.sum = 0;
        w.until = Date.now() + 350;
    };
    const onKeyDown = (e) => {
        if (e.key !== "PageUp" && e.key !== "PageDown") return;
        e.preventDefault();
        step(e.key === "PageDown" ? 1 : -1);
    };
    return (
        <div
            ref={box}
            className="mini-month"
            role="group"
            aria-label={t("view.chooseDate")}
            aria-keyshortcuts="PageUp PageDown"
            onKeyDown={onKeyDown}
        >
            <div className="mini-months" onWheel={onWheel}>
                {months.map(({ month: m, days }, i) => (
                    <div className="mini-one" key={ymd(m)}>
                        <div className="mini-head">
                            <span className="mini-title">
                                {m.toLocaleDateString(locale, {
                                    month: "long",
                                    year: "numeric",
                                })}
                            </span>
                            {i === months.length - 1 && (
                                <>
                                    <IconButton
                                        label={t("view.prevMonth")}
                                        onClick={() => step(-1)}
                                    >
                                        <ChevronLeft20Regular />
                                    </IconButton>
                                    <IconButton
                                        label={t("view.nextMonth")}
                                        onClick={() => step(1)}
                                    >
                                        <ChevronRight20Regular />
                                    </IconButton>
                                </>
                            )}
                        </div>
                        <div className="mini-grid">
                            {days.slice(0, 7).map((d) => (
                                <span
                                    key={`h${weekday(d, weekStart)}`}
                                    className="mini-dname"
                                >
                                    {d.toLocaleDateString(locale, {
                                        weekday: "narrow",
                                    })}
                                </span>
                            ))}
                            {days.map((d, j) => {
                                const key = ymd(d);
                                const band = bandPart(days, j, range);
                                const cls = [
                                    "mini-day",
                                    d.getMonth() !== m.getMonth() && "other",
                                    key === todayKey && "today",
                                    key === anchor && "sel",
                                    band && "band",
                                    band?.start && "band-start",
                                    band?.end && "band-end",
                                ]
                                    .filter(Boolean)
                                    .join(" ");
                                return (
                                    <button
                                        type="button"
                                        key={key}
                                        className={cls}
                                        aria-pressed={key === anchor}
                                        aria-label={d.toLocaleDateString(
                                            locale,
                                            {
                                                weekday: "long",
                                                day: "numeric",
                                                month: "long",
                                            },
                                        )}
                                        onClick={() => (
                                            setAnchor(d), toggleMonth()
                                        )}
                                    >
                                        <span className="mini-num">
                                            {d.getDate()}
                                        </span>
                                        <span
                                            className="mini-dots"
                                            aria-hidden="true"
                                        >
                                            {(dots[key] || []).map((c) => (
                                                <i
                                                    key={c}
                                                    style={{ "--c": c }}
                                                />
                                            ))}
                                        </span>
                                    </button>
                                );
                            })}
                        </div>
                    </div>
                ))}
            </div>
        </div>
    );
}

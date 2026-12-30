// The shell: the top bar, the four places Kalender, Taken, Routines and Tijd in a rail on the left
// (a bar at the bottom on a phone-width window), "+" with the running timer at the bottom right,
// and on Kalender the side panel with the projects as chips and the one list of tasks and routines
// (pc-shell, 2026-12-16, as the phone). Panels, keyboard shortcuts, settings and the first-run
// setup. Forms open in the side panel (Panels.jsx).
import { initialOf, sizedPhoto } from "./lib/profile.js";
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import {
    Add20Regular,
    ArrowClockwise20Regular,
    ArrowRepeatAll20Filled,
    ArrowRepeatAll20Regular,
    Calendar3Day20Regular,
    CalendarAgenda20Regular,
    CalendarDay20Regular,
    CalendarLtr20Filled,
    CalendarLtr20Regular,
    CalendarMonth20Regular,
    CalendarWorkWeek20Regular,
    CalendarToday20Regular,
    PersonCircle20Regular,
    TaskListLtr20Filled,
    TaskListLtr20Regular,
    Timer20Filled,
    Timer20Regular,
    CloudArrowUp20Regular,
    CloudOff20Regular,
    ChevronDown16Regular,
    ChevronLeft20Regular,
    ChevronRight20Regular,
    ChevronUp16Regular,
    Filter20Filled,
    Filter20Regular,
    PictureInPicture20Regular,
    Search20Regular,
} from "@fluentui/react-icons";
import { SCROLL_START, scrollStep } from "./lib/scrollAway.js";
import { sourceId, useStore } from "./store/useStore.js";
import { RoutinesBoard } from "./components/Routines.jsx";
import { scheduleFollow } from "./lib/scheduleFollow.js";
import { parseYMD, periodTitle, shiftAnchor, todayInView, viewRange } from "./lib/dates.js";
import { SHORTCUTS, shortcutFor } from "./lib/commands.js";
import { ONBOARDING_KEY, currentStep } from "./lib/onboarding.js";
import { backAllowed } from "./lib/dayOpen.js";
import { intlLocale, resolveLang } from "./i18n.js";
import {
    BrandMark,
    Confirm,
    Dialog,
    IconButton,
    Segmented,
    Spinner,
    Toasts,
    useLocale,
    useMedia,
    useT,
} from "./components/ui.jsx";
import { Calendar } from "./components/Calendar.jsx";
import { TaskList, TasksBoard } from "./components/Tasks.jsx";
import { ProjectChips } from "./components/ProjectChips.jsx";
import { routineProject } from "./lib/routineEvents.js";
import { MiniTimer, TimeBoard, TimerChip } from "./components/Time.jsx";
import { Panel } from "./components/Panels.jsx";
import { Onboarding, SetupCard } from "./components/Onboarding.jsx";
import { defaultView } from "./lib/settings.js";
import { labelsFit } from "./lib/viewRow.js";
import { radioStep } from "./lib/uiHelpers.js";
import { formatDate, formatTime } from "./lib/format.js";
import { ymd } from "./lib/dates.js";
import { canTrackTime, plusDay, plusDayInPlanning, plusKind } from "./lib/newKinds.js";

/**
 * "+": in Kalender on the day it shows rather than today (Wim, 2026-12-09); a day other than
 * today goes to the panel, which starts its forms on that day. On Taken a task and on Tijd a
 * timer, as the phone's "+" on those tabs (issue #245).
 */
function openNew(s) {
    const kind = plusKind(s.device.main, canTrackTime(s.settings.projects, s.accounts));
    if (kind) return s.openPanel({ type: "new", kind });
    let day = null;
    if (s.device.main === "calendar") {
        const view = s.device.view || defaultView(s.settings.view, window.innerWidth);
        const today = ymd(new Date());
        const shown = () => viewRange(view, parseYMD(s.device.anchor), s.settings.weekStart).days.map(ymd);
        const d = view === "schedule" ? plusDayInPlanning(scheduleFollow.topDay(), s.device.anchor, today, s.scheduleToday) : plusDay(shown(), s.device.anchor, today);
        if (d !== today) day = d;
    }
    s.openPanel(day ? { type: "new", day } : { type: "new" });
}
import { closeTopLayer } from "./lib/layers.js";
import { arrowsMoveCalendar } from "./lib/uiHelpers.js";
import { isDragging } from "./dnd.js";
import { gestureRunning } from "./lib/pointerGesture.js";
import { MAX_BYTES, findLink, isIcsName } from "./lib/calendarImport.js";
import { calendarChanged, drawerChanged, drawerTests, filterHidden, onlyProject, projectKey } from "./lib/drawerFilter.js";
import { LIST_ACTIONS } from "./components/TabTop.jsx";

function useTheme() {
    const theme = useStore((s) => s.settings.theme);
    const lang = useStore((s) => s.settings.lang);
    const platform = useStore((s) => s.platform);
    const dark = useMedia("(prefers-color-scheme: dark)");
    useEffect(() => {
        document.documentElement.dataset.theme =
            theme === "system" ? (dark ? "dark" : "light") : theme;
    }, [theme, dark]);
    useEffect(() => {
        document.documentElement.lang = intlLocale(lang);
        // The tray menu and the sign-in page (main process) use the same language; "system" is resolved here.
        platform?.setLocale(resolveLang(lang));
    }, [lang, platform]);
}

export function App() {
    // The places: tabs in the top bar (Fluent, as up to 1.53.3); a bar at the bottom on a phone-width window.
    const phoneWide = useMedia("(max-width: 599px)");
    useTheme();
    const t = useT();
    const ready = useStore((s) => s.ready);
    const accounts = useStore((s) => s.accounts);
    const platform = useStore((s) => s.platform);
    const mini = useStore((s) => s.mini);
    const [onboarding, setOnboarding] = useState(null);
    const [help, setHelp] = useState(false);

    useEffect(() => {
        if (ready && platform)
            setOnboarding(platform.storage.get(ONBOARDING_KEY) || {});
    }, [ready, platform]);
    const settings = useStore((s) => s.settings);
    const step = onboarding
        ? currentStep(onboarding, accounts, settings)
        : null;
    const saveOnboarding = (next) => {
        platform.storage.set(ONBOARDING_KEY, next);
        setOnboarding(next);
    };
    // A returning user who just signed in: remember the setup as done on this device.
    const returning = !!(onboarding && !onboarding.done && step === null);
    // Nothing loaded on this device yet: the setup card shows what is restored until it is in.
    const [setup, setSetup] = useState(false);
    useEffect(() => {
        if (returning) {
            platform.storage.set(ONBOARDING_KEY, { done: true });
            setOnboarding({ done: true });
            if (!useStore.getState().loadedRange) {
                useStore.getState().resetLoadParts();
                setSetup(true);
            }
        }
    }, [returning, platform]);
    const endSetup = useCallback(() => setSetup(false), []);

    useShortcuts({
        blocked: step !== null || setup || help,
        openHelp: () => setHelp(true),
    });
    useCalendarDrop();
    useScrollAway();

    if (!ready) return <p className="empty">{t("common.loading")}</p>;
    if (step !== null)
        return <Onboarding step={step} onChange={saveOnboarding} />;
    if (setup) return <SetupCard onDone={endSetup} />;
    if (mini) {
        return (
            <div className="app mini-app">
                <MiniTimer />
                {/* The same panel in both layouts: a form being filled in stays when the window gets small. */}
                <Panel key="panel" />
                <Confirm />
                <Toasts />
            </div>
        );
    }
    return (
        <div className="app">
            <TopBar />
            <div className="shell">
                {phoneWide && <NavRail />}
                <Main />
            </div>
            <Panel key="panel" />
            {help && <HelpDialog onClose={() => setHelp(false)} />}
            <Confirm />
            <Toasts />
        </div>
    );
}

/** The main scrollers whose scroll moves the top bar and the header rows away (narrow window). */
// Not Maand: its weeks share the height, so a bar that goes would make them all higher while they scroll.
const SCROLL_AWAY_FROM = ".board-body, .cal-wrap .scroller, .cal-wrap .schedule";

/**
 * Narrow window (under 600 px): the top bar, Kalender's view row and the header rows of Taken,
 * Routines and Tijd scroll away while the list or calendar scrolls down and come back as soon as
 * it scrolls up (lib/scrollAway.js). Every scroll of a main scroller is watched in one place; a
 * wider window, another tab or view and reduced motion alike start with everything shown.
 */
function useScrollAway() {
    const narrow = useMedia("(max-width: 599px)");
    const main = useStore((s) => s.device.main);
    const view = useStore((s) => s.device.view);
    useEffect(() => {
        const { setScrolledAway } = useStore.getState();
        setScrolledAway(false);
        if (!narrow) return undefined;
        let state = SCROLL_START;
        let from = null;
        const onScroll = (e) => {
            const el = e.target;
            if (!(el instanceof Element) || !el.matches(SCROLL_AWAY_FROM)) return;
            // Another scroller (a new view, the list after a tab change): start from where it is.
            if (el !== from) {
                from = el;
                state = { ...state, last: el.scrollTop, acc: 0 };
                return;
            }
            step(el);
        };
        let late = 0;
        const step = (el) => {
            clearTimeout(late);
            const spare = [...document.querySelectorAll("[data-scroll-away]")].reduce((sum, x) => sum + x.offsetHeight, 0);
            state = scrollStep(state, {
                top: el.scrollTop,
                room: el.scrollHeight - el.clientHeight,
                spare,
                now: performance.now(),
            });
            setScrolledAway(state.hidden);
            // What came in while the bars settle was ignored: look once more after it, or a quick swipe
            // back to the top left them hidden with nothing more to scroll.
            const wait = state.lock - performance.now();
            if (wait > 0) late = setTimeout(() => el.isConnected && step(el), wait + 20);
        };
        document.addEventListener("scroll", onScroll, { capture: true, passive: true });
        return () => {
            document.removeEventListener("scroll", onScroll, { capture: true });
            clearTimeout(late);
            setScrolledAway(false);
        };
    }, [narrow, main, view]);
}

/**
 * An .ics file or a calendar link dropped on the window, or a calendar link pasted outside a text
 * field: the same as opening it with Planner (store.openCalendar).
 */
function useCalendarDrop() {
    useEffect(() => {
        const open = (item) => useStore.getState().openCalendar(item);
        const carries = (dt) =>
            !!dt &&
            [...(dt.types || [])].some(
                (type) => type === "Files" || type === "text/uri-list",
            );
        const onOver = (e) => {
            if (!carries(e.dataTransfer)) return;
            e.preventDefault();
            e.dataTransfer.dropEffect = "copy";
        };
        const onDrop = async (e) => {
            const dt = e.dataTransfer;
            if (!carries(dt)) return;
            e.preventDefault();
            const file = [...(dt.files || [])].find(
                (f) => isIcsName(f.name) || f.type === "text/calendar",
            );
            if (file) {
                if (file.size <= MAX_BYTES)
                    open({ kind: "ics", text: await file.text() });
                return;
            }
            const link = findLink(
                `${dt.getData("text/uri-list")}\n${dt.getData("text/plain")}`,
            );
            if (link) open({ kind: "link", url: link });
        };
        const onPaste = (e) => {
            const el = e.target instanceof Element ? e.target : null;
            if (
                el &&
                (el.closest("input, textarea, select") || el.isContentEditable)
            )
                return;
            const link = findLink(
                e.clipboardData ? e.clipboardData.getData("text") : "",
            );
            if (!link) return;
            e.preventDefault();
            open({ kind: "link", url: link });
        };
        window.addEventListener("dragover", onOver);
        window.addEventListener("drop", onDrop);
        window.addEventListener("paste", onPaste);
        return () => {
            window.removeEventListener("dragover", onOver);
            window.removeEventListener("drop", onDrop);
            window.removeEventListener("paste", onPaste);
        };
    }, []);
}

function useShortcuts({ blocked, openHelp }) {
    const ref = useRef({});
    useEffect(() => {
        ref.current = { blocked, openHelp };
    });
    // Escape closes the topmost open layer (a menu before its panel, a pop-up before the panel under
    // it) and nothing else. A drag in progress keeps Escape for itself (dnd.js), and so does a
    // resize or a selection on the grid (lib/pointerGesture.js).
    useEffect(() => {
        const onEscape = (e) => {
            if (e.key !== "Escape" || isDragging() || gestureRunning() || !closeTopLayer()) return;
            e.preventDefault();
            e.stopPropagation();
        };
        window.addEventListener("keydown", onEscape, true);
        return () => window.removeEventListener("keydown", onEscape, true);
    }, []);
    useEffect(() => {
        const onKey = (e) => {
            const action = shortcutFor(e);
            if (!action || action === "escape") return;
            const s = useStore.getState();
            const { blocked: isBlocked, openHelp: helpOpen } = ref.current;
            if (isBlocked || s.confirm) return;
            // An arrow key on a tab, a choice or a button outside the calendar belongs to that control.
            if (e.key.startsWith("Arrow")) {
                const el = e.target instanceof Element ? e.target : null;
                const where = {
                    tagName: el ? el.tagName : "",
                    role: (el && el.getAttribute("role")) || "",
                    inCalendar: !!(el && el.closest(".cal-wrap")),
                    isBody:
                        !el ||
                        el === document.body ||
                        el === document.documentElement,
                };
                if (!arrowsMoveCalendar(where)) return;
            }
            if (action === "search") {
                e.preventDefault();
                s.openPanel({ type: "search" });
                return;
            }
            if (s.panel && action !== "help") return;
            // The calendar's keys (views, today, next, previous) work on the Kalender tab only.
            if (
                s.device.main !== "calendar" &&
                (action.startsWith("view:") ||
                    action === "today" ||
                    action === "next" ||
                    action === "prev")
            )
                return;
            e.preventDefault();
            const view =
                s.device.view ||
                defaultView(s.settings.view, window.innerWidth);
            if (action.startsWith("view:")) s.setView(action.slice(5));
            else if (action === "today") s.setAnchor(new Date());
            else if (action === "next" || action === "prev")
                s.setAnchor(
                    shiftAnchor(
                        view,
                        parseYMD((view === "schedule" && scheduleFollow.topDay()) || s.device.anchor),
                        action === "next" ? 1 : -1,
                    ),
                );
            else if (action === "new") openNew(s);
            else if (action === "help") helpOpen();
        };
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    }, []);

    // Back after a day clicked in Planning, Maand, Week or 3 dagen (Wim, 2026-12-17, as on the phone):
    // the mouse's back button or Alt+Left, on the Kalender tab with nothing on top ([backAllowed]).
    useEffect(() => {
        const ok = () => {
            const s = useStore.getState();
            const el = document.activeElement;
            return backAllowed({
                main: s.device.main,
                panel: s.panel,
                confirm: s.confirm,
                blocked: ref.current.blocked,
                backTo: s.backTo,
                typing: !!el && (el.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(el.tagName)),
            });
        };
        const onMouse = (e) => {
            if (e.button === 3 && ok()) {
                e.preventDefault();
                useStore.getState().back();
            }
        };
        const onKey = (e) => {
            if (e.altKey && e.key === "ArrowLeft" && ok()) {
                e.preventDefault();
                useStore.getState().back();
            }
        };
        window.addEventListener("mouseup", onMouse);
        window.addEventListener("keydown", onKey);
        return () => {
            window.removeEventListener("mouseup", onMouse);
            window.removeEventListener("keydown", onKey);
        };
    }, []);
}

/** The calendar's own controls: previous, next and the period (Kalender only). */
function CalendarNav() {
    const t = useT();
    const locale = useLocale();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const { setAnchor } = useStore.getState();
    // Planning: the day on top of the list, as its title on the phone; its arrows go on from there.
    const top = useSyncExternalStore(scheduleFollow.subscribe, scheduleFollow.shown);
    const a = parseYMD((view === "schedule" && top) || anchor);
    const short = useMedia("(max-width: 1299px)");
    const title = periodTitle(
        view,
        a,
        viewRange(view, a, weekStart).days,
        locale,
        short,
    );
    const monthOpen = useStore((s) => s.monthOpen);
    const toggleMonth = useStore((s) => s.toggleMonth);
    const phone = useMedia("(max-width: 599px)");
    return (
        <>
            {/* Vandaag first, as up to 1.53.3 (a phone-width window has it in the view row). */}
            {!phone && (
                <button
                    type="button"
                    className="btn head-today"
                    aria-label={t("view.today")}
                    title={t("view.today")}
                    onClick={() => setAnchor(new Date())}
                >
                    <CalendarToday20Regular aria-hidden="true" />
                    <span>{t("view.today")}</span>
                </button>
            )}
            <IconButton
                label={t("view.prev")}
                onClick={() => setAnchor(shiftAnchor(view, a, -1))}
            >
                <ChevronLeft20Regular />
            </IconButton>
            <IconButton
                label={t("view.next")}
                onClick={() => setAnchor(shiftAnchor(view, a, 1))}
            >
                <ChevronRight20Regular />
            </IconButton>
            <h1 className="period ellipsis" aria-live="polite">
                {/* Tapping the period folds a month out below it, as in Google Calendar; not in Maand, which already is the month (Wim, 2026-12-05). */}
                {view === "month" ? (
                    <span className="ellipsis">{title}</span>
                ) : (
                    <button
                        type="button"
                        className="period-btn"
                        aria-expanded={monthOpen}
                        aria-label={`${title}, ${t("view.chooseDate")}`}
                        onClick={toggleMonth}
                    >
                        <span className="ellipsis">{title}</span>
                        {monthOpen ? (
                            <ChevronUp16Regular />
                        ) : (
                            <ChevronDown16Regular />
                        )}
                    </button>
                )}
            </h1>
        </>
    );
}

/** Whether today is in view: the shown days or month, or Planning's and Maand's own report of today's row on screen. */
function useTodayShown() {
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const now = useStore((s) => s.now);
    const scheduleToday = useStore((s) => s.scheduleToday);
    const monthToday = useStore((s) => s.monthToday);
    if (view === "schedule") return scheduleToday;
    if (view === "month" && monthToday !== null) return monthToday;
    return todayInView(view, parseYMD(anchor), weekStart, new Date(now));
}

/**
 * Vandaag at the end of the views (Wim, 2026-12-16, as the phone): always in its place, only dimmed
 * while today is already in view, so nothing beside it moves.
 */
function TodayButton() {
    const t = useT();
    const shown = useTodayShown();
    return (
        <button
            type="button"
            className="btn today-btn"
            aria-label={t("view.today")}
            title={t("view.today")}
            disabled={shown}
            onClick={() => useStore.getState().setAnchor(new Date())}
        >
            <CalendarToday20Regular />
            <span className="today-label">{t("view.today")}</span>
        </button>
    );
}

/** The views in the phone's order (Wim, 2026-12-29): Maand, Week, 3 dagen, Dag, and Planning on the far right. */
const VIEWS = [
    ["month", "view.month"],
    ["week", "view.week"],
    ["3day", "view.3day"],
    ["day", "view.day"],
    ["schedule", "view.schedule"],
];

const VIEW_ICONS = {
    day: CalendarDay20Regular,
    "3day": Calendar3Day20Regular,
    week: CalendarWorkWeek20Regular,
    month: CalendarMonth20Regular,
    schedule: CalendarAgenda20Regular,
};

/** The toolbar's room beside the view switch: Vandaag, the arrows, the period, the spinner, the filter and the gaps. */
const HEAD_ROOM = 430;

/**
 * The view switch in the calendar's toolbar. Beside an open Taken list in a smaller window the names
 * don't all fit: then only the chosen view keeps its name and the others show their icon, as in the
 * phone-width row, so the period stays readable.
 */
function ViewSwitch() {
    const t = useT();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const setView = useStore((s) => s.setView);
    const ref = useRef(null);
    const [all, setAll] = useState(true);
    const labels = VIEWS.map(([, l]) => t(l)).join("|");
    useLayoutEffect(() => {
        const head = ref.current?.closest(".cal-head");
        if (!head) return undefined;
        const ctx = document.createElement("canvas").getContext("2d");
        const measure = () => {
            const button = ref.current?.querySelector("button");
            if (!button) return;
            ctx.font = getComputedStyle(button).font;
            const widths = labels.split("|").map((l) => ctx.measureText(l).width);
            setAll(labelsFit(widths, head.clientWidth - HEAD_ROOM, 25, 0));
        };
        measure();
        const ro = new ResizeObserver(measure);
        ro.observe(head);
        return () => ro.disconnect();
    }, [labels]);
    const views = VIEWS.map(([v, l]) => {
        const Icon = VIEW_ICONS[v];
        return [v, t(l), all || v === view ? null : <Icon key={v} />];
    });
    // The views as buttons side by side, Fluent's segmented choice (Wim, 2026-12-17: no drop-down).
    return (
        <div className="view-seg" ref={ref}>
            <Segmented label={t("view.label")} value={view} onChange={setView} options={views} />
        </div>
    );
}

/**
 * Phone-width window: the views as a row of buttons under the calendar's toolbar, then Vandaag, as
 * on the phone (Wim, 2026-12-16). When the labels don't all fit (lib/viewRow.js), only the chosen
 * view keeps its label and the others show their icon.
 */
function ViewRow() {
    const t = useT();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const setView = useStore((s) => s.setView);
    // It goes with the top bar when the calendar scrolls down.
    const folded = useStore((s) => s.scrolledAway);
    const ref = useRef(null);
    const [all, setAll] = useState(true);
    const views = VIEWS.map(([v, l]) => [v, t(l)]);
    const labels = views.map(([, l]) => l).join("|");
    useLayoutEffect(() => {
        const row = ref.current;
        if (!row) return undefined;
        const ctx = document.createElement("canvas").getContext("2d");
        const measure = () => {
            const button = row.querySelector("button");
            if (!button || !row.clientWidth) return;
            ctx.font = getComputedStyle(button).font;
            const widths = labels.split("|").map((l) => ctx.measureText(l).width);
            setAll(labelsFit(widths, row.clientWidth, 16, 2));
        };
        measure();
        const ro = new ResizeObserver(measure);
        ro.observe(row);
        return () => ro.disconnect();
    }, [labels]);
    const current = views.findIndex(([v]) => v === view);
    const onKeyDown = (e) => {
        const next = radioStep(e.key, current, views.length);
        if (next === -1) return;
        e.preventDefault();
        e.stopPropagation();
        setView(views[next][0]);
        ref.current.querySelectorAll('[role="radio"]')[next]?.focus();
    };
    return (
        <div className={`view-row-wrap${folded ? " folded" : ""}`} aria-hidden={folded || undefined}>
            <div
                className={`view-row${all ? "" : " icons"}`}
                role="radiogroup"
                aria-label={t("view.label")}
                ref={ref}
                onKeyDown={onKeyDown}
            >
                {views.map(([v, l], i) => {
                    const on = v === view;
                    const Icon = VIEW_ICONS[v];
                    return (
                        <button
                            key={v}
                            type="button"
                            role="radio"
                            aria-checked={on}
                            aria-label={l}
                            title={l}
                            tabIndex={folded ? -1 : i === Math.max(0, current) ? 0 : -1}
                            onClick={() => setView(v)}
                        >
                            {all || on ? l : <Icon />}
                        </button>
                    );
                })}
            </div>
            <TodayButton />
        </div>
    );
}

/** The calendar's own toolbar, inside its frame: the arrows, the period, the views, Vandaag and the calendar's filter. */
function CalendarHead() {
    const t = useT();
    const google = useStore((s) => s.accounts.google.connected);
    const phone = useMedia("(max-width: 599px)");
    const { openPanel } = useStore.getState();
    // A dot on the filter while it differs from its default (lib/drawerFilter.js).
    const filtered = useStore((s) => {
        const ids = s.calendars.map((c) => c.id);
        return calendarChanged(s.settings, ids, filterHidden(s.device.calFilter, s.settings, ids));
    });
    // One sign of loading at a time: the refresh button shows its own.
    const loading = useStore((s) => s.loadingEvents && !s.refreshing);
    const label = t("filter.title");
    return (
        <div className="cal-head">
            <CalendarNav />
            <span className="grow" />
            {/* Always there (a fixed width), so the toolbar does not jump when loading starts or ends. */}
            <span className="cal-loading" role="status" aria-live="polite">
                {loading && (
                    <>
                        <Spinner />
                        <span className="sr-only">{t("cal.loading")}</span>
                    </>
                )}
            </span>
            {!phone && <ViewSwitch />}
            {google && (
                <IconButton
                    label={filtered ? `${label}, ${t("shell.filterOn")}` : label}
                    className={`icon-btn${filtered ? " has-dot" : ""}`}
                    onClick={() => openPanel({ type: "filter" })}
                >
                    {filtered ? <Filter20Filled /> : <Filter20Regular />}
                </IconButton>
            )}
        </div>
    );
}

function TopBar() {
    const t = useT();
    const { openPanel, platform } = useStore.getState();
    const google = useStore((s) => s.accounts.google.connected);
    const phone = useMedia("(max-width: 599px)");
    // Narrow window: it scrolls away with the list and comes back on the first scroll up (useScrollAway).
    const away = useStore((s) => s.scrolledAway) && phone;
    // Fluent's top bar as up to 1.53.3 (Wim, 2026-12-16: no FAB on the desktop): the name, the places
    // as tabs, the running timer, search, +, refresh, the mini timer and the account.
    return (
        <header
            className={`topbar${away ? " away" : ""}`}
            data-scroll-away=""
            onFocus={() => useStore.getState().setScrolledAway(false)}
        >
            <div className="brand">
                <BrandMark />
                <span>Planner</span>
            </div>
            {google && !phone && <MainTabs />}
            <span className="grow top-grow" />
            <TimerChip />
            {/* The open tab's filter button (Taken, Routines, Tijd; TabTop.jsx TabBar). */}
            <span id={LIST_ACTIONS} className="list-actions" />
            <IconButton
                label={t("search.open")}
                className="icon-btn"
                onClick={() => openPanel({ type: "search" })}
            >
                <Search20Regular />
            </IconButton>
            {google && (
                <IconButton
                    label={t("new.title")}
                    className="icon-btn"
                    onClick={() => openNew(useStore.getState())}
                >
                    <Add20Regular />
                </IconButton>
            )}
            {google && (
                <RefreshButton />
            )}
            {platform && platform.kind === "windows" && (
                <IconButton
                    label={t("mini.open")}
                    className="icon-btn hide-phone"
                    onClick={() => platform.setMini(true)}
                >
                    <PictureInPicture20Regular />
                </IconButton>
            )}
            {/* Instellingen behind the account icon (Wim, 2026-12-15): the main Google account's photo (Wim, 2026-12-16). */}
            <IconButton
                label={t("settings.title")}
                className="icon-btn"
                onClick={() => openPanel({ type: "settings" })}
            >
                <AccountAvatar />
            </IconButton>
        </header>
    );
}

/**
 * The main Google account's photo (lib/profile.js); without one, or when it can't load (offline),
 * the first letter of the name; signed out, the account icon.
 */
function AccountAvatar() {
    const me = useStore((s) => (s.accounts.google.connected ? s.me : null));
    const email = useStore((s) => {
        const main = ((s.accounts.list || {}).google || []).find((a) => a.main);
        return s.accounts.google.connected && main ? main.name : "";
    });
    const photo = sizedPhoto(me && me.photo, 64);
    const [failed, setFailed] = useState(null);
    const letter = initialOf(me && me.name, email);
    if (photo && failed !== photo) {
        return <img className="avatar" src={photo} alt="" referrerPolicy="no-referrer" draggable={false} onError={() => setFailed(photo)} />;
    }
    if (letter) return <span className="avatar avatar-letter" aria-hidden="true">{letter}</span>;
    return <PersonCircle20Regular />;
}

/**
 * Refresh; offline, or while changes wait to be sent, the same button shows that (cloud icon, the
 * number of waiting changes) and tries again. One button for one action.
 */
function RefreshButton() {
    const t = useT();
    const refresh = useStore.getState().refreshNow;
    const refreshing = useStore((s) => s.refreshing);
    const online = useStore((s) => s.online);
    const pending = useStore((s) => s.pending);
    const lastOnline = useStore((s) => s.lastOnline);
    const fmt = {
        date: useStore((s) => s.settings.dateFormat),
        time: useStore((s) => s.settings.timeFormat),
    };
    if (online && !pending) {
        return (
            <IconButton
                label={t("common.refresh")}
                onClick={refresh}
                aria-busy={refreshing || undefined}
            >
                {refreshing ? <Spinner /> : <ArrowClockwise20Regular />}
            </IconButton>
        );
    }
    let label;
    if (!online) {
        const at = lastOnline ? new Date(lastOnline) : null;
        const when =
            at &&
            (ymd(at) === ymd(new Date())
                ? t("offline.at", { time: formatTime(at, fmt.time) })
                : t("offline.atDay", {
                      date: formatDate(at, fmt.date),
                      time: formatTime(at, fmt.time),
                  }));
        label = [
            when ? t("offline.title", { when }) : t("offline.titleNever"),
            pending === 1
                ? t("offline.waiting1")
                : pending
                  ? t("offline.waiting", { n: pending })
                  : "",
            t("offline.retry"),
        ]
            .filter(Boolean)
            .join(" ");
    } else
        label =
            pending === 1
                ? t("offline.sending1")
                : t("offline.sending", { n: pending });
    return (
        <button
            type="button"
            className={`btn net-chip${online ? "" : " off"}`}
            onClick={refresh}
            aria-busy={refreshing || undefined}
            aria-label={label}
            title={label}
        >
            {refreshing ? <Spinner /> : online ? <CloudArrowUp20Regular /> : <CloudOff20Regular />}
            {!online && (
                <span className="hide-phone">{t("offline.label")}</span>
            )}
            {pending > 0 && <span className="net-count">{pending}</span>}
        </button>
    );
}

/**
 * The four places (Wim, 2026-12-16, as the phone's bottom bar): Kalender, Taken, Routines and Tijd,
 * in that order everywhere. Remembered on this device (store setMain).
 */
const PLACES = [
    ["calendar", "main.calendar", CalendarLtr20Regular, CalendarLtr20Filled],
    ["tasks", "main.tasks", TaskListLtr20Regular, TaskListLtr20Filled],
    ["routines", "main.routines", ArrowRepeatAll20Regular, ArrowRepeatAll20Filled],
    ["time", "main.time", Timer20Regular, Timer20Filled],
];

/** The places as Fluent tabs next to the app's name (text, accent underline), as up to 1.53.3. */
function MainTabs() {
    const t = useT();
    const main = useStore((s) => s.device.main);
    const setMain = useStore((s) => s.setMain);
    const onKey = (e) => {
        if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
        e.preventDefault();
        const i = PLACES.findIndex(([id]) => id === main);
        const next = PLACES[(i + (e.key === "ArrowRight" ? 1 : PLACES.length - 1)) % PLACES.length][0];
        setMain(next);
        document.getElementById(`main-${next}`)?.focus();
    };
    return (
        <nav className="main-tabs" role="tablist" aria-label={t("shell.places")} onKeyDown={onKey}>
            {PLACES.map(([id, label, Icon, IconOn]) => {
                const on = id === main;
                const I = on ? IconOn : Icon;
                return (
                    <button
                        key={id}
                        id={`main-${id}`}
                        type="button"
                        role="tab"
                        aria-selected={on}
                        tabIndex={on ? 0 : -1}
                        title={t(label)}
                        onClick={() => setMain(id)}
                    >
                        <I />
                        <span className="main-tab-label">{t(label)}</span>
                    </button>
                );
            })}
        </nav>
    );
}

/** The places as a bar at the bottom of a phone-width window: icon and name. */
function NavRail() {
    const t = useT();
    const main = useStore((s) => s.device.main);
    const google = useStore((s) => s.accounts.google.connected);
    if (!google) return null;
    return (
        <nav className="nav-rail" aria-label={t("shell.places")}>
            {PLACES.map(([id, label, Icon, IconOn]) => {
                const on = id === main;
                const I = on ? IconOn : Icon;
                return (
                    <button
                        key={id}
                        type="button"
                        className={`nav-item${on ? " on" : ""}`}
                        aria-current={on ? "page" : undefined}
                        onClick={() => useStore.getState().setMain(id)}
                    >
                        <span className="nav-icon" aria-hidden="true">
                            <I />
                        </span>
                        <span className="nav-label">{t(label)}</span>
                    </button>
                );
            })}
        </nav>
    );
}

function Main() {
    const t = useT();
    const wide = useMedia("(min-width: 900px)");
    const phone = useMedia("(max-width: 599px)");
    const google = useStore((s) => s.accounts.google.connected);
    const signIn = useStore((s) => s.signIn);
    const signingIn = useStore((s) => s.signingIn);
    const main = useStore((s) => s.device.main);
    if (!google) {
        return (
            <main className="welcome">
                <div className="card-s">
                    <h2>{t("signin.title")}</h2>
                    <p className="muted" style={{ margin: 0 }}>
                        {t("signin.body")}
                    </p>
                    <div className="row">
                        <button
                            type="button"
                            className="btn primary"
                            onClick={() => signIn("google")}
                            disabled={signingIn === "google"}
                        >
                            {signingIn === "google"
                                ? t("settings.signingIn")
                                : t("signin.google")}
                        </button>
                    </div>
                </div>
            </main>
        );
    }
    // Taken, Routines and Tijd each fill the window with their list (Wim, 2026-12-16).
    const Board = BOARDS[main];
    if (Board) {
        return (
            <main className={`main-board place-board place-${main}`} id="main-pane" aria-label={t(`main.${main}`)}>
                <Board />
            </main>
        );
    }
    return (
        <div className="main" id="main-pane">
            <main className="cal-wrap" aria-label={t("cal.label")}>
                <CalendarHead />
                {phone && <ViewRow />}
                <Calendar />
            </main>
            {wide ? <Sidebar /> : <Dock />}
        </div>
    );
}

const BOARDS = { tasks: TasksBoard, routines: RoutinesBoard, time: TimeBoard };

/**
 * The side panel's head (as the phone's drawer): its title and own filter; `sheet` (under the
 * calendar on a narrow window) also folds. Beside the calendar it always stays open (Wim, 2026-12-17).
 */
function DrawerHead({ open, sheet = false }) {
    const t = useT();
    const { setDevice, toggleMonth } = useStore.getState();
    const changed = useStore((s) => {
        const ids = s.calendars.map((c) => c.id);
        return drawerChanged(s.settings, ids, filterHidden(s.device.calFilter, s.settings, ids));
    });
    const toggle = () => {
        // The folded-out month and the open sheet do not fit together on a phone.
        if (sheet && !open && useStore.getState().monthOpen) toggleMonth();
        setDevice({ dockOpen: !open });
    };
    const Fold = open ? ChevronDown16Regular : ChevronUp16Regular;
    const label = t("shell.filterDrawer");
    return (
        <div className="drawer-head">
            <h2 className="drawer-title">{t("main.tasks")}</h2>
            <span className="grow" />
            <IconButton
                label={changed ? `${label}, ${t("shell.filterOn")}` : label}
                className={`icon-btn${changed ? " has-dot" : ""}`}
                onClick={() => useStore.getState().openPanel({ type: "drawerFilter" })}
            >
                {changed ? <Filter20Filled /> : <Filter20Regular />}
            </IconButton>
            {sheet && (
                <IconButton label={t(open ? "side.close" : "side.open")} aria-expanded={open} onClick={toggle}>
                    <Fold />
                </IconButton>
            )}
        </div>
    );
}

/**
 * The one list of tasks and routines under the chips (Late / Today / This week …), filtered only by
 * the side panel's own filter (lib/drawerFilter.js); the grid is not filtered by it.
 */
function DrawerList() {
    const t = useT();
    const calFilter = useStore((s) => s.device.calFilter);
    const settings = useStore((s) => s.settings);
    const calendars = useStore((s) => s.calendars);
    const tasksMap = useStore((s) => s.tasks);
    // The project whose card was clicked, for as long as the panel is open (Wim, 2026-12-28).
    const [chosen, setChosen] = useState(null);
    const { drawer, only } = useMemo(() => {
        const hidden = filterHidden(calFilter, settings, calendars.map((c) => c.id));
        const projectOf = (r) => routineProject(r, settings.projects)?.id || null;
        // A project left out by the filter or deleted meanwhile has no card to click again.
        const only = settings.projects.some((p) => p.id === chosen) && !hidden.includes(projectKey(chosen)) ? chosen : null;
        return { drawer: onlyProject(drawerTests(hidden, settings.projects, tasksMap, sourceId, projectOf), only, projectOf), only };
    }, [calFilter, settings, calendars, tasksMap, chosen]);
    return (
        <div className="pane" aria-label={t("side.label")}>
            <ProjectChips only={only} onOnly={setChosen} />
            <TaskList drawer={drawer} onShowAll={only ? () => setChosen(null) : null} />
        </div>
    );
}

/**
 * Beside the calendar on a wide window: the chips and the list to drag from (and the drop zone to
 * unplan). It doesn't fold (Wim, 2026-12-17).
 */
function Sidebar() {
    const t = useT();
    return (
        <aside className="sidebar drawer" aria-label={t("side.label")}>
            <DrawerHead open />
            <DrawerList />
        </aside>
    );
}

/** Under the calendar on a narrow window: the same as a sheet, folded to its head (as on the phone, until it is opened) or half open. */
function Dock() {
    const t = useT();
    // While the month is folded out under the title, the sheet folds down to its head so the whole
    // month fits above it (on a phone there is no room for both). Opening the sheet folds the month back.
    const open = useStore((s) => s.device.dockOpen && !s.monthOpen);
    return (
        <section className={`dock ${open ? "" : "closed"}`} aria-label={t("side.label")}>
            <DrawerHead open={open} sheet />
            {open && <DrawerList />}
        </section>
    );
}

// The keys that work on one part of the calendar (handled there, not in lib/commands.js).
const LOCAL_SHORTCUTS = [
    ["Enter", "shortcuts.open"],
    ["Shift+F10", "shortcuts.blockMenu"],
    ["Alt+↑ / Alt+↓", "shortcuts.moveTask"],
    ["PgUp / PgDn", "shortcuts.month"],
];

/** "?": the keyboard shortcuts. Information with OK only, so a pop-up. */
function HelpDialog({ onClose }) {
    const t = useT();
    const rows = [
        ...SHORTCUTS.map(([keys, action]) => [keys, `shortcuts.${action}`]),
        ...LOCAL_SHORTCUTS,
    ];
    return (
        <Dialog
            title={t("shortcuts.title")}
            onClose={onClose}
            labelledBy="help-title"
        >
            <h2 id="help-title">{t("shortcuts.title")}</h2>
            <dl className="shortcut-list">
                {rows.map(([keys, label]) => (
                    <div key={label} className="row">
                        <dt>
                            <kbd>{keys}</kbd>
                        </dt>
                        <dd className="grow">{t(label)}</dd>
                    </div>
                ))}
            </dl>
            <div className="acts">
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.close")}
                </button>
            </div>
        </Dialog>
    );
}

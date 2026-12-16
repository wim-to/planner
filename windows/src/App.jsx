// The shell: the top bar, the calendar and beside it the list Taken | Tijd | Routines (a side panel
// on a wide window, a sheet at the bottom on a narrow one) in three sizes: shut, a short list to
// drag from, or wide as the full board with the calendar folded to Planning (owner, 2026-12-15:
// no main tabs). Panels, keyboard shortcuts, settings and the first-run setup. Forms open in the
// side panel (Panels.jsx).
import { anyPrivate } from "./lib/privateMode.js";
import { initialOf, sizedPhoto } from "./lib/profile.js";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import {
    Add20Regular,
    ArrowClockwise20Regular,
    ArrowRepeatAll20Regular,
    Calendar3Day20Regular,
    CalendarAgenda20Regular,
    CalendarDay20Regular,
    CalendarMonth20Regular,
    CalendarWorkWeek20Regular,
    CalendarToday20Regular,
    ArrowLeft20Regular,
    DataBarVertical20Regular,
    PersonCircle20Regular,
    TaskListLtr20Regular,
    CloudArrowUp20Regular,
    CloudOff20Regular,
    ChevronDown16Regular,
    ChevronLeft20Regular,
    ChevronRight20Regular,
    ChevronUp16Regular,
    PanelRightContract20Regular,
    PanelRightExpand20Regular,
    Filter20Filled,
    Filter20Regular,
    PictureInPicture20Regular,
    Search20Regular,
    Eye20Regular,
    EyeOff20Regular,
    ZoomFit20Regular,
} from "@fluentui/react-icons";
import { isZoomed } from "./lib/gridZoom.js";
import { SCROLL_START, scrollStep } from "./lib/scrollAway.js";
import { useStore } from "./store/useStore.js";
import { RoutineActions, RoutinesBoard } from "./components/Routines.jsx";
import { parseYMD, periodTitle, shiftAnchor, todayInView, viewRange } from "./lib/dates.js";
import { SHORTCUTS, shortcutFor } from "./lib/commands.js";
import { ONBOARDING_KEY, currentStep } from "./lib/onboarding.js";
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
import { Select } from "./components/Select.jsx";
import { Calendar } from "./components/Calendar.jsx";
import { TaskActions, TaskList, TasksBoard } from "./components/Tasks.jsx";
import { RoutinePlanList } from "./components/RoutineCalendar.jsx";
import { MiniTimer, TimeBoard, TimerChip } from "./components/Time.jsx";
import { Panel } from "./components/Panels.jsx";
import { Onboarding } from "./components/Onboarding.jsx";
import { defaultView } from "./lib/settings.js";
import { labelsFit } from "./lib/viewRow.js";
import { radioStep } from "./lib/uiHelpers.js";
import { formatDate, formatTime } from "./lib/format.js";
import { ymd } from "./lib/dates.js";
import { canTrackTime, plusDay, plusKind } from "./lib/newKinds.js";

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
        const shown = viewRange(view, parseYMD(s.device.anchor), s.settings.weekStart).days.map(ymd);
        const d = plusDay(shown, s.device.anchor, ymd(new Date()));
        if (d !== ymd(new Date())) day = d;
    }
    s.openPanel(day ? { type: "new", day } : { type: "new" });
}
import { closeTopLayer } from "./lib/layers.js";
import { arrowsMoveCalendar } from "./lib/uiHelpers.js";
import { isDragging } from "./dnd.js";
import { MAX_BYTES, findLink, isIcsName } from "./lib/calendarImport.js";
import { calendarChanged } from "./lib/filterReset.js";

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
    useEffect(() => {
        if (returning) {
            platform.storage.set(ONBOARDING_KEY, { done: true });
            setOnboarding({ done: true });
        }
    }, [returning, platform]);

    useShortcuts({
        blocked: step !== null || help,
        openHelp: () => setHelp(true),
    });
    useCalendarDrop();
    useScrollAway();

    if (!ready) return <p className="empty">{t("common.loading")}</p>;
    if (step !== null)
        return <Onboarding step={step} onChange={saveOnboarding} />;
    if (mini) {
        return (
            <div className="app mini-app">
                <MiniTimer />
                <Panel />
                <Confirm />
                <Toasts />
            </div>
        );
    }
    return (
        <div className="app">
            <TopBar />
            <Main />
            <Panel />
            {help && <HelpDialog onClose={() => setHelp(false)} />}
            <Confirm />
            <Toasts />
        </div>
    );
}

/** The main scrollers whose scroll moves the top bar and the header rows away (narrow window). */
const SCROLL_AWAY_FROM = ".board-body, .cal-wrap .scroller, .cal-wrap .month, .cal-wrap .schedule";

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
            const spare = [...document.querySelectorAll("[data-scroll-away]")].reduce((sum, x) => sum + x.offsetHeight, 0);
            state = scrollStep(state, {
                top: el.scrollTop,
                room: el.scrollHeight - el.clientHeight,
                spare,
                now: performance.now(),
            });
            setScrolledAway(state.hidden);
        };
        document.addEventListener("scroll", onScroll, { capture: true, passive: true });
        return () => {
            document.removeEventListener("scroll", onScroll, { capture: true });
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
    // it) and nothing else. A drag in progress keeps Escape for itself (dnd.js).
    useEffect(() => {
        const onEscape = (e) => {
            if (e.key !== "Escape" || isDragging() || !closeTopLayer()) return;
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
                        parseYMD(s.device.anchor),
                        action === "next" ? 1 : -1,
                    ),
                );
            else if (action === "new") openNew(s);
            else if (action === "help") helpOpen();
        };
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    }, []);

    // Back after a day clicked in the week or month (as Google Calendar): the mouse's back button or
    // Alt+Left, on the Kalender tab with no panel open.
    useEffect(() => {
        const ok = () => {
            const s = useStore.getState();
            return s.device.main === "calendar" && !s.panel && s.backTo;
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

/** The calendar's own controls: Vandaag, previous, next and the period (Kalender tab only). */
function CalendarNav() {
    const t = useT();
    const locale = useLocale();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const { setAnchor } = useStore.getState();
    const phone = useMedia("(max-width: 599px)");
    const a = parseYMD(anchor);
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
    const shown = useTodayShown();
    return (
        <>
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
            {/* Vandaag only while today is out of view (Wim, 2026-12-15), after the period so the arrows and
                the title never move. On a phone it floats at the bottom instead (TodayFab). */}
            {!phone && !shown && (
                <button
                    type="button"
                    className="btn today-btn"
                    onClick={() => setAnchor(new Date())}
                >
                    <CalendarToday20Regular />
                    {t("view.today")}
                </button>
            )}
        </>
    );
}

/** Whether today is in view: the shown days or month, or Planning's own report of today's row on screen. */
function useTodayShown() {
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const anchor = useStore((s) => s.device.anchor);
    const weekStart = useStore((s) => s.settings.weekStart);
    const now = useStore((s) => s.now);
    const scheduleToday = useStore((s) => s.scheduleToday);
    if (view === "schedule") return scheduleToday;
    return todayInView(view, parseYMD(anchor), weekStart, new Date(now));
}

/**
 * Vandaag on a phone-width window (Wim, 2026-12-15, as the phone app's small button beside "+"):
 * floating at the bottom right of the calendar, only while today is out of view.
 */
function TodayFab() {
    const t = useT();
    const shown = useTodayShown();
    const { setAnchor } = useStore.getState();
    if (shown) return null;
    return (
        <button
            type="button"
            className="btn today-fab"
            onClick={() => setAnchor(new Date())}
        >
            <CalendarToday20Regular />
            {t("view.today")}
        </button>
    );
}

/** The view switch (Dag, 3 dagen, Week, Maand, Planning): Kalender tab only. */
function ViewSwitch() {
    const t = useT();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const setView = useStore((s) => s.setView);
    const views = [
        ["day", t("view.day")],
        ["3day", t("view.3day")],
        ["week", t("view.week")],
        ["month", t("view.month")],
        ["schedule", t("view.schedule")],
    ];
    return (
        <>
            <span className="view-seg">
                <Segmented
                    label={t("view.label")}
                    value={view}
                    options={views}
                    onChange={setView}
                />
            </span>
            <Select
                className="input view-sel"
                label={t("view.label")}
                value={view}
                onChange={setView}
                options={views}
            />
        </>
    );
}

/** Back to the normal hour height, only while Dag, 3 dagen or Week is zoomed (Ctrl + scroll, a pinch). */
function ResetZoom() {
    const t = useT();
    const shown = useStore((s) => {
        const view =
            s.device.view || defaultView(s.settings.view, window.innerWidth);
        return TIMED_VIEWS.includes(view) && isZoomed(s.device.gridZoom);
    });
    if (!shown) return null;
    return (
        <IconButton
            label={t("view.resetZoom")}
            onClick={() => useStore.getState().setGridZoom(1)}
        >
            <ZoomFit20Regular />
        </IconButton>
    );
}

const TIMED_VIEWS = ["day", "3day", "week"];

const VIEW_ICONS = {
    day: CalendarDay20Regular,
    "3day": Calendar3Day20Regular,
    week: CalendarWorkWeek20Regular,
    month: CalendarMonth20Regular,
    schedule: CalendarAgenda20Regular,
};

/**
 * Phone-width window: the views as a row of buttons under the calendar's toolbar, as on the phone
 * (Wim, 2026-12-14). It folds away while the Taken dock is open. When the labels don't all fit
 * (lib/viewRow.js), only the chosen view keeps its label and the others show their icon.
 */
function ViewRow() {
    const t = useT();
    const view = useStore(
        (s) => s.device.view || defaultView(s.settings.view, window.innerWidth),
    );
    const setView = useStore((s) => s.setView);
    // It folds away while the Taken dock is open, and goes with the top bar when the calendar scrolls down.
    const folded = useStore((s) => (s.device.dockOpen && !s.monthOpen) || s.scrolledAway);
    const ref = useRef(null);
    const [all, setAll] = useState(true);
    const views = [
        ["day", t("view.day")],
        ["3day", t("view.3day")],
        ["week", t("view.week")],
        ["month", t("view.month")],
        ["schedule", t("view.schedule")],
    ];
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
        <div
            className={`view-row${folded ? " folded" : ""}${all ? "" : " icons"}`}
            role="radiogroup"
            aria-label={t("view.label")}
            aria-hidden={folded || undefined}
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
    );
}

/** The calendar's own toolbar, inside its frame: Vandaag, the arrows, the period, the view switch and the Agenda filter. */
function CalendarHead({ narrow = false }) {
    const t = useT();
    const google = useStore((s) => s.accounts.google.connected);
    const { openPanel } = useStore.getState();
    // A dot on "Agenda" when a calendar is hidden.
    const filtered = useStore(
        (s) =>
            calendarChanged(
                s.settings,
                s.calendars.map((c) => c.id),
                s.device.calHidden,
            ),
    );
    const loading = useStore((s) => s.loadingEvents);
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
            {/* Beside a board the calendar is one Planning column: nothing to switch or zoom. */}
            {!narrow && <ViewSwitch />}
            {!narrow && <ResetZoom />}
            {google && (
                <IconButton
                    label={
                        filtered ? t("filter.titleActive") : t("filter.title")
                    }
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
    const { openPanel, refreshNow, platform } = useStore.getState();
    const google = useStore((s) => s.accounts.google.connected);
    const phone = useMedia("(max-width: 599px)");
    const [refreshing, setRefreshing] = useState(false);
    const refresh = async () => {
        setRefreshing(true);
        try {
            await refreshNow();
        } finally {
            setRefreshing(false);
        }
    };
    // Narrow window: it scrolls away with the list and comes back on the first scroll up (useScrollAway).
    const away = useStore((s) => s.scrolledAway) && phone;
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
            <span className="grow top-grow" />
            <TimerChip />
            <PrivateToggle />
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
                <RefreshButton refresh={refresh} refreshing={refreshing} />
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
            <IconButton
                label={t("main.time")}
                className="icon-btn"
                onClick={() => useStore.getState().setMain("time")}
            >
                <DataBarVertical20Regular />
            </IconButton>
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
 * Private mode (Wim, 2026-12-15, lib/privateMode.js): only once a project or calendar is private, or
 * while it is on. Pressed: private items are hidden on this device.
 */
function PrivateToggle() {
    const t = useT();
    const on = useStore((s) => s.device.hidePrivate);
    const any = useStore((s) => anyPrivate(s.settings));
    if (!on && !any) return null;
    const label = t(on ? "private.show" : "private.hide");
    return (
        <IconButton
            label={label}
            className="icon-btn"
            aria-pressed={on}
            onClick={() => useStore.getState().setDevice({ hidePrivate: !on })}
        >
            {on ? <EyeOff20Regular /> : <Eye20Regular />}
        </IconButton>
    );
}

/**
 * Refresh; offline, or while changes wait to be sent, the same button shows that (cloud icon, the
 * number of waiting changes) and tries again. One button for one action.
 */
function RefreshButton({ refresh, refreshing }) {
    const t = useT();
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
                disabled={refreshing}
            >
                <ArrowClockwise20Regular />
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
            disabled={refreshing}
            aria-label={label}
            title={label}
        >
            {online ? <CloudArrowUp20Regular /> : <CloudOff20Regular />}
            {!online && (
                <span className="hide-phone">{t("offline.label")}</span>
            )}
            {pending > 0 && <span className="net-count">{pending}</span>}
        </button>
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
    // Tijd: a page of its own for a quick look at the registered time (Notion stays the place to invoice).
    if (main === "time") {
        return (
            <main className="main-board time-page" id="main-pane" aria-label={t("main.time")}>
                <TimeHead />
                <TimeBoard />
            </main>
        );
    }
    const board = main !== "calendar";
    const Board = BOARDS[main];
    // A narrow window has no room for both: the list opened fully takes the calendar's place.
    if (board && !wide) {
        return (
            <main className="main-board sheet-full" id="main-pane" aria-label={t(`main.${main}`)}>
                <SideHead size="board" sheet />
                <Board />
            </main>
        );
    }
    return (
        <div className={`main${board ? " main-wide" : ""}`} id="main-pane">
            <main className={`cal-wrap${board ? " cal-narrow" : ""}`} aria-label={t("cal.label")}>
                <CalendarHead narrow={board} />
                {phone && <ViewRow />}
                <Calendar />
                {phone && <TodayFab />}
            </main>
            {!wide ? <Dock /> : board ? (
                <aside className="sidebar wide" aria-label={t(`main.${main}`)}>
                    <SideHead size="board" />
                    <Board />
                </aside>
            ) : <Sidebar />}
        </div>
    );
}

const BOARDS = { tasks: TasksBoard, routines: RoutinesBoard };
/** The lists beside the calendar, in their order everywhere; Tijd is a page of its own (Wim, 2026-12-15). */
const SIDE = [
    ["tasks", "main.tasks", <TaskListLtr20Regular key="i" />],
    ["routines", "main.routines", <ArrowRepeatAll20Regular key="i" />],
];

/**
 * The head of the list beside the calendar: Taken | Tijd | Routines, the list's filter and the
 * buttons that make it larger or smaller. `size`: "closed" (a sheet folded to this head), "list"
 * or "board". A click on the list already chosen makes it one size larger (docs/design.md, "Side panel").
 */
/** Set by a size change from the keyboard or mouse; the head drawn next takes the focus. */
let refocusSide = false;

function SideHead({ size, sheet = false }) {
    const t = useT();
    const boardSide = useStore((s) => s.device.side);
    const listSide = useStore((s) => (s.device.listTasks !== false ? "tasks" : "routines"));
    // Half open the chips choose the one list; opened, the page (Taken or Routines).
    const side = size === "board" ? boardSide : listSide;
    const routinesReady = useStore((s) => s.routinesReady());
    const { setSide, setMain, setDevice, toggleMonth } = useStore.getState();
    // Another size draws this head in another place: the keyboard's focus follows to the chosen list.
    const head = useRef(null);
    useEffect(() => {
        if (!refocusSide) return;
        refocusSide = false;
        head.current?.querySelector('[role="radio"][aria-checked="true"]')?.focus();
    }, []);
    const openList = () => {
        // The folded-out month and the open sheet do not fit together on a phone.
        if (sheet && useStore.getState().monthOpen) toggleMonth();
        setDevice(sheet ? { dockOpen: true } : { sideClosed: false });
    };
    const moveFocus = () => {
        refocusSide = true;
        // A size that keeps this head in place draws no new one: the wish lapses.
        setTimeout(() => (refocusSide = false), 500);
    };
    const larger = () => {
        moveFocus();
        return size === "closed" ? openList() : size === "list" ? setMain(side) : null;
    };
    const smaller = () => {
        moveFocus();
        if (size !== "board") return setDevice(sheet ? { dockOpen: false } : { sideClosed: true });
        setMain("calendar");
        // Back from the board the list is there again, half open or beside the calendar (not when
        // unsaved changes kept the board open).
        if (useStore.getState().device.main === "calendar") setDevice(sheet ? { dockOpen: true } : { sideClosed: false });
    };
    const Up = sheet ? ChevronUp16Regular : PanelRightExpand20Regular;
    const Down = sheet ? ChevronDown16Regular : PanelRightContract20Regular;
    return (
        <div ref={head} className={`tabs side-head${size === "board" ? " side-head-board" : ""}`}>
            <div className="grow side-tabs">
                {size === "board" ? (
                    <Segmented
                        label={t("side.label")}
                        value={side}
                        onChange={(v) => {
                            if (v === side) return larger();
                            setSide(v);
                        }}
                        options={SIDE.map(([id, label]) => [id, t(label)])}
                    />
                ) : (
                    <ListKinds onChange={() => size === "closed" && openList()} />
                )}
            </div>
            {size === "list" && (side === "tasks" ? <TaskActions /> : routinesReady ? <RoutineActions /> : null)}
            {size !== "board" && (
                <IconButton label={t(size === "closed" ? "side.open" : "side.wide")} aria-expanded={size === "closed" ? false : undefined} onClick={larger}>
                    <Up />
                </IconButton>
            )}
            {size !== "closed" && (
                <IconButton label={t(size === "board" ? "side.narrow" : "side.close")} onClick={smaller}>
                    <Down />
                </IconButton>
            )}
            {size !== "closed" && <ListSwitch side={side} />}
        </div>
    );
}

/**
 * One list of tasks and routines (Wim, 2026-12-15): Taken and Routines are toggles of the same list,
 * at least one stays on. Routines alone is the Routines list (by period or category).
 */
function ListKinds({ onChange }) {
    const t = useT();
    const tasks = useStore((s) => s.device.listTasks !== false);
    const routines = useStore((s) => s.device.listRoutines !== false);
    const set = (nt, nr) => {
        const tt = nt || !nr;
        useStore.getState().setDevice({ listTasks: tt, listRoutines: nr });
        useStore.getState().setSide(tt ? "tasks" : "routines");
        onChange();
    };
    return (
        <div className="seg" role="group" aria-label={t("side.label")}>
            <button type="button" aria-pressed={tasks} onClick={() => set(!tasks, routines || tasks)}>
                {t("main.tasks")}
            </button>
            <button type="button" aria-pressed={routines} onClick={() => set(tasks || routines, !routines)}>
                {t("main.routines")}
            </button>
        </div>
    );
}

/**
 * The quick switch at the top of a list, half open and opened (Wim, 2026-12-15): Taken by deadline
 * or per project (per project shows each project's weekly goal), Routines by period or by category.
 * Remembered per list on this device.
 */
function ListSwitch({ side }) {
    const t = useT();
    const tasksGroup = useStore((s) => s.device.tasksGroup);
    const routinesGroup = useStore((s) => s.device.routinesGroup);
    const setDevice = useStore((s) => s.setDevice);
    return (
        <div className="list-switch">
            {side === "routines" ? (
                <Segmented
                    label={t("filter.group")}
                    value={routinesGroup}
                    onChange={(v) => setDevice({ routinesGroup: v })}
                    options={[
                        ["period", t("filter.groupPeriod")],
                        ["category", t("filter.groupCategory")],
                    ]}
                />
            ) : (
                <Segmented
                    label={t("filter.group")}
                    value={tasksGroup}
                    onChange={(v) => setDevice({ tasksGroup: v })}
                    options={[
                        ["deadline", t("filter.groupDeadline")],
                        ["project", t("filter.groupProject")],
                    ]}
                />
            )}
        </div>
    );
}

/** The top of the Tijd page: back to the calendar and the page's name. */
function TimeHead() {
    const t = useT();
    return (
        <div className="tabs side-head side-head-board time-head">
            <IconButton label={t("common.back")} onClick={() => useStore.getState().setMain("calendar")}>
                <ArrowLeft20Regular />
            </IconButton>
            <h1 className="time-head-title grow">{t("main.time")}</h1>
        </div>
    );
}

/** The short list under SideHead: the tasks, the projects' time or the routines, to drag onto the calendar. */
function SidePane() {
    const t = useT();
    // The one list: anything with tasks is the combined list, routines alone the Routines list.
    const side = useStore((s) => (s.device.listTasks !== false ? "tasks" : "routines"));
    return (
        <div className="pane" aria-label={t(`main.${side}`)}>
            {side === "routines" ? <RoutinePlanList /> : <TaskList />}
        </div>
    );
}

/**
 * Beside the calendar on a wide window: the list to drag from (and the drop zone to unplan), or,
 * shut, a narrow strip with the three lists as icons.
 */
function Sidebar() {
    const t = useT();
    const closed = useStore((s) => s.device.sideClosed);
    const { setSide, setDevice } = useStore.getState();
    if (closed) {
        return (
            <aside className="sidebar rail" aria-label={t("side.label")}>
                {SIDE.map(([id, label, icon]) => (
                    <IconButton
                        key={id}
                        label={t(label)}
                        onClick={() => {
                            setSide(id);
                            setDevice({ sideClosed: false });
                        }}
                    >
                        {icon}
                    </IconButton>
                ))}
            </aside>
        );
    }
    return (
        <aside className="sidebar" aria-label={t("side.label")}>
            <SideHead size="list" />
            <SidePane />
        </aside>
    );
}

/** Under the calendar on a narrow window: the same list as a sheet, folded to its head or half open. */
function Dock() {
    const t = useT();
    // While the month is folded out under the title, the sheet folds down to its head so the whole
    // month fits above it (on a phone there is no room for both). Opening the sheet folds the month back.
    const open = useStore((s) => s.device.dockOpen && !s.monthOpen);
    return (
        <section className={`dock ${open ? "" : "closed"}`} aria-label={t("side.label")}>
            <SideHead size={open ? "list" : "closed"} sheet />
            {open && <SidePane />}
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

// The shell (docs/redesign/step4-6.md section 2): the three places Vandaag, Plannen and Overzicht
// behind a navigation rail (a bar at the bottom on a phone-width window), one top bar per place,
// the pages inside a place (Overzicht's Alle taken / routines / registraties, a project's page),
// panels, keyboard shortcuts, settings and the first-run setup. Forms open in the side panel
// (Panels.jsx); the places themselves are in components/Places.jsx.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import {
    Add20Regular,
    ArrowClockwise20Regular,
    ArrowLeft20Regular,
    Calendar3Day20Regular,
    CalendarAgenda20Regular,
    CalendarDay20Regular,
    CalendarMonth20Regular,
    CalendarWorkWeek20Regular,
    CalendarToday20Regular,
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
    Settings20Regular,
    ZoomFit20Regular,
} from "@fluentui/react-icons";
import { isZoomed } from "./lib/gridZoom.js";
import { SCROLL_START, scrollStep } from "./lib/scrollAway.js";
import { useStore } from "./store/useStore.js";
import { AllPage, MiniToday, OverviewPeriod, OverviewPlace, PlaceNav, PlanPanel, ProjectPlace, TodayPlace } from "./components/Places.jsx";
import { pageTitleKey, plusKindOf } from "./lib/placeLinks.js";
import { parseYMD, periodTitle, shiftAnchor, todayInView, viewRange } from "./lib/dates.js";
import { shortcutFor, shortcutGroups } from "./lib/commands.js";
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
import { TimerChip } from "./components/Time.jsx";
import { Panel } from "./components/Panels.jsx";
import { Onboarding } from "./components/Onboarding.jsx";
import { defaultView } from "./lib/settings.js";
import { labelsFit } from "./lib/viewRow.js";
import { radioStep } from "./lib/uiHelpers.js";
import { formatDate, formatTime } from "./lib/format.js";
import { ymd } from "./lib/dates.js";
import { canTrackTime, plusDay } from "./lib/newKinds.js";

/**
 * "+" opens the four kinds on the one that fits the place (step4-6.md section 2): Vandaag a task,
 * Overzicht a timer, Plannen an appointment on the day the calendar shows rather than today (Wim,
 * 2026-12-09; a day other than today goes to the panel, which starts its forms on that day).
 */
function openNew(s) {
    const kind = plusKindOf(s.device.place, canTrackTime(s.settings.projects, s.accounts));
    if (kind) return s.openPanel({ type: "new", kind });
    let day = null;
    if (s.device.place === "plan") {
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
                <MiniToday />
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
const SCROLL_AWAY_FROM = ".board-body, .place-body, .cal-wrap .scroller, .cal-wrap .month, .cal-wrap .schedule";

/**
 * Narrow window (under 600 px): the top bar, Kalender's view row and the header rows of Taken,
 * Routines and Tijd scroll away while the list or calendar scrolls down and come back as soon as
 * it scrolls up (lib/scrollAway.js). Every scroll of a main scroller is watched in one place; a
 * wider window, another tab or view and reduced motion alike start with everything shown.
 */
function useScrollAway() {
    const narrow = useMedia("(max-width: 599px)");
    const main = useStore((s) => `${s.device.place}:${s.page ? s.page.type : ""}`);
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
            // 1, 2, 3: the places (step4-6.md section 2).
            if (action.startsWith("place:")) {
                e.preventDefault();
                s.setPlace(action.slice(6));
                return;
            }
            const onCalendar = s.device.place === "plan" && !s.page;
            // Next and previous move the calendar only where it is shown.
            if (!onCalendar && (action === "next" || action === "prev")) return;
            // D, X, W, M and T go to Plannen first.
            if (!onCalendar && (action.startsWith("view:") || action === "today")) s.setPlace("plan");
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

    // Back (the mouse's back button or Alt+Left, no panel open): out of a page inside a place, or,
    // in Plannen, after a day clicked in the week or month (as Google Calendar).
    useEffect(() => {
        const goBack = () => {
            const s = useStore.getState();
            if (s.panel) return false;
            if (s.page) {
                s.closePage();
                return true;
            }
            // Under 900 px an open Te plannen sheet folds first, as on the phone.
            if (s.device.place === "plan" && window.innerWidth < 900 && s.device.dockOpen && !s.monthOpen) {
                s.setDevice({ dockOpen: false });
                return true;
            }
            if (s.device.place === "plan" && s.backTo) {
                s.back();
                return true;
            }
            return false;
        };
        const onMouse = (e) => {
            if (e.button === 3 && goBack()) e.preventDefault();
        };
        const onKey = (e) => {
            if (e.altKey && e.key === "ArrowLeft" && goBack()) e.preventDefault();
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
            <h2 className="period ellipsis" aria-live="polite">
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
            </h2>
            {/* Naar vandaag only while today is out of view (Wim, 2026-12-15), after the period so the arrows and
                the title never move: an icon button, as "Vandaag" is a place now (step4-6.md section 3).
                On a phone it floats at the bottom instead (TodayFab). */}
            {!phone && !shown && (
                <IconButton
                    label={t("view.toToday")}
                    className="icon-btn today-btn"
                    onClick={() => setAnchor(new Date())}
                >
                    <CalendarToday20Regular />
                </IconButton>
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
 * Naar vandaag on a phone-width window (Wim, 2026-12-15, as the phone app's small button beside "+"):
 * an icon button floating at the bottom right of the calendar, only while today is out of view.
 */
function TodayFab() {
    const t = useT();
    const shown = useTodayShown();
    const { setAnchor } = useStore.getState();
    if (shown) return null;
    return (
        <IconButton
            label={t("view.toToday")}
            className="btn today-fab"
            onClick={() => setAnchor(new Date())}
        >
            <CalendarToday20Regular />
        </IconButton>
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

/**
 * The top bar of every place (step4-6.md section 2): Back and the page's title inside a place, else
 * the place's title; the place's own action (Overzicht: its period); then the timer chip, search,
 * "+", refresh, the mini window (Windows) and Instellingen.
 */
function TopBar() {
    const t = useT();
    const { openPanel, refreshNow, platform } = useStore.getState();
    const google = useStore((s) => s.accounts.google.connected);
    const phone = useMedia("(max-width: 599px)");
    const place = useStore((s) => s.device.place);
    const page = useStore((s) => (s.page && s.page.place === s.device.place ? s.page : null));
    const project = useStore((s) => (page && page.type === "project" ? s.settings.projects.find((p) => p.id === page.id) : null));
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
    const title = project ? project.name : t(pageTitleKey(place, page));
    return (
        <header
            className={`topbar${away ? " away" : ""}`}
            data-scroll-away=""
            onFocus={() => useStore.getState().setScrolledAway(false)}
        >
            {page ? (
                <IconButton label={t("common.back")} onClick={() => useStore.getState().closePage()}>
                    <ArrowLeft20Regular />
                </IconButton>
            ) : (
                <span className="brand" aria-hidden="true">
                    <BrandMark />
                </span>
            )}
            <h1 className="place-title ellipsis">{title}</h1>
            {place === "overview" && !page && (
                <span className="top-action hide-phone">
                    <OverviewPeriod />
                </span>
            )}
            <span className="grow top-grow" />
            <TimerChip />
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
                label={t("settings.title")}
                className="icon-btn"
                onClick={() => openPanel({ type: "settings" })}
            >
                <Settings20Regular />
            </IconButton>
        </header>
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

/** Google is needed first: the sign-in card instead of the places. */
function SignIn() {
    const t = useT();
    const signIn = useStore((s) => s.signIn);
    const signingIn = useStore((s) => s.signingIn);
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

/**
 * The navigation and the place shown (step4-6.md sections 2–5): a rail on the left (a bar at the
 * bottom under 600 px), then Vandaag, Plannen (the calendar with Te plannen) or Overzicht, or the
 * page open in the place (Alle taken / routines / registraties, a project).
 */
function Main() {
    const t = useT();
    const wide = useMedia("(min-width: 900px)");
    const phone = useMedia("(max-width: 599px)");
    const google = useStore((s) => s.accounts.google.connected);
    const place = useStore((s) => s.device.place);
    const page = useStore((s) => (s.page && s.page.place === s.device.place ? s.page : null));
    let body;
    // Plannen needs Google; Vandaag and Overzicht show what the other accounts give.
    if (!google && place === "plan" && !page) body = <SignIn />;
    else if (page && page.type === "all")
        body = (
            <main className="main-board place-page" id="main-pane" aria-label={t(`all.${page.which}`)}>
                <AllPage which={page.which} />
            </main>
        );
    else if (page && page.type === "project")
        body = (
            <main className="place-page" id="main-pane" aria-label={t("project.page")}>
                <ProjectPlace id={page.id} tab={page.tab} />
            </main>
        );
    else if (place === "today")
        body = (
            <main className="place-page" id="main-pane" aria-label={t("nav.today")}>
                <TodayPlace />
            </main>
        );
    else if (place === "overview")
        body = (
            <main className="place-page" id="main-pane" aria-label={t("nav.overview")}>
                {phone && (
                    <div className="ov-phone-period">
                        <OverviewPeriod />
                    </div>
                )}
                <OverviewPlace />
            </main>
        );
    else
        body = (
            <div className="main" id="main-pane">
                <main className="cal-wrap" aria-label={t("cal.label")}>
                    <CalendarHead />
                    {phone && <ViewRow />}
                    <Calendar />
                    {phone && <TodayFab />}
                </main>
                <PlanPanel sheet={!wide} />
            </div>
        );
    return (
        <div className={`places${phone ? " with-bar" : ""}`}>
            {!phone && <PlaceNav />}
            <div className="place-main">{body}</div>
            {phone && <PlaceNav bar />}
        </div>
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
    // One heading per place: everywhere, Plannen (with the calendar's own keys), Overzicht.
    const groups = shortcutGroups(LOCAL_SHORTCUTS);
    return (
        <Dialog
            title={t("shortcuts.title")}
            onClose={onClose}
            labelledBy="help-title"
        >
            <h2 id="help-title">{t("shortcuts.title")}</h2>
            {groups.map((g) => (
                <section key={g.place} className="shortcut-group" aria-labelledby={`keys-${g.place}`}>
                    <h3 id={`keys-${g.place}`}>{t(g.place === "all" ? "shortcuts.everywhere" : `nav.${g.place}`)}</h3>
                    <dl className="shortcut-list">
                        {g.rows.map(([keys, label]) => (
                            <div key={label} className="row">
                                <dt>
                                    <kbd>{keys}</kbd>
                                </dt>
                                <dd className="grow">{t(label)}</dd>
                            </div>
                        ))}
                    </dl>
                </section>
            ))}
            <div className="acts">
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.close")}
                </button>
            </div>
        </Dialog>
    );
}

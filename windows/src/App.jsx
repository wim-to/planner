// The shell: the top bar, the four places Kalender, Taken, Routines and Tijd in a rail on the left
// (a bar at the bottom on a phone-width window), "+" with the running timer at the bottom right,
// and on Kalender the side panel with the projects as chips and the one list of tasks and routines
// (pc-shell, 2026-12-16, as the phone). Panels, keyboard shortcuts, settings and the first-run
// setup. Forms open in the side panel (Panels.jsx).
import { initialOf, sizedPhoto } from "./lib/profile.js";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
    Add20Regular,
    ArrowClockwise20Regular,
    ArrowRepeatAll20Filled,
    ArrowRepeatAll20Regular,
    CalendarLtr20Filled,
    CalendarLtr20Regular,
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
import { parseYMD, periodTitle } from "./lib/dates.js";
import { SHORTCUTS, shortcutFor } from "./lib/commands.js";
import { ONBOARDING_KEY, currentStep } from "./lib/onboarding.js";
import { backAllowed } from "./lib/dayOpen.js";
import { intlLocale, resolveLang } from "./i18n.js";
import {
    BrandMark,
    Confirm,
    Dialog,
    IconButton,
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
import { PHONE, currentStage, stageIn } from "./lib/calendarStage.js";
import { useStage } from "./components/Stages.jsx";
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
        const stage = currentStage(s.device.view, s.settings.view);
        const d = plusDay(stage, s.device.anchor, s.monthShown);
        if (d !== ymd(new Date())) day = d;
    }
    s.openPanel(day ? { type: "new", day } : { type: "new" });
}
import { closeTopLayer } from "./lib/layers.js";
import { arrowsMoveCalendar } from "./lib/uiHelpers.js";
import { isDragging } from "./dnd.js";
import { gestureRunning } from "./lib/pointerGesture.js";
import { MAX_BYTES, findLink, isIcsName } from "./lib/calendarImport.js";
import { calendarChanged, drawerChanged, drawerTests, filterHidden } from "./lib/drawerFilter.js";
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
 * Narrow window (under 600 px): the top bar and the header rows of Taken,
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

/** Escape with nothing else open: the week over the whole calendar closes to the month (Wim, 2026-12-28). */
function closeWeek() {
    const s = useStore.getState();
    const el = document.activeElement;
    const typing = !!el && (el.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(el.tagName));
    if (typing || s.panel || s.device.main !== "calendar" || window.innerWidth < PHONE || stageIn(s, window.innerWidth) !== "week") return false;
    s.setView("month");
    return true;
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
            if (e.key !== "Escape" || isDragging() || gestureRunning() || !(closeTopLayer() || closeWeek())) return;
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
            if (action.startsWith("view:")) s.setView(action.slice(5));
            else if (action === "today") s.setAnchor(new Date());
            else if (action === "next" || action === "prev")
                s.step(action === "next" ? 1 : -1);
            else if (action === "new") openNew(s);
            else if (action === "help") helpOpen();
        };
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    }, []);

    // Back after a clicked day moved the calendar on (Wim, 2026-12-17, as on the phone):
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
    // The month on screen, or of the chosen day; the dates of the week are above its days.
    const day = useStore((s) => s.monthShown || s.device.anchor);
    const { setAnchor, step } = useStore.getState();
    const short = useMedia("(max-width: 1299px)");
    const title = periodTitle("month", parseYMD(day), [], locale, short);
    const phone = useMedia("(max-width: 599px)");
    return (
        <>
            {/* Vandaag first, as up to 1.53.3 (a phone-width window has an icon at the right). */}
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
                onClick={() => step(-1)}
            >
                <ChevronLeft20Regular />
            </IconButton>
            <IconButton
                label={t("view.next")}
                onClick={() => step(1)}
            >
                <ChevronRight20Regular />
            </IconButton>
            <h1 className="period ellipsis" aria-live="polite">
                {title}
            </h1>
        </>
    );
}

/** On a phone-width window: whether today is the day of the list or the hours, with its week in sight in the month. */
function useTodayShown() {
    const stage = useStage();
    const anchor = useStore((s) => s.device.anchor);
    const now = useStore((s) => s.now);
    const monthToday = useStore((s) => s.monthToday);
    return anchor === ymd(new Date(now)) && (stage === "week" || monthToday !== false);
}

/**
 * Vandaag in a phone-width window's toolbar (as the phone): always in its place, only dimmed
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

/** The calendar's own toolbar, inside its frame: the arrows, the month, Vandaag and the calendar's filter. */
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
    const loading = useStore((s) => s.loadingEvents);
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
            {phone && <TodayButton />}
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
    const { setDock } = useStore.getState();
    const changed = useStore((s) => {
        const ids = s.calendars.map((c) => c.id);
        return drawerChanged(s.settings, ids, filterHidden(s.device.calFilter, s.settings, ids));
    });
    const toggle = () => setDock(!open);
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
    const drawer = useMemo(() => {
        const hidden = filterHidden(calFilter, settings, calendars.map((c) => c.id));
        return drawerTests(hidden, settings.projects, tasksMap, sourceId, (r) => routineProject(r, settings.projects)?.id || null);
    }, [calFilter, settings, calendars, tasksMap]);
    return (
        <div className="pane" aria-label={t("side.label")}>
            <ProjectChips />
            <TaskList drawer={drawer} />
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

/** Under the calendar on a narrow window: the same as a sheet, folded to its head or half open. */
function Dock() {
    const t = useT();
    const open = useStore((s) => s.device.dockOpen);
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

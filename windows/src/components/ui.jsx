import { createContext, useContext, useEffect, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import {
    ArrowLeft20Regular,
    CalendarLtr16Regular,
    ChevronDown16Regular,
    ChevronUp16Regular,
    Checkmark16Filled,
    Cloud16Regular,
    Dismiss20Regular,
} from "@fluentui/react-icons";
import { useStore } from "../store/useStore.js";
import { intlLocale, translate } from "../i18n.js";
import { CALENDAR_COLORS, GOOGLE_COLORS } from "../lib/settings.js";
import {
    clockText,
    clockTyped,
    datePlaceholder,
    dayText,
    dayTyped,
    formatTime,
    parseClock,
    parseDay,
    stepClock,
} from "../lib/format.js";
import { leaveField, pushLayer } from "../lib/layers.js";
import { radioStep, readableOn, tabWrap } from "../lib/uiHelpers.js";
import { isDay } from "../lib/planFields.js";
import { showsAsLinks, splitLinks } from "../lib/links.js";
import { FOLD_LISTS } from "../lib/fold.js";

export function useT() {
    const lang = useStore((s) => s.settings.lang);
    return (key, vars) => translate(lang, key, vars);
}

/**
 * Fields that belong to the field above them (a status field's values, an extra field's default):
 * indented so they read as part of it, as on Android (`Nested`). nested.rule.test.js checks the
 * project panel.
 */
export function Nested({ children }) {
    return <div className="nested">{children}</div>;
}

/** The page's locale. A component that shows dates or times calls this, so it also redraws when the date or time format changes. */
export function useLocale() {
    useStore((s) => s.settings.timeFormat);
    useStore((s) => s.settings.dateFormat);
    return intlLocale(useStore((s) => s.settings.lang));
}

export function IconButton({ label, children, ...rest }) {
    return (
        <button
            type="button"
            className="icon-btn"
            aria-label={label}
            title={label}
            {...rest}
        >
            {children}
        </button>
    );
}

/**
 * How a required field is marked, the same everywhere (Wim, 2026-12-06; Material 3 text fields): an
 * asterisk after the field's name, read out as "verplicht". required.rule.test.js keeps forms from
 * marking it any other way.
 */
/**
 * The heading of a group that folds (a project of Taken or Tijd, a category of Routines): a tap
 * folds it shut or open, kept on this device per list (lib/fold.js). [list] is tasks, routines or
 * time; [children] is what the heading shows (colour square, name, total), the chevron comes last.
 */
/** Folding is for the phone-width window only: on the desktop every group and summary stays open (Wim, 2026-12-16). */
export const FOLD_MEDIA = "(max-width: 599px)";

export function useFolded(list, key) {
    const narrow = useMedia(FOLD_MEDIA);
    const stored = useStore((s) => (s.device[FOLD_LISTS[list]] || []).includes(key));
    return narrow && stored;
}

export function FoldHeading({ list, foldKey, shut, className = "", children }) {
    const t = useT();
    const narrow = useMedia(FOLD_MEDIA);
    if (!narrow) {
        return (
            <h3 className={className}>
                <span className="fold static">{children}</span>
            </h3>
        );
    }
    return (
        <h3 className={className}>
            <button
                type="button"
                className="fold"
                aria-expanded={!shut}
                title={t(shut ? "common.expand" : "common.collapse")}
                onClick={() => useStore.getState().setFolded(list, foldKey, !shut)}
            >
                {children}
                {shut ? <ChevronDown16Regular aria-hidden="true" /> : <ChevronUp16Regular aria-hidden="true" />}
            </button>
        </h3>
    );
}

export function RequiredMark() {
    const t = useT();
    return (
        <span className="req">
            <span aria-hidden="true">*</span>
            <span className="sr-only">{t("extra.requiredMark")}</span>
        </span>
    );
}

export function Field({ label, children, place, hint, icon = null, labelId = null, required = false }) {
    // With `labelId` the name is a heading of its own (a dropdown with checkboxes inside can't sit in a <label>).
    const Box = labelId ? "div" : "label";
    return (
        <Box className="field">
            <span className="row" id={labelId || undefined}>
                {icon && (
                    <span className="field-icon" aria-hidden="true">
                        {icon}
                    </span>
                )}
                {label}
                {required && <RequiredMark />}
                {place}
            </span>
            {children}
            {hint && <small className="field-hint">{hint}</small>}
        </Box>
    );
}

/**
 * A long text (an event's description, a task's notes) whose web addresses can be clicked. With an
 * address in it, the text shows as it is with the addresses as links; a click on the text outside a
 * link (or Enter) edits it, and leaving the field shows it again. Without one it is a plain textarea.
 * `readOnly` only shows it.
 */
export function LinkTextArea({ value, onChange, rows, label, readOnly = false }) {
    const [editing, setEditing] = useState(false);
    const [focusNext, setFocusNext] = useState(false);
    const parts = splitLinks(value);
    const showing = showsAsLinks(value, { readOnly, typing: editing });
    if (showing) {
        const edit = () => {
            if (readOnly) return;
            setEditing(true);
            setFocusNext(true);
        };
        return (
            <div
                className="input link-text"
                role={readOnly ? undefined : "textbox"}
                aria-label={label}
                aria-multiline={readOnly ? undefined : true}
                aria-readonly={readOnly || undefined}
                tabIndex={readOnly ? undefined : 0}
                onClick={(e) => {
                    // A click on a link opens it; anywhere else on the text edits it.
                    if (e.target.closest("a")) return;
                    e.preventDefault();
                    edit();
                }}
                onKeyDown={(e) => {
                    if (e.key === "Enter" && e.target === e.currentTarget) {
                        e.preventDefault();
                        edit();
                    }
                }}
            >
                {parts.map((p, i) =>
                    p.url ? (
                        <a
                            key={i}
                            href={p.url}
                            onClick={(e) => {
                                e.preventDefault();
                                e.stopPropagation();
                                useStore.getState().platform?.openExternal(p.url);
                            }}
                        >
                            {p.text}
                        </a>
                    ) : (
                        <span key={i}>{p.text}</span>
                    ),
                )}
            </div>
        );
    }
    return (
        <textarea
            className="input"
            rows={rows}
            aria-label={label}
            value={value}
            autoFocus={focusNext}
            onFocus={(e) => {
                // Typed in from here on: an address that appears must not swap the field for the link view.
                setEditing(true);
                if (!focusNext) return;
                setFocusNext(false);
                const end = e.target.value.length;
                e.target.setSelectionRange(end, end);
            }}
            onBlur={() => setEditing(false)}
            onChange={(e) => onChange(e.target.value)}
        />
    );
}

/**
 * The title of an item, edited in place as the panel's heading (an event, a task, a new item; Wim,
 * 2026-12-05: the same on every panel and on the phone). `placeholder` names it while it is empty.
 */
export function TitleInput({ value, onChange, label, placeholder, readOnly = false, disabled = false, autoFocus = false, required = false, inputRef, onBlur, onKeyDown }) {
    // A long title wraps over more lines instead of being cut off (audit 2026-12-14); it stays one
    // value: Enter does what it does in a text field (save the form) and pasted line breaks become spaces.
    const own = useRef(null);
    const setRef = (el) => {
        own.current = el;
        if (typeof inputRef === "function") inputRef(el);
        else if (inputRef) inputRef.current = el;
    };
    useLayoutEffect(() => {
        const el = own.current;
        if (!el) return;
        el.style.height = "auto";
        el.style.height = `${el.scrollHeight + (el.offsetHeight - el.clientHeight)}px`;
    });
    return (
        <textarea
            ref={setRef}
            rows={1}
            onBlur={onBlur}
            onKeyDown={(e) => {
                if (onKeyDown) onKeyDown(e);
                if (e.key !== "Enter" || e.defaultPrevented || e.nativeEvent.isComposing) return;
                e.preventDefault();
                const form = e.currentTarget.form;
                const submit = form && (form.querySelector('[type="submit"]') || (form.id && document.querySelector(`[type="submit"][form="${form.id}"]`)));
                if (submit && !submit.disabled) form.requestSubmit(submit);
            }}
            className="title-edit"
            required={required}
            aria-label={label}
            aria-required={required || undefined}
            placeholder={required && placeholder ? `${placeholder} *` : placeholder}
            value={value}
            readOnly={readOnly}
            disabled={disabled}
            autoFocus={autoFocus}
            onChange={(e) => onChange(e.target.value.replace(/\r?\n/g, " "))}
        />
    );
}

/** One choice out of a few. One tab stop; the arrow keys, Home and End move the choice, as in any radio group. */
export function Segmented({ label, value, options, onChange }) {
    const ref = useRef(null);
    const current = options.findIndex(([v]) => v === value);
    const onKeyDown = (e) => {
        const next = radioStep(e.key, current, options.length);
        if (next === -1) return;
        e.preventDefault();
        e.stopPropagation();
        onChange(options[next][0]);
        ref.current.querySelectorAll('[role="radio"]')[next]?.focus();
    };
    return (
        <div
            className="seg"
            role="radiogroup"
            aria-label={label}
            ref={ref}
            onKeyDown={onKeyDown}
        >
            {options.map(([v, l, icon], i) => (
                <button
                    key={String(v)}
                    type="button"
                    role="radio"
                    aria-label={icon ? l : undefined}
                    title={icon ? l : undefined}
                    aria-checked={value === v}
                    tabIndex={i === Math.max(0, current) ? 0 : -1}
                    onClick={() => onChange(v)}
                >
                    {icon || l}
                </button>
            ))}
        </div>
    );
}

/** While `active`, this component is the topmost layer: Escape calls `close` (and nothing under it). */
export function useLayer(close, active = true) {
    const ref = useRef(close);
    useEffect(() => {
        ref.current = close;
    });
    useEffect(
        () => (active ? pushLayer(() => ref.current()) : undefined),
        [active],
    );
}

/**
 * With `on`, the element of the returned ref (a panel's Planning card) scrolls into view once and its
 * first field gets the focus: how the calendar button (Inplannen) opens a task or a routine.
 */
export function useFocusPlan(on) {
    const ref = useRef(null);
    useEffect(() => {
        if (!on || !ref.current) return;
        const el = ref.current;
        el.scrollIntoView({ block: "start" });
        const field = el.querySelector("input, select, button");
        if (field) field.focus({ preventScroll: true });
    }, [on]);
    return ref;
}

/** Runs one action at a time: `[busy, run]`. A second click while the first is still pending does nothing. */
export function useBusy() {
    const [busy, setBusy] = useState(false);
    const pending = useRef(false);
    const live = useRef(true);
    useEffect(() => {
        live.current = true;
        return () => {
            live.current = false;
        };
    }, []);
    const run = async (fn) => {
        if (pending.current) return undefined;
        pending.current = true;
        setBusy(true);
        try {
            return await fn();
        } finally {
            pending.current = false;
            if (live.current) setBusy(false);
        }
    };
    return [busy, run];
}

/** A small turning ring for "busy"; decorative, the text next to it (or an sr-only one) says what is busy. */
export function Spinner() {
    return <span className="spinner" aria-hidden="true" />;
}

const FOCUSABLE = 'button, input, select, textarea, a[href], [tabindex="0"]';
const focusables = (el) =>
    [...el.querySelectorAll(FOCUSABLE)].filter(
        (x) => !x.disabled && x.getClientRects().length > 0,
    );

/** Keeps Tab inside `el` (a modal layer). */
function trapTab(e, el) {
    if (e.key !== "Tab") return;
    const to = tabWrap(focusables(el), document.activeElement, e.shiftKey);
    if (!to) return;
    e.preventDefault();
    to.focus();
}

const glyphs = {
    google: (
        <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
            <rect
                x="1.5"
                y="2.5"
                width="13"
                height="12"
                rx="2"
                fill="none"
                stroke="currentColor"
            />
            <path d="M1.5 6h13M5 1v3M11 1v3" stroke="currentColor" />
            <text
                x="8"
                y="13"
                textAnchor="middle"
                fontSize="6"
                fontWeight="700"
                fill="currentColor"
            >
                31
            </text>
        </svg>
    ),
    notion: (
        <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
            <rect
                x="2"
                y="1.5"
                width="12"
                height="13"
                rx="2"
                fill="none"
                stroke="currentColor"
            />
            <path
                d="M5.5 11.5v-7l5 7v-7"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.3"
                strokeLinejoin="round"
            />
        </svg>
    ),
    clickup: (
        <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
            <path
                d="M2.5 11.5c3.5 3.2 7.5 3.2 11 0M3.5 7.5 8 3.5l4.5 4"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.5"
                strokeLinecap="round"
                strokeLinejoin="round"
            />
        </svg>
    ),
    gtasks: (
        <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
            <circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" />
            <path
                d="M5.3 8.2 7.2 10l3.5-3.8"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.4"
                strokeLinecap="round"
                strokeLinejoin="round"
            />
        </svg>
    ),
    toggl: (
        <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
            <path
                d="M5 4.2a5 5 0 1 0 6 0M8 2v6"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.5"
                strokeLinecap="round"
            />
        </svg>
    ),
};
export function PlaceIcon({ place }) {
    const t = useT();
    const name = t(`place.${place}`);
    return (
        <span className="place" role="img" aria-label={name} title={name}>
            {place === "planner" ? (
                <Cloud16Regular aria-hidden="true" />
            ) : (
                glyphs[place]
            )}
        </span>
    );
}

/**
 * The one line under an item's title that says which project it belongs to and where it is kept
 * (docs/ui-rules.md): the project's square and name, then the service's icon. The same on a task,
 * a time entry and a Toggl entry, and on the phone (`ProjectLine` in Common.kt).
 */
export function ProjectLine({ project, place }) {
    return (
        <div className="row muted small project-line">
            <span
                className="sq"
                style={{ "--c": project ? project.color : undefined }}
                aria-hidden="true"
            />
            <span className="ellipsis">{project ? project.name : ""}</span>
            {place && <PlaceIcon place={place} />}
        </div>
    );
}

const PanelFoot = createContext(null);

/**
 * The one side panel every panel uses (event, task, time entry, "+", Tonen, Zoeken, the stop form,
 * Settings and its pickers): the same width and place, the same header (title, Sluiten on the
 * right), the body with the same spacing, and the actions in the footer (PanelActions). Every form
 * lives in one, never in a pop-up (pop-ups are only for yes / no / OK). Escape closes it. The focus
 * moves into it when it opens (with [autoFocus] to its first field) and goes back when it closes.
 * Where it covers the page (under 900 px, the mini timer) it is modal and keeps Tab inside.
 */
export function SidePanel({
    title,
    onClose,
    children,
    className = "",
    autoFocus = false,
    onBack = null,
    backLabel = "",
    closeLabel = null,
    savesTyped = false,
}) {
    const t = useT();
    const ref = useRef(null);
    const [foot, setFoot] = useState(null);
    const covers = useMedia("(max-width: 899px)");
    const mini = useStore((s) => s.mini);
    const modal = covers || mini;
    const modalRef = useRef(modal);
    useEffect(() => {
        modalRef.current = modal;
    });
    // What had the focus before the panel was there (read before a field inside takes it).
    const [opener] = useState(() =>
        typeof document === "undefined" ? null : document.activeElement,
    );
    // Closed by hand (the cross, Escape): a form with unsaved changes asks first (lib/leaveGuard.js).
    const closeByHand = () => useStore.getState().leavePanel(onClose);
    // Inside a page of the panel (Settings), Escape and the arrow go back to its list first.
    useLayer(() => {
        if (savesTyped) leaveField(ref.current, document.activeElement);
        (onBack || closeByHand)();
    });
    const paged = !!onBack;
    const wasPaged = useRef(paged);
    useEffect(() => {
        if (wasPaged.current === paged) return;
        wasPaged.current = paged;
        const el = ref.current;
        const body = el.querySelector(".panel-body");
        if (body) body.scrollTop = 0;
        if (paged) el.querySelector(".panel-back")?.focus();
    }, [paged]);
    useEffect(() => {
        const el = ref.current;
        if (!el.contains(document.activeElement)) {
            const first = autoFocus
                ? el.querySelector(
                      ".panel-body input, .panel-body select, .panel-body textarea",
                  )
                : null;
            (first || el).focus();
        }
        const onKey = (e) => modalRef.current && trapTab(e, el);
        el.addEventListener("keydown", onKey);
        return () => {
            el.removeEventListener("keydown", onKey);
            if (opener && opener.focus && document.body.contains(opener))
                opener.focus();
        };
    }, [autoFocus, opener]);
    return (
        <aside
            className={`panel ${className}`}
            role="dialog"
            aria-modal={modal || undefined}
            aria-label={title}
            tabIndex={-1}
            ref={ref}
        >
            <div className={`panel-head${onBack ? " paged" : ""}`}>
                {onBack && (
                    <IconButton
                        label={t("common.backTo", { name: backLabel })}
                        className="icon-btn panel-back"
                        onClick={onBack}
                    >
                        <ArrowLeft20Regular />
                    </IconButton>
                )}
                <h2 className="ellipsis">{title}</h2>
                <IconButton
                    label={closeLabel || t("common.close")}
                    onClick={closeByHand}
                >
                    <Dismiss20Regular />
                </IconButton>
            </div>
            <div className="panel-body">
                <PanelFoot.Provider value={foot}>{children}</PanelFoot.Provider>
            </div>
            <div className="panel-foot" ref={setFoot} />
        </aside>
    );
}

/**
 * Registers the open panel's "unsaved changes" check (`isDirty`, read when the panel is left): its
 * cross, Escape or another panel then asks "Wijzigingen weggooien?" first (lib/leaveGuard.js).
 */
export function useLeaveGuard(isDirty) {
    const ref = useRef(isDirty);
    ref.current = isDirty;
    useEffect(() => useStore.getState().setLeaveGuard(() => ref.current()), []);
}

/** A form in a panel that stays as it was filled in while another one is shown: then it and its actions are hidden. */
export function KeptForm({ shown, children }) {
    const foot = useContext(PanelFoot);
    return (
        <PanelFoot.Provider value={shown ? foot : null}>
            <div className="panel-contents" style={shown ? undefined : { display: "none" }}>
                {children}
            </div>
        </PanelFoot.Provider>
    );
}

/**
 * A panel's actions, always in its footer and in the same order on one row: the primary action
 * first, the secondary ones next to it, then at the far end [more] (the "⋯" menu and icon actions)
 * and [danger] (delete, discard). A form's submit button names its form (`form="…"`), as the footer
 * is outside it.
 */
export function PanelActions({ children, more = null, danger = null }) {
    const node = useContext(PanelFoot);
    if (!node) return null;
    return createPortal(
        <>
            <span className="panel-main">{children}</span>
            {(more || danger) && (
                <span className="panel-end">
                    {more}
                    {danger}
                </span>
            )}
        </>,
        node,
    );
}

/**
 * What a date or time field shows while it is typed in: the text, and the value it stands for.
 * A complete entry is reported at once; a short one (4/12, 930) when the field is left or Enter is
 * pressed; anything else falls back to the last value. `show` writes a value, `read` reads text
 * ('' for empty, null for not a value), `complete` says whether the text can be reported while typing.
 */
function useTyped(value, onChange, show, read, complete) {
    const [text, setText] = useState(show(value));
    const focused = useRef(false);
    const justFocused = useRef(false);
    // The field that was entered and not typed in yet.
    const fresh = useRef(null);
    const shown = show(value);
    // `left` counts the times the field was left: the text then goes back to what the form really
    // holds, also when the form did not take what was typed (an emptied field it has no use for).
    const [left, setLeft] = useState(0);
    useEffect(() => {
        if (!focused.current || fresh.current) setText(shown);
    }, [shown, left]);
    // The start typed before it moved the end: the end just entered shows its new time, and typing
    // still replaces all of it ("9", Tab, "11" gave a wrong end, audit 2026-12-23).
    useLayoutEffect(() => {
        if (fresh.current && fresh.current === document.activeElement) fresh.current.select();
    }, [text]);
    const report = (v) => {
        if (v !== null && v !== (value || "")) onChange(v);
        return v;
    };
    return {
        text,
        setText,
        /** Entering the field selects what it holds, so typing a new date or time replaces it (AI testers, 2026-12-19). */
        onFocus: (e) => {
            focused.current = true;
            justFocused.current = true;
            fresh.current = e?.target || null;
            e?.target?.select?.();
        },
        /** The click that focused the field would put the caret back in the text: keep the selection. */
        onMouseUp: (e) => {
            if (justFocused.current) e.preventDefault();
            justFocused.current = false;
        },
        type: (raw) => {
            fresh.current = null;
            setText(raw);
            if (complete(raw)) report(read(raw));
        },
        /** Leaving the field or Enter: take what was typed, then show it the way Planner writes it. */
        settle: (leaving) => {
            if (leaving) {
                focused.current = false;
                fresh.current = null;
                setLeft((n) => n + 1);
            }
            const v = report(read(text));
            setText(show(v === null ? value : v));
        },
    };
}

/**
 * A date field in Planner's own date format (Settings, Date format), whatever Windows or the
 * browser use: typed in that order, or picked from the calendar behind the button.
 */
export function DateInput({
    value,
    onChange,
    className = "input",
    min,
    max,
    style,
    disabled,
    ...rest
}) {
    const t = useT();
    const fmt = useStore((s) => s.settings.dateFormat);
    const picker = useRef(null);
    // Empty, the field says "Geen" in the placeholder colour (docs/ui-rules.md); while typing, the format.
    const [focused, setFocused] = useState(false);
    const typed = useTyped(
        value,
        onChange,
        (day) => dayText(day, fmt),
        (raw) => parseDay(raw, fmt),
        (raw) => dayTyped(raw, fmt),
    );
    const open = () => {
        const el = picker.current;
        if (!el) return;
        if (typeof el.showPicker === "function") el.showPicker();
        else el.focus();
    };
    return (
        <span className="date-input" style={style}>
            <input
                {...rest}
                className={className}
                type="text"
                autoComplete="off"
                placeholder={focused ? datePlaceholder(fmt) : rest.placeholder || t("common.none")}
                size={12}
                disabled={disabled}
                value={typed.text}
                onFocus={(e) => {
                    setFocused(true);
                    typed.onFocus(e);
                }}
                onMouseUp={typed.onMouseUp}
                onChange={(e) => typed.type(e.target.value)}
                onKeyDown={(e) => e.key === "Enter" && typed.settle(false)}
                onBlur={(e) => {
                    setFocused(false);
                    typed.settle(true);
                    if (rest.onBlur) rest.onBlur(e);
                }}
            />
            <button
                type="button"
                className="icon-btn date-input-btn"
                aria-label={t("date.pick")}
                title={t("date.pick")}
                disabled={disabled}
                onClick={open}
            >
                <CalendarLtr16Regular />
            </button>
            <input
                ref={picker}
                className="date-input-native"
                type="date"
                tabIndex={-1}
                aria-hidden="true"
                value={value || ""}
                min={min}
                max={max}
                // "Clear" in the browser's calendar empties the field, as emptying the text does: a value
                // is cleared in its own picker, never with a ✕ beside it (Wim, 2026-12-16).
                onChange={(e) =>
                    (isDay(e.target.value) || e.target.value === "") &&
                    e.target.value !== (value || "") &&
                    onChange(e.target.value)
                }
            />
        </span>
    );
}

/**
 * A time field in Planner's own time format (Settings, Time format): 14:05 or 02:05 PM. It reports
 * "HH:MM" ('' when emptied); the up and down arrows move it by `step` seconds, as a time field does.
 */
export function TimeInput({
    value,
    onChange,
    step = 900,
    className = "input",
    ...rest
}) {
    const fmt = useStore((s) => s.settings.timeFormat);
    const typed = useTyped(
        value,
        onChange,
        (hm) => clockText(hm, fmt),
        parseClock,
        (raw) => clockTyped(raw, fmt),
    );
    return (
        <input
            {...rest}
            className={className}
            type="text"
            autoComplete="off"
            placeholder={
                rest.placeholder || (fmt === "12h" ? "09:00 AM" : "09:00")
            }
            value={typed.text}
            onFocus={typed.onFocus}
            onMouseUp={typed.onMouseUp}
            onChange={(e) => typed.type(e.target.value)}
            onKeyDown={(e) => {
                if (e.key === "Enter") typed.settle(false);
                if (e.key !== "ArrowUp" && e.key !== "ArrowDown") return;
                const now = parseClock(typed.text) || value;
                if (!now) return;
                e.preventDefault();
                const next = stepClock(
                    now,
                    (e.key === "ArrowUp" ? 1 : -1) *
                        Math.max(1, Math.round(Number(step) / 60)),
                );
                typed.setText(clockText(next, fmt));
                if (next !== value) onChange(next);
            }}
            onBlur={(e) => {
                typed.settle(true);
                if (rest.onBlur) rest.onBlur(e);
            }}
        />
    );
}

/** A form in a side panel: the fields with the panel's spacing; its actions go in PanelActions. */
export function PanelForm({ id, onSubmit, children }) {
    return (
        <form id={id} className="panel-form" onSubmit={onSubmit}>
            {children}
        </form>
    );
}

/** A modal pop-up, only for a question with yes / no / OK (Confirm) or plain information: focus moves in, Escape closes, focus returns. */
export function Dialog({
    title,
    onClose,
    children,
    className = "",
    labelledBy,
}) {
    const ref = useRef(null);
    const closeRef = useRef(onClose);
    useEffect(() => {
        closeRef.current = onClose;
    });
    useLayer(onClose);
    useEffect(() => {
        const prev = document.activeElement;
        const el = ref.current;
        const first = el.querySelector(
            "input, select, textarea, button.primary, button",
        );
        if (first) first.focus();
        const onKey = (e) => trapTab(e, el);
        el.addEventListener("keydown", onKey);
        return () => {
            el.removeEventListener("keydown", onKey);
            if (prev && prev.focus && document.body.contains(prev))
                prev.focus();
        };
    }, []);
    return (
        <div
            className={`scrim ${className}`}
            onPointerDown={(e) =>
                e.target === e.currentTarget && closeRef.current()
            }
        >
            <div
                className="dialog"
                role="dialog"
                aria-modal="true"
                aria-label={labelledBy ? undefined : title}
                aria-labelledby={labelledBy}
                ref={ref}
            >
                {children}
            </div>
        </div>
    );
}

export function Confirm() {
    const confirm = useStore((s) => s.confirm);
    if (!confirm) return null;
    return <ConfirmDialog key={confirm.seq} confirm={confirm} />;
}

/**
 * A question (Material's basic dialog): headline, supporting text, then the answers as buttons on
 * the right with the main one last. With `pick` the answers are a radio list instead (Material's
 * dialog with a list of choices), answered with one button (`pick.confirm`, red with `pick.danger`).
 * With `check` a checkbox follows (off at first) and the answer comes as { value, check }.
 */
function ConfirmDialog({ confirm }) {
    const answer = useStore((s) => s.answer);
    const t = useT();
    const pick = confirm.pick;
    const [picked, setPicked] = useState(pick ? (pick.value ?? null) : null);
    const [checked, setChecked] = useState(false);
    const reply = (value) =>
        answer(confirm.check ? { value, check: checked } : value);
    return (
        <Dialog
            title={confirm.title}
            onClose={() => answer(null)}
            labelledBy="confirm-title"
        >
            <h2 id="confirm-title">{confirm.title}</h2>
            {confirm.body && (
                <p className="muted" style={{ margin: 0 }}>
                    {confirm.body}
                </p>
            )}
            {confirm.note && (
                <p className="small" style={{ margin: 0 }}>
                    {confirm.note}
                </p>
            )}
            {pick && (
                <div
                    className="radio-list"
                    role="radiogroup"
                    aria-labelledby="confirm-title"
                >
                    {pick.options.map((o) => (
                        <label key={String(o.value)} className="radio-row">
                            <input
                                type="radio"
                                name="confirm-pick"
                                checked={picked === o.value}
                                onChange={() => setPicked(o.value)}
                            />
                            <span>{o.label}</span>
                        </label>
                    ))}
                </div>
            )}
            {confirm.check && (
                <label className="radio-row check-row">
                    <input
                        type="checkbox"
                        checked={checked}
                        onChange={(e) => setChecked(e.target.checked)}
                    />
                    <span>{confirm.check.label}</span>
                </label>
            )}
            <div className="acts">
                {confirm.cancel && (
                    <button
                        type="button"
                        className="btn subtle"
                        onClick={() => answer(null)}
                    >
                        {typeof confirm.cancel === "string"
                            ? confirm.cancel
                            : t("common.cancel")}
                    </button>
                )}
                {pick ? (
                    <button
                        type="button"
                        className={`btn ${pick.danger ? "danger-filled" : "primary"}`}
                        disabled={picked === null}
                        onClick={() => reply(picked)}
                    >
                        {pick.confirm}
                    </button>
                ) : (
                    [...confirm.options].reverse().map((o) => (
                        <button
                            key={String(o.value)}
                            type="button"
                            className={`btn ${o.danger ? "danger-filled" : o.primary ? "primary" : ""}`}
                            onClick={() => reply(o.value)}
                        >
                            {o.label}
                        </button>
                    ))
                )}
            </div>
        </Dialog>
    );
}

export function Toasts() {
    const toasts = useStore((s) => s.toasts);
    const undoEntry = useStore((s) => s.undoEntry);
    const undo = useStore((s) => s.undo);
    const updateReady = useStore((s) => s.updateReady);
    const platform = useStore((s) => s.platform);
    const t = useT();
    return (
        <div className="toasts" role="status" aria-live="polite">
            {updateReady && (
                <div className="toast">
                    <span>{t("update.ready", { version: updateReady })}</span>
                    <button
                        type="button"
                        className="btn small primary"
                        onClick={() => platform.installUpdate()}
                    >
                        {t("update.restart")}
                    </button>
                    <IconButton
                        label={t("common.close")}
                        onClick={() => useStore.setState({ updateReady: null })}
                    >
                        <Dismiss20Regular />
                    </IconButton>
                </div>
            )}
            {toasts.map((x) => (
                <div key={x.id} className={`toast ${x.kind}`}>
                    <span>{x.text}</span>
                    {x.action && (
                        <button
                            type="button"
                            className="btn small primary"
                            onClick={() => {
                                useStore.setState((s) => ({
                                    toasts: s.toasts.filter(
                                        (y) => y.id !== x.id,
                                    ),
                                }));
                                x.action.run();
                            }}
                        >
                            {x.action.label}
                        </button>
                    )}
                    <IconButton
                        label={t("common.close")}
                        onClick={() =>
                            useStore.setState((s) => ({
                                toasts: s.toasts.filter((y) => y.id !== x.id),
                            }))
                        }
                    >
                        <Dismiss20Regular />
                    </IconButton>
                </div>
            ))}
            {undoEntry && (
                <div className="toast">
                    <span>{undoEntry.label}</span>
                    <button
                        type="button"
                        className="btn small primary"
                        onClick={undo}
                    >
                        {t("undo.action")}
                    </button>
                </div>
            )}
        </div>
    );
}

/** "2 u 05" / "2 h 05" for minutes. */
export function useDuration() {
    const t = useT();
    return (minutes) => {
        const m = Math.max(0, Math.round(minutes));
        const h = Math.floor(m / 60);
        return h
            ? t("time.hm", { h, m: String(m % 60).padStart(2, "0") })
            : t("time.m", { m });
    };
}

/** "08:00" in the user's time format. */
export const timeText = (hhmm) => fmtTime(new Date(2000, 0, 1, Number(hhmm.slice(0, 2)), Number(hhmm.slice(3, 5))));

/** A clock time in the chosen time format (Settings › Weergave). */
export function fmtTime(d) {
    return formatTime(d, useStore.getState().settings.timeFormat);
}
export function fmtDate(
    d,
    locale,
    opts = { weekday: "short", day: "numeric", month: "short" },
) {
    return d.toLocaleDateString(locale, opts);
}

/** True while the media query matches (layout breakpoints: 900 and 600 px). */
export function useMedia(query) {
    const [match, setMatch] = useState(
        () => typeof window !== "undefined" && window.matchMedia(query).matches,
    );
    useEffect(() => {
        const m = window.matchMedia(query);
        const on = () => setMatch(m.matches);
        on();
        m.addEventListener("change", on);
        return () => m.removeEventListener("change", on);
    }, [query]);
    return match;
}

/** The app icon (calendar with a pie), drawn inline so both builds have it. */
export function BrandMark({ size = 24 }) {
    return (
        <svg
            width={size}
            height={size}
            viewBox="27 27 54 54"
            aria-hidden="true"
        >
            <defs>
                <linearGradient
                    id="brand-g"
                    x1="30"
                    y1="26"
                    x2="78"
                    y2="81"
                    gradientUnits="userSpaceOnUse"
                >
                    <stop offset="0" stopColor="#62C6FF" />
                    <stop offset="0.5" stopColor="#2D7FF9" />
                    <stop offset="1" stopColor="#1F4FD1" />
                </linearGradient>
            </defs>
            <g transform="translate(54 54) scale(0.7965) translate(-54 -53)">
                <path
                    d="M37,32H38V29.5A3.5,3.5 0 0 1 45,29.5V32H63V29.5A3.5,3.5 0 0 1 70,29.5V32H71A6,6 0 0 1 77,38V74A6,6 0 0 1 71,80H37A6,6 0 0 1 31,74V38A6,6 0 0 1 37,32Z"
                    fill="url(#brand-g)"
                />
                <path
                    d="M54,57L54,42A15,15 0 0 1 64.61,67.61Z"
                    fill="#FFFFFF"
                    fillOpacity="0.35"
                />
                <path
                    d="M54,57L62.49,65.49"
                    fill="none"
                    stroke="#FFFFFF"
                    strokeWidth="5"
                    strokeLinecap="round"
                />
                <circle cx="54" cy="57" r="3.8" fill="#FFFFFF" />
            </g>
        </svg>
    );
}

/** First letter upper case (Dutch day names are lower case). */
export const capitalize = (s) =>
    s ? s.charAt(0).toUpperCase() + s.slice(1) : s;

/**
 * A colour from Google Calendar's palette, or any other colour. Shows the current colour. A
 * calendar (`calendar`) gets Google's 24 calendar colours, anything else its 11 event colours.
 * `custom` = false leaves out "Andere kleur" (an event takes only Google's colours); `fallback`
 * ({label, color}) offers no colour of its own (''), shown in the colour it then follows.
 */
export function ColorPicker({ value, onChange, label, calendar = false, custom = true, fallback = null, disabled = false, inline = false }) {
    const t = useT();
    // `inline`: the palette always shows in place, without the button (a calendar's own page).
    const [openState, setOpen] = useState(false);
    const open = inline || openState;
    const [up, setUp] = useState(false);
    const ref = useRef(null);
    const toggle = () => {
        // Open upward when the palette (about 220 px, 300 px with 24 colours) would run past the bottom of the window.
        if (!open && ref.current)
            setUp(
                ref.current.getBoundingClientRect().bottom + (calendar ? 310 : 230) >
                    window.innerHeight,
            );
        setOpen(!open);
    };
    const btn = useRef(null);
    useLayer(() => {
        setOpen(false);
        btn.current?.focus();
    }, openState && !inline);
    useEffect(() => {
        if (!openState || inline) return undefined;
        const away = (e) =>
            ref.current && !ref.current.contains(e.target) && setOpen(false);
        document.addEventListener("pointerdown", away);
        return () => document.removeEventListener("pointerdown", away);
    }, [openState, inline]);
    const current = (value || "").toLowerCase();
    return (
        <span className={inline ? "color-menu inline" : "color-menu"} ref={ref}>
            {!inline && <button
                type="button"
                ref={btn}
                className="color-pick"
                style={{ "--c": value || (fallback && fallback.color) }}
                disabled={disabled}
                aria-label={label}
                title={label}
                aria-haspopup="true"
                aria-expanded={open}
                onClick={toggle}
            />}
            {open && (
                <span
                    className={inline ? "color-pop inline" : up ? "color-pop up" : "color-pop"}
                    role="radiogroup"
                    aria-label={label}
                >
                    {(calendar ? CALENDAR_COLORS : GOOGLE_COLORS).map(([name, c]) => (
                        <button
                            key={c}
                            type="button"
                            role="radio"
                            aria-checked={current === c.toLowerCase()}
                            aria-label={t(`color.${name}`)}
                            title={t(`color.${name}`)}
                            className="color-pick"
                            style={{ "--c": c, color: readableOn(c) }}
                            onClick={() => {
                                onChange(c);
                                setOpen(false);
                                btn.current?.focus();
                            }}
                        >
                            {current === c.toLowerCase() && (
                                <Checkmark16Filled />
                            )}
                        </button>
                    ))}
                    {fallback && (
                        <button
                            type="button"
                            role="radio"
                            aria-checked={!value}
                            className="color-other"
                            onClick={() => {
                                onChange("");
                                setOpen(false);
                                btn.current?.focus();
                            }}
                        >
                            <span
                                className="color-dot"
                                style={{ "--c": fallback.color }}
                                aria-hidden="true"
                            />
                            <span>{fallback.label}</span>
                            {!value && <Checkmark16Filled />}
                        </button>
                    )}
                    {custom && (
                    <label className="color-other" title={t("color.other")}>
                        <input
                            type="color"
                            value={value}
                            aria-label={t("color.other")}
                            onChange={(e) => onChange(e.target.value)}
                        />
                        <span>{t("color.other")}</span>
                    </label>
                    )}
                </span>
            )}
        </span>
    );
}

// The one dropdown of the app (Wim, 2026-12-06: dropdowns with many options are searchable). A
// short list is the system's own select. A list with more than SEARCH_ABOVE options opens the
// same menu as a multi-select, with a search field above the options: type to narrow, arrow keys
// and Enter choose, Escape closes. Android's ChoiceField does the same (OptionsMenu).
import { useEffect, useId, useRef, useState } from "react";
import { Checkmark16Filled, ChevronDown16Regular, Search16Regular } from "@fluentui/react-icons";
import { filterOptions, flatOptions, searchable } from "../lib/optionSearch.js";
import { useLayer, useT } from "./ui.jsx";

/**
 * `options`: `[value, label]` pairs or `{ value, label, disabled }` (shown grey, not to be chosen); an entry `{ group, options }` is a
 * group (the accounts of a service). `onChange(value)` gets the value as text, as a select does.
 * `placeholder`: shown while no option is chosen, and not an option itself (an "add" list).
 * `label`: the accessible name when no visible label wraps the dropdown.
 */
export function Select({ value, onChange, options, more = null, label, placeholder, className = "input", ...rest }) {
    const flat = flatOptions(options);
    // `more`: options the list leaves out until you type, then found after `options` (a slot's or
    // event's picker: its project's tasks, the other projects' only by search; Wim, 2026-12-20).
    if (more || searchable(options)) {
        return <SearchSelect value={value} onChange={onChange} flat={flat} more={more ? flatOptions(more) : []} label={label} placeholder={placeholder} className={className} {...rest} />;
    }
    const current = value == null ? "" : String(value);
    const option = (o) => (
        <option key={o.value} value={o.value} disabled={o.disabled}>
            {o.label}
        </option>
    );
    const groups = [];
    for (const o of flat) {
        const last = groups[groups.length - 1];
        if (last && last.group === o.group) last.list.push(o);
        else groups.push({ group: o.group, list: [o] });
    }
    return (
        <select className={className} value={current} onChange={(e) => onChange(e.target.value)} aria-label={label} {...rest}>
            {placeholder != null && !flat.some((o) => o.value === current) && (
                <option value={current} disabled hidden>
                    {placeholder}
                </option>
            )}
            {groups.map((g, i) =>
                g.group == null ? (
                    g.list.map(option)
                ) : (
                    <optgroup key={`${g.group}-${i}`} label={g.group}>
                        {g.list.map(option)}
                    </optgroup>
                ),
            )}
        </select>
    );
}

function SearchSelect({ value, onChange, flat, more = [], label, placeholder, className, id, disabled, required, onBlur, ...rest }) {
    const t = useT();
    const uid = useId();
    const [open, setOpen] = useState(false);
    const [query, setQuery] = useState("");
    const [active, setActive] = useState(0);
    const box = useRef(null);
    const face = useRef(null);
    const list = useRef(null);
    const search = useRef(null);
    const current = value == null ? "" : String(value);
    const chosen = flat.find((o) => o.value === current);
    const shown = query.trim() ? filterOptions([...flat, ...more], query) : flat;
    const listId = `${uid}-list`;
    const optionId = (i) => `${uid}-o${i}`;

    const close = (refocus) => {
        setOpen(false);
        setQuery("");
        if (refocus) face.current?.focus();
    };
    const openList = () => {
        setActive(Math.max(0, flat.findIndex((o) => o.value === current)));
        setOpen(true);
    };
    const choose = (o) => {
        if (o.disabled) return;
        close(true);
        if (o.value !== current) onChange(o.value);
    };
    useLayer(() => close(true), open);
    useEffect(() => {
        if (!open) return undefined;
        // The list opens to be searched: the field takes the keys at once.
        search.current?.focus();
        const away = (e) => box.current && !box.current.contains(e.target) && close(false);
        document.addEventListener("pointerdown", away);
        return () => document.removeEventListener("pointerdown", away);
    }, [open]);
    useEffect(() => {
        if (open) list.current?.querySelector('[data-active="true"]')?.scrollIntoView?.({ block: "nearest" });
    }, [open, active, query]);

    const onSearchKey = (e) => {
        if (e.key === "ArrowDown") {
            e.preventDefault();
            setActive((i) => Math.min(i + 1, shown.length - 1));
        } else if (e.key === "ArrowUp") {
            e.preventDefault();
            setActive((i) => Math.max(i - 1, 0));
        } else if (e.key === "Home" && e.ctrlKey) {
            setActive(0);
        } else if (e.key === "End" && e.ctrlKey) {
            setActive(shown.length - 1);
        } else if (e.key === "Enter") {
            e.preventDefault();
            if (shown[active]) choose(shown[active]);
        } else if (e.key === "Tab") {
            close(false);
        }
    };

    return (
        <span
            className="multi-menu select-menu"
            ref={box}
            // Inside a field's <label>, a click in the menu must not "click" the label (that would toggle the menu).
            onClick={(e) => {
                if (e.target.closest?.(".multi-pop")) e.preventDefault();
            }}
            onBlur={(e) => {
                if (box.current && box.current.contains(e.relatedTarget)) return;
                if (open) close(false);
                if (onBlur) onBlur(e);
            }}
        >
            <button
                id={id}
                ref={face}
                type="button"
                role="combobox"
                className={`${className} multi-btn`}
                aria-haspopup="listbox"
                aria-expanded={open}
                aria-controls={open ? listId : undefined}
                aria-label={label}
                aria-required={required || undefined}
                disabled={disabled}
                onClick={() => (open ? close(false) : openList())}
                onKeyDown={(e) => {
                    if (!open && (e.key === "ArrowDown" || e.key === "ArrowUp")) {
                        e.preventDefault();
                        openList();
                    }
                }}
                {...rest}
            >
                <span className={`ellipsis grow${chosen ? "" : " muted"}`}>{chosen ? chosen.label : (placeholder ?? "")}</span>
                <ChevronDown16Regular aria-hidden="true" style={{ flex: "none" }} />
            </button>
            {required && (
                // Keeps the browser's "fill this in" check of a required select.
                <input className="select-required" tabIndex={-1} aria-hidden="true" required value={chosen ? current : ""} onChange={() => {}} onFocus={() => face.current?.focus()} />
            )}
            {open && (
                <div className="multi-pop select-pop">
                    <span className="select-search">
                        <Search16Regular aria-hidden="true" />
                        <input
                            ref={search}
                            type="text"
                            autoComplete="off"
                            role="combobox"
                            aria-expanded="true"
                            aria-autocomplete="list"
                            aria-controls={listId}
                            aria-activedescendant={shown[active] ? optionId(active) : undefined}
                            aria-label={t("common.search")}
                            placeholder={t("common.search")}
                            value={query}
                            onChange={(e) => {
                                setQuery(e.target.value);
                                setActive(0);
                            }}
                            onKeyDown={onSearchKey}
                        />
                    </span>
                    <ul id={listId} role="listbox" aria-label={label} ref={list}>
                        {shown.map((o, i) => (
                            <Row key={o.value} o={o} first={i === 0 || shown[i - 1].group !== o.group}>
                                <li
                                    id={optionId(i)}
                                    role="option"
                                    aria-selected={o.value === current}
                                    aria-disabled={o.disabled || undefined}
                                    data-active={i === active}
                                    className={`result${i === active ? " active" : ""}`}
                                    // Keeps the focus in the search field until the choice is made.
                                    onMouseDown={(e) => e.preventDefault()}
                                    onMouseEnter={() => setActive(i)}
                                    onClick={() => choose(o)}
                                >
                                    <span className="grow ellipsis">{o.label}</span>
                                    {o.value === current && <Checkmark16Filled aria-hidden="true" style={{ flex: "none" }} />}
                                </li>
                            </Row>
                        ))}
                        {shown.length === 0 && (
                            <li className="muted select-none" role="presentation">
                                {t("search.none")}
                            </li>
                        )}
                    </ul>
                </div>
            )}
        </span>
    );
}

/** An option, under its group's name when it is the first of that group. */
function Row({ o, first, children }) {
    if (o.group == null || !first) return children;
    return (
        <>
            <li role="presentation" className="select-group muted small">
                {o.group}
            </li>
            {children}
        </>
    );
}

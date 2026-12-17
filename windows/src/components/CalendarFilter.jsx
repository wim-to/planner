// The calendar's filter and the side panel's filter (Wim, 2026-12-16, as the phone's
// CalendarFilterSheet and DrawerFilterSheet): what this device leaves out stays until Clear; "Save
// as default" makes it every device's (lib/drawerFilter.js; android viewmodel/PanelFilter.kt).
import { useMemo } from "react";
import { useStore } from "../store/useStore.js";
import { PanelActions, SidePanel, useT } from "./ui.jsx";
import { calendarsByAccount } from "../lib/calendars.js";
import { routineCategories } from "../lib/routines.js";
import { catSettings } from "../lib/routineEvents.js";
import {
    calendarChanged,
    clearFilter,
    drawerChanged,
    filterHidden,
    projectKey,
    routineCategoryKey,
    sourceKey,
    taskSourceKey,
    toggle,
} from "../lib/drawerFilter.js";

/** The keys both filters leave out now, and how to change them. */
function useFilter() {
    const settings = useStore((s) => s.settings);
    const calendars = useStore((s) => s.calendars);
    const choice = useStore((s) => s.device.calFilter);
    const ids = useMemo(() => calendars.map((c) => c.id), [calendars]);
    const hidden = filterHidden(choice, settings, ids);
    const set = (key, on) => useStore.getState().setCalFilter(toggle(hidden, key, on));
    const clear = (drawer) => useStore.getState().setCalFilter(clearFilter(settings, ids, hidden, drawer));
    return { settings, calendars, ids, hidden, set, clear };
}

/** One row with a check box, a colour and a name. */
function CheckRow({ checked, onChange, color, children }) {
    return (
        <label className="check">
            <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
            {color !== undefined && <span className="sq" style={{ "--c": color }} aria-hidden="true" />}
            {children}
        </label>
    );
}

/** A group of rows; without a title (one account: the panel's title says it) just the rows. */
function Section({ title, children }) {
    return (
        <fieldset className="stack filter-section">
            {title && <legend className="section-title">{title}</legend>}
            {children}
        </fieldset>
    );
}

/** The panel's buttons in its foot: Klaar and Wissen, and apart from them "Save as default" as a quiet text button (Wim, 2026-12-17). */
function FilterFoot({ changed, onClear, onSave, onClose }) {
    const t = useT();
    const save = (
        <button type="button" className="btn subtle" disabled={!changed} onClick={onSave}>
            {t("shell.saveDefault")}
        </button>
    );
    return (
        <>
            <PanelActions more={save}>
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.done")}
                </button>
                <button type="button" className="btn" disabled={!changed} onClick={onClear}>
                    {t("filter.reset")}
                </button>
            </PanelActions>
        </>
    );
}

/**
 * The calendar's filter: every calendar of every account (they all load). A calendar left out here
 * leaves only the grid; Save as default switches it off for every device (`cal.<id>.on`).
 */
export function CalendarFilterPanel({ onClose }) {
    const t = useT();
    const { settings, calendars, ids, hidden, set, clear } = useFilter();
    const calColor = useStore((s) => s.calColor);
    const googleAccounts = useStore((s) => s.accounts.list?.google);
    const groups = calendarsByAccount(calendars, googleAccounts || [], settings.calOrder || []);
    const changed = calendarChanged(settings, ids, hidden);
    return (
        <SidePanel title={t("filter.title")} onClose={onClose}>
            {groups.map((g) => (
                <Section key={g.acct} title={groups.length > 1 ? g.name || t("service.google") : null}>
                    {g.calendars.map((c) => (
                        <CheckRow key={c.id} checked={!hidden.includes(c.id)} onChange={(on) => set(c.id, on)} color={calColor(c.id)}>
                            {c.name}
                        </CheckRow>
                    ))}
                </Section>
            ))}
            <FilterFoot
                changed={changed}
                onClear={() => clear(false)}
                onSave={() => {
                    useStore.getState().saveFilterDefault(false);
                    onClose();
                }}
                onClose={onClose}
            />
        </SidePanel>
    );
}

/**
 * The side panel's filter: its projects, task sources and routine categories, only in the side
 * panel (the grid keeps showing them). Save as default makes it every device's (`listDefaults.drawer`).
 */
export function DrawerFilterPanel({ onClose }) {
    const t = useT();
    const { settings, ids, hidden, set, clear } = useFilter();
    const routines = useStore((s) => s.routines.list);
    const sources = settings.projects.flatMap((p) => (p.sources || []).map((src) => ({ p, src })));
    const cats = useMemo(() => {
        const live = routines.filter((r) => !r.paused);
        const named = routineCategories(live, settings);
        return live.some((r) => !String(r.category || "").trim()) && named.length ? [...named, ""] : named;
    }, [routines, settings]);
    const changed = drawerChanged(settings, ids, hidden);
    return (
        <SidePanel title={t("shell.filterDrawer")} onClose={onClose}>
            {settings.projects.length > 0 && (
                <Section title={t("shell.projects")}>
                    {settings.projects.map((p) => {
                        const key = projectKey(p.id);
                        return (
                            <CheckRow key={key} checked={!hidden.includes(key)} onChange={(on) => set(key, on)} color={p.color}>
                                {p.name || t("event.untitled")}
                            </CheckRow>
                        );
                    })}
                </Section>
            )}
            {sources.length > 1 && (
                <Section title={t("shell.sources")}>
                    {sources.map(({ p, src }) => {
                        const key = sourceKey(taskSourceKey(src));
                        return (
                            <CheckRow key={`${p.id}:${key}`} checked={!hidden.includes(key)} onChange={(on) => set(key, on)} color={p.color}>
                                {src.title || p.name}
                            </CheckRow>
                        );
                    })}
                </Section>
            )}
            {cats.length > 0 && (
                <Section title={t("shell.categories")}>
                    {cats.map((cat) => {
                        const key = routineCategoryKey(cat);
                        return (
                            <CheckRow key={key} checked={!hidden.includes(key)} onChange={(on) => set(key, on)} color={catSettings(settings.routines, cat).color || null}>
                                {cat || t("routines.noCategory")}
                            </CheckRow>
                        );
                    })}
                </Section>
            )}
            <FilterFoot
                changed={changed}
                onClear={() => clear(true)}
                onSave={() => {
                    useStore.getState().saveFilterDefault(true);
                    onClose();
                }}
                onClose={onClose}
            />
        </SidePanel>
    );
}

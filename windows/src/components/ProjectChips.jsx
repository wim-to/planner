// The projects on top of the calendar's side panel (Wim, 2026-12-16, as the phone's drawer,
// android ui/tasks/ProjectChips.kt): one chip per project in its own colour, with the hours still
// to plan this week when it has a weekly goal. Dragging a chip onto the grid makes project time of
// an hour there (dnd.js, the grid's "project" drop); a click opens a new project time for it.
import { useLayoutEffect, useMemo, useRef, useState } from "react";
import { useStore } from "../store/useStore.js";
import { startDrag } from "../dnd.js";
import { useDuration, useT } from "./ui.jsx";
import { ymd } from "../lib/dates.js";
import { periodRange, timeColumns } from "../lib/timePeriod.js";
import { chipToPlan, weekGoals } from "../lib/weekGoal.js";
import { filterHidden, projectKey } from "../lib/drawerFilter.js";

/** The length of project time made by dropping a chip (android NewKinds.DEFAULT_MINUTES). */
export const CHIP_MINUTES = 60;

/** This week's goal read-out per project id (lib/weekGoal.js), from the time loaded with the calendar. */
function useWeekGoalRows() {
    const projects = useStore((s) => s.settings.projects);
    const weekStart = useStore((s) => s.settings.weekStart);
    const entries = useStore((s) => s.entries);
    const toggl = useStore((s) => s.togglEntries);
    const events = useStore((s) => s.events);
    const loaded = useStore((s) => s.loadedRange);
    // Once a minute is enough for what is left to plan.
    const minute = useStore((s) => Math.floor(s.now / 60000));
    return useMemo(() => {
        const now = new Date(minute * 60000);
        const { from, to } = periodRange({ kind: "week" }, now, weekStart);
        const minutes = Object.fromEntries(
            timeColumns({ entries: [...entries, ...toggl], projects, from, to, now })
                .columns.filter((c) => c.projectId)
                .map((c) => [c.projectId, c.minutes]),
        );
        return weekGoals({ projects, minutes, events, period: { kind: "week" }, from, to, now, loaded }).rows;
    }, [projects, weekStart, entries, toggl, events, loaded, minute]);
}

/** A new project time for `project` at the next whole hour today, as a tap on the phone's chip. */
function openSlot(project) {
    const now = new Date();
    // As the phone: the next whole hour of today (after 23:00 the day's first hour).
    const at = new Date(now.getFullYear(), now.getMonth(), now.getDate(), (now.getHours() + 1) % 24);
    useStore.getState().openPanel({
        type: "new",
        kind: "slot",
        day: ymd(at),
        start: at.getTime(),
        end: at.getTime() + CHIP_MINUTES * 60000,
        project: project.name,
    });
}

export function ProjectChips() {
    const t = useT();
    const dur = useDuration();
    const settings = useStore((s) => s.settings);
    const calendars = useStore((s) => s.calendars);
    const calFilter = useStore((s) => s.device.calFilter);
    const rows = useWeekGoalRows();
    const projects = useMemo(() => {
        const hidden = filterHidden(calFilter, settings, calendars.map((c) => c.id));
        return settings.projects.filter((p) => !hidden.includes(projectKey(p.id)));
    }, [calFilter, settings, calendars]);
    const ref = useRef(null);
    // The row fades out at an edge where more chips are hidden (no hard cut at the filter button).
    const [edges, setEdges] = useState({ start: false, end: false });
    useLayoutEffect(() => {
        const el = ref.current;
        if (!el) return undefined;
        const measure = () => {
            const start = el.scrollLeft > 1;
            const end = el.scrollLeft + el.clientWidth < el.scrollWidth - 1;
            setEdges((e) => (e.start === start && e.end === end ? e : { start, end }));
        };
        measure();
        el.addEventListener("scroll", measure, { passive: true });
        const ro = new ResizeObserver(measure);
        ro.observe(el);
        return () => {
            el.removeEventListener("scroll", measure);
            ro.disconnect();
        };
    }, [projects.length]);
    if (!projects.length) return <span className="grow" />;
    // A mouse wheel scrolls the row sideways.
    const onWheel = (e) => {
        const el = ref.current;
        if (!el || Math.abs(e.deltaX) > Math.abs(e.deltaY)) return;
        el.scrollLeft += e.deltaY;
    };
    return (
        <div
            ref={ref}
            className={`project-chips${edges.start ? " fade-start" : ""}${edges.end ? " fade-end" : ""}`}
            role="list"
            aria-label={t("shell.projects")}
            onWheel={onWheel}
        >
            {projects.map((p) => {
                const left = chipToPlan(rows[p.id]);
                const label = left != null ? `${p.name} · ${dur(left)}` : p.name;
                return (
                    <span role="listitem" key={p.id}>
                        <button
                            type="button"
                            className="project-chip"
                            style={{ "--c": p.color }}
                            title={left != null ? `${p.name}: ${t("goal.toPlan", { d: dur(left) })}` : p.name}
                            onPointerDown={(e) =>
                                startDrag(
                                    e,
                                    { type: "project", projectId: p.id, minutes: CHIP_MINUTES, color: p.color, offset: 0 },
                                    { label: p.name, source: e.currentTarget },
                                )
                            }
                            onClick={() => openSlot(p)}
                        >
                            <span className="dot" aria-hidden="true" />
                            <span className="ellipsis">{label}</span>
                        </button>
                    </span>
                );
            })}
        </div>
    );
}

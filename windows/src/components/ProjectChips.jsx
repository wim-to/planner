// The projects on top of the calendar's side panel (Wim, 2026-12-16, as the phone's drawer,
// android ui/tasks/ProjectChips.kt): one card per project in its own colour, with the hours still
// to plan this week when it has a weekly goal. Dragging a chip onto the grid makes project time of
// an hour there (dnd.js, the grid's "project" drop), which the grip on it says; a click shows only its
// tasks and routines in the list under it, a second click all of them (Wim, 2026-12-28).
import { useMemo } from "react";
import { ReOrderDotsVertical16Regular } from "@fluentui/react-icons";
import { useStore } from "../store/useStore.js";
import { startDrag } from "../dnd.js";
import { useDuration, useT } from "./ui.jsx";
import { periodRange, timeColumns } from "../lib/timePeriod.js";
import { chipToPlan, weekGoals } from "../lib/weekGoal.js";
import { filterHidden, projectKey } from "../lib/drawerFilter.js";
import { inBoth } from "../lib/loadedSpan.js";

/** The length of project time made by dropping a chip (android NewKinds.DEFAULT_MINUTES). */
export const CHIP_MINUTES = 60;

/** This week's goal read-out per project id (lib/weekGoal.js), from the time loaded with the calendar. */
function useWeekGoalRows() {
    const projects = useStore((s) => s.settings.projects);
    const weekStart = useStore((s) => s.settings.weekStart);
    const entries = useStore((s) => s.entries);
    const toggl = useStore((s) => s.togglEntries);
    const events = useStore((s) => s.events);
    const eventsLoaded = useStore((s) => s.loadedRange);
    const timeLoaded = useStore((s) => s.timeRange);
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
        return weekGoals({ projects, minutes, events, period: { kind: "week" }, from, to, now, loaded: inBoth(eventsLoaded, timeLoaded) }).rows;
    }, [projects, weekStart, entries, toggl, events, eventsLoaded, timeLoaded, minute]);
}

/** `only`: the id of the project the list is narrowed to, or null; `onOnly` changes it. */
export function ProjectChips({ only, onOnly }) {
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
    if (!projects.length) return null;
    // Desktop (Wim, 2026-12-16: "give them proper cards"): a group of small cards that wrap, as the
    // task cards under it (the project's colour on the left), never a row that runs out of view.
    return (
        <section className="bucket project-cards" aria-label={t("shell.projects")}>
            <h3>{t("shell.projects")}</h3>
            <div className="project-grid" role="list">
                {projects.map((p) => {
                    const left = chipToPlan(rows[p.id]);
                    return (
                        <span role="listitem" key={p.id}>
                            <button
                                type="button"
                                className="project-card"
                                aria-pressed={only === p.id}
                                style={{ "--c": p.color }}
                                title={left != null ? `${p.name}: ${t("goal.toPlan", { d: dur(left) })}` : p.name}
                                onPointerDown={(e) =>
                                    startDrag(
                                        e,
                                        { type: "project", projectId: p.id, minutes: CHIP_MINUTES, color: p.color, offset: 0 },
                                        { label: p.name, source: e.currentTarget },
                                    )
                                }
                                onClick={() => onOnly(only === p.id ? null : p.id)}
                            >
                                <span className="project-grip" aria-hidden="true">
                                    <ReOrderDotsVertical16Regular />
                                </span>
                                <span className="project-text">
                                    <span className="ttl ellipsis">{p.name}</span>
                                    {left != null && <span className="muted small ellipsis">{t("goal.toPlan", { d: dur(left) })}</span>}
                                </span>
                            </button>
                        </span>
                    );
                })}
            </div>
        </section>
    );
}

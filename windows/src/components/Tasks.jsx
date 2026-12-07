// Taken: deadline buckets in time order (planned tasks inline, with a calendar icon) in the
// calendar's sidebar and as columns on the Taken tab, the Tonen filter (calendar only), Taken's own
// project filter and the task form of "+". The list is also the drop target to unplan a task.
import { useEffect, useMemo, useRef, useState } from "react";
import {
    Add20Regular,
    CalendarCheckmark16Regular,
    Circle20Regular,
    Dismiss12Regular,
    ErrorCircle16Regular,
    Filter20Filled,
    Filter20Regular,
    Filter24Regular,
    Flag16Regular,
    Folder16Regular,
    Play16Filled,
    ReOrderDotsVertical16Regular,
    TaskListLtr20Regular,
    TaskListLtr24Regular,
} from "@fluentui/react-icons";
import { useStore } from "../store/useStore.js";
import { deadlineBuckets, isLate, plannedLabel } from "../lib/planning.js";
import { calendarsByAccount } from "../lib/calendars.js";
import {
    deadlineHasTime,
    deadlineValue,
    newTaskStartOnly,
    taskFieldDefs,
    taskTargets,
} from "../lib/newKinds.js";
import { filterActive, setShown, withoutHidden } from "../lib/projectFilter.js";
import { extraProperties, initialExtraValues } from "../lib/extraFields.js";
import { acctOf, sourceAccount, sourceFields } from "../lib/settings.js";
import { dateProps } from "../lib/notion.js";
import { addDays, parseAny, isDateOnly, ymd } from "../lib/dates.js";
import { QUICK_PERIODS, periodRange } from "../lib/timePeriod.js";
import { startDrag, useDropTarget } from "../dnd.js";
import {
    calendarChanged,
    calendarReset,
    resetPatch,
    tasksChanged,
    timeChanged,
} from "../lib/filterReset.js";
import {
    DateInput,
    TimeInput,
    Field,
    IconButton,
    PanelActions,
    PanelForm,
    PlaceIcon,
    Segmented,
    SidePanel,
    TitleInput,
    fmtDate,
    fmtTime,
    useBusy,
    useLocale,
    useT,
} from "./ui.jsx";
import { Select } from "./Select.jsx";
import { FIELD_ICON } from "./fieldIcons.jsx";
import {
    fieldsOf,
    newTaskPlan,
    planOf,
    slotChoices,
    withDay,
    withStart,
} from "../lib/planFields.js";
import { useColors } from "./Calendar.jsx";
import { ExtraFields, usePeopleNames } from "./ExtraFields.jsx";
import { PERSON_PREFIX, personFacetText } from "../lib/people.js";
import { bucketTasks } from "../lib/taskDates.js";
import {
    DATE_RANGES,
    TASK_SCOPES,
    datesOn,
    passesDates,
    passesScope,
} from "../lib/taskRange.js";
import { mergeLoadErrors, taskListState } from "../lib/emptyStates.js";
import { isKeyboardClick } from "../lib/uiHelpers.js";
import {
    DONE_VALUE,
    doneChosen,
    entryFacets,
    facetChoices,
    filterOn,
    linkedMap,
    passes,
    notionStatuses,
    taskFacets,
    timeStatuses,
    ENTRY_STATUS,
    tasksByProject,
    toggleValue,
} from "../lib/facets.js";

function useBuckets() {
    const tasksMap = useStore((s) => s.tasks);
    // Taken's own filter (this device), not "Tonen": that one only filters the calendar.
    const hidden = useStore((s) => s.device.tasksHidden);
    const filter = useStore((s) => s.device.tasksFilter);
    const group = useStore((s) => s.device.tasksGroup);
    const dates = useStore((s) => s.device.tasksDates);
    const scope = useStore((s) => s.device.tasksScope);
    const projects = useStore((s) => s.settings.projects);
    const weekStart = useStore((s) => s.settings.weekStart);
    // Re-bucket once an hour (today moves on), not on every clock tick.
    const hour = useStore((s) => Math.floor(s.now / 3600000));
    return useMemo(() => {
        const seen = new Set();
        const now = new Date(hour * 3600000);
        // Complete tasks (from sources that load them) only when the status filter picks their status.
        const tasks = withoutHidden(
            bucketTasks(Object.values(tasksMap).flatMap((v) => v.list)),
            hidden,
        )
            .filter((x) => !seen.has(x.key) && seen.add(x.key))
            .filter((x) => !x.done || doneChosen(x, filter))
            .filter((x) => passes(x, filter, taskFacets))
            .filter((x) => passesDates(x, dates, now, weekStart))
            .filter((x) => passesScope(x, scope, now));
        // Per project: a column per project, its tasks in time order.
        if (group === "project")
            return tasksByProject(tasks, projects).map((g) => ({
                id: g.projectId || "none",
                kind: "project",
                project: g.project,
                tasks: g.tasks,
            }));
        return deadlineBuckets(
            tasks,
            now,
            weekStart,
            projects.map((p) => p.id),
        );
    }, [
        tasksMap,
        hidden,
        filter,
        dates,
        scope,
        group,
        projects,
        weekStart,
        hour,
    ]);
}

/** The loaded tasks Taken can filter on (before its own filters). */
export function useAllTasks() {
    const tasksMap = useStore((s) => s.tasks);
    const hidden = useStore((s) => s.device.tasksHidden);
    return useMemo(
        () =>
            withoutHidden(
                bucketTasks(Object.values(tasksMap).flatMap((v) => v.list)),
                hidden,
            ),
        [tasksMap, hidden],
    );
}

/** The filter values of the Notion tasks time entries are logged on: Taken's loaded tasks plus the pages Tijd loaded. */
export function useLinkedTasks() {
    const tasksMap = useStore((s) => s.tasks);
    const fetched = useStore((s) => s.linkedTasks);
    return useMemo(
        () =>
            linkedMap(
                Object.values(tasksMap).flatMap((v) => v.list),
                fetched,
            ),
        [tasksMap, fetched],
    );
}

const bucketTitle = (b, t) =>
    b.kind === "project"
        ? b.project
            ? b.project.name
            : t("slot.noProject")
        : t(`bucket.${b.kind}`);

export function TaskCard({ task }) {
    const t = useT();
    const locale = useLocale();
    const colors = useColors();
    const openPanel = useStore((s) => s.openPanel);
    const startTimer = useStore((s) => s.startTimer);
    // The tick circle: ticks the task off after "Taak voltooien?" (Wim, 2026-12-06), only where its
    // service can hold "done" (lib/taskCompletion.js).
    const canTick = useStore((s) => s.canComplete(task));
    const tickOff = useStore((s) => s.tickOff);
    const project = colors.project(task.projectId);
    const deadline = task.deadline ? parseAny(task.deadline) : null;
    const late = isLate(task);
    const open = () => openPanel({ type: "task", key: task.key });
    const drag = (e) =>
        startDrag(
            e,
            { type: "task", task },
            {
                label: task.title,
                onClick: open,
                source: e.currentTarget.parentElement,
            },
        );
    return (
        <div className="card" style={{ "--c": colors.taskColor(task) }}>
            <span className="bar" aria-hidden="true" />
            {/* The handle shows the card can be dragged (onto the calendar or onto any event); the whole card drags. */}
            <span className="grip" aria-hidden="true" onPointerDown={drag}>
                <ReOrderDotsVertical16Regular />
            </span>
            {canTick && (
                <IconButton
                    label={t("task.completeFor", {
                        title: task.title || t("task.untitled"),
                    })}
                    className="icon-btn tick"
                    onClick={() => tickOff(task)}
                >
                    <Circle20Regular />
                </IconButton>
            )}
            <button
                type="button"
                className="body"
                onPointerDown={drag}
                // A pointer opens the card on release (the drag code); the keyboard and assistive technology click.
                onClick={(e) => isKeyboardClick(e) && open()}
                aria-label={`${task.title}${deadline ? `, ${t("task.deadline")} ${fmtDate(deadline, locale)}` : ""}${task.ps ? `, ${t("task.planned")}` : ""}`}
            >
                <div className="ttl">{task.title || t("task.untitled")}</div>
                <div className="meta">
                    {project && <span>{project.name}</span>}
                    {deadline && (
                        <span className={`with-icon${late ? " late" : ""}`}>
                            <Flag16Regular aria-hidden="true" />
                            {fmtDate(deadline, locale)}
                            {!isDateOnly(task.deadline)
                                ? ` ${fmtTime(deadline)}`
                                : ""}
                        </span>
                    )}
                    {task.ps && (
                        <span className="with-icon planned-at">
                            <CalendarCheckmark16Regular aria-hidden="true" />
                            {plannedLabel(
                                task,
                                (d) => fmtDate(d, locale),
                                fmtTime,
                            )}
                        </span>
                    )}
                </div>
            </button>
            {project && project.time && (
                <div className="acts">
                    <IconButton
                        label={t("timer.startFor", { title: task.title })}
                        onClick={() =>
                            startTimer({ projectId: project.id, task })
                        }
                    >
                        <Play16Filled />
                    </IconButton>
                </div>
            )}
        </div>
    );
}

/** One deadline bucket: open and planned tasks in one list (a planned card shows a calendar icon). */
function Bucket({ b }) {
    const t = useT();
    return (
        <section className="bucket" aria-label={bucketTitle(b, t)}>
            <h3 className={b.kind === "overdue" ? "late" : ""}>
                {b.kind === "project" && (
                    <span
                        className="sq"
                        style={{
                            "--c": b.project ? b.project.color : undefined,
                        }}
                        aria-hidden="true"
                    />
                )}
                {bucketTitle(b, t)}
            </h3>
            {b.tasks.map((task) => (
                <TaskCard key={task.key} task={task} />
            ))}
        </section>
    );
}

function SourceErrors() {
    const t = useT();
    const tasks = useStore((s) => s.tasks);
    const settings = useStore((s) => s.settings);
    const accounts = useStore((s) => s.accounts);
    const [busy, run] = useBusy();
    const errors = [];
    const off = [];
    let connected = 0;
    for (const p of settings.projects) {
        p.sources.forEach((src, i) => {
            const v = tasks[`${p.id}#${i}`];
            const account = sourceAccount(src);
            if (!accounts[account]?.connected) {
                if (!off.includes(account)) off.push(account);
                return;
            }
            connected += 1;
            if (v && v.error)
                errors.push({
                    text: v.reauth
                        ? v.error
                        : t("tasks.sourceError", {
                              source: src.title || t(`service.${src.type}`),
                              error: v.error,
                          }),
                    detail: v.error,
                    reauth: !!v.reauth,
                });
        });
    }
    if (!errors.length && !off.length) return null;
    // Every source failed (offline, a service that is down): one message, not one per source.
    const merged = mergeLoadErrors(errors, connected);
    const plain = merged.errors.filter((e) => !e.reauth);
    return (
        <div className="stack" style={{ gap: 6, marginBottom: 10 }}>
            {off.map((svc) => (
                <div key={svc} className="source-off">
                    <PlaceIcon place={svc} />
                    <span className="grow">
                        {t("tasks.serviceOff", {
                            service: t(`service.${svc}`),
                        })}
                    </span>
                    <button
                        type="button"
                        className="btn small"
                        onClick={() =>
                            useStore.getState().openPanel({ type: "settings" })
                        }
                    >
                        {t("account.connect")}
                    </button>
                </div>
            ))}
            {merged.errors
                .filter((e) => e.reauth)
                .map((e) => (
                    <div
                        key={e.text}
                        className="error-line load-errors"
                        role="alert"
                        title={e.detail}
                    >
                        <ErrorCircle16Regular
                            aria-hidden="true"
                            style={{ flex: "none", marginTop: 2 }}
                        />
                        <span className="grow">{e.text}</span>
                        <button
                            type="button"
                            className="btn small"
                            onClick={() => useStore.getState().signIn("google")}
                        >
                            {t("gtasks.signInAgain")}
                        </button>
                    </div>
                ))}
            {(merged.all || plain.length > 0) && (
                <div
                    className="error-line load-errors"
                    role="alert"
                    title={errors.map((e) => e.detail).join("\n")}
                >
                    <ErrorCircle16Regular
                        aria-hidden="true"
                        style={{ flex: "none", marginTop: 2 }}
                    />
                    <span className="grow stack" style={{ gap: 2 }}>
                        {merged.all
                            ? t("tasks.allFailed")
                            : plain.map((e) => (
                                  <span key={e.text}>{e.text}</span>
                              ))}
                    </span>
                    <button
                        type="button"
                        className="btn small"
                        disabled={busy}
                        aria-busy={busy || undefined}
                        onClick={() =>
                            run(() => useStore.getState().loadTasks())
                        }
                    >
                        {t("common.retry")}
                    </button>
                </div>
            )}
        </div>
    );
}

/** Taken has no card to show: still loading, nothing set up yet, everything filtered away, or no open tasks. */
function TasksEmpty({ state }) {
    const t = useT();
    const dates = useStore((s) => s.device.tasksDates);
    const { openPanel, setDevice } = useStore.getState();
    if (state === "loading")
        return (
            <p className="empty" role="status">
                {t("common.loading")}
            </p>
        );
    if (state === "setup") {
        return (
            <div className="empty">
                <span className="empty-icon" aria-hidden="true">
                    <TaskListLtr24Regular />
                </span>
                <p>{t("tasks.noSources")}</p>
                <button
                    type="button"
                    className="btn"
                    onClick={() => openPanel({ type: "settings" })}
                >
                    {t("settings.go")}
                </button>
            </div>
        );
    }
    if (state === "filtered") {
        return (
            <div className="empty">
                <span className="empty-icon" aria-hidden="true">
                    <Filter24Regular />
                </span>
                <p>{t("tasks.filtered")}</p>
                <button
                    type="button"
                    className="btn"
                    onClick={() =>
                        setDevice({
                            tasksHidden: [],
                            tasksFilter: {},
                            tasksDates: { ...dates, range: "any" },
                        })
                    }
                >
                    {t("filter.clear")}
                </button>
            </div>
        );
    }
    return (
        <div className="empty">
            <span className="empty-icon" aria-hidden="true">
                <TaskListLtr24Regular />
            </span>
            <p>
                {t(state === "allPlanned" ? "tasks.allPlanned" : "tasks.empty")}
            </p>
        </div>
    );
}

export function TaskList({ board = false }) {
    const buckets = useBuckets();
    const unplan = useStore((s) => s.unplan);
    const projects = useStore((s) => s.settings.projects);
    const loading = useStore((s) =>
        Object.values(s.tasks).some((v) => v.loading),
    );
    // A source that failed to load: its error is shown (SourceErrors), not "no open tasks".
    const failed = useStore((s) => Object.values(s.tasks).some((v) => v.error));
    const ref = useDropTarget({
        accepts: (p) =>
            p.type === "task" &&
            !!p.task.ps &&
            useStore.getState().planAccess(p.task) !== "none",
        onDrop: (_pt, p) => unplan(p.task),
    });
    const hasSources = projects.some((p) => p.sources.length);
    const filtersOn = useStore(
        (s) =>
            filterActive(s.device.tasksHidden, s.settings.projects) ||
            filterOn(s.device.tasksFilter) ||
            datesOn(s.device.tasksDates),
    );
    const unplanned = useStore((s) => s.device.tasksScope === "unplanned");
    return (
        <div
            ref={ref}
            className={board ? "cols tasks-drop" : "tasks-drop"}
            style={board ? undefined : { minHeight: "100%" }}
        >
            {!board && <SourceErrors />}
            {buckets.map((b) => (
                <Bucket key={b.id} b={b} />
            ))}
            {!buckets.length && !(failed && !loading) && (
                <TasksEmpty
                    state={taskListState({
                        loading,
                        hasSources,
                        filtersOn,
                        unplanned,
                    })}
                />
            )}
        </div>
    );
}

/** Taken's buttons: new task (only on the Taken tab; the Kalender sidebar has none) and the filter. */
export function TaskActions({ add = false }) {
    const t = useT();
    const openPanel = useStore((s) => s.openPanel);
    const projects = useStore((s) => s.settings.projects);
    const hidden = useStore((s) => s.device.tasksHidden);
    const facetFilter = useStore((s) => s.device.tasksFilter);
    const dates = useStore((s) => s.device.tasksDates);
    const active =
        filterActive(hidden, projects) ||
        filterOn(facetFilter) ||
        datesOn(dates);
    const title = t("filter.tasks");
    return (
        <>
            {add && (
                <IconButton
                    label={t("task.new")}
                    onClick={() => openPanel({ type: "new", kind: "task" })}
                >
                    <Add20Regular />
                </IconButton>
            )}
            <IconButton
                label={active ? t("filter.activeLabel", { title }) : title}
                className={`icon-btn${active ? " has-dot" : ""}`}
                onClick={() => openPanel({ type: "tasksFilter" })}
            >
                {active ? <Filter20Filled /> : <Filter20Regular />}
            </IconButton>
        </>
    );
}

/**
 * Niet ingepland / Alle (Wim, 2026-12-06): on Taken's bar and in Taken's filter, one value on this
 * device, so the two never disagree. A view choice: no filter mark, Wissen keeps it.
 */
function TaskScope() {
    const t = useT();
    const scope = useStore((s) => s.device.tasksScope);
    const setDevice = useStore((s) => s.setDevice);
    return (
        <Segmented
            label={t("filter.datePlanning")}
            value={scope}
            onChange={(v) => setDevice({ tasksScope: v })}
            options={TASK_SCOPES.map((v) => [v, t(`tasks.scope.${v}`)])}
        />
    );
}

/** The Taken tab: every deadline bucket as a column, with Taken's buttons above. */
export function TasksBoard() {
    const t = useT();
    return (
        <div className="board-view">
            <div className="board-bar tasks-head">
                <h2>{t("main.tasks")}</h2>
                <TaskScope />
                <span className="grow bar-gap" />
                <TaskActions add />
            </div>
            <div className="board-body">
                <SourceErrors />
                <TaskList board />
            </div>
        </div>
    );
}

/**
 * Taken's or Tijd's own filter (`tab`), in the side panel: which projects the tab lists, kept on
 * this device only (device.tasksHidden / device.timeHidden). Taken also has its grouping and date filter.
 */
export function TabFilterPanel({ tab, onClose, className = "" }) {
    const t = useT();
    const projects = useStore((s) => s.settings.projects);
    const field = tab === "time" ? "timeHidden" : "tasksHidden";
    const hidden = useStore((s) => s.device[field]);
    const setDevice = useStore((s) => s.setDevice);
    // Tijd lists the projects that record time (a Notion time database or Toggl Track).
    const list =
        tab === "time" ? projects.filter((p) => p.time || p.toggl) : projects;
    const group = useStore((s) => s.device.tasksGroup);
    const device = useStore((s) => s.device);
    return (
        <SidePanel
            title={t(tab === "time" ? "filter.time" : "filter.tasks")}
            onClose={onClose}
            className={className}
        >
            {tab !== "time" && (
                <div className="field">
                    <span>{t("filter.datePlanning")}</span>
                    <div>
                        <TaskScope />
                    </div>
                </div>
            )}
            {tab !== "time" && (
                <div className="field">
                    <span>{t("filter.group")}</span>
                    <div>
                        <Segmented
                            label={t("filter.group")}
                            value={group}
                            onChange={(v) => setDevice({ tasksGroup: v })}
                            options={[
                                ["deadline", t("filter.groupDeadline")],
                                ["project", t("filter.groupProject")],
                            ]}
                        />
                    </div>
                </div>
            )}
            {tab === "time" && (
                <div className="field">
                    <span>{t("filter.group")}</span>
                    <div>
                        <Segmented
                            label={t("filter.group")}
                            value={device.timeGroup || "project"}
                            onChange={(v) => setDevice({ timeGroup: v })}
                            options={[
                                ["project", t("filter.groupProject")],
                                ["date", t("filter.groupDate")],
                            ]}
                        />
                    </div>
                </div>
            )}
            {tab !== "time" && <DateFilter />}
            {tab === "time" && <PeriodFilter />}
            {list.length > 0 && (
                <fieldset
                    className="stack"
                    style={{ border: 0, padding: 0, margin: 0, gap: 0 }}
                >
                    <legend className="section-title">
                        {t("filter.projects")}
                    </legend>
                    {list.map((p) => (
                        <label key={p.id} className="check">
                            <input
                                type="checkbox"
                                checked={!hidden.includes(p.id)}
                                onChange={(e) =>
                                    setDevice({
                                        [field]: setShown(
                                            hidden,
                                            p.id,
                                            e.target.checked,
                                        ),
                                    })
                                }
                            />
                            <span
                                className="sq"
                                style={{ "--c": p.color }}
                                aria-hidden="true"
                            />
                            {p.name}
                        </label>
                    ))}
                </fieldset>
            )}
            <FacetFilters tab={tab} />
            {/* Every filter back at its start, only while one is on (Wim, 2026-12-05); the grouping stays. */}
            <PanelActions>
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.done")}
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={
                        !(tab === "time"
                            ? timeChanged(device)
                            : tasksChanged(device))
                    }
                    onClick={() =>
                        setDevice(resetPatch(tab, device.timePeriod))
                    }
                >
                    {t("filter.reset")}
                </button>
            </PanelActions>
        </SidePanel>
    );
}

const RANGE_LABEL = {
    any: "filter.rangeAny",
    overdue: "filter.rangeOverdue",
    today: "filter.rangeToday",
    thisWeek: "filter.rangeThisWeek",
    nextWeek: "filter.rangeNextWeek",
    thisMonth: "filter.rangeThisMonth",
    none: "filter.rangeNone",
    custom: "filter.rangeCustom",
};

/**
 * Tijd's period in its filter: the bar's toggles Deze week, Deze maand and Altijd (Wim, 2026-12-06:
 * in the filter too) and Aangepast, two days of its own. They show the days of the period on screen, so changing one
 * only needs a small change; a change makes the period Aangepast.
 */
function PeriodFilter() {
    const t = useT();
    const period = useStore((s) => s.device.timePeriod);
    const weekStart = useStore((s) => s.settings.weekStart);
    const setTimePeriod = useStore((s) => s.setTimePeriod);
    const shown =
        period.kind === "custom"
            ? period
            : period.kind === "all"
              ? { from: "", to: "" }
              : (() => {
                    const r = periodRange(period, new Date(), weekStart);
                    return { from: ymd(r.from), to: ymd(addDays(r.to, -1)) };
                })();
    const setDay = (key, value) => {
        if (!value) return;
        const next = {
            from: shown.from || value,
            to: shown.to || value,
            [key]: value,
        };
        setTimePeriod({ kind: "custom", ...next });
    };
    return (
        <>
            {/* The bar's toggles here too (Wim, 2026-12-06): the same period, so they never disagree. */}
            <div className="field">
                <span>{t("period.label")}</span>
                <div>
                    <Segmented
                        label={t("period.label")}
                        value={period.kind}
                        options={QUICK_PERIODS.map((k) => [
                            k,
                            t(`period.${k}`),
                        ])}
                        onChange={(kind) => setTimePeriod({ kind })}
                    />
                </div>
            </div>
            <fieldset
                className="stack"
                style={{ border: 0, padding: 0, margin: 0 }}
            >
                <legend className="section-title">{t("period.custom")}</legend>
                <span className="row" style={{ gap: 4 }}>
                    <DateInput
                        aria-label={t("period.from")}
                        value={shown.from}
                        max={shown.to || undefined}
                        onChange={(v) => setDay("from", v)}
                        style={{ width: "auto" }}
                    />
                    <span aria-hidden="true">–</span>
                    <DateInput
                        aria-label={t("period.to")}
                        value={shown.to}
                        min={shown.from || undefined}
                        onChange={(v) => setDay("to", v)}
                        style={{ width: "auto" }}
                    />
                </span>
            </fieldset>
        </>
    );
}

/** Taken's date filter: deadline or planning, in a period relative to today, without one, or between two days. */
function DateFilter() {
    const t = useT();
    const dates = useStore((s) => s.device.tasksDates);
    const setDevice = useStore((s) => s.setDevice);
    const set = (patch) => setDevice({ tasksDates: { ...dates, ...patch } });
    return (
        <fieldset
            className="stack"
            style={{ border: 0, padding: 0, margin: 0 }}
        >
            <legend className="section-title">{t("filter.dates")}</legend>
            {/* Wrapped, as Groeperen's: a choice is as wide as its options, not the panel. */}
            <div>
                <Segmented
                    label={t("filter.dates")}
                    value={dates.field}
                    onChange={(v) => set({ field: v })}
                    options={[
                        ["deadline", t("filter.dateDeadline")],
                        ["planning", t("filter.datePlanning")],
                    ]}
                />
            </div>
            <Select
                label={t("filter.dates")}
                value={dates.range}
                onChange={(v) => set({ range: v })}
                options={DATE_RANGES.map((r) => [r, t(RANGE_LABEL[r])])}
            />
            {dates.range === "custom" && (
                <span className="row" style={{ gap: 4 }}>
                    <DateInput
                        aria-label={t("period.from")}
                        value={dates.from}
                        max={dates.to || undefined}
                        onChange={(v) => set({ from: v })}
                        style={{ width: "auto" }}
                    />
                    <span aria-hidden="true">–</span>
                    <DateInput
                        aria-label={t("period.to")}
                        value={dates.to}
                        min={dates.from || undefined}
                        onChange={(v) => set({ to: v })}
                        style={{ width: "auto" }}
                    />
                </span>
            )}
        </fieldset>
    );
}

/** The property filters of Taken or Tijd: one group of checkboxes per facet with two or more values. */
function FacetFilters({ tab }) {
    const t = useT();
    const time = tab === "time";
    const tasks = useAllTasks();
    const entries = useStore((s) => s.timeBoard.entries);
    const filter = useStore(
        (s) => s.device[time ? "timeFilter" : "tasksFilter"],
    );
    const setDevice = useStore((s) => s.setDevice);
    const linked = useLinkedTasks();
    const projects = useStore((s) => s.settings.projects);
    const schemas = useStore((s) => s.schemas);
    const items = time ? entries : tasks;
    const facetsOf = useMemo(
        () => (time ? (e) => entryFacets(e, linked) : taskFacets),
        [time, linked],
    );
    // A person whose page carries no name is named from the workspace's users list, never by id.
    const peopleNames = usePeopleNames();
    const unnamedAccts = useMemo(() => {
        const out = new Set();
        for (const x of items)
            if (
                facetsOf(x).some(([, v]) => String(v).startsWith(PERSON_PREFIX))
            )
                out.add(
                    (time
                        ? (projects.find((p) => p.id === x.projectId) || {})
                              .time?.acct
                        : x.acct) || "0",
                );
        return [...out].sort().join(",");
    }, [items, facetsOf, projects, time]);
    useEffect(() => {
        for (const acct of unnamedAccts ? unnamedAccts.split(",") : [])
            useStore
                .getState()
                .loadPeople(acct)
                .catch(() => {});
    }, [unnamedAccts]);
    // On Tijd "Status" is the time entry's own status and the linked task's status is "Taakstatus".
    const name = (id) =>
        id.startsWith("prop:")
            ? id.slice(id.indexOf(":") + 1)
            : id === ENTRY_STATUS
              ? t("facet.status")
              : time && id === "status"
                ? t("facet.taskStatus")
                : t(`facet.${id}`);
    const show = (id, v) =>
        id === "src"
            ? t(`service.${v}`)
            : v === "yes"
              ? t("facet.yes")
              : v === "no"
                ? t("facet.no")
                : v === DONE_VALUE
                  ? t("bucket.done")
                  : personFacetText(v, peopleNames, t("common.unknown"));
    // Every Notion status, not only the ones the loaded tasks have (Wim, 2026-12-05).
    const statuses = useMemo(
        () => notionStatuses(projects, schemas),
        [projects, schemas],
    );
    // Tijd: every status of the time databases too (Wim, 2026-12-06).
    const entryStatuses = useMemo(
        () => (time ? timeStatuses(projects, schemas) : []),
        [time, projects, schemas],
    );
    const choices = facetChoices(items, facetsOf, filter, {
        status: statuses,
        [ENTRY_STATUS]: entryStatuses,
    });
    if (!choices.length) return null;
    const key = time ? "timeFilter" : "tasksFilter";
    return (
        <>
            {choices.map((c) => (
                <fieldset
                    key={c.id}
                    className="stack"
                    style={{ border: 0, padding: 0, margin: 0, gap: 0 }}
                >
                    <legend className="section-title">{name(c.id)}</legend>
                    {c.values.map(({ value, count }) => (
                        <label key={value} className="check">
                            <input
                                type="checkbox"
                                checked={(filter[c.id] || []).includes(value)}
                                onChange={(e) =>
                                    setDevice({
                                        [key]: toggleValue(
                                            filter,
                                            c.id,
                                            value,
                                            e.target.checked,
                                        ),
                                    })
                                }
                            />
                            <span className="grow">{show(c.id, value)}</span>
                            <span className="muted small">{count}</span>
                        </label>
                    ))}
                </fieldset>
            ))}
        </>
    );
}

/** "Tonen": which calendars and projects the calendar shows (synced settings), in the side panel. */
export function FilterPanel({ onClose }) {
    const t = useT();
    const calendars = useStore((s) => s.calendars);
    const settings = useStore((s) => s.settings);
    const calOn = useStore((s) => s.calOn);
    const calColor = useStore((s) => s.calColor);
    const updateSettings = useStore((s) => s.updateSettings);
    const loadEvents = useStore((s) => s.loadEvents);
    const googleAccounts = useStore((s) => s.accounts.list?.google);
    const groups = calendarsByAccount(calendars, googleAccounts || []);
    return (
        <SidePanel title={t("filter.title")} onClose={onClose}>
            {groups.map((g, i) => (
                <fieldset
                    key={g.acct}
                    className="stack"
                    style={{ border: 0, padding: 0, margin: 0, gap: 0 }}
                >
                    {/* More than one Google account: the calendars per account, headed by its e-mail. */}
                    <legend className="section-title">
                        {groups.length > 1
                            ? g.name || t("service.google")
                            : i === 0
                              ? t("filter.calendars")
                              : ""}
                    </legend>
                    {g.calendars.map((c) => (
                        <label key={c.id} className="check">
                            <input
                                type="checkbox"
                                checked={calOn(c.id)}
                                onChange={(e) => {
                                    updateSettings((s) => ({
                                        ...s,
                                        cal: {
                                            ...s.cal,
                                            [c.id]: {
                                                ...(s.cal[c.id] || {}),
                                                on: e.target.checked,
                                            },
                                        },
                                    }));
                                    loadEvents({ quiet: true });
                                }}
                            />
                            <span
                                className="sq"
                                style={{ "--c": calColor(c.id) }}
                                aria-hidden="true"
                            />
                            {c.name}
                        </label>
                    ))}
                </fieldset>
            ))}
            {settings.projects.length > 0 && (
                <fieldset
                    className="stack"
                    style={{ border: 0, padding: 0, margin: 0, gap: 0 }}
                >
                    <legend className="section-title">
                        {t("filter.projects")}
                    </legend>
                    {settings.projects.map((p) => (
                        <label key={p.id} className="check">
                            <input
                                type="checkbox"
                                checked={!p.hidden}
                                onChange={(e) =>
                                    updateSettings((s) => ({
                                        ...s,
                                        projects: s.projects.map((x) =>
                                            x.id === p.id
                                                ? {
                                                      ...x,
                                                      hidden: !e.target.checked,
                                                  }
                                                : x,
                                        ),
                                    }))
                                }
                            />
                            <span
                                className="sq"
                                style={{ "--c": p.color }}
                                aria-hidden="true"
                            />
                            {p.name}
                        </label>
                    ))}
                </fieldset>
            )}
            {/* Every calendar and project shown again, only while one is left out (Wim, 2026-12-05). */}
            <PanelActions>
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.done")}
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={
                        !calendarChanged(
                            settings,
                            calendars.map((c) => c.id),
                        )
                    }
                    onClick={() => {
                        updateSettings((s) =>
                            calendarReset(
                                s,
                                calendars.map((c) => c.id),
                            ),
                        );
                        loadEvents({ quiet: true });
                    }}
                >
                    {t("filter.reset")}
                </button>
            </PanelActions>
        </SidePanel>
    );
}

/**
 * Taak in "+": title, the Notion database or ClickUp list, a deadline and, for a Notion database,
 * its other simple properties (status first; lib/newKinds.js taskFieldDefs). Enter adds the task
 * and closes the panel; a toast confirms it (Wim, 2026-12-05). A failure keeps the form as it was.
 */
export function TaskForm({
    title,
    onTitle: setTitle,
    start = null,
    end = null,
    moment = false,
    onDone,
}) {
    const t = useT();
    const projects = useStore((s) => s.settings.projects);
    const accounts = useStore((s) => s.accounts);
    const createTask = useStore((s) => s.createTask);
    const options = taskTargets(projects, accounts);
    const [choice, setChoice] = useState(
        options.length ? options[0].value : "",
    );
    const [deadline, setDeadline] = useState("");
    const [deadlineTime, setDeadlineTime] = useState("");
    // Wanneer as in the task panel: a time picked in the calendar is the planning.
    const emptyWhen = { day: "", start: "", end: "" };
    const [when, setWhen] = useState(() =>
        start
            ? fieldsOf(
                  { start: new Date(start), end: new Date(end), allDay: false },
                  moment,
              )
            : emptyWhen,
    );
    const [slotId, setSlotId] = useState("");
    const events = useStore((s) => s.events);
    const slotCal = useStore((s) => s.settings.slotCal);
    const now = useStore((s) => s.now);
    const [busy, setBusy] = useState(false);
    const [fields, setFields] = useState({ defs: [], missing: 0 });
    const [values, setValues] = useState({});
    const titleRef = useRef(null);
    useEffect(() => {
        titleRef.current?.focus();
    }, []);
    const target = options.find((o) => o.value === choice);
    // Only the fields the service keeps (Wim, 2026-12-04): no deadline where the source's one date is
    // the planning or a Notion database has no deadline property; for Google Tasks' date as the
    // planning a time only with Google Tasks times.
    const [notionDeadline, setNotionDeadline] = useState(true);
    const gttConnected = useStore((s) => !!s.gtaskTimes?.connected);
    const hasDeadline =
        !!target &&
        (target.src.type === "notion"
            ? notionDeadline
            : target.src.dateIs !== "planning");
    const planAccess =
        target &&
        target.src.type === "gtasks" &&
        target.src.dateIs === "planning" &&
        !gttConnected
            ? "day"
            : "all";
    const withTime = hasDeadline && deadlineHasTime(target.src);
    // Google Tasks and ClickUp's due date as the planning keep no end: only a start.
    const startOnlyTarget = !!target && newTaskStartOnly(target.src);
    const whenShown = startOnlyTarget && when.end ? { ...when, end: "" } : when;
    const db = target && target.src.type === "notion" ? target.src.db : null;
    const slots = target
        ? slotChoices(events, {
              slotCal,
              projectName: target.project.name,
              now: new Date(now),
          })
        : [];
    const slot = slotId ? slots.find((ev) => ev.id === slotId) || null : null;
    const plan = planOf(whenShown);
    const pickDay = (day) => {
        setWhen(withDay(when, day));
        if (slot && (!day || ymd(new Date(slot.start)) !== day)) setSlotId("");
    };
    const pickSlot = (id) => {
        const ev = slots.find((x) => x.id === id);
        setSlotId(ev ? id : "");
        if (ev)
            setWhen(
                fieldsOf({
                    start: new Date(ev.start),
                    end: new Date(ev.end),
                    allDay: false,
                }),
            );
    };
    useEffect(() => {
        let live = true;
        setFields(db ? null : { defs: [], missing: 0 });
        if (!db) return undefined;
        const { schemaFor, settings, relationOptions } = useStore.getState();
        const [projectId, i] = choice.split("#");
        const src = (
            settings.projects.find((p) => p.id === projectId) || { sources: [] }
        ).sources[Number(i)];
        schemaFor(db).then(
            (schema) => {
                if (!live) return;
                const dates = sourceFields(src || {}, dateProps(schema));
                setNotionDeadline(!!dates.deadline);
                const base = taskFieldDefs(schema, dates);
                setValues(initialExtraValues(base));
                // A relation field picks from the related database's open pages (Wim, 2026-12-04).
                Promise.all(
                    base.map((d) =>
                        d.type === "relation" && d.relationDb
                            ? relationOptions(acctOf(src), d.relationDb).then(
                                  (options) => ({ ...d, options }),
                                  () => d,
                              )
                            : d,
                    ),
                ).then((defs) => live && setFields({ defs, missing: 0 }));
            },
            () => live && setFields({ defs: [], missing: 0 }),
        );
        return () => {
            live = false;
        };
    }, [db, choice]);
    const submit = async (e) => {
        e.preventDefault();
        if (!title.trim() || busy || !newTaskPlan(whenShown, slot)) return;
        const [projectId, i] = choice.split("#");
        setBusy(true);
        const properties = fields ? extraProperties(fields.defs, values) : {};
        const range = newTaskPlan(
            planAccess === "day" && when.day
                ? { day: when.day, start: "", end: "" }
                : whenShown,
            planAccess === "day" ? null : slot,
        );
        const key = await createTask({
            projectId,
            sourceIndex: Number(i),
            title,
            deadline: hasDeadline
                ? deadlineValue(deadline, withTime ? deadlineTime : "")
                : null,
            ps: range.ps,
            pe: range.pe,
            properties,
        });
        // Into the time slot picked, as from the task panel.
        if (key && slot && planAccess !== "day") {
            const st = useStore.getState();
            const made = st.findTask(key);
            if (made) await st.snapIntoSlot(made, slot);
        }
        setBusy(false);
        if (key) onDone?.();
        else titleRef.current?.focus();
    };
    if (!options.length) {
        return (
            <div className="stack" style={{ alignItems: "flex-start" }}>
                <p className="muted" style={{ margin: 0 }}>
                    {t("quickAdd.noTarget")}
                </p>
                <button
                    type="button"
                    className="btn"
                    onClick={() =>
                        useStore.getState().openPanel({ type: "settings" })
                    }
                >
                    {t("settings.go")}
                </button>
            </div>
        );
    }
    return (
        <PanelForm id="task-form" onSubmit={submit}>
            <TitleInput
                inputRef={titleRef}
                label={t("task.title")}
                placeholder={t("event.titleHint")}
                value={title}
                onChange={setTitle}
                required
            />
            <Field label={t("task.project")} icon={<Folder16Regular />}>
                <Select
                    value={choice}
                    onChange={setChoice}
                    options={options.map((o) => [
                        o.value,
                        `${o.project.name}: ${o.src.title || t(`service.${o.src.type}`)}`,
                    ])}
                />
            </Field>
            <section
                className="stack"
                style={{ gap: 8 }}
                aria-label={t("task.when")}
            >
                {withTime && (
                    <DeadlineInputs
                        withTime
                        day={deadline}
                        time={deadlineTime}
                        onDay={setDeadline}
                        onTime={setDeadlineTime}
                    />
                )}
                <PlanInputs
                    when={whenShown}
                    noEnd={startOnlyTarget}
                    onDay={pickDay}
                    onWhen={setWhen}
                    slots={slots}
                    slotId={slotId}
                    onSlot={pickSlot}
                    access={planAccess}
                    beside={
                        hasDeadline &&
                        !withTime && (
                            <Field
                                label={t("task.deadline")}
                                icon={<Flag16Regular />}
                            >
                                <DateInput
                                    value={deadline}
                                    onChange={setDeadline}
                                />
                            </Field>
                        )
                    }
                />
            </section>
            {db && (
                <ExtraFields
                    info={fields}
                    values={values}
                    onChange={(name, v) =>
                        setValues((x) => ({ ...x, [name]: v }))
                    }
                />
            )}
            <PanelActions>
                <button
                    type="submit"
                    form="task-form"
                    className="btn primary"
                    disabled={
                        !title.trim() ||
                        busy ||
                        !fields ||
                        plan.kind === "invalid"
                    }
                    aria-busy={busy || undefined}
                >
                    {t("new.create")}
                </button>
            </PanelActions>
        </PanelForm>
    );
}

/**
 * A task's deadline: its day and, where the source keeps one (Notion, ClickUp; not Google Tasks),
 * an optional time (Wim, 2026-12-04). The time waits for a day.
 */
export function DeadlineInputs({
    day,
    time,
    withTime,
    onDay,
    onTime,
    onTimeCommit,
}) {
    const t = useT();
    if (!withTime) {
        return (
            <Field label={t("task.deadline")} icon={<Flag16Regular />}>
                <DateInput value={day} onChange={onDay} />
            </Field>
        );
    }
    // The time sits beside its day, as Van and Tot do in an appointment, so "Uur" reads as the deadline's.
    return (
        <div className="row" style={{ alignItems: "flex-end" }}>
            <Field label={t("task.deadline")} icon={<Flag16Regular />}>
                <DateInput value={day} onChange={onDay} />
            </Field>
            <Field label={t("task.deadlineTime")} icon={FIELD_ICON.time}>
                <TimeInput
                    step={300}
                    value={time}
                    disabled={!day}
                    onChange={onTime}
                    onBlur={onTimeCommit}
                />
            </Field>
        </div>
    );
}

/**
 * The planning of a task in "Wanneer" (spec "Task panel: Wanneer"), the same in the task panel and
 * the new-task form: a day, a start and an end (none =
 * the whole day) and, where the project has them, a time slot. `beside` goes next to the day (the
 * deadline), `extra` next to the time slot (the meeting).
 */
export function PlanInputs({
    when,
    onDay,
    onWhen,
    slots = [],
    slotId = "",
    onSlot,
    beside = null,
    extra = null,
    noEnd = false,
    access = "all",
    place = null,
}) {
    const t = useT();
    const locale = useLocale();
    const plan = planOf(when);
    const slotLabel = (ev) =>
        `${fmtDate(new Date(ev.start), locale)}, ${fmtTime(new Date(ev.start))}–${fmtTime(new Date(ev.end))}`;
    // Read-only where the service can't take it (Wim, 2026-12-04): the planning as text.
    if (access === "none") {
        const at = (hhmm) => fmtTime(parseAny(`${when.day}T${hhmm}`));
        const shown = when.day
            ? `${fmtDate(parseAny(when.day), locale)}${when.start ? `, ${at(when.start)}${when.end && !noEnd ? `–${at(when.end)}` : ""}` : ""}`
            : "—";
        return (
            <div className="grid2">
                {beside}
                <Field
                    label={t("task.planning")}
                    icon={<CalendarCheckmark16Regular />}
                >
                    <span className="input" aria-readonly="true">
                        {shown}
                    </span>
                </Field>
            </div>
        );
    }
    // Only a day where the service keeps no time: no start, end or time slot.
    const dayOnly = access === "day";
    return (
        <>
            <div className="grid2">
                {beside}
                <Field
                    label={t("task.planning")}
                    icon={<CalendarCheckmark16Regular />}
                >
                    <span
                        className="row"
                        style={{ gap: 4, flexWrap: "nowrap" }}
                    >
                        <DateInput value={when.day} onChange={onDay} />
                        {when.day && (
                            <IconButton
                                label={t("task.unplan")}
                                onClick={() => onDay("")}
                            >
                                <Dismiss12Regular />
                            </IconButton>
                        )}
                        {place}
                    </span>
                </Field>
            </div>
            {when.day && !slotId && !dayOnly && (
                <div className="grid2">
                    <Field label={t("task.start")} icon={FIELD_ICON.time}>
                        <span
                            className="row"
                            style={{ gap: 4, flexWrap: "nowrap" }}
                        >
                            <TimeInput
                                value={when.start}
                                onChange={(v) =>
                                    v && onWhen(withStart(when, v))
                                }
                            />
                            {when.start && (
                                <IconButton
                                    label={t("task.allDay")}
                                    onClick={() => onWhen(withStart(when, ""))}
                                >
                                    <Dismiss12Regular />
                                </IconButton>
                            )}
                        </span>
                    </Field>
                    {when.start && !noEnd && (
                        <Field label={t("task.end")} icon={FIELD_ICON.time}>
                            <span
                                className="row"
                                style={{ gap: 4, flexWrap: "nowrap" }}
                            >
                                <TimeInput
                                    value={when.end}
                                    placeholder="—"
                                    aria-invalid={
                                        plan.endBeforeStart || undefined
                                    }
                                    onChange={(v) =>
                                        v && onWhen({ ...when, end: v })
                                    }
                                />
                                {when.end && (
                                    <IconButton
                                        label={t("task.noEnd")}
                                        onClick={() =>
                                            onWhen({ ...when, end: "" })
                                        }
                                    >
                                        <Dismiss12Regular />
                                    </IconButton>
                                )}
                            </span>
                        </Field>
                    )}
                </div>
            )}
            {plan.endBeforeStart && (
                <p className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("event.endBeforeStart")}
                </p>
            )}
            {((slots.length > 0 && !dayOnly) || extra) && (
                <div className="grid2">
                    {slots.length > 0 && !dayOnly && (
                        <Field
                            label={t("task.slot")}
                            icon={
                                <TaskListLtr20Regular
                                    style={{ fontSize: 16 }}
                                />
                            }
                        >
                            <Select
                                value={slotId}
                                onChange={onSlot}
                                options={[
                                    ["", t("task.noSlot")],
                                    ...slots.map((ev) => [
                                        ev.id,
                                        slotLabel(ev),
                                    ]),
                                ]}
                            />
                        </Field>
                    )}
                    {extra}
                </div>
            )}
        </>
    );
}

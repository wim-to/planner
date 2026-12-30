// Taken: deadline buckets in time order (planned tasks inline, with a calendar icon) in the
// calendar's sidebar and as columns on the Taken tab, the Tonen filter (calendar only), Taken's own
// project filter and the task form of "+". The list is also the drop target to unplan a task.
import { withRoutinesByProject, withRoutinesByWhen } from "../lib/todoList.js";
import { filterRoutines, finishedNow, planSections, routineCategories } from "../lib/routines.js";
import { RoutineCard, useRoutineOrder } from "./Routines.jsx";
import { TickCircle } from "./TickCircle.jsx";
import { useTaskMenu } from "./BlockMenu.jsx";
import { taskTick } from "../lib/tickState.js";
import { TaskStats } from "./StatsStrip.jsx";
import { GroupField, PeriodField, SaveDefaultButton, ScopeField, TabBar, periodLabel, useListDiffers, useStatsPeriod } from "./TabTop.jsx";
import { STATS_FILTER_FIELD, normalizeStatsFilter, statsFilterOn } from "../lib/statsFilter.js";
import { STATS_PERIODS } from "../lib/stats.js";
import { useEffect, useMemo, useRef, useState } from "react";
import {
    CalendarAdd20Regular,
    CalendarCheckmark16Regular,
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
import { STATS_PERIOD_FIELD, useStore } from "../store/useStore.js";
import { deadlineBuckets, slotProject } from "../lib/planning.js";
import { calendarsByAccount } from "../lib/calendars.js";
import {
    deadlineValue,
    newTaskDates,
    newTaskStartOnly,
    taskFieldDefs,
    taskTargets,
} from "../lib/newKinds.js";
import { filterActive, setShown, withoutHidden } from "../lib/projectFilter.js";
import { extraProperties, initialExtraValues } from "../lib/extraFields.js";
import { acctOf, googleAcctOf, sourceAccount, sourceFields } from "../lib/settings.js";
import { dateProps } from "../lib/notion.js";
import { parseAny, ymd } from "../lib/dates.js";
import { taskPlaceName } from "../lib/clickup.js";
import { startDrag, useDropTarget } from "../dnd.js";
import {
    calendarChanged,
    routineCategoryKey,
    filterCalendars,
} from "../lib/filterReset.js";
import {
    DateInput,
    TimeInput,
    Field,
    FoldHeading,
    IconButton,
    LinkTextArea,
    PanelActions,
    PanelForm,
    PlaceIcon,
    Segmented,
    SidePanel,
    TitleInput,
    fmtDate,
    fmtTime,
    useBusy,
    useDuration,
    useFolded,
    useLocale,
    useT,
} from "./ui.jsx";
import { projectFoldKey, sectionFoldKey } from "../lib/fold.js";
import { Select } from "./Select.jsx";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { FormCard } from "./FormParts.jsx";
import {
    fieldsOf,
    newTaskPlan,
    planOf,
    slotChoices,
    slotChoicesMore,
    withDay,
    withEnd,
    endDay,
    withStart,
} from "../lib/planFields.js";
import { useColors } from "./Calendar.jsx";
import { ExtraFields, usePeopleNames } from "./ExtraFields.jsx";
import { PERSON_PREFIX, personFacetText } from "../lib/people.js";
import { bucketTasks } from "../lib/taskDates.js";
import { datesOn, passesDates } from "../lib/taskRange.js";
import { taskScopeSplit } from "../lib/stats.js";
import { loadErrorShown, mergeLoadErrors, taskListState } from "../lib/emptyStates.js";
import { isKeyboardClick } from "../lib/uiHelpers.js";
import { DeadlineChip, PlanChip } from "./DateChips.jsx";
import { GoalBar, goalText, useGoalRows } from "./Time.jsx";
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

/**
 * Taken's tasks: `all` every loaded task once (the summary counts them with its own filter, Wim,
 * 2026-12-17) and `list` with every filter of the list.
 */
export function useTakenTasks() {
    const tasksMap = useStore((s) => s.tasks);
    // Taken's own filter (this device), not "Tonen": that one only filters the calendar.
    const hidden = useStore((s) => s.device.tasksHidden);
    const filter = useStore((s) => s.device.tasksFilter);
    const dates = useStore((s) => s.device.tasksDates);
    const scope = useStore((s) => s.device.tasksScope);
    const weekStart = useStore((s) => s.settings.weekStart);
    // Re-filter once an hour (today moves on), not on every clock tick.
    const hour = useStore((s) => Math.floor(s.now / 3600000));
    return useMemo(() => {
        const seen = new Set();
        const now = new Date(hour * 3600000);
        const all = bucketTasks(Object.values(tasksMap).flatMap((v) => v.list)).filter(
            (x) => !seen.has(x.key) && seen.add(x.key),
        );
        // Complete tasks (from sources that load them) only when the status filter picks their status.
        const base = withoutHidden(all, hidden)
            .filter((x) => !x.done || doneChosen(x, filter))
            .filter((x) => passes(x, filter, taskFacets));
        const { list } = taskScopeSplit(base.filter((x) => passesDates(x, dates, now, weekStart)), scope, now);
        return { all, list };
    }, [tasksMap, hidden, filter, dates, scope, weekStart, hour]);
}

/** The routines the one list shows with the tasks (its Routines chip on, Routines set up), else none. */
function useListRoutines() {
    const on = useStore((s) => s.device.listRoutines !== false && s.routinesReady());
    const list = useStore((s) => s.routines.list);
    const filter = useStore((s) => s.device.routinesFilter);
    return useMemo(
        () => (on ? filterRoutines(list, filter).filter((r) => !r.paused) : []),
        [on, list, filter],
    );
}

/**
 * The buckets of the list. `drawer` (the calendar's side panel, Wim 2026-12-16): every open task and
 * active routine with something left in its period (finishedNow) that the side panel's own filter keeps ({task(t), routine(r)}, lib/drawerFilter.js),
 * by date; Taken's filters, period and grouping don't apply there.
 */
function useBuckets(withRoutines = true, drawer = null) {
    const all = useTakenTasks().list;
    const tasksMap = useStore((s) => s.tasks);
    const routineList = useStore((s) => s.routines.list);
    const ready = useStore((s) => s.routinesReady());
    const showTasks = useStore((s) => !withRoutines || s.device.listTasks !== false);
    const listed = useListRoutines();
    const logs = useStore((s) => s.routineLogs());
    const order = useRoutineOrder();
    const chosenGroup = useStore((s) => s.device.tasksGroup);
    const group = drawer ? "deadline" : chosenGroup;
    const projects = useStore((s) => s.settings.projects);
    const weekStart = useStore((s) => s.settings.weekStart);
    const hour = useStore((s) => Math.floor(s.now / 3600000));
    const tasks = useMemo(() => {
        if (!drawer) return showTasks ? all : NONE;
        const seen = new Set();
        return bucketTasks(Object.values(tasksMap).flatMap((v) => v.list))
            .filter((x) => !seen.has(x.key) && seen.add(x.key))
            .filter((x) => !x.done && drawer.task(x));
    }, [drawer, showTasks, all, tasksMap]);
    const routines = useMemo(() => {
        if (!withRoutines) return NONE;
        if (!drawer) return listed;
        // What is still to do or plan: a finished routine is gone, as a finished task (Wim, 2026-12-26).
        const now = new Date(hour * 3600000);
        return ready ? routineList.filter((r) => !r.paused && drawer.routine(r) && !finishedNow(r, logs, now, weekStart)) : NONE;
    }, [withRoutines, drawer, listed, ready, routineList, logs, hour, weekStart]);
    return useMemo(() => {
        // Per project: a column per project, its tasks in time order, then its routines (lib/todoList.js).
        if (group === "project")
            return withRoutinesByProject(
                tasksByProject(tasks, projects).map((g) => ({
                    id: g.projectId || "none",
                    kind: "project",
                    project: g.project,
                    tasks: g.tasks,
                })),
                routines,
                projects,
            );
        const now = new Date(hour * 3600000);
        return withRoutinesByWhen(
            deadlineBuckets(tasks, now, weekStart, projects.map((p) => p.id)),
            routines.length ? planSections(routines, logs, "period", now, weekStart, order) : [],
            now,
            weekStart,
        );
    }, [tasks, routines, logs, order, group, projects, weekStart, hour]);
}

const NONE = [];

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

/**
 * A task as a card. `plan` (next to the calendar) adds the calendar button: it opens the task at its
 * Planning card, as a routine's card does (docs/planner-spec.md, "Side panel").
 */
export function TaskCard({ task, plan = false }) {
    const t = useT();
    const locale = useLocale();
    const colors = useColors();
    const openPanel = useStore((s) => s.openPanel);
    const startTimer = useStore((s) => s.startTimer);
    // The tick circle: ticks the task off after "Taak voltooien?" (Wim, 2026-12-06), only where its
    // service can hold "done" (lib/taskCompletion.js).
    const canTick = useStore((s) => s.canComplete(task));
    const canPlan = useStore((s) => plan && s.planAccess(task) !== "none");
    const tickOff = useStore((s) => s.tickOff);
    const project = colors.project(task.projectId);
    const deadline = task.deadline ? parseAny(task.deadline) : null;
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
    const ctx = useTaskMenu(task, open);
    return (
        <div className="card" style={{ "--c": colors.taskColor(task) }} {...ctx.props}>
            {ctx.menu}
            <span className="bar" aria-hidden="true" />
            {/* Beside the calendar the handle shows the card can be dragged (onto the calendar or onto
                any event); the whole card drags. The Taken tab has no calendar to drop on, so no
                dragging there (Wim, 2026-12-17; the phone's Taken tab the same). */}
            {plan && (
                <span className="grip" aria-hidden="true" onPointerDown={drag}>
                    <ReOrderDotsVertical16Regular />
                </span>
            )}
            {/* The one tick circle of tasks and routines (Wim, 2026-12-16): ring in the task's colour,
                half full in progress, a check when done; a click still asks first ("Taak voltooien?"). */}
            <TickCircle
                color={colors.taskColor(task)}
                {...taskTick(task)}
                label={t("task.completeFor", {
                    title: task.title || t("task.untitled"),
                })}
                state={task.status ? task.status.name : ""}
                onClick={canTick && !task.done ? () => tickOff(task) : null}
            />
            <button
                type="button"
                className="body"
                onPointerDown={plan ? drag : undefined}
                // Beside the calendar a pointer opens the card on release (the drag code); the keyboard
                // and assistive technology click. On the Taken tab any click opens it.
                onClick={(e) => (!plan || isKeyboardClick(e)) && open()}
                aria-label={`${task.title}${deadline ? `, ${t("task.deadline")} ${fmtDate(deadline, locale)}` : ""}${task.ps ? `, ${t("task.planned")}` : ""}`}
            >
                <div className="ttl">{task.title || t("task.untitled")}</div>
                {/* One meta line, as a routine's card: the project, then the deadline and planning labels. */}
                <div className="meta">
                    {project && <span>{taskPlaceName(task, project)}</span>}
                    <DeadlineChip value={task.deadline} done={task.done} />
                    <PlanChip task={task} />
                </div>
            </button>
            {(canPlan || (project && project.time)) && (
                <div className="acts">
                    {canPlan && (
                        <IconButton
                            label={t("plan.for", {
                                title: task.title || t("task.untitled"),
                            })}
                            onClick={() =>
                                openPanel({
                                    type: "task",
                                    key: task.key,
                                    plan: true,
                                })
                            }
                        >
                            <CalendarAdd20Regular />
                        </IconButton>
                    )}
                    {project && project.time && (
                        <IconButton
                            label={t("timer.startFor", { title: task.title })}
                            onClick={() =>
                                startTimer({ projectId: project.id, task })
                            }
                        >
                            <Play16Filled />
                        </IconButton>
                    )}
                </div>
            )}
        </div>
    );
}

/**
 * One bucket: a deadline (open and planned tasks in one list; a planned card shows a calendar icon)
 * or, per project, a project whose heading folds the block shut or open (this device, lib/fold.js).
 */
/** Taken per project: each project's weekly goal under its heading (Wim, 2026-12-15). */
function ProjectBuckets({ buckets, plan }) {
    const goals = useGoalRows();
    return buckets.map((b) => <Bucket key={b.id} b={b} plan={plan} goal={b.project ? goals[b.project.id] : null} />);
}

function Bucket({ b, plan = false, goal = null }) {
    const t = useT();
    // Every group folds, by deadline as per project (as Routines and Tijd do; audit 2026-12-14).
    const key = b.kind === "project" ? projectFoldKey(b.project ? b.project.id : null) : sectionFoldKey(b.kind);
    const shut = useFolded("tasks", key);
    const dur = useDuration();
    // The number of tasks in it, as the phone's group headers show (audit 2026-12-14).
    const n = b.tasks.length + (b.routines ? b.routines.length : 0);
    const count = n > 0 && (
        <span className="count" aria-hidden="true">
            {n}
        </span>
    );
    return (
        <section className={`bucket${shut ? " collapsed" : ""}`} aria-label={bucketTitle(b, t)}>
            <FoldHeading list="tasks" foldKey={key} shut={shut} className={b.kind === "overdue" ? "late" : ""}>
                {b.kind === "project" && (
                    <span
                        className="sq"
                        style={{
                            "--c": b.project ? b.project.color : undefined,
                        }}
                        aria-hidden="true"
                    />
                )}
                <span className="grow ellipsis">{bucketTitle(b, t)}</span>
                {count}
            </FoldHeading>
            {goal && !shut && (
                <div className="bucket-goal">
                    <GoalBar row={goal} color={b.project.color} />
                    <span className="muted small">{goalText(t, dur, goal)}</span>
                </div>
            )}
            {!shut &&
                b.tasks.map((task) => (
                    <TaskCard key={task.key} task={task} plan={plan} />
                ))}
            {/* The routines of this group, in the same list (Wim, 2026-12-15). */}
            {!shut && b.routines && b.routines.length > 0 && (
                <ul className="bucket-routines">
                    {b.routines.map((r) => (
                        <RoutineCard key={r.id} routine={r} />
                    ))}
                </ul>
            )}
        </section>
    );
}

/** `shown`: whether the list has something to show; offline an error then needs no line of its own (loadErrorShown). */
function SourceErrors({ shown }) {
    const t = useT();
    const tasks = useStore((s) => s.tasks);
    const settings = useStore((s) => s.settings);
    const accounts = useStore((s) => s.accounts);
    const online = useStore((s) => s.online);
    const [busy, run] = useBusy();
    const errors = [];
    const off = [];
    const notes = [];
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
            if (v && v.note) notes.push(v.note);
            if (v && v.error && loadErrorShown({ online, empty: !shown && !v.list?.length, reauth: v.reauth }))
                errors.push({
                    text: v.reauth
                        ? v.error
                        : t("tasks.sourceError", {
                              source: src.title || t(`service.${src.type}`),
                              error: v.error,
                          }),
                    detail: v.error,
                    reauth: !!v.reauth,
                    extra: src.type === "gtasks" && googleAcctOf(src) !== "main",
                });
        });
    }
    if (!errors.length && !off.length && !notes.length) return null;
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
                            onClick={() => useStore.getState().signIn("google", { add: e.extra })}
                        >
                            {t("gtasks.signInAgain")}
                        </button>
                    </div>
                ))}
            {notes.map((text) => (
                <div key={text} className="error-line load-errors" role="alert">
                    <ErrorCircle16Regular
                        aria-hidden="true"
                        style={{ flex: "none", marginTop: 2 }}
                    />
                    <span className="grow">{text}</span>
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
function TasksEmpty({ state, onShowAll = null }) {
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
                    onClick={() => openPanel({ type: "settings", page: "projects" })}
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
                        onShowAll ? onShowAll() : setDevice({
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

/**
 * The tasks as buckets: on the Taken board (`board`) its columns, tasks only; beside the calendar
 * the one list of tasks and routines together (`routines`, Wim 2026-12-15). `onShowAll`: undoes the
 * choice of one project there.
 */
export function TaskList({ board = false, routines = !board, drawer = null, onShowAll = null }) {
    const buckets = useBuckets(routines, drawer);
    const shown = buckets.length > 0;
    const unplan = useStore((s) => s.unplan);
    const projects = useStore((s) => s.settings.projects);
    // Loading too before the first load began: nothing is known about the tasks yet.
    const loading = useStore(
        (s) =>
            Object.values(s.tasks).some((v) => v.loading) ||
            (s.accounts.google.connected && !s.loadParts.tasks && !Object.keys(s.tasks).length),
    );
    // A source that failed to load: its error is shown (SourceErrors), not "no open tasks".
    const failed = useStore((s) => {
        return Object.values(s.tasks).some((v) => v.error && loadErrorShown({ online: s.online, empty: !shown && !v.list?.length, reauth: v.reauth }));
    });
    const ref = useDropTarget({
        accepts: (p) =>
            (p.type === "task" &&
                !!p.task.ps &&
                useStore.getState().planAccess(p.task) !== "none") ||
            // A planned routine dropped here leaves the calendar, as on the Routines list.
            (p.type === "routine" && !!p.moment && !!p.moment.log && p.moment.log.state === "planned"),
        onDrop: (_pt, p) => (p.type === "routine" ? useStore.getState().unplanRoutine(p.moment) : unplan(p.task)),
    });
    const hasSources = projects.some((p) => p.sources.length);
    const settingsPending = useStore((s) => s.settingsPending);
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
            {!board && <SourceErrors shown={shown} />}
            {buckets.some((b) => b.kind === "project") ? (
                <ProjectBuckets buckets={buckets} plan={!board} />
            ) : (
                buckets.map((b) => <Bucket key={b.id} b={b} plan={!board} />)
            )}
            {!buckets.length && !(failed && !loading) && (
                <TasksEmpty
                    onShowAll={onShowAll}
                    state={taskListState({
                        loading,
                        hasSources,
                        filtersOn: filtersOn || !!onShowAll,
                        unplanned,
                        settingsPending,
                    })}
                />
            )}
        </div>
    );
}

/** Taken's filter button: a dot while the list differs from its default (lib/listDefaults.js). */
export function TaskActions() {
    const t = useT();
    const openPanel = useStore((s) => s.openPanel);
    const active = useListDiffers("tasks");
    const title = t("filter.tasks");
    return (
        <IconButton
            label={active ? t("filter.activeLabel", { title }) : title}
            className={`icon-btn${active ? " has-dot" : ""}`}
            onClick={() => openPanel({ type: "tasksFilter" })}
        >
            {active ? <Filter20Filled /> : <Filter20Regular />}
        </IconButton>
    );
}

/** The Taken board: the row with its filter button, then the summary as the list's first row and every bucket as a column (tasks only). */
export function TasksBoard() {
    const { all } = useTakenTasks();
    const stats = <TaskStats tasks={all} />;
    const shown = useBuckets(false, null).length > 0;
    return (
        <div className="board-view">
            {/* No "+" of its own: the top bar's "+" opens Nieuw on Taak here (Wim, 2026-12-11). */}
            <TabBar tab="tasks">
                <TaskActions />
            </TabBar>
            <div className="board-body">
                <SourceErrors shown={shown} />
                {stats}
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
    const changed = useListDiffers(tab);
    return (
        <SidePanel
            title={t(tab === "time" ? "filter.time" : "filter.tasks")}
            onClose={onClose}
            className={className}
        >
            {/* The phone's order (Wim, 2026-12-16): Groeperen, then Taken's Niet ingepland and dates or
                Tijd's period and Niet gefactureerd, the projects, the properties, Opslaan als standaard. */}
            <GroupField tab={tab} />
            {tab === "time" ? (
                <>
                    <PeriodField tab={tab} />
                    <ScopeField tab={tab} />
                </>
            ) : (
                <>
                    <ScopeField tab={tab} />
                    <DateFilter />
                    <PeriodField tab={tab} />
                </>
            )}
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
            {/* Wissen: back to the list's default, the saved one or the factory choice (Wim, 2026-12-16);
                Opslaan als standaard apart from them, as a quiet text button (Wim, 2026-12-17). */}
            <PanelActions more={<SaveDefaultButton tab={tab} onClose={onClose} />}>
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.done")}
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={!changed}
                    onClick={() => useStore.getState().resetList(tab)}
                >
                    {t("filter.reset")}
                </button>
            </PanelActions>
        </SidePanel>
    );
}

/** Which date of a task Taken's period looks at: its deadline or its planning. */
/**
 * The summary's own filter on Taken, Routines or Tijd (Wim, 2026-12-17; the phone's
 * StatsFilterSheet): the list's filter only filters the list. Its period, Taken's date it counts by,
 * the projects (Routines: categories) and the properties, kept on this device (lib/statsFilter.js).
 * Wissen goes back to Deze week and everything.
 */
export function StatsFilterPanel({ tab, onClose }) {
    const t = useT();
    const raw = useStore((s) => s.device[STATS_FILTER_FIELD[tab]]);
    const rawPeriod = useStore((s) => s.device[STATS_PERIOD_FIELD[tab]]);
    const own = useMemo(() => normalizeStatsFilter(raw), [raw]);
    const { period, set: setPeriod } = useStatsPeriod(tab);
    const projects = useStore((s) => s.settings.projects);
    const routines = useStore((s) => s.routines.list);
    const order = useRoutineOrder();
    const update = (patch) => useStore.getState().setStatsFilter(tab, { ...own, ...patch });
    const toggle = (key, show) => update({ hidden: show ? own.hidden.filter((x) => x !== key) : [...own.hidden, key] });
    // Tijd counts the projects that record time; Routines its categories ("" = without one).
    const groups =
        tab === "routines"
            ? [
                  ...routineCategories(routines, order).map((c) => ({ key: c, name: c })),
                  ...(routines.some((r) => !r.category) ? [{ key: "", name: t("routines.noCategory") }] : []),
              ]
            : (tab === "time" ? projects.filter((p) => p.time || p.toggl) : projects).map((p) => ({ key: p.id, name: p.name, color: p.color }));
    return (
        <SidePanel title={t("stats.filter")} onClose={onClose}>
            <div className="field">
                <span>{t("period.label")}</span>
                <div>
                    <Select label={t("period.label")} value={period.kind} onChange={setPeriod} options={STATS_PERIODS.map((k) => [k, periodLabel(t, k)])} />
                </div>
            </div>
            {tab === "tasks" && <DateFilter value={own.field} onChange={(field) => update({ field })} />}
            {groups.length > 0 && (
                <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
                    <legend className="section-title">{t(tab === "routines" ? "routines.categories" : "filter.projects")}</legend>
                    {groups.map((g) => (
                        <label key={g.key} className="check">
                            <input type="checkbox" checked={!own.hidden.includes(g.key)} onChange={(e) => toggle(g.key, e.target.checked)} />
                            {g.color !== undefined && <span className="sq" style={{ "--c": g.color }} aria-hidden="true" />}
                            {g.name}
                        </label>
                    ))}
                </fieldset>
            )}
            {tab !== "routines" && <FacetFilters tab={tab} value={own.facets} onChange={(facets) => update({ facets })} />}
            <PanelActions>
                <button type="button" className="btn primary" onClick={onClose}>
                    {t("common.done")}
                </button>
                <button type="button" className="btn" disabled={!statsFilterOn(own, rawPeriod)} onClick={() => useStore.getState().resetStats(tab)}>
                    {t("stats.reset")}
                </button>
            </PanelActions>
        </SidePanel>
    );
}

/** Deadline / Planning: the date a task counts by; the list's own, or `value` and `onChange` (the summary's). */
function DateFilter({ value = null, onChange = null }) {
    const t = useT();
    const dates = useStore((s) => s.device.tasksDates);
    const setDevice = useStore((s) => s.setDevice);
    return (
        <div className="field">
            <span>{t("filter.dates")}</span>
            <div>
                <Segmented
                    label={t("filter.dates")}
                    value={onChange ? value : dates.field}
                    onChange={(v) => (onChange ? onChange(v) : setDevice({ tasksDates: { ...dates, field: v } }))}
                    options={[
                        ["deadline", t("filter.dateDeadline")],
                        ["planning", t("filter.datePlanning")],
                    ]}
                />
            </div>
        </div>
    );
}

/**
 * The property filters of Taken or Tijd: one group of checkboxes per facet with two or more values.
 * The list's own, or `value` and `onChange` (the summary's filter).
 */
function FacetFilters({ tab, value = null, onChange = null }) {
    const t = useT();
    const time = tab === "time";
    const tasks = useAllTasks();
    const entries = useStore((s) => s.timeBoard.entries);
    const listFilter = useStore(
        (s) => s.device[time ? "timeFilter" : "tasksFilter"],
    );
    const filter = onChange ? value : listFilter;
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
                                onChange={(e) => {
                                    const next = toggleValue(filter, c.id, value, e.target.checked);
                                    if (onChange) onChange(next);
                                    else setDevice({ [key]: next });
                                }}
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

/**
 * "Agenda": which calendars the calendar shows, in the side panel. Only the calendars switched on
 * in Settings and the projects' time slot calendars, each hidden on this device only
 * (`device.calHidden`, Wim 2026-12-07, #171). No projects since 2026-12-08 (Wim): time slots are
 * filtered by their calendar.
 */
export function FilterPanel({ onClose }) {
    const t = useT();
    const settings = useStore((s) => s.settings);
    const all = useStore((s) => s.calendars);
    const calendars = filterCalendars(all, settings);
    const hidden = useStore((s) => s.device.calHidden) || [];
    const setDevice = useStore((s) => s.setDevice);
    const calColor = useStore((s) => s.calColor);
    const googleAccounts = useStore((s) => s.accounts.list?.google);
    const groups = calendarsByAccount(calendars, googleAccounts || [], settings.calOrder || []);
    const routines = useStore((s) => s.routines.list);
    const routineCats = useMemo(() => {
        const cats = [...new Set(routines.filter((r) => !r.paused).map((r) => String(r.category || "").trim()))];
        const named = cats.filter(Boolean).sort((a, b) => a.localeCompare(b));
        return named.length ? [...named, ...(cats.includes("") ? [""] : [])] : [];
    }, [routines]);
    return (
        <SidePanel title={t("filter.title")} onClose={onClose}>
            {groups.map((g) => (
                <fieldset
                    key={g.acct}
                    className="stack"
                    style={{ border: 0, padding: 0, margin: 0, gap: 0 }}
                >
                    {/* More than one Google account: the calendars per account, headed by its e-mail. With
                        one, the panel's title already names them: the heading is only for screen readers. */}
                    <legend className={groups.length > 1 ? "section-title" : "sr-only"}>
                        {groups.length > 1
                            ? g.name || t("service.google")
                            : t("filter.calendars")}
                    </legend>
                    {g.calendars.map((c) => (
                        <label key={c.id} className="check">
                            <input
                                type="checkbox"
                                checked={!hidden.includes(c.id)}
                                onChange={(e) =>
                                    setDevice({
                                        calHidden: e.target.checked
                                            ? hidden.filter((x) => x !== c.id)
                                            : [...hidden, c.id],
                                    })
                                }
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
            {/* Routine categories: one left out leaves the calendar; its routines stay in the list and in reminders. */}
            {routineCats.length > 0 && (
                <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
                    <legend className="section-title">{t("main.routines")}</legend>
                    {routineCats.map((cat) => {
                        const key = routineCategoryKey(cat);
                        return (
                            <label key={key} className="check">
                                <input
                                    type="checkbox"
                                    checked={!hidden.includes(key)}
                                    onChange={(e) =>
                                        setDevice({
                                            calHidden: e.target.checked ? hidden.filter((x) => x !== key) : [...hidden, key],
                                        })
                                    }
                                />
                                {cat || t("routines.noCategory")}
                            </label>
                        );
                    })}
                </fieldset>
            )}
            {/* Every calendar shown again, only while one is left out (Wim, 2026-12-05). */}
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
                            hidden,
                        )
                    }
                    onClick={() => setDevice({ calHidden: [] })}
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
    allDay = false,
    day = null,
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
    // Google Tasks only, as on an open task.
    const [notes, setNotes] = useState("");
    // Wanneer as in the task panel: a time picked in the calendar is the planning.
    const emptyWhen = { day: "", start: "", end: "" };
    // "+" in Kalender on another day than today plans the task for that day (Wim, 2026-12-09).
    const [when, setWhen] = useState(() =>
        start
            ? fieldsOf(
                  { start: new Date(start), end: new Date(end), allDay },
                  moment,
              )
            : day
              ? { ...emptyWhen, day }
              : emptyWhen,
    );
    const [slotId, setSlotId] = useState("");
    const events = useStore((s) => s.events);
    const slotProjects = useStore((s) => s.settings.projects);
    const now = useStore((s) => s.now);
    const [busy, setBusy] = useState(false);
    const [fields, setFields] = useState({ defs: [], missing: 0 });
    const [values, setValues] = useState({});
    const titleRef = useRef(null);
    useEffect(() => {
        titleRef.current?.focus();
    }, []);
    const target = options.find((o) => o.value === choice);
    // Only the dates the source's settings use and its service keeps (lib/newKinds.js newTaskDates);
    // for Google Tasks a time and Google's own deadline only where Google Tasks times can write
    // them, as on an open task (Wim, 2026-12-28).
    const [notionDates, setNotionDates] = useState(null);
    const timesWritable = useStore(
        (s) =>
            target?.src.type === "gtasks" &&
            !!s.timesEmail(googleAcctOf(target.src)),
    );
    const access = newTaskDates(target?.src, notionDates, timesWritable);
    const hasDeadline = access.deadline !== "none";
    const planAccess = access.planning;
    const withTime = access.deadline === "all";
    // A planning in Google Tasks or ClickUp keeps no end: only a start.
    const startOnlyTarget = !!target && newTaskStartOnly(target.src);
    const whenShown = startOnlyTarget && when.end ? withEnd(when, "") : when;
    const db = target && target.src.type === "notion" ? target.src.db : null;
    const slots = target
        ? slotChoices(events, {
              projects: slotProjects,
              projectName: target.project.name,
              now: new Date(now),
          })
        : [];
    const moreSlots = target
        ? slotChoicesMore(events, { projects: slotProjects, projectName: target.project.name, now: new Date(now) }).map((ev) => ({ ev, project: slotProject(ev, slotProjects)?.name || "" }))
        : [];
    const anySlot = [...slots, ...moreSlots.map((x) => x.ev)];
    const slot = slotId ? anySlot.find((ev) => ev.id === slotId) || null : null;
    const plan = planOf(whenShown);
    const badPlan = planAccess !== "none" && !newTaskPlan(whenShown, slot);
    const pickDay = (day) => {
        setWhen(withDay(when, day));
        if (slot && (!day || ymd(new Date(slot.start)) !== day)) setSlotId("");
    };
    const pickSlot = (id) => {
        const ev = anySlot.find((x) => x.id === id);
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
        setNotionDates(null);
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
                setNotionDates(dates);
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
        if (!title.trim() || busy || badPlan) return;
        setBusy(true);
        // Made and put into a slot: one "Ongedaan maken" takes the task away again.
        const key = await useStore.getState().undoTogether(make);
        setBusy(false);
        if (key) onDone?.();
        else titleRef.current?.focus();
    };
    const make = async (tell) => {
        const [projectId, i] = choice.split("#");
        const properties = fields ? extraProperties(fields.defs, values) : {};
        // The slot picked counts only where the task can take its time.
        const inSlot = planAccess === "all" ? slot : null;
        const range =
            planAccess === "none"
                ? { ps: null, pe: null }
                : newTaskPlan(
                      planAccess === "day" && when.day
                          ? { day: when.day, start: "", end: "" }
                          : whenShown,
                      inSlot,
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
            notes: target.src.type === "gtasks" ? notes : "",
        }, tell);
        // Into the time slot picked, as from the task panel.
        if (key && inSlot) {
            const st = useStore.getState();
            const made = st.findTask(key);
            if (made) await st.snapIntoSlot(made, inSlot, null, tell);
        }
        return key;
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
                        useStore.getState().openPanel({ type: "settings", page: "projects" })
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
            {/* Deadline and planning each in their own card, as on an open task (TaskPanel). */}
            {hasDeadline && (
                <FormCard title={t("task.deadline")}>
                    <DeadlineInputs
                        withTime={withTime}
                        dayLabel={t("task.day")}
                        day={deadline}
                        time={deadlineTime}
                        onDay={setDeadline}
                        onTime={setDeadlineTime}
                    />
                </FormCard>
            )}
            {planAccess !== "none" && (
                <FormCard title={t("task.planning")}>
                    <PlanInputs
                        when={whenShown}
                        dayLabel={t("task.day")}
                        noEnd={startOnlyTarget}
                        onDay={pickDay}
                        onWhen={setWhen}
                        slots={slots}
                        moreSlots={moreSlots}
                        slotId={slotId}
                        onSlot={pickSlot}
                        access={planAccess}
                    />
                </FormCard>
            )}
            {target?.src.type === "gtasks" && (
                <Field icon={FIELD_ICON.description} label={t("gtasks.notes")}>
                    <LinkTextArea rows={4} value={notes} onChange={setNotes} />
                </Field>
            )}
            {db && (!fields || fields.defs.length > 0) && (
                <FormCard title={t("task.properties")}>
                    <ExtraFields
                        info={fields}
                        values={values}
                        onChange={(name, v) =>
                            setValues((x) => ({ ...x, [name]: v }))
                        }
                    />
                </FormCard>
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
    dayLabel = null,
    beside = null,
}) {
    const t = useT();
    const label = dayLabel || t("task.deadline");
    if (!withTime) {
        const field = (
            <Field label={label} icon={<Flag16Regular />}>
                <DateInput value={day} onChange={onDay} />
            </Field>
        );
        return beside ? (
            <div className="row" style={{ alignItems: "flex-end" }}>
                {field}
                {beside}
            </div>
        ) : (
            field
        );
    }
    // The time sits beside its day, as Van and Tot do in an appointment, so "Uur" reads as the deadline's;
    // in a narrow panel it goes under the day rather than being cut to ":00".
    return (
        <div className="row deadline-row" style={{ alignItems: "flex-end" }}>
            <Field label={label} icon={<Flag16Regular />}>
                <DateInput value={day} onChange={onDay} />
            </Field>
            <Field label={t("task.deadlineTime")} icon={FIELD_ICON.time}>
                <TimeInput
                    step={300}
                    value={time}
                    placeholder={t("common.none")}
                    disabled={!day}
                    onChange={onTime}
                    onBlur={onTimeCommit}
                />
            </Field>
            {beside}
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
    // Other projects' slots, found by typing in the Tijdslot menu (Wim, 2026-12-20), as {ev, project}.
    moreSlots = [],
    slotId = "",
    onSlot,
    beside = null,
    extra = null,
    noEnd = false,
    access = "all",
    place = null,
    dayLabel = null,
    dayPlace = null,
}) {
    const t = useT();
    const locale = useLocale();
    const plan = planOf(when);
    const planLabel = dayLabel || t("task.planning");
    const slotLabel = (ev) =>
        `${fmtDate(new Date(ev.start), locale)}, ${fmtTime(new Date(ev.start))}–${fmtTime(new Date(ev.end))}`;
    // Read-only where the service can't take it (Wim, 2026-12-04): the planning as text.
    if (access === "none") {
        const at = (hhmm) => fmtTime(parseAny(`${when.day}T${hhmm}`));
        const shown = when.day
            ? `${fmtDate(parseAny(when.day), locale)}${when.start ? `, ${at(when.start)}${when.end && !noEnd ? `–${at(when.end)}` : ""}` : ""}`
            : t("common.none");
        return (
            <div className="grid2">
                {beside}
                <Field
                    label={planLabel}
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
                    label={planLabel}
                    icon={<CalendarCheckmark16Regular />}
                    place={dayPlace}
                >
                    <span
                        className="row"
                        style={{ gap: 4, flexWrap: "nowrap" }}
                    >
                        <DateInput value={when.day} onChange={onDay} />
                        {place}
                    </span>
                </Field>
                {/* Only for a planning that runs on to a later day: its last day. */}
                {endDay(when) && !slotId && (
                    <Field label={t("event.endDate")} icon={<CalendarCheckmark16Regular />}>
                        <span className="input" aria-readonly="true">
                            {fmtDate(parseAny(endDay(when)), locale)}
                        </span>
                    </Field>
                )}
            </div>
            {/* Side by side in any width, as in an appointment (TimeFields). */}
            {when.day && !slotId && !dayOnly && (
                <div className="row" style={{ alignItems: "flex-end" }}>
                    <Field label={t("task.start")} icon={FIELD_ICON.time}>
                        <span
                            className="row"
                            style={{ gap: 4, flexWrap: "nowrap" }}
                        >
                            <TimeInput
                                value={when.start}
                                placeholder={t("common.none")}
                                onChange={(v) => onWhen(withStart(when, v))}
                            />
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
                                    placeholder={t("common.none")}
                                    aria-invalid={
                                        plan.endBeforeStart || undefined
                                    }
                                    onChange={(v) => onWhen(withEnd(when, v))}
                                />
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
            {(((slots.length > 0 || moreSlots.length > 0) && !dayOnly) || extra) && (
                <div className="grid2">
                    {(slots.length > 0 || moreSlots.length > 0) && !dayOnly && (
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
                                more={
                                    moreSlots.length
                                        ? moreSlots.map(({ ev, project }) => [ev.id, `${project ? `${project} · ` : ""}${slotLabel(ev)}`])
                                        : null
                                }
                            />
                        </Field>
                    )}
                    {extra}
                </div>
            )}
        </>
    );
}

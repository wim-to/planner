// The side panel (a full-screen sheet on a phone): Afspraak, Tijdslot, Taak, Tijd, "+" (the one
// place to make something new), Tonen, Zoeken and the stop of a timer. Every form is here: pop-ups
// are only for yes / no / OK. Every drag in the calendar has a keyboard way here too (the Planning fields).
import { NewRoutineForm, RoutinePanel, RoutinesFilterPanel } from "./Routines.jsx";
import { useEffect, useId, useMemo, useRef, useState } from "react";
import {
    Add20Regular,
    ArrowDown16Regular,
    CalendarLtr16Regular,
    ChevronRight16Regular,
    Circle16Regular,
    TaskListLtr20Regular,
    ArrowUp16Regular,
    Checkmark16Regular,
    CheckmarkCircle16Filled,
    Delete20Regular,
    Dismiss12Regular,
    Dismiss20Regular,
    MoreHorizontal20Regular,
    Open16Regular,
    PersonQuestionMark16Filled,
    PersonQuestionMark16Regular,
    Play16Filled,
    Stop16Filled,
    Video16Regular,
} from "@fluentui/react-icons";
import { useStore } from "../store/useStore.js";
import { LocationInput } from "./LocationInput.jsx";
import { WeatherTag } from "./WeatherLine.jsx";
import { eventHasWeather } from "../lib/weather.js";
import { inBoth } from "../lib/loadedSpan.js";
import { ReminderField } from "./ReminderField.jsx";
import { canRemind, defaultMinutes, ownMinutes, room, sameMinutes } from "../lib/eventReminders.js";
import { searchState } from "../lib/emptyStates.js";
import { placeUrl } from "../lib/maps.js";
import {
    addMinutes,
    clock,
    hm,
    isDateOnly,
    parseAny,
    parseYMD,
    ymd,
} from "../lib/dates.js";
import { taskPlaceName } from "../lib/clickup.js";
import {
    GOOGLE_EVENT_COLORS,
    blockMenu,
    hostsTasks,
    isSlot as isSlotEvent,
    meetingTasks,
    noEnd,
    parseSlot,
    slotProject,
    stepItem,
    taskTimes,
    eventShown,
    inSlotWindow,
    slotOwnTime,
} from "../lib/planning.js";
import { propText } from "../lib/notion.js";
import { pageKey } from "../lib/facets.js";
import { canStyle, eventColor, hasChanges, ownColor } from "../lib/eventStyle.js";
import { canLinkNote, noteUrl, notesOfProject } from "../lib/meetingNotes.js";
import {
    ColorPicker,
    DateInput,
    TimeInput,
    Field,
    LinkTextArea,
    IconButton,
    PanelActions,
    KeptForm,
    PanelForm,
    PlaceIcon,
    ProjectLine,
    Segmented,
    SidePanel,
    TitleInput,
    fmtDate,
    fmtTime,
    useBusy,
    useFocusPlan,
    useDuration,
    useLeaveGuard,
    useLocale,
    useMedia,
    useT,
} from "./ui.jsx";
import { Select } from "./Select.jsx";
import {
    ClickUpExtras,
    FormCard,
    PageBody,
    PriorityChip,
    ReadOnlyField,
    StateButton,
    StatusButton,
} from "./FormParts.jsx";
import { DeadlineChip } from "./DateChips.jsx";
import { deadlineLabel } from "../lib/deadlineLabel.js";
import { BlockMenu } from "./BlockMenu.jsx";
import {
    AWAY,
    FOCUS,
    PLACES,
    WORK_LOCATION,
    canHoldStatus,
    placeName,
    statusKind,
} from "../lib/statusEvents.js";
import { asDates } from "../lib/google.js";
import { NO_REPEAT, repeatProblem, repeatRule, sameRepeat, seriesRepeat } from "../lib/eventRepeat.js";
import { moveRecurrence } from "../lib/recurring.js";
import { RepeatFields } from "./RepeatFields.jsx";
import { TimeFields } from "./TimeFields.jsx";
import { Attachments, GuestRights, VisibilityField, ZonedTimeFields } from "./EventExtras.jsx";
import { DEFAULT_RIGHTS, callName, canMeet, newMeet, onZone, ownZone, rezone, rebaseAttachments, sameAttachments, sameRights, visibilityOf, zoneOf } from "../lib/eventExtras.js";
import { FIELD_ICON, propIcon } from "./fieldIcons.jsx";
import { readableText, storedText } from "../lib/readableText.js";
import {
    StopPanel,
    TimerForm,
    TogglFields,
    useOpdrachtOptions,
} from "./Time.jsx";
import {
    DeadlineInputs,
    PlanInputs,
    StatsFilterPanel,
    TabFilterPanel,
    TaskForm,
} from "./Tasks.jsx";
import { Settings } from "./Settings.jsx";
import { CalendarFilterPanel, DrawerFilterPanel } from "./CalendarFilter.jsx";
import {
    canTrackTime,
    deadlineValue,
    initialKind,
    linkPickerLists,
    newItemTransparency,
    offeredKinds,
    taskFieldDefs,
    taskTargets,
    timerMode,
} from "../lib/newKinds.js";
import { eventTimer } from "../lib/eventTimer.js";
import { search } from "../lib/commands.js";
import {
    DESCRIPTION_AUTOSAVE_DELAY_MS,
    shouldAutoSaveDescription,
    entriesOfTask,
    linkedTasks,
    stopAt,
    stopAtNextDay,
    editedTimes,
} from "../lib/timeTracking.js";
import {
    EXTRA_AUTOSAVE_DELAY_MS,
    changedProperties,
    initialExtraValues,
    missingRequired,
    parsePropertyValue,
} from "../lib/extraFields.js";
import {
    ExtraFields,
    ExtraInput,
    useExtraDefs,
    usePeopleNames,
} from "./ExtraFields.jsx";
import { peopleText } from "../lib/people.js";
import {
    addGuests,
    canEditGuests,
    guestsChanged,
    guestsOf,
    knownGuests,
    removeGuest,
    setOptional,
    suggestGuests,
} from "../lib/guests.js";
import { mergeGuestLists } from "../lib/contacts.js";
import { calendarAcct, calendarsByAccount } from "../lib/calendars.js";
import { slotCalOf } from "../lib/slotCal.js";
import { slotBar } from "../lib/weekGoal.js";
import { periodRange, timeColumns } from "../lib/timePeriod.js";
import { samePanel } from "../lib/leaveGuard.js";
import { followForm, togglEditProblem, togglForm } from "../lib/toggl.js";
import { isMultiDay, lastDay, mergeClean, rangeProblem, savedFields, timesEdited } from "../lib/formState.js";
import { taskRevert } from "../lib/undoEdits.js";
import {
    fieldsOf as whenFields,
    planChange,
    planOf,
    slotChoices,
    slotChoicesMore,
    withDay,
    withStart,
} from "../lib/planFields.js";
import { createdHasUndo, createdToastKey } from "../lib/uiHelpers.js";
import { startOnly } from "../lib/gtasktimes.js";

// One empty list for selectors: a new [] on every call would make React render again and again.
const NO_ACCOUNTS = [];
/**
 * The weekly goal in the form of a new project time (Wim, 2026-12-16, instead of a line of text; as
 * the phone's SlotGoalBar): one bar split in what is tracked, planned in other slots, added by this
 * one and still to go, with a legend of the same parts. Nothing without a goal or outside a week
 * that is loaded (lib/weekGoal.js slotBar).
 */
function SlotGoalBar({ projectName, when }) {
    const t = useT();
    const dur = useDuration();
    const projects = useStore((s) => s.settings.projects);
    const weekStart = useStore((s) => s.settings.weekStart);
    const events = useStore((s) => s.events);
    const entries = useStore((s) => s.entries);
    const toggl = useStore((s) => s.togglEntries);
    const eventsLoaded = useStore((s) => s.loadedRange);
    const timeLoaded = useStore((s) => s.timeRange);
    const now = new Date(useStore((s) => s.now));
    const project = projects.find((p) => p.name === projectName);
    if (!project || !(when.start instanceof Date) || !(when.end instanceof Date)) return null;
    const { from, to } = periodRange({ kind: "week" }, when.start, weekStart);
    const tracked =
        timeColumns({ entries: [...entries, ...toggl], projects, from, to, now }).columns.find(
            (c) => c.projectId === project.id,
        )?.minutes || 0;
    const g = slotBar({ project, projects, tracked, events, start: when.start, end: when.end, from, to, now, loaded: inBoth(eventsLoaded, timeLoaded) });
    if (!g || g.goal <= 0) return null;
    const parts = [
        ["tracked", g.tracked, "shell.goalTracked"],
        ["planned", g.planned, "shell.goalPlanned"],
        ["now", g.now, "shell.goalNow"],
        ["rest", g.rest, "shell.goalRest"],
    ].filter(([, m]) => m > 0);
    const legend = [
        ...parts.map(([kind, m, key]) => [kind, t(key, { d: dur(m) })]),
        ...(g.over > 0 ? [[null, t("goal.extra", { d: dur(g.over) })]] : []),
    ];
    const read = `${t("goal.label")}, ${dur(g.goal)}: ${legend.map((l) => l[1]).join(", ")}`;
    return (
        <div className="slot-goal" style={{ "--c": project.color }} role="img" aria-label={read}>
            <div className="slot-goal-head" aria-hidden="true">
                <span className="grow">{t("goal.label")}</span>
                <span className="slot-goal-total">{dur(g.goal)}</span>
            </div>
            <div className="slot-goal-bar" aria-hidden="true">
                {parts.map(([kind, m]) => (
                    <span key={kind} className={`part ${kind}`} style={{ flexGrow: m }} />
                ))}
            </div>
            <div className="slot-goal-legend" aria-hidden="true">
                {legend.map(([kind, text]) => (
                    <span key={text} className="legend-item">
                        {kind && <span className={`part ${kind}`} />}
                        {text}
                    </span>
                ))}
            </div>
        </div>
    );
}

/** The time slot calendar of the project named `name`, or null. */
const slotCalOfName = (projects, name) => {
    const want = String(name || "").trim().toLowerCase();
    return (
        (want &&
            slotCalOf(
                projects.find(
                    (p) => String(p.name || "").trim().toLowerCase() === want,
                ),
                useStore.getState().calendars,
            )) ||
        null
    );
};

/**
 * The options of a calendar select in the user's order (Settings › Agenda's › Volgorde), grouped
 * under each Google account's e-mail when there is more than one.
 */
function calendarOptions(calendars, accounts) {
    const groups = calendarsByAccount(calendars, accounts, useStore.getState().settings.calOrder || []);
    const options = (list) => list.map((c) => [c.id, c.name]);
    if (groups.length < 2) return options(groups[0]?.calendars || []);
    return groups.map((g) => ({ group: g.name || g.acct, options: options(g.calendars) }));
}

/**
 * "Gasten toevoegen": chips for the guests, an address field (Enter, comma or semicolon adds it)
 * and suggestions from the guests of the loaded events and your Google Contacts. `onUnread(true)`
 * while the field holds something that is no address: saving then would leave that guest out.
 */
function GuestEditor({ guests, onChange, own, rights, onRights, onUnread }) {
    const t = useT();
    const events = useStore((s) => s.events);
    const contacts = useStore((s) => s.contacts);
    useEffect(() => {
        useStore.getState().loadContacts();
    }, []);
    const known = useMemo(
        () => mergeGuestLists(knownGuests(events), contacts.list),
        [events, contacts.list],
    );
    const [text, setText] = useState("");
    const [error, setError] = useState("");
    useEffect(() => {
        onUnread(!!error);
        return () => onUnread(false);
    }, [error, onUnread]);
    const listId = useId();
    const suggestions = suggestGuests(known, text, { exclude: guests, own });
    const commit = (value) => {
        if (!value.trim()) return;
        const { list, rest } = addGuests(guests, value, { own, known });
        if (list.length !== guests.length) onChange(list);
        setText(rest);
        setError(rest ? t("guests.invalid", { text: rest }) : "");
    };
    return (
        <div className="field">
            <span className="field-label row">
                <span className="field-icon" aria-hidden="true">
                    {FIELD_ICON.guests}
                </span>
                {t("guests.label")}
            </span>
            {guests.length > 0 && (
                <ul className="guest-chips">
                    {guests.map((g) => (
                        <li key={g.email} className="guest-chip">
                            <span
                                title={
                                    g.name ? `${g.name} <${g.email}>` : g.email
                                }
                            >
                                {g.name || g.email}
                                {g.optional && <span className="muted"> · {t("guests.optional")}</span>}
                            </span>
                            <IconButton
                                label={t("guests.optionalFor", { name: g.name || g.email })}
                                aria-pressed={!!g.optional}
                                onClick={() => onChange(setOptional(guests, g.email, !g.optional))}
                            >
                                {g.optional ? <PersonQuestionMark16Filled /> : <PersonQuestionMark16Regular />}
                            </IconButton>
                            <IconButton
                                label={t("guests.remove", {
                                    name: g.name || g.email,
                                })}
                                onClick={() =>
                                    onChange(removeGuest(guests, g.email))
                                }
                            >
                                <Dismiss12Regular />
                            </IconButton>
                        </li>
                    ))}
                </ul>
            )}
            <input
                className="input"
                type="text"
                inputMode="email"
                autoComplete="off"
                spellCheck={false}
                list={listId}
                placeholder={t("guests.add")}
                aria-label={t("guests.add")}
                value={text}
                onChange={(e) => {
                    const v = e.target.value;
                    const picked =
                        !e.nativeEvent.inputType ||
                        e.nativeEvent.inputType === "insertReplacementText";
                    setError("");
                    if (
                        /[,;]/.test(v) ||
                        (picked && suggestions.some((g) => g.email === v))
                    )
                        commit(v);
                    else setText(v);
                }}
                onKeyDown={(e) => {
                    if (e.key === "Enter") {
                        e.preventDefault();
                        commit(text);
                    } else if (e.key === "Backspace" && !text && guests.length)
                        onChange(guests.slice(0, -1));
                }}
                onBlur={() => commit(text)}
            />
            <datalist id={listId}>
                {suggestions.map((g) => (
                    <option
                        key={g.email}
                        value={g.email}
                        label={g.name || undefined}
                    />
                ))}
            </datalist>
            {error && (
                <p className="error-line" role="alert" style={{ margin: 0 }}>
                    {error}
                </p>
            )}
            {contacts.reauth && (
                <p
                    className="muted small row"
                    style={{ margin: 0, gap: 6, flexWrap: "wrap" }}
                >
                    {t("guests.contactsReauth")}
                    <button
                        type="button"
                        className="btn subtle small"
                        onClick={() => useStore.getState().signIn("google")}
                    >
                        {t("gtasks.signInAgain")}
                    </button>
                </p>
            )}
            {guests.length > 0 && <GuestRights value={rights} onChange={onRights} />}
        </div>
    );
}

/**
 * The + row at the end of a slot's or meeting's tasks: a + and the add label over a list of the
 * tasks that can go there; choosing one adds it.
 */
function TaskPicker({ exclude, onPick, label, projectId = null }) {
    const tasks = useStore((s) => s.tasks);
    // A slot or meeting gives the task its time: only tasks whose time Planner can write.
    const { own, more } = useMemo(() => {
        const writable = (x) => useStore.getState().planAccess(x) === "all";
        const lists = linkPickerLists(Object.values(tasks).flatMap((v) => v.list), { exclude, projectId });
        return { own: lists.own.filter(writable), more: lists.more.filter(writable) };
    }, [tasks, exclude, projectId]);
    const list = [...own, ...more];
    return (
        <li className="list-row add-row">
            <Add20Regular aria-hidden="true" />
            <Select
                className="add-select"
                label={label}
                placeholder={label}
                value=""
                onChange={(v) =>
                    v && onPick(list.find((x) => x.key === v))
                }
                options={own.map((x) => [x.key, x.title])}
                more={more.length ? more.map((x) => [x.key, x.title]) : null}
            />
        </li>
    );
}

/**
 * Things linked to the item in this panel (a slot's or a meeting's tasks, a task's time entries),
 * one look for all of them (docs/design.md, "Linked lists"): the heading, then one list with the
 * rows and, when something can be added, the + row as its last row. Empty, only the + row: no
 * "nothing yet" line.
 */
function LinkedSection({ title, add, children }) {
    return (
        <section className="stack" style={{ gap: 8 }}>
            <h3 className="section-title">{title}</h3>
            <ul className="list linked-tasks">
                {children}
                {add}
            </ul>
        </section>
    );
}

/**
 * The tasks of a time slot or a meeting, in their order: open, up, down (the keyboard way to the
 * drag in the calendar) and remove. Both kinds use the same rows, inside a LinkedSection.
 */
function LinkedTasks({ items, onOpen, onReorder, onRemove, ownProject = null, slot = null }) {
    const t = useT();
    const projects = useStore((s) => s.settings.projects);
    // A slot's completed tasks (`done`) come last, checked and struck through; they keep their place
    // there (no Hoger / Lager), as they no longer show in the calendar (Wim, 2026-12-11).
    const open = items.filter((it) => !it.done).length;
    return (
        <>
            {items.map((it, i) => {
                const task = it.task || it;
                // The slot's or meeting's own project is not repeated on its tasks.
                const project =
                    task.projectId && task.projectId !== ownProject
                        ? projects.find((p) => p.id === task.projectId)
                        : null;
                const deadline = task.deadline;
                // In a time slot or event: the time the task has of its own there ("15:00 – 16:00"), as on Android (Wim, 2026-12-19, 2026-12-20).
                const own = slot && !slot.allDay && !it.done && task.ps && inSlotWindow(task, slot) ? slotOwnTime(task, slot) : null;
                return (
                <li key={it.key} className={it.done ? "list-row done" : "list-row"}>
                    {/* Two lines, as on the phone: the title, then its deadline and project (docs/design.md). */}
                    <button
                        type="button"
                        className="btn subtle grow linked-task"
                        onClick={() => onOpen(it)}
                    >
                        <span className="row linked-title" style={{ gap: 6 }}>
                            {it.done && (
                                <CheckmarkCircle16Filled
                                    className="done-icon"
                                    aria-label={t("slot.completed")}
                                />
                            )}
                            <span className="ellipsis">
                                {it.title || t("slot.unknownTask")}
                            </span>
                        </span>
                        {(deadline || project || own) && (
                            <span className="row linked-meta">
                                {own && (
                                    <span className="muted small own-time">
                                        {own.end ? `${fmtTime(own.start)} – ${fmtTime(own.end)}` : fmtTime(own.start)}
                                    </span>
                                )}
                                {/* Its deadline label, as in Taken (Wim, 2026-12-12). */}
                                {deadline && (
                                    <DeadlineChip value={deadline} done={!!it.done} />
                                )}
                                {project && (
                                    <span className="muted small row ellipsis" style={{ gap: 6 }}>
                                        <span className="sq" style={{ "--c": project.color }} aria-hidden="true" />
                                        <span className="ellipsis">{project.name}</span>
                                    </span>
                                )}
                            </span>
                        )}
                    </button>
                    <IconButton
                        label={t("slot.up")}
                        disabled={i === 0 || !!it.done}
                        onClick={() => onReorder(stepItem(items, i, -1))}
                    >
                        <ArrowUp16Regular />
                    </IconButton>
                    <IconButton
                        label={t("slot.down")}
                        disabled={!!it.done || i >= open - 1}
                        onClick={() => onReorder(stepItem(items, i, 1))}
                    >
                        <ArrowDown16Regular />
                    </IconButton>
                    <IconButton
                        label={t("slot.remove")}
                        onClick={() => onRemove(it)}
                    >
                        <Dismiss20Regular />
                    </IconButton>
                </li>
                );
            })}
        </>
    );
}

/**
 * An event's Planner project and its own colour (lib/eventStyle.js), both kept on the Google
 * event. Without a colour of its own the event shows its project's colour, else its calendar's.
 */
function EventStyleFields({ value, onChange, disabled = false, calendarColor }) {
    const t = useT();
    const projects = useStore((s) => s.settings.projects);
    const project = projects.find((p) => p.id === value.projectId);
    const colorHex = value.color ? GOOGLE_EVENT_COLORS[value.color] : "";
    return (
        <div className="grid2">
            <Field icon={FIELD_ICON.project} label={t("task.project")}>
                <Select
                    value={value.projectId}
                    disabled={disabled}
                    onChange={(v) => onChange({ projectId: v })}
                    options={[
                        ["", t("event.noProject")],
                        ...(value.projectId && !project
                            ? [[value.projectId, t("event.noProject")]]
                            : []),
                        ...projects.map((p) => [p.id, p.name]),
                    ]}
                />
            </Field>
            <div className="field">
                <span className="field-label row">
                    <span className="field-icon" aria-hidden="true">
                        {FIELD_ICON.color}
                    </span>
                    {t("event.color")}
                </span>
                <ColorPicker
                    value={colorHex}
                    label={t("event.color")}
                    custom={false}
                    disabled={disabled}
                    fallback={
                        project
                            ? { label: t("color.project"), color: project.color }
                            : { label: t("color.calendar"), color: calendarColor }
                    }
                    onChange={(hex) =>
                        onChange({
                            color:
                                Object.keys(GOOGLE_EVENT_COLORS).find(
                                    (k) =>
                                        GOOGLE_EVENT_COLORS[k].toLowerCase() ===
                                        String(hex).toLowerCase(),
                                ) || "",
                        })
                    }
                />
            </div>
        </div>
    );
}

/**
 * The settings of a status event (lib/statusEvents.js): out of office and focus time decline new
 * invitations or not, with a message; a working location is at home, at the office or elsewhere.
 */
function StatusFields({ type, value, onChange }) {
    const t = useT();
    if (type === WORK_LOCATION)
        return (
            <>
                <div className="field">
                    <span className="field-label row">
                        <span className="field-icon" aria-hidden="true">
                            {FIELD_ICON.location}
                        </span>
                        {t("kind.location")}
                    </span>
                    <Segmented
                        label={t("kind.location")}
                        value={value.place}
                        options={PLACES.map((p) => [p, t(`place.${p}`)])}
                        onChange={(place) => onChange({ place })}
                    />
                </div>
                {value.place !== "home" && (
                    <Field icon={FIELD_ICON.location} label={t("status.placeLabel")}>
                        <input
                            className="input"
                            value={value.placeLabel}
                            onChange={(e) =>
                                onChange({ placeLabel: e.target.value })
                            }
                        />
                    </Field>
                )}
            </>
        );
    return (
        <>
            <label className="check">
                <input
                    type="checkbox"
                    checked={value.autoDecline}
                    onChange={(e) =>
                        onChange({ autoDecline: e.target.checked })
                    }
                />
                {t("status.decline")}
            </label>
            {value.autoDecline && (
                <Field icon={FIELD_ICON.description} label={t("status.message")}>
                    <input
                        className="input"
                        value={value.declineMessage}
                        onChange={(e) =>
                            onChange({ declineMessage: e.target.value })
                        }
                    />
                </Field>
            )}
        </>
    );
}

const placeWords = (t) => ({
    home: t("place.home"),
    office: t("place.office"),
    custom: t("place.custom"),
});

function EventPanel({ calId, id, onClose }) {
    const t = useT();
    const locale = useLocale();
    const ev = useStore((s) =>
        s.events.find((e) => e.calId === calId && e.id === id),
    );
    const calendars = useStore((s) => s.calendars);
    const settings = useStore((s) => s.settings);
    const meetings = useStore((s) => s.planning.meetings);
    const tasksMap = useStore((s) => s.tasks);
    const {
        saveEvent,
        deleteEvent,
        respond,
        ask,
        slotItems,
        reorderSlot,
        removeFromSlot,
        addToSlotUndoable,
        writeSlot,
        linkMeeting,
        leaveMeeting,
        reorderMeeting,
        openPanel,
        ownAddresses,
        platform,
        calColor,
        loadSeries,
    } = useStore.getState();
    const [form, setForm] = useState(null);
    const formRef = useRef(form);
    formRef.current = form;
    // The block menu's actions, also here (the calendar opens them with a right-click).
    const [more, setMore] = useState(null);
    const [guestUnread, setGuestUnread] = useState(false);
    const moreBtn = useRef(null);
    const [busy, run] = useBusy();
    // Fields changed here and not saved yet: a reload (the 60 s poll) never overwrites them.
    const dirty = useRef(new Set());
    // Once something was changed here, for the time zone (ZonedTimeFields).
    const [editing, setEditing] = useState(false);
    useEffect(() => {
        if (ev)
            setForm((f) =>
                mergeClean(
                    f,
                    {
                        title: ev.title,
                        start: ev.start,
                        end: ev.end,
                        allDay: ev.allDay,
                        calId: ev.calId,
                        transparency: ev.transparency,
                        description: readableText(ev.description),
                        location: ev.location || "",
                        guests: guestsOf(ev.rawAttendees),
                        project: isSlotEvent(ev, settings.projects)
                            ? slotProject(ev, settings.projects)?.name ||
                              parseSlot(ev.description, ev.title).project ||
                              ""
                            : "",
                        projectId: ev.projectId || "",
                        color: ownColor(ev) || "",
                        autoDecline: !!ev.autoDecline,
                        declineMessage: ev.declineMessage || "",
                        place: ev.place || "home",
                        placeLabel: ev.placeLabel || "",
                        reminders: ownMinutes(ev.reminders),
                        zone: zoneOf(ev),
                        visibility: visibilityOf(ev),
                        meet: !!ev.conferenceData,
                        guestRights: ev.guestRights || DEFAULT_RIGHTS,
                        attachments: ev.attachments || [],
                    },
                    dirty.current,
                ),
            );
    }, [ev, settings.projects]);
    const filesBefore = useRef([]);
    const guestsBefore = useRef([]);
    const edit = (patch) => {
        // The files as they were before the first change here: what is added elsewhere meanwhile stays.
        if (patch.attachments && !dirty.current.has("attachments")) filesBefore.current = form.attachments;
        if (patch.guests && !dirty.current.has("guests")) guestsBefore.current = form.guests;
        for (const k of Object.keys(patch)) dirty.current.add(k);
        setEditing(true);
        setForm((f) => ({ ...f, ...patch }));
    };
    const googleAccounts = useStore((s) => s.accounts.list?.google || NO_ACCOUNTS);
    // An occurrence doesn't carry its rule: the series does. Without it (offline) the field stays away.
    const [series, setSeries] = useState(null);
    // How it repeats, once changed here (lib/eventRepeat.js).
    const [repeat, setRepeat] = useState(null);
    const seriesId = ev ? ev.recurringEventId : null;
    useEffect(() => {
        let live = true;
        setSeries(null);
        if (seriesId) loadSeries(calId, seriesId).then((x) => live && setSeries(x));
        return () => {
            live = false;
        };
    }, [calId, seriesId, loadSeries]);
    // Unsaved changes: closing by hand asks "Wijzigingen weggooien?" first.
    const unsaved = useRef(false);
    unsaved.current = false;
    useLeaveGuard(() => unsaved.current);
    if (!ev || !form)
        return (
            <SidePanel title={t("event.title")} onClose={onClose}>
                <p className="muted">{t("event.gone")}</p>
            </SidePanel>
        );
    const cal = calendars.find((c) => c.id === ev.calId);
    // Out of office, focus time, working location (lib/statusEvents.js): no guests, place or calendar change.
    const status = statusKind(ev);
    const isSlot = isSlotEvent(ev, settings.projects);
    const canEdit =
        (cal ? cal.writable : true) && (ev.organizerSelf || !ev.hasGuests);
    // The project and colour also on an invitation: they stay on your own copy (lib/eventStyle.js).
    const styleable = canStyle({ writable: cal ? cal.writable : true, isSlot });
    // Its own reminders also on an invitation: they are yours alone in Google (lib/eventReminders.js).
    const remindable = canRemind({ writable: cal ? cal.writable : true, isSlot, status });
    // An event moves only between calendars of its own Google account.
    const writable = calendars.filter(
        (c) =>
            c.writable &&
            (c.acct || "main") === calendarAcct(calendars, ev.calId),
    );
    const calendarChoices = calendarOptions(writable, googleAccounts);
    const byKey = Object.fromEntries(
        Object.values(tasksMap)
            .flatMap((v) => v.list)
            .map((x) => [x.key, x]),
    );
    // Every event but a slot can hold linked tasks (planning.meetings), with or without guests.
    const hosts = hostsTasks(ev, settings.projects);
    const linked = hosts ? meetingTasks(meetings, ev, byKey) : [];
    const items = isSlot ? slotItems(ev) : [];
    const projectName = isSlot
        ? slotProject(ev, settings.projects)?.name ||
          parseSlot(ev.description, ev.title).project
        : null;
    // "Timer starten" for an event or slot with a project that tracks time (Wim, 2026-12-10).
    const timer = eventTimer(ev, {
        projects: settings.projects,
        slotProject: isSlot ? projectName || "" : null,
        tasks: isSlot ? items.filter((x) => !x.done).map((x) => x.task) : linked,
    });
    const amAttendee = ev.attendees.some((a) => a.self) && !ev.organizerSelf;
    const guestCount = ev.attendees.filter((a) => !a.self).length;
    // Guests are edited only on your own events (an invitation keeps its list and RSVP), never in the slot calendar.
    const editGuests =
        canEdit &&
        !status &&
        !isSlot &&
        canEditGuests({
            organizerSelf: ev.organizerSelf,
            hasGuests: ev.hasGuests,
        });
    // Google Meet, visibility, time zone and Drive files: not on a slot or a status event.
    const extras = canEdit && !isSlot && !status;
    const own = [
        ...ownAddresses(form.calId),
        ...ev.attendees.filter((a) => a.self).map((a) => a.email),
    ];
    // Project time, a planned routine and a birthday repeat (or don't) by their own rules.
    const repeatable = canEdit && !isSlot && !ev.routineId && !["birthday", "fromGmail"].includes(ev.eventType) && (!seriesId || !!series);
    const kept = repeatable && (seriesId ? seriesRepeat(series, ev, form.allDay || form.zone === zoneOf(ev) ? form.start : rezone(form.start, form.zone, zoneOf(series)), asDates(series, form.allDay)) : { value: NO_REPEAT, start: onZone(form, form.zone).start });
    const newRepeat = repeatable && repeat && !sameRepeat(repeat, kept.value, kept.start) ? repeat : null;
    const problem = canEdit ? rangeProblem(form) || (newRepeat && repeatProblem(newRepeat, kept.start)) || guestUnread : null;
    // Only what was changed here: a change made elsewhere since loading stays.
    const collectChanges = () => {
        const changes = { calId: form.calId };
        if (form.title !== ev.title) changes.title = form.title;
        if (form.transparency !== ev.transparency)
            changes.transparency = form.transparency;
        // Only when they were changed here: right after a save the event can still be the old one.
        if (editGuests && dirty.current.has("guests")) {
            const before = guestsBefore.current;
            // Guests changed elsewhere since the first change here are kept, and don't count as a change.
            if (guestsChanged(before, form.guests)) Object.assign(changes, { guests: form.guests, guestsBefore: before.map(({ name, ...g }) => ({ ...g, displayName: name })) });
        }
        if (
            status &&
            (form.autoDecline !== !!ev.autoDecline ||
                form.declineMessage !== (ev.declineMessage || "") ||
                form.place !== (ev.place || "home") ||
                form.placeLabel !== (ev.placeLabel || ""))
        ) {
            changes.status = {
                autoDecline: form.autoDecline,
                declineMessage: form.declineMessage,
                place: form.place,
                placeLabel: form.placeLabel,
            };
            // A working location is named after its place, as Google Calendar names it.
            if (status === "location")
                changes.title = placeName(
                    { place: form.place, placeLabel: form.placeLabel.trim() },
                    placeWords(t),
                );
        }
        if (
            form.start.getTime() !== ev.start.getTime() ||
            form.end.getTime() !== ev.end.getTime() ||
            form.allDay !== ev.allDay
        )
            Object.assign(changes, {
                start: form.start,
                end: form.end,
                allDay: form.allDay,
            });
        if (newRepeat) changes.repeat = newRepeat;
        // Another time zone is always saved with the times: the clock times stay, the moments change.
        if (extras && !form.allDay && form.zone !== zoneOf(ev))
            Object.assign(changes, { zone: form.zone, start: form.start, end: form.end, allDay: false });
        if (extras) {
            if (form.visibility !== visibilityOf(ev)) changes.visibility = form.visibility;
            if (form.meet !== !!ev.conferenceData) changes.conferenceData = form.meet ? newMeet() : null;
            const now = ev.attachments || [];
            const files = dirty.current.has("attachments") ? rebaseAttachments(filesBefore.current, form.attachments, now) : now;
            if (!sameAttachments(files, now)) changes.attachments = files;
        }
        if (editGuests && !sameRights(form.guestRights, ev.guestRights || DEFAULT_RIGHTS)) changes.guestRights = form.guestRights;
        if (!isSlot && form.description !== readableText(ev.description))
            changes.description = storedText(form.description, ev.description);
        if (!isSlot && !status && form.location !== (ev.location || ""))
            changes.location = form.location.trim();
        if (remindable && !sameMinutes(form.reminders, ownMinutes(ev.reminders)))
            changes.reminders = form.reminders;
        if (
            !isSlot &&
            (form.projectId !== (ev.projectId || "") ||
                form.color !== (ownColor(ev) || ""))
        )
            changes.style = {
                projectId: form.projectId || null,
                color: form.color || null,
            };
        return changes;
    };
    const slotRenamed = isSlot && form.project !== (projectName || "");
    // Opslaan is greyed out until something here differs from the event.
    const changed = hasChanges(ev, collectChanges()) || slotRenamed;
    unsaved.current = changed;
    const saveNow = async () => {
        if (problem) return;
        const saved = await saveEvent(ev, collectChanges());
        if (!saved) return;
        // A slot's project is its name: written with Opslaan like every other field of the panel.
        if (
            slotRenamed &&
            !(await writeSlot(
                saved === true ? ev : saved,
                saved === true ? items : slotItems(saved),
                form.project,
            ))
        )
            return;
        // What was typed while it was being sent is still to save.
        savedFields(dirty.current, form, formRef.current);
        guestsBefore.current = form.guests;
        filesBefore.current = form.attachments;
        setRepeat((r) => (r === repeat ? null : r));
    };
    const save = () => run(saveNow);
    // Ja / Nee / Misschien: asked once, then the answer is sent and the other changes here saved
    // with it, so nothing is left for Opslaan (that would ask about telling the guests again).
    const rsvpOptions = [
        ["accepted", t("rsvp.yes")],
        ["declined", t("rsvp.no")],
        ["tentative", t("rsvp.maybe")],
    ];
    const answer = (response, label) =>
        run(async () => {
            const ok = await ask({
                title: t("rsvp.sendTitle"),
                body: t("rsvp.sendBody", { answer: label }),
                options: [{ value: true, label: t("rsvp.send"), primary: true }],
                cancel: true,
            });
            if (!ok || !(await respond(ev, response))) return;
            useStore.getState().toast(t("rsvp.sent"));
            if (changed) await saveNow();
        });
    const kind = status
        ? t(`kind.${status}`)
        : isSlot
        ? t("kind.slot")
        : ev.hasGuests
          ? t("kind.meeting")
          : t("kind.event");
    const { splitSlot, fitSlot } = useStore.getState();
    const menuRun = {
        split: () => splitSlot(ev),
        fit: () => fitSlot(ev),
    };
    const menuItems = blockMenu({
        kind: status || (isSlot ? "slot" : ev.hasGuests ? "meeting" : "event"),
        allDay: ev.allDay,
        writable: canEdit,
        tasks: items.length,
    }).map((a) => ({ id: a, label: t(`menu.${a}`), run: menuRun[a] }));
    // Its weather, for the times and the place as they are here; project time has no place of its own.
    const weather = (
        <WeatherTag
            item={eventHasWeather(ev) && !rangeProblem(form) ? { start: form.start, end: form.end, allDay: form.allDay, location: isSlot ? "" : form.location } : null}
        />
    );
    return (
        <SidePanel title={kind} onClose={onClose}>
            <PanelActions
                more={
                    <>
                        {ev.htmlLink && (
                            <IconButton
                                label={t("event.openGoogle")}
                                onClick={() =>
                                    platform.openExternal(ev.htmlLink)
                                }
                            >
                                <Open16Regular />
                            </IconButton>
                        )}
                        {menuItems.length > 0 && (
                            <IconButton
                                label={t("menu.more")}
                                aria-haspopup="menu"
                                aria-expanded={!!more}
                                ref={moreBtn}
                                onClick={(e) => {
                                    const r =
                                        e.currentTarget.getBoundingClientRect();
                                    setMore({ x: r.left, y: r.top });
                                }}
                            >
                                <MoreHorizontal20Regular />
                            </IconButton>
                        )}
                        {more && (
                            <BlockMenu
                                at={more}
                                items={menuItems}
                                label={kind}
                                onClose={(back) => {
                                    setMore(null);
                                    if (back) moreBtn.current?.focus();
                                }}
                            />
                        )}
                    </>
                }
                danger={
                    canEdit && (
                        <IconButton
                            label={t("common.delete")}
                            className="icon-btn danger"
                            onClick={() => deleteEvent(ev)}
                        >
                            <Delete20Regular />
                        </IconButton>
                    )
                }
            >
                {(canEdit || styleable || remindable) && (
                    <button
                        type="button"
                        className="btn primary"
                        disabled={busy || !!problem || !changed}
                        aria-busy={busy || undefined}
                        onClick={save}
                    >
                        {t("common.save")}
                    </button>
                )}
                {timer && (
                    <button
                        type="button"
                        className="btn"
                        onClick={() =>
                            openPanel({ type: "new", kind: "timer", timer })
                        }
                    >
                        <Play16Filled /> {t("timer.start")}
                    </button>
                )}
            </PanelActions>
            {/* A slot's name is its project's: the project is chosen instead; a working location's its place. */}
            {!isSlot && status !== "location" && (
                <TitleInput
                    label={t("event.name")}
                    placeholder={t("event.titleHint")}
                    value={form.title}
                    disabled={!canEdit}
                    onChange={(title) => edit({ title })}
                />
            )}
            {isSlot && (
                <Field icon={FIELD_ICON.project} label={t("task.project")}>
                    <Select
                        value={form.project}
                        onChange={(v) => edit({ project: v })}
                        options={[
                            ...(settings.projects.some(
                                (p) => p.name === projectName,
                            )
                                ? []
                                : [[projectName || "", projectName || t("slot.noProject")]]),
                            ...settings.projects.map((p) => [p.name, p.name]),
                        ]}
                    />
                </Field>
            )}
            {/* Under the title one state (Wim, 2026-12-12): your answer to an invitation, or a
                slot's progress. */}
            {amAttendee && (
                <div className="row title-meta">
                    <StateButton
                        label={t("event.going")}
                        value={ev.selfResponse}
                        options={rsvpOptions.map(([k, l]) => [
                            k,
                            l,
                            { accepted: "green", declined: "red", tentative: "yellow" }[k],
                        ])}
                        onChange={(v) =>
                            v !== ev.selfResponse &&
                            answer(v, rsvpOptions.find(([k]) => k === v)[1])
                        }
                    />
                </div>
            )}
            {isSlot && items.length > 0 && (
                <p className="muted small" style={{ margin: 0 }}>
                    {t("slot.progress", {
                        done: items.filter((x) => x.done).length,
                        n: items.length,
                    })}
                </p>
            )}
            {/* The date and time first, in a card without a heading (never "Wanneer"). */}
            <FormCard>
            {canEdit ? (
                <>
                <ZonedTimeFields
                    value={form}
                    zone={extras ? form.zone : null}
                    editing={editing || !!repeat}
                    onChange={(v) => edit({ start: v.start, end: v.end, allDay: v.allDay, zone: v.zone || form.zone })}
                    allowAllDay={!isSlot}
                    datePlace={weather}
                />
                {repeatable && (
                    <RepeatFields value={newRepeat || kept.value} onChange={setRepeat} start={kept.start} other={kept.value.kind === "other"} />
                )}
                </>
            ) : (
                <div className="row">
                <p style={{ margin: 0 }}>
                    {ev.allDay
                        ? longDay(ev.start, locale) + (isMultiDay(ev) ? ` – ${longDay(lastDay(ev.end), locale)}` : "")
                        : `${longDay(ev.start, locale)}, ${fmtTime(ev.start)} – ${isMultiDay(ev) ? `${longDay(ev.end, locale)}, ` : ""}${fmtTime(ev.end)}`}
                </p>
                {weather}
                </div>
            )}
            </FormCard>
            {(canEdit || (!isSlot && status !== "location")) && (
                <FormCard>
            {canEdit && status && (
                <StatusFields
                    type={ev.eventType}
                    value={form}
                    onChange={edit}
                />
            )}
            {canEdit && !status && (
                <div className="grid2">
                    <Field icon={FIELD_ICON.calendar} label={t("event.calendar")}>
                        <Select
                            value={form.calId}
                            onChange={(v) => edit({ calId: v })}
                            disabled={ev.hasGuests && !ev.organizerSelf}
                            options={calendarChoices}
                        />
                    </Field>
                    <div className="field">
                        <span className="field-label row">
                            <span className="field-icon" aria-hidden="true">
                                {FIELD_ICON.availability}
                            </span>
                            {t("event.showAs")}
                        </span>
                        <Segmented
                            label={t("event.showAs")}
                            value={form.transparency}
                            options={[
                                ["opaque", t("event.busy")],
                                ["transparent", t("event.free")],
                            ]}
                            onChange={(v) => edit({ transparency: v })}
                        />
                    </div>
                </div>
            )}
            {extras && <VisibilityField value={form.visibility} onChange={(visibility) => edit({ visibility })} />}
            {!isSlot && status !== "location" && (
                <EventStyleFields
                    value={form}
                    onChange={edit}
                    disabled={!styleable}
                    calendarColor={calColor(form.calId)}
                />
            )}
                </FormCard>
            )}
            {!isSlot &&
                (ev.joinLink ||
                    editGuests ||
                    ev.hasGuests ||
                    canEdit ||
                    ev.location ||
                    (ev.attachments || []).length > 0 ||
                    remindable ||
                    ev.description) && (
                    <FormCard title={t("event.details")}>
            {ev.joinLink && (
                <button
                    type="button"
                    className="btn"
                    onClick={() => platform.openExternal(ev.joinLink)}
                    style={{ alignSelf: "flex-start" }}
                >
                    <Video16Regular /> {t("event.join")}
                </button>
            )}
            {extras && (ev.conferenceData || canMeet(calendars.find((c) => c.id === form.calId))) && (
                <label className="check">
                    <input type="checkbox" checked={form.meet} onChange={(e) => edit({ meet: e.target.checked })} />
                    {callName(ev)}
                </label>
            )}
            {editGuests ? (
                <GuestEditor
                    guests={form.guests}
                    onChange={(guests) => edit({ guests })}
                    own={own}
                    onUnread={setGuestUnread}
                    rights={form.guestRights}
                    onRights={(guestRights) => edit({ guestRights })}
                />
            ) : (
                guestCount > 0 && (
                    <div>
                        <p className="muted small" style={{ margin: 0 }}>
                            {guestCount === 1
                                ? t("event.guests1")
                                : t("event.guests", { n: guestCount })}
                        </p>
                        {guestsOf(ev.rawAttendees).length > 0 && (
                            <ul className="guest-names">
                                {guestsOf(ev.rawAttendees).map((g) => (
                                    <li key={g.email} title={g.name ? g.email : undefined}>
                                        {g.name || g.email}
                                    </li>
                                ))}
                            </ul>
                        )}
                    </div>
                )
            )}
            {!isSlot && !status && canEdit && (
                <LocationInput
                    value={form.location}
                    onChange={(location) => edit({ location })}
                />
            )}
            {!isSlot && !canEdit && ev.location && (
                <button
                    type="button"
                    className="btn subtle"
                    style={{ alignSelf: "flex-start", gap: 8, textAlign: "start" }}
                    title={t("event.openMaps")}
                    onClick={() => platform.openExternal(placeUrl(ev.location))}
                >
                    <span className="field-icon" aria-hidden="true">
                        {FIELD_ICON.location}
                    </span>
                    <span>{ev.location}</span>
                </button>
            )}
            {remindable && (
                <ReminderField
                    value={form.reminders}
                    defaults={defaultMinutes(cal)}
                    allDay={form.allDay}
                    max={room(ev.reminders)}
                    onChange={(reminders) => edit({ reminders })}
                />
            )}
            {!isSlot && canEdit && (
                <Field icon={FIELD_ICON.description} label={t("event.description")}>
                    <LinkTextArea
                        value={form.description}
                        onChange={(description) => edit({ description })}
                    />
                </Field>
            )}
            {!isSlot && !canEdit && ev.description && (
                <Field icon={FIELD_ICON.description} label={t("event.description")}>
                    <LinkTextArea value={readableText(ev.description)} label={t("event.description")} readOnly />
                </Field>
            )}
            {!isSlot && (
                <Attachments
                    value={extras ? form.attachments : ev.attachments || []}
                    saved={ev.attachments || []}
                    onChange={extras ? (attachments) => edit({ attachments }) : null}
                />
            )}
                    </FormCard>
                )}
            {isSlot && remindable && (
                <ReminderField
                    value={form.reminders}
                    defaults={defaultMinutes(cal)}
                    allDay={form.allDay}
                    max={room(ev.reminders)}
                    onChange={(reminders) => edit({ reminders })}
                />
            )}
            {isSlot && (
                <LinkedSection
                    title={t("slot.tasks")}
                    add={
                        <TaskPicker
                            exclude={items.map((x) => x.key)}
                            projectId={
                                (settings.projects.find(
                                    (p) => p.name === form.project,
                                ) || {}).id || null
                            }
                            onPick={(task) => addToSlotUndoable(task, ev, items.length)}
                            label={t("slot.add")}
                        />
                    }
                >
                    <LinkedTasks
                        items={items}
                        slot={ev}
                        ownProject={
                            (settings.projects.find(
                                (p) => p.name === form.project,
                            ) || {}).id || null
                        }
                        onOpen={(it) =>
                            it.task && openPanel({ type: "task", key: it.key })
                        }
                        onReorder={(list) => reorderSlot(ev, list)}
                        onRemove={(it) => removeFromSlot(it.task || it, ev)}
                    />
                </LinkedSection>
            )}
            {canLinkNote({
                writable: styleable,
                isSlot,
                status,
                notes: notesOfProject(settings.projects, ev.projectId),
            }) && <MeetingNoteSection ev={ev} />}
            {hosts && (
                <LinkedSection
                    title={t("meeting.tasks")}
                    add={
                        <TaskPicker
                            exclude={linked.map((x) => x.key)}
                            projectId={form.projectId || null}
                            onPick={(task) => linkMeeting(task, ev)}
                            label={t("meeting.add")}
                        />
                    }
                >
                    <LinkedTasks
                        items={linked}
                        slot={ev}
                        ownProject={form.projectId || null}
                        onOpen={(task) =>
                            openPanel({ type: "task", key: task.key })
                        }
                        onReorder={(list) =>
                            reorderMeeting(
                                ev,
                                list.map((x) => x.key),
                            )
                        }
                        onRemove={(task) => leaveMeeting(task)}
                    />
                </LinkedSection>
            )}
        </SidePanel>
    );
}

/**
 * The meeting note of an event whose project has a meeting notes database (lib/meetingNotes.js):
 * linked, its title (opens it in Notion) and a remove button; else a list of the database's notes
 * to link (that day first) and Nieuw verslag. Both write at once, on your own copy of the event.
 */
function MeetingNoteSection({ ev }) {
    const t = useT();
    const locale = useLocale();
    const { setMeetingNote, createMeetingNote, meetingNoteChoices, platform } =
        useStore.getState();
    const [choices, setChoices] = useState(null);
    const [busy, run] = useBusy();
    const linked = !!ev.noteId;
    // Read again for another event or project and after unlinking, not on every reload of the event.
    const evRef = useRef(ev);
    evRef.current = ev;
    const { calId, id, projectId } = ev;
    useEffect(() => {
        if (linked) return undefined;
        let live = true;
        meetingNoteChoices(evRef.current, projectId).then(
            (list) => live && setChoices(list),
            () => live && setChoices([]),
        );
        return () => {
            live = false;
        };
    }, [calId, id, projectId, linked, meetingNoteChoices]);
    const day = (d) =>
        d ? d.toLocaleDateString(locale, { day: "numeric", month: "short" }) : "";
    return (
        <LinkedSection
            title={t("note.title")}
            add={
                !linked && (
                    <>
                        <li className="list-row add-row">
                            <Add20Regular aria-hidden="true" />
                            <Select
                                className="add-select"
                                label={t("note.link")}
                                placeholder={choices ? t("note.link") : t("common.loading")}
                                value=""
                                disabled={busy || !choices || !choices.length}
                                onChange={(v) => {
                                    const n = choices.find((x) => x.id === v);
                                    if (n) run(() => setMeetingNote(ev, { id: n.id, title: n.title }));
                                }}
                                options={(choices || []).map((n) => [
                                    n.id,
                                    n.date ? `${n.title || t("event.untitled")} · ${day(n.date)}` : n.title || t("event.untitled"),
                                ])}
                            />
                        </li>
                        <li className="list-row">
                            <button
                                type="button"
                                className="btn subtle grow"
                                style={{ justifyContent: "flex-start" }}
                                disabled={busy}
                                aria-busy={busy || undefined}
                                onClick={() => run(() => createMeetingNote(ev, ev.projectId))}
                            >
                                {t("note.new")}
                            </button>
                        </li>
                    </>
                )
            }
        >
            {linked && (
                <li className="list-row">
                    <button
                        type="button"
                        className="btn subtle grow"
                        style={{ justifyContent: "space-between", gap: 8, minWidth: 0 }}
                        onClick={() => platform.openExternal(noteUrl(ev.noteId))}
                    >
                        <span className="ellipsis">{ev.noteTitle || t("event.untitled")}</span>
                        <Open16Regular aria-hidden="true" style={{ flex: "none" }} />
                    </button>
                    <IconButton
                        label={t("note.unlink")}
                        disabled={busy}
                        onClick={() => run(() => setMeetingNote(ev, null))}
                    >
                        <Dismiss20Regular />
                    </IconButton>
                </li>
            )}
        </LinkedSection>
    );
}

function TaskPanel({ taskKey, plan = false, onClose }) {
    const t = useT();
    // Opened with the calendar button (Inplannen): the Planning card comes into view, its day focused.
    const planRef = useFocusPlan(plan);
    const locale = useLocale();
    const dur = useDuration();
    const task = useStore((s) => s.findTask(taskKey));
    const schemas = useStore((s) => s.schemas);
    const entries = useStore((s) => s.entries);
    const { updateTask, unplan, clickupStatuses, platform, projectOfTask } =
        useStore.getState();
    const [statuses, setStatuses] = useState([]);
    const [busy, run] = useBusy();
    const now = useStore((s) => s.now);
    const events = useStore((s) => s.events);
    const projects = useStore((s) => s.settings.projects);
    const meetingLink = useStore((s) =>
        task ? s.planning.meetings[task.key] || null : null,
    );
    // Re-render when Google Tasks times connect: they decide whether Google's deadline is editable.
    useStore((s) => !!s.gtaskTimes?.connected);
    // A Notion task's simple properties, edited here as on Android (TaskProps.EDITABLE): not the
    // title, status, planning or deadline (own fields) and not relations (shown, not edited).
    const propDefsOf = (x) => {
        const schema =
            x && x.src === "notion" ? useStore.getState().schemas[x.db] : null;
        return schema
            ? taskFieldDefs(schema, {
                  planning: x.planningProp,
                  deadline: x.deadlineProp,
              }).filter((d) => d.type !== "status" && d.type !== "relation")
            : [];
    };
    // Everything here is a draft until "Opslaan" (Wim, 2026-12-04: save live only where that makes
    // sense): title, notes, status, deadline and planning. Nothing goes to Notion, ClickUp, Google or
    // the calendar while a field is typed in.
    const savedOf = (x) => {
        const own = taskTimes(x);
        const slot = useStore.getState().hostsOf(x).slots[0];
        // A task in a slot without a planning of its own has the slot's times.
        const times =
            own ||
            (slot
                ? {
                      start: new Date(slot.ev.start),
                      end: new Date(slot.ev.end),
                      allDay: false,
                  }
                : null);
        return {
            title: x.title,
            notes: x.notes || "",
            status: x.status ? x.status.name : "",
            dlDay: x.deadline ? ymd(parseAny(x.deadline)) : "",
            dlTime:
                x.deadline && !isDateOnly(x.deadline)
                    ? hm(parseAny(x.deadline))
                    : "",
            when: whenFields(times, !!own && noEnd(x)),
            slotId: slot ? slot.ev.id : "",
            leaveMeeting: false,
            // Only the properties changed here; the rest show the task's own values (propValues).
            props: {},
        };
    };
    const [draft, setDraft] = useState(() => (task ? savedOf(task) : null));
    const draftRef = useRef(draft);
    draftRef.current = draft;
    // The fields changed here: a reload (the 60 s poll) never overwrites them.
    const touched = useRef(new Set());
    const edit = (patch) => {
        for (const k of Object.keys(patch)) touched.current.add(k);
        setDraft((d) => ({ ...d, ...patch }));
    };
    useEffect(() => {
        if (!task) return;
        const saved = savedOf(task);
        setDraft((d) =>
            d
                ? Object.fromEntries(
                      Object.keys(saved).map((k) => [
                          k,
                          touched.current.has(k) ? d[k] : saved[k],
                      ]),
                  )
                : saved,
        );
    }, [task, events, meetingLink]);
    // The database's properties, for the editable ones.
    useEffect(() => {
        if (task && task.src === "notion" && !schemas[task.db])
            useStore
                .getState()
                .schemaFor(task.db, false, task.acct)
                .catch(() => {});
    }, [task, schemas]);
    useEffect(() => {
        if (task && task.src === "clickup" && task.listId)
            clickupStatuses(task.listId, task.acct).then(setStatuses, () =>
                setStatuses([]),
            );
    }, [task, clickupStatuses]);
    const pageTitles = useStore((s) => s.pageTitles);
    // People show their names, never an id: the page's own, else the workspace's users list.
    const peopleNames = usePeopleNames();
    const unnamedPeople =
        !!task &&
        task.src === "notion" &&
        Object.values(task.properties || {}).some(
            (p) =>
                p &&
                p.type === "people" &&
                (p.people || []).some((u) => u && !u.name),
        );
    const peopleAcct = (task && task.acct) || "0";
    useEffect(() => {
        if (unnamedPeople)
            useStore
                .getState()
                .loadPeople(peopleAcct)
                .catch(() => {});
    }, [unnamedPeople, peopleAcct]);
    // Relation properties show the related pages' titles (Wim, 2026-12-04).
    const relProps = useMemo(
        () =>
            task && task.src === "notion"
                ? Object.entries(task.properties || {}).filter(
                      ([, p]) =>
                          p &&
                          p.type === "relation" &&
                          (p.relation || []).length,
                  )
                : [],
        [task],
    );
    useEffect(() => {
        if (!relProps.length) return;
        const keys = new Map();
        for (const [, p] of relProps)
            for (const r of p.relation)
                keys.set(pageKey(r.id), task.acct || "0");
        useStore.getState().loadPageTitles(keys);
    }, [relProps, task]);
    // A Notion task's page text and a ClickUp task's details, read-only (Wim, 2026-12-12), read once
    // when the panel opens.
    const [body, setBody] = useState(null);
    const [cu, setCu] = useState(null);
    const bodyKey =
        task && (task.src === "notion" || task.src === "clickup") ? task.key : null;
    useEffect(() => {
        setBody(null);
        setCu(null);
        if (!bodyKey) return undefined;
        let live = true;
        const found = useStore.getState().findTask(bodyKey);
        if (found && found.src === "notion")
            useStore
                .getState()
                .loadPageBody(found)
                .then((b) => live && setBody(b));
        else if (found)
            useStore
                .getState()
                .loadClickUpDetails(found)
                .then((d) => {
                    if (!live) return;
                    setCu(d);
                    setBody(d && d.body);
                });
        return () => {
            live = false;
        };
    }, [bodyKey]);
    // Unsaved changes: closing by hand asks "Wijzigingen weggooien?" first.
    const unsaved = useRef(false);
    unsaved.current = false;
    useLeaveGuard(() => unsaved.current);
    if (!task || !draft)
        return (
            <SidePanel title={t("task.panel")} onClose={onClose}>
                <p className="muted">{t("task.gone")}</p>
            </SidePanel>
        );
    const saved = savedOf(task);
    const project = projectOfTask(task);
    const schema = task.src === "notion" ? schemas[task.db] : null;
    // { name, color }: the colour of its icon on the status button.
    const statusOptions =
        task.src === "notion"
            ? (
                  (schema && schema.props.find((p) => p.type === "status")) || {
                      options: [],
                  }
              ).options.map((o) => ({ name: o.name, color: o.color }))
            : statuses.map((s) => ({ name: s.name, color: s.color }));
    const taskEntries = entriesOfTask(entries, task);
    const logged = taskEntries.reduce(
        (m, e) => m + ((e.end || new Date()) - e.start) / 60000,
        0,
    );
    const editedNames = new Set(propDefsOf(task).map((d) => d.name));
    const simpleProps =
        task.src === "notion"
            ? Object.entries(task.properties || {}).filter(
                  ([name, p]) =>
                      !editedNames.has(name) &&
                      ![
                          "title",
                          "status",
                          "date",
                          "relation",
                          "formula",
                          "rollup",
                          "created_by",
                          "last_edited_by",
                          "created_time",
                          "last_edited_time",
                          "files",
                          "button",
                          "unique_id",
                          "verification",
                      ].includes(p.type) &&
                      name !== task.planningProp &&
                      (p.type === "people"
                          ? (p.people || []).length > 0
                          : propText(p)),
              )
            : [];
    const gtasks = task.src === "gtasks";
    // A repeating Google task only Google's sync service shows: the Tasks API can't change it.
    const gOnly = gtasks && !!task.gOnly;
    // Ticked off from here only where its service can hold "done" (lib/taskCompletion.js).
    const canTick = useStore.getState().canComplete(task);
    // What the service can't hold is read-only (Wim, 2026-12-04): the planning and the deadline
    // show as text where Planner can't write them, a day without a time where only that goes.
    const planAccess = useStore.getState().planAccess(task);
    const dlAccess = useStore.getState().deadlineAccess(task);
    // Google's deadline comes with every task; writing it needs Google Tasks times (dlAccess).
    const hasDeadline =
        !task.calendarOnly &&
        (task.src !== "notion" ||
            !!task.deadlineProp ||
            task.dueWhere === "planner");
    const dlEditable = hasDeadline && dlAccess !== "none";
    const deadlineTime = dlAccess === "all" && hasDeadline;
    const canPlan = planAccess !== "none";
    // No line for a day-only planning (Wim, 2026-12-04: no help text); the read-only fields already say it.
    const whenHint = task.planWhere === "none" ? null : gOnly
        ? "gtasks.repeatingOnly"
        : gtasks && task.gRecurring && task.planWhere === "service"
          ? "gtasks.repeatingWhen"
          : null;
    // ClickUp's start date, unless it already is the planning or the deadline here.
    const cuStart =
        cu && ![task.planField, task.dueField].includes("start_date")
            ? cu.start
            : null;
    const { when, slotId } = draft;
    const meeting = meetingLink
        ? events.find(
              (ev) =>
                  ev.calId === meetingLink.cal && ev.id === meetingLink.ev,
          ) || null
        : null;
    const slots = project
        ? slotChoices(events, {
              projects,
              projectName: project.name,
              now: new Date(now),
              currentId: saved.slotId || null,
          })
        : [];
    const moreSlots = slotChoicesMore(events, { projects, projectName: project ? project.name : "", now: new Date(now) }).map((ev) => ({ ev, project: slotProject(ev, projects)?.name || "" }));
    const slotEv = (id) =>
        id
            ? events.find((x) => x.id === id && isSlotEvent(x, projects)) || null
            : null;
    const whenPlan = planOf(when);
    const planned = canPlan
        ? planChange(saved.when, when, saved.slotId || null, slotId || null)
        : { kind: "none" };
    const changes = {};
    if (!gOnly && draft.title.trim() && draft.title !== saved.title)
        changes.title = draft.title;
    if (gtasks && !gOnly && draft.notes !== saved.notes)
        changes.notes = draft.notes;
    const propDefs = propDefsOf(task);
    const savedProps = Object.fromEntries(
        propDefs.map((d) => [
            d.name,
            parsePropertyValue(d.type, (task.properties || {})[d.name]),
        ]),
    );
    const propValues = { ...savedProps, ...draft.props };
    const props = changedProperties(propDefs, savedProps, propValues);
    if (Object.keys(props).length) changes.props = props;
    if (draft.status !== saved.status && draft.status)
        changes.status = draft.status;
    if (
        dlEditable &&
        (draft.dlDay !== saved.dlDay ||
            (deadlineTime && draft.dlTime !== saved.dlTime))
    )
        changes.deadline = deadlineTime
            ? deadlineValue(draft.dlDay, draft.dlDay ? draft.dlTime : "")
            : draft.dlDay || null;
    const changed =
        Object.keys(changes).length > 0 ||
        planned.kind !== "none" ||
        (draft.leaveMeeting && !!meetingLink);
    unsaved.current = changed;
    const save = (e) => {
        if (e) e.preventDefault();
        // The fields and the planning are written apart; one "Ongedaan maken" puts both back.
        return run(() => useStore.getState().undoTogether(async (tell) => {
            if (!changed) return true;
            if (whenPlan.kind === "invalid") return false;
            const st = useStore.getState();
            // "Ongedaan maken" puts every saved field back as it was (lib/undoEdits.js).
            const undo = taskRevert(changes, {
                title: saved.title,
                notes: saved.notes,
                status: saved.status,
                deadline: deadlineTime
                    ? deadlineValue(saved.dlDay, saved.dlDay ? saved.dlTime : "")
                    : saved.dlDay || null,
                props: changes.props
                    ? changedProperties(propDefs, propValues, savedProps)
                    : null,
            });
            if (
                Object.keys(changes).length &&
                !(await updateTask(task, { ...changes, undo }, tell))
            )
                return false;
            if (draft.leaveMeeting && meetingLink) st.unlinkMeeting(task.key);
            if (planned.kind === "slot") {
                const ev = slotEv(planned.id);
                if (ev) await st.snapIntoSlot(task, ev, null, tell);
            } else if (planned.kind === "unplan") await unplan(task, tell);
            else if (planned.kind === "allDay") {
                // Refused: the form keeps the new day, to try again.
                if (!(await st.planAt(task, planned.start, 0, true, 1 + (planned.days || 0), tell))) return false;
            } else if (planned.kind === "timed" && !(await st.planAt(task, planned.start, planned.minutes, false, 1, tell, !!saved.slotId && !slotId))) return false;
            // What was typed while it was being sent is still to save.
            savedFields(touched.current, draft, draftRef.current);
            setDraft((d) => mergeClean(d, savedOf(st.findTask(task.key) || task), touched.current));
            return true;
        }));
    };
    const pickDay = (day) => {
        let next = withDay(when, day);
        const slot = slotEv(slotId);
        // Out of its slot onto a day of its own: it keeps the length it has in the slot.
        if (slot && day && next.start)
            next = withStart(
                {
                    ...next,
                    days: 0,
                    end: hm(
                        addMinutes(
                            parseAny(`${day}T${next.start}`),
                            useStore.getState().ownMinutes(task),
                        ),
                    ),
                },
                next.start,
            );
        edit({
            when: next,
            ...(slot && (!day || ymd(new Date(slot.start)) !== day)
                ? { slotId: "" }
                : {}),
        });
    };
    const pickSlot = (id) => {
        const ev = slotEv(id);
        if (ev)
            return edit({
                slotId: id,
                when: whenFields({
                    start: new Date(ev.start),
                    end: new Date(ev.end),
                    allDay: false,
                }),
            });
        // "Geen": the task stays at the slot's start with its own length.
        const cur = slotEv(slotId);
        edit({
            slotId: "",
            ...(cur
                ? {
                      when: whenFields({
                          start: new Date(cur.start),
                          end: addMinutes(
                              new Date(cur.start),
                              useStore.getState().ownMinutes(task),
                          ),
                          allDay: false,
                      }),
                  }
                : {}),
        });
    };
    const remove = async () => {
        const ok = await useStore.getState().ask({
            title: t("gtasks.deleteTitle"),
            // As an event's delete: what happens to it in the service.
            body:
                task.src === "notion"
                    ? t("task.deleteBodyNotion", { title: task.title })
                    : t("task.deleteBody", {
                          title: task.title,
                          service: t(`service.${task.src}`),
                      }),
            options: [
                {
                    value: true,
                    label: t("common.delete"),
                    danger: true,
                    primary: true,
                },
            ],
            cancel: true,
        });
        if (ok && (await useStore.getState().deleteTask(task))) onClose();
    };
    const openLabel =
        task.src === "notion"
            ? "task.openNotion"
            : gtasks
              ? "task.openGoogleTasks"
              : "task.openClickUp";
    // The deadline as the coloured label shows it (late, today or tomorrow, later), from what is filled in.
    const dlShown = dlEditable
        ? deadlineTime
            ? draft.dlDay && deadlineValue(draft.dlDay, draft.dlTime)
            : draft.dlDay
        : task.deadline;
    // The deadline's label beside its date (Wim, 2026-12-12), only when it adds something: late,
    // today or tomorrow. A later deadline's label would only repeat the date.
    const dlUrgent =
        dlShown && !task.done && deadlineLabel(dlShown, new Date())?.urgency !== "later";
    const dlChip = dlUrgent ? (
        <span className="chips dl-beside">
            <DeadlineChip value={dlShown} />
        </span>
    ) : null;
    const noTimeDeadline =
        hasDeadline &&
        !deadlineTime &&
        (dlEditable ? (
            <Field icon={FIELD_ICON.deadline} label={t("task.day")}>
                <DateInput
                    value={draft.dlDay}
                    onChange={(day) => edit({ dlDay: day })}
                />
            </Field>
        ) : (
            <Field icon={FIELD_ICON.deadline} label={t("task.day")}>
                <span className="input" aria-readonly="true">
                    {task.deadline
                        ? `${fmtDate(parseAny(task.deadline), locale)}${isDateOnly(task.deadline) ? "" : `, ${fmtTime(parseAny(task.deadline))}`}`
                        : t("common.none")}
                </span>
            </Field>
        ));
    return (
        <SidePanel title={t("task.panel")} onClose={onClose}>
            <PanelActions
                more={
                    <IconButton
                        label={t(openLabel)}
                        onClick={() => platform.openExternal(task.url)}
                    >
                        <Open16Regular />
                    </IconButton>
                }
                danger={
                    // Every source (Wim, 2026-12-05): Google Tasks and ClickUp delete, Notion archives.
                    !gOnly && (
                        <IconButton
                            label={t("common.delete")}
                            className="icon-btn danger"
                            onClick={remove}
                        >
                            <Delete20Regular />
                        </IconButton>
                    )
                }
            >
                <button
                    type="submit"
                    form="task-form"
                    className="btn primary"
                    disabled={busy || !changed || whenPlan.kind === "invalid"}
                    aria-busy={busy || undefined}
                >
                    {t("common.save")}
                </button>
                {/* Ticking off, after "Taak voltooien?", for every source that can hold it (Wim, 2026-12-06). */}
                {canTick && (
                    <button
                        type="button"
                        className="btn"
                        disabled={busy}
                        onClick={() =>
                            useStore
                                .getState()
                                // What was changed here is saved first (as on Android).
                                .tickOff(task, () => save())
                                .then((ok) => ok && onClose())
                        }
                    >
                        <Checkmark16Regular /> {t("gtasks.complete")}
                    </button>
                )}
                {project && project.time && (
                    <button
                        type="button"
                        className="btn"
                        onClick={() =>
                            useStore
                                .getState()
                                .openPanel({ type: "new", kind: "timer", task })
                        }
                    >
                        <Play16Filled /> {t("timer.start")}
                    </button>
                )}
            </PanelActions>
            <PanelForm id="task-form" onSubmit={save}>
                {/* The title itself is edited in place (Wim, 2026-12-05), read-only where the service can't change it. */}
                <TitleInput
                    label={t("task.title")}
                    placeholder={t("event.titleHint")}
                    value={draft.title}
                    readOnly={gOnly}
                    onChange={(title) => edit({ title })}
                />
                {/* Under the title: the project and, beside it, the status as a menu button (Wim, 2026-12-12). */}
                <div className="row title-meta">
                    {/* The status first, then the project (Wim, 2026-12-12). */}
                    {statusOptions.length > 0 && (
                        <StatusButton
                            value={draft.status}
                            options={statusOptions}
                            onChange={(v) => edit({ status: v })}
                        />
                    )}
                    <ProjectLine project={project && { ...project, name: taskPlaceName(task, project) }} place={task.src} />
                    <PriorityChip value={task.src === "clickup" ? task.priority : null} />
                </div>
                {task.src === "clickup" && task.tags && task.tags.length > 0 && (
                    <div className="chips" aria-label={t("facet.tags")}>
                        {task.tags.map((x) => (
                            <span key={x} className="chip-label tag">
                                {x}
                            </span>
                        ))}
                    </div>
                )}
                {/* Deadline and planning each in their own card (Wim, 2026-12-12); the deadline's label
                    is coloured by the time left (lib/deadlineLabel.js). */}
                {hasDeadline && (
                    <FormCard title={t("task.deadline")}>
                        {deadlineTime ? (
                            <DeadlineInputs
                                withTime
                                beside={dlChip}
                                dayLabel={t("task.day")}
                                day={draft.dlDay}
                                time={draft.dlTime}
                                onDay={(day) => edit({ dlDay: day })}
                                onTime={(time) => edit({ dlTime: time })}
                            />
                        ) : (
                            <div className="row" style={{ alignItems: "flex-end" }}>
                                {noTimeDeadline}
                                {dlChip}
                            </div>
                        )}
                    </FormCard>
                )}
                {(canPlan || task.ps || whenHint) && (
                    <div ref={planRef}>
                    <FormCard title={t("task.planning")}>
                        {whenHint && (
                            <p className="muted small" style={{ margin: 0 }}>
                                {t(whenHint)}
                            </p>
                        )}
                        {(canPlan || task.ps) && (
                            <PlanInputs
                                access={planAccess}
                                dayLabel={t("task.day")}
                                when={when}
                                onDay={pickDay}
                                onWhen={(next) => edit({ when: next })}
                                slots={slots}
                                moreSlots={moreSlots}
                                slotId={slotId}
                                onSlot={pickSlot}
                                place={
                                    canPlan && (
                                        <PlaceIcon
                                            place={
                                                task.planWhere === "planner"
                                                    ? "planner"
                                                    : task.src
                                            }
                                        />
                                    )
                                }
                                noEnd={startOnly(task)}
                            extra={
                                meeting &&
                                !draft.leaveMeeting && (
                                    <Field icon={FIELD_ICON.meeting} label={t("task.meeting")}>
                                        <span
                                            className="row"
                                            style={{
                                                gap: 4,
                                                flexWrap: "nowrap",
                                            }}
                                        >
                                            <span
                                                className="input"
                                                style={{
                                                    overflow: "hidden",
                                                    textOverflow: "ellipsis",
                                                    whiteSpace: "nowrap",
                                                }}
                                            >
                                                {meeting.title}
                                            </span>
                                            <IconButton
                                                label={t("task.leaveMeeting")}
                                                onClick={() =>
                                                    edit({ leaveMeeting: true })
                                                }
                                            >
                                                <Dismiss12Regular />
                                            </IconButton>
                                        </span>
                                    </Field>
                                )
                            }
                            />
                        )}
                        {cu && (cuStart || cu.estimateMin) && (
                            <div className="grid2">
                                {cuStart && (
                                    <ReadOnlyField label={t("task.startDate")}>
                                        {`${fmtDate(parseAny(cuStart), locale)}${isDateOnly(cuStart) ? "" : `, ${fmtTime(parseAny(cuStart))}`}`}
                                    </ReadOnlyField>
                                )}
                                {cu.estimateMin && (
                                    <ReadOnlyField label={t("task.estimate")}>
                                        {dur(cu.estimateMin)}
                                    </ReadOnlyField>
                                )}
                            </div>
                        )}
                    </FormCard>
                    </div>
                )}
                {gtasks && !gOnly && (
                    <Field icon={FIELD_ICON.description} label={t("gtasks.notes")}>
                        <LinkTextArea
                            rows={4}
                            value={draft.notes}
                            onChange={(notes) => edit({ notes })}
                        />
                    </Field>
                )}
                {task.assignees && task.assignees.length > 0 && (
                    <p className="small" style={{ margin: 0 }}>
                        {t("task.people")}: {task.assignees.join(", ")}
                    </p>
                )}
                <PageBody
                    body={body}
                    onOpen={() => platform.openExternal(task.url)}
                    moreLabel={task.src === "clickup" ? t("task.readMoreClickUp") : null}
                />
                <ClickUpExtras details={cu} onOpen={(url) => platform.openExternal(url)} />
                {/* Every other property in one card, in the order of the database's first view, the
                    ones Planner can't change with a lock (Wim, 2026-12-12). */}
                {(propDefs.length > 0 ||
                    simpleProps.length > 0 ||
                    relProps.length > 0) && (
                    <FormCard title={t("task.properties")}>
                        <div className="grid2">
                            {propDefs.map((d) => d.type === "checkbox" ? (
                                <div key={d.name} className="field">
                                    <label className="check">
                                        <ExtraInput
                                            def={d}
                                            id={`tp-${d.name.replace(/\W/g, "")}`}
                                            value={propValues[d.name]}
                                            onChange={(v) => edit({ props: { ...draft.props, [d.name]: v } })}
                                        />
                                        <span>{d.name}</span>
                                    </label>
                                </div>
                            ) : (
                                <Field
                                    key={d.name}
                                    label={d.name}
                                    icon={propIcon(d.type)}
                                    labelId={
                                        d.type === "multi_select"
                                            ? `tp-${d.name.replace(/\W/g, "")}-l`
                                            : null
                                    }
                                >
                                    <ExtraInput
                                        def={d}
                                        id={`tp-${d.name.replace(/\W/g, "")}`}
                                        value={propValues[d.name]}
                                        onChange={(v) =>
                                            edit({
                                                props: {
                                                    ...draft.props,
                                                    [d.name]: v,
                                                },
                                            })
                                        }
                                    />
                                </Field>
                            ))}
                            {simpleProps.map(([name, p]) => (
                                <ReadOnlyField key={name} label={name}>
                                    {p.type === "people"
                                        ? peopleText(p, peopleNames, t("common.unknown"))
                                        : propText(p)}
                                </ReadOnlyField>
                            ))}
                            {relProps.map(([name, p]) => (
                                <ReadOnlyField key={name} label={name}>
                                    {p.relation
                                        .map((r) => pageTitles[pageKey(r.id)] || "…")
                                        .join(", ")}
                                </ReadOnlyField>
                            ))}
                        </div>
                    </FormCard>
                )}
                {project && project.time && (
                    <LinkedSection title={t("time.section")}>
                        <li className="list-row">
                            {/* A planning is no target for the time (Wim, 2026-12-05): only what was logged. */}
                            {t("time.logged", { logged: dur(logged) })}
                        </li>
                        {/* Its time entries, each opening its own panel (as on the phone). */}
                        {taskEntries.map((e) => (
                            <li key={e.id} className="list-row">
                                <button
                                    type="button"
                                    className="btn subtle grow"
                                    style={{
                                        justifyContent: "space-between",
                                        gap: 8,
                                        minWidth: 0,
                                    }}
                                    onClick={() =>
                                        useStore
                                            .getState()
                                            .openPanel({ type: "time", id: e.id })
                                    }
                                >
                                    <span className="ellipsis">
                                        {e.description || task.title}
                                    </span>
                                    <span
                                        className="muted small"
                                        style={{ flex: "none" }}
                                    >
                                        {fmtDate(e.start, locale)},{" "}
                                        {fmtTime(e.start)} –{" "}
                                        {fmtTime(e.end || new Date(now))}
                                    </span>
                                </button>
                            </li>
                        ))}
                    </LinkedSection>
                )}
            </PanelForm>
        </SidePanel>
    );
}

/**
 * The task a time entry is linked to, the other way round from the task panel's time list: a click
 * opens the task's panel, or the page in Notion when the task is not among the loaded ones.
 */
function EntryTasks({ entry, project }) {
    const t = useT();
    // Read again when the loaded tasks or the read titles change.
    useStore((s) => s.tasks);
    const titles = useStore((s) => s.pageTitles);
    const linked = linkedTasks(entry, useStore.getState().findTask, titles);
    const acct = (project && project.time && project.time.acct) || "0";
    const unknown = linked
        .filter((x) => !x.task)
        .map((x) => x.id)
        .join(",");
    useEffect(() => {
        if (!unknown) return;
        useStore
            .getState()
            .loadPageTitles(
                new Map(unknown.split(",").map((id) => [id, acct])),
            );
    }, [unknown, acct]);
    if (!linked.length) return null;
    const open = (x) =>
        x.task
            ? useStore.getState().openPanel({ type: "task", key: x.key })
            : useStore
                  .getState()
                  .platform.openExternal(`https://www.notion.so/${x.id}`);
    return (
        <Field icon={FIELD_ICON.task} label={t("task.panel")}>
            <div className="list">
                {linked.map((x) => (
                    <button
                        key={x.id}
                        type="button"
                        className="list-row list-link"
                        onClick={() => open(x)}
                    >
                        <span className="grow ellipsis">{x.title || "…"}</span>
                        <ChevronRight16Regular aria-hidden="true" />
                    </button>
                ))}
            </div>
        </Field>
    );
}

const fieldsOf = (entry) => ({
    description: entry.description,
    start: entry.start,
    // Without an end in Notion it shows its start; only a time that was changed is written.
    end: entry.end || entry.start,
    opdrachtId: entry.opdrachtIds[0] || "",
    extra: { ...(entry.extraValues || {}) },
});

/**
 * A Toggl Track entry (spec section 3, "Toggl Track"): description, Toggl project, date, start and
 * end (no end while it runs) and the duration, with Opslaan, Stoppen (while it runs), Verwijderen
 * and Openen in Toggl.
 */
function TogglPanel({ id, onClose }) {
    const t = useT();
    const dur = useDuration();
    const entry = useStore(
        (s) =>
            s.togglEntries.find((e) => e.id === id) ||
            s.timeBoard.entries.find((e) => e.id === id),
    );
    const project = useStore((s) =>
        entry
            ? s.settings.projects.find((p) => p.id === entry.projectId)
            : null,
    );
    const now = useStore((s) => s.now);
    const { saveTogglEntry, deleteTogglEntry, platform } = useStore.getState();
    const [form, setForm] = useState(null);
    const [busy, setBusy] = useState(false);
    const acct = entry ? entry.acct || "0" : "0";
    // What the entry was when the form was last filled from it.
    const seen = useRef(null);
    useEffect(() => {
        if (!entry) return;
        const fresh = togglForm(entry);
        const was = seen.current;
        seen.current = fresh;
        setForm((f) => (f ? followForm(f, was, fresh) : fresh));
    }, [entry]);
    // What was saved last counts as saved, also when Toggl wrote it a bit differently.
    const saved = useRef("");
    // The start of a running timer as it was picked (lib/timeTracking.js pickedStart).
    const picked = useRef(null);
    useLeaveGuard(() => !!entry && !!form && ![JSON.stringify(seen.current), saved.current].includes(JSON.stringify(form)));
    if (!entry || !form)
        return (
            <SidePanel title={t("toggl.entry")} onClose={onClose}>
                <p className="muted">{t("time.gone")}</p>
            </SidePanel>
        );
    const running = entry.running;
    const problem = timesEdited(form, entry)
        ? togglEditProblem({ start: form.start, end: form.end, running })
        : null;
    // The entry's own Toggl project stays choosable while the list loads, or when it is archived.
    const own =
        entry.togglProjectId != null
            ? {
                  id: entry.togglProjectId,
                  name: entry.togglProject || String(entry.togglProjectId),
              }
            : null;
    const cfg = (project && project.toggl) || {
        workspaceId: entry.workspaceId,
        scope: "workspace",
    };
    const fields = () => ({
        description: form.description,
        togglProjectId: form.togglProjectId
            ? Number(form.togglProjectId)
            : null,
        taskId: form.taskId ? Number(form.taskId) : null,
        billable: form.billable,
        start: form.start,
    });
    const save = async () => {
        if (problem || busy) return;
        setBusy(true);
        const done = await saveTogglEntry(entry, {
            ...fields(),
            end: running ? null : form.end,
        });
        if (done) saved.current = JSON.stringify(form);
        setBusy(false);
    };
    const end = running ? new Date(now) : form.end;
    return (
        <SidePanel
            title={running ? t("toggl.running") : t("toggl.entry")}
            onClose={onClose}
        >
            <PanelActions
                more={
                    <IconButton
                        label={t("toggl.open")}
                        onClick={() => platform.openExternal(entry.url)}
                    >
                        <Open16Regular />
                    </IconButton>
                }
                danger={
                    <IconButton
                        label={t("common.delete")}
                        className="icon-btn danger"
                        onClick={() => deleteTogglEntry(entry)}
                    >
                        <Delete20Regular />
                    </IconButton>
                }
            >
                <button
                    type="button"
                    className="btn primary"
                    disabled={!!problem || busy}
                    aria-busy={busy || undefined}
                    onClick={save}
                >
                    {t("common.save")}
                </button>
                {running && (
                    <button
                        type="button"
                        className="btn"
                        disabled={!!problem || busy}
                        onClick={async () => {
                            setBusy(true);
                            // What is typed but not saved yet goes along with the stop, as on the phone.
                            await useStore
                                .getState()
                                .stopTogglTimer(entry, { fields: fields() });
                            setBusy(false);
                        }}
                    >
                        <Stop16Filled /> {t("timer.stop")}
                    </button>
                )}
            </PanelActions>
            <TitleInput
                label={t("event.name")}
                placeholder={t("event.titleHint")}
                value={form.description}
                onChange={(description) => setForm({ ...form, description })}
                onKeyDown={(e) => e.key === "Enter" && save()}
            />
            <ProjectLine project={project} place="toggl" />
            <TogglFields
                cfg={cfg}
                acct={acct}
                own={own}
                value={form}
                onChange={(v) => setForm({ ...form, ...v })}
            />
            <TimeFields
                value={{ ...form, allDay: false }}
                onChange={(v) =>
                    setForm({ ...form, ...editedTimes(v, running, form.start, picked) })
                }
                allowAllDay={false}
                open={running}
                fromLabel={t("timer.startedAt")}
                toLabel={t("timer.stopAt")}
            />
            <p className="muted small" style={{ margin: 0 }}>
                {t("toggl.duration", {
                    duration: dur(Math.max(0, (end - form.start) / 60000)),
                })}
            </p>
        </SidePanel>
    );
}

/** "Loopt · 0:42:10": a running timer's state under its title, ticking with the app's clock. */
function RunningState({ start }) {
    const t = useT();
    const [, tick] = useState(0);
    useEffect(() => {
        const id = setInterval(() => tick((n) => n + 1), 1000);
        return () => clearInterval(id);
    }, []);
    return (
        <span className="chip-label plan" role="timer">
            <Play16Filled aria-hidden="true" />
            {t("timer.runs", { time: clock(Math.max(0, Date.now() - new Date(start))) })}
        </span>
    );
}

const longDay = (d, locale) => d.toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "long" });

function TimePanel({ id, onClose }) {
    const t = useT();
    // An entry of the loaded weeks, of "Recent" or of the Tijd tab's period.
    const entry = useStore(
        (s) =>
            s.entries.find((e) => e.id === id) ||
            s.recent.list.find((e) => e.id === id) ||
            s.timeBoard.entries.find((e) => e.id === id),
    );
    const project = useStore((s) =>
        entry
            ? s.settings.projects.find((p) => p.id === entry.projectId)
            : null,
    );
    const showNotionLink = useStore((s) => s.settings.showNotionLink);
    const showArchiveAction = useStore((s) => s.settings.showArchiveAction);
    const {
        saveEntry,
        deleteEntry,
        stopTimer,
        autoSaveEntry,
        restartEntry,
        ask,
        platform,
    } = useStore.getState();
    const options = useOpdrachtOptions(project);
    const info = useExtraDefs(entry ? entry.projectId : null);
    const [form, setForm] = useState(null);
    const [busy, run] = useBusy();
    // Stop was tried: the required fields that are still empty show their error.
    const [tried, setTried] = useState(false);
    // Opslaan stays grey until something is changed, as on every other panel (docs/design.md).
    const [edited, setEdited] = useState(false);
    // Fields the user changed that are not saved yet: a reload (the 60 s poll) never overwrites them.
    const dirty = useRef(new Set());
    // The start of a running timer as it was picked (lib/timeTracking.js pickedStart).
    const picked = useRef(null);
    const pending = useRef(new Map());
    const saveNowRef = useRef(null);
    const formRef = useRef(form);
    formRef.current = form;
    const entryRef = useRef(entry);
    entryRef.current = entry;
    useEffect(() => {
        if (!entry) return;
        setForm((f) => {
            const fresh = fieldsOf(entry);
            if (!f) return { ...fresh, allDay: false, stopAt: "" };
            const next = { ...f };
            for (const k of ["description", "start", "end", "opdrachtId"])
                if (!dirty.current.has(k)) next[k] = fresh[k];
            next.extra = { ...f.extra };
            for (const [k, v] of Object.entries(fresh.extra))
                if (!dirty.current.has(`x:${k}`)) next.extra[k] = v;
            return next;
        });
    }, [entry]);
    useEffect(() => {
        if (info)
            setForm((f) =>
                f ? { ...f, extra: initialExtraValues(info.defs, f.extra) } : f,
            );
    }, [info]);
    useEffect(() => {
        const timers = pending.current;
        return () => {
            // Closed before the autosave: what was typed is saved now, unless the timer is gone or stopped.
            const live = useStore.getState().entries.find((e) => e.id === id);
            for (const [key, p] of [...timers]) {
                clearTimeout(p.timer);
                if (live && live.running && p.when()) saveNowRef.current(key);
            }
        };
    }, [id]);
    // A running timer saves itself; a stopped entry only with Opslaan.
    useLeaveGuard(() => !!entry && !entry.running && dirty.current.size > 0);
    if (!entry || !form)
        return (
            <SidePanel title={t("time.entry")} onClose={onClose}>
                <p className="muted">{t("time.gone")}</p>
            </SidePanel>
        );
    const running = entry.running;

    // A running timer saves itself while it is edited (as Time Tracker): the description 800 ms after
    // the last keystroke (an emptied one only on Enter, leaving the field or Stop), the start and the
    // extra fields 600 ms after a change.
    const saveNow = async (key) => {
        const p = pending.current.get(key);
        if (p) clearTimeout(p.timer);
        pending.current.delete(key);
        const f = formRef.current;
        const e = entryRef.current;
        if (!f || !e || !e.running) return;
        let patch;
        let sent;
        if (key === "description") {
            if (f.description.trim() === e.description.trim())
                return dirty.current.delete(key);
            patch = { description: f.description };
            sent = f.description;
        } else if (key === "start") {
            patch = { start: f.start };
            sent = f.start;
        } else if (key === "opdrachtId") {
            patch = { opdrachtId: f.opdrachtId || null };
            sent = f.opdrachtId;
        } else {
            const name = key.slice(2);
            patch = { extraValues: { [name]: f.extra[name] } };
            sent = f.extra[name];
        }
        if (await autoSaveEntry(e, patch)) {
            const now = formRef.current;
            const same =
                key === "description"
                    ? now.description === sent
                    : key === "start"
                      ? now.start === sent
                      : key === "opdrachtId"
                        ? now.opdrachtId === sent
                        : now.extra[key.slice(2)] === sent;
            if (same) dirty.current.delete(key);
        }
    };
    saveNowRef.current = saveNow;
    const later = (key, ms, when = () => true) => {
        if (!running) return;
        const p = pending.current.get(key);
        if (p) clearTimeout(p.timer);
        pending.current.set(key, {
            when,
            timer: setTimeout(() => when() && saveNow(key), ms),
        });
    };
    const flush = () => Promise.all([...pending.current.keys()].map(saveNow));
    const change = (patch) => {
        setForm((f) => ({ ...f, ...patch }));
        setEdited(true);
        if ("description" in patch) {
            dirty.current.add("description");
            later("description", DESCRIPTION_AUTOSAVE_DELAY_MS, () =>
                shouldAutoSaveDescription(
                    formRef.current.description,
                    entryRef.current.description,
                ),
            );
        }
        if ("start" in patch && patch.start !== form.start) {
            dirty.current.add("start");
            later("start", EXTRA_AUTOSAVE_DELAY_MS);
        }
        if ("end" in patch) dirty.current.add("end");
        if ("opdrachtId" in patch) {
            dirty.current.add("opdrachtId");
            later("opdrachtId", EXTRA_AUTOSAVE_DELAY_MS);
        }
    };
    const changeExtra = (name, value) => {
        setForm((f) => ({ ...f, extra: { ...f.extra, [name]: value } }));
        setEdited(true);
        // Leaving the field saves at once, before React has the new form: keep the reference current.
        if (formRef.current)
            formRef.current = {
                ...formRef.current,
                extra: { ...formRef.current.extra, [name]: value },
            };
        dirty.current.add(`x:${name}`);
        later(`x:${name}`, EXTRA_AUTOSAVE_DELAY_MS);
    };
    const opdrachtArg =
        project && project.time && project.time.opdracht ? form.opdrachtId || null : undefined;
    const newTimes = timesEdited(form, entry);
    const problem = newTimes
        ? rangeProblem({ start: form.start, end: form.end, open: running })
        : null;
    const save = () =>
        run(async () => {
            if (problem) return;
            for (const p of pending.current.values()) clearTimeout(p.timer);
            pending.current.clear();
            if (
                await saveEntry(entry, {
                    description: form.description,
                    start: newTimes ? form.start : undefined,
                    end: newTimes ? form.end : undefined,
                    opdrachtId: opdrachtArg,
                    extraValues: form.extra,
                })
            ) {
                // What was typed while it was being sent is still to save.
                const flat = (f) => ({ ...f, ...Object.fromEntries(Object.entries(f.extra).map(([k, v]) => [`x:${k}`, v])) });
                savedFields(dirty.current, flat(form), flat(formRef.current));
                setEdited(dirty.current.size > 0);
            }
        });
    // "Stop" saves what is still pending first. An end before the start time asks whether the next day is meant.
    const stop = () => run(stopNow);
    const stopNow = async () => {
        setTried(true);
        if (form.stopAt && stopAtNextDay(form.start, form.stopAt)) {
            const ok = await ask({
                title: t("timer.nextDayTitle"),
                body: t("timer.nextDayBody"),
                options: [
                    { value: false, label: t("timer.editEnd") },
                    { value: true, label: t("timer.nextDay"), primary: true },
                ],
            });
            if (!ok) return;
        }
        await flush();
        const e = entryRef.current;
        if (!e) return;
        const f = formRef.current;
        if (
            await stopTimer(
                { ...e, description: f.description, start: f.start },
                {
                    description: f.description,
                    opdrachtId: opdrachtArg || undefined,
                    end: f.stopAt ? stopAt(f.start, f.stopAt) : null,
                    extraValues: f.extra,
                },
            )
        )
            dirty.current.clear();
    };
    const missing = info ? missingRequired(info.defs, form.extra) : [];
    // "Titel verplicht": marked here; a logged entry can't be saved without it, a running timer asks at Stop.
    const needDesc = !!(project && project.time && project.time.descriptionRequired);
    const descMissing = needDesc && !running && !form.description.trim();
    return (
        <SidePanel
            title={running ? t("timer.running") : t("time.entry")}
            onClose={onClose}
        >
            <PanelActions
                more={
                    <>
                        {!running && (
                            <IconButton
                                label={t("timer.restart")}
                                disabled={busy}
                                // The new timer's own panel replaces this one (startedPanel).
                                onClick={() => run(() => restartEntry(entry))}
                            >
                                <Play16Filled />
                            </IconButton>
                        )}
                        {showNotionLink && (
                            <IconButton
                                label={t("task.openNotion")}
                                onClick={() => platform.openExternal(entry.url)}
                            >
                                <Open16Regular />
                            </IconButton>
                        )}
                    </>
                }
                danger={
                    showArchiveAction && (
                        <IconButton
                            label={
                                running
                                    ? t("timer.discard")
                                    : t("common.delete")
                            }
                            className="icon-btn danger"
                            onClick={() => deleteEntry(entry)}
                        >
                            <Delete20Regular />
                        </IconButton>
                    )
                }
            >
                {running && (
                    <button
                        type="button"
                        className="btn primary"
                        disabled={busy}
                        aria-busy={busy || undefined}
                        onClick={stop}
                    >
                        <Stop16Filled /> {t("timer.stop")}
                    </button>
                )}
                <button
                    type="button"
                    className={running ? "btn" : "btn primary"}
                    disabled={busy || !edited || !!problem || descMissing}
                    aria-busy={(!running && busy) || undefined}
                    onClick={save}
                >
                    {t("common.save")}
                </button>
            </PanelActions>
            <TitleInput
                label={t("event.name")}
                placeholder={t("event.titleHint")}
                required={needDesc}
                value={form.description}
                onChange={(description) => change({ description })}
                onBlur={() => running && saveNow("description")}
                onKeyDown={(e) => {
                    if (e.key === "Enter" && running) {
                        e.preventDefault();
                        saveNow("description");
                    }
                }}
            />
            {/* Where the entry is kept and its project, as in a Toggl entry's panel; a running timer
                says so beside it, with its time (Wim, 2026-12-12). */}
            <div className="row title-meta">
                <ProjectLine project={project} place="notion" />
                {running && <RunningState start={form.start} />}
            </div>
            {project && project.time && project.time.opdracht && (
                <Field icon={FIELD_ICON.opdracht} label={t("time.opdracht")}>
                    <Select
                        value={form.opdrachtId}
                        onChange={(v) => change({ opdrachtId: v })}
                        disabled={!options}
                        options={[
                            ["", options ? t("time.opdrachtLater") : t("common.loading")],
                            ...(options || []).map((o) => [o.id, o.title]),
                        ]}
                    />
                </Field>
            )}
            <EntryTasks entry={entry} project={project} />
            <FormCard>
            <TimeFields
                value={form}
                onChange={(v) => change(editedTimes(v, running, form.start, picked))}
                allowAllDay={false}
                open={running}
                fromLabel={t("timer.startedAt")}
                toLabel={t("timer.stopAt")}
                endField={
                    <Field icon={FIELD_ICON.time} label={t("timer.stopAt")}>
                        <TimeInput
                            step={300}
                            placeholder={t("timer.stopAtEmpty")}
                            value={form.stopAt}
                            onChange={(v) => setForm({ ...form, stopAt: v })}
                        />
                    </Field>
                }
            />
            </FormCard>
            <ExtraFields
                info={info}
                values={form.extra}
                onChange={changeExtra}
                onCommit={(name) =>
                    running &&
                    pending.current.has(`x:${name}`) &&
                    saveNow(`x:${name}`)
                }
                invalid={running ? missing : []}
                // A running timer shows at once what its Stop will ask for, as on Android (AI testers, 2026-12-19).
                showAll={tried || running}
            />
        </SidePanel>
    );
}

const KIND_LABEL = {
    event: "kind.event",
    slot: "kind.slot",
    task: "kind.task",
    timer: "kind.timer",
    routine: "kind.routine",
};

/** The form of a kind: an event and a project time have the same one. */
const formOf = (kind) => (kind === "event" || kind === "slot" ? "time" : kind);

/**
 * "+": the one place to make something new, with Afspraak, Tijdslot, Taak and (with time tracking)
 * Timer as tabs at the top (Wim, 2026-12-11: the tabs stay on PC and website). It opens on
 * Afspraak, or on the kind asked for (Taak from "+" on Taken, Timer on Tijd). A timer starts now,
 * unless a time was picked in the calendar: then it records it.
 */
function NewPanel({
    start,
    end,
    moment = false,
    allDay = false,
    day = null,
    kind: asked,
    task,
    timer = null,
    prefill,
    project = null,
    onClose,
}) {
    const t = useT();
    const canTrack = useStore((s) =>
        canTrackTime(s.settings.projects, s.accounts),
    );
    // Routine too: at a time picked in the calendar the new routine is planned there.
    const kinds = offeredKinds({ canTrack, allDay });
    const [kind, setKind] = useState(() => initialKind(asked, kinds));
    // The forms opened here so far: what was filled in stays when another kind is looked at.
    const [opened, setOpened] = useState([formOf(kind)]);
    const choose = (next) => {
        setKind(next);
        setOpened((all) => (all.includes(formOf(next)) ? all : [...all, formOf(next)]));
    };
    // The kind shown now, on the open panel: a timer started from this form leaves its details shut
    // (lib/timeTracking.js panelAfterStart).
    useEffect(() => {
        const p = useStore.getState().panel;
        if (p && p.type === "new" && p.shown !== kind) useStore.setState({ panel: { ...p, shown: kind } });
    }, [kind]);
    // The event and project time share a form; it keeps the one of the two it had while it is hidden.
    const timeKind = useRef("event");
    if (formOf(kind) === "time") timeKind.current = kind;
    // The title (or a timer's description) is typed once: it stays when another kind is chosen.
    const [text, setText] = useState(
        task
            ? task.title
            : timer
              ? timer.description
              : prefill
                ? prefill.title
                : "",
    );
    // A form that is filled in is cancelled ("Annuleren"); only the task form that just says there
    // is no task source to add to is closed (Android's new-task sheet does the same).
    const noTaskTarget = useStore(
        (s) =>
            kind === "task" &&
            taskTargets(s.settings.projects, s.accounts).length === 0,
    );
    // Something typed or chosen: closing by hand asks "Wijzigingen weggooien?" first.
    const [firstText] = useState(text);
    const typed = useRef(false);
    const routineDirty = useRef(false);
    const timeDirty = useRef(false);
    useLeaveGuard(
        () => text.trim() !== firstText.trim() || typed.current || routineDirty.current || timeDirty.current,
    );
    return (
        <SidePanel
            title={t("new.title")}
            onClose={onClose}
            autoFocus
            closeLabel={noTaskTarget ? null : t("common.cancel")}
        >
            {/* Only listens for typing: it adds no box of its own (the panel's layout stays). */}
            <div
                className="panel-contents"
                onInputCapture={() => {
                    typed.current = true;
                }}
            >
            <Segmented
                label={t("new.kind")}
                value={kind}
                options={kinds.map((k) => [k, t(KIND_LABEL[k])])}
                onChange={choose}
            />
            {opened.includes("task") && (
                <KeptForm shown={kind === "task"}>
                <TaskForm
                    title={text}
                    onTitle={setText}
                    start={start}
                    end={end}
                    moment={moment}
                    allDay={allDay}
                    day={day}
                    onDone={onClose}
                />
                </KeptForm>
            )}
            {opened.includes("timer") && (
                <KeptForm shown={kind === "timer"}>
                <TimerForm
                    key={task ? task.key : "none"}
                    task={task || (timer && timer.task) || null}
                    projectId={timer ? timer.projectId : null}
                    description={text}
                    onDescription={setText}
                    start={timerMode(start) === "range" ? start : null}
                    end={timerMode(start) === "range" ? end : null}
                    onDone={onClose}
                />
                </KeptForm>
            )}
            {opened.includes("routine") && (
                <KeptForm shown={kind === "routine"}>
                <NewRoutineForm
                    title={text}
                    onTitle={setText}
                    start={start}
                    allDay={allDay}
                    dirtyRef={routineDirty}
                    onDone={onClose}
                />
                </KeptForm>
            )}
            {opened.includes("time") && (
                <KeptForm shown={formOf(kind) === "time"}>
                <TimeForm
                    kind={timeKind.current}
                    start={start}
                    end={end}
                    allDay={allDay}
                    day={day}
                    prefill={prefill}
                    project={project}
                    title={text}
                    onTitle={setText}
                    dirtyRef={timeDirty}
                    onClose={onClose}
                />
                </KeptForm>
            )}
            </div>
        </SidePanel>
    );
}

/**
 * Afspraak or Tijdslot, at a chosen (or the next) time.
 * `prefill`: an event from a calendar file or link, with its place, description and repeat rule.
 */
function TimeForm({
    kind,
    start,
    end,
    allDay = false,
    day = null,
    prefill,
    project = null,
    title,
    onTitle: setTitle,
    dirtyRef = null,
    onClose,
}) {
    const t = useT();
    const calendars = useStore((s) => s.calendars);
    const settings = useStore((s) => s.settings);
    const {
        createEvent,
        createSlot,
        askInvite,
        ownAddresses,
        addToSlot,
        openPanel,
        toast,
    } = useStore.getState();
    const writable = calendars.filter((c) => c.writable);
    const googleAccounts = useStore((s) => s.accounts.list?.google || NO_ACCOUNTS);
    const calendarChoices = calendarOptions(writable, googleAccounts);
    const [busy, run] = useBusy();
    const firstCal =
        (writable.find((c) => c.primary) || writable[0] || {}).id || "";
    const [calId, setCalId] = useState(firstCal);
    // The calendars can arrive after the form opened (Planner started with a calendar file).
    useEffect(() => {
        if (!calId && firstCal) setCalId(firstCal);
    }, [calId, firstCal]);
    const [location, setLocation] = useState((prefill && prefill.location) || "");
    // Its own reminders; null: the calendar's defaults (lib/eventReminders.js).
    const [reminders, setReminders] = useState(null);
    const [description, setDescription] = useState(
        prefill ? prefill.description : "",
    );
    const imported =
        (kind === "event" && prefill && prefill.recurrence) || [];
    // How a new event repeats (lib/eventRepeat.js); an imported one keeps its file's rule.
    const [repeat, setRepeat] = useState(NO_REPEAT);
    // `project`: the project a slot is asked for (its card on Tijd), else the first one.
    const [projectName, setProjectName] = useState(
        (settings.projects.find((p) => p.name === project) || settings.projects[0] || {}).name || "",
    );
    // A new slot goes in its project's calendar unless another is picked (Wim, 2026-12-17).
    const [slotCalId, setSlotCalId] = useState(null);
    const slotCal = slotCalId || slotCalOfName(settings.projects, projectName) || "";
    const [guests, setGuests] = useState([]);
    const [guestRights, setGuestRights] = useState(DEFAULT_RIGHTS);
    const [visibility, setVisibility] = useState("default");
    const [meet, setMeet] = useState(false);
    const [attachments, setAttachments] = useState([]);
    const [zone, setZone] = useState(ownZone);
    const [style, setStyle] = useState({ projectId: "", color: "" });
    // Out of office, focus time or a working location: only where Google takes them (lib/statusEvents.js).
    const [type, setType] = useState("default");
    const [statusValue, setStatusValue] = useState({
        autoDecline: true,
        declineMessage: "",
        place: "home",
        placeLabel: "",
    });
    const statusOk =
        kind === "event" &&
        !prefill &&
        canHoldStatus(calendars.find((c) => c.id === calId));
    const status = statusOk && type !== "default" ? type : null;
    const [when, setWhen] = useState(() => {
        if (prefill)
            return {
                start: new Date(prefill.start),
                end: new Date(prefill.end),
                allDay: !!prefill.allDay,
            };
        if (start)
            return {
                start: new Date(start),
                end: new Date(end),
                allDay,
            };
        const s = new Date();
        s.setMinutes(Math.ceil(s.getMinutes() / 15) * 15, 0, 0);
        // "+" in Kalender on another day than today: the same time, on that day (Wim, 2026-12-09).
        if (day) {
            const d = parseYMD(day);
            s.setFullYear(d.getFullYear(), d.getMonth(), d.getDate());
        }
        return { start: s, end: addMinutes(s, 60), allDay: false };
    });
    // A time slot has times: a whole day chosen as an appointment becomes its first hour from 09:00.
    useEffect(() => {
        if (kind !== "slot") return;
        setWhen((w) => {
            if (!w.allDay) return w;
            const from = new Date(w.start.getFullYear(), w.start.getMonth(), w.start.getDate(), 9);
            return { ...w, start: from, end: addMinutes(from, 60), allDay: false };
        });
    }, [kind]);
    // Busy or free: until chosen it follows Hele dag, a whole day free as in Google Calendar, and a
    // time slot its project's setting (Wim, 2026-12-09).
    const [chosenTransparency, setTransparency] = useState(null);
    const transparency =
        chosenTransparency ||
        newItemTransparency(
            kind,
            when.allDay,
            settings.projects.find((p) => p.name === projectName),
        );
    // A new time slot's tasks, as the phone's (each picked task joins the slot once it is made).
    const [slotTasks, setSlotTasks] = useState([]);
    const [firstWhen] = useState(when);
    if (dirtyRef)
        dirtyRef.current =
            when !== firstWhen ||
            guests.length > 0 ||
            visibility !== "default" ||
            meet ||
            attachments.length > 0 ||
            zone !== ownZone() ||
            location !== ((prefill && prefill.location) || "") ||
            reminders !== null ||
            description !== (prefill ? prefill.description : "") ||
            !!style.projectId ||
            !!style.color ||
            type !== "default" ||
            repeat !== NO_REPEAT ||
            chosenTransparency !== null ||
            (kind === "slot" && slotTasks.length > 0);
    // Another day or time chosen for an imported series: the days in its rule move along.
    const importedMoved = imported.length > 0 && (+when.start !== +new Date(prefill.start) || !!when.allDay !== !!prefill.allDay);
    const importedRule = importedMoved
        ? moveRecurrence(imported, new Date(prefill.start), when.start, when.allDay, prefill.timeZone)
        : imported.length
          ? imported
          : null;
    // An imported series keeps its file's time zone; a status event has this device's.
    const zoned = kind === "event" && !status && !imported.length;
    // The repeat's days are those of the event's own time zone.
    const repeatStart = zoned ? onZone(when, zone).start : when.start;
    const canCall = kind === "event" && !status && canMeet(calendars.find((c) => c.id === calId));
    const slotProjectId =
        (settings.projects.find((p) => p.name === projectName) || {}).id || null;
    const [guestUnread, setGuestUnread] = useState(false);
    const problem = rangeProblem(when) || (kind === "event" && repeatProblem(repeat, repeatStart)) || guestUnread;
    const submit = (e) => {
        e.preventDefault();
        if (!problem) run(create);
    };
    const create = async () => {
        let made = null;
        let invited = "none";
        if (kind === "event") {
            // With guests, ask first whether Google should email them an invitation.
            const sendUpdates =
                guests.length && !status ? await askInvite(true) : "none";
            if (!sendUpdates) return;
            invited = sendUpdates;
            made = await createEvent({
                calId,
                title:
                    status === WORK_LOCATION
                        ? placeName(
                              { ...statusValue, placeLabel: statusValue.placeLabel.trim() },
                              placeWords(t),
                          )
                        : title ||
                          (status
                              ? t(`kind.${statusKind({ eventType: status })}`)
                              : t("event.untitled")),
                ...when,
                // A whole day starts free, as in Google Calendar (Wim, 2026-12-09); a status event sets its own.
                transparency: status ? undefined : transparency,
                guests: status ? [] : guests,
                sendUpdates,
                status: status ? { type: status, ...statusValue } : undefined,
                location: (!status && location.trim()) || undefined,
                reminders: (!status && reminders) || undefined,
                description: description.trim() || undefined,
                recurrence: importedRule || repeatRule(repeat, repeatStart, when.allDay, status, zoned ? zone : null),
                timeZone: imported.length ? prefill.timeZone : zoned ? zone : undefined,
                visibility,
                conferenceData: canCall && meet ? newMeet() : undefined,
                guestRights: guests.length ? guestRights : undefined,
                attachments,
                style: {
                    projectId: style.projectId || null,
                    color: style.color || null,
                },
            });
        }
        // A new slot's Ongedaan maken also gives its tasks their planning back.
        const before =
            kind === "slot"
                ? useStore.getState().captureUndo(slotTasks.map((x) => x.key))
                : null;
        if (kind === "slot") {
            made = await createSlot({
                start: when.start,
                end: when.end,
                projectName,
                transparency,
                calId: slotCal || null,
            });
            // The picked tasks join it in their order, as a task dropped into a slot does.
            if (made)
                for (const [i, x] of slotTasks.entries()) {
                    const st = useStore.getState();
                    await addToSlot(
                        st.findTask(x.key) || x,
                        st.currentEvent(made) || made,
                        i,
                    );
                }
        }
        // Made: the form closes and a toast confirms it (as a new task does). A failure keeps the form open.
        if (!made) return;
        onClose();
        // Every save can be undone (spec 4.4): a new event's or slot's Ongedaan maken takes it away again.
        if (createdHasUndo(kind))
            useStore
                .getState()
                .pushUndo(t(createdToastKey(kind)), () =>
                    before
                        ? useStore.getState().restoreUndo(before, [made])
                        : useStore.getState().removeCreated(made, invited),
                );
        else toast(t(createdToastKey(kind)));
    };
    return (
        <PanelForm id="time-form" onSubmit={submit}>
            {/* The same order and cards as an open event or project time (EventPanel): the title (or a
                project time's project), the date and time in a card without a heading, the calendar
                and how it shows in a second card, then the details. */}
            {kind !== "slot" && status !== WORK_LOCATION && (
                <TitleInput
                    label={t("event.name")}
                    placeholder={t("event.titleHint")}
                    value={title}
                    onChange={setTitle}
                />
            )}
            {kind === "slot" && (
                <>
                    {!slotCal && (
                        <p className="error-line">{t("slot.noCalendar")}</p>
                    )}
                    <Field icon={FIELD_ICON.project} label={t("task.project")}>
                        <Select
                            value={projectName}
                            // Another project: busy or free and the calendar start again from its settings, as on the phone.
                            onChange={(v) => {
                                setProjectName(v);
                                setTransparency(null);
                                setSlotCalId(null);
                            }}
                            options={settings.projects.map((p) => [p.name, p.name])}
                        />
                    </Field>
                </>
            )}
            <FormCard>
                <ZonedTimeFields
                    value={when}
                    zone={zoned ? zone : null}
                    onChange={({ zone: z, ...v }) => {
                        setWhen(v);
                        if (z) setZone(z);
                    }}
                    allowAllDay={kind === "event"}
                />
                {kind === "slot" && !when.allDay && (
                    <SlotGoalBar projectName={projectName} when={when} />
                )}
                {imported.length > 0 && (
                    <p className="muted small">{t("event.repeats")}</p>
                )}
                {kind === "event" && !imported.length && (
                    <RepeatFields value={repeat} onChange={setRepeat} start={repeatStart} />
                )}
            </FormCard>
            <FormCard>
                {statusOk && (
                    <Field icon={FIELD_ICON.status} label={t("event.type")}>
                        <Select
                            value={type}
                            onChange={(v) => {
                                setType(v);
                                setStatusValue((x) => ({
                                    ...x,
                                    autoDecline: v === AWAY,
                                }));
                            }}
                            options={[
                                ["default", t("kind.standard")],
                                [AWAY, t("kind.away")],
                                [FOCUS, t("kind.focus")],
                                [WORK_LOCATION, t("kind.location")],
                            ]}
                        />
                    </Field>
                )}
                {!status && (
                    <div className="grid2">
                        {kind === "event" && (
                            <Field icon={FIELD_ICON.calendar} label={t("event.calendar")}>
                                <Select
                                    value={calId}
                                    onChange={setCalId}
                                    options={calendarChoices}
                                />
                            </Field>
                        )}
                        {kind === "slot" && (
                            <Field icon={FIELD_ICON.calendar} label={t("event.calendar")}>
                                <Select
                                    value={slotCal}
                                    onChange={setSlotCalId}
                                    options={calendarChoices}
                                />
                            </Field>
                        )}
                        <div className="field">
                            <span className="field-label row">
                                <span className="field-icon" aria-hidden="true">
                                    {FIELD_ICON.availability}
                                </span>
                                {t("event.showAs")}
                            </span>
                            <Segmented
                                label={t("event.showAs")}
                                value={transparency}
                                options={[
                                    ["opaque", t("event.busy")],
                                    ["transparent", t("event.free")],
                                ]}
                                onChange={setTransparency}
                            />
                        </div>
                    </div>
                )}
                {kind === "event" && !status && <VisibilityField value={visibility} onChange={setVisibility} />}
                {status && kind === "event" && (
                    <Field icon={FIELD_ICON.calendar} label={t("event.calendar")}>
                        <Select
                            value={calId}
                            onChange={setCalId}
                            options={calendarChoices}
                        />
                    </Field>
                )}
                {status && (
                    <StatusFields
                        type={status}
                        value={statusValue}
                        onChange={(patch) =>
                            setStatusValue((x) => ({ ...x, ...patch }))
                        }
                    />
                )}
                {kind === "event" && status !== WORK_LOCATION && (
                    <EventStyleFields
                        value={style}
                        onChange={(patch) => setStyle((x) => ({ ...x, ...patch }))}
                        calendarColor={useStore.getState().calColor(calId)}
                    />
                )}
            </FormCard>
            {kind === "event" && (
                <FormCard title={t("event.details")}>
                    {canCall && (
                        <label className="check">
                            <input type="checkbox" checked={meet} onChange={(e) => setMeet(e.target.checked)} />
                            {callName(null)}
                        </label>
                    )}
                    {!status && (
                        <GuestEditor
                            guests={guests}
                            onChange={setGuests}
                            own={ownAddresses(calId)}
                            onUnread={setGuestUnread}
                            rights={guestRights}
                            onRights={setGuestRights}
                        />
                    )}
                    {!status && (
                        <LocationInput value={location} onChange={setLocation} />
                    )}
                    {!status && (
                        <ReminderField
                            value={reminders}
                            defaults={defaultMinutes(calendars.find((c) => c.id === calId))}
                            allDay={when.allDay}
                            max={room(null)}
                            onChange={setReminders}
                        />
                    )}
                    <Field icon={FIELD_ICON.description} label={t("event.description")}>
                        <LinkTextArea
                            rows={4}
                            value={description}
                            onChange={setDescription}
                        />
                    </Field>
                    {!status && (
                        <Attachments value={attachments} onChange={setAttachments} />
                    )}
                </FormCard>
            )}
            {kind === "slot" && (
                <LinkedSection
                    title={t("slot.tasks")}
                    add={
                        <TaskPicker
                            exclude={slotTasks.map((x) => x.key)}
                            projectId={slotProjectId}
                            onPick={(task) =>
                                task && setSlotTasks((list) => [...list, task])
                            }
                            label={t("slot.add")}
                        />
                    }
                >
                    <LinkedTasks
                        ownProject={slotProjectId}
                        items={slotTasks.map((x) => ({
                            key: x.key,
                            title: x.title,
                            task: x,
                        }))}
                        onOpen={(it) => openPanel({ type: "task", key: it.key })}
                        onReorder={(list) => setSlotTasks(list.map((it) => it.task))}
                        onRemove={(it) =>
                            setSlotTasks((list) => list.filter((x) => x.key !== it.key))
                        }
                    />
                </LinkedSection>
            )}
            <PanelActions>
                <button
                    type="submit"
                    form="time-form"
                    className="btn primary"
                    disabled={
                        busy ||
                        !!problem ||
                        (kind === "event" && !calId) ||
                        (kind === "slot" && !slotCal)
                    }
                    aria-busy={busy || undefined}
                >
                    {t("new.create")}
                </button>
            </PanelActions>
        </PanelForm>
    );
}

/** Several events from a calendar file: pick which ones go to which calendar; a title opens one in "+". */
function ImportPanel({ events, onClose }) {
    const t = useT();
    const locale = useLocale();
    const calendars = useStore((s) => s.calendars);
    const { addImported, openPanel } = useStore.getState();
    const writable = calendars.filter((c) => c.writable);
    const googleAccounts = useStore((s) => s.accounts.list?.google || NO_ACCOUNTS);
    const calendarChoices = calendarOptions(writable, googleAccounts);
    const firstCal =
        (writable.find((c) => c.primary) || writable[0] || {}).id || "";
    const [calId, setCalId] = useState(firstCal);
    useEffect(() => {
        if (!calId && firstCal) setCalId(firstCal);
    }, [calId, firstCal]);
    const [chosen, setChosen] = useState(
        () => new Set(events.map((_, i) => i)),
    );
    const [busy, run] = useBusy();
    const toggle = (i) =>
        setChosen((c) => {
            const next = new Set(c);
            if (next.has(i)) next.delete(i);
            else next.add(i);
            return next;
        });
    const submit = (e) => {
        e.preventDefault();
        run(async () => {
            const left = await addImported(
                calId,
                events.filter((_, i) => chosen.has(i)),
            );
            if (!left.length) onClose();
            // Only what failed stays ticked for another try.
            else setChosen(new Set(left.map((ev) => events.indexOf(ev))));
        });
    };
    const when = (ev) =>
        ev.allDay
            ? fmtDate(ev.start, locale)
            : `${fmtDate(ev.start, locale)} ${fmtTime(ev.start)}`;
    return (
        <SidePanel title={t("import.title")} onClose={onClose} autoFocus>
            <PanelForm id="import-form" onSubmit={submit}>
                <Field icon={FIELD_ICON.calendar} label={t("event.calendar")}>
                    <Select
                        value={calId}
                        onChange={setCalId}
                        options={calendarChoices}
                    />
                </Field>
                <ul className="stack import-list">
                    {events.map((ev, i) => (
                        <li
                            key={i}
                            className="row"
                            style={{ alignItems: "center" }}
                        >
                            <input
                                type="checkbox"
                                checked={chosen.has(i)}
                                onChange={() => toggle(i)}
                                aria-label={ev.title || t("event.untitled")}
                            />
                            <button
                                type="button"
                                className="result"
                                onClick={() =>
                                    openPanel({
                                        type: "new",
                                        kind: "event",
                                        prefill: ev,
                                        seq: Date.now(),
                                    })
                                }
                            >
                                <span className="grow ellipsis">
                                    {ev.title || t("event.untitled")}
                                </span>
                                <span className="muted small">{when(ev)}</span>
                            </button>
                        </li>
                    ))}
                </ul>
                <PanelActions>
                    <button
                        type="submit"
                        form="import-form"
                        className="btn primary"
                        disabled={busy || !calId || !chosen.size}
                        aria-busy={busy || undefined}
                    >
                        {t("import.add", { n: chosen.size })}
                    </button>
                </PanelActions>
            </PanelForm>
        </SidePanel>
    );
}

/** Zoeken (/ or Ctrl+K): tasks and events by title, in the side panel. Arrow keys and Enter choose. */
function SearchPanel({ onClose }) {
    const t = useT();
    const locale = useLocale();
    const [q, setQ] = useState("");
    const [sel, setSel] = useState(0);
    const tasksMap = useStore((s) => s.tasks);
    const events = useStore((s) => s.events);
    const loadedRange = useStore((s) => s.loadedRange);
    const projects = useStore((s) => s.settings.projects);
    const loading = useStore(
        (s) =>
            s.accounts.google.connected &&
            (!s.loadedRange || !s.loadParts.tasks || Object.values(s.tasks).some((v) => v.loading)),
    );
    const failed = useStore((s) => !!s.calError || Object.keys(s.eventErrors || {}).length > 0 || Object.values(s.tasks).some((v) => v.error));
    const results = useMemo(() => {
        const seen = new Set();
        const tasks = Object.values(tasksMap)
            .flatMap((v) => v.list)
            .filter((x) => !seen.has(x.key) && seen.add(x.key));
        return search(
            q,
            // The loaded weeks, as the line under the results says (`events` holds the coming days too).
            { tasks, events: events.filter((e) => eventShown(e) && (!loadedRange || (e.end > loadedRange.from && e.start < loadedRange.to))), projects },
            20,
        );
    }, [q, tasksMap, events, loadedRange, projects]);
    const nothing = searchState({ query: q, found: results.length, loading, failed });
    // Only the loaded weeks are searched: an event outside them is not "not found" (Android too).
    const day = (d) => fmtDate(d, locale, { day: "numeric", month: "short", year: "numeric" });
    const period = loadedRange && loadedRange.from.getTime() > -8.64e15 ? t("search.period", { from: day(loadedRange.from), to: day(new Date(loadedRange.to.getTime() - 1)) }) : null;
    const open = (r) => {
        const s = useStore.getState();
        if (r.type === "task") s.openPanel({ type: "task", key: r.item.key });
        else {
            s.setAnchor(r.item.start, { show: true });
            s.openPanel({ type: "event", calId: r.item.calId, id: r.item.id });
        }
    };
    const onKey = (e) => {
        if (e.key === "ArrowDown") {
            e.preventDefault();
            setSel((i) => Math.min(i + 1, results.length - 1));
        } else if (e.key === "ArrowUp") {
            e.preventDefault();
            setSel((i) => Math.max(i - 1, 0));
        } else if (e.key === "Enter" && results[sel]) {
            e.preventDefault();
            open(results[sel]);
        }
    };
    // The arrow keys keep the chosen result in view.
    useEffect(() => {
        document
            .getElementById(`sr-${sel}`)
            ?.scrollIntoView({ block: "nearest" });
    }, [sel]);
    const calColor = useStore((s) => s.calColor);
    const projectColor = (id) => (projects.find((p) => p.id === id) || {}).color;
    const resultColor = (r) =>
        r.type === "task"
            ? projectColor(r.item.projectId) || "var(--text-2)"
            : eventColor(r.item, projectColor(r.item.projectId), calColor(r.item.calId));
    const when = (r) => {
        if (!r.when) return "";
        const d =
            r.when instanceof Date
                ? r.when
                : new Date(
                      r.when.length === 10 ? `${r.when}T00:00:00` : r.when,
                  );
        return r.type === "event" && !r.item.allDay
            ? `${fmtDate(d, locale)} ${fmtTime(d)}`
            : fmtDate(d, locale);
    };
    return (
        <SidePanel title={t("search.title")} onClose={onClose} autoFocus>
            <label className="sr-only" htmlFor="search-input">
                {t("search.title")}
            </label>
            <input
                id="search-input"
                className="input"
                role="combobox"
                aria-expanded={results.length > 0}
                aria-controls="search-list"
                aria-activedescendant={results[sel] ? `sr-${sel}` : undefined}
                placeholder={t("search.placeholder")}
                value={q}
                onChange={(e) => {
                    setQ(e.target.value);
                    setSel(0);
                }}
                onKeyDown={onKey}
            />
            <div
                id="search-list"
                role="listbox"
                aria-label={t("search.results")}
                className="stack"
                style={{ gap: 2 }}
            >
                {results.map((r, i) => (
                    <button
                        key={`${r.type}:${r.key}`}
                        id={`sr-${i}`}
                        type="button"
                        role="option"
                        aria-selected={i === sel}
                        className="result"
                        tabIndex={-1}
                        onClick={() => open(r)}
                        onMouseEnter={() => setSel(i)}
                    >
                        {/* The item's own icon in its colour, as on the phone (docs/design.md, "Search"); the kind for screen readers. */}
                        <span className="result-icon" style={{ color: resultColor(r) }} aria-hidden="true">
                            {r.type === "task" ? (
                                <Circle16Regular />
                            ) : isSlotEvent(r.item, projects) ? (
                                <TaskListLtr20Regular style={{ fontSize: 16, width: 16, height: 16 }} />
                            ) : (
                                <CalendarLtr16Regular />
                            )}
                        </span>
                        <span className="sr-only">
                            {t(
                                r.type === "task"
                                    ? "search.task"
                                    : isSlotEvent(r.item, projects)
                                      ? "kind.slot"
                                      : "search.event",
                            )}
                        </span>
                        <span className="grow ellipsis">
                            {r.title || t("event.untitled")}
                        </span>
                        <span className="muted small">{when(r)}</span>
                    </button>
                ))}
                {nothing && (
                    <p className="empty" role="status">
                        {t({ loading: "common.loading", failed: "search.incomplete", none: "search.none" }[nothing])}
                    </p>
                )}
            </div>
            {q.trim() && period && <p className="muted small">{period}</p>}
        </SidePanel>
    );
}

export function Panel() {
    const panel = useStore((s) => s.panel);
    // An answer that comes late closes its own panel only (lib/leaveGuard.js).
    const close = () => {
        const s = useStore.getState();
        if (samePanel(panel, s.panel)) s.closePanel();
    };
    const entry = useStore((s) =>
        panel && panel.type === "stop"
            ? s.entries.find((e) => e.id === panel.entryId)
            : null,
    );
    const onCalendar = useStore(
        (s) => s.device.main === "calendar" || !s.device.main,
    );
    const wide = useMedia("(min-width: 900px)");
    const inSidebar = onCalendar && wide;
    if (!panel) return null;
    if (panel.type === "event")
        return (
            <EventPanel
                key={`${panel.calId}:${panel.id}`}
                calId={panel.calId}
                id={panel.id}
                onClose={close}
            />
        );
    if (panel.type === "task")
        return (
            <TaskPanel
                key={`${panel.key}:${panel.plan ? "plan" : ""}`}
                taskKey={panel.key}
                plan={!!panel.plan}
                onClose={close}
            />
        );
    if (panel.type === "time" && String(panel.id).startsWith("toggl:"))
        return <TogglPanel key={panel.id} id={panel.id} onClose={close} />;
    if (panel.type === "time")
        return <TimePanel key={panel.id} id={panel.id} onClose={close} />;
    if (panel.type === "new" || panel.type === "newTimer") {
        // "newTimer" (tray, older callers) is "+" with Timer chosen.
        const kind = panel.type === "newTimer" ? "timer" : panel.kind;
        return (
            <NewPanel
                key={`${kind}:${panel.start || panel.day || ""}:${panel.task ? panel.task.key : ""}:${panel.timer ? `${panel.timer.projectId}/${panel.timer.description}` : ""}:${panel.project || ""}:${panel.seq || ""}`}
                start={panel.start}
                end={panel.end}
                moment={!!panel.moment}
                allDay={!!panel.allDay}
                day={panel.day}
                kind={kind}
                task={panel.task}
                timer={panel.timer}
                prefill={panel.prefill}
                project={panel.project}
                onClose={close}
            />
        );
    }
    if (panel.type === "import")
        return (
            <ImportPanel
                key={panel.seq || ""}
                events={panel.events}
                onClose={close}
            />
        );
    if (panel.type === "filter") return <CalendarFilterPanel onClose={close} />;
    if (panel.type === "drawerFilter") return <DrawerFilterPanel onClose={close} />;
    if (panel.type === "routinesFilter") return <RoutinesFilterPanel onClose={close} />;
    // Taken's filter belongs to the tasks sidebar next to the calendar: it opens on top of it (Wim, 2026-12-04).
    if (panel.type === "tasksFilter")
        return (
            <TabFilterPanel
                tab="tasks"
                onClose={close}
                className={inSidebar ? "in-sidebar" : ""}
            />
        );
    if (panel.type === "timeFilter")
        return <TabFilterPanel tab="time" onClose={close} />;
    if (panel.type === "statsFilter")
        return <StatsFilterPanel tab={panel.tab} onClose={close} />;
    if (panel.type === "settings") return <Settings key={panel.page || ""} start={panel.page} onClose={close} />;
    if (panel.type === "routine")
        return (
            <RoutinePanel
                key={`${panel.id}:${panel.moment ? panel.moment.id : ""}:${panel.plan ? "plan" : ""}`}
                id={panel.id}
                moment={panel.moment || null}
                plan={!!panel.plan}
                onClose={close}
            />
        );
    if (panel.type === "search") return <SearchPanel onClose={close} />;
    if (panel.type === "stop" && entry)
        return (
            <StopPanel
                entry={entry}
                end={panel.end ? new Date(panel.end) : null}
                then={panel.then}
                onClose={close}
            />
        );
    return null;
}

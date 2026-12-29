// The "Wanneer" block of a task (spec section "Task panel: Wanneer"): the planning as a day, an
// optional start (none = the whole day) and an optional end (none = only a start, Wim 2026-12-04). Picking a day plans the task, clearing the day
// takes it off the calendar. Android's PlanForm.kt follows the same rules.
import { addDays, addMinutes, hm, parseYMD, ymd } from "./dates.js";
import { daySpan } from "./formState.js";
import { isSlot, planRange, slotProject } from "./planning.js";

const DAY = /^(\d{4})-\d{2}-\d{2}$/;
const TIME = /^([01]\d|2[0-3]):([0-5]\d)$/;

/** A complete date as a date field gives it; a half-typed year (0002-…) is not one. */
export const isDay = (s) => DAY.test(s || "") && Number(s.slice(0, 4)) >= 1970;
export const isTime = (s) => TIME.test(s || "");

const at = (day, time) => {
    const d = parseYMD(day);
    const [h, m] = time.split(":").map(Number);
    return new Date(d.getFullYear(), d.getMonth(), d.getDate(), h, m);
};

const DAY_MIN = 24 * 60;
const minutesIn = (time) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3));
/** An end in minutes of its own day: 00:00 is the end of that day. */
const endMinutes = (time) => minutesIn(time) || DAY_MIN;
/** The fields with `days`, the days the end lies after the day; left out when it is the day itself. */
const withDays = (f, n) => {
    const { days: _was, ...rest } = f;
    return n > 0 ? { ...rest, days: n } : rest;
};

/**
 * The fields for a task's times (taskTimes): {day, start, end}; empty strings when not planned.
 * A planning that ends on a later day also has `days`, how many days later (whole days: how many
 * more there are), so saving the form or picking another day keeps its length. `night`: it runs past
 * midnight and is shorter than a day; that stays while its hours are changed step by step.
 * `noEnd`: the task has only a start (planning.js `noEnd`), so the end stays empty.
 */
export function fieldsOf(tt, noEnd = false) {
    if (!tt) return { day: "", start: "", end: "" };
    const days = daySpan(tt.start, tt.end);
    if (tt.allDay)
        return withDays({ day: ymd(tt.start), start: "", end: "" }, days - 1);
    const end = noEnd ? "" : hm(tt.end);
    const later = noEnd ? 0 : days - (end === "00:00" ? 1 : 0);
    const f = withDays({ day: ymd(tt.start), start: hm(tt.start), end }, later);
    return later === 1 && endMinutes(end) <= minutesIn(f.start) ? { ...f, night: true } : f;
}

/**
 * What the fields ask for: {kind: 'unplan'}, {kind: 'allDay', start} (with `days`, the days after
 * the first, for more than one), {kind: 'timed', start, minutes}, or {kind: 'invalid'} (a half-typed field, or an end that is not after the start).
 * No end gives minutes null: only a start. An end at 00:00 means the end of the day.
 */
export function planOf({ day, start, end, days = 0 }) {
    if (!day) return { kind: "unplan" };
    if (!isDay(day)) return { kind: "invalid" };
    if (!start)
        return { kind: "allDay", start: parseYMD(day), ...(days ? { days } : {}) };
    if (!isTime(start) || (end && !isTime(end))) return { kind: "invalid" };
    const s = at(day, start);
    if (!end) return { kind: "timed", start: s, minutes: null };
    // The day first, then its clock time: a time that doesn't exist on the first day (the clock
    // goes forward) can be the end on another.
    const e = at(ymd(addDays(parseYMD(day), days + (end === "00:00" ? 1 : 0))), end);
    if (e <= s) return { kind: "invalid", endBeforeStart: true };
    return { kind: "timed", start: s, minutes: Math.round((e - s) / 60000) };
}

/** "HH:MM" of minutes counted from the start of a day; a whole number of days is 00:00. */
const clock = (min) =>
    `${String(Math.floor(min / 60) % 24).padStart(2, "0")}:${String(min % 60).padStart(2, "0")}`;

/** Another day: a planning keeps its hours and its number of days; no day clears the hours too. */
export const withDay = (f, day) =>
    day ? { ...f, day } : { day: "", start: "", end: "" };

/**
 * A start chosen: a timed planning keeps its length; from the whole day (or nothing), or from a
 * start without an end, it has no end (Wim, 2026-12-04). An empty start makes it the whole day again.
 */
export function withStart(f, start) {
    if (!start) return withDays({ ...f, start: "", end: "" }, 0);
    if (!isTime(start)) return { ...f, start };
    let minutes = null;
    if (isTime(f.start) && isTime(f.end)) {
        const n = (f.days || 0) * DAY_MIN + endMinutes(f.end) - minutesIn(f.start);
        if (n > 0) minutes = n;
    }
    if (minutes == null) return withDays({ ...f, start, end: "" }, 0);
    let end = minutesIn(start) + minutes;
    // Never past the end of the day, unless it already ended on a later one.
    if (!f.days && !f.night) end = Math.min(end, DAY_MIN);
    return withDays({ ...f, start, end: clock(end) }, Math.ceil(end / DAY_MIN) - 1);
}

/**
 * An end chosen. A planning that runs past midnight ends at that hour the first time it comes (the
 * same day or the next one); any other keeps its last day, also while the end is being typed again.
 */
export function withEnd(f, end) {
    if (!f.night || !isTime(end) || !isTime(f.start)) return { ...f, end };
    return withDays({ ...f, end }, endMinutes(end) > minutesIn(f.start) ? 0 : 1);
}

/** The last day of a planning that ends later than its day, else "". */
export const endDay = (f) => (f.days && isDay(f.day) && (f.end || !f.start) ? ymd(addDays(parseYMD(f.day), f.days)) : "");

/**
 * The time slots a task can be put into from its panel: the project's slots that have not ended,
 * soonest first (at most `max`), and the one the task is in now, whatever its time.
 */
export function slotChoices(
    events,
    { projects, projectName, now, currentId = null, max = 10 },
) {
    if (!projectName) return [];
    const name = String(projectName).toLowerCase();
    const own = events.filter(
        (ev) =>
            isSlot(ev, projects) &&
            String(slotProject(ev, projects)?.name || "").toLowerCase() ===
                name,
    );
    const list = own
        .filter((ev) => new Date(ev.end) > now)
        .sort((a, b) => new Date(a.start) - new Date(b.start))
        .slice(0, max);
    const cur = currentId && own.find((ev) => ev.id === currentId);
    if (cur && !list.includes(cur)) list.unshift(cur);
    return list;
}

/**
 * The other projects' time slots that have not ended, soonest first (at most `max`): the Tijdslot
 * menu finds them only by typing, since any task may join any slot (Wim, 2026-12-20). Android:
 * PlanForm.slotChoicesMore.
 */
export function slotChoicesMore(events, { projects, projectName, now, max = 50 }) {
    const name = String(projectName || "").toLowerCase();
    return events
        .filter(
            (ev) =>
                isSlot(ev, projects) &&
                String(slotProject(ev, projects)?.name || "").toLowerCase() !== name &&
                new Date(ev.end) > now,
        )
        .sort((a, b) => new Date(a.start) - new Date(b.start))
        .slice(0, max);
}

const samePlan = (a, b) =>
    a.kind === b.kind &&
    (a.kind === "unplan" ||
        (a.start.getTime() === b.start.getTime() &&
            a.minutes === b.minutes &&
            (a.days || 0) === (b.days || 0)));

/**
 * What "Opslaan" does with the planning (Android's PlanForm.change): {kind: 'none'}, {kind: 'slot',
 * id} (into that time slot, at its times) or what planOf gives for the fields. The slot picked wins
 * when it changed; leaving a slot always saves the fields, even when they look the same.
 */
export function planChange(saved, picked, savedSlot = null, pickedSlot = null) {
    if (pickedSlot && pickedSlot !== savedSlot)
        return { kind: "slot", id: pickedSlot };
    const p = planOf(picked);
    if (p.kind === "invalid") return { kind: "none" };
    const leaves = !!savedSlot && !pickedSlot;
    if (!leaves && samePlan(p, planOf(saved))) return { kind: "none" };
    return p;
}

/**
 * What a date field reports while it is typed in: a complete date (`isDay`), '' when it was
 * cleared, or null for a half-typed one (a year of 0002 while 2026 is typed, or a part still
 * empty), which must not be saved or shown back.
 */
export const typedDay = (value, badInput = false) =>
    value ? (isDay(value) ? value : null) : badInput ? null : "";

/**
 * The planning a new task is made with ({ps, pe}, both null when not planned): the time slot
 * picked (it then goes into it), else what the fields ask for. Null while the fields are invalid.
 */
export function newTaskPlan(fields, slot = null) {
    if (slot) return planRange(new Date(slot.start), new Date(slot.end));
    const p = planOf(fields);
    if (p.kind === "invalid") return null;
    if (p.kind === "unplan") return { ps: null, pe: null };
    if (p.kind === "allDay") return planRange(p.start, addDays(p.start, 1 + (p.days || 0)), true);
    return planRange(
        p.start,
        p.minutes == null ? null : addMinutes(p.start, p.minutes),
    );
}

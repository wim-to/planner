// The "Wanneer" block of a task (spec section "Task panel: Wanneer"): the planning as a day, an
// optional start (none = the whole day) and an optional end (none = only a start, Wim 2026-12-04). Picking a day plans the task, clearing the day
// takes it off the calendar. Android's PlanForm.kt follows the same rules.
import { addDays, addMinutes, hm, parseYMD, ymd } from "./dates.js";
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

/**
 * The fields for a task's times (taskTimes): {day, start, end}; empty strings when not planned.
 * `noEnd`: the task has only a start (planning.js `noEnd`), so the end stays empty.
 */
export function fieldsOf(tt, noEnd = false) {
    if (!tt) return { day: "", start: "", end: "" };
    if (tt.allDay) return { day: ymd(tt.start), start: "", end: "" };
    return {
        day: ymd(tt.start),
        start: hm(tt.start),
        end: noEnd ? "" : hm(tt.end),
    };
}

/**
 * What the fields ask for: {kind: 'unplan'}, {kind: 'allDay', start}, {kind: 'timed', start,
 * minutes}, or {kind: 'invalid'} (a half-typed field, or an end that is not after the start).
 * No end gives minutes null: only a start. An end at 00:00 means the end of the day.
 */
export function planOf({ day, start, end }) {
    if (!day) return { kind: "unplan" };
    if (!isDay(day)) return { kind: "invalid" };
    if (!start) return { kind: "allDay", start: parseYMD(day) };
    if (!isTime(start) || (end && !isTime(end))) return { kind: "invalid" };
    const s = at(day, start);
    if (!end) return { kind: "timed", start: s, minutes: null };
    let e = at(day, end);
    if (end === "00:00") e = addDays(e, 1);
    if (e <= s) return { kind: "invalid", endBeforeStart: true };
    return { kind: "timed", start: s, minutes: Math.round((e - s) / 60000) };
}

/** Another day: a timed planning keeps its hours; no day clears the hours too. */
export const withDay = (f, day) =>
    day ? { ...f, day } : { day: "", start: "", end: "" };

/**
 * A start chosen: a timed planning keeps its length; from the whole day (or nothing), or from a
 * start without an end, it has no end (Wim, 2026-12-04). An empty start makes it the whole day again.
 */
export function withStart(f, start) {
    if (!start) return { ...f, start: "", end: "" };
    if (!isTime(start)) return { ...f, start };
    let minutes = null;
    if (isTime(f.start) && isTime(f.end)) {
        const p = planOf({
            day: f.day || "2000-01-01",
            start: f.start,
            end: f.end,
        });
        if (p.kind === "timed") minutes = p.minutes;
    }
    if (minutes == null) return { ...f, start, end: "" };
    const base = at("2000-01-01", start);
    const end = addMinutes(base, minutes);
    // Never past the end of the day.
    return {
        ...f,
        start,
        end: end.getDate() === base.getDate() ? hm(end) : "00:00",
    };
}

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
        (a.start.getTime() === b.start.getTime() && a.minutes === b.minutes));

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
    if (p.kind === "allDay") return planRange(p.start, null, true);
    return planRange(
        p.start,
        p.minutes == null ? null : addMinutes(p.start, p.minutes),
    );
}

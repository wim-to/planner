import { test } from "node:test";
import assert from "node:assert/strict";
import {
    endDay,
    fieldsOf,
    isDay,
    newTaskPlan,
    planChange,
    planOf,
    slotChoices,
    slotChoicesMore,
    typedDay,
    withDay,
    withEnd,
    withStart,
} from "./planFields.js";

process.env.TZ = "Europe/Brussels";

test("fields of a task: empty, a whole day, or a day with start and end", () => {
    assert.deepEqual(fieldsOf(null), { day: "", start: "", end: "" });
    assert.deepEqual(
        fieldsOf({
            start: new Date(2026, 11, 9),
            end: new Date(2026, 11, 10),
            allDay: true,
        }),
        { day: "2026-12-09", start: "", end: "" },
    );
    assert.deepEqual(
        fieldsOf({
            start: new Date(2026, 11, 9, 10),
            end: new Date(2026, 11, 9, 11, 30),
            allDay: false,
        }),
        { day: "2026-12-09", start: "10:00", end: "11:30" },
    );
});

test("a day plans, no day unplans, no start is the whole day", () => {
    assert.deepEqual(planOf({ day: "", start: "", end: "" }), {
        kind: "unplan",
    });
    assert.deepEqual(planOf({ day: "2026-12-09", start: "", end: "" }), {
        kind: "allDay",
        start: new Date(2026, 11, 9),
    });
    assert.deepEqual(
        planOf({ day: "2026-12-09", start: "10:00", end: "11:30" }),
        { kind: "timed", start: new Date(2026, 11, 9, 10), minutes: 90 },
    );
});

test("an end at midnight is the end of the day; an end before the start is refused", () => {
    assert.equal(
        planOf({ day: "2026-12-09", start: "23:00", end: "00:00" }).minutes,
        60,
    );
    assert.deepEqual(
        planOf({ day: "2026-12-09", start: "10:00", end: "09:00" }),
        { kind: "invalid", endBeforeStart: true },
    );
    assert.equal(
        planOf({ day: "2026-12-09", start: "10:00", end: "10:00" }).kind,
        "invalid",
    );
});

test("half-typed fields are not saved", () => {
    assert.equal(isDay("0002-12-09"), false);
    assert.equal(
        planOf({ day: "0002-12-09", start: "", end: "" }).kind,
        "invalid",
    );
    assert.equal(
        planOf({ day: "2026-12-09", start: "1", end: "" }).kind,
        "invalid",
    );
    assert.equal(
        planOf({ day: "2026-12-09", start: "10:00", end: "1" }).kind,
        "invalid",
    );
});

test("planOf and fieldsOf: a start without an end", () => {
    assert.deepEqual(planOf({ day: "2026-12-09", start: "10:00", end: "" }), {
        kind: "timed",
        start: new Date(2026, 11, 9, 10),
        minutes: null,
    });
    assert.deepEqual(
        fieldsOf(
            {
                start: new Date(2026, 11, 9, 10),
                end: new Date(2026, 11, 9, 11),
                allDay: false,
            },
            true,
        ),
        { day: "2026-12-09", start: "10:00", end: "" },
    );
    assert.deepEqual(
        newTaskPlan({ day: "2026-12-09", start: "10:00", end: "" }),
        { ps: "2026-12-09T10:00:00+01:00", pe: null },
    );
    // Clearing the end is a change; keeping no end is none.
    const saved = { day: "2026-12-09", start: "10:00", end: "11:00" };
    assert.deepEqual(planChange(saved, { ...saved, end: "" }), {
        kind: "timed",
        start: new Date(2026, 11, 9, 10),
        minutes: null,
    });
    assert.deepEqual(planChange({ ...saved, end: "" }, { ...saved, end: "" }), {
        kind: "none",
    });
});

test("a start keeps the length; from the whole day it gets the default hour", () => {
    assert.deepEqual(
        withStart({ day: "2026-12-09", start: "10:00", end: "11:30" }, "14:00"),
        { day: "2026-12-09", start: "14:00", end: "15:30" },
    );
    // From the whole day, or a start without an end: no end (Wim, 2026-12-04).
    assert.deepEqual(
        withStart({ day: "2026-12-09", start: "", end: "" }, "09:00"),
        { day: "2026-12-09", start: "09:00", end: "" },
    );
    assert.deepEqual(
        withStart({ day: "2026-12-09", start: "10:00", end: "" }, "14:00"),
        { day: "2026-12-09", start: "14:00", end: "" },
    );
    assert.deepEqual(
        withStart({ day: "2026-12-09", start: "22:00", end: "23:30" }, "23:00"),
        { day: "2026-12-09", start: "23:00", end: "00:00" },
    );
    assert.deepEqual(
        withStart({ day: "2026-12-09", start: "10:00", end: "11:00" }, ""),
        { day: "2026-12-09", start: "", end: "" },
    );
    assert.deepEqual(
        withDay(
            { day: "2026-12-09", start: "10:00", end: "11:00" },
            "2026-12-10",
        ),
        { day: "2026-12-10", start: "10:00", end: "11:00" },
    );
    assert.deepEqual(
        withDay({ day: "2026-12-09", start: "10:00", end: "11:00" }, ""),
        { day: "", start: "", end: "" },
    );
});

test("slot choices: the project’s coming slots, soonest first, plus the current one", () => {
    const slot = (id, d, h, project = "Van Dam") => ({
        id,
        calId: "slots",
        start: new Date(2026, 11, d, h),
        end: new Date(2026, 11, d, h + 2),
        description: `Tijdslot van de Planner\nProject: ${project}`,
    });
    const events = [
        slot("c", 10, 9),
        slot("a", 3, 9),
        slot("b", 9, 10),
        slot("x", 9, 14, "Ander"),
        { ...slot("m", 9, 8), hasGuests: true },
    ];
    const now = new Date(2026, 11, 4, 9);
    const projects = [{ id: "p1", name: "Van Dam", slotCal: "slots" }];
    assert.deepEqual(
        slotChoices(events, {
            projects,
            projectName: "van dam",
            now,
        }).map((e) => e.id),
        ["b", "c"],
    );
    assert.deepEqual(
        slotChoices(events, {
            projects,
            projectName: "Van Dam",
            now,
            currentId: "a",
        }).map((e) => e.id),
        ["a", "b", "c"],
    );
    // The other projects' coming slots, found by typing in the menu (Wim, 2026-12-20).
    const more = slotChoicesMore(events, { projects, projectName: "Van Dam", now }).map((e) => e.id);
    assert.ok(more.includes("x"));
    assert.ok(!more.includes("b") && !more.includes("c") && !more.includes("a"));
    assert.deepEqual(
        slotChoices(events, {
            projects: [{ id: "p1", name: "Van Dam", slotCal: null }],
            projectName: "Van Dam",
            now,
        }),
        [],
    );
});

test("planChange: a slot picked wins, leaving a slot saves the fields, nothing changed saves nothing", () => {
    const saved = { day: "2026-12-09", start: "10:00", end: "11:00" };
    assert.deepEqual(planChange(saved, saved, null, "b"), {
        kind: "slot",
        id: "b",
    });
    assert.equal(planChange(saved, { ...saved }, "a", "a").kind, "none");
    assert.equal(planChange(saved, { ...saved }).kind, "none");
    const out = planChange(saved, { ...saved }, "a", null);
    assert.equal(out.kind, "timed");
    assert.equal(out.minutes, 60);
    assert.equal(
        planChange(saved, { day: "", start: "", end: "" }).kind,
        "unplan",
    );
    assert.equal(planChange(saved, { ...saved, end: "09:00" }).kind, "none");
    assert.equal(
        planChange(saved, { day: "2026-12-09", start: "", end: "" }).kind,
        "allDay",
    );
});

test("typedDay: only a complete date or a cleared field counts while typing", () => {
    assert.equal(typedDay("2026-12-04"), "2026-12-04");
    assert.equal(typedDay("0002-12-04"), null);
    assert.equal(typedDay("0202-12-04"), null);
    assert.equal(typedDay("", true), null);
    assert.equal(typedDay(""), "");
});

test("newTaskPlan: nothing, a whole day, a time, a slot, or null while invalid", () => {
    assert.deepEqual(newTaskPlan({ day: "", start: "", end: "" }), {
        ps: null,
        pe: null,
    });
    assert.deepEqual(newTaskPlan({ day: "2026-12-09", start: "", end: "" }), {
        ps: "2026-12-09",
        pe: null,
    });
    assert.deepEqual(
        newTaskPlan({ day: "2026-12-09", start: "10:00", end: "11:30" }),
        { ps: "2026-12-09T10:00:00+01:00", pe: "2026-12-09T11:30:00+01:00" },
    );
    assert.deepEqual(
        newTaskPlan({ day: "2026-12-09", start: "23:00", end: "00:00" }),
        { ps: "2026-12-09T23:00:00+01:00", pe: "2026-12-10T00:00:00+01:00" },
    );
    assert.equal(
        newTaskPlan({ day: "2026-12-09", start: "11:00", end: "10:00" }),
        null,
    );
    const slot = {
        start: "2026-12-10T09:00:00+01:00",
        end: "2026-12-10T11:00:00+01:00",
    };
    assert.deepEqual(newTaskPlan({ day: "", start: "", end: "" }, slot), {
        ps: "2026-12-10T09:00:00+01:00",
        pe: "2026-12-10T11:00:00+01:00",
    });
});

// A planning over midnight or several days could not be saved, or shrank to one day (audit 2026-12-22).
test("a planning that ends on a later day keeps its length", () => {
    const day = "2026-12-28";
    const night = fieldsOf({ start: new Date(2026, 11, 28, 23), end: new Date(2026, 11, 29, 1), allDay: false });
    assert.deepEqual(night, { day, start: "23:00", end: "01:00", days: 1, night: true });
    assert.equal(planOf(night).minutes, 120);
    assert.equal(planChange(night, { ...night }).kind, "none");
    assert.deepEqual(planChange(night, withDay(night, "2026-12-30")), { kind: "timed", start: new Date(2026, 11, 30, 23), minutes: 120 });
    assert.deepEqual(withStart(night, "20:00"), { day, start: "20:00", end: "22:00", night: true });
    assert.deepEqual(withStart(night, "22:00"), { day, start: "22:00", end: "00:00", night: true });
    assert.deepEqual(withStart(night, "23:30"), { day, start: "23:30", end: "01:30", days: 1, night: true });
    // More than a day that ends at midnight is no night: another end keeps its days (audit 2026-12-29, round 5).
    assert.equal(fieldsOf({ start: new Date(2026, 11, 28, 21, 30), end: new Date(2026, 11, 30), allDay: false }).night, undefined);
    assert.deepEqual(withEnd(night, "23:30"), { day, start: "23:00", end: "23:30", night: true });
    assert.deepEqual(withEnd(night, "02:00"), { day, start: "23:00", end: "02:00", days: 1, night: true });
    // Step by step (arrow keys, the time dial) past midnight and back, or typed again: nothing is lost.
    assert.deepEqual(withEnd(withEnd(withEnd(night, "00:00"), "23:45"), "00:15"), { ...night, end: "00:15" });
    assert.deepEqual(withStart(withStart(night, "22:00"), "23:00"), night);
    assert.deepEqual(planOf(withEnd(night, "")), { kind: "timed", start: new Date(2026, 11, 28, 23), minutes: null });
    assert.deepEqual(withEnd(withEnd(night, ""), "01:00"), night);
    assert.deepEqual(withDay(night, ""), { day: "", start: "", end: "" });
    const long = fieldsOf({ start: new Date(2026, 11, 28, 14), end: new Date(2026, 11, 30, 10), allDay: false });
    assert.deepEqual(withEnd(long, "15:00"), { ...long, end: "15:00" });
    assert.deepEqual(withEnd(withEnd(long, ""), "10:00"), long);
    assert.equal(endDay(long), "2026-12-30");
    assert.equal(endDay(withEnd(long, "")), "");
    const next = fieldsOf({ start: new Date(2026, 11, 28, 10), end: new Date(2026, 11, 29, 12), allDay: false });
    assert.deepEqual(withEnd(withEnd(next, "09:00"), "12:00"), next);
    assert.equal(endDay({ day, start: "", end: "" }), "");
    // Until midnight is the same day.
    assert.deepEqual(fieldsOf({ start: new Date(2026, 11, 28, 23), end: new Date(2026, 11, 29), allDay: false }), { day, start: "23:00", end: "00:00" });
});

test("whole days keep how many they are on another day", () => {
    const saved = fieldsOf({ start: new Date(2026, 11, 7), end: new Date(2026, 11, 10), allDay: true });
    assert.deepEqual(saved, { day: "2026-12-07", start: "", end: "", days: 2 });
    const moved = withDay(saved, "2026-12-08");
    assert.deepEqual(planChange(saved, moved), { kind: "allDay", start: new Date(2026, 11, 8), days: 2 });
    assert.deepEqual(newTaskPlan(moved), { ps: "2026-12-08", pe: "2026-12-10" });
    assert.deepEqual(newTaskPlan({ day: "2026-12-08", start: "", end: "" }), { ps: "2026-12-08", pe: null });
});

test('an end that the clock skips on the first day still counts on the next one (audit 2026-12-23, round 3)', () => {
  // 28 March 2027 has no 02:30 in Brussels, 29 March has.
  const plan = planOf({ day: '2027-03-28', start: '01:00', end: '02:30', days: 1 });
  assert.equal(plan.kind, 'timed');
  const end = new Date(plan.start.getTime() + plan.minutes * 60000);
  assert.deepEqual([end.getDate(), end.getHours(), end.getMinutes()], [29, 2, 30]);
});

import { test } from "node:test";
import assert from "node:assert/strict";
import {
    calendarChanged,
    calendarReset,
    calendarShown,
    filterCalendars,
    resetPatch,
    tasksChanged,
    timeChanged,
} from "./filterReset.js";

test("Wissen works only while a filter is on", () => {
    assert.equal(
        tasksChanged({ tasksHidden: [], tasksFilter: {}, tasksDates: null }),
        false,
    );
    assert.equal(tasksChanged({ tasksHidden: ["p"], tasksFilter: {} }), true);
    assert.equal(
        tasksChanged({
            tasksHidden: [],
            tasksFilter: {},
            tasksDates: { field: "deadline", range: "today" },
        }),
        true,
    );
    assert.equal(
        timeChanged({ timeHidden: [], timeFilter: { status: ["Bezig"] } }),
        true,
    );
    assert.equal(
        timeChanged({ timeHidden: [], timeFilter: { status: [] } }),
        false,
    );
    assert.equal(
        timeChanged({ timeHidden: [], timeFilter: {}, timePeriod: { kind: "all" } }),
        false,
    );
    assert.equal(
        timeChanged({
            timeHidden: [],
            timeFilter: {},
            timePeriod: { kind: "custom", from: "2026-12-01", to: "2026-12-03" },
        }),
        true,
    );
    assert.deepEqual(resetPatch("time", { kind: "month" }).timePeriod, { kind: "month" });
    assert.deepEqual(
        resetPatch("time", { kind: "custom", from: "2026-12-01", to: "2026-12-03" }).timePeriod,
        { kind: "week" },
    );
    assert.deepEqual(resetPatch("time"), {
        timeHidden: [],
        timeFilter: {},
        timePeriod: { kind: "week" },
    });
    assert.equal(tasksChanged(resetPatch("tasks")), false);
});

test("the calendar filter’s Wissen shows every project again and keeps Settings", () => {
    const s = {
        cal: { a: { on: false, color: "#fff" }, b: { on: true } },
        projects: [{ id: "p", hidden: true }],
    };
    assert.equal(calendarChanged(s, ["a", "b"]), true);
    const r = calendarReset(s);
    assert.equal(calendarChanged(r, ["a", "b"]), false);
    // A calendar off in Settings stays off: Wissen only clears the filter.
    assert.equal(r.cal.a.on, false);
    assert.equal(r.cal.a.color, "#fff");
    assert.equal(r.projects[0].hidden, false);
});

test("a calendar off in Settings is no filter row and lights no filter mark", () => {
    const s = { cal: { off: { on: false }, b: { on: true } }, projects: [] };
    assert.deepEqual(
        filterCalendars([{ id: "off" }, { id: "b" }, { id: "new" }], s).map((c) => c.id),
        ["b", "new"],
    );
    assert.equal(calendarChanged(s, ["off", "b"], []), false);
    assert.equal(calendarChanged(s, ["off", "b"], ["off"]), false);
    assert.equal(calendarChanged(s, ["off", "b"], ["b"]), true);
});

test("the filter hides a calendar on this device without touching Settings", () => {
    const s = { cal: { off: { on: false }, b: { on: true } } };
    assert.equal(calendarShown(s, [], "b"), true);
    assert.equal(calendarShown(s, ["b"], "b"), false);
    assert.equal(calendarShown(s, [], "off"), false);
    assert.equal(calendarShown(s, [], "unknown"), true);
});

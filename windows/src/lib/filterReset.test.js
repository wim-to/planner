import { test } from "node:test";
import assert from "node:assert/strict";
import {
    calendarChanged,
    calendarReset,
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

test("the calendar filter’s Wissen shows every calendar and project again, colours kept", () => {
    const s = {
        cal: { a: { on: false, color: "#fff" }, b: { on: true } },
        projects: [{ id: "p", hidden: true }],
    };
    assert.equal(calendarChanged(s, ["a", "b"]), true);
    const r = calendarReset(s, ["a", "b"]);
    assert.equal(calendarChanged(r, ["a", "b"]), false);
    assert.equal(r.cal.a.color, "#fff");
    assert.equal(r.projects[0].hidden, false);
});

import { test } from "node:test";
import assert from "node:assert/strict";
import {
    calendarChanged,
    routineCategoryKey,
    routineShown,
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
        timeInvoiced: true,
    });
    // Niet gefactureerd is a filter (2026-12-15: it left the list's top), where a project uses invoicing.
    const invoicing = [{ time: { invoiced: "Gefactureerd" } }];
    assert.equal(timeChanged({ timeHidden: [], timeFilter: {}, timeInvoiced: false }, invoicing), true);
    assert.equal(timeChanged({ timeHidden: [], timeFilter: {}, timeInvoiced: false }, [{ time: {} }]), false);
    assert.equal(timeChanged({ timeHidden: [], timeFilter: {}, timeInvoiced: true }, invoicing), false);
    // Niet ingepland too, and Wissen takes it off.
    assert.equal(tasksChanged({ tasksHidden: [], tasksFilter: {}, tasksScope: "unplanned" }), true);
    assert.equal(resetPatch("tasks").tasksScope, "all");
    assert.equal(tasksChanged(resetPatch("tasks")), false);
    // Taken's bar buttons (Deze week, Deze maand, Alle) light no mark and Wissen keeps them.
    const week = { field: "deadline", range: "thisWeek" };
    assert.equal(tasksChanged({ tasksHidden: [], tasksFilter: {}, tasksDates: week }), false);
    assert.equal(resetPatch("tasks", week).tasksDates.range, "thisWeek");
    assert.equal(resetPatch("tasks", { field: "planning", range: "nextWeek" }).tasksDates.range, "any");
    assert.equal(tasksChanged({ tasksHidden: [], tasksFilter: {}, tasksDates: { field: "planning", range: "any" } }), true);
});

test("the calendar filter has no projects: a project hidden before lights no filter mark", () => {
    const s = {
        cal: { a: { on: false, color: "#fff" }, b: { on: true } },
        projects: [{ id: "p", hidden: true }],
    };
    assert.equal(calendarChanged(s, ["a", "b"]), false);
    assert.equal(calendarChanged(s, ["a", "b"], ["b"]), true);
});

test("a project's time slot calendar is a filter row even when it is off in Settings", () => {
    const s = { cal: { off: { on: false } }, projects: [{ id: "p", slotCal: "off" }] };
    assert.deepEqual(filterCalendars([{ id: "off" }], s).map((c) => c.id), ["off"]);
    assert.equal(calendarChanged(s, ["off"], ["off"]), true);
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

test('a routine category left out of the calendar (Wim, 2026-12-15)', () => {
  const hidden = [routineCategoryKey(' Medicatie ')];
  assert.deepEqual(hidden, ['rc:Medicatie']);
  assert.equal(routineShown(hidden, 'Medicatie'), false);
  assert.equal(routineShown(hidden, 'Sport'), true);
  assert.equal(routineShown(hidden, ''), true);
  assert.equal(routineShown(['rc:'], undefined), false);
  // It marks the calendar filter as changed, without any calendar left out.
  assert.equal(calendarChanged({ cal: {}, projects: [] }, [], hidden), true);
});

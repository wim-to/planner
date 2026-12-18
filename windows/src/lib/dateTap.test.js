import { test } from "node:test";
import assert from "node:assert/strict";
import { dateTap } from "./dateTap.js";

test("a date makes a whole-day item only in Dag", () => {
    assert.equal(dateTap(1), "newAllDay");
    assert.equal(dateTap(3), "openDay");
    assert.equal(dateTap(7), "openDay");
});

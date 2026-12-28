import { test } from "node:test";
import assert from "node:assert/strict";
import { dateTap } from "./dateTap.js";

test("a date makes a whole-day item only on the chosen day", () => {
    assert.equal(dateTap(true), "newAllDay");
    assert.equal(dateTap(false), "openDay");
});

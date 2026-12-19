import { test } from "node:test";
import assert from "node:assert/strict";
import { DWELL_MS, dwelt, edgeStep } from "./edgeScroll.js";

test("scrolls up near the top and down near the bottom", () => {
    assert.ok(edgeStep(110, 100, 1000, 48, 10) < 0);
    assert.ok(edgeStep(990, 100, 1000, 48, 10) > 0);
    assert.equal(edgeStep(500, 100, 1000, 48, 10), 0);
});

test("goes faster the closer the pointer is to the end", () => {
    const entering = edgeStep(1000 - 47, 100, 1000, 48, 10);
    assert.ok(entering >= 2.4 && entering <= 3);
    assert.equal(edgeStep(1000, 100, 1000, 48, 10), 10);
    assert.equal(edgeStep(100, 100, 1000, 48, 10), -10);
});

test("stays put outside the visible part or when it is too short", () => {
    assert.equal(edgeStep(90, 100, 1000, 48, 10), 0);
    assert.equal(edgeStep(1010, 100, 1000, 48, 10), 0);
    assert.equal(edgeStep(110, 100, 180, 48, 10), 0);
});

test("passing through an edge doesn't scroll, only staying there", () => {
    assert.equal(dwelt(null, 5000), false);
    assert.equal(dwelt(1000, 1100), false);
    assert.equal(dwelt(1000, 1000 + DWELL_MS), true);
});

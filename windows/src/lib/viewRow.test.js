import { test } from "node:test";
import assert from "node:assert/strict";
import { labelsFit } from "./viewRow.js";

test("Dag, 3 dagen, Week, Maand, Planning fit on a 360 px phone", () => {
    assert.equal(labelsFit([28, 52, 38, 46, 58], 328, 16, 2), true);
});

test("a long label (Terminübersicht) does not fit: icons instead", () => {
    assert.equal(labelsFit([28, 44, 44, 40, 110], 328, 16, 2), false);
});

test("no labels always fit", () => {
    assert.equal(labelsFit([], 0, 16, 2), true);
});

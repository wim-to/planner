import { test } from "node:test";
import assert from "node:assert/strict";
import { SEARCH_ABOVE, filterOptions, flatOptions, fold, matches, searchable } from "./optionSearch.js";

const many = (n) => Array.from({ length: n }, (_, i) => [String(i), `Optie ${i}`]);

test("a list gets a search field only above the threshold", () => {
    assert.equal(SEARCH_ABOVE, 8);
    assert.equal(searchable(many(8)), false);
    assert.equal(searchable(many(9)), true);
    assert.equal(searchable([{ group: "A", options: many(5) }, { group: "B", options: many(5) }]), true);
    assert.equal(searchable([]), false);
});

test("matching ignores case and accents, and every word must be there", () => {
    assert.equal(fold("  Über Café "), "uber cafe");
    assert.ok(matches("Café Brussel", "cafe"));
    assert.ok(matches("Klant: Over Kortrijk", "kort klant"));
    assert.ok(!matches("Klant: Over Kortrijk", "kort gent"));
    assert.ok(matches("Iets", ""));
    assert.ok(matches("Iets", "   "));
});

test("options are flattened with their group and values as text", () => {
    assert.deepEqual(flatOptions([[1, "Een"], { value: 2, label: "Twee" }, { group: "G", options: [["3", "Drie"]] }]), [
        { value: "1", label: "Een", group: null },
        { value: "2", label: "Twee", group: null },
        { value: "3", label: "Drie", group: "G" },
    ]);
    assert.deepEqual(flatOptions([{ value: "a", label: "A", disabled: true }]), [{ value: "a", label: "A", disabled: true, group: null }]);
});

test("filtering keeps the order and the groups", () => {
    const flat = flatOptions([{ group: "Werk", options: [["a", "Planning"], ["b", "Facturen"]] }, { group: "Thuis", options: [["c", "Plantjes"]] }]);
    assert.deepEqual(filterOptions(flat, "plan").map((o) => [o.value, o.group]), [["a", "Werk"], ["c", "Thuis"]]);
    assert.equal(filterOptions(flat, "").length, 3);
});

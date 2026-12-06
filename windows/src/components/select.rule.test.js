// Guards docs/ui-rules.md, "Dropdowns": every dropdown is the shared Select (Select.jsx), so a
// list with many options (projects, tasks, calendars, Notion properties, Toggl projects) always
// gets its search field. A plain <select> anywhere else would be a long list without one.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";

const SRC = new URL("../", import.meta.url);

function sources(dir) {
    const out = [];
    for (const e of readdirSync(dir, { withFileTypes: true })) {
        const url = new URL(e.name + (e.isDirectory() ? "/" : ""), dir);
        if (e.isDirectory()) out.push(...sources(url));
        else if (/\.jsx?$/.test(e.name) && !/\.test\.jsx?$/.test(e.name)) out.push(url);
    }
    return out;
}

test("no plain <select> outside the shared Select", () => {
    const found = [];
    for (const url of sources(SRC)) {
        if (url.pathname.endsWith("/components/Select.jsx")) continue;
        const src = readFileSync(url, "utf8");
        src.split("\n").forEach((line, i) => {
            if (/<select\b|<optgroup\b/.test(line)) found.push(`${url.pathname.split("/src/")[1]}:${i + 1}`);
        });
    }
    assert.deepEqual(found, [], "use <Select options={…}> from components/Select.jsx");
});

test("the shared Select and the multi-select search long lists", () => {
    const select = readFileSync(new URL("Select.jsx", import.meta.url), "utf8");
    assert.match(select, /searchable\(options\)/);
    const multi = readFileSync(new URL("ExtraFields.jsx", import.meta.url), "utf8");
    assert.match(multi, /searchable\(names/);
});

// Clicking an option's name (not its box) moved the focus to nothing, the menu's onBlur closed
// it, and nothing was ticked (Wim, 2026-12-06). Every option row keeps the focus on mousedown.
test("dropdown option rows keep the focus when pressed", () => {
    const multi = readFileSync(new URL("ExtraFields.jsx", import.meta.url), "utf8");
    const rows = multi.split("\n").filter((l) => l.includes("<label key={n} className=\"check\""));
    assert.ok(rows.length > 0, "MultiSelect option rows not found");
    for (const row of rows) assert.match(row, /onMouseDown=\{\(e\) => e\.preventDefault\(\)\}/);
    const select = readFileSync(new URL("Select.jsx", import.meta.url), "utf8");
    assert.match(select, /role="option"[\s\S]*?onMouseDown=\{\(e\) => e\.preventDefault\(\)\}/);
});

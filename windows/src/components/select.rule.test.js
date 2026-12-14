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

// docs/ui-rules.md, "Two or three options": a choice of two or three is the segmented control
// (Segmented in ui.jsx), never a dropdown (Bezet / Beschikbaar, 24 / 12 uur, Dag / Week / Maand).
// The calendar sync's choices are left out: they are a desktop-only page with long labels.
test("a choice of two or three options is Segmented, not a Select", () => {
    const found = [];
    for (const url of sources(SRC)) {
        const src = readFileSync(url, "utf8");
        for (const m of src.matchAll(/<Select\b/g)) {
            const tag = src.slice(m.index, src.indexOf("/>", m.index));
            const opts = tag.match(/options=\{\[([\s\S]*)\]\}/);
            if (!opts || opts[1].includes("...") || /calsync\./.test(opts[1])) continue;
            const count = (opts[1].match(/\[\s*["'`]/g) || []).length;
            if (count >= 2 && count <= 3) found.push(`${url.pathname.split("/src/")[1]}:${src.slice(0, m.index).split("\n").length}`);
        }
    }
    assert.deepEqual(found, [], "use <Segmented> for two or three options");
});

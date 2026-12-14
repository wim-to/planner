// Guards the filter rule in docs/ui-rules.md ("Filters apply at once"): every control in a filter
// panel (Agenda, Taken, Tijd) writes its value the moment it changes, so the calendar and the lists
// follow while the panel is open. No draft kept in the panel until Klaar: Klaar only closes it.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const src = readFileSync(new URL("Tasks.jsx", import.meta.url), "utf8");
// The period and scope fields every tab's filter shares (Wim, 2026-12-14) live in TabTop.jsx.
const top = readFileSync(new URL("TabTop.jsx", import.meta.url), "utf8");

/** The source of the top-level function `name` in Tasks.jsx or TabTop.jsx, up to the next top-level declaration. */
function body(name) {
    const re = new RegExp(`^(export )?function ${name}\\(`, "m");
    const file = re.test(src) ? src : top;
    const start = file.search(re);
    assert.ok(start >= 0, `${name} not found in Tasks.jsx or TabTop.jsx`);
    const rest = file.slice(start + 1);
    const next = rest.search(/^(export )?(function|const|let) /m);
    return next < 0 ? rest : rest.slice(0, next);
}

const FILTERS = [
    "FilterPanel",
    "TabFilterPanel",
    "ScopeField",
    "PeriodField",
    "DateFilter",
    "FacetFilters",
];

test("filter panels keep no draft of their own", () => {
    const drafts = FILTERS.filter((f) => /\buse(State|Reducer)\(/.test(body(f)));
    assert.deepEqual(drafts, [], "write each change to the store at once (setDevice, updateSettings, setTimePeriod)");
});

test("Klaar in a filter panel only closes it", () => {
    for (const f of ["FilterPanel", "TabFilterPanel"]) {
        const b = body(f);
        assert.match(b, /className="btn primary" onClick=\{onClose\}/, `${f}: Klaar is onClick={onClose}, nothing else`);
    }
});

/** Every opening tag of `names` in `code`, read up to its closing ">" outside braces. */
function tags(code, names) {
    const out = [];
    const re = new RegExp(`<(${names.join("|")})\\b`, "g");
    let m;
    while ((m = re.exec(code))) {
        let depth = 0;
        let i = m.index;
        for (; i < code.length; i++) {
            const c = code[i];
            if (c === "{") depth++;
            else if (c === "}") depth--;
            else if (c === ">" && depth === 0) break;
        }
        out.push(code.slice(m.index, i + 1));
    }
    return out;
}

test("every checkbox and choice in a filter writes on change", () => {
    const missing = [];
    let seen = 0;
    for (const f of FILTERS) {
        for (const tag of tags(body(f), ["input", "Segmented", "Select", "DateInput"])) {
            seen++;
            if (!/\bonChange=/.test(tag)) missing.push(`${f}: ${tag.slice(0, 60)}`);
        }
    }
    assert.ok(seen >= 8, "the filter controls were not found; update this test with Tasks.jsx");
    assert.deepEqual(missing, [], "a filter control applies on change, not on Klaar");
});

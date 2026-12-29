// Guards the shared UI rules in docs/ui-rules.md: every field on an item panel carries its
// concept icon, titles are edited in place as the heading, and the Dutch words stay the shared
// ones. A screen that drifts from the others fails here instead of in the next review round.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (name) => readFileSync(new URL(name, import.meta.url), "utf8");
const PANELS = ["Panels.jsx", "Time.jsx", "Tasks.jsx", "ExtraFields.jsx"];

/** Every `<Field ...>` opening tag in a file, with the line it starts on. */
function fieldTags(src) {
    const out = [];
    const re = /<Field\b/g;
    let m;
    while ((m = re.exec(src))) {
        let depth = 0;
        let i = m.index;
        for (; i < src.length; i++) {
            const c = src[i];
            if (c === "{") depth++;
            else if (c === "}") depth--;
            else if (c === ">" && depth === 0) break;
        }
        out.push({
            tag: src.slice(m.index, i + 1),
            line: src.slice(0, m.index).split("\n").length,
        });
    }
    return out;
}

test("every field on an item panel has an icon", () => {
    const missing = [];
    for (const name of PANELS) {
        for (const { tag, line } of fieldTags(read(name))) {
            if (!/\bicon=/.test(tag)) missing.push(`${name}:${line}`);
        }
    }
    assert.deepEqual(missing, [], "add icon={FIELD_ICON.x} (fieldIcons.jsx)");
});

test("every hand-made field label has an icon too", () => {
    const missing = [];
    for (const name of PANELS) {
        const src = read(name);
        const re = /className="field-label[^"]*"/g;
        let m;
        while ((m = re.exec(src))) {
            if (!src.slice(m.index, m.index + 300).includes("field-icon")) {
                missing.push(`${name}:${src.slice(0, m.index).split("\n").length}`);
            }
        }
    }
    assert.deepEqual(missing, [], "put a field-icon span before the label");
});

test("titles are edited in place, never in a labelled title field", () => {
    const boxed = [];
    for (const name of PANELS) {
        for (const { tag, line } of fieldTags(read(name))) {
            // A timer's title (its description) too: never a "Titel" or "Beschrijving" field.
            if (/label=\{t\(["'](task\.title|event\.title|slot\.title|event\.name|time\.description)["']\)\}/.test(tag)) boxed.push(`${name}:${line}`);
        }
    }
    assert.deepEqual(boxed, [], "use <TitleInput> from ui.jsx");
});

test("Dutch uses the shared words", () => {
    const nl = read("../locales/nl-BE.js");
    assert.ok(!/Ingepland op/.test(nl), "a row shows the planning after its icon, without words");
    for (const word of ["Bewaren", "Starttijd", "Eindtijd"]) {
        assert.ok(!new RegExp(`'${word}'`).test(nl), `"${word}" is not a shared word`);
    }
});

test("every item names its project with the one project line", () => {
    const src = read("Panels.jsx");
    // The task, the time entry and the Toggl entry: ProjectLine (ui.jsx), never a hand-made line.
    assert.ok((src.match(/<ProjectLine\b/g) || []).length >= 3, "use <ProjectLine> on each item panel");
    assert.ok(!/className="row muted small">\s*<span\s+className="sq"/.test(src), "no hand-made project line");
    // A logged entry's description is its title, as on the phone: the entry and the Toggl entry.
    assert.ok((src.match(/<TitleInput\s+label=\{t\("event\.name"\)\}/g) || []).length >= 2, "a time entry's description is its TitleInput");
    // The new timer and the stop form too (Wim, 2026-12-06: "Beschrijving" is the timer's title).
    const time = read("Time.jsx");
    assert.ok((time.match(/<TitleInput label=\{t\('event\.name'\)\}/g) || []).length >= 2, "a timer's title is its TitleInput");
});

test("no question words as labels", () => {
    // Wim, 2026-12-06: "Wanneer", "Waar" and the like are no labels. A row names its field
    // ("Planning", "Deadline", "Locatie") or shows only its value, as an appointment's date.
    const words = new Set([
        "when", "where", "who", "what", "how", "why",
        "wanneer", "waar", "wie", "wat", "hoe", "waarom",
        "wann", "wo", "wer", "was", "warum",
        "quand", "où", "qui", "quoi", "comment", "pourquoi",
        "cuándo", "dónde", "quién", "qué", "cómo", "por qué",
        "quando", "dove", "chi", "cosa", "come", "perché",
    ]);
    const found = [];
    for (const lang of ["en-GB", "nl-BE", "de", "fr", "es", "it"]) {
        const src = read(`../locales/${lang}.js`);
        for (const m of src.matchAll(/'([\w.]+)':\s*'((?:[^'\\]|\\.)*)'/g)) {
            if (words.has(m[2].trim().replace(/[?:]+$/, "").toLowerCase())) found.push(`${lang}: ${m[1]} = ${m[2]}`);
        }
    }
    assert.deepEqual(found, [], "a string is only a question word (docs/ui-rules.md)");
});

test("a task added to a time slot is planned in it, not only a moved one (Wim, 2026-12-11; own time inside it kept, 2026-12-19)", () => {
    const store = read("../store/useStore.js");
    const body = store.slice(store.indexOf("async addToSlot("), store.indexOf("async reorderSlot("));
    assert.match(body, /const plan = get\(\)\.slotJoinPlan\(mine, saved\);/);
    assert.match(body, /await get\(\)\.setPlanning\(mine, plan\.ps, plan\.pe\)/);
    // slotJoinPlan: the task's own planning inside the slot, else the slot's times.
    const join = store.slice(store.indexOf("slotJoinPlan(task, ev) {"), store.indexOf("slotJoinPlan(task, ev) {") + 220);
    assert.match(join, /return \{ ps: offsetISO\(ev\.start\), pe: offsetISO\(ev\.end\) \}/);
});

test("a panel's parts never shrink: the kind tabs of Nieuw stay visible above a long form (UX-1)", () => {
    const css = read("../index.css");
    assert.match(css, /\.panel-body > \*,\s*\.panel-contents > \* \{\s*flex-shrink: 0;/);
    assert.doesNotMatch(read("Panels.jsx"), /display: "contents"/, "wrap with className=\"panel-contents\" so the rule above reaches the parts");
});

/** The source of one top-level function, from its declaration to the next one. */
function fnSource(src, name) {
    const at = src.search(new RegExp(`function ${name}\\(`));
    assert.ok(at >= 0, `${name} not found`);
    const next = src.slice(at + 10).search(/\n(export )?function [A-Z]/);
    return next < 0 ? src.slice(at) : src.slice(at, at + 10 + next);
}

test("a new item's form uses the same cards as the open item (visual audit 2026-12-16)", () => {
    // Nieuw › Afspraak/Projecttijd, Taak and Timer: the date and time in a card, as EventPanel,
    // TaskPanel and TimePanel show them, so a form doesn't change shape once the item is made.
    const time = fnSource(read("Panels.jsx"), "TimeForm");
    assert.match(time, /<FormCard>\s*<ZonedTimeFields/);
    assert.match(fnSource(read("Panels.jsx"), "EventPanel"), /<FormCard>\s*\{canEdit \? \(\s*<>\s*<ZonedTimeFields/);
    assert.match(time, /<FormCard title=\{t\("event\.details"\)\}>/);
    const task = fnSource(read("Tasks.jsx"), "TaskForm");
    assert.match(task, /<FormCard title=\{t\("task\.deadline"\)\}>/);
    assert.match(task, /<FormCard title=\{t\("task\.planning"\)\}>/);
    const timer = fnSource(read("Time.jsx"), "TimerForm");
    assert.match(timer, /<FormCard>\s*<TimeFields/);
});

test("a project's colour is a dot everywhere, never a square (visual audit 2026-12-16)", () => {
    const css = read("../index.css");
    const sq = css.match(/\n\.sq \{[^}]*\}/);
    assert.ok(sq, ".sq rule missing");
    assert.match(sq[0], /border-radius: 50%/);
});

test("a calendar block's time is one line, never half a line (visual audit 2026-12-16)", () => {
    const css = read("../index.css");
    const bm = css.match(/\n\.block \.bm \{[^}]*\}/);
    assert.ok(bm, ".block .bm rule missing");
    assert.match(bm[0], /height: 1\.3em/);
    assert.match(bm[0], /overflow: hidden/);
});

test("a block in the hour grid shows its time only while its end is dragged (Wim, 2026-12-24)", () => {
    for (const [file, name] of [["Calendar.jsx", "Block"], ["RoutineCalendar.jsx", "RoutineBlock"]]) {
        const src = fnSource(read(file), name);
        assert.equal(src.split('className="bm"').length, 2, `${name}: one time line`);
        assert.match(src, /\{sizing && \(\s*<span className="bm">/);
        assert.match(src, /const sizing = resizeTo !== null;/);
    }
});

test("Dag has its date beside the all-day row, which is always there (Wim, 2026-12-29)", () => {
    const grid = fnSource(read("Calendar.jsx"), "TimeGrid");
    assert.match(grid, /const dateBeside = days\.length === 1;/);
    assert.match(grid, /\{!dateBeside && \(\s*<div\s+className="grid-head gutter"/);
    assert.match(grid, /\{\(dateBeside \|\| lines > 0\) && \(/);
    assert.match(grid, /\{dateBeside && head\(days\[0\]\)\}/);
    // The date has its own click there: the column under it would make a second new item.
    assert.match(grid, /onClick=\{dateBeside \? undefined : /);
});

test("a routine is its own card, like a task and a time entry (Wim, 2026-12-16)", () => {
    const css = read("../index.css");
    const row = css.match(/\n\.routine-row \{[^}]*\}/);
    const list = css.match(/\n\.routine-list \{[^}]*\}/);
    assert.ok(row && list, "routine rules missing");
    assert.match(row[0], /border: 1px solid var\(--border\)/);
    assert.match(row[0], /border-radius: var\(--r-m\)/);
    assert.doesNotMatch(list[0], /border/);
    assert.doesNotMatch(css, /\.routine-row \+ \.routine-row/);
});

test("Back after a clicked day returns to the view it came from (Wim, 2026-12-17)", () => {
    const app = read("../App.jsx");
    const store = read("../store/useStore.js");
    assert.match(app, /ArrowLeft[\s\S]{0,160}back\(\)/);
    assert.match(store, /dayBackTo\(/);
});

test("a store read never returns a new {} or [] as its fallback (it loops React until the screen goes blank)", async () => {
    const { readdirSync } = await import("node:fs");
    const bad = [];
    for (const dir of ["./", "../"]) {
        for (const f of readdirSync(new URL(dir, import.meta.url))) {
            if (!/\.jsx?$/.test(f) || f.includes(".test.")) continue;
            read(dir + f).split("\n").forEach((line, i) => {
                if (/useStore\(\(s\) =>.*\|\| (\{\}|\[\])\);/.test(line)) bad.push(`${f}:${i + 1}`);
            });
        }
    }
    assert.deepEqual(bad, []);
});

test("a field value is cleared in its own picker, never with a ✕ beside it (Wim, 2026-12-16)", async () => {
    const { readdirSync } = await import("node:fs");
    const bad = [];
    for (const f of readdirSync(new URL("./", import.meta.url))) {
        if (!/\.jsx$/.test(f) || f.includes(".test.")) continue;
        const src = read("./" + f);
        // An icon button whose label is a "no value" word and whose click empties a field.
        for (const m of src.matchAll(/<IconButton[^>]*label=\{t\("task\.(noEnd|allDay|unplan)"\)\}/g)) bad.push(`${f}: ${m[1]}`);
    }
    assert.deepEqual(bad, []);
});

test("a narrow block leaves a slot task's own time out, so its title keeps the width (audit 2026-12-19, A1)", () => {
    const css = read("../index.css");
    const narrow = css.slice(css.indexOf("@container (max-width: 72px)", css.indexOf("/* A narrow block (Week on a small screen")));
    const block = narrow.slice(0, narrow.indexOf("@container", 10));
    assert.match(block, /\.block-task \.own-time\s*\{\s*display: none;/);
});

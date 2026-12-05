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
            if (/label=\{t\("(task|event|slot)\.title"\)\}/.test(tag)) boxed.push(`${name}:${line}`);
        }
    }
    assert.deepEqual(boxed, [], "use <TitleInput> from ui.jsx");
});

test("Dutch uses the shared words", () => {
    const nl = read("../locales/nl-BE.js");
    for (const word of ["Bewaren", "Starttijd", "Eindtijd"]) {
        assert.ok(!new RegExp(`'${word}'`).test(nl), `"${word}" is not a shared word`);
    }
});

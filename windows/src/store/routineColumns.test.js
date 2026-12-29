// Two devices and the optional columns of the routines database (audit 2026-12-22, round 14).
import test from "node:test";
import assert from "node:assert/strict";
import { routinesSlice } from "./routinesSlice.js";
import { VOCABS } from "../lib/routineNames.js";

const P = VOCABS.nl.props;
// Fake Notion; a select property sent with options is the complete list (Notion docs: omitted options are removed).
const pageOf = (id, name) => ({
    id,
    url: "",
    last_edited_time: "2026-12-22T09:00:00.000Z",
    properties: {
        [P.name]: { title: [{ plain_text: name }] },
        [P.times]: { rich_text: [{ plain_text: "08:00" }] },
        [P.repeat]: { select: { name: "Elke dag" } },
    },
});
function world(lacks = [P.category]) {
    const pages = [pageOf("aaaa-1", "Pil"), pageOf("bbbb-2", "Lopen")];
    const cols = Object.values(P).filter((c) => !lacks.includes(c));
    const n = {
        columns: async () => [...cols],
        queryAll: async (db) => (db === "db" ? structuredClone(pages) : []),
        page: async (id) => structuredClone(pages.find((p) => p.id === id)),
        addProps: async (db, props) => {
            for (const [k, v] of Object.entries(props)) {
                if (!cols.includes(k)) {
                    cols.push(k);
                    for (const p of pages) p.properties[k] = { select: null };
                } else if (v.select && v.select.options) {
                    const keep = v.select.options.map((o) => o.name);
                    for (const p of pages)
                        if (
                            p.properties[k]?.select &&
                            !keep.includes(p.properties[k].select.name)
                        )
                            p.properties[k] = { select: null };
                }
            }
        },
        updatePage: async (id, props) => {
            const p = pages.find((x) => x.id === id);
            Object.assign(p.properties, structuredClone(props));
            return structuredClone(p);
        },
    };
    n.update = n.updatePage;
    n.patchPage = n.updatePage;
    n.updateProps = n.updatePage;
    return {
        n,
        pages,
        cat: () =>
            pages.map((p) => p.properties[P.category]?.select?.name ?? null),
    };
}
function device(n) {
    let state = {
        settings: {
            lang: "nl",
            routines: { db: "db", log: "log", acct: "0", cats: {} },
        },
        accounts: { notion: { connected: true }, google: { connected: true } },
        events: [],
    };
    const set = (x) => {
        state = { ...state, ...(typeof x === "function" ? x(state) : x) };
    };
    const toasts = [];
    Object.assign(
        state,
        routinesSlice(set, () => state, {
            N: () => n,
            toast: (...a) => toasts.push(a),
            t: (k) => k,
            errText: (e) => (e && e.stack) || String(e),
            google: () => ({}),
        }),
    );
    state.loadEvents = async () => {};
    state.scheduleNotifications = () => {};
    state.pushUndo = () => {};
    return { get: () => state, toasts };
}
test("a second device that gives a routine a category keeps the ones the first device set", async () => {
    const w = world();
    const a = device(w.n),
        b = device(w.n);
    await a.get().loadRoutines();
    await b.get().loadRoutines();
    const one = a.get().routines.list.find((r) => r.name === "Pil");
    await a.get().saveRoutine({ ...one, category: "Medicatie" }, one);
    assert.deepEqual(w.cat(), ["Medicatie", null]);
    await b.get().loadRoutines();
    const two = b.get().routines.list.find((r) => r.name === "Lopen");
    await b.get().saveRoutine({ ...two, category: "Sport" }, two);
    assert.deepEqual(w.cat(), ["Medicatie", "Sport"]);
});
test("restart with the offline copy, then pausing a routine keeps every category", async () => {
    const w = world();
    const b = device(w.n);
    await b.get().loadRoutines();
    const cache = structuredClone(b.get().routinesCache());
    // Another device adds the column and both categories.
    await w.n.addProps("db", { [P.category]: { select: {} } });
    await w.n.update("aaaa-1", {
        [P.category]: { select: { name: "Medicatie" } },
    });
    await w.n.update("bbbb-2", { [P.category]: { select: { name: "Sport" } } });
    const again = device(w.n);
    again.get().restoreRoutines(cache);
    await again.get().loadRoutines();
    const one = again.get().routines.list.find((r) => r.name === "Pil");
    assert.equal(one.category, "Medicatie");
    await again.get().setRoutinePaused(one, true);
    assert.deepEqual(w.cat(), ["Medicatie", "Sport"]);
});

test("panel retry: row put back after its first move was saved", async () => {
    const day = new Date(2026, 11, 23);
    const h = (x) => new Date(2026, 11, 23, x);
    const ev = {
        calId: "c",
        id: "e",
        start: h(8),
        end: h(9),
        allDay: false,
        transparency: "opaque",
    };
    let st = {
        settings: { routines: { cats: { "": { cal: "c" } } }, projects: [] },
        accounts: { google: { connected: true } },
        events: [ev],
    };
    const get = () => st,
        set = (x) => {
            st = { ...st, ...(typeof x === "function" ? x(st) : x) };
        };
    Object.assign(
        st,
        routinesSlice(set, get, {
            N: () => ({}),
            toast() {},
            t: (k) => k,
            errText: String,
            google: () => ({}),
        }),
    );
    st.saveEvent = async (e, c) => {
        const n = { ...e, ...c };
        st = { ...st, events: [n] };
        return n;
    };
    st.pushUndo = () => {};
    const routine = {
        id: "aaaa",
        name: "P",
        category: "",
        times: ["08:00"],
        repeat: "daily",
        days: [],
    };
    const m = {
        id: "m1",
        day: "2026-12-23",
        time: "08:00",
        log: {
            event: { calId: "c", id: "e", minutes: 60, transparency: "opaque" },
        },
    };
    const w0 = { day: "2026-12-23", start: "08:00", end: "09:00" },
        w1 = { day: "2026-12-23", start: "11:00", end: "12:00" };
    let start = [{ m, when: w0, free: false }];
    assert.equal(
        await st.moveRoutineMoment({ ...m, routine }, day, "11:00", {
            minutes: 60,
            free: false,
        }),
        true,
    );
    start = start.map((x) => ({ ...x, when: w1 })); // Routines.jsx:1035; the next row was refused
    assert.equal(start.length, 1);
    const ok = await st.moveRoutineMoment({ ...m, routine }, day, "08:00", {
        minutes: 60,
        free: false,
    });
    assert.ok(ok);
    assert.equal(get().events[0].start.getHours(), 8);
});

test("an expired Notion sign-in keeps the routines that were loaded, and says so", async () => {
    const w = world();
    const d = device(w.n);
    await d.get().loadRoutines();
    assert.equal(d.get().routines.list.length, 2);
    const s = d.get();
    s.accounts.notion.connected = false;
    s.accounts.list = { notion: [{ acct: "0", expired: true }] };
    assert.equal(s.routinesReady(), true);
    await d.get().loadRoutines();
    assert.equal(d.get().routines.list.length, 2);
    assert.equal(d.get().routines.error.includes("account.expired"), true);
    // Disconnected: nothing of it belongs here.
    s.accounts.list = { notion: [] };
    assert.equal(s.routinesReady(), false);
    await d.get().loadRoutines();
    assert.deepEqual(d.get().routines.list, []);
});

test("pausing and resuming keeps the schedule before it in a column of its own, made when first needed", async () => {
    const w = world([P.history]);
    const a = device(w.n);
    await a.get().loadRoutines();
    const pil = () => a.get().routines.list.find((r) => r.name === "Pil");
    await a.get().saveRoutine({ ...pil(), remind: false }, pil());
    assert.equal(P.history in w.pages[0].properties, false);
    await a.get().setRoutinePaused(pil(), true);
    assert.match(w.pages[0].properties[P.history].rich_text[0].text.content, /^< \d{4}-\d{2}-\d{2}: daily 08:00$/);
    assert.equal(pil().history.length, 1);
});
test("without the right to add the column a routine still pauses", async () => {
    const w = world([P.history]);
    w.n.addProps = async () => {
        throw new Error("no");
    };
    const a = device(w.n);
    await a.get().loadRoutines();
    const pil = a.get().routines.list.find((r) => r.name === "Pil");
    const saved = await a.get().setRoutinePaused(pil, true);
    assert.equal(saved.paused, true);
    assert.equal(P.history in w.pages[0].properties, false);
    assert.equal(w.pages[0].properties[P.paused].checkbox, true);
});

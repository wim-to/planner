// What the audit of 2026-12-22 (round 4) found in the store: a change made on another device is kept.
import { test } from "node:test";
import assert from "node:assert/strict";

process.env.TZ = "Europe/Brussels";
const local = new Map();
globalThis.localStorage = {
    getItem: (k) => local.get(k) ?? null,
    setItem: (k, v) => local.set(k, String(v)),
    removeItem: (k) => local.delete(k),
};
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import("../platform/storage.js");
const { useStore } = await import("./useStore.js");

const MASTER = {
    id: "s",
    summary: "Weekly",
    status: "confirmed",
    recurrence: ["RRULE:FREQ=WEEKLY;BYDAY=MO"],
    start: { dateTime: "2026-11-02T10:00:00+01:00" },
    end: { dateTime: "2026-11-02T11:00:00+01:00" },
};

const sent = [];
const notion = [];
/** The time entry as Notion has it. */
let page = null;
let gone = null;
let offline = false;
let listed = [];
const platform = {
    kind: "web",
    storage: localJson(globalThis.localStorage),
    accounts: async () => ({
        google: { connected: true },
        notion: { connected: false },
        clickup: { connected: false },
        toggl: { connected: false },
        list: {
            google: [{ acct: "main", name: "a@x.com", main: true }],
            notion: [],
            clickup: [],
            toggl: [],
        },
    }),
    completeSignIn: async () => null,
    async request(service, req) {
        const path = String(req.path);
        if (service === "notion") {
            notion.push([req.method || "GET", path, req.body]);
            return path === "pages/p1" && page
                ? { status: 200, data: page }
                : {
                      status: 200,
                      data: { id: "p1", object: "page", results: [] },
                  };
        }
        if (offline) return { status: 0, data: null };
        if (gone && req.method === "PATCH" && path.endsWith(gone))
            return { status: 404, data: {} };
        if (req.method && req.method !== "GET") {
            if (service === "google" && path.startsWith("calendars/"))
                sent.push([
                    req.method,
                    path.replace("calendars/", ""),
                    req.body,
                    req.query,
                ]);
            const cal = path.split("/")[1];
            return {
                status: 200,
                data: {
                    ...MASTER,
                    id: path.endsWith("/events")
                        ? `new-${cal}`
                        : path.split("/")[3],
                    ...req.body,
                },
            };
        }
        if (path === "users/me/calendarList")
            return {
                status: 200,
                data: {
                    items: ["work", "home"].map((id) => ({
                        id,
                        summary: id,
                        primary: id === "work",
                        accessRole: "owner",
                    })),
                },
            };
        if (path.endsWith("/events/s")) return { status: 200, data: MASTER };
        if (path === "calendars/work/events")
            return { status: 200, data: { items: listed } };
        if (path.endsWith("/events"))
            return { status: 200, data: { items: [] } };
        return { status: 404, data: {} };
    },
    notify() {},
    getMini: async () => false,
    updateReady: async () => null,
    takeCalendarOpen: async () => [],
};
for (const name of ["syncAccounts"]) platform[name] = platform.accounts;
for (const name of [
    "setTheme",
    "onAuthChanged",
    "onFocus",
    "onTrayAction",
    "onUpdateReady",
    "onMiniChanged",
    "onCalendarPending",
    "onNotificationClick",
    "setTimerState",
    "setLocale",
])
    platform[name] = () => () => {};

const s = () => useStore.getState();

const time = {
    db: "d",
    date: "Datum",
    status: "Status",
    title: "Name",
    running: "Bezig",
    done: "Klaar",
    roundingMinutes: 0,
    extraProps: [],
};
const timer = () => {
    const entry = {
        id: "p1",
        projectId: "P",
        description: "old text",
        start: new Date(Date.now() - 3600000),
        end: null,
        running: true,
        opdrachtIds: [],
        taskIds: [],
        extraValues: {},
    };
    useStore.setState((st) => ({
        settings: {
            ...st.settings,
            projects: [{ id: "P", name: "P", sources: [], time }],
        },
        entries: [entry],
    }));
    notion.length = 0;
    return entry;
};
const pageOf = (title, start, end, status) => ({
    id: "p1",
    properties: {
        Name: { type: "title", title: [{ plain_text: title }] },
        Datum: { type: "date", date: { start, end } },
        Status: { type: "status", status: { name: status } },
    },
});

test("stopping a timer keeps the text and the start changed on the phone meanwhile", async () => {
    await s().init(platform);
    const entry = timer();
    const start = new Date(
        Math.floor((Date.now() - 7200000) / 60000) * 60000,
    ).toISOString();
    page = pageOf("new text", start, null, "Bezig");
    assert.equal(await s().stopTimer(entry), true);
    const { properties } = notion.find((x) => x[0] === "PATCH")[2];
    assert.equal("Name" in properties, false);
    assert.equal(Date.parse(properties.Datum.date.start), Date.parse(start));
});

test("a timer stopped on the phone already keeps the end it got there", async () => {
    const entry = timer();
    page = pageOf("x", "2026-12-21T10:00:00Z", "2026-12-21T10:30:00Z", "Klaar");
    assert.equal(await s().stopTimer(entry), true);
    assert.equal(
        notion.some((x) => x[0] === "PATCH"),
        false,
    );
});

test("a text typed at Stop is written", async () => {
    const entry = timer();
    page = null;
    assert.equal(await s().stopTimer(entry, { description: "typed" }), true);
    assert.equal(
        notion.find((x) => x[0] === "PATCH")[2].properties.Name.title[0].text
            .content,
        "typed",
    );
});

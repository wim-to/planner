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
            if (path === "databases/d") return { status: 200, data: { id: "d", properties: { Name: { type: "title", title: {} }, Datum: { type: "date" }, Status: { type: "status", status: { options: [], groups: [] } }, Client: { type: "select", select: { options: [{ name: "Acme" }, { name: "Beta" }] } }, Note: { type: "rich_text", rich_text: {} } } } };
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

// Round 5 of the audit: fields that have to be filled in.
const withExtra = (extraProps, extraValues, more = {}) => {
  const entry = { ...timer(), extraValues };
  useStore.setState((st) => ({ panel: null, schemas: {}, settings: { ...st.settings, projects: [{ id: "P", name: "P", sources: [], time: { ...time, extraProps, ...more } }] }, entries: [entry] }));
  return entry;
};
const REQ = { propName: "Client", type: "select", required: true, defaultValue: null };
const pageX = (client, note) => { const p = pageOf("old text", new Date(Date.now() - 3600000).toISOString(), null, "Bezig"); p.properties.Client = { type: "select", select: client ? { name: client } : null }; p.properties.Note = { type: "rich_text", rich_text: note ? [{ plain_text: note }] : [] }; return p; };

test("stop from the timer's own panel, required field already filled", async () => {
  const entry = withExtra([REQ], { Client: "Acme" });
  page = pageX("Acme");
  const ok = await s().stopTimer(entry, { description: "old text", end: null, extraValues: { Client: "Acme" } });
  assert.equal(ok, true);
});
test("stop panel asks for the description; a filled required field doesn't block it", async () => {
  const entry = withExtra([REQ], { Client: "Acme" }, { descriptionRequired: true });
  page = pageX("Acme"); page.properties.Name.title = []; entry.description = "";
  useStore.setState({ entries: [entry] });
  assert.equal(await s().stopTimer(entry), false);
  const ok = await s().stopTimer(entry, { description: "typed", opdrachtId: null, end: null, extraValues: { Client: "Acme" } });
  assert.equal(ok, true);
});
test("stopped on the phone, typed text and end at Stop on the PC", async () => {
  const entry = timer(); page = pageOf("", "2026-12-21T10:00:00Z", "2026-12-21T10:30:00Z", "Klaar");
  const ok = await s().stopTimer(entry, { description: "typed", extraValues: {} });
  const patches = notion.filter((x) => x[0] === "PATCH");
  assert.deepEqual([ok, patches.length], [true, 1]);
  assert.equal("Datum" in patches[0][2].properties, false, "the end from the phone stays");
});
test("an empty field here, filled on the phone, is not emptied by the stop", async () => {
  const { initialExtraValues } = await import("../lib/extraFields.js");
  const NOTE = { propName: "Note", type: "rich_text", required: false, defaultValue: null };
  const { entryFromPage } = await import("../lib/timeTracking.js");
  const e0 = entryFromPage(pageX(null, null), { ...time, extraProps: [NOTE] }, "P");
  const entry = withExtra([NOTE], e0.extraValues);
  page = pageX(null, "from phone");
  const { defs } = await s().extraTypes(s().settings.projects[0]);
  const form = initialExtraValues(defs, entry.extraValues);
  assert.equal(await s().stopTimer(entry, { description: "old text", extraValues: form }), true);
  const patch = notion.find((x) => x[0] === "PATCH");
  assert.equal("Note" in patch[2].properties, false);
});

// Audit 2026-12-23, round 3: the stop form hands over only what was typed in it.
test("the stop form filled in here keeps a text and an extra field changed on the phone meanwhile", async () => {
  const NOTE = { propName: "Note", type: "rich_text", required: false, defaultValue: null };
  const entry = withExtra([REQ, NOTE], { Client: "", Note: "old" });
  page = pageX(null, "from phone");
  page.properties.Name.title = [{ plain_text: "new text" }];
  assert.equal(await s().stopTimer(entry, { description: undefined, opdrachtId: undefined, end: null, extraValues: { Client: "Acme" } }), true);
  const { properties } = notion.find((x) => x[0] === "PATCH")[2];
  assert.equal("Name" in properties, false);
  assert.equal("Note" in properties, false);
  assert.deepEqual(properties.Client, { select: { name: "Acme" } });
});

test("the form Stop opens keeps the time Stop was pressed; before another timer it ends when that one starts", async () => {
  const entry = withExtra([REQ], { Client: "Acme" }, { descriptionRequired: true });
  page = pageX("Acme"); page.properties.Name.title = []; entry.description = "";
  useStore.setState({ entries: [entry], panel: null });
  const pressed = Date.now();
  assert.equal(await s().stopTimer(entry), false);
  assert.ok(s().panel.end >= pressed && s().panel.end <= Date.now());
  useStore.setState({ panel: null });
  assert.equal(await s().stopTimer(entry, { then: { projectId: entry.projectId, description: "Next" } }), false);
  assert.equal(s().panel.end, null);
});

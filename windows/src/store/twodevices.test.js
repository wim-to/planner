// What the audit of 2026-12-22 (rounds 7 and 8) found in the store: two devices that change the
// same time slot or time entry within a minute, and an edit that crosses a Stop.
import { test, after } from 'node:test';
import assert from 'node:assert/strict';

process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const { parseSlot, slotDescription, taskKey } = await import('../lib/planning.js');

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
/** The slot as Google has it, the time entry as Notion has it, and what was sent. */
let slot = null;
let page = null;
let slow = [];
let slowWrite = [];
let slowQuery = 0;
/** What a Notion query still answers when it is behind on the page itself. */
let stale = null;
let refuseDelete = false;
let refuseField = false;
const sent = [];
const notion = [];
const ok = (data) => ({ status: 200, data });
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
  clickup: { connected: false },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    const method = req.method || 'GET';
    if (service === 'notion') {
      if (path === 'pages/p1' && method === 'GET') {
        const now = structuredClone(page);
        await wait(slow.shift() || 0);
        return ok(now);
      }
      if (path === 'pages/p1' && method === 'PATCH') {
        await wait(slowWrite.shift() || 0);
        notion.push(req.body.properties);
        const typed = Object.fromEntries(Object.entries(req.body.properties || {}).map(([k, v]) => [k, { ...page.properties[k], ...v }]));
        page = { ...page, properties: { ...page.properties, ...typed } };
        return ok(page);
      }
      if (path === 'databases/d') return ok({ id: 'd', properties: { Name: { type: 'title', title: {} }, Datum: { type: 'date' }, Status: { type: 'status', status: { options: [], groups: [] } } } });
      const answer = structuredClone(page && path.endsWith('/query') ? [stale || page] : []);
      if (path.endsWith('/query')) await wait(slowQuery);
      return ok({ results: answer });
    }
    if (service === 'clickup') {
      if (method === 'DELETE' && refuseDelete) return { status: 403, data: { err: 'no' } };
      if (method !== 'GET' && refuseField) return { status: 403, data: { err: 'no' } };
      return ok({});
    }
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: slot ? [slot] : [] });
    if (path === 'calendars/work/events/slot1') {
      if (method === 'GET') return slot ? ok(slot) : { status: 404, data: {} };
      if (!slot) return { status: 410, data: {} };
      sent.push([method, req.body]);
      slot = method === 'DELETE' ? null : { ...slot, ...req.body };
      return method === 'DELETE' ? { status: 204, data: null } : ok(slot);
    }
    if (path === 'calendars/work/events' && method === 'POST') {
      sent.push([method, req.body]);
      slot = { ...slot, id: 'slot1', status: 'confirmed', organizer: { self: true }, ...req.body };
      return ok(slot);
    }
    return { status: 404, data: {} };
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

// ----- time slots -----
const today = new Date();
const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h).toISOString();
const line = (n) => ({ title: n.toUpperCase(), url: `https://app.clickup.com/t/${n}`, minutes: 30 });
const block = (...names) => slotDescription('Acme', names.map(line));
const keysNow = () => parseSlot(slot.description).keys;
const key = (n) => taskKey('clickup', n);
/** This device knows the slot with `names`; meanwhile another device wrote `elsewhere`. */
async function slotOf(names, elsewhere, loaded = ['a', 'b', 'c', 'd']) {
  const tasks = loaded.map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n.toUpperCase(), url: line(n).url, listId: 'L', status: { name: 'open' }, done: false, ps: null, pe: null, projectId: 'P' }));
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: 'work', sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] },
    tasks: { x: { list: tasks } },
    undoEntry: null,
    ask: async () => true,
  }));
  slot = { id: 'slot1', status: 'confirmed', summary: 'Acme', description: typeof names === 'string' ? names : block(...names), organizer: { self: true }, start: { dateTime: at(10) }, end: { dateTime: at(12) } };
  await s().loadEvents({ quiet: true });
  const ev = s().events.find((e) => e.id === 'slot1');
  if (elsewhere) slot = { ...slot, description: typeof elsewhere === 'string' ? elsewhere : block(...elsewhere) };
  sent.length = 0;
  return { ev, task: (n) => tasks.find((x) => x.id === n) };
}

test('a slot with a note of its own stays when one task is left (audit 2026-12-22, round 11)', async () => {
  const { ev, task } = await slotOf(['a', 'b'], `Door code 4412\n\n${block('a', 'b')}`);
  await s().leaveSlot(task('a'), ev);
  assert.match(slot.description, /Door code/);
  assert.deepEqual(keysNow(), [key('b')]);
});

test('a task added to a slot keeps the task another device added a moment before', async () => {
  const { ev, task } = await slotOf(['a', 'b'], ['a', 'b', 'd']);
  await s().addToSlot(task('c'), ev);
  assert.deepEqual(keysNow().sort(), ['a', 'b', 'c', 'd'].map(key));
});

test('a new order keeps what another device added and leaves out what it took away', async () => {
  const { ev } = await slotOf(['a', 'b', 'c'], ['a', 'c', 'd']);
  await s().writeSlot(ev, [line('c'), line('b'), line('a')].map((x) => ({ ...x, key: taskKey('clickup', x.url.split('/').pop()) })));
  assert.deepEqual(keysNow(), ['c', 'a', 'd'].map(key));
});

test('a slot is not removed as "down to one task" when another device filled it', async () => {
  const { ev, task } = await slotOf(['a', 'b'], ['a', 'b', 'c', 'd']);
  await s().leaveSlot(task('a'), ev);
  assert.equal(sent.some((x) => x[0] === 'DELETE'), false);
  assert.deepEqual(keysNow(), ['b', 'c', 'd'].map(key));
});

test('undo keeps a task another device added since', async () => {
  const { ev, task } = await slotOf(['a', 'b']);
  const before = s().captureUndo([key('a'), key('c')]);
  await s().addToSlot(task('c'), ev);
  slot = { ...slot, description: block('a', 'b', 'c', 'd') };
  await s().restoreUndo(before);
  assert.deepEqual(keysNow(), ['a', 'b', 'd'].map(key));
});

test('two tasks dropped on a slot right after each other are both in it', async () => {
  const { ev, task } = await slotOf(['a', 'b']);
  await Promise.all([s().addToSlot(task('c'), ev), s().addToSlot(task('d'), ev)]);
  assert.deepEqual(keysNow().sort(), ['a', 'b', 'c', 'd'].map(key));
});

test('notes in the description of a slot stay', async () => {
  const { ev, task } = await slotOf(['a', 'b'], `Door code 4412\n\n${block('a', 'b')}\n\nBring the contract`);
  await s().addToSlot(task('c'), ev);
  assert.match(slot.description, /^Door code 4412/);
  assert.match(slot.description, /Bring the contract$/);
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
});

test('no time slot picked takes a task out of it, also at a time inside it', async () => {
  const { ev, task } = await slotOf(['a', 'b', 'c']);
  const at = new Date(ev.start);
  await s().planAt(task('a'), at, 15);
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
  await s().planAt(task('a'), at, 15, false, 1, undefined, true);
  assert.deepEqual(keysNow(), ['b', 'c'].map(key));
});

test('a refused delete leaves the task in its slot', async () => {
  const { task } = await slotOf(['a', 'b', 'c']);
  refuseDelete = true;
  await s().deleteTask(task('a'));
  refuseDelete = false;
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
  assert.ok(s().findTask(key('a')));
});

// ----- time entries -----
const time = { db: 'd', date: 'Datum', status: 'Status', title: 'Name', running: 'Bezig', done: 'Klaar', roundingMinutes: 0, extraProps: [] };
// One moment for the whole file: a test that crosses a minute would compare two different ones.
const BASE = Math.floor(Date.now() / 60000) * 60000;
const ago = (m) => new Date(BASE - m * 60000);
const pageOf = (title, start, end, status) => ({
  id: 'p1',
  properties: { Name: { type: 'title', title: [{ plain_text: title }] }, Datum: { type: 'date', date: { start: start.toISOString(), end: end && end.toISOString() } }, Status: { type: 'status', status: { name: status } } },
});
function entryOf(more = {}) {
  const entry = { id: 'p1', projectId: 'P', description: 'old text', start: ago(60), end: null, running: true, opdrachtIds: [], taskIds: [], extraValues: {}, ...more };
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time }] }, entries: [entry] }));
  page = pageOf('old text', entry.start, entry.end, entry.running ? 'Bezig' : 'Klaar');
  notion.length = 0;
  slow = [];
  return entry;
}
const dates = () => page.properties.Datum.date;

test('a load asked before the form saved its text does not bring the old text back (round 19)', async () => {
  const entry = entryOf();
  slowQuery = 100;
  const load = s().loadNotionTime();
  await wait(20);
  slowQuery = 0;
  assert.equal(await s().autoSaveEntry(entry, { description: 'Quote for Jan' }), true);
  await load;
  assert.equal(s().entries.find((e) => e.id === entry.id).description, 'Quote for Jan');
  // A later load is the truth again: the text changed on the phone meanwhile.
  page = { ...page, properties: { ...page.properties, Name: { type: 'title', title: [{ plain_text: 'From the phone' }] } } };
  await wait(5);
  await s().loadNotionTime();
  assert.equal(s().entries.find((e) => e.id === entry.id).description, 'From the phone');
});

test('the opdracht chosen on a running timer is saved like its other fields', async () => {
  const entry = entryOf();
  useStore.setState((st) => ({ settings: { ...st.settings, projects: st.settings.projects.map((p) => ({ ...p, time: { ...p.time, opdracht: 'Opdracht' } })) } }));
  assert.equal(await s().autoSaveEntry(entry, { opdrachtId: 'o1' }), true);
  assert.deepEqual(notion.at(-1), { Opdracht: { relation: [{ id: 'o1' }] } });
  assert.deepEqual(s().entries.find((e) => e.id === entry.id).opdrachtIds, ['o1']);
});

test('a deleted timer stays away while Notion still answers it', async () => {
  const entry = entryOf();
  const { ask } = s();
  useStore.setState({ ask: async () => true });
  assert.equal(await s().deleteEntry(entry), true);
  await s().loadNotionTime();
  assert.deepEqual(s().entries, []);
  useStore.setState({ ask });
});

test('a task that another device put in another meeting keeps that meeting when its old one is gone', async () => {
  const before = s().planning;
  const { unlinkMeeting } = s();
  const dropped = [];
  useStore.setState({ events: [], eventErrors: {}, calendars: [{ id: 'work' }], planning: { ...before, meetings: { 'notion:t1': { cal: 'work', ev: 'gone' } } }, unlinkMeeting: (k) => dropped.push(k) });
  // The planning can't be read now: the link stays until it is known.
  await s().reconcileMeetings();
  assert.deepEqual(dropped, []);
  useStore.setState({ planning: before, unlinkMeeting });
});

test('Stop pressed while an edit of the start is still being checked keeps its end', async () => {
  const entry = entryOf();
  slow = [150];
  const edit = s().autoSaveEntry(entry, { start: ago(50) });
  await wait(20);
  const stop = s().stopTimer({ ...s().entries[0], start: ago(50) }, { description: 'old text' });
  await Promise.all([edit, stop]);
  assert.ok(dates().end, 'the end is there');
  assert.equal(Date.parse(dates().start), ago(50).getTime());
  assert.equal(page.properties.Status.status.name, 'Klaar');
});

test('Stop from the list while the new start is still being checked keeps that start', async () => {
  const entry = entryOf();
  slow = [150];
  const edit = s().autoSaveEntry(entry, { start: ago(50) });
  await wait(20);
  await Promise.all([edit, s().stopTimer(entry)]);
  assert.ok(dates().end);
  assert.equal(Date.parse(dates().start), ago(50).getTime());
});

test('of two edits of the start the last one counts, also when the first is checked slowly', async () => {
  const entry = entryOf();
  slow = [150];
  await Promise.all([s().autoSaveEntry(entry, { start: ago(50) }), s().autoSaveEntry(entry, { start: ago(40) })]);
  assert.equal(Date.parse(dates().start), ago(40).getTime());
});

test('a new start for a timer stopped on the phone keeps the end it got there', async () => {
  for (const save of ['autoSaveEntry', 'saveEntry']) {
    const entry = entryOf();
    page = pageOf('old text', ago(60), ago(10), 'Klaar');
    assert.equal(await s()[save](entry, { description: 'old text', start: ago(50) }), true);
    assert.deepEqual([Date.parse(dates().start), Date.parse(dates().end)], [ago(50).getTime(), ago(10).getTime()], save);
    assert.equal(page.properties.Status.status.name, 'Klaar');
  }
});

test('saving an entry writes only what was changed here', async () => {
  const entry = entryOf({ running: false, end: ago(10) });
  page = pageOf('text from the phone', ago(70), ago(10), 'Klaar');
  assert.equal(await s().saveEntry(entry, { description: 'old text', start: ago(60), end: ago(10), opdrachtId: null, extraValues: {} }), true);
  assert.deepEqual(notion, []);
  await s().saveEntry(entry, { description: 'old text', start: ago(60), end: ago(5) });
  assert.deepEqual(notion.map((x) => Object.keys(x)), [['Datum']]);
  assert.equal(page.properties.Name.title[0].plain_text, 'text from the phone');
});

// ----- round 9 -----
const titleOf = () => {
  const t = page.properties.Name.title[0];
  return t.plain_text ?? t.text.content;
};

test('undo of a saved entry goes back, also when Notion still answered the old text', async () => {
  const entry = entryOf({ running: false, end: ago(10) });
  stale = structuredClone(page);
  await s().saveEntry(entry, { description: 'new text' });
  assert.equal(titleOf(), 'new text');
  await s().undo();
  await wait(20);
  stale = null;
  assert.equal(titleOf(), 'old text');
});

test('a saved opdracht shows at once, in the Tijd tab too, and its undo puts the old one back', async () => {
  const entry = entryOf({ running: false, end: ago(10), opdrachtIds: ['A'] });
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time: { ...time, opdracht: 'Opdracht' } }] },
    entries: [],
    timeBoard: { ...st.timeBoard, entries: [entry] },
  }));
  stale = structuredClone(page);
  await s().saveEntry(entry, { opdrachtId: 'B' });
  assert.deepEqual(s().timeBoard.entries[0].opdrachtIds, ['B']);
  assert.deepEqual(page.properties.Opdracht.relation, [{ id: 'B' }]);
  await s().undo();
  await wait(20);
  stale = null;
  assert.deepEqual(page.properties.Opdracht.relation, [{ id: 'A' }]);
  useStore.setState((st) => ({ timeBoard: { ...st.timeBoard, entries: [] } }));
});

test('text typed back while its autosave is still being sent is saved', async () => {
  const entry = entryOf();
  slowWrite = [100];
  const typo = s().autoSaveEntry(entry, { description: 'typo' });
  await wait(20);
  await Promise.all([typo, s().saveEntry(entry, { description: 'old text', start: entry.start, end: null, opdrachtId: null, extraValues: {} })]);
  assert.equal(titleOf(), 'old text');
});

test('a task another device took out of a meeting keeps its new time', async () => {
  slot = { id: 'slot1', status: 'confirmed', summary: 'Meet', organizer: { self: true }, start: { dateTime: at(10) }, end: { dateTime: at(11) } };
  await s().loadEvents({ quiet: true });
  // Notion already has the other device's 15:00; this device still has the old link, and the server gives no answer.
  page = { id: 'p1', properties: {} };
  const task = { key: 'notion:p1', src: 'notion', id: 'p1', acct: '0', title: 'T', planningProp: 'Datum', planWhere: 'notion', ps: at(15), pe: at(16), done: false, projectId: 'P' };
  useStore.setState((st) => ({ tasks: { x: { list: [task] } }, planning: { ...st.planning, meetings: { 'notion:p1': { cal: 'work', ev: 'slot1' } } } }));
  notion.length = 0;
  await s().reconcileMeetings();
  assert.deepEqual(notion, []);
  useStore.setState((st) => ({ tasks: {}, planning: { ...st.planning, meetings: {} } }));
});

test('a file attached elsewhere while the panel was open stays', async () => {
  slot = { id: 'slot1', status: 'confirmed', summary: 'Meet', organizer: { self: true }, start: { dateTime: at(10) }, end: { dateTime: at(11) }, attachments: [{ fileUrl: 'https://drive/a', title: 'A' }] };
  await s().loadEvents({ quiet: true });
  const ev = s().events.find((e) => e.id === 'slot1');
  slot = { ...slot, attachments: [...slot.attachments, { fileUrl: 'https://drive/b', title: 'B' }] };
  await s().saveEvent(ev, { calId: 'work', attachments: [...ev.attachments, { fileUrl: 'https://drive/c', title: 'C' }] });
  assert.deepEqual(slot.attachments.map((a) => a.title), ['A', 'B', 'C']);
});

test('moving a deadline of several days keeps its length, and the undo brings the end back', async () => {
  const was = { start: '2026-12-14', end: '2026-12-18' };
  page = { id: 'p1', properties: { Datum: { type: 'date', date: was } } };
  const task = { key: 'notion:p1', src: 'notion', id: 'p1', acct: '0', title: 'T', deadlineProp: 'Datum', deadline: was.start, properties: page.properties, done: false, projectId: 'P' };
  useStore.setState({ tasks: { x: { list: [task] } } });
  await s().updateTask(task, { deadline: '2026-12-15', undo: { deadline: was.start } });
  assert.deepEqual([page.properties.Datum.date.start, page.properties.Datum.date.end], ['2026-12-15', '2026-12-19']);
  // Once more with the row as it is now: the end isn't moved from the first one.
  await s().undo();
  await wait(20);
  assert.deepEqual([page.properties.Datum.date.start, page.properties.Datum.date.end], [was.start, was.end]);
  useStore.setState({ tasks: {} });
});

test("splitting a slot keeps a note and a task another device added", async () => {
  const { ev } = await slotOf(['a', 'b'], `Door code 4412\n\n${block('a', 'b', 'c')}`);
  await s().splitSlot(ev);
  assert.ok(slot.description.includes('Door code 4412'));
  assert.deepEqual(keysNow(), []);
  await s().undo();
  await wait(20);
  assert.ok(slot.description.includes('Door code 4412'));
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
  // Without a text of somebody's own the event goes.
  const plain = await slotOf(['a', 'b']);
  await s().splitSlot(plain.ev);
  assert.equal(slot, null);
});

test('the undo of an added file leaves the file another device attached', async () => {
  const f = (n) => ({ fileUrl: `https://drive/${n}`, title: n });
  slot = { id: 'slot1', status: 'confirmed', summary: 'Meet', organizer: { self: true }, start: { dateTime: at(10) }, end: { dateTime: at(11) }, attachments: [f('A')] };
  await s().loadEvents({ quiet: true });
  const ev = s().events.find((e) => e.id === 'slot1');
  slot = { ...slot, attachments: [f('A'), f('B')] };
  await s().saveEvent(ev, { calId: 'work', attachments: [f('A'), f('C')] });
  assert.deepEqual(slot.attachments.map((a) => a.title), ['A', 'B', 'C']);
  // One more, loaded here before the undo.
  slot = { ...slot, attachments: [...slot.attachments, f('D')] };
  await s().loadEvents({ quiet: true });
  await s().undo();
  await wait(20);
  assert.deepEqual(slot.attachments.map((a) => a.title), ['A', 'B', 'D']);
});

test('a slot that is gone does not take the task out of its old meeting', async () => {
  const { ev, task } = await slotOf(['b', 'c']);
  const link = { cal: 'work', ev: 'meet', project: null };
  useStore.setState((st) => ({ planning: { ...st.planning, meetings: { [key('a')]: link } } }));
  slot = null;
  await s().snapIntoSlot(task('a'), ev);
  assert.deepEqual(s().planning.meetings[key('a')], link);
  assert.equal(s().undoEntry, null);
  useStore.setState((st) => ({ planning: { ...st.planning, meetings: {} } }));
});

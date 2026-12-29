// What the look at round 3's repairs found (audit 2026-12-23): an undo puts back what no form can write, and a
// Google task moved twice quickly ends where it was put last.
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

const ok = (data) => ({ status: 200, data });
const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const text = (s, url) => ({ type: 'text', text: { content: s, link: url ? { url } : null }, plain_text: s, href: url || null });
const person = { type: 'mention', mention: { type: 'user', user: { id: 'u1' } }, plain_text: '@An', href: null };
const file = { name: 'bon.pdf', type: 'file', file: { url: 'https://prod-files-secure.s3.us-west-2.amazonaws.com/a/bon.pdf?X-Amz-Signature=abc', expiry_time: '2026-12-23T12:00:00.000Z' } };
const SCHEMA = { id: 'd', properties: { Name: { type: 'title', title: {} }, Datum: { type: 'date', date: {} }, Notitie: { type: 'rich_text', rich_text: {} }, Bijlage: { type: 'files', files: {} } } };
/** The page as Notion has it, and what was written to it and to Google. */
let page;
const google = [];
/** The path of the Google Tasks times write that fails. */
let refused = null;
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
    if (service === 'gtasktimes' && path === 'tasks') return ok({ connected: true, accounts: [{ email: 'a@x.com' }], tasks: { g1: { title: 'G', date: '2026-12-23', time: null, at: null, list: 'L' } } });
    if (service === 'gtasktimes' || service === 'gtasks') {
      await wait(10);
      if (req.method && req.method !== 'GET') google.push([service, req.body]);
      if (service === 'gtasktimes' && path === refused) return { status: 502, data: { error: 'unknown_outcome' } };
      if (service === 'gtasks' && req.method === 'POST') return ok({ id: 'new1', status: 'needsAction', ...req.body });
      return ok({});
    }
    if (service !== 'notion') return ok({ items: [] });
    if (req.method === 'PATCH') {
      const written = Object.entries(req.body.properties).map(([name, value]) => {
        const type = Object.keys(value).find((k) => k !== 'type');
        const items = Array.isArray(value[type]) ? value[type].map((r) => (r.type === 'mention' ? { ...r, plain_text: '@An' } : r.text ? text(r.text.content, r.text.link?.url) : r)) : value[type];
        return [name, { type, [type]: items }];
      });
      page = { ...page, properties: { ...page.properties, ...Object.fromEntries(written) } };
      return ok(structuredClone(page));
    }
    if (path.startsWith('pages/')) return ok(structuredClone(page));
    if (path.endsWith('/query')) return ok({ results: [structuredClone(page)], has_more: false });
    return ok(path.startsWith('databases/') ? SCHEMA : { results: [] });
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

const shape = (runs) => runs.map((r) => [r.type, r.plain_text, r.text?.link?.url ?? null]);

test("a task's undo brings back the link of its text and the mention in its title", async () => {
  const note = [text('contract', 'https://x.example')];
  const title = [text('Bel '), person];
  page = { id: 'p1', properties: { Name: { type: 'title', title }, Notitie: { type: 'rich_text', rich_text: note } } };
  const task = { key: 'notion:p1', src: 'notion', id: 'p1', acct: '0', db: 'd', title: 'Bel @An', properties: structuredClone(page.properties), done: false, projectId: 'P' };
  const write = (content) => ({ Notitie: { rich_text: [{ type: 'text', text: { content } }] } });
  useStore.setState({ tasks: { x: { list: [task] } } });
  await s().updateTask(task, { title: 'Bel Bob', props: write('nieuw'), undo: { title: 'Bel @An', props: write('contract') } });
  assert.equal(page.properties.Notitie.rich_text[0].plain_text, 'nieuw');
  await s().undo();
  await wait(20);
  assert.deepEqual(shape(page.properties.Notitie.rich_text), shape(note));
  assert.deepEqual(shape(page.properties.Name.title), shape(title));
});

test("a time entry's undo brings back a file that was uploaded in Notion", async () => {
  useStore.setState((st) => ({ tasks: {}, undoEntry: null, settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time: { db: 'd', title: 'Name', date: 'Datum', extraProps: [{ propName: 'Bijlage', type: 'files' }] } }] } }));
  const at = (minutes) => new Date(Math.floor(Date.now() / 60000) * 60000 - minutes * 60000).toISOString();
  page = { id: 'e1', url: 'u', properties: { Name: { type: 'title', title: [text('werk')] }, Datum: { type: 'date', date: { start: at(60), end: at(30) } }, Bijlage: { type: 'files', files: [file] } } };
  await s().loadTime();
  const entry = s().entries.find((x) => x.id === 'e1');
  await s().saveEntry(entry, { extraValues: { Bijlage: "" } });
  assert.deepEqual(page.properties.Bijlage.files, []);
  await s().undo();
  await wait(20);
  assert.deepEqual(page.properties.Bijlage.files.map((f) => f.name), ['bon.pdf']);
});

test('a Google task moved to a time and right after to another day has that day and no time', async () => {
  await s().loadGtaskTimes(true);
  const task = { key: 'gtasks:g1', src: 'gtasks', id: 'g1', acct: 'main', listId: 'L', title: 'G', done: false, planWhere: 'service', serviceDate: '2026-12-23', ps: '2026-12-23', pe: null, gTime: null, projectId: 'P' };
  useStore.setState({ tasks: { x: { list: [task] } }, toasts: [] });
  const now = () => s().tasks.x.list[0];
  const first = s().setPlanning(now(), '2026-12-24T10:00:00+01:00', null);
  await wait(2);
  await s().setPlanning(now(), '2026-12-25', null);
  await first;
  assert.deepEqual([now().ps, now().serviceDate, now().gTime ?? null], ['2026-12-25', '2026-12-25', null]);
  assert.equal(google.at(-1)[0], 'gtasktimes', 'the time goes too, which only that service can do');
  assert.match(JSON.stringify(google.at(-1)[1]), /2026-12-25/);
});

test('a new Google task is made with its notes, and without any when the field is empty', async () => {
  useStore.setState((st) => ({ tasks: {}, settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [{ type: 'gtasks', id: 'L', title: 'Lijst' }] }] } }));
  google.length = 0;
  await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Winkel', notes: 'Melk\nBrood' });
  await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Leeg', notes: ' \n' });
  assert.deepEqual(google, [
    ['gtasks', { title: 'Winkel', notes: 'Melk\nBrood' }],
    ['gtasks', { title: 'Leeg' }],
  ]);
});

test('a new Google task gets its deadline and time through Google Tasks times, a deadline Google refused is told', async () => {
  await s().loadGtaskTimes(true);
  useStore.setState((st) => ({ tasks: {}, toasts: [], settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [{ type: 'gtasks', id: 'L', title: 'Lijst' }] }] } }));
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const task = { projectId: 'P', sourceIndex: 0, title: 'Winkel', ps: '2026-12-24T10:00:00+01:00', deadline: '2026-12-30' };
  google.length = 0;
  await s().createTask(task);
  assert.deepEqual(google.slice(1), [
    ['gtasktimes', { id: 'new1', date: '2026-12-24', time: '10:00', tz, email: 'a@x.com' }],
    ['gtasktimes', { id: 'new1', date: '2026-12-30', tz, email: 'a@x.com' }],
  ]);
  assert.equal(s().findTask('gtasks:new1').deadline, '2026-12-30');
  assert.equal(s().toasts.some((x) => x.kind === 'error'), false);
  refused = 'deadline';
  useStore.setState({ tasks: {}, toasts: [] });
  assert.ok(await s().createTask({ ...task, ps: null }), 'the task itself is made');
  refused = null;
  assert.equal(s().findTask('gtasks:new1').deadline, null);
  assert.match(JSON.stringify(s().toasts), /deadline/i);
});

test("Google's own deadline as the planning is written through Google Tasks times, also for a new task", async () => {
  await s().loadGtaskTimes(true);
  useStore.setState((st) => ({ tasks: {}, toasts: [], settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [{ type: 'gtasks', id: 'L', title: 'Lijst', planFrom: 'deadline', dueFrom: 'date' }] }] } }));
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
  google.length = 0;
  await s().createTask({ projectId: 'P', sourceIndex: 0, title: 'Winkel', ps: '2026-12-24', deadline: '2026-12-30' });
  assert.deepEqual(google.slice(1), [['gtasktimes', { id: 'new1', date: '2026-12-24', tz, email: 'a@x.com' }]]);
  const made = s().findTask('gtasks:new1');
  assert.deepEqual([made.ps, made.deadline], ['2026-12-24', '2026-12-30']);
});

test('a stop of a timer whose start was changed elsewhere stays stopped while Notion lags', async () => {
  const from = (minutes) => new Date(Math.floor(Date.now() / 60000) * 60000 - minutes * 60000).toISOString();
  const pageAt = (start) => ({ id: 'e2', url: 'u', last_edited_time: from(1), properties: { Name: { type: 'title', title: [text('werk')] }, Datum: { type: 'date', date: { start, end: null } }, Status: { type: 'status', status: { name: 'Loopt' } } } });
  useStore.setState((st) => ({ undoEntry: null, entries: [], settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time: { db: 'd', title: 'Name', date: 'Datum', status: 'Status', running: 'Loopt', done: 'Klaar', roundingMinutes: 0, extraProps: [] } }] } }));
  const before = pageAt(from(60));
  page = before;
  await s().loadTime();
  const entry = () => s().entries.find((x) => x.id === 'e2');
  assert.equal(entry().running, true);
  page = pageAt(from(50));
  await s().stopTimer(entry(), {});
  assert.equal(entry().running, false);
  page = before;
  await s().loadTimeBoard();
  const shown = s().timeBoard.entries.find((x) => x.id === 'e2');
  assert.equal(shown.running, false);
});

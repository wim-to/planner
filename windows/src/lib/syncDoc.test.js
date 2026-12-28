import { test } from 'node:test';
import assert from 'node:assert/strict';
import { changedKeys, clearSyncState, createSyncDoc, emptyPlanning, mergeDoc, syncKey } from './syncDoc.js';
import { defaultSettings, normalizeSettings } from './settings.js';

function memStorage() {
  const m = {};
  return { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (m[k] = structuredClone(v)) };
}
const noTimer = { setTimer: () => 1, clearTimer: () => {} };

test('changed keys: top level for settings, per key for planning', () => {
  assert.deepEqual(changedKeys('settings', { a: 1, b: 2 }, { a: 1, b: 3, c: 1 }), ['b', 'c']);
  assert.deepEqual(changedKeys('planning', { plans: { x: { ps: '1' } }, meetings: {} }, { plans: { x: { ps: '2' }, y: { ps: '1' } }, meetings: { 'notion:a': { cal: 'c', ev: 'e' } } }), ['plans:x', 'plans:y', 'meetings:notion:a']);
});

test('merge puts the local dirty keys on the remote document, including deletes', () => {
  assert.deepEqual(mergeDoc('settings', { a: 1, b: 1, c: 1 }, { a: 2, b: 1 }, ['a', 'c']), { a: 2, b: 1 });
  const remote = { plans: { x: { ps: 'r' }, z: { ps: 'r' } }, meetings: { 'clickup:1': { cal: 'c', ev: 'e' } } };
  const local = { plans: { x: { ps: 'l' } }, meetings: {} };
  assert.deepEqual(mergeDoc('planning', remote, local, ['plans:x', 'meetings:clickup:1']), { plans: { x: { ps: 'l' }, z: { ps: 'r' } }, meetings: {} });
  // The deadlines Planner keeps itself (2026-12-28) merge the same way.
  assert.deepEqual(mergeDoc('planning', { plans: {}, deadlines: { a: '2026-12-29', b: '2026-12-30' }, meetings: {} }, { deadlines: { a: '2026-12-31' } }, ['deadlines:a', 'deadlines:b']).deadlines, { a: '2026-12-31' });
  assert.deepEqual(changedKeys('planning', { deadlines: { a: '2026-12-29' } }, { deadlines: { a: '2026-12-30' } }), ['deadlines:a']);
});

test('save: PUT with the base; a 409 merges and saves again', async () => {
  const puts = [];
  const answers = [
    { status: 409, data: { updatedAt: 50, data: { plans: { other: { ps: 'o' } }, meetings: {} } } },
    { status: 200, data: { updatedAt: 60 } },
  ];
  const seen = [];
  const doc = createSyncDoc({
    name: 'planning',
    kind: 'planning',
    storage: memStorage(),
    initial: emptyPlanning(),
    request: async (method, body) => (puts.push(structuredClone(body)), answers.shift()),
    onData: (d) => seen.push(d),
    ...noTimer,
  });
  doc.change({ plans: { mine: { ps: 'm' } }, meetings: {} });
  assert.equal(await doc.flush(), true);
  assert.equal(puts[0].baseUpdatedAt, 0);
  assert.equal(puts[1].baseUpdatedAt, 50);
  assert.deepEqual(puts[1].data.plans, { other: { ps: 'o' }, mine: { ps: 'm' } });
  assert.equal(doc.isDirty(), false);
  assert.equal(seen.length, 1);
});

test('pull takes the remote copy unless local keys are unsaved; offline keeps them', async () => {
  const storage = memStorage();
  let answer = { status: 200, data: { updatedAt: 10, data: { theme: 'dark', lang: 'en' } } };
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: { theme: 'system', lang: 'nl' }, request: async () => answer, ...noTimer });
  await doc.pull();
  assert.deepEqual(doc.get(), { theme: 'dark', lang: 'en' });
  answer = { status: 0, data: null };
  doc.change({ theme: 'light', lang: 'en' });
  assert.equal(await doc.flush(), false);
  assert.equal(doc.isDirty(), true);
  // After a restart the unsaved change is still there.
  const again = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async () => answer, ...noTimer });
  assert.equal(again.get().theme, 'light');
  assert.equal(again.isDirty(), true);
  answer = { status: 200, data: { updatedAt: 20, data: { theme: 'dark', lang: 'nl' } } };
  const puts = [];
  const third = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async (m, b) => (m === 'PUT' ? (puts.push(b), { status: 200, data: { updatedAt: 21 } }) : answer), ...noTimer });
  await third.pull();
  assert.deepEqual(third.get(), { theme: 'light', lang: 'nl' });
  assert.equal(puts[0].baseUpdatedAt, 20);
});

test('404 means nothing stored yet: the local copy is uploaded when it has changes', async () => {
  const methods = [];
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage: memStorage(), initial: { a: 1 }, request: async (m) => (methods.push(m), m === 'GET' ? { status: 404 } : { status: 200, data: { updatedAt: 1 } }), ...noTimer });
  await doc.pull();
  assert.deepEqual(methods, ['GET']);
  doc.change({ a: 2 });
  await doc.pull();
  assert.deepEqual(methods, ['GET', 'GET', 'PUT']);
});

test('signing out of the main account forgets both documents: data, base and unsent changes', async () => {
  const storage = memStorage();
  storage.set('planner.sync.settings', { data: { theme: 'dark' }, base: 40, dirty: { theme: 3 } });
  storage.set('planner.sync.planning', { data: { plans: { x: { ps: '1' } }, meetings: {} }, base: 41, dirty: { 'plans:x': 2 } });
  storage.set('planner.device', { main: 'tasks' });
  clearSyncState(storage);
  assert.equal(storage.get(syncKey('settings')), null);
  assert.equal(storage.get(syncKey('planning')), null);
  assert.deepEqual(storage.get('planner.device'), { main: 'tasks' }, 'device-only choices stay');
  assert.equal(syncKey('planning'), 'planner.sync.planning', 'the stored format and key are unchanged');
});

test('reset: the next account starts from the empty document and uploads nothing of the previous one', async () => {
  const storage = memStorage();
  const calls = [];
  let remote = { status: 404, data: null };
  const statuses = [];
  const doc = createSyncDoc({
    name: 'planning',
    kind: 'planning',
    storage,
    initial: emptyPlanning(),
    request: async (method, body) => {
      calls.push([method, body ? structuredClone(body) : null]);
      return method === 'GET' ? remote : { status: 200, data: { updatedAt: 99 } };
    },
    onStatus: (s) => statuses.push(s),
    ...noTimer,
  });
  // The first account planned something that was not sent yet.
  doc.change({ plans: { secret: { ps: '2026-12-01' } }, meetings: { 'notion:a': { cal: 'c', ev: 'e' } } });
  assert.equal(doc.isDirty(), true);
  assert.deepEqual(doc.reset(), emptyPlanning());
  assert.equal(doc.isDirty(), false);
  assert.deepEqual(doc.get(), emptyPlanning());
  assert.equal(storage.get('planner.sync.planning'), null);
  assert.equal(statuses.at(-1), 'saved');
  // The second account has no document yet: nothing is uploaded for it.
  assert.equal(await doc.pull(), true);
  assert.equal(await doc.flush(), true);
  assert.deepEqual(calls, [['GET', null]]);
  // It has one: that one is taken, without anything of the first account in it.
  remote = { status: 200, data: { updatedAt: 7, data: { plans: { own: { ps: '2026-12-05' } }, meetings: {} } } };
  await doc.pull();
  assert.deepEqual(doc.get(), { plans: { own: { ps: '2026-12-05' } }, meetings: {} });
  assert.ok(!calls.some(([m]) => m === 'PUT'));
});

test('reset while a save is on its way: its answer is not taken for the next account', async () => {
  const storage = memStorage();
  let release;
  const doc = createSyncDoc({
    name: 'settings',
    kind: 'settings',
    storage,
    initial: { theme: 'system' },
    request: () => new Promise((resolve) => (release = () => resolve({ status: 200, data: { updatedAt: 55 } }))),
    ...noTimer,
  });
  doc.change({ theme: 'dark' });
  const saving = doc.flush();
  await Promise.resolve();
  doc.reset();
  release();
  assert.equal(await saving, false);
  assert.deepEqual(doc.get(), { theme: 'system' });
  assert.equal(storage.get('planner.sync.settings'), null, 'nothing of the first account is stored again');
});

test('conflict: two devices that change different projects both keep their change', async () => {
  const base = { theme: 'system', projects: [{ id: 'a', name: 'A', color: '#111' }, { id: 'b', name: 'B', color: '#222' }], cal: { c1: { on: true }, c2: { on: true } } };
  const storage = memStorage();
  const answers = [{ status: 200, data: { updatedAt: 10, data: base } }];
  const puts = [];
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async (m, body) => (m === 'PUT' && puts.push(structuredClone(body)), answers.shift()), ...noTimer });
  await doc.pull();
  // This device renames project A and hides calendar c1.
  doc.change({ ...base, projects: [{ ...base.projects[0], name: 'A2' }, base.projects[1]], cal: { ...base.cal, c1: { on: false } } });
  // Meanwhile another device recoloured project B, added project C and coloured calendar c1.
  const other = { ...base, projects: [base.projects[0], { ...base.projects[1], color: '#999' }, { id: 'c', name: 'C', color: '#333' }], cal: { ...base.cal, c1: { on: true, color: '#f00' } } };
  answers.push({ status: 409, data: { updatedAt: 20, data: other } }, { status: 200, data: { updatedAt: 30 } });
  assert.equal(await doc.flush(), true);
  assert.deepEqual(puts[1].data.projects, [{ id: 'a', name: 'A2', color: '#111' }, { id: 'b', name: 'B', color: '#999' }, { id: 'c', name: 'C', color: '#333' }]);
  assert.deepEqual(puts[1].data.cal, { c1: { on: false, color: '#f00' }, c2: { on: true } });
  assert.equal(puts[1].baseUpdatedAt, 20);
});

test('an offline change only puts back what was changed here, after a restart too', async () => {
  const storage = memStorage();
  const base = { theme: 'system', lang: 'nl', projects: [{ id: 'a', name: 'A', hidden: false }] };
  let answer = { status: 200, data: { updatedAt: 10, data: base } };
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async () => answer, ...noTimer });
  await doc.pull();
  answer = { status: 0, data: null };
  doc.change({ ...base, projects: [{ id: 'a', name: 'A', hidden: true }] });
  assert.equal(await doc.flush(), false);
  // Restart, while another device changed the language and the project's name.
  const puts = [];
  const answers = [{ status: 200, data: { updatedAt: 20, data: { ...base, lang: 'en', projects: [{ id: 'a', name: 'Werk', hidden: false }] } } }, { status: 200, data: { updatedAt: 30 } }];
  const again = createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, request: async (m, body) => (m === 'PUT' && puts.push(body), answers.shift()), ...noTimer });
  assert.equal(await again.pull(), true);
  assert.deepEqual(puts[0].data, { theme: 'system', lang: 'en', projects: [{ id: 'a', name: 'Werk', hidden: true }] });
});

test('pull never goes back to an older copy than the last one saved', async () => {
  const answers = [{ status: 200, data: { updatedAt: 10, data: { theme: 'dark' } } }, { status: 200, data: { updatedAt: 5, data: { theme: 'light' } } }];
  const doc = createSyncDoc({ name: 'settings', kind: 'settings', storage: memStorage(), initial: {}, request: async () => answers.shift(), ...noTimer });
  await doc.pull();
  await doc.pull();
  assert.equal(doc.get().theme, 'dark');
});

test('a document deleted from the server: refused while the old sign-in may still count, then saved as new', async () => {
  let at = 1000;
  let answer = { status: 200, data: { updatedAt: 10, data: { theme: 'dark' } } };
  const puts = [];
  const storage = memStorage();
  const make = () => createSyncDoc({ name: 'settings', kind: 'settings', storage, initial: {}, now: () => at, request: async (method, body) => (method === 'PUT' ? (puts.push(body.baseUpdatedAt), typeof answer === 'function' ? answer(body) : answer) : answer.pull || answer), ...noTimer });
  let doc = make();
  await doc.pull();
  const server = (body) => (body.baseUpdatedAt ? { status: 503, data: { error: 'no_document' } } : { status: 200, data: { updatedAt: 99 } });
  server.pull = { status: 404, data: null };
  answer = server;
  doc.change({ theme: 'light' });
  assert.equal(await doc.pull(), false);
  at += 5 * 60000;
  assert.equal(await doc.pull(), false);
  assert.deepEqual(puts, [10, 10]);
  // Signed out by the delete: the wait starts again with the next sign-in.
  answer = { status: 401, data: null };
  assert.equal(await doc.pull(), false);
  answer = server;
  at += 60 * 60000;
  assert.equal(await doc.pull(), false);
  doc = make();
  at += 7 * 60000;
  assert.equal(await doc.pull(), true);
  assert.deepEqual(puts, [10, 10, 10, 10, 0]);
  assert.deepEqual([doc.get(), doc.isDirty()], [{ theme: 'light' }, false]);
});

test('a device that never synced: a change made before its first sync leaves the rest of the account alone', async () => {
  const initial = { theme: 'system', projects: [], cal: {} };
  const account = { theme: 'dark', projects: [{ id: 'a', name: 'A' }, { id: 'b', name: 'B' }], cal: { c1: { on: true } } };
  for (const via of ['pull', 'flush']) {
    const puts = [];
    const doc = createSyncDoc({
      name: 'settings',
      kind: 'settings',
      storage: memStorage(),
      initial,
      request: async (method, body) => {
        if (method === 'GET') return { status: 200, data: { updatedAt: 70, data: account } };
        puts.push(structuredClone(body));
        return body.baseUpdatedAt === 70 ? { status: 200, data: { updatedAt: 80 } } : { status: 409, data: { updatedAt: 70, data: account } };
      },
      ...noTimer,
    });
    doc.change({ ...initial, projects: [{ id: 'n', name: 'New' }], cal: { c2: { on: false } } });
    if (via === 'pull') await doc.pull();
    else await doc.flush();
    const saved = puts.at(-1).data;
    assert.deepEqual(saved.projects.map((p) => p.id).sort(), ['a', 'b', 'n'], via);
    assert.deepEqual(saved.cal, { c1: { on: true }, c2: { on: false } });
    assert.equal(saved.theme, 'dark');
  }
});

// Fourth audit round (docs/audit/2026-12-22/report.md): whole documents pass through every version of the app.
const roundMem = (init = {}) => {
  const m = { ...init };
  return { get: (k) => (m[k] == null ? null : structuredClone(m[k])), set: (k, v) => { m[k] = v == null ? null : structuredClone(v); }, m };
};
const roundServer = (doc) => {
  const s = { doc };
  s.request = async (method, body) => {
    if (method === 'GET') return { status: 200, data: structuredClone(s.doc) };
    if (s.doc.updatedAt > body.baseUpdatedAt) return { status: 409, data: structuredClone(s.doc) };
    s.doc = { updatedAt: s.doc.updatedAt + 1, data: structuredClone(body.data) };
    return { status: 200, data: { updatedAt: s.doc.updatedAt } };
  };
  return s;
};
const roundDoc = (storage, srv) => createSyncDoc({ name: 'settings', kind: 'settings', request: srv.request, storage, initial: defaultSettings(), normalize: normalizeSettings, setTimer: () => 0, clearTimer() {} });
const withProject = (sources, more = {}) => normalizeSettings({ ...defaultSettings(), projects: [{ id: 'p1', name: 'P', color: '#112233', sources, ...more }] });
const twoDevices = async (start) => {
  const srv = roundServer({ updatedAt: 1, data: start });
  const a = roundDoc(roundMem(), srv);
  const b = roundDoc(roundMem(), srv);
  await a.pull();
  await b.pull();
  const edit = async (doc, fn) => {
    const next = structuredClone(doc.get());
    fn(next.projects[0]);
    doc.change(normalizeSettings(next));
    await doc.push();
  };
  return { srv, a, b, edit };
};

test('two devices that each change the sources of one project both keep their change', async () => {
  for (const [first, second, key] of [
    [{ type: 'notion', db: 'A', title: 'A' }, { type: 'notion', db: 'B', title: 'B' }, 'db'],
    [{ type: 'gtasks', id: 'A', title: 'A' }, { type: 'gtasks', id: 'B', title: 'B' }, 'id'],
  ]) {
    const { srv, a, b, edit } = await twoDevices(withProject([first]));
    await edit(a, (p) => p.sources.push(second));
    await edit(b, (p) => { p.sources[0].title = 'New name'; });
    assert.deepEqual(srv.doc.data.projects[0].sources.map((x) => [x[key], x.title]), [['A', 'New name'], ['B', 'B']]);
  }
});

test('two devices that each change the routine sources of one project both keep their change', async () => {
  const { srv, a, b, edit } = await twoDevices(withProject([], { routineSources: [{ db: 'A', log: 'L' }] }));
  await edit(a, (p) => p.routineSources.push({ db: 'B', log: 'M' }));
  await edit(b, (p) => { p.routineSources[0].cats = ['x']; });
  assert.deepEqual(srv.doc.data.projects[0].routineSources.map((x) => x.db), ['A', 'B']);
});

test('after an update of the app its new defaults are no change of this device', async () => {
  const old = withProject([{ type: 'gtasks', id: 'g', title: 'A' }]);
  delete old.projects[0].slotFree;
  const storage = roundMem({ 'planner.sync.settings': { data: { ...old, theme: 'dark' }, base: 1, baseData: old, dirty: { theme: 1 } } });
  const remote = structuredClone(old);
  remote.projects[0].slotFree = true;
  const srv = roundServer({ updatedAt: 2, data: remote });
  await roundDoc(storage, srv).pull();
  assert.equal(srv.doc.data.projects[0].slotFree, true);
  assert.equal(srv.doc.data.theme, 'dark');
});

test('what a newer version of the app stores survives a change made here', async () => {
  const doc = { ...normalizeSettings(defaultSettings()), future: { a: 1 }, projects: [{ id: 'p1', name: 'P', color: '#112233', sources: [{ type: 'future', id: 'x', title: 'New' }] }], routines: { db: 'd', log: 'l', cats: {}, future: 1 } };
  const srv = roundServer({ updatedAt: 2, data: doc });
  const d = roundDoc(roundMem(), srv);
  await d.pull();
  d.change({ ...d.get(), theme: 'dark' });
  await d.push();
  assert.equal(srv.doc.data.projects[0].sources.length, 1);
  assert.equal(srv.doc.data.routines.future, 1);
  assert.deepEqual(srv.doc.data.future, { a: 1 });
  assert.equal(srv.doc.data.theme, 'dark');
});

test('two tabs of the website that share the stored copy both keep their offline change', async () => {
  const storage = roundMem();
  const srv = roundServer({ updatedAt: 1, data: normalizeSettings(defaultSettings()) });
  const a = roundDoc(storage, srv);
  await a.pull();
  const b = roundDoc(storage, srv);
  a.change({ ...a.get(), theme: 'dark' });
  b.change({ ...b.get(), weekStart: 0 });
  const later = roundDoc(storage, srv);
  assert.deepEqual([later.get().theme, later.get().weekStart], ['dark', 0]);
  await later.push();
  assert.deepEqual([srv.doc.data.theme, srv.doc.data.weekStart], ['dark', 0]);
});

test('a tab does not store its copy again after another tab signed out', async () => {
  const storage = roundMem();
  const srv = roundServer({ updatedAt: 1, data: normalizeSettings(defaultSettings()) });
  const a = roundDoc(storage, srv);
  await a.pull();
  const b = roundDoc(storage, srv);
  b.reset();
  a.change({ ...a.get(), theme: 'dark' });
  assert.equal(storage.m['planner.sync.settings'], null);
});

test("two changes right after each other keep what another tab saved in between (audit 2026-12-22, round 7)", async () => {
  const kept = new Map();
  const storage = { get: (k) => (kept.has(k) ? JSON.parse(kept.get(k)) : null), set: (k, v) => (v == null ? kept.delete(k) : kept.set(k, JSON.stringify(v))) };
  const server = { data: { plans: {}, meetings: { k1: { ev: '1' }, k2: { ev: '2' } } }, at: 10 };
  const request = async (method, body) => {
    if (method === 'GET') return { status: 200, data: { data: structuredClone(server.data), updatedAt: server.at } };
    if (body.baseUpdatedAt !== server.at) return { status: 409, data: { data: structuredClone(server.data), updatedAt: server.at } };
    server.data = structuredClone(body.data);
    server.at += 1;
    return { status: 200, data: { updatedAt: server.at } };
  };
  const tab = () => {
    const t = {};
    t.doc = createSyncDoc({ name: 'planning', kind: 'planning', request, storage, initial: emptyPlanning(), debounceMs: 1e6, setTimer: () => 0, clearTimer: () => {}, onData: (d) => { t.shown = d; } });
    t.shown = t.doc.get();
    t.save = (next) => {
      t.shown = next;
      t.doc.change(next);
    };
    return t;
  };
  const a = tab();
  await a.doc.pull();
  const b = tab();
  await b.doc.pull();
  b.save({ ...b.shown, plans: { X: { ps: '2026-12-23T10:00' } } });
  await b.doc.flush();
  const unlink = (k) => {
    const meetings = { ...a.shown.meetings };
    delete meetings[k];
    a.save({ ...a.shown, meetings });
  };
  // As reconcileMeetings does: twice before the other tab's change is shown here.
  unlink('k1');
  unlink('k2');
  await a.doc.flush();
  assert.deepEqual(server.data, { plans: { X: { ps: '2026-12-23T10:00' } }, meetings: {} });
  assert.deepEqual(a.shown, server.data);
});

test('a change undone after the answer to its save got lost stays undone (audit 2026-12-22, round 10)', async () => {
  let server = { updatedAt: 1, data: { plans: { other: { ps: 'o' } }, meetings: {} } };
  let lose = false;
  const request = async (method, body) => {
    if (method === 'GET') return { status: 200, data: structuredClone(server) };
    if (body.baseUpdatedAt !== server.updatedAt) return { status: 409, data: structuredClone(server) };
    server = { updatedAt: server.updatedAt + 1, data: structuredClone(body.data) };
    return lose ? { status: 0, data: null } : { status: 200, data: { updatedAt: server.updatedAt } };
  };
  const storage = memStorage();
  const make = () => createSyncDoc({ name: 'planning', kind: 'planning', storage, initial: emptyPlanning(), request, ...noTimer });
  let doc = make();
  await doc.pull();
  const before = structuredClone(doc.get());
  lose = true;
  doc.change({ plans: { ...before.plans, mine: { ps: 'm' } }, meetings: {} });
  await doc.flush();
  assert.deepEqual(server.data.plans.mine, { ps: 'm' });
  lose = false;
  // Also after the app was closed and opened again.
  doc = make();
  doc.change(before);
  await doc.flush();
  assert.deepEqual(server.data.plans, { other: { ps: 'o' } });
  assert.deepEqual(doc.get().plans, { other: { ps: 'o' } });
  assert.equal(storage.get(syncKey('planning')).lost, undefined);
});

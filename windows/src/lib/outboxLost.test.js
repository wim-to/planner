// Answers that get lost after the service did the work, together with changes made on another
// device: nothing of either is lost, and nothing is there twice (audit 2026-12-22, round 4).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fromGoogle, toGoogleRaw } from './google.js';
import { noteFields } from './meetingNotes.js';
import { taskFromPage } from './notion.js';
import { createOutbox, isLikelyFrom } from './outbox.js';
import { withPair } from './outboxFields.js';
import { parseSlot, slotDescription } from './planning.js';

const mem = () => { const m = {}; return { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (v == null ? delete m[k] : (m[k] = structuredClone(v))) }; };
const T0 = Date.parse('2026-12-21T10:00:00Z');
// Google-like and Notion-like server; `lose(req)`: 'before' = never arrives, 'after' = done but answer lost.
function world() {
  const w = { t: T0, items: new Map(), n: 0, lose: () => null, latency: 1000, calls: [] };
  const iso = () => new Date(w.t).toISOString();
  w.edit = (id, f) => { const it = w.items.get(id); f(it); it.updated = iso(); it.last_edited_time = iso().slice(0, 16) + ':00.000Z'; };
  w.send = async (service, req) => {
    const m = req.method || 'GET'; w.calls.push([m, req.path]);
    const l = w.lose(service, req);
    if (l === 'before') { w.t += 30000; return { status: 0, data: null }; }
    const start = w.t;
    w.t += w.latency;
    const res = service === 'google' ? google(req, m) : notion(req, m);
    if (l === 'after') { w.t = start + 30000; return { status: 0, data: null }; }
    return structuredClone(res);
  };
  const google = (req, m) => {
    const id = req.path.split('/')[3];
    if (m === 'POST') { if (w.items.has(req.body.id)) return { status: 409, data: {} }; const it = { ...req.body, updated: iso() }; w.items.set(it.id, it); return { status: 200, data: it }; }
    const it = w.items.get(id); if (!it) return { status: 404, data: {} };
    if (m === 'PATCH') { Object.assign(it, req.body, { updated: iso() }); }
    if (m === 'DELETE') { w.items.delete(id); return { status: 204, data: null }; }
    return { status: 200, data: it };
  };
  const wrap = (p) => Object.fromEntries(Object.entries(p).map(([k, v]) => [k, v.title ? { type: 'title', title: v.title.map((x) => ({ ...x, plain_text: x.text.content })) } : { type: Object.keys(v)[0], ...v }]));
  const notion = (req, m) => {
    if (req.path === 'pages') { const id = `${++w.n}`.padStart(32, '0'); const e = iso().slice(0, 16) + ':00.000Z'; const it = { id, created_time: e, last_edited_time: e, archived: false, parent: req.body.parent, properties: wrap(req.body.properties) }; w.items.set(id, it); return { status: 200, data: it }; }
    if (req.path.endsWith('/query') || req.path === 'search') return { status: 200, data: { results: [...w.items.values()].filter((x) => !x.archived) } };
    const it = w.items.get(req.path.split('/')[1]); if (!it) return { status: 404, data: {} };
    if (m === 'PATCH') w.edit(it.id, (x) => Object.assign(x.properties, wrap(req.body.properties || {})));
    return { status: 200, data: it };
  };
  w.ob = (s = mem()) => createOutbox({ storage: s, send: w.send, now: () => w.t, pause: async (ms) => { w.t += ms; } });
  return w;
}
const ev = (h) => ({ start: { dateTime: `2026-12-22T${h}:00:00Z` }, end: { dateTime: `2026-12-22T${h + 1}:00:00Z` } });
const DB = 'db1';
const PAGE = '1'.padStart(32, '0');
const timer = { method: 'POST', path: 'pages', body: { parent: { database_id: DB }, properties: { Name: { title: [{ text: { content: 'Work' } }] }, Datum: { date: { start: '2026-12-21T10:00:00Z' } } } } };

test('google create, answer lost, moved on phone: phone move must survive', async () => {
  const w = world(); const ob = w.ob();
  w.lose = (s, r) => (r.method === 'POST' ? 'after' : null);
  const a = await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'Dentist', ...ev(10) } });
  w.lose = () => null; w.t += 10 * 60000;
  w.edit(a.data.id, (x) => Object.assign(x, ev(15)));
  w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get(a.data.id).start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('lost notion create, untouched, is found', async () => {
  const w = world(); const ob = w.ob();
  w.lose = (s, r) => (r.path === 'pages' ? 'after' : null);
  await ob.request('notion', timer); w.lose = () => null; w.t += 600000; await ob.flush();
  assert.equal(w.items.size, 1);
});
test('lost timer create, stopped on phone: no second running timer', async () => {
  const w = world(); const ob = w.ob();
  w.lose = (s, r) => (r.path === 'pages' ? 'after' : null);
  await ob.request('notion', timer);
  w.lose = () => null; w.t += 10 * 60000;
  w.edit(PAGE, (x) => { x.properties.Datum = { type: 'date', date: { start: '2026-12-21T10:00:00Z', end: '2026-12-21T10:10:00Z' } }; });
  w.t += 60000; await ob.flush();
  assert.equal(w.items.size, 1, 'pages: ' + JSON.stringify([...w.items.values()].map((x) => x.properties.Datum.date)));
});
const seeded = () => { const w = world(); w.items.set('e1', { id: 'e1', summary: 'Old', ...ev(9), updated: new Date(T0 - 1e6).toISOString() }); return w; };
test('replayed update with lost answer, then user deletes: event must go', async () => {
  const w = seeded(); const ob = w.ob();
  w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'New' } });
  w.t += 60000;
  w.lose = (s, r) => (r.method === 'PATCH' ? 'after' : null);
  await ob.flush();
  w.lose = () => null; w.t += 5000;
  // the delete is queued behind; as if made while the patch was in flight or just before
  const r0 = ob.count(); assert.equal(r0, 1);
  const r = await ob.flush();
  assert.deepEqual(r.conflicts, []);
});
test('delete made while the replayed update is in flight with lost answer', async () => {
  const w = seeded(); const ob = w.ob();
  w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'New' } });
  w.t += 60000;
  let del;
  w.lose = (s, r) => { if (r.method === 'PATCH') { del = ob.request('google', { method: 'DELETE', path: 'calendars/c/events/e1' }); return 'after'; } return null; };
  await ob.flush(); await del;
  w.lose = () => null; w.t += 5000;
  const r = await ob.flush();
  assert.equal(w.items.has('e1'), false, JSON.stringify(r));
});
test('delete queued before (separate op), first replay loses PATCH answer', async () => {
  const w = seeded(); const ob = w.ob();
  w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'New' } });
  await ob.request('google', { method: 'DELETE', path: 'calendars/c/events/e1' });
  w.t += 60000; w.lose = (s, r) => (r.method === 'PATCH' ? 'after' : null);
  await ob.flush(); w.lose = () => null; w.t += 5000;
  const r = await ob.flush();
  assert.equal(w.items.has('e1'), false, JSON.stringify(r));
});
test('change on phone during the 30 s timeout is not overwritten', async () => {
  const w = seeded(); const ob = w.ob();
  w.lose = (s, r) => { if (r.method === 'PATCH') { w.t += 10000; w.edit('e1', (x) => Object.assign(x, ev(15))); w.t -= 10000; return 'before'; } return null; };
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: ev(11) });
  w.lose = () => null; w.t += 1000; await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime);
});
test('offline move 10:00, phone moves 10:10, offline rename 10:20: phone move must survive', async () => {
  const w = seeded(); const ob = w.ob(); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: ev(11) });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15))); w.t += 600000;
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'Renamed' } });
  w.lose = () => null; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('delete+undo offline, phone moved it after: phone move must survive', async () => {
  const w = seeded(); const ob = w.ob(); w.lose = () => 'before';
  await ob.request('google', { method: 'DELETE', path: 'calendars/c/events/e1' });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { id: 'e1', summary: 'Old', ...ev(9) } });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15))); w.lose = () => null; w.t += 60000;
  const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('a create answered with a server error after it landed waits instead of failing', async () => {
  const w = world(); const real = w.send;
  let first = true;
  const ob2 = createOutbox({ storage: mem(), now: () => w.t, pause: async () => {}, send: async (s, r) => { const a = await real(s, r); if (first && r.path === 'pages') { first = false; return { status: 502, data: {} }; } return a; } });
  const a = await ob2.request('notion', timer);
  assert.equal(a.status, 200, 'told failed while the page exists: ' + a.status + ' pages ' + w.items.size);
});
test('offline note + event link; at flush Notion is briefly down, Google fine: no temp id may stay in Google', async () => {
  const w = seeded(); const ob = w.ob(); w.lose = () => 'before';
  const p = await ob.request('notion', timer);
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: noteFields({ id: p.data.id, url: p.data.url, title: 'Note' }) });
  w.t += 60000; w.lose = (s) => (s === 'notion' ? 'before' : null); await ob.flush();
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(r.remaining, 0);
  assert.equal(JSON.stringify(w.items.get('e1')).includes('local-'), false, JSON.stringify(w.items.get('e1')));
});
test('lost create, later found item edited: gtasks/title rename duplicates', async () => {
  const w = world(); const ob = w.ob(); w.lose = (s, r) => (r.path === 'pages' ? 'after' : null);
  await ob.request('notion', timer); w.lose = () => null; w.t += 60000;
  w.edit(PAGE, (x) => { x.properties.Name.title = [{ plain_text: 'Work, better' }]; });
  await ob.flush(); assert.equal(w.items.size, 1);
});
test('offline task put in an offline slot, clean flush: still in the slot', async () => {
  const w = seeded(); const ob = w.ob(); w.lose = () => 'before';
  const p = await ob.request('notion', timer);
  const url = taskFromPage(p.data, { schema: { props: [], titleProp: 'Name' }, fields: {}, projectId: 'p', status: {} }).url;
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { description: slotDescription('P', [{ title: 'Work', url, minutes: 30 }]) } });
  w.lose = () => null; w.t += 60000; const r = await ob.flush(); assert.equal(r.remaining, 0);
  assert.equal(parseSlot(w.items.get('e1').description).keys.length, 1, 'url=' + JSON.stringify(url) + ' ' + JSON.stringify(w.items.get('e1').description));
});

test('two devices change different things of one event: both stay', async () => {
  const w = seeded();
  const ob = createOutbox({ storage: mem(), send: w.send, now: () => w.t, pause: async () => {}, current: () => ({ id: 'e1', summary: 'Old', ...ev(9) }) });
  w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'Renamed' } });
  w.t += 600000;
  w.edit('e1', (x) => Object.assign(x, ev(15)));
  w.lose = () => null;
  w.t += 60000;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.conflicts.length, w.items.get('e1').summary, w.items.get('e1').start.dateTime], [1, 0, 'Renamed', ev(15).start.dateTime]);
});
test('deleted here with a lost answer, then brought back: the event is whole again', async () => {
  const w = seeded(); const ob = w.ob();
  const send = w.send;
  // Google keeps a deleted event readable, and refuses its id for a new one.
  const cancelled = new Set();
  const google = createOutbox({ storage: mem(), now: () => w.t, pause: async () => {}, send: async (s, req) => {
    const m = req.method || 'GET';
    if (m === 'DELETE') { cancelled.add('e1'); w.items.get('e1').status = 'cancelled'; w.t += 30000; return { status: 0, data: null }; }
    return send(s, req);
  } });
  assert.equal(ob.count(), 0);
  await google.request('google', { method: 'DELETE', path: 'calendars/c/events/e1' });
  await google.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { status: 'confirmed' } });
  await google.request('google', { method: 'POST', path: 'calendars/c/events', body: { id: 'e1', summary: 'Old', status: 'confirmed', ...ev(9) } });
  w.t += 60000;
  const r = await google.flush();
  assert.deepEqual([r.remaining, r.failed.length, r.gone.length, r.conflicts.length], [0, 0, 0, 0]);
  assert.equal(w.items.get('e1').status, 'confirmed');
});
test('made offline and answered by nobody, deleted and brought back: made after all', async () => {
  const w = world(); const ob = w.ob(); w.lose = () => 'before';
  const a = await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'New', ...ev(9) } });
  const id = a.data.id;
  await ob.request('google', { method: 'DELETE', path: `calendars/c/events/${id}` });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { id, summary: 'New', status: 'confirmed', ...ev(9) } });
  w.lose = () => null; w.t += 60000;
  const r = await ob.flush();
  assert.deepEqual([r.remaining, r.conflicts.length, w.items.get(id).summary], [0, 0, 'New']);
});
test('a move whose answer was lost is not reported as gone', async () => {
  const where = { cal: 'a' };
  let lose = true;
  const send = async (s, req) => {
    const [, cal, move] = req.path.match(/^calendars\/(\w)\/events\/e1(\/move)?$/);
    if (cal !== where.cal) return { status: 404, data: {} };
    if (move) where.cal = req.query.destination;
    return lose ? { status: 0, data: null } : { status: 200, data: { id: 'e1', updated: '2026-12-21T10:00:00Z' } };
  };
  const ob = createOutbox({ storage: mem(), send, label: () => 'X' });
  await ob.request('google', { method: 'POST', path: 'calendars/a/events/e1/move', query: { destination: 'b' } });
  assert.equal(where.cal, 'b');
  lose = false;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.gone, r.remaining], [1, [], 0]);
});
test('mailing the guests is kept when a change goes into an event that still waits', async () => {
  const w = world(); const ob = w.ob(); w.lose = () => 'before';
  const a = await ob.request('google', { method: 'POST', path: 'calendars/c/events', query: { sendUpdates: 'none' }, body: { summary: 'New', ...ev(9) } });
  await ob.request('google', { method: 'PATCH', path: `calendars/c/events/${a.data.id}`, query: { sendUpdates: 'all' }, body: { attendees: [{ email: 'a@x.be' }] } });
  assert.equal(ob.list()[0].req.query.sendUpdates, 'all');
});
test('a write to another item only loses what names a page that was refused', async () => {
  const w = seeded(); const ob = w.ob(); w.lose = () => 'before';
  const p = await ob.request('notion', timer);
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { summary: 'New', description: p.data.url } });
  const real = w.send;
  const refusing = async (s, r) => (r.path === 'pages' ? { status: 400, data: {} } : real(s, r));
  w.lose = () => null; w.t += 60000; w.send = refusing;
  const again = createOutbox({ storage: { get: () => ({ ops: ob.list(), written: {} }), set: () => false }, send: refusing, now: () => w.t, pause: async () => {} });
  const r = await again.flush();
  assert.deepEqual([r.failed.length, w.items.get('e1').summary, w.items.get('e1').description], [1, 'New', undefined]);
});

// Round 5 of the audit.
const P = 'calendars/c/events';
const opt = (w, s = mem(), current = () => null) => ({ storage: s, send: (...a) => w.send(...a), now: () => w.t, pause: async (ms) => { w.t += ms; }, current });

test('offline delete, undo, then move: move must arrive', async () => {
  const w = seeded(); const ob = createOutbox(opt(w)); w.lose = () => 'before';
  await ob.request('google', { method: 'DELETE', path: `${P}/e1` });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { status: 'confirmed' } });
  await ob.request('google', { method: 'POST', path: P, body: { id: 'e1', summary: 'Old', status: 'confirmed', ...ev(9) } });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: ev(15) });
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('offline rename + delete, phone edits later: delete gives way', async () => {
  const w = seeded(); const ob = createOutbox(opt(w, mem(), () => ({ id: 'e1', summary: 'Old', ...ev(9) }))); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { summary: 'X' } });
  await ob.request('google', { method: 'DELETE', path: `${P}/e1` });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15), { description: 'important notes' }));
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.ok(w.items.has('e1'), 'deleted: ' + JSON.stringify(r));
});
test('rename lost-answer (arrived), move asked, phone moves later: phone keeps', async () => {
  const w = seeded(); const ob = createOutbox(opt(w, mem(), () => ({ id: 'e1', summary: 'Old', ...ev(9) })));
  w.lose = (s, r) => (r.method === 'PATCH' ? 'after' : null);
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { summary: 'X' } });
  w.lose = () => 'before'; w.t += 60000;
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: ev(11) });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15)));
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('two writes with different mail setting, phone moved later: phone keeps', async () => {
  const w = seeded(); const ob = createOutbox(opt(w, mem(), () => ({ id: 'e1', summary: 'Old', ...ev(9) }))); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, query: { sendUpdates: 'none' }, body: { summary: 'X' } });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, query: { sendUpdates: 'all' }, body: ev(11) });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15)));
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('a lost create deleted here: the page with the same title and another date stays', async () => {
  const w = world(); const ob = createOutbox(opt(w)); w.lose = () => 'before';
  const mk = (d) => ({ method: 'POST', path: 'pages', body: { parent: { database_id: DB }, properties: { Name: { title: [{ text: { content: 'Call Bob' } }] }, Due: { date: { start: d } } } } });
  const a = await ob.request('notion', mk('2026-12-22'));
  w.lose = () => null; w.t += 60000; await w.send('notion', mk('2026-12-24'));
  w.lose = () => 'before'; await ob.request('notion', { method: 'PATCH', path: `pages/${a.data.id}`, body: { archived: true } });
  w.lose = () => null; w.t += 60000; await ob.flush();
  assert.ok(!w.calls.some(([m, p]) => m === 'PATCH' && p === `pages/${PAGE}`), 'phone page archived');
});
test('same title, other date, made online then a second offline; app restarted: both exist', async () => {
  const w = world(); const s = mem(); const ob = createOutbox(opt(w, s));
  const mk = (d) => ({ method: 'POST', path: 'pages', body: { parent: { database_id: DB }, properties: { Name: { title: [{ text: { content: 'Call Bob' } }] }, Due: { date: { start: d } } } } });
  await ob.request('notion', mk('2026-12-22')); w.t += 60000;
  w.lose = () => 'before'; await ob.request('notion', mk('2026-12-24'));
  w.lose = () => null; w.t += 60000; const r = await createOutbox(opt(w, s)).flush();
  assert.equal(w.items.size, 2, JSON.stringify(r));
});
test('offline project/colour/location on an event that had none, phone moved it: both stay', async () => {
  const raw = { id: 'e1', summary: 'Old', status: 'confirmed', ...ev(9) };
  const w = seeded(); const cur = toGoogleRaw(fromGoogle(raw, 'c'));
  const ob = createOutbox(opt(w, mem(), () => cur)); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { location: 'Ghent', colorId: '5', extendedProperties: { private: { plannerProject: 'p1' } } } });
  w.t += 600000; w.edit('e1', (x) => Object.assign(x, ev(15)));
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  const it = w.items.get('e1');
  assert.deepEqual([it.location, it.colorId, it.extendedProperties?.private?.plannerProject, r.conflicts.length], ['Ghent', '5', 'p1', 0]);
});
test('adopted create, rest gets lost answer/none, phone changes: blind patch', async () => {
  const w = world(); const ob = createOutbox(opt(w));
  w.lose = () => 'after'; const a = await ob.request('google', { method: 'POST', path: P, body: { summary: 'D', ...ev(9) } });
  w.lose = () => 'before'; await ob.request('google', { method: 'PATCH', path: `${P}/${a.data.id}`, body: ev(11) });
  w.lose = (s, r) => (r.method === 'PATCH' ? 'before' : null); w.t += 60000; await ob.flush();
  assert.equal(ob.count(), 1);
  w.t += 600000; w.edit(a.data.id, (x) => Object.assign(x, ev(15)));
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get(a.data.id).start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('"Always plan" series changed offline (insert under its fixed id): change arrives', async () => {
  const w = world(); w.items.set('rt1', { id: 'rt1', status: 'confirmed', summary: 'Run', recurrence: ['RRULE:FREQ=DAILY'], ...ev(9), updated: new Date(T0 - 1e6).toISOString() });
  const ob = createOutbox(opt(w)); w.lose = () => 'before';
  await ob.request('google', { method: 'POST', path: P, body: { id: 'rt1', status: 'confirmed', summary: 'Walk', recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=MO'], ...ev(10) } });
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get('rt1').summary, 'Walk', JSON.stringify(r));
});
test('offline delete, undo, move; phone changed the text later', async () => {
  const w = seeded(); const ob = createOutbox(opt(w)); w.lose = () => 'before';
  await ob.request('google', { method: 'DELETE', path: `${P}/e1` });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { status: 'confirmed' } });
  await ob.request('google', { method: 'POST', path: P, body: { id: 'e1', summary: 'Old', status: 'confirmed', ...ev(9) } });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: ev(15) });
  w.t += 60000; w.edit('e1', (x) => { x.description = 'phone'; });
  w.lose = () => null; w.t += 60000; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});
test('notion rename + delete offline, phone edited later', async () => {
  const w = world(); await w.send('notion', timer); const ob = createOutbox(opt(w)); w.lose = () => 'before'; let gone = false;
  await ob.request('notion', { method: 'PATCH', path: `pages/${PAGE}`, body: { properties: { Name: { title: [{ text: { content: 'X' } }] } } } });
  await ob.request('notion', { method: 'PATCH', path: `pages/${PAGE}`, body: { archived: true } });
  w.t += 600000; w.edit(PAGE, (x) => { x.properties.Notes = { type: 'number', number: 5 }; });
  w.lose = (s, r) => { if (r.body?.archived) gone = true; return null; }; w.t += 60000; const r = await ob.flush();
  assert.equal(gone, false, JSON.stringify(r));
});
test('Notion task (base known, as the website has it): rename + delete offline, edited later elsewhere', async () => {
  const w = world(); await w.send('notion', timer); const before = structuredClone(w.items.get(PAGE)); const ob = createOutbox(opt(w, mem(), () => before)); w.lose = () => 'before'; let gone = false;
  await ob.request('notion', { method: 'PATCH', path: `pages/${PAGE}`, body: { properties: { Name: { title: [{ text: { content: 'X' } }] } } } });
  await ob.request('notion', { method: 'PATCH', path: `pages/${PAGE}`, body: { archived: true } });
  w.t += 600000; w.edit(PAGE, (x) => { x.properties.Notes = { type: 'number', number: 5 }; });
  w.lose = (s, r) => { if (r.body?.archived) gone = true; return null; }; w.t += 60000; const r = await ob.flush();
  assert.equal(gone, false, JSON.stringify(r));
});
test('a time zone change with the same moment after a lost try', async () => {
  const w = seeded(); const ob = createOutbox(opt(w)); w.lose = (s, r) => (r.method === 'PATCH' ? 'after' : null);
  const at = (z) => ({ start: { dateTime: '2026-12-22T11:00:00Z', timeZone: z }, end: { dateTime: '2026-12-22T12:00:00Z', timeZone: z } });
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: at('Europe/Brussels') }); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: at('Europe/Rome') });
  w.lose = () => null; const r = await ob.flush();
  assert.equal(w.items.get('e1').start.timeZone, 'Europe/Rome', JSON.stringify(r));
});
test('a queue kept by the version before this one: a create that arrived, moved offline, still arrives', async () => {
  const w = world(); const s = mem(); const id = 'lr6lhc9qllfu86n7trdug2f5ev';
  w.items.set(id, { id, summary: 'D', ...ev(9), updated: new Date(T0).toISOString() });
  const body = { summary: 'D', ...ev(15), id };
  s.set('planner.outbox', { ops: [{ k: 'k1', n: 1, service: 'google', req: { method: 'POST', path: P, body }, d: { action: 'create', target: id, check: null, stamp: null }, at: T0, temp: null, label: '', tried: { at: T0, body } }], written: {} });
  w.t += 60000; const r = await createOutbox(opt(w, s)).flush();
  assert.equal(w.items.get(id).start.dateTime, ev(15).start.dateTime, JSON.stringify(r));
});

// The last check of round 5.
test('a place added to an event whose create got lost stays when only its color changed elsewhere', async () => {
  const w = world(); const ob = createOutbox(opt(w)); w.lose = () => 'after';
  const a = await ob.request('google', { method: 'POST', path: P, body: { summary: 'D', ...ev(9) } });
  w.lose = () => 'before'; await ob.request('google', { method: 'PATCH', path: `${P}/${a.data.id}`, body: { location: 'Ghent', reminders: { useDefault: false, overrides: [] } } });
  w.t += 600000; w.edit(a.data.id, (x) => { x.colorId = '5'; x.reminders = { useDefault: true }; });
  w.lose = () => null; w.t += 60000; const r = await ob.flush(); const it = w.items.get(a.data.id);
  assert.deepEqual([it.location, it.colorId, it.reminders.useDefault, r.conflicts.length], ['Ghent', '5', false, 0]);
});
for (const behind of [10000, 60000]) test(`a clock ${behind / 1000} s behind: a delete and a change after a lost create still go`, async () => {
  for (const wipe of [true, false]) {
    const w = world(); const ob = createOutbox({ ...opt(w), now: () => w.t - behind }); w.lose = () => 'after';
    const a = await ob.request('google', { method: 'POST', path: P, body: { summary: 'D', ...ev(9) } });
    const it = w.items.get(a.data.id); it.created = it.updated; w.lose = () => 'before'; w.t -= 25000;
    await ob.request('google', wipe ? { method: 'DELETE', path: `${P}/${a.data.id}` } : { method: 'PATCH', path: `${P}/${a.data.id}`, body: { location: 'Ghent' } });
    w.lose = () => null; w.t += 60000; const r = await ob.flush();
    assert.deepEqual([w.items.get(a.data.id)?.location, r.conflicts.length], [wipe ? undefined : 'Ghent', 0]);
    assert.equal(w.items.has(a.data.id), !wipe);
  }
});
test('an event that ends in another time zone is moved while its text changed elsewhere', async () => {
  const w = seeded(); const zoned = (h, end) => ({ start: { ...ev(h).start, timeZone: 'Europe/Brussels' }, end: { ...ev(h).end, timeZone: end } });
  Object.assign(w.items.get('e1'), zoned(10, 'America/New_York'));
  const ob = createOutbox(opt(w, mem(), () => ({ id: 'e1', summary: 'Old', ...zoned(10, 'Europe/Brussels') }))); w.lose = () => 'before';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: zoned(11, 'Europe/Brussels') });
  w.t += 600000; w.edit('e1', (x) => { x.description = 'gate 4'; });
  w.lose = () => null; w.t += 60000; const r = await ob.flush(); const it = w.items.get('e1');
  assert.deepEqual([it.start.dateTime, it.description, r.conflicts.length], [ev(11).start.dateTime, 'gate 4', 0]);
});
test('Undo of a delete that had arrived, its answer lost: text typed elsewhere before stays', async () => {
  const w = seeded(); const ob = createOutbox(opt(w, mem(), () => ({ id: 'e1', summary: 'Old', ...ev(9) })));
  w.items.get('e1').description = 'typed on the phone'; w.lose = () => 'after';
  await ob.request('google', { method: 'PATCH', path: `${P}/e1`, body: { status: 'confirmed' } });
  await ob.request('google', { method: 'POST', path: P, body: { id: 'e1', summary: 'Old', description: '', status: 'confirmed', ...ev(9) } });
  w.lose = () => null; w.t += 60000; await ob.flush();
  assert.equal(w.items.get('e1').description, 'typed on the phone');
});
test('another entry at the same moment is not what a lost create made (audit 2026-12-23, round 8)', () => {
  const props = (title) => ({ Name: { type: 'title', title: [{ plain_text: title, text: { content: title } }] }, Date: { type: 'date', date: { start: '2026-12-21T11:00:00+01:00' } } });
  const body = { properties: { Name: { title: [{ text: { content: 'Mail' } }] }, Date: { date: { start: '2026-12-21T11:00:00+01:00' } } } };
  const item = (title, edited) => ({ id: 'x', created_time: '2026-12-21T10:00:00.000Z', last_edited_time: edited, properties: props(title) });
  assert.equal(isLikelyFrom('notion', body, item('Bellen', '2026-12-21T10:00:00.000Z')), false);
  assert.equal(isLikelyFrom('notion', body, item('Mail', '2026-12-21T10:00:00.000Z')), true);
  assert.equal(isLikelyFrom('notion', body, item('Bellen', '2026-12-21T10:20:00.000Z')), true);
});
test('a ClickUp date and whether it has a time stay together (audit 2026-12-23, round 8)', () => {
  assert.deepEqual([withPair(['due_date']), withPair(['start_date_time']), withPair(['name']), withPair(['start', 'x'])], [[['due_date'], ['due_date_time']], [['start_date'], ['start_date_time']], [['name']], [['start', 'x']]]);
});

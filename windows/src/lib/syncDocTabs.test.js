// Two tabs of the website share one stored copy (audit 2026-12-22, round 5).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createSyncDoc, emptyPlanning } from './syncDoc.js';
import { deepEqual } from './merge3.js';
import { defaultSettings, normalizeSettings } from './settings.js';
const mem = () => { const m = {}; return { get: (k) => (m[k] == null ? null : structuredClone(m[k])), set: (k, v) => { m[k] = v == null ? null : structuredClone(v); }, m }; };
const server = (data) => { const s = { doc: { updatedAt: 1, data }, stale: null };
  s.request = async (m, b) => { if (m === 'GET') { const d = s.stale || s.doc; return { status: 200, data: structuredClone(d) }; }
    if (s.doc.updatedAt > b.baseUpdatedAt) return { status: 409, data: structuredClone(s.doc) };
    s.doc = { updatedAt: s.doc.updatedAt + 1, data: structuredClone(b.data) }; return { status: 200, data: { updatedAt: s.doc.updatedAt } }; }; return s; };
const doc = (st, srv, kind = 'planning') => createSyncDoc({ name: kind, kind, request: srv.request, storage: st, initial: kind === 'planning' ? emptyPlanning() : defaultSettings(), normalize: kind === 'planning' ? (x) => ({ ...x, plans: { ...x?.plans }, meetings: { ...x?.meetings } }) : normalizeSettings, setTimer: () => 0, clearTimer() {} });
const plan = (d, k, v) => { const n = structuredClone(d.get()); if (v) n.plans[k] = { ps: v, pe: null }; else delete n.plans[k]; d.change(n); };

test('tab A reads an answer of the server that is one save behind what tab B stored', async () => {
  const st = mem(); const srv = server({ plans: { t: { ps: '2027-01-01', pe: null } }, meetings: {} });
  const a = doc(st, srv); const b = doc(st, srv);
  await a.pull(); await b.pull();
  plan(b, 't', '2027-01-02'); await b.push();
  const answer = await srv.request('GET'); // A's poll was answered now, B saves again before A handles it
  plan(b, 't', '2027-01-03'); await b.push();
  srv.stale = answer.data; await a.pull(); srv.stale = null;
  assert.equal(a.get().plans.t.ps, '2027-01-03');
  await a.pull();
  plan(a, 'other', '2027-02-02'); await a.push();
  assert.equal(srv.doc.data.plans.t.ps, '2027-01-03');
});
let seed = 1; const rnd = (n) => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return Math.floor((seed / 0x7fffffff) * n) % n; };
const pick = (a) => a[rnd(a.length)];
const mem2 = () => { const m = {}; return { get: (k) => (m[k] == null ? null : structuredClone(m[k])), set: (k, v) => { m[k] = v == null ? null : structuredClone(v); }, m }; };
const clone = structuredClone;
const start = () => normalizeSettings({ ...defaultSettings(), calOrder: ['a', 'b', 'c'], projects: ['p1', 'p2', 'p3'].map((id) => ({ id, name: id, color: '#112233', sources: ['x', 'y', 'z'].map((db) => ({ type: 'notion', db, title: db })), routineSources: [{ db: 'r1', log: 'l1' }, { db: 'r2', log: 'l2' }], time: { db: 't', extraProps: [{ propName: 'A', type: 'select' }] } })) });
let n = 0;
// each op records an expectation, unique target so that no conflicts exist
const ops = (d) => { n += 1; const id = `n${n}`; return pick([
  (s) => { s.cal[id] = { on: true, color: null }; return (x) => !!x.cal[id]; },
  (s) => { const p = pick(s.projects); const pid = p.id; p.sources.push({ type: 'notion', db: id, title: id }); return (x) => x.projects.find((q) => q.id === pid).sources.some((y) => y.db === id); },
  (s) => { s.projects.push({ id, name: id, color: '#112233', sources: [] }); return (x) => x.projects.some((q) => q.id === id); },
  (s) => { s.projects.reverse(); return () => true; },
  (s) => { const p = pick(s.projects); p.sources.reverse(); return () => true; },
  (s) => { s.calOrder = [id, ...(s.calOrder || [])]; return (x) => x.calOrder.includes(id); },
  (s) => { pick(s.projects)[`k${d}`] = id; return null; },
  (s) => { const p = pick(s.projects); const pid = p.id; p.routineSources = [...(p.routineSources || []), { db: id, log: id }]; return (x) => x.projects.find((q) => q.id === pid).routineSources.some((y) => y.db === id); },
]); };
const run = async (tabs, conc = true) => { let bad = 0, lost = 0;
  for (let t = 0; t < 100; t += 1) {
    seed = t * 7919 + 1;
    const srv = { doc: { updatedAt: 1, data: start() } };
    const request = async (m, b) => { await null; if (m === 'GET') return { status: 200, data: clone(srv.doc) }; if (srv.doc.updatedAt > b.baseUpdatedAt) return { status: 409, data: clone(srv.doc) }; srv.doc = { updatedAt: srv.doc.updatedAt + 1, data: clone(b.data) }; return { status: 200, data: { updatedAt: srv.doc.updatedAt } }; };
    const st = mem2(); const st2 = mem2();
    const mk = (s) => createSyncDoc({ name: 'settings', kind: 'settings', request, storage: s, initial: defaultSettings(), normalize: normalizeSettings, setTimer: () => 0, clearTimer() {} });
    const docs = tabs ? [mk(st), mk(st), mk(st2)] : [mk(st), mk(st2), mk(mem2())];
    for (const d of docs) await d.pull();
    const checks = [];
    for (let i = 0; i < 12; i += 1) {
      const di = rnd(docs.length); const d = docs[di];
      if (rnd(3)) { const next = clone(d.get()); const c = ops(di)(next); d.change(normalizeSettings(next)); if (c) checks.push([c, i]); }
      else await [() => d.pull(), () => d.push(), () => conc &&  Promise.all([d.pull(), docs[rnd(docs.length)].push()])][rnd(3)]();
    }
    for (let k = 0; k < 4; k += 1) for (const d of docs) await d.pull();
    const diff = (x, y, path = '') => { if (deepEqual(x, y)) return []; if (x && y && typeof x === 'object' && typeof y === 'object') return [...new Set([...Object.keys(x), ...Object.keys(y)])].flatMap((k) => diff(x[k], y[k], path + '.' + k)); return [[path, x, y]]; };
    const dd = docs.flatMap((d, i) => diff(d.get(), srv.doc.data).map((z) => [i, ...z])); if (dd.length) { bad += 1; }
    const l = checks.filter(([c]) => !c(srv.doc.data)); if (l.length) { lost += 1; }
  } assert.equal(bad + lost, 0);
};
test('three devices', () => run(false));
test('two tabs and a device', () => run(true));
test('two tabs and a device, one request at a time', () => run(true, false));

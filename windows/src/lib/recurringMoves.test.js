// Moving and splitting series, checked against a separate expander of the rules (audit 2026-12-22, round 5).
import { test } from 'node:test';
import assert from 'node:assert/strict';
process.env.TZ = 'Europe/Brussels';
const R = await import('./recurring.js');
const { seriesRepeat } = await import('./eventRepeat.js');
const D = (y, m, d, h = 10) => new Date(y, m - 1, d, h);
const D0 = ['SU', 'MO', 'TU', 'WE', 'TH', 'FR', 'SA'];
const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
// Small independent RFC 5545 expander: DAILY, WEEKLY, MONTHLY with INTERVAL, BYDAY, UNTIL, COUNT, EXDATE (UTC stamps), WKST=MO.
function expand(lines, start, upto) {
  const p = Object.fromEntries(lines.find((l) => l.startsWith('RRULE')).slice(6).split(';').map((x) => x.split('=')));
  const ut = (s) => new Date(s.replace(/(\d{4})(\d\d)(\d\d)T(\d\d)(\d\d)(\d\d)Z/, '$1-$2-$3T$4:$5:$6Z'));
  const ex = new Set(lines.filter((l) => l.startsWith('EXDATE')).flatMap((l) => l.split(':')[1].split(',').map((s) => +ut(s))));
  const n = Number(p.INTERVAL || 1), until = p.UNTIL ? ut(p.UNTIL) : upto;
  const days = p.BYDAY ? p.BYDAY.split(',') : null;
  const mon = (d) => Math.round((Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5 - ((d.getDay() + 6) % 7)) / 7);
  const out = []; let c = 0;
  for (let i = 0; ; i += 1) {
    const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i, start.getHours(), start.getMinutes());
    if (d > upto || d > until || (p.COUNT && c >= Number(p.COUNT))) break;
    let ok;
    if (p.FREQ === 'DAILY') ok = i % n === 0;
    else if (p.FREQ === 'WEEKLY') ok = (mon(d) - mon(start)) % n === 0 && (days || [D0[start.getDay()]]).includes(D0[d.getDay()]);
    else {
      const mm = (d.getFullYear() - start.getFullYear()) * 12 + d.getMonth() - start.getMonth();
      ok = mm % n === 0 && (days ? days.some((x) => { const k = parseInt(x, 10); const w = x.slice(-2); if (w !== D0[d.getDay()]) return false; const last = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate(); return k < 0 ? Math.ceil((last - d.getDate() + 1) / 7) === -k : Math.ceil(d.getDate() / 7) === k; }) : d.getDate() === Number(p.BYMONTHDAY || start.getDate()));
    }
    if (!ok) continue;
    c += 1;
    if (!ex.has(+d)) out.push(fmt(d));
  }
  return out;
}
const S = (rec, start) => ({ start, end: new Date(+start + 36e5), recurrence: rec, timeZone: 'Europe/Brussels', id: 's' });
const move = (s, at, days) => { const ns = new Date(at.getFullYear(), at.getMonth(), at.getDate() + days, at.getHours()); const t = R.shiftSeriesTimes(s, { start: at, end: new Date(+at + 36e5) }, ns, new Date(+ns + 36e5)); return expand(R.moveRecurrence(s.recurrence, s.start, t.start, false, 'Europe/Brussels'), t.start, D(2027, 12, 31)); };

test('all: second Tuesday, 14 April 2026 dragged to Wednesday 15 lands on the 15th', () => {
  const got = move(S(['RRULE:FREQ=MONTHLY;BYDAY=2TU'], D(2026, 3, 10)), D(2026, 4, 14), 1);
  assert.ok(got.includes('2026-04-15'), got.slice(0, 4).join(' '));
});
test('the form and the save agree on the new rule', () => {
  const s = S(['RRULE:FREQ=MONTHLY;BYDAY=2TU'], D(2026, 3, 10));
  const ev = { start: D(2026, 4, 14), end: D(2026, 4, 14, 11), originalStart: D(2026, 4, 14) };
  const f = seriesRepeat(s, ev, D(2026, 4, 15), false);
  const t = R.shiftSeriesTimes(s, ev, D(2026, 4, 15), D(2026, 4, 15, 11));
  const saved = R.moveRecurrence(s.recurrence, s.start, t.start, false, 'Europe/Brussels');
  assert.equal(saved[0], `RRULE:FREQ=MONTHLY;BYDAY=${Math.ceil(f.start.getDate() / 7)}WE`);
});
test('all: monthly on the 30th, 30 April dragged to 1 May', () => {
  const got = move(S(['RRULE:FREQ=MONTHLY'], D(2026, 1, 30)), D(2026, 4, 30), 1);
  assert.ok(got.includes('2026-05-01'), got.slice(0, 8).join(' '));
});
test('skipped occurrence stays away when second Tuesday goes to Wednesday', () => {
  const s = R.withSkipped(S(['RRULE:FREQ=MONTHLY;BYDAY=2TU'], D(2026, 11, 10)), [D(2027, 9, 14)]);
  const before = expand(s.recurrence, s.start, D(2027, 12, 31));
  const got = move(s, D(2026, 11, 10), 1);
  assert.equal(before.filter((d) => d.startsWith('2027-09')).length, 0);
  assert.deepEqual(got.filter((d) => d.startsWith('2027-09')), []);
});
test('UNTIL: second Wednesday to Tuesday keeps as many', () => {
  const s = S(['RRULE:FREQ=MONTHLY;BYDAY=2WE;UNTIL=20270908T080000Z'], D(2026, 11, 11));
  const b = expand(s.recurrence, s.start, D(2027, 12, 31));
  const got = move(s, D(2026, 11, 11), -1);
  assert.equal(got.length, b.length, `${b.at(-1)} -> ${got.at(-1)}`);
});
test('RDATE after the split is only in one series', () => {
  const s = S(['RRULE:FREQ=WEEKLY;BYDAY=MO', 'RDATE:20261211T090000Z'], D(2026, 11, 2));
  const old = R.endSeriesBefore(s.recurrence, D(2026, 11, 30), false);
  const next = R.splitRecurrence(s, D(2026, 11, 30));
  assert.ok(!(old.some((l) => l.includes('20261211')) && next.some((l) => l.includes('20261211'))), JSON.stringify({ old, next }));
});
// Property: splitting without moving keeps every day exactly once.
test('split property', () => {
  const rules = ['FREQ=DAILY', 'FREQ=DAILY;INTERVAL=3', 'FREQ=WEEKLY;BYDAY=MO,TH', 'FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH', 'FREQ=WEEKLY;INTERVAL=3;BYDAY=MO,WE,SU', 'FREQ=MONTHLY', 'FREQ=MONTHLY;BYDAY=1MO', 'FREQ=MONTHLY;BYDAY=-1MO', 'FREQ=MONTHLY;INTERVAL=2;BYDAY=1MO'];
  for (const r of rules) for (const e of ['', ';COUNT=14', ';UNTIL=20270405T215959Z']) {
    const start = r.includes('-1MO') ? D(2026, 11, 30) : D(2026, 11, 2);
    const s = S([`RRULE:${r}${e}`], start);
    const all = expand(s.recurrence, start, D(2027, 12, 31));
    for (let i = 1; i < Math.min(all.length, 14); i += 1) for (const skip of [null, i + 1]) {
      const [y, m, d] = all[i].split('-').map(Number); const at = D(y, m, d);
      const dts = all.map((x) => D(...x.split('-').map(Number)));
      const q = skip && dts[skip] ? R.withSkipped(s, [dts[skip]]) : s;
      const inst = /COUNT/.test(e) ? { list: dts.map((o) => ({ originalStart: o })), complete: true } : null;
      const a = expand(R.endSeriesBefore(s.recurrence, at, false), start, D(2027, 12, 31));
      const b = expand(R.splitRecurrence(q, at, inst), at, D(2027, 12, 31));
      const want = all.filter((_, k) => !(q !== s && k === skip));
      assert.deepEqual([...a, ...b], want, `${r}${e} @${all[i]} skip ${skip}`);
    }
  }
});
// Property: moving all by k days, weekly/daily.
test('move property weekly interval 1, daily', () => {
  for (const r of ['FREQ=DAILY;INTERVAL=2', 'FREQ=WEEKLY;BYDAY=MO', 'FREQ=WEEKLY;INTERVAL=2;BYDAY=MO', 'FREQ=WEEKLY;BYDAY=MO,TH'])
    for (const e of ['', ';COUNT=9', ';UNTIL=20270405T215959Z']) for (let k = -6; k <= 6; k += 1) for (const i of [0, 3, 8]) {
      const s0 = S([`RRULE:${r}${e}`], D(2026, 11, 2)); const all = expand(s0.recurrence, s0.start, D(2027, 6, 1)); if (!all[i]) continue;
      const s = R.withSkipped(s0, [D(...all[5].split('-').map(Number))]);
      const want = expand(s.recurrence, s.start, D(2027, 6, 1)).map((x) => { const [y, m, d] = x.split('-').map(Number); return fmt(D(y, m, d + k)); }).filter((x) => x < '2027-05-15');
      const got = move(s, D(...all[i].split('-').map(Number)), k).filter((x) => x < '2027-05-15');
      assert.deepEqual(got, want, `${r}${e} by ${k} from ${all[i]}`);
    }
});
test('a monthly series dragged over the end of a month goes to the last day of that month', () => {
  const got = move(S(['RRULE:FREQ=MONTHLY'], D(2026, 1, 1)), D(2026, 5, 1), -1);
  assert.ok(got.includes('2026-04-30'), got.slice(0, 5).join(' '));
});
test('a left out day that has no place under the new rule goes, without leaving an empty line', () => {
  const lines = ['RRULE:FREQ=MONTHLY', 'EXDATE:20270215T090000Z'];
  assert.deepEqual(R.moveRecurrence(lines, D(2026, 12, 15), D(2026, 12, 31), false, 'Europe/Brussels').filter((l) => !/^RRULE/.test(l)), []);
});

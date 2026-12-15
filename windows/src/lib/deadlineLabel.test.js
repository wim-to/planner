import test from 'node:test';
import assert from 'node:assert/strict';
import { deadlineLabel, deadlineText } from './deadlineLabel.js';

const now = new Date(2026, 11, 12, 9, 30);
const t = (k, v) => (v ? `${k}:${v.n}` : k);
const fd = (d) => `${d.getDate()}/${d.getMonth() + 1}`;
const ft = (d) => `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`;

test('no deadline gives no label', () => {
  assert.equal(deadlineLabel(null, now), null);
  assert.equal(deadlineLabel('', now), null);
});

test('three steps: late, soon (today and tomorrow), later', () => {
  assert.equal(deadlineLabel('2026-12-08', now).urgency, 'late');
  assert.equal(deadlineLabel('2026-12-08', now).days, 4);
  assert.equal(deadlineLabel('2026-12-12', now).kind, 'today');
  assert.equal(deadlineLabel('2026-12-12', now).urgency, 'soon');
  assert.equal(deadlineLabel('2026-12-13', now).kind, 'tomorrow');
  assert.equal(deadlineLabel('2026-12-14', now).urgency, 'later');
  assert.equal(deadlineLabel('2026-12-18', now).days, 6);
});

test('a deadline with a time is late once the time has passed, the same day too', () => {
  const later = new Date(2026, 11, 12, 17, 0).toISOString();
  const earlier = new Date(2026, 11, 12, 8, 0).toISOString();
  assert.equal(deadlineLabel(later, now).kind, 'today');
  const l = deadlineLabel(earlier, now);
  assert.equal(l.kind, 'late');
  assert.equal(l.days, 0);
});

test('words say the same as the colour', () => {
  assert.equal(deadlineText(deadlineLabel('2026-12-08', now), t, fd, ft), 'deadline.lateDays:4');
  assert.equal(deadlineText(deadlineLabel('2026-12-11', now), t, fd, ft), 'deadline.lateOne');
  assert.equal(deadlineText(deadlineLabel('2026-12-13', now), t, fd, ft), 'deadline.tomorrowRow');
  assert.equal(deadlineText(deadlineLabel(new Date(2026, 11, 12, 17, 0).toISOString(), now), t, fd, ft), 'deadline.todayRow, 17:00');
  assert.equal(deadlineText(deadlineLabel('2026-12-18', now), t, fd, ft), '18/12');
  assert.equal(deadlineText(deadlineLabel('2026-12-18', now), t, fd, ft, true), 'deadline.leftDays:6');
  assert.equal(deadlineText(deadlineLabel(new Date(2026, 11, 12, 8, 0).toISOString(), now), t, fd, ft), 'deadline.todayRow, 8:00');
});

test('rows and chips write today and tomorrow in lowercase; the long form keeps the capital', () => {
  const lower = (k) => ({ 'deadline.todayRow': 'vandaag', 'deadline.tomorrowRow': 'morgen', 'deadline.today': 'Vandaag', 'deadline.tomorrow': 'Morgen' })[k];
  assert.equal(deadlineText(deadlineLabel('2026-12-12', now), lower, fd, ft), 'vandaag');
  assert.equal(deadlineText(deadlineLabel('2026-12-13', now), lower, fd, ft), 'morgen');
  assert.equal(deadlineText(deadlineLabel('2026-12-12', now), lower, fd, ft, true), 'Vandaag');
  assert.equal(deadlineText(deadlineLabel('2026-12-13', now), lower, fd, ft, true), 'Morgen');
});

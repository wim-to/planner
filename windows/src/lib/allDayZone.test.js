import { test } from 'node:test';
import assert from 'node:assert/strict';
import { followZone } from './allDayZone.js';
import { fromGoogle } from './google.js';
import { ymd } from './dates.js';

// The computer's zone is set per test (Node follows TZ when it changes).
const inZone = (zone, fn) => {
  const was = process.env.TZ;
  process.env.TZ = zone;
  try {
    return fn();
  } finally {
    if (was === undefined) delete process.env.TZ;
    else process.env.TZ = was;
  }
};

const holiday = { id: 'h', summary: 'Holiday', start: { date: '2026-12-24' }, end: { date: '2026-12-27' } };
const meeting = { id: 'm', summary: 'Meeting', start: { dateTime: '2026-12-24T14:00:00+01:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-12-24T15:00:00+01:00' } };

test('an all-day event loaded in Brussels keeps its dates in New York and Tokyo', () => {
  const loaded = inZone('Europe/Brussels', () => [fromGoogle(holiday, 'cal'), fromGoogle(meeting, 'cal')]);
  for (const zone of ['America/New_York', 'Asia/Tokyo']) {
    inZone(zone, () => {
      // Without following the zone it would start on the 23rd in New York.
      if (zone === 'America/New_York') assert.equal(ymd(loaded[0].start), '2026-12-23');
      const moved = followZone(loaded, 'Europe/Brussels', zone);
      assert.equal(ymd(moved[0].start), '2026-12-24');
      assert.equal(ymd(moved[0].end), '2026-12-27');
      assert.equal(moved[0].start.getHours(), 0);
      assert.deepEqual(moved[0], fromGoogle(holiday, 'cal'));
      // The timed event is the same moment, shown in the new zone.
      assert.equal(moved[1], loaded[1]);
    });
  }
  inZone('America/New_York', () => assert.equal(loaded[1].start.getHours(), 8));
});

test('there and back again ends where it started', () => {
  const loaded = inZone('Europe/Brussels', () => [fromGoogle(holiday, 'cal')]);
  const there = inZone('Asia/Tokyo', () => followZone(loaded, 'Europe/Brussels', 'Asia/Tokyo'));
  const back = inZone('Europe/Brussels', () => followZone(there, 'Asia/Tokyo', 'Europe/Brussels'));
  assert.deepEqual(back, loaded);
});

test('nothing moves in the same zone, without all-day events or from an unknown zone', () => {
  const list = inZone('Europe/Brussels', () => [fromGoogle(holiday, 'cal'), fromGoogle(meeting, 'cal')]);
  assert.equal(followZone(list, 'Europe/Brussels', 'Europe/Brussels'), list);
  assert.equal(followZone([list[1]], 'Europe/Brussels', 'Asia/Tokyo').length, 1);
  assert.equal(followZone(list, null, 'Asia/Tokyo'), list);
  assert.equal(followZone(list, 'Mars/Olympus', 'Asia/Tokyo'), list);
});

test('an all-day event on the night the clocks change stays one day', () => {
  const day = { id: 'd', start: { date: '2026-03-29' }, end: { date: '2026-03-30' } };
  const loaded = inZone('America/New_York', () => [fromGoogle(day, 'cal')]);
  inZone('Europe/Brussels', () => {
    const [moved] = followZone(loaded, 'America/New_York', 'Europe/Brussels');
    assert.equal(ymd(moved.start), '2026-03-29');
    assert.equal(ymd(moved.end), '2026-03-30');
    assert.equal(moved.end - moved.start, 23 * 3600000);
  });
});

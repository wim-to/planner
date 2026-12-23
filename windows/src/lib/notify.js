// Notifications (spec section 6, "Meldingen"): what to show when, computed from the cached data.
// Settings key `notify` in the synced settings.

import { addDays, dayStart, isDateOnly, parseAny, ymd } from './dates.js';
import { carriesOver, isSlot, taskTimes } from './planning.js';

export const LEADS = [0, 5, 10, 15, 30, 60, 1440];
export const LONG_RUNNING = [0, 4, 8, 10];
/** Days before a birthday to notify (0 = on the day). */
export const BIRTHDAY_DAYS = [0, 1, 2, 7];
/** At most this many birthday notifications. */
export const BIRTHDAY_MAX = 5;
export const defaultBirthdayAlert = () => ({ days: 0, time: '09:00' });
const MIN = 60000;

export function defaultNotify() {
  return { birthdays: true, birthdayAlerts: [defaultBirthdayAlert()], events: true, taskPlanning: true, taskDeadline: true, lead: 15, allDayTime: '09:00', longRunningHours: 8, routines: true, routineSupply: true, routinesMuted: [] };
}

const isTime = (v) => typeof v === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(v);

/**
 * The birthday notifications `[{days, time}]`: valid ones, each once, at most BIRTHDAY_MAX, in
 * the user's order; none valid gives the default one.
 */
export function birthdayAlerts(list) {
  const seen = new Set();
  const out = [];
  for (const a of Array.isArray(list) ? list : []) {
    if (!a || !BIRTHDAY_DAYS.includes(a.days) || !isTime(a.time)) continue;
    const key = `${a.days}@${a.time}`;
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ days: a.days, time: a.time });
  }
  return out.length ? out.slice(0, BIRTHDAY_MAX) : [defaultBirthdayAlert()];
}

/** The notification "Melding toevoegen" adds: the first lead not used yet, at the time of the last one. */
export function nextBirthdayAlert(list) {
  const time = list.length ? list[list.length - 1].time : '09:00';
  const days = BIRTHDAY_DAYS.find((d) => !list.some((a) => a.days === d && a.time === time));
  return { days: days ?? 0, time };
}

export function normalizeNotify(n) {
  const d = defaultNotify();
  const x = n && typeof n === 'object' ? n : {};
  return {
    ...x,
    birthdays: x.birthdays !== false,
    birthdayAlerts: birthdayAlerts(x.birthdayAlerts),
    events: x.events !== false,
    taskPlanning: x.taskPlanning !== false,
    taskDeadline: x.taskDeadline !== false,
    lead: LEADS.includes(x.lead) ? x.lead : d.lead,
    allDayTime: isTime(x.allDayTime) ? x.allDayTime : d.allDayTime,
    longRunningHours: LONG_RUNNING.includes(x.longRunningHours) ? x.longRunningHours : d.longRunningHours,
    routines: x.routines !== false,
    routineSupply: x.routineSupply !== false,
    routinesMuted: [...new Set((Array.isArray(x.routinesMuted) ? x.routinesMuted : []).filter((c) => typeof c === 'string'))],
  };
}

/**
 * A routine reminder ({routine, supply}) under Settings › Notifications › Routines (synced): all of
 * them, the low supply, a category (`routinesMuted`, '' for routines without one). Android: Reminders.routines.
 */
export function routineNotifyOn(notify, r) {
  const n = normalizeNotify(notify);
  return n.routines && !n.routinesMuted.includes(r.routine?.category || '') && (!r.supply || n.routineSupply);
}

const TASK_KINDS = ['planning', 'overdue', 'deadline'];

/**
 * Reminders of the same moment as one notification (Wim, 2026-12-14): tasks of the same project
 * (planning, overdue and deadline) and routines of the same category (also all without one). A
 * count routine's and a low supply's reminder stay apart, as do events, birthdays and timers. The
 * combined item: {id: 'grp:<t|r>:<at>:<group>', kind: 'tasks' | 'routines', title: the project's name
 * (`projectName`) or the category, parts}. The same rules as Android's Reminders.combine.
 */
export function combineSchedule(items, projectName = () => '') {
  const family = (it) => {
    if (TASK_KINDS.includes(it.kind) && it.group) return 't';
    if (it.kind === 'routine') return 'r';
    return null;
  };
  const keyOf = (it) => {
    const f = family(it);
    return f ? `${f}\u0000${it.at}\u0000${it.group || ''}` : null;
  };
  const groups = new Map();
  for (const it of items) {
    const k = keyOf(it);
    if (k) groups.set(k, [...(groups.get(k) || []), it]);
  }
  const out = [];
  const done = new Set();
  for (const it of items) {
    const k = keyOf(it);
    const parts = k ? groups.get(k) : null;
    if (!parts || parts.length < 2) {
      out.push(it);
      continue;
    }
    if (done.has(k)) continue;
    done.add(k);
    const tasks = family(it) === 't';
    const group = it.group || '';
    out.push({
      id: `grp:${tasks ? 't' : 'r'}:${it.at}:${group}`,
      at: it.at,
      kind: tasks ? 'tasks' : 'routines',
      title: tasks ? projectName(group) || '' : group,
      group,
      when: Math.min(...parts.map((p) => p.when ?? p.at)),
      parts,
      target: { type: 'main', main: tasks ? 'tasks' : 'routines' },
    });
  }
  return out;
}

/**
 * Whether an event's reminders can come at all: its calendar is on in Settings, or it is a project's
 * time slot (a slot calendar is part of Planner even when switched off there, and Meldingen lists
 * it). Android: Reminders.build's `visible`.
 */
export function remindsFromCalendar(settings, ev) {
  return settings?.cal?.[ev.calId]?.on !== false || isSlot(ev, settings?.projects);
}

/** Popup reminder minutes of an event: its own overrides, or its calendar's defaults. */
export function eventReminderMinutes(ev, calendarDefaults = []) {
  const r = ev.reminders || { useDefault: true };
  const list = r.useDefault ? calendarDefaults : r.overrides || [];
  return [...new Set(list.filter((x) => x && x.method === 'popup' && Number.isFinite(x.minutes)).map((x) => x.minutes))];
}

/** The moment to notify for a date-only value (a local day), with the lead (1 dag = day before). */
export function allDayMoment(day, allDayTime, lead) {
  const [h, m] = allDayTime.split(':').map(Number);
  const base = lead >= 1440 ? addDays(dayStart(day), -1) : dayStart(day);
  return new Date(base.getFullYear(), base.getMonth(), base.getDate(), h, m);
}

/**
 * When to notify for a birthday (a local day): the reminders set on it in Google when it has any,
 * else Planner's own setting (Google does not share its birthday notification setting).
 */
export function birthdayMoments(ev, n) {
  const own = eventReminderMinutes(ev);
  if (own.length) return own.map((minutes) => ({ minutes, at: new Date(ev.start.getTime() - minutes * MIN) }));
  return n.birthdayAlerts.map(({ days, time }) => {
    const [h, m] = time.split(':').map(Number);
    const day = addDays(dayStart(ev.start), -days);
    return { minutes: `b${days}@${time}`, at: new Date(day.getFullYear(), day.getMonth(), day.getDate(), h, m) };
  });
}

/**
 * What a reminder's notification says under its title, as on the phone (Notifications.reminderText,
 * Wim 2026-12-17: the same words on the phone, the watch and the PC): an event's or a planning's
 * time alone ("Hele dag" for a whole day), "Deadline 14:00" (a whole-day deadline with its day),
 * "Gepland op do 17 dec", "Routine om 08:00", "Nog 2 te gaan", "Bijna op: nog 5 pillen", a long
 * timer's hours and a birthday's day. [time] and [date] are the moment written in the user's format;
 * [birthday] the birthday's words. Combined reminders are written by the caller.
 */
export function notificationBody(item, { t, time, date, birthday }) {
  switch (item.kind) {
    case 'event':
    case 'planning':
      return item.allDay ? t('event.allDay') : time;
    case 'deadline':
      return t('notifyMsg.deadline', { time: item.allDay ? date : time });
    case 'overdue':
      return t('notifyMsg.overdue', { date });
    case 'routine':
      return t('notifyMsg.routine', { time });
    case 'routineCount':
      return t('notifyMsg.routineCount', { n: item.left });
    case 'routineSupply':
      return t('notifyMsg.routineSupply', { n: item.left });
    case 'longRunning':
      return t('notifyMsg.longRunning', { n: item.hours });
    case 'birthday':
      return birthday;
    default:
      return time;
  }
}

/** Whole days from `now`'s day to `day` (a birthday's day), for the notification's text. */
export function daysUntil(day, now) {
  return Math.round((dayStart(day).getTime() - dayStart(now).getTime()) / 86400000);
}

/**
 * Every notification due in [now, now + horizonMs): [{id, at, kind, title, when, target}].
 * `isVisible(calId, ev)`: whether the event's calendar is part of Planner (on in Settings, or the
 * event is a project's time slot: Android Reminders.build).
 * kind: 'event' | 'birthday' | 'planning' | 'overdue' | 'deadline' | 'longRunning'. target: {type, ...} for the panel.
 * An open task whose planning ended before a day is notified again on that day, at the all-day
 * time, as 'overdue' (issue #216): every day until it is ticked off or planned again. Only a task
 * without a deadline (`carriesOver`, Wim 2026-12-12): one with a deadline has its deadline notice.
 */
export function buildSchedule({ events = [], tasks = [], entries = [], calendars = [], isVisible = () => true, calNotify = () => true, projectNotify = () => true, notify, now, horizonMs = 24 * 3600000, fired = null, since = -Infinity, gap = null }) {
  const n = normalizeNotify(notify);
  const end = now + horizonMs;
  const out = [];
  // A reminder whose moment passed while Planner was closed or the PC slept, for something that is
  // still ahead: it comes now instead of never, once ([fired]: the ids shown lately; null the very
  // first time, then nothing comes late). Per item only the latest passed one, and not when that one showed. Only
  // reminders from [since] on ([firedSince]): what showed before this device kept track is unknown. The same rule as Android's Reminders.build.
  // One about a whole day ([until]: when that day is over) is still about something then, but only
  // comes late when this device was really off at its moment ([gap], [markRun]): a task planned for
  // today this afternoon doesn't remind at once.
  const late = new Map();
  const wasOff = (t, until) => until > now && !!gap && t >= gap.from && t <= gap.to && now <= gap.to + GAP_LATE_MS;
  const add = ({ until = 0, ...item }) => {
    const t = item.at.getTime();
    if (t >= now && t < end) out.push({ ...item, at: t });
    else if (fired && t < now && t >= now - LATE_LOOKBACK_MS && t >= since && (item.when > now || wasOff(t, until))) {
      const key = JSON.stringify(item.target);
      if (!late.has(key) || late.get(key).at < t) late.set(key, { item, at: t, until });
    }
  };
  if (n.events) {
    const defaults = Object.fromEntries(calendars.map((c) => [c.id, c.defaultReminders || []]));
    for (const ev of events) {
      if (ev.eventType === 'birthday' || ev.eventType === 'workingLocation' || !isVisible(ev.calId, ev) || !calNotify(ev.calId) || ev.status === 'cancelled' || ev.selfDeclined) continue;
      for (const minutes of eventReminderMinutes(ev, defaults[ev.calId])) {
        add({ id: `ev:${ev.calId}:${ev.id}:${minutes}`, at: new Date(ev.start.getTime() - minutes * MIN), kind: 'event', title: ev.title, when: ev.start.getTime(), allDay: ev.allDay, over: ev.allDay ? 0 : ev.end?.getTime() || 0, until: ev.allDay ? dayAfter(ev.start) : 0, target: { type: 'event', calId: ev.calId, id: ev.id } });
      }
    }
  }
  if (n.birthdays) {
    for (const ev of events) {
      // Birthdays follow their own switch only, not a calendar's (Wim, 2026-12-18: Verjaardagen under Afspraken).
      if (ev.eventType !== 'birthday' || !isVisible(ev.calId, ev) || ev.status === 'cancelled') continue;
      for (const { minutes, at } of birthdayMoments(ev, n)) {
        add({ id: `ev:${ev.calId}:${ev.id}:${minutes}`, at, kind: 'birthday', title: ev.title, when: ev.start.getTime(), allDay: true, until: dayAfter(ev.start), target: { type: 'event', calId: ev.calId, id: ev.id } });
      }
    }
  }
  for (const task of tasks) {
    if (task.done || !projectNotify(task.projectId)) continue;
    if (n.taskPlanning && task.ps) {
      const tt = taskTimes(task);
      if (tt) add({ id: `plan:${task.key}:${task.ps}`, at: tt.allDay ? allDayMoment(tt.start, n.allDayTime, n.lead) : new Date(tt.start.getTime() - n.lead * MIN), kind: 'planning', title: task.title, when: tt.start.getTime(), allDay: tt.allDay, over: tt.allDay ? 0 : tt.end?.getTime() || 0, until: tt.allDay ? dayAfter(tt.start) : 0, group: task.projectId, target: { type: 'task', key: task.key } });
      if (tt) {
        for (let day = dayStart(new Date(now)); day.getTime() < end; day = addDays(day, 1)) {
          if (carriesOver(task, day)) add({ id: `late:${task.key}:${task.ps}:${ymd(day)}`, at: allDayMoment(day, n.allDayTime, 0), kind: 'overdue', title: task.title, when: tt.start.getTime(), allDay: tt.allDay, until: dayAfter(day), group: task.projectId, target: { type: 'task', key: task.key } });
        }
      }
    }
    if (n.taskDeadline && task.deadline) {
      const d = parseAny(task.deadline);
      if (d && !Number.isNaN(d.getTime())) {
        const allDay = isDateOnly(task.deadline);
        add({ id: `due:${task.key}:${task.deadline}`, at: allDay ? allDayMoment(d, n.allDayTime, n.lead) : new Date(d.getTime() - n.lead * MIN), kind: 'deadline', title: task.title, when: d.getTime(), allDay, until: allDay ? dayAfter(d) : 0, group: task.projectId, target: { type: 'task', key: task.key } });
      }
    }
  }
  if (n.longRunningHours) {
    for (const e of entries) {
      if (e.running && e.start) add({ id: `long:${e.id}`, at: new Date(e.start.getTime() + n.longRunningHours * 3600000), kind: 'longRunning', title: e.description, hours: n.longRunningHours, target: { type: 'time', id: e.id } });
    }
  }
  // Only where nothing for the same item is still to come.
  const coming = out.map((x) => ({ key: JSON.stringify(x.target), at: x.at }));
  for (const [key, { item, until }] of late) {
    // Tomorrow's notice of an overdue task doesn't stand for today's.
    const ahead = coming.some((x) => x.key === key && (item.when > now || x.at < until));
    if (!ahead && !fired.has(item.id)) out.push({ ...item, at: now + LATE_DELAY_MS });
  }
  return out.sort((a, b) => a.at - b.at);
}

/**
 * How far back a missed reminder is looked for: well inside [FIRED_KEEP_MS], else a reminder set
 * days ahead (a birthday a week before) came again once its shown id was forgotten.
 */
export const LATE_LOOKBACK_MS = 86400000;

/** A late reminder comes a moment after it is found, not in the same instant as the load. */
export const LATE_DELAY_MS = 2000;

/** Longer without a schedule than this and the device was off or asleep; out of sight it plans every five minutes. */
export const GAP_MS = 20 * 60000;

/** How long after the device came back a whole day's reminder may still come late: time for the loads. */
export const GAP_LATE_MS = 10 * 60000;

/**
 * Notes that the reminders were planned at [now], and since when this device had not done so:
 * `{at, from, to}`, `from` and `to` the last time it was off or asleep ([buildSchedule]'s gap).
 */
export function markRun(kept, now) {
  const last = kept && typeof kept === 'object' ? kept : {};
  if (typeof last.at === 'number' && now - last.at > GAP_MS) return { at: now, from: last.at, to: now };
  return typeof last.to === 'number' ? { at: now, from: last.from, to: last.to } : { at: now };
}

const dayAfter = (d) => addDays(dayStart(d), 1).getTime();

/** How long a shown reminder's id is remembered ([buildSchedule]'s `fired`). */
export const FIRED_KEEP_MS = 3 * 86400000;

/** The key in what [markFired] keeps that holds when this device started keeping it ([startFired]). */
const FIRED_SINCE = '@since';

/** The ids of the reminders shown lately, from what [markFired] kept; null when nothing was kept yet. */
export function firedIds(kept) {
  return kept && typeof kept === 'object' ? new Set(Object.keys(kept).filter((k) => k !== FIRED_SINCE)) : null;
}

/**
 * What to keep the very first time ([kept] null, a new device or the first start of a version that
 * keeps them): nothing shown yet, from [now] on. Reminders that passed before are not known to have
 * shown or not, so they never come late ([firedSince]); a later start sees the ones shown since.
 */
export function startFired(kept, now) {
  return kept && typeof kept === 'object' ? kept : { [FIRED_SINCE]: now };
}

/** From when on [kept] knows what showed: a passed reminder before that never comes late. */
export function firedSince(kept) {
  const at = kept && typeof kept === 'object' ? kept[FIRED_SINCE] : undefined;
  return typeof at === 'number' ? at : -Infinity;
}

/** Notes that the reminders [ids] showed at [now]; ids older than [FIRED_KEEP_MS] are dropped. */
export function markFired(kept, ids, now) {
  const out = {};
  for (const [id, at] of Object.entries(kept && typeof kept === 'object' ? kept : {})) if (typeof at === 'number' && now - at < FIRED_KEEP_MS) out[id] = at;
  for (const id of ids) out[id] = now;
  return out;
}

/** How far back a routine's missed reminder is looked for (the moment turns missed after an hour). */
export const LATE_ROUTINE_MS = 6 * 3600000;

/** The moment a routine reminder's id is about ("rt:<key>:<day>:<HH>:<MM>"), without its repeat number. */
function routineMomentOf(id) {
  const p = String(id).split(':');
  if (p.length !== 6 || p[0] !== 'rt' || !/^\d+$/.test(p[5])) return null;
  return p.slice(0, 5).join(':');
}

/**
 * Routine reminders ([past], from [LATE_ROUTINE_MS] ago) whose time passed before [now] while the
 * PC slept or Planner was closed: one per moment (the latest), only where nothing of that moment
 * showed ([fired]; null the very first time: nothing) or is still to come ([coming]), and only while
 * the moment is still open ([open]), and from [since] on ([firedSince]). They come a moment after
 * [now]. Low supply and count reminders don't come late. The same rule as Android's NotifyRestore.lateRoutines.
 */
export function lateRoutines(past, coming, fired, now, open, since = -Infinity) {
  if (!fired) return [];
  const shown = new Set([...fired].map(routineMomentOf).filter(Boolean));
  const ahead = new Set(coming.flatMap((c) => (c.parts || [c]).map((p) => routineMomentOf(p.id))).filter(Boolean));
  const latest = new Map();
  for (const r of past) {
    const m = routineMomentOf(r.id);
    if (!m || r.at >= now || r.at < since || shown.has(m) || ahead.has(m)) continue;
    if (!latest.has(m) || latest.get(m).at < r.at) latest.set(m, r);
  }
  return [...latest.values()].filter(open).map((r) => ({ ...r, at: now + LATE_DELAY_MS })).sort((a, b) => (a.id < b.id ? -1 : 1));
}

/** The ids a shown notification stands for: its own, and those of its parts when it is combined. */
export function shownIds(item) {
  return [item.id, ...(item.parts || []).map((p) => p.id)];
}

/**
 * The routine moment 'rt:<key>:<day>:<time>' a reminder id is about when it is one of "Blijven
 * herinneren"'s reminders ('rt:<key>:<day>:<time>:<n>', n counting the repeats); null for any other
 * (a count routine's ':c', a low supply's ':s', tasks, events). Android: ReminderRules.routineMoment.
 */
export function routineMoment(id) {
  const p = String(id).split(':');
  if (p.length !== 6 || p[0] !== 'rt' || !/^\d+$/.test(p[5])) return null;
  return p.slice(0, 5).join(':');
}

/** The reminder ids a notification for `item` is about: a combined one's parts, else its own. */
export function notificationParts(item) {
  return item.parts ? item.parts.map((p) => p.id) : [item.id];
}

/**
 * The shown notifications (`shown`: Map of notification id → its reminder ids) that a new one for
 * `parts` takes the place of: "Blijven herinneren" reminds again every 30 minutes and the earlier
 * notification then goes (Wim, 2026-12-14). Only one whose every routine moment is in `parts`; one
 * that also reminds of something else stays. Android: ReminderRules.replaces.
 */
export function replacedNotifications(shown, id, parts) {
  const news = new Set(parts.map(routineMoment).filter(Boolean));
  if (!news.size) return [];
  const out = [];
  for (const [other, old] of shown) {
    if (other === id || !old.length) continue;
    const olds = old.map(routineMoment);
    if (olds.every((m) => m && news.has(m))) out.push(other);
  }
  return out;
}

/** How many shown notifications keep what a click on them opens. */
export const CLICK_TARGETS_KEPT = 50;

/** Notes what a click on notification `id` opens; only the newest [CLICK_TARGETS_KEPT] are kept. */
export function rememberTarget(targets, id, target, keep = CLICK_TARGETS_KEPT) {
  targets.delete(id);
  targets.set(id, target);
  while (targets.size > keep) targets.delete(targets.keys().next().value);
  return targets;
}

/** A clock that skipped this long: the PC slept. A hidden tab's timers run only about once a minute, which is no sleep. */
export const SLEPT_MS = 5 * 60000;

/** Longer than the load after a sleep takes. */
const LOAD_MS = 2 * 60000;

/**
 * Whether a reminder whose moment the PC slept through is left out when its timer fires at last: a
 * meeting or a task's planned hours ([over], when they end) that are over, or that still lie ahead
 * by more than a load takes: those come after the load ([buildSchedule]'s late ones), so a moved
 * meeting doesn't show its old time. Everything else (a whole day, a deadline, a routine, a long timer)
 * shows: nothing brings it back. A combined one is only left out when all its parts are.
 */
export function sleptThrough(item, now) {
  if (now - item.at <= SLEPT_MS) return false;
  if (item.parts) return item.parts.every((p) => sleptThrough({ ...p, at: item.at }, now));
  return !!item.over && (item.over <= now || item.when - now > LOAD_MS);
}

/**
 * Keeps one timer per scheduled notification; call with each new schedule. `show(item)` fires.
 * Items already shown (by id) are not shown again.
 */
export function createNotifier({ show, setTimer = setTimeout, clearTimer = clearTimeout, now = () => Date.now() }) {
  // id → { h: the timer, at, sig: what it would say }.
  const timers = new Map();
  // id → the time it showed for.
  const shown = new Map();
  // What the notification says and opens: a timer set for an older version is set again.
  const sigOf = (item) => JSON.stringify([item.title, item.when, item.over, item.allDay, item.kind, item.left, item.hours, item.target, (item.parts || []).map((p) => [p.id, p.title])]);
  return {
    update(schedule) {
      const ids = new Set(schedule.map((s) => s.id));
      for (const [id, t] of timers) {
        if (!ids.has(id)) {
          clearTimer(t.h);
          timers.delete(id);
        }
      }
      // The schedule only holds what is still to come: once a shown item has left it, it can't
      // come back, so it needn't be remembered (else every notification stayed in memory).
      for (const id of shown.keys()) if (!ids.has(id)) shown.delete(id);
      for (const item of schedule) {
        const sig = sigOf(item);
        const old = timers.get(item.id);
        if (old && old.at === item.at && old.sig === sig) continue;
        // A moved event or task keeps its id: the reminder follows it to its new time (and says
        // the new time), and comes again when it was moved after it showed.
        if (old) clearTimer(old.h);
        if (!old && shown.get(item.id) === item.at) continue;
        timers.set(item.id, {
          at: item.at,
          sig,
          h: setTimer(() => {
            timers.delete(item.id);
            if (sleptThrough(item, now())) return;
            shown.set(item.id, item.at);
            show(item);
          }, Math.max(0, item.at - now())),
        });
      }
    },
    clear() {
      for (const t of timers.values()) clearTimer(t.h);
      timers.clear();
      shown.clear();
    },
    pending: () => [...timers.keys()],
  };
}

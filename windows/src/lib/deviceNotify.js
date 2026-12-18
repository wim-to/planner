// Notifications per device (Wim, 2026-12-18): which notifications come on this device is kept on the
// device (the PC app and the website each have their own; a phone's watch follows its phone). When
// and how they come (Vooraf, Hele dag, the birthday times, the long-running timer's hours) stays in
// the synced `notify`. A device without its own choice yet starts from the synced switches, so
// nothing changes until something is switched on this device. Android: DeviceNotify.kt.

import { normalizeNotify } from './notify.js';
import { taskSourceKey } from './drawerFilter.js';

const ids = (x) => [...new Set((Array.isArray(x) ? x : []).filter((v) => typeof v === 'string'))];
const KINDS = ['events', 'birthdays', 'tasks', 'taskPlanning', 'taskDeadline', 'routines', 'routineSupply', 'longRunning'];

/**
 * The device's choice: {events, birthdays, tasks, taskPlanning, taskDeadline, routines,
 * routineSupply, longRunning, offCals, offProjects, offSources, offCats}. offSources holds task
 * source keys (lib/drawerFilter.js taskSourceKey), offCats routine category names ('' = none).
 */
export function normalizeDeviceNotify(d) {
  const x = d && typeof d === 'object' ? d : {};
  const out = {};
  for (const k of KINDS) out[k] = x[k] !== false;
  out.offCals = ids(x.offCals);
  out.offProjects = ids(x.offProjects);
  out.offSources = ids(x.offSources);
  out.offCats = ids(x.offCats);
  return out;
}

/** What a device without its own choice starts from: the synced switches (spec section 3). */
export function seedDeviceNotify(settings) {
  const n = normalizeNotify(settings?.notify);
  const projects = settings?.projects || [];
  return normalizeDeviceNotify({
    events: n.events,
    birthdays: n.birthdays,
    tasks: true,
    taskPlanning: n.taskPlanning,
    taskDeadline: n.taskDeadline,
    routines: n.routines,
    routineSupply: n.routineSupply,
    longRunning: n.longRunningHours > 0,
    offCals: Object.entries(settings?.cal || {}).filter(([, v]) => v && v.notify === false).map(([id]) => id),
    offProjects: projects.filter((p) => p.notify === false).map((p) => p.id),
    offSources: projects.flatMap((p) => (p.sources || []).filter((s) => s && s.notify === false).map(taskSourceKey)),
    offCats: n.routinesMuted,
  });
}

/** This device's choice: its own once set (`device`, null before), else the synced switches. */
export const deviceNotifyOf = (device, settings) => (device ? normalizeDeviceNotify(device) : seedDeviceNotify(settings));

/**
 * The `notify` the reminders are built from on this device: the synced times with this device's
 * switches. Afspraken en projecttijd covers the birthdays and Taken both its kinds.
 */
export function effectiveNotify(settings, d) {
  const n = normalizeNotify(settings?.notify);
  return {
    ...n,
    events: d.events,
    birthdays: d.events && d.birthdays,
    taskPlanning: d.tasks && d.taskPlanning,
    taskDeadline: d.tasks && d.taskDeadline,
    routines: d.routines,
    routineSupply: d.routineSupply,
    routinesMuted: d.offCats,
    longRunningHours: d.longRunning ? n.longRunningHours || 8 : 0,
  };
}

/** Whether a list switch is on (kind: 'cal' | 'project' | 'source' | 'cat'). */
const LIST = { cal: 'offCals', project: 'offProjects', source: 'offSources', cat: 'offCats' };
export const listOn = (d, kind, id) => !d[LIST[kind]].includes(id);

/** `d` with one list switch set. */
export function withListOn(d, kind, id, on) {
  const key = LIST[kind];
  const rest = d[key].filter((x) => x !== id);
  return { ...d, [key]: on ? rest : [...rest, id] };
}

/** The task keys whose source is off on this device (`tasksMap`: the store's tasks per `<projectId>#<index>`). */
export function deviceMutedTaskKeys(projects, tasksMap, d) {
  const out = new Set();
  for (const p of projects || [])
    (p.sources || []).forEach((src, i) => {
      if (listOn(d, 'source', taskSourceKey(src))) return;
      for (const task of (tasksMap && tasksMap[`${p.id}#${i}`]?.list) || []) out.add(task.key);
    });
  return out;
}

/** "n van m" for a list: how many of `all` are on. */
export function countOn(d, kind, all) {
  return all.filter((id) => listOn(d, kind, id)).length;
}

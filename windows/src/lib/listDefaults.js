// "Save as default" on Taken, Routines and Tijd (Wim, 2026-12-16; Android viewmodel/ListDefaults.kt).
// What a list shows now (grouping and filter, the list's period in it; not the summary's period) stays on this device until Wissen. Save as
// default keeps it in the synced settings (`listDefaults` {tasks|routines|time: {key: text}}), so
// every device has it and Wissen returns to it. The texts are the ones the phone writes (the same
// keys and encodings), so a default saved on one device reads the same on the other.

import { decodeDates, encodeDates } from './taskRange.js';
import { decodeListPeriod, encodePeriod, normalizeListPeriod, normalizeTimeGroup } from './timePeriod.js';
import { normalizeFilter } from './facets.js';
import { normalizeRoutinesFilter } from './routines.js';

/** The lists that have a default, by their key in `listDefaults`. */
export const LIST_TABS = ['tasks', 'routines', 'time'];

/** Ids left out (projects) as the phone keeps them (PanelFilter.encode): sorted, one per line; null when none. */
export function encodeIds(ids) {
  const list = [...new Set((ids || []).filter((x) => typeof x === 'string' && x))].sort();
  return list.length ? list.join('\n') : null;
}

export const decodeIds = (text) => [...new Set(String(text || '').split('\n').filter((x) => x.trim()))];

/** The property filters as the phone keeps them (Facets.encode): JSON of the chosen values; null when none. */
export function encodeFacets(filter) {
  const f = normalizeFilter(filter);
  return Object.keys(f).length ? JSON.stringify(f) : null;
}

export function decodeFacets(text) {
  try {
    return normalizeFilter(text ? JSON.parse(text) : null);
  } catch {
    return {};
  }
}

/**
 * The Routines filter as the phone keeps it (RoutinesFilter.encode): null when it leaves nothing
 * out, else "1" (paused shown) or "0", then each category left out on a line of its own.
 */
export function encodeRoutinesFilter(x) {
  const f = normalizeRoutinesFilter(x);
  if (!f.hidden.length && f.paused) return null;
  return (f.paused ? '1' : '0') + f.hidden.map((c) => `\n${c}`).join('');
}

export function decodeRoutinesFilter(text) {
  if (!text) return normalizeRoutinesFilter(null);
  const parts = String(text).split('\n');
  return normalizeRoutinesFilter({ hidden: parts.slice(1), paused: parts[0] !== '0' });
}

/** What list `tab` shows on this device (`device`), as texts; a missing key is the factory choice. */
export function snapshot(tab, device) {
  const d = device || {};
  const out = {};
  const add = (k, v) => {
    if (v) out[k] = v;
  };
  if (tab === 'tasks') {
    add('hidden', encodeIds(d.tasksHidden));
    add('filter', encodeFacets(d.tasksFilter));
    add('dates', encodeDates(d.tasksDates));
    add('group', d.tasksGroup === 'project' ? 'project' : 'deadline');
    if (d.tasksScope === 'unplanned') add('unplanned', '1');
  } else if (tab === 'routines') {
    // Routines' period is only the summary's (Wim, 2026-12-16): not part of the list's default.
    add('filter', encodeRoutinesFilter(d.routinesFilter));
    if (d.routinesGroup === 'category') add('group', 'category');
    if (d.routinesScope === 'unplanned') add('unplanned', '1');
  } else if (tab === 'time') {
    add('hidden', encodeIds(d.timeHidden));
    add('filter', encodeFacets(d.timeFilter));
    add('period', encodePeriod(normalizeListPeriod(d.timePeriod)));
    add('group', normalizeTimeGroup(d.timeGroup));
    if (d.timeInvoiced === false) add('invoiced', '0');
  }
  return out;
}

/** The device values list `tab` gets from the texts `m` (a snapshot, or {} for the factory choice). */
export function applyDefault(tab, m = {}) {
  const x = m && typeof m === 'object' ? m : {};
  if (tab === 'tasks') {
    return {
      tasksHidden: decodeIds(x.hidden),
      tasksFilter: decodeFacets(x.filter),
      tasksDates: decodeDates(x.dates),
      tasksGroup: x.group === 'project' ? 'project' : 'deadline',
      tasksScope: x.unplanned === '1' ? 'unplanned' : 'all',
    };
  }
  if (tab === 'routines') {
    return {
      routinesFilter: decodeRoutinesFilter(x.filter),
      routinesGroup: x.group === 'category' ? 'category' : 'period',
      routinesScope: x.unplanned === '1' ? 'unplanned' : 'all',
    };
  }
  if (tab === 'time') {
    return {
      timeHidden: decodeIds(x.hidden),
      timeFilter: decodeFacets(x.filter),
      timePeriod: decodeListPeriod(x.period),
      timeGroup: normalizeTimeGroup(x.group),
      timeInvoiced: x.invoiced !== '0',
    };
  }
  return {};
}

/** The default of list `tab`: the saved one, else the factory choice (as a fresh device would keep it). */
export function defaultOf(tab, settings) {
  const saved = settings && settings.listDefaults && settings.listDefaults[tab];
  return saved && typeof saved === 'object' ? saved : snapshot(tab, applyDefault(tab, {}));
}

const same = (a, b) => {
  const ka = Object.keys(a);
  return ka.length === Object.keys(b).length && ka.every((k) => a[k] === b[k]);
};

/** Whether list `tab` shows something else than its default: the dot on its filter button; Wissen and Save as default work. */
export function differs(tab, device, settings) {
  return !same(snapshot(tab, device), snapshot(tab, applyDefault(tab, defaultOf(tab, settings))));
}

/** `settings` with what list `tab` shows now (`device`) as its default for every device. */
export function withDefault(settings, tab, device) {
  return { ...settings, listDefaults: { ...(settings.listDefaults || {}), [tab]: snapshot(tab, device) } };
}

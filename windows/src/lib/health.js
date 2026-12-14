// Health Connect (docs/planner-spec.md, "Routines", "Automatisch afvinken"): a routine can be ticked
// off by what the phone's Health Connect logs (trainings, steps, water, mindfulness, sleep). Only
// the Android app reads Health Connect; this file holds the link itself, which every app edits and
// which is kept in the routine's Notion column "Health Connect" as plain text, e.g.
// "exercise types=running,biking min=20", "steps goal=10000", "water ml=250", "mindfulness min=10",
// "sleep min=420". The same rules are in android/.../data/model/HealthLinks.kt, with twin tests.

/** What can count. */
export const HC_KINDS = ['exercise', 'steps', 'water', 'mindfulness', 'sleep'];

/** The training types, in groups (the names of Health Connect's own exercise types, lower case). */
export const EXERCISE_GROUPS = {
  cardio: ['running', 'running_treadmill', 'walking', 'hiking', 'biking', 'biking_stationary', 'swimming_pool', 'swimming_open_water', 'rowing', 'rowing_machine', 'elliptical', 'stair_climbing', 'stair_climbing_machine', 'skating', 'ice_skating', 'paddling', 'wheelchair'],
  strength: ['strength_training', 'weightlifting', 'calisthenics', 'high_intensity_interval_training', 'boot_camp', 'exercise_class', 'gymnastics'],
  mind: ['yoga', 'pilates', 'stretching', 'guided_breathing', 'dancing', 'martial_arts', 'boxing', 'fencing'],
  ball: ['soccer', 'tennis', 'badminton', 'squash', 'racquetball', 'table_tennis', 'basketball', 'volleyball', 'handball', 'baseball', 'softball', 'cricket', 'rugby', 'football_american', 'football_australian', 'ice_hockey', 'roller_hockey', 'water_polo', 'golf', 'frisbee_disc'],
  outdoor: ['rock_climbing', 'skiing', 'snowboarding', 'snowshoeing', 'surfing', 'sailing', 'scuba_diving', 'paragliding'],
  other: ['other_workout'],
};

export const EXERCISE_TYPES = Object.values(EXERCISE_GROUPS).flat();

/** The choices of each field (minutes, millilitres, steps). */
export const EXERCISE_MINUTES = [0, 10, 15, 20, 30, 45, 60, 90];
export const MINDFUL_MINUTES = [5, 10, 15, 20, 30];
export const SLEEP_MINUTES = [360, 390, 420, 450, 480, 540];
export const WATER_ML = [150, 200, 250, 300, 330, 500];
export const STEP_GOALS = [3000, 5000, 6000, 7000, 8000, 10000, 12000, 15000, 20000];

/** A new link of [kind] with its usual values. */
export function defaultLink(kind = 'exercise') {
  return normalizeLink({ kind });
}

const nearest = (list, v, dflt) => {
  const n = Number(v);
  if (!Number.isFinite(n)) return dflt;
  return list.reduce((best, x) => (Math.abs(x - n) < Math.abs(best - n) ? x : best), list[0]);
};

/** A link with every field valid for its kind; null when [l] is no link. */
export function normalizeLink(l) {
  if (!l || !HC_KINDS.includes(l.kind)) return null;
  switch (l.kind) {
    case 'exercise':
      return {
        kind: 'exercise',
        types: [...new Set((Array.isArray(l.types) ? l.types : []).filter((k) => EXERCISE_TYPES.includes(k)))],
        min: l.min == null ? 20 : nearest(EXERCISE_MINUTES, l.min, 20),
      };
    case 'steps':
      return { kind: 'steps', goal: l.goal == null ? 10000 : nearest(STEP_GOALS, l.goal, 10000) };
    case 'water':
      return { kind: 'water', ml: l.ml == null ? 250 : nearest(WATER_ML, l.ml, 250) };
    case 'mindfulness':
      return { kind: 'mindfulness', min: l.min == null ? 10 : nearest(MINDFUL_MINUTES, l.min, 10) };
    default:
      return { kind: 'sleep', min: l.min == null ? 420 : nearest(SLEEP_MINUTES, l.min, 420) };
  }
}

/** The link from the Notion column's text; null when it is empty or not understood. */
export function parseLink(text) {
  const words = String(text || '').trim().split(/\s+/).filter(Boolean);
  if (!words.length || !HC_KINDS.includes(words[0])) return null;
  const l = { kind: words[0] };
  for (const w of words.slice(1)) {
    const [k, v] = w.split('=');
    if (k === 'types') l.types = (v || '').split(',').filter(Boolean);
    else if (['min', 'ml', 'goal'].includes(k)) l[k] = Number(v);
  }
  return normalizeLink(l);
}

/** The Notion column's text of [link] ("" for none). */
export function formatLink(link) {
  const l = normalizeLink(link);
  if (!l) return '';
  if (l.kind === 'exercise') return `exercise${l.types.length ? ` types=${l.types.join(',')}` : ''} min=${l.min}`;
  if (l.kind === 'steps') return `steps goal=${l.goal}`;
  if (l.kind === 'water') return `water ml=${l.ml}`;
  return `${l.kind} min=${l.min}`;
}

/** The Health Connect ids of a log page (column "Health Connect", comma separated). */
export const parseIds = (text) => String(text || '').split(',').map((s) => s.trim()).filter(Boolean);

/** The ids as the log page's text, newest kept when Notion's 2000 characters would not hold them all. */
export function formatIds(ids) {
  const out = [];
  let len = 0;
  for (const id of [...ids].reverse()) {
    if (len + id.length + 1 > 1900) break;
    out.unshift(id);
    len += id.length + 1;
  }
  return out.join(',');
}

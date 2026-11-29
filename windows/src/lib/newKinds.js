// The "+" panel: the one place to make something new (Afspraak, Tijdslot, Taak, Timer).

/** Every kind, in the order the "+" panel shows them. */
export const NEW_KINDS = ['event', 'slot', 'task', 'timer'];

/** The kinds "+" offers: Timer only when time tracking is set up (Notion connected, a project with time). */
export function offeredKinds({ canTrack }) {
  return NEW_KINDS.filter((k) => k !== 'timer' || canTrack);
}

/** The kind the panel opens with: the asked one when it is offered, else Afspraak. */
export function initialKind(requested, kinds) {
  return requested && kinds.includes(requested) ? requested : 'event';
}

/** A timer starts now, unless a time range was chosen in the calendar: then it records that range. */
export function timerMode(start) {
  return start == null ? 'now' : 'range';
}

/** Whether time tracking can be used: Notion connected and a project with time tracking. */
export function canTrackTime(projects, accounts) {
  return !!(accounts && accounts.notion && accounts.notion.connected) && projects.some((p) => p.time);
}

/**
 * Where a new task can go: each Notion database and ClickUp list of a project whose service is
 * connected (a ClickUp workspace, space or folder can't hold a task). Value "<projectId>#<index>".
 */
export function taskTargets(projects, accounts) {
  return projects.flatMap((p) =>
    p.sources
      .map((src, i) => ({ project: p, src, index: i, value: `${p.id}#${i}` }))
      .filter((o) => accounts[o.src.type]?.connected && (o.src.type === 'notion' || o.src.level === 'list')),
  );
}

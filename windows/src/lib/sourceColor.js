// Colour per task source (Wim, 2026-12-15): a project has a colour, its task sources take it unless
// one has its own (`color` on the source, synced, only written once set). Events keep their
// calendar's colour. Android: data/model/SourceColors.kt.
const HEX = /^#[0-9a-f]{6}$/i;

/** A source's own colour, or null (it takes its project's). */
export const sourceColor = (src) => (src && typeof src.color === 'string' && HEX.test(src.color) ? src.color : null);

/** `src` with its own colour `color`, or without one (null: the project's). */
export function withSourceColor(src, color) {
  const { color: _old, ...rest } = src;
  return HEX.test(color || '') ? { ...rest, color } : rest;
}

/**
 * The colour of each loaded task whose source has its own: {task key: "#hex"}. `tasksMap` is the
 * store's tasks per source (`<projectId>#<index>`).
 */
export function taskSourceColors(projects, tasksMap) {
  const out = new Map();
  for (const p of projects || [])
    (p.sources || []).forEach((src, i) => {
      const c = sourceColor(src);
      if (!c) return;
      for (const task of (tasksMap && tasksMap[`${p.id}#${i}`]?.list) || []) if (!out.has(task.key)) out.set(task.key, c);
    });
  return out;
}

/** A task's colour: its source's own, else its project's, else grey. */
export const taskColorOf = (task, project, colors) => (colors && colors.get(task.key)) || (project && project.color) || '#6B7280';

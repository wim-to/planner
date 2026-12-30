// What an item in the calendar is, and whether it shows an icon (Wim, 2026-12-29: only what must be
// told apart from an appointment gets one). All look alike, in their colour with a thin solid line (Wim,
// 2026-12-30: the dashed line of a task and a routine was too harsh), so the icon is what tells them
// apart, however narrow the place: an appointment never has one, a time slot its list, a task its tick, a
// routine its own. Android: data/model/ItemKind.kt.

import { isWhole } from './wholeDay.js';

/** 'event', 'slot', 'task' or 'routine', of a block of dayBlocks (lib/planning.js). */
export function itemKind(block) {
  if (block.type === 'routine' || block.type === 'task') return block.type;
  return block.kind === 'slot' ? 'slot' : 'event';
}

/** An all-day event, which makes room first where there is too little (Maand); not a task, a routine or a time slot. Android: AgendaItem.allDayEvent. */
export const isAllDayEvent = (block) => isWhole(block) && itemKind(block) === 'event';

/** Whether it shows an icon. */
export const marked = (kind) => kind !== 'event';

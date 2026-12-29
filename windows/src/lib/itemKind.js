// What an item in the calendar is, and whether it shows an icon (Wim, 2026-12-29: only what must be
// told apart from an appointment gets one). Its outline says most: an appointment and a time slot have
// a solid one, a task and a routine a dashed one. The icon tells the two of each pair apart: an
// appointment never has one, a time slot always; a routine always has its own, a task its tick, which
// goes first where the title needs the room. Android: data/model/ItemKind.kt.

import { isWhole } from './wholeDay.js';

/** 'event', 'slot', 'task' or 'routine', of a block of dayBlocks (lib/planning.js). */
export function itemKind(block) {
  if (block.type === 'routine' || block.type === 'task') return block.type;
  return block.kind === 'slot' ? 'slot' : 'event';
}

/** An all-day event, which makes room first where there is too little (Maand); not a task, a routine or a time slot. Android: AgendaItem.allDayEvent. */
export const isAllDayEvent = (block) => isWhole(block) && itemKind(block) === 'event';

/** Which icon it shows: 'always', 'room' (only where there is room to spare) or null (never). */
export const markOf = (kind) => ({ slot: 'always', routine: 'always', task: 'room' })[kind] || null;

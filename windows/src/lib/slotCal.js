// The calendar a project's time slots are kept in (Wim, 2026-12-15: every project has one). A
// project that never chose one uses the main Google account's own calendar; the choice is saved on
// the project the first time a slot is made, so the slot is recognised as that project's.
// Android: SlotCalendar.kt.

/** The main account's own calendar that can be written to, or null (no Google account yet). */
export function defaultSlotCal(calendars) {
  const own = (calendars || []).filter((c) => c && c.primary && c.writable !== false);
  const main = own.find((c) => !c.acct || c.acct === 'main') || own[0];
  return main ? main.id : null;
}

/** The project's time slot calendar: its own choice, else the default. Null only without a calendar. */
export function slotCalOf(project, calendars) {
  if (!project) return null;
  return project.slotCal || defaultSlotCal(calendars);
}

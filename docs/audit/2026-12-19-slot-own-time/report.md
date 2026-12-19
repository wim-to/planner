# Audit: a task keeps its own time inside its time slot (PR 410)

Scope: only the change of PR 410, on the phone, PC, website, widgets and watch. Production
(planner.wim.to, the Google, Notion and ClickUp accounts) was not touched.

## Gate

| Check | PR 410 | After this audit |
| --- | --- | --- |
| Windows `npm run check` (lint, unit tests, build) | pass | pass |
| Worker `npm test` | 188 pass | unchanged |
| CI "Android" (unit tests, lint) | pass | see this PR |

## Findings

| Id | Area | Finding | Severity | Status | Where |
| --- | --- | --- | --- | --- | --- |
| A1 | Visual | In a narrow block (Week on a phone, events side by side) the task's own time before its title took most of the row, so the title was cut to a few letters. | Medium | FIXED: a narrow block leaves the time out (phone and PC/web); the slot's dialog or panel still shows it. | `TimeGrid.kt` SlotBlock, `index.css` `@container (max-width: 72px)` |
| A2 | Bugs | Ongedaan maken after moving a slot moves the slot back and its tasks along with it; a task that was pushed in at the slot's edge on the way (clamped) comes back at the shifted time, not its exact old time. | Low | WON'T FIX: only after a move that clamps, and the task stays inside the slot; restoring each task would need an undo per task on top of the slot's. | `useStore.js` planSlotTasks, `PlannerRepository.kt` followSlot |
| A3 | Bugs | Opsplitsen plans the tasks without an own time one after another from the slot's start; one of them can overlap a task that keeps its own time. | Low | WON'T FIX: Opsplitsen turns the slot into planned tasks; overlap is visible and each can be moved. | `useStore.js` splitSlot, `PlannerRepository.kt` splitSlot |

## Verified sound

- Membership (`inSlotWindow` / `Slots.inWindow`) is the same rule on both apps and is covered by
  unit tests (planning.test.js, SlotOwnTimeTest, MembershipTest): inside the window = in the slot,
  a task without an end counts by its start, whole-day tasks never count.
- Resizing a slot on the PC passes the unchanged start, so `planSlotTasks` runs on a resize too;
  Android's `moveEvent`, `writeSlotTasks` and `updateEvent` call `followSlot`.
- A task replanned outside the window leaves the slot and is never planned back (no slot
  corrections are left on either platform; meeting corrections are unchanged).
- Widgets, the phone's Agenda list and the watch read the same `ownTime` helper as the grid.
- No new network access, stored data, permissions or translations (two unused toast strings were removed).
- Phone, widget and watch rows were checked in code; the PC and website were checked on screen
  (`/mnt/project-files/slot-own-time/pc-dag.png`, `pc-paneel.png`). No emulator run (not asked).

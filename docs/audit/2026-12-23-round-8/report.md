# Full audit, round 8 of "until two in a row are clean" (2026-12-23)

On `0a84b5c6` (after round 7). Eight new reviewers, each with one method, without earlier reports.

**Nothing Critical or High: the first clean round of the two in a row.**

## Repaired

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | PC, phone | Somebody's own numbered notes in a project time disappeared when its tasks changed. `planning.js`, `Slots.kt` | Fixed |
| Medium | PC, phone | A skipped moment, or one that is late today, broke a routine's streak. `routines.js`, `Routines.kt` | Fixed |
| Medium | PC, phone | A Toggl timer whose answer got lost was started again on a second try. `useStore.js`, `PlannerRepository.kt` | Fixed: looked up in Toggl's list |
| Medium | PC, phone, assistant | An invitation with a hidden guest list counted as an event of your own. `google.js`, `Models.kt`, `mcptools.js` | Fixed |
| Medium | PC, phone | An undo that failed was confirmed as done. `useStore.js`, `PlannerViewModel.kt` | Fixed |
| Medium | PC, phone | After a lost answer, another time entry with the same start was taken for the new one. `outbox.js`, `OutboxLookup.kt` | Fixed |
| Medium | PC, phone | A ClickUp date could lose whether it has a time. `outbox.js`, `Outbox.kt` | Fixed |
| Medium | Phone | A ClickUp description with a very long number at the start of a line hid all details. `ClickUpDetails.kt` | Fixed |
| Medium | Phone | Filters and folded sections of the summaries stayed after signing out. `DeviceKeys.kt` | Fixed |
| Medium | Assistant | A change answered with 502 was called failed, though it may have been made. `mcptools.js` | Fixed |
| Low | PC, phone | Typing the end before the start moved the end; a late address replaced newer text; another extra field kept the old default. | Fixed |
| Low | Docs | Old labels in the user guide, and "only GET" for Toggl in `api.md`. | Fixed |

## What the second look at these repairs found

Two other reviewers, nothing Critical or High; repaired before the merge: the start time field had its own copy of the
end rule, a description with a paragraph per line kept old tasks, some refusals still ended in "undone", the guest
count said 0, a note that went on with the task numbers was still dropped, and the phone's Planning view missed the hidden guest list.

## Not repaired, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- Open points and proposals are in GitHub issue 441, "Found in round 8".

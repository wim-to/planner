# Full audit, round 9 of "until two in a row are clean" (2026-12-23)

On `1c8e1d01` (after round 8). Eight new reviewers, each with one method, without earlier reports.

**Nothing Critical or High: the second clean round in a row, so the audit ends here.**

One finding was close to the line. "+1" on a counted routine left its planned moment open; its reviewer called it the
upper end of Medium and said High could be defended. It is counted as Medium: the count itself was right, only the
calendar block turned red, and the reminder's own block and tick worked.

## Repaired

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | PC, phone, assistant | "+1" on a counted routine didn't tick the moment planned for it. `routines.js`, `Routines.kt`, `mcproutines.js` | Fixed |
| Medium | PC, phone | A new time for a routine put all its old ticks in the calendar. `routines.js`, `Routines.kt` | Fixed |
| Medium | PC, phone | A project time with only a completed task left was dissolved. `planning.js`, `Slots.kt` | Fixed |
| Medium | PC | A task planned elsewhere was pulled back when its old project time was split or left. `useStore.js` | Fixed |
| Medium | PC, phone | Taken's "afgerond" missed ClickUp and Google tasks finished in the period without a date in it. `stats.js`, `Stats.kt` | Fixed |
| Medium | PC | A Toggl list asked before a start, stop or delete undid it on the screen. `toggl.js`, `useStore.js` | Fixed |
| Medium | PC | Undoing a Toggl stop left two timers running on the screen. `useStore.js` | Fixed |
| Medium | Phone | Another time for a whole series showed only on the occurrence that was changed. `PlannerRepository.kt` | Fixed |
| Medium | PC, phone | Undoing a second edit made offline went back to the text before the first. `useStore.js`, `PlannerRepository.kt` | Fixed |
| Low | PC, phone | An .ics file starting with a byte-order mark lost its cancellation. `calendarImport.js`, `CalendarImport.kt` | Fixed |

## What the second look at these repairs found

Two other reviewers, nothing Critical or High; repaired before the merge: "+1" on a reminder could count nothing when
its moment was done already, a later +1 moved along with a dragged moment, a project time moved in Google meanwhile left
its tasks behind, an undone Toggl stop showed the other timer with 0 minutes, one case of the Toggl list was still
missed, and the phone's form waited for a complete reload after changing a series. A third reviewer looked at those
repairs: "Gedaan" on the reminder of one planned moment could tick another one of that day, and a project time shortened
on another device was split wrongly. Both were repaired too.

## Not repaired, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- Open points and proposals are in GitHub issue 441, "Found in round 9".

# Small points left open by round 1 of 2026-12-29

All Low unless it says otherwise. Older ones are in GitHub issue 441 and in the earlier rounds.

## Dates

- Importing a calendar file leaves out the moved and cancelled occurrences of a series (Medium, a documented choice in the spec). An
  imported all-day event is always busy.
- The hour that comes twice in autumn is read differently by the PC and the phone. A day without anything due counts as 0% in one
  summary and as nothing in another. In a time zone that changes its clock at midnight, an all-day event can last 23 hours.

## PC and website

- The month's period is cut around 900 px; long titles have no tooltip everywhere; an empty week shows nothing while it loads slowly;
  Escape in the small month; the German header of the statistics wraps.
- Only the first 500 pages of a task source's choices, 1000 tasks per ClickUp list and 1000 lines of a routine log are read.
- The project name typed during the first setup isn't kept when a step back is taken.

## Phone

- A routine log that is cut off (more than 2000 lines in 120 days) counts as complete (Medium, only for extreme logs).
- Back does nothing once while a block is selected; TalkBack doesn't name today in the small month; a two-finger swipe also zooms;
  the pickers close when the phone is turned; a new task's own fields don't ask before they are thrown away.
- The welcome screen has no way to sign out of an expired main account.

## Server

- `stop_timer` accepts an end in the future. Some error texts name the service's own code.

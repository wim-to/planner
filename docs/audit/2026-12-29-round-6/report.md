# Full audit, round 6 of 2026-12-29

On the state after three changes of the same evening: the calmer calendar with long events above the hours (PR 531), the desktop after the
phone's round (PR 532) and the hours without lines (PR 533). Six new reviewers: PC and website by hand, website screens, phone calendar,
phone lists with widgets and watch, server and security, equality between the platforms.

**Nothing Critical or High.**

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | PC, website | On a phone-wide window the all-day items could leave no room for the hours. `Calendar.jsx`, `monthCells.js` |
| Medium | PC, website | A task of several days, held at a later day, jumped to start on the day it was dropped on. `Calendar.jsx`, `eventMove.js` |
| Medium | PC, website | A task of a day or longer could be dropped on the hours, where it has no place. `Calendar.jsx` |
| Medium | PC, website | A month without anything loaded showed as empty while offline, without a message. `emptyStates.js` |
| Medium | PC, website | Taken said there are no open tasks while a source had failed. `Tasks.jsx` |
| Medium | PC, website | Moving a routine moment just after ticking it left the tick on the old day. `routinesSlice.js` |
| Medium | All | A routine planned for the whole day was drawn at its own set time. `routines.js`, `Routines.kt` |
| Medium | Phone | A long press on a task, let go without moving, planned it again: an overdue one moved to today. `Drag.kt` |
| Medium | Phone | A task of several days dragged by a later day started on the day under the finger. `Drag.kt`, `EventMove.kt` |
| Medium | Phone | A refresh in Planning loaded the weeks around a day chosen earlier, not those on screen. `PlannerViewModel.kt` |
| Medium | Phone | The week row over Planning could pull the list back to a week it only passed. `MonthStrip.kt` |
| Medium | Phone, watch | After scrolling far in Planning, the week's total time could count days whose time was never loaded. `PlannerRepository.kt` |
| Medium | Phone | The Dag and Week widgets drew an event of several days over all hours, and counted it whole in how full a day is. `WidgetData.kt` |
| Medium | Phone | Widget rows cut their text at a large text size. `Widgets.kt` |
| Medium | Phone | A routine's history and next occurrence had no room for the date in large text. `RoutineDialog.kt` |
| Low | PC, website | Undoing an un-tick lost the time; dragging upwards made nothing; text was selected while dragging; overlapping blocks had needless room between them. |
| Low | All | What Health Connect ticked off could be changed from the routine's next occurrence. |
| Low | Phone | Past days still faded in the Week widget; Maand put routines last; the dot of the current time was cut; a screen reader didn't say which day is today; days outside the month had too little contrast; one calendar that failed while scrolling in Planning wasn't told. |
| Low | Watch | A whole-day item was as high as an appointment. |
| Low | Tests | A test compared two moments across a minute and failed now and then. `twodevices.test.js` |

## Checked and sound

The server's route guards and the separation between users, sign-in and tools of the assistant's connector, webhooks, the Windows security
setup, the parts of the Android app other apps can reach, translations in all six languages, 19,500 random routine and all-day
cases with the same answer on PC and phone, and dragging, making and resizing on the PC with the times that were saved.

## Open

The small points are in `docs/audit/known-limits.md`.

## Not checked

Real accounts, a real phone or watch, a real Windows PC, and the settings of Cloudflare, Google and Notion. gitleaks and osv-scanner could not
be downloaded in this session; the production dependencies have no known vulnerability according to `npm audit`.

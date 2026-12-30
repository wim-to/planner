# Full audit, round 7 of 2026-12-29

On the repairs of round 6, with four new reviewers: PC and website, phone with widgets and watch, server and security, and equality between
the platforms.

**Nothing Critical or High.**

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | Phone, widgets, watch | A refresh far away in Planning dropped this week's tracked time (made by a repair of round 6). `LoadedSpan.kt`, `PlannerRepository.kt` |
| Medium | Phone | Vandaag in Planning did nothing after a refresh had let go of today's weeks. `PlannerViewModel.kt` |
| Medium | Phone | Planning left out a day with only a planned routine. `ScheduleView.kt`, `Agenda.kt` |
| Medium | Phone | Something past midnight, dragged from its second day, landed a day too late. `EventMove.kt`, `TimeGrid.kt` |
| Medium | PC, website | "+" in Planning after scrolling up made things weeks in the past. `newKinds.js`, `App.jsx` |
| Medium | All | A routine planned for a whole day was missed once its usual time had passed, and its history showed that time. `routines.js`, `Routines.kt` |
| Medium | PC, website | Moving a routine moment that was ticked off meanwhile could still leave the tick behind. `routinesSlice.js` |
| Medium | PC, website | Dragging from an empty all-day cell selected the page's text, and then nothing could be made. `index.css` |
| Medium | PC, website | Offline, the days of a month that were never loaded looked free. `useStore.js`, `emptyStates.js` |
| Medium | Server | The assistant's connector could take back what Health Connect ticked off. `mcproutines.js` |
| Medium | Watch | A task of several days that still runs showed as late. `WatchView.kt` |
| Medium | Widgets | The bottom of Dag, Week and Maand was cut by some pixels. `Widgets.kt` |
| Low | Phone | Undo of "Nog te doen" lost when a routine was ticked off; the last hours of an out of office were missing in the Planning widget; a slot's weekly goal showed for weeks without loaded time; the week row could stop between two weeks; a load in the background shortened Planning; widget texts were cut at large sizes. |

## Checked once more

Two new reviewers read these repairs. Nothing Critical or High; corrected as well: tracked time and planned tasks that left the calendar on the PC
while Google didn't answer, a task past midnight that landed a day too early on a whole day, a tick-off that went to a whole-day moment
in place of the evening's, and one more of a counted routine that couldn't be taken back through the assistant's connector.

## Open

The small points are in `docs/audit/known-limits.md`.

## Not checked

As in round 6: real accounts, devices and the settings of Cloudflare, Google and Notion.

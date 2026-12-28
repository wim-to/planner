# Full audit, round 2 before the release with the one calendar view (2026-12-28)

On the state after round 1. Six reviewers with other methods than in round 1: every screen of the website driven in a
browser, the Android gestures step by step, what happens when a service refuses halfway, the changes of round 1 themselves,
the same rule on the phone and the PC side by side, and security. Then the emulator run on a phone.

**Nothing Critical.** Three findings are High, all on the phone.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| High | Phone | While a timer runs, its bar lay over the full month's handle: the month couldn't be left with it. `Stages.kt`, `FabPlacement.kt` |
| High | Phone | A task dropped on the list could land on a day that had scrolled away. `ScheduleView.kt` |
| High | Phone | After zooming the hours, a dropped task got the hour of the old zoom. `TimeGrid.kt` |
| Medium | PC, phone | With nothing planned ahead, the list kept loading further weeks by itself. `Calendar.jsx`, `ScheduleView.kt` |
| Medium | PC | The number of a chosen day without plans couldn't be read in the month. `index.css` |
| Medium | PC | Pulling the handle selected text on the page. `index.css` |
| Medium | PC | Titles in narrow days were cut through the middle of a line. `index.css` |
| Medium | Phone | With a large font the week's handle lay over the names of the days. `DateTile.kt` |
| Medium | PC, phone | Moving an event to another calendar while its other changes were refused left it half changed. `useStore.js` |
| Medium | PC, phone | A meeting note could stay behind twice when linking it was refused. `useStore.js`, `PlannerRepository.kt` |
| Medium | PC | A question that another one replaced never got an answer, so its action hung. `useStore.js` |
| Medium | PC, phone | Undoing a stopped timer did nothing when Toggl refused, or lost the old entry from view. `useStore.js`, `PlannerRepository.kt` |
| Medium | PC | The Tijd tab didn't load again after an error, and an older answer won when the newest failed. `useStore.js`, `Time.jsx` |
| Medium | PC | Undo of a Google task put it back in the wrong list. `useStore.js` |
| Medium | Phone | A document that only differed in how a number is written was sent again and again. `DocSyncer.kt` |
| Medium | Phone | Near midnight a deadline with a time counted on the wrong day in some places. `TaskRange.kt`, `Stats.kt`, `WidgetData.kt`, `TaskDialog.kt` |
| Low | Server | A place without weather counted as a failure. `weather.js` |

## Not checked, and what remains

- Real accounts, a real phone or watch, and a real Windows PC.
- The points left open (all Low) are in `docs/audit/2026-12-28-round-4/open-points.md`.

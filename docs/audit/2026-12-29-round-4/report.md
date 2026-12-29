# Full audit and visual UX, round 4 of 2026-12-29

On the state after issues 506 to 519, the routine streaks and issue 441. Six new reviewers: PC and website data, phone data, server and
security, website screens, phone screens, dates and equality between the platforms.

**Nothing Critical or High**: the first clean round of this series.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | All | A counted routine lost its streak on the day a pause ended or its number went up, and a moment read as missed on a day that wasn't a due day yet. `routines.js`, `Routines.kt` |
| Medium | Phone | Routines did not load again while the app stayed open, nor after a start with the offline copy. `PlannerViewModel.kt`, `MainScreen.kt` |
| Medium | Phone | After a failed load, a tick from a widget, notification or watch waited for a whole load, so a second tap counted twice. `RoutineStore.kt` |
| Medium | Phone | On its side, the timer bar took half of the hours. `WindowLayout.kt` |
| Medium | Phone | The time label was cut in half when marking a new block, and lay under other blocks. `TimeGrid.kt` |
| Medium | Phone | Planning drew project time and past items paler than the other views. `ScheduleView.kt` |
| Medium | Phone, watch | In the dark, compact calendars' icons were hardly visible. `DayLine.kt`, `Widgets.kt`, `Screens.kt` |
| Medium | Phone | In the dark, the toolbar with the views had no edge. `ViewToolbar.kt` |
| Medium | Website | A swipe over a block's bottom edge changed its length. `pointerGesture.js` |
| Low | Server | The assistant read half as much of the routine log as the apps; answers to other websites missed a header. `mcproutines.js`, `mcp.js` |
| Low | PC, website | An older answer of Google Tasks times could put back a time that was just changed. `useStore.js` |
| Low | Phone | The date picker lost its choice when the phone was turned; move arrows were 40dp; the week row didn't say which day is today; "3 gemist" broke in two in large text. |

Material 3 Expressive (issue 520): loading shape, shape change of icon buttons and the view toolbar, springs instead of fixed times, a tick
that springs open. Nothing of it fits the PC, which keeps its own look.

## Open

The small points are in `docs/audit/known-limits.md`.

## Not checked

Real accounts, a real phone or watch, and a real Windows PC.

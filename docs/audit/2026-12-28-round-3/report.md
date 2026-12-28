# Full audit, round 3 before the release with the one calendar view (2026-12-28)

On the state after round 2. Four reviewers: the repairs of rounds 1 and 2 line by line, complete journeys through the website in a
browser, complete journeys through the Android app in the code, and data safety and security with fuzzing.

**Nothing Critical or High.** Eight findings are Medium.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | PC, phone | Undoing a stopped timer that the service refused also stopped the timer that ran by then. `useStore.js`, `PlannerViewModel.kt` |
| Medium | PC | The same undo was lost when the newer timer still asked for its description. `useStore.js`, `Time.jsx` |
| Medium | PC, phone | Time tracked on a task that was made and deleted offline was lost. `outbox.js`, `Outbox.kt` |
| Medium | PC | The list of days never let the Tab key out. `Calendar.jsx` |
| Medium | PC | Left open past midnight, the calendar and new items stayed on yesterday. `useStore.js` |
| Medium | PC | The month opened from the list had this week on its first row and not on its second. `Calendar.jsx` |
| Medium | Phone | On its side a small phone had no height left for the calendar. `WindowLayout.kt`, `MainScreen.kt` |
| Medium | Phone | Tapping Stop twice took "Ongedaan maken" away. `PlannerViewModel.kt` |

## Not checked, and what remains

- Real accounts, a real phone or watch, and a real Windows PC.
- The points left open (all Low) are in `docs/audit/2026-12-28-round-4/open-points.md`.

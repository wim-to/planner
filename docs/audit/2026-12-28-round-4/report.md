# Full audit, round 4 before the release with the one calendar view (2026-12-28)

On the state after round 3. The reviewers looked at the repairs of round 3 and at the parts the earlier rounds passed over: widgets,
the watch, importing a calendar file, repeating events, search and expired sign-ins.

**Nothing Critical or High**, as in round 3. Ten findings are Medium.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | Phone | Without a network the widgets stayed on yesterday after midnight. `Reminders.kt` |
| Medium | Phone | Start on a widget did nothing while a Toggl timer ran. `Widgets.kt` |
| Medium | Phone | Splitting or fitting an event from its form threw away what was typed. `EventDialog.kt` |
| Medium | Phone | Turning the phone while a calendar file was added let the same events be added twice. `ImportSheet.kt` |
| Medium | Phone | On its side, the room for a notch and the navigation buttons was counted twice. `MainScreen.kt`, `WindowLayout.kt` |
| Medium | Phone | "Ongedaan gemaakt" or "Timer gestopt" could show for the wrong outcome after undoing a stop. `PlannerViewModel.kt` |
| Medium | PC | Stopping a Toggl timer twice at once said that it could not be stopped. `oneAtATime.js`, `useStore.js` |
| Medium | PC, phone | A series every two weeks on several days fell apart when moved over the border of the week. `recurring.js`, `Recurrence.kt` |
| Medium | PC, phone | Search on the phone missed accents and descriptions, and on the PC the project of a task. `Agenda.kt`, `commands.js` |
| Medium | PC, phone | With an expired Notion sign-in, routines looked as if they were never set up. `routinesSlice.js`, `PlannerApp.kt` |

## Not checked, and what remains

- Real accounts, a real phone or watch, and a real Windows PC. These ten repairs were checked with the unit tests, and the routines
  in a browser as well; not on an emulator.
- The points left open (all Low) are in `docs/audit/2026-12-28-round-4/open-points.md`.
- No round 5: two rounds in a row found nothing serious, and the owner left that choice to us (2026-12-28).

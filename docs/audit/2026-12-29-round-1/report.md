# Full audit, round 1 of 2026-12-29

The owner asked for new full audits of the apps that changed, with fresh reviewers each round, until two rounds in a row find nothing
Critical or High, and then a release. Seven reviewers who saw no earlier report looked at `main` after #500 to #502 (v3.28.0 plus three
changes): the PC and website in a browser, the Windows shell, the PC's data, the phone's screens, the phone's data, the server and
its security, and everything with dates.

**Three findings are High**, so this round doesn't count as clean.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| High | PC, website | In Planning, after scrolling, Vandaag, the arrows, a chosen date or another view went to another day than the one asked for. `Calendar.jsx`, `useStore.js` |
| High | Phone | The same in Planning on the phone: the arrows, a day in the fold-out month and another view. `ScheduleView.kt`, `MainScreen.kt`, `PlannerViewModel.kt` |
| High | PC, website | Scrolling Planning could push the whole page, with its toolbar, off the screen. `index.css` |
| Medium | PC, website | The hours jumped back to the start of the day when a line was added above them or the window changed. `gridZoom.js` |
| Medium | PC, website | After a double click on the hours, typing went nowhere. A drag stopped with Escape left its highlight. A long planned date was cut, and "+3 meer" on a narrow window. |
| Medium | PC | Started with Windows, the app opened its window when it was last maximized. `main.cjs` |
| Medium | PC | Enter in the search for a kind of training saved the routine. A routine's panel kept its old name after a change. |
| Medium | PC, website | Old meeting links were asked for one by one; ClickUp's list of workspaces was never read again. `useStore.js` |
| Medium | PC, phone | A change made offline was dropped when Notion was busy with another one (its answer 409, "try again"). `outbox.js`, `Outbox.kt` |
| Medium | Phone | An offline change that got lost while the app was closed was never told. It is now told at the next start. `Outbox.kt` |
| Medium | Phone | A sign-in that failed on the welcome or setup screen showed nothing. `PlannerRoot.kt` |
| Medium | Phone, PC | Back from a day opened in a scrolled Planning list lost the place. `CalendarRange.kt`, `dayOpen.js` |
| Medium | Server | Calendar sync made a second copy when an event that was over was made longer or moved. `calsync.js` |
| Low | Server | Claude moving a timed event to another day with a new end time failed. `mcptools.js` |

## Checks

- Windows and website: lint, 1588 tests and the build. Server: 332 tests. Android: tests and lint in a full CI run on the branch
  (Google's download server can't be reached from the session).
- In a browser, with demo data, on 390 and 1280 px: Planning's buttons before and after scrolling, the page's own scroll, the hours
  while the toolbar hides, and double clicks.
- `npm audit`, OSV-Scanner, gitleaks, Semgrep and zizmor: nothing new. gitleaks' hits are the public Firebase key and old device logs.

## Not checked, and what remains

- Real accounts, a real phone or watch, and a real Windows PC.
- What is left open is in `open-points.md` next to this file.

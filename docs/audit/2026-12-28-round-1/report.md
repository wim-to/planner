# Full audit, round 1 before the release with the one calendar view (2026-12-28)

On `f578db9` (the one calendar view, with pull requests 490 to 493 in it). Seven reviewers, each with one part or method:
the new calendar on the PC and website, the new calendar on Android, tasks and planning, time and routines, sign-in and
security, the server, workflows and dependencies.

**Nothing Critical or High.** What was found in the new calendar is repaired in its own pull request (494); the rest below.

## Repaired

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | PC, phone | After another choice for Planning or Deadline, what was saved the old way lay over the tasks for two minutes. `taskEdits.js`, `TaskEdits.kt` | Fixed |
| Medium | PC, phone | A plan or deadline from another device disappeared again while the tasks loaded. `useStore.js`, `PlannerRepository.kt` | Fixed |
| Medium | PC, phone | Undoing "Timer gestopt" after starting another timer left two running. `useStore.js`, `PlannerViewModel.kt` | Fixed |
| Medium | PC, phone | A task made offline and deleted before it was sent could come back or lose its undo. `outbox.js`, `Outbox.kt` | Fixed |
| Medium | Phone | Turning reminders back on after a restart dropped some routine reminders. `NotifyRestore.kt` | Fixed |
| Medium | Phone | Leaving the app while tasks followed a moved meeting could stop halfway. `PlannerRepository.kt` | Fixed |
| Medium | Phone | Confirming "Timer wisselen?" twice could start two timers. `PlannerViewModel.kt` | Fixed |
| Medium | Server | The assistant's sign-in to Google wasn't checked again against the same account. `mcp.js` | Fixed |
| Low | PC | An older answer of the times could replace a newer one. `useStore.js` | Fixed |
| Low | PC | The Tijd tab asked its whole period again at every refresh. `useStore.js`, `Time.jsx` | Fixed |
| Low | PC, phone | The answer of another sign-in could end the one that is open. `auth.cjs`, `DrivePicker.kt` | Fixed |
| Low | PC | The released app would load a development address when an environment variable said so. `main.cjs` | Fixed |
| Low | PC | A body that is too large gave no clear answer. `apiRequest.cjs` | Fixed |
| Low | Server | Weather that can't be reached looked like "no weather". `weather.js`, `places.js` | Fixed |
| Low | PC, phone | "Repeating tasks can't change here" stood above a planning that can. `Panels.jsx`, `TaskDialog.kt` | Fixed |
| Low | PC | Removing a task source could remove another when the list changed meanwhile. `Settings.jsx` | Fixed |
| Low | CI | The screenshot run gave its npm packages the right to write to the repository. `screenshots.yml` | Fixed |

## Not a bug

- An older version of the app that changes a source's Google dates can overwrite a deadline or plan kept the new way.
  Update every device; the release notes say so.
- The server's answer for a Notion workspace it doesn't know is deliberate and has its own test.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC.
- `npm audit` of what is shipped: nothing. `zizmor`: only GitHub's own actions that aren't pinned to a commit, a deliberate
  choice. Semgrep, gitleaks and OSV-Scanner could not run here.
- Low points left open are in GitHub issue 441.

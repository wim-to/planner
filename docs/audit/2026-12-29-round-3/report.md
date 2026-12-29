# Full audit, round 3 of 2026-12-29

On the state after round 2's repairs. Seven new reviewers who saw no earlier report, over the same parts as in round 2.

**Nothing Critical or High**: the second clean round in a row, so the audit ends here.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | PC, website | The title, arrows and J and K in Planning started from the day asked for, not from the day scrolled to. `scheduleFollow.js` |
| Medium | Website | Holding a day by touch opened the form, and letting go tapped what lay under the finger. `dragHold.js` |
| Medium | PC, website | A tick on a routine could vanish and be made twice while Notion's list was behind. `routinesSlice.js` |
| Medium | PC, website | A ClickUp task could not be ticked off offline. `useStore.js` |
| Medium | Server | Calendar sync did not know its own copy when the event's id holds a space or "<", so copies multiplied. `calsync.js` |
| Medium | Server | A daily calendar sync that Google held up for a moment waited a whole day. It tries again within half an hour. `calsync.js` |
| Medium | Phone | A timer that started was seen up to 30 seconds late, and a Toggl timer counted per 30 seconds. `PlannerViewModel.kt` |
| Medium | Phone | The month that folds out in Planning opened on the day asked for, not the day scrolled to. `MainScreen.kt` |
| Medium | Phone | Taken without tasks did not scroll, so its button could be out of reach. `TasksPanel.kt` |
| Medium | Phone | A second tap on the routines widget ticked off the next moment of the day. `Widgets.kt` |
| Medium | Phone | Answering an invitation or changing guests failed offline. `PlannerRepository.kt` |
| Low | PC, website | A click on a task in an event that can't be moved opened the event in Planning. `Calendar.jsx` |

## Open

- Medium: an .ics file with more than 200 events is imported up to there without saying so.
- Medium: on the phone, changing an event's reminders offline fails with a message. The phone doesn't keep the e-mail reminders Google has, and
  would remove them.
- Low: a failed first load of the settings looks like an app that isn't set up; links to meeting notes of deleted events are never cleaned up;
  the same routine moment ticked off on two devices at once gives two lines in the log.
- What round 2 left open (`docs/audit/2026-12-29-round-2/report.md`).

## Not checked

Real accounts, a real phone or watch, and a real Windows PC.

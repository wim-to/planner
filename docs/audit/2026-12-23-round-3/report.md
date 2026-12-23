# Full audit, round 3 of "until two in a row are clean" (2026-12-23)

On `4ca95c0e` (v3.17.4). Eight new reviewers, each on one kind of problem (dates and time zones, races and late answers,
stored data and formats, contracts of the outside services, an attacker, the running PC app, the phone with watch and
widgets, sums and differences between PC and phone), without earlier reports.

**Nothing critical, one high finding, so the count stays 0 of 2.**

## High

| Finding | Status |
|---|---|
| The form that asks for missing fields at Stop put the old text back over one typed on another device. `Time.jsx`, `useStore.js` | Fixed: only what was typed is written |

## Medium

| Where | Finding | Status |
|---|---|---|
| PC, phone | Changing a Notion field dropped what Planner doesn't show: a second relation or person, a mention or a link in a text. `keepRest.js`, `KeepRest.kt` | Fixed |
| PC, phone | A file stored in Notion was written back as an address that expires. `extraFields.js`, `ExtraFields.kt` | Fixed |
| PC, phone | Two quick moves of a task, one refused: the wrong day stayed. `useStore.js`, `PlannerRepository.kt` | Fixed: one after the other |
| PC, phone | A load just after a save showed the old entry again. `timeTracking.js`, `ListEdits.kt` | Fixed |
| PC, phone | A routine tick taken back while its page was still being made came back. `routinesSlice.js`, `RoutineStore.kt` | Fixed |
| PC, phone | Imported calendar files with Windows time zone names got the wrong hour. `calendarImport.js`, `CalendarImport.kt` | Fixed |
| PC, phone | A text with thousands of brackets after a link froze the app. `links.js`, `Links.kt` | Fixed |
| PC | An evening task without an end showed on the next day too; a date without a year took this year in December. `planning.js`, `format.js` | Fixed |
| Phone | Sums dropped the seconds and went wrong on the day the clock changes. `WidgetData.kt`, `Stats.kt` | Fixed |
| Phone | Reminders of events and timers that are gone stayed. `NotifyRestore.kt`, `Restore.kt` | Fixed |
| Phone | A widget button that couldn't do its work said nothing. `Widgets.kt` | Fixed: a short message |
| Phone | Leaving a half-filled timer form didn't always ask first. `TimeDialogs.kt` | Fixed |
| Assistant | An invitation whose other guests are hidden couldn't be answered. `mcptools.js` | Fixed |

About ten low points are in GitHub issue 441.

## What the second look at these repairs found

Four other reviewers read the repairs. Nothing critical or high; eight medium points, all fixed and tested: a timer
resumed here and stopped elsewhere kept running on screen; undo of a task's text, a title with a mention or an uploaded
file didn't bring everything back; a Google task moved twice quickly could keep the first time; a change waiting offline
wasn't recognized when it held a mention; the reminder of an event that moved a little vanished instead of saying the
new time; reminders of a low supply or a count stayed after it was put right.

Two more reviewers read those fixes. Nothing critical or high; one medium point (the watch kept the old time of a
moved event) and five low ones, all fixed: a moved event could leave the watch without its new reminder, a timer
started and stopped offline kept its reminder, the watch could miss that a reminder was taken away, a stop during a
sign-out, and a stopped timer shown as running for a moment on the PC.

## Checked and sound

Accounts can't reach each other's data; sign-in and consent for assistants; the server's proxy; repeating events and
slots on thousands of random cases, the same on PC and phone; sums of the Time screen on PC, phone and watch.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.

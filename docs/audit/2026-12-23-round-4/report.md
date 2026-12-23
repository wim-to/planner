# Full audit, round 4 of "until two in a row are clean" (2026-12-23)

On `927c7ebf` (v3.17.5). Eight new reviewers, each on one kind of problem (what lives how long, services that fail
halfway, settings and what follows from them, two devices, an attacker, the running PC app and website, the phone with
watch and widgets, reminders), without earlier reports.

**Nothing critical, two high findings, so the count stays 0 of 2.** The two high ones are among the first five rows.

## High and medium

| Where | Finding | Status |
|---|---|---|
| PC, website | A column added or renamed in a Notion time or notes database never showed: the copy kept on the device was never read again. `useStore.js` | Fixed: read again after ten minutes, and when Settings opens it |
| PC, website | An expired sign-in emptied the task list and the hours. `useStore.js`, `settings.js` | Fixed: they stay, with the reason |
| PC, website | A new task stayed away while the service's own list lagged behind: no undo, no place in a slot. `useStore.js` | Fixed: shown as the service answered it |
| Website | A tap on a phone or tablet also tapped what opened under the finger. `dnd.js`, `dragHold.js` | Fixed |
| Server | Syncing calendars copied declined meetings, birthdays and working locations as busy. `calsync.js` | Fixed, existing copies go |
| PC, phone | An "Altijd inplannen" series whose delete failed stayed in the calendar for good. `routinesSlice.js`, `RoutineStore.kt` | Fixed: taken out at a later load, only when the routine's page says so |
| PC, phone | Another Projecttijd calendar left the project's routine series behind in the old one. The same files | Fixed |
| PC, phone | A done routine moment moved to another day was open again. The same files | Fixed, one undo |
| PC, phone | A planned moment of a "times per day" routine stayed after it was counted. The same files | Fixed, one undo |
| PC, phone | A whole day's reminder never came when the device was off at its time. `notify.js`, `Reminders.kt` | Fixed: comes once, when it is back |
| PC, phone | A date property renamed or deleted in Notion: the dates were gone without a word. `Tasks.jsx`, `TaskDates.kt` | Fixed: said, with what to do |
| PC | Hours in a time database that two projects use counted twice. `timeTracking.js` | Fixed: once, for the first project |
| PC, website | Out of sight the tasks weren't loaded, so reminders followed an old planning. `poll.js` | Fixed: every quarter of an hour |
| Phone | After a restart a reminder came back of a task planned at another time since. `NotifyRestore.kt` | Fixed |
| PC, phone | With an expired Google sign-in there was no way to sign out. `Settings.jsx`, `SettingsScreen.kt` | Fixed |
| PC, phone | Changing an out-of-office or focus event reset choices made in Google. `statusEvents.js`, `StatusEvents.kt` | Fixed: kept |
| Website | A link on any page could stop the running timer. `launchAction.js` | Fixed: such a link does nothing |

Also fixed: an imported series moved to another day kept the old weekday in its rule; a click on the edge of a calendar
block did nothing; a strange time zone name in a calendar file; the all-day row on a low window; long names beside the
charts; no undo for a timer that made way for another; "only my tasks" as the default for a new ClickUp list on the
phone, as on the PC; an all-day event made by the assistant is free, as in the apps.

## What the second look at these repairs found

Three other reviewers read the repairs before they went out. One critical and one high point, both in the new clean-up of
left-behind series: it could delete a series the user had moved to another calendar, and every series when a column of
the routines database was renamed. It now never deletes because of a calendar, and only when the routine's page
has its columns. Also fixed: a whole day's reminder came right after the start for a task already done elsewhere (it now
waits for the first load); a snoozed task reminder vanished once Notion wrote its time in another way; a source with an
expired sign-in could show another source's tasks; the mini timer dropped the hours of an expired account; the
"sign-in expired" line for Toggl stayed for minutes; a tap on a block's edge tapped through; an all-day event given a
time by the assistant stayed free.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- Small points left on purpose are in GitHub issue 441.

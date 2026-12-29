# Known limits

Small points the audits of December 2026 found and that stay as they are. None loses data in ordinary use: each needs an unusual moment or a
rare setup. They were found over many rounds, so a line may have been fixed since without being taken out here: check it before starting on one.
An audit doesn't need to report them again, unless one turns out to be more serious than written here. A line that gets fixed goes. Moved here from issue 441.

## Series

- **Moving or splitting a series** loses the meeting note and other details that were set on *other* single occurrences. The opened one keeps them.

## Accounts

- A Google Tasks key that is deleted while it is being read can come back. (`worker/src/gtasktimes.js`)
- Changes that wait offline remember whose they are for ClickUp, not yet for Notion.
- After a change of main account, the phone's calendar watcher keeps the old push address until it renews, and a file choice from Google Drive that is still open stays open on the website.

## Repeating events

- A series every two weeks on several days, moved past a weekend, can shift a week for some of its days.
- Splitting a series drops hidden data that other apps stored on it (PC and website).
- Task links move to the new ids before Google confirms the change.

## Offline and settings

- A new item whose answer got lost can't be told from an exact copy made on another device at the same moment.
- An older app that puts a new item at the front of a list drops the items at that place it doesn't know.

## Found in rounds 6 to 19 (all small)

**Calendar and time slots**

- "This and following", or a move to another account's calendar, made offline and later refused by Google.
- Undo of a time slot writes the old times and notes back over what was typed elsewhere. Undo of "Uit de kalender" loses the description, location, reminders and guests.
- A slot of two tasks dissolves, or its last task gets no planning, when the other task isn't loaded.
- After a server error that did save, a task can stand in both slots.
- Moving a whole series: the links stay behind when the step after the move fails.
- Switching a category's calendar back while offline can leave the series deleted until the next change.
- Two open tabs that edit the same item at the same moment.

**Calendar sync**

- The run lock is in KV, so a manual run can cross a planned one.
- An event whose description mentions the label anywhere gets no copy.

**Tasks and projects**

- PC: "Voltooien" in the task panel drops unsaved edits; Android does so when a planning field is invalid. PC: Save clears a planning that was refused.
- One ClickUp list in two projects with different date meanings. Deleting a ClickUp task made offline.
- Settings removes a source by its position after the confirmation, and `createTask` picks one by position.
- Creating the databases of a project or routines that fails halfway leaves loose databases. A retry can make a second meeting note.
- The planning document is never cleaned: about 3000 tasks reaches its 256 KB limit, without a clear message.
- Editing a Notion text or title drops its formatting.

**Routines**

- A count routine's first tick on two devices makes two pages; undo of a count writes the old number; supply is counted twice when a moment is ticked on two devices.
- The routine log stops at 20 pages. A failed delete leaves the history in the trash.
- Android: a reminder for another moment of the same routine, or the pencil, drops an unsaved draft on its screen.

**Timers**

- Stop on the notification of a timer the phone doesn't know yet can lose the notification when offline, right after Android closed the app. (`Background.kt`)
- Offline, the phone doesn't ask for the opdracht at Stop when its list can't load. (`opdrachtOptions`)
- Windows: after "Timer wisselen" with a description of only spaces, the new timer may not start.
- Windows: the stop form saves from the copy it opened with.

**Accounts and server**

- A Notion renewal whose answer is lost: the account has to sign in again.
- Google Tasks times: the sign-in is removed after one refusal, and accepted when the account couldn't be compared.
- Android: a keystore failure clears the sign-ins and the offline queue. A change made less than a second before the app is killed can miss in the offline copy.

**Connector for Claude**

- `all_day` on an event that ends at 00:00; `plan_task` without an end drops the end.
- `start_timer` stops a colleague's only running timer in a shared database.
- `append_description` and `respond_to_invite` don't check for a change in between.
- Routines: a wrong hour on the day the clock changes, and two counts shortly after each other.

## Found in the two full audits (all small)

**Looks on small screens, large text or long words**

- Phone: long Notion status pushes the project off its line; short events and narrow slots cut their title or time; "+3 de plus" and the month and week headers cut at 200% text; routine times ignore the 12-hour clock.
- PC at 320 to 390 px: tab labels and the view switch are cut, logged time shows as "…".
- Widgets: Month 180x180 and Time 110x110 are tight. Tiles on the watch have icon buttons without a spoken name. Watch time totals are cut at 192 dp, and the time picker's label is under the clock.
- First start: the layout jumps once. Settings: the calendar preview and connected choices can be cut.

**Behaviour**

- Phone: a form isn't kept when Android stops the app in the background, and neither are a Google Drive choice and the Notion fields of a new task. (`rememberSaveable` or a small store)
- Phone: a deleted time entry can come back for a moment from a load that was slow; a routine tick can hide behind a late Notion answer.
- PC: the "+" form loses its fields when switching between kinds; undo of a reminder change loses an e-mail reminder. A finished time entry added by hand during a load can be missing until the next one.
- A new item can offer a project whose account isn't connected any more. (`NewKinds.taskTargets`, `WatchData`)
- A Notion deadline with a time in another time zone can show a day off.
- Lists with more than 1000 tasks in one Notion source: older plannings can be cleaned up, and a routine with more than 1000 log pages leaves some behind when deleted.
- Watch: a reminder's button does nothing while the watch is still busy with the last one.

**Server**

- One assistant call can do many Notion requests at once.
- An assistant's `complete_task` doesn't look at a status colour, and the calendar list is asked twice.
- Another app on the phone can cancel a sign-in that is under way (not take it over). Google's newest sign-in protections (PKCE, App Links) would close that.
- `agent-testers.yml` installs the newest Claude Code instead of a fixed version; `screenshots.yml` could ask for fewer rights.

## Found in the audit by Opus (2026-12-23, all small)

- A link to a task inside another task's title is read as the task of its slot. (`parseSlot` on the PC, server and phone)
- Moving a weekly series to another day keeps its old start of the week.
- A change to a series' colour isn't compared.
- PC: the logged time is cut in German at 390 px. The weekly goal shows as untouched when the time entries failed to load.
- Watch: a very full day may not fit in one message.
- Phone: the color picker, a Toggl key being typed and a widget's setup choice are lost when the phone turns. The button to remove a guest is small.

## Found in rounds 1 to 3 of the audits "until two in a row are clean" (2026-12-23, all small)

**Time**

- A project with both a Notion time database and Toggl uses Notion; the settings don't say so.
- After undoing a Toggl entry its panel stays open; the mini timer and the ▶ of a recent Toggl entry restart it another way than the list.
- A timer isn't shown on other devices when somebody else is put in the only person field with a default.
- The watch can add a time entry twice when its first message got no answer.

**Calendar and tasks**

- A title that ends in "(30 min)" is read as a length. (`parseSlot`)
- The phone's event form can't move an event to another calendar. Its own reminders can't be changed offline.
- Notion fields with more than 25 pages or people: changing one can leave out what Notion didn't send. (`keepRest.js`, `KeepRest.kt`)
- The list of opdrachten stops at 500 pages.
- Answering an invitation to a repeating event answers only that day.
- A note that continues a time slot's numbered list is lost.
- Calendar files with a zone called EST, MST or HST that describes other hours.

**Routines**

- A dose ticked off on two devices at the same moment uses the supply twice.
- A reminder on the phone doesn't look again at a tick from another device before it goes off.
- Moving one day of an "always" routine leaves the original day due.

**Settings and accounts**

- Importing a file with only one setting replaces the rest of the setup.
- Changing where a calendar sync writes leaves the earlier copies.
- Task sources says "None" when Notion can't be reached.
- After the data on the server is deleted from the PC, change messages from Notion and ClickUp stay registered for a while, and another device can put part of it back within five minutes.
- Google sign-in asks along the permissions given before. (`include_granted_scopes`)

## Found in round 4 (2026-12-23, all small)

- When Google refuses to delete the old series after a routine gets another calendar, the old one stays next to the new one: delete it by hand.
- Unlinking a routine source or deleting a project leaves its "Altijd inplannen" series in the calendar (on purpose: the routines still exist in Notion).
- Two projects that use one Notion time database: its hours and a running timer show under the first project.
- The same database twice in one project: with an expired sign-in both show all kept tasks.
- A calendar file that changes single days of a series: those changes are left out without a word.
- The assistant can't fill in the opdracht of a time entry.
- Phone: a routine category's length is saved with every key, and the move arrows don't name their row for a screen reader.
- After the PC sleeps, a whole day's reminder can come a few minutes later than the other late ones.

## Found in round 5 (2026-12-23)

Choices for Wim, or a bigger change:

- Travelling to another time zone: moments of an "Altijd inplannen" routine that were planned at home are counted at the wrong hour, on PC, phone and in the assistant. Needs a choice: does a routine follow the clock of the place, or of home?
- Two devices offline that change the same time slot, one of them with an old copy: the last one wins as a whole instead of field by field.

Small:

- Days, name or length changed in Notion itself don't reach the calendar series, and a series write that failed isn't repaired.
- Deleting a routine leaves older past blocks; a series deleted in Google comes back after a tick that changes the stock.
- Website: the "Sign in" button stays off after the browser's Back.
- An emptied or unreadable date or time in the event form is ignored without a word.
- Phone: a push message that comes late can show a timer that was already stopped.
- A change saved by itself in the running timer's panel reaches the phone only at its next load.
- A task with a time of its own inside a meeting may be moved when the meeting moves (not confirmed).
- PC: after a sleep a meeting moved elsewhere meanwhile can show its old time once, and a routine with "Blijven herinneren" shows its missed repeats one after another.
- Offline: editing your copy of a meeting in one account and deleting the copy in the other: the delete can be dropped, with a message.
- A Toggl timer stopped elsewhere stays on screen while another month is shown, when no other one runs.
- Two extra Google accounts with trouble at once: the one that only failed for a moment is asked again at the next refresh, not by itself.

## Found in round 6 (2026-12-23)

- An expired Notion, ClickUp or extra Google sign-in is told to one device only; the others treat the account as disconnected and drop their waiting offline changes. Needs one more note kept on the server, so Wim's OK and a line in the privacy policy.
- Search only covers the loaded weeks (it now says which). Searching in Google Calendar itself would find every appointment.
- Who accepted an invitation is not shown.
- A change that is being sent at the moment the app closes is lost without a message.
- A Google task can be made twice after a lost answer when its date was changed elsewhere meanwhile; the same for past Toggl time.
- A timer that runs over the start of the week: the summary and the week goal count it differently.
- Reminders set more than 15 days ahead can be missed.
- Copies made by calendar sync may remind a second time (suspected).
- A routine made today counts as missed for an earlier time today.
- On the PC, dropping a Google task on an hour without "Google Tasks (advanced)" does nothing and says nothing.
- When a Notion and a Toggl timer both made way and Toggl then refuses the new one, only one of them can run on.
- Leaving a Toggl timer's panel right after Stop can ask about changes that were saved.
- PC: on a narrow task card the planned time is cut off beside a deadline; "+10 more" is cut off in a phone-wide month in German and French.
- Phone: the planning picker of a routine may open again by itself after turning the phone (suspected).

## Found in round 7 (2026-12-23)

- Starting a timer on the PC within a minute of one started on the phone leaves both running. Needs a fresh read before each start, so starting gets slower.
- A tick by hand plus the same workout from Health Connect counts twice. The rules say each adds one: Wim's choice whether that should change.
- Importing settings under another main Google account doesn't find the extra accounts.
- "Removed from the plan" shows when a task only leaves a time slot or a meeting.
- Widgets and the watch can show yesterday's counts after midnight until their next refresh.
- A week that starts on a clock change at midnight (Santiago) runs from 01:00 to 01:00; in half-hour time zones the Tasks list uses yesterday until 00:30.
- The first day of a whole-day series can be read a day off after travelling.
- An event of no length at 00:00 shows on no day; a title of only spaces shows an empty block; very long titles aren't shortened in Tasks.
- Website: the page moves 7 pixels sideways in a window as narrow as a phone.
- A timer entry can briefly show twice after a lost answer (suspected).
- After two task sources of a project were swapped, a failed load can show the other one's tasks until the next load.
- A planned moment of a routine made offline that Notion refuses stays in the calendar as an ordinary event.
- A meeting note made offline for an event deleted elsewhere stays in Notion.
- Phone: when a waiting routine change turns out to conflict during a load, an older day can show the old state for up to six hours.

## Found in round 8 (2026-12-23, all small or rare)

- ClickUp and Toggl webhooks stay after disconnecting on the PC or website, or after signing out on the phone. The server could remove them or answer 410.
- PC: a project time that was just deleted elsewhere can still be used until the next load.
- Undo after saving project time with another project doesn't put the project back.
- Two projects with the same name: new project time counts for the first.
- New > Project time without any project shows a message that doesn't fit; tracking stock with an empty stock disables Create without saying why.
- PC: arrow keys right after clicking the Kalender tab switch tabs.
- "Only my tasks" shows everyone's when Notion doesn't say who you are.
- A new project time stays when planning its task is refused.
- Turning "Hele dag" on and off shortens a range that ends at midnight.
- Toggl: when stopping works but saving a changed field with it is refused, the PC says it stopped and doesn't keep the field.
- Defaults of extra fields that were saved for another field type before 3.17.10 stay until chosen again.
- Renaming a time entry on another device within the same minute in which its creation lost its answer makes it twice.
- A Toggl start whose answer is lost and whose lookup fails too can still be made twice by trying again.
- Unused code: accent colour wiring, `transferMode`, `eventCopyBody`.

## Found in round 9 (2026-12-23, all small or rare)

- A Health Connect count doesn't tick the planned moment of a counted routine.
- A counted routine's moment planned for a whole day still collects that day's later +1s, so dragging it takes them along.
- A routine changed from fixed times to "X keer per week/maand" still shows its old ticks in the calendar.
- A setting switched back after a lost answer, while another device saved in between, can keep the wrong value.
- The assistant's Toggl start isn't looked up after a lost answer (the apps do).
- A time entry started without an answer can be listed twice until the next load.
- Undoing a stop after another Notion timer was started leaves both running.
- A line you typed yourself in a project time, with a Notion or ClickUp link in it, loses the text around the link.
- PC and phone differ when a project time still lists tasks that were planned elsewhere: the PC counts them as left in it.

## Found on 2026-12-29 (round 3)

- Reminders of an event changed offline on the phone are not kept.
- When the very first load of the settings fails, the app looks as if it isn't set up yet.
- Links between meetings and their notes are never cleaned up.

## Found on 2026-12-29 (round 4)

- Phone: a planning form accepts a start in the hour that is skipped in spring, and a timer stopped in it can get a wrong length.
- The assistant can't name the second of the two equal hours in autumn.
- The day total can differ by a minute between PC and phone, from rounding.
- Phone: a routine's schedule history is built on the log that is loaded, so a change made at once after opening can miss older ticks.
- Phone: a background load that Android stops halfway can leave out one change message until the next load.
- A tasks database person without a name shows as an empty choice in the filter.
- The server reads the Google Tasks times' accounts without a lock: two that are connected in the same second can lose one.
- Website: Escape while a form saves closes it; the period title is cut at 1024 and 1280 px; the summary on 390 px wraps in German.
- Website: "20 u in te plannen" shows when the time could not be loaded.
- Phone: Opslaan is active on an unchanged task or time entry; Tijd says "Laden…" where other lists show placeholders.

## Found on 2026-12-29 (round 5)

- PC: a Google task linked to a meeting is written again at every full refresh when Google Tasks (advanced) isn't connected.
- PC: undoing an offline tick may keep showing the tick until the next load (suspected).
- Phone: undoing a routine tick after midnight doesn't give the supply back; a routine whose deletion failed can show its old log.
- Phone: "Klaar" on a routine's notification does nothing, without a message, when Notion isn't connected any more.
- The comparison with the previous period can be an hour off around the clock change; calendar files with a zone named like "GMT+1" can show the wrong hour.
- Server: two phones that sign up for notifications in the same second can lose one; only the last four accounts of one Notion workspace are told
  about changes; a webhook's key never expires.
- Website: Cloudflare Web Analytics may be blocked by the site's own security rules (suspected; the browser console on planner.wim.to tells).
- PC: when Windows can't encrypt, sign-ins are kept unencrypted.
- Website: titles in Planning are nearly gone between 600 and 1100 px in German; "0 min" and "0 van 5" show while loading; month columns shift at 768 px.
- Phone: the time picker is tight on its side; German logged times run together; the sync number is cut at 200% text; filter buttons have no tooltip.
- Phone: the Time widget at its lowest height leaves out the timer and Stop; Now at 110x40 is tight.

## Found on 2026-12-29 (round 6)

- Server: a request's body is read before its size is checked; the website sends no HSTS header (suspected).
- PC, website: the outline of a planned item is faint in light colors, and very light calendar colors look pale in the dark theme.
- Phone: 33 texts in the language files are no longer used; a very fast swipe in Planning can hitch while weeks are added (suspected).

## Found on 2026-12-29 (round 7)

- Calendars or items with the same place in the order can stand differently on the phone and the PC when their names have accents or capitals.
- Phone, offline: after a jump to months that were never loaded, their days look free, and past days of the weeks before stay empty until there is network.
- Phone: Dag and Week opened late in the evening start at the end of the hours, so there is too little left to scroll to move the toolbar away; scrolling up and down again does.
- Taken can show numbers that are too low for a moment while a second source still loads.

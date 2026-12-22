# Full audit, 2026-12-22

Skills: full-audit and visual-ux-development, on the whole repository: the PC app and website
(`windows/`), the server (`worker/`), the phone, watch and widgets (`android/`). Extra attention, as
asked: sync, data corruption, account leaks and data moving between a device and an account. Every
fix came with a test that failed before it. A second review of the fixes themselves found 13 more
cases (S1 to S13).

## Scope

In scope: the source, the PC/web UI with the demo data (`testers/desktop/`), unit tests of all three
parts. Out of scope: planner.wim.to in production, real Google, Notion, ClickUp, Toggl and Firebase
accounts, Cloudflare and Google Cloud settings, load tests, an Android emulator (the phone was
checked in code and with unit tests).

## Gate

| Gate | Final |
| --- | --- |
| `windows: npm run check` | pass, 1103 tests |
| `worker: npm test` | pass, 206 tests |
| `android: testDebugUnitTest lintDebug` | pass, 1383 app tests |
| Screens (PC/web, four sizes, four languages) | 124 pictures, no console errors, no contrast findings |

## Findings

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Calendar sync (server) | Copies could be made twice or deleted after a partly failed run | High | FIXED #423 |
| Accounts (PC/web) | Signing out with two tabs open, or an answer that came late, could leave data of the old account | High | FIXED #424 |
| Accounts (Android) | A restored backup of another account was merged into the account that signed in; late answers and reminders outlived a sign-out | High | FIXED #425 |
| Repeating events | Moving a series to another day only moved its first date; a split lost project, note, place or reminders; ending an all-day series failed on the phone | High | FIXED #426 |
| Events | An event over midnight lost its length when edited; undo of a delete made a poorer copy; calendar files lost the time zone | Medium | FIXED #427 |
| Android | Forms lost input on rotation; other apps could trigger Planner's own tap actions | Medium | FIXED #428 |
| Dependencies | Known holes in vite, semver and Electron | Medium | FIXED #429 |
| Privacy | No way to delete what the server keeps | Medium | FIXED #430 (new function) |
| Services | One "too busy" answer lost a source; ClickUp lists over 100 tasks could stop early; renamed Notion statuses read as done | Medium | FIXED #431 |
| Gap | A new event could not repeat | Medium | FIXED #421 (new function) |
| AI connector | Changing an event could drop its description; long lists stopped at the first page | Medium | FIXED #423 |
| Screens (PC/web) | Six layout faults between 900 and 1200 px and with long texts | Medium | FIXED #432 |
| S1, S2 | Undo of a delete without a connection could lose the event or part of it | Medium | FIXED |
| S3 | A document the server lost was never saved again by a device that had synced it | Medium | FIXED |
| S4 | "Delete your data" dropped waiting changes without saying so | Medium | FIXED |
| S5, S7 | A split from a moved occurrence started on the wrong day; a series lost its own time zone | Medium | FIXED |
| S6 | Phone: a Toggl entry moved its end to the next day without asking | Low | FIXED |
| S8 | A calendar link's own zone lost to UTC | Low | FIXED |
| S9 | PC/web: linked tasks lost their event when it went to another calendar | Medium | FIXED |
| S10 | A calendar sync that ran during "Delete your data" left a record on the server | Low | FIXED |
| S11 | The number of waiting changes stayed behind in a second tab | Low | FIXED |
| S12 | A monthly series moved to a fifth Monday skipped months | Low | FIXED |
| S13 | Phone: an account being disconnected could come back from an older list | Low | FIXED |

## Checked and sound

- Every server route has its guard, and an account only reaches its own records (no id from the
  request picks another account).
- The AI connector's sign-in: PKCE, consent screen, redirect check.
- Two devices that save at the same moment: one writer per account, the second one merges.
- A failed load is never saved as an empty document.
- Electron: sandbox, context isolation, content policy, sender check on every message.
- Android: components, pending intents, backup rules, encrypted sign-ins.

## Open, on purpose

- ~~A new Notion or ClickUp item can be made twice when the service made it but its answer was
  lost.~~ Solved in the second round, below.
- ~~"This and following" gives later occurrences new ids, so a task linked to one of those later
  meetings loses the link. The exception dates of an imported series don't move with the series.~~
  Solved in the fourth round, below.
- Undoing "timer stopped" while another timer runs leaves both running.
- A task planned over midnight can't get another day in the phone's form without a new end.
- At most 1000 Notion tasks per source and 20 pages of ClickUp tasks are read.
- Overlapping short events cut off their text, and the routine history has no day labels.
- Build tools only: warnings for tar, plist and minimatch, which never run in the app.
- Dependabot: #417 (Android libraries) fails its own check, #163 and #164 (Vite 8) are a major
  change, #280 changes the release workflow. None fixes a known hole.

## Ideas, not built

- Moving to Notion's newer API, needed for databases with several data sources.
- Making a Google Meet link, repeating every n weeks or n times, a checkbox or select as "done",
  reopening a task through the AI connector.

## Second round, the same day

A second, independent look at sync, accounts, data loss and the fixes above (PRs #419 to #434). None
of those fixes caused a new problem that was found.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Settings sync (PC/web) | A device that never synced put its empty project list over the account's when a setting changed before the first sync | High | FIXED |
| Offline queue (PC/web) | Waiting changes were dropped as "account gone" when the main Google sign-in had expired | High | FIXED |
| Offline queue (all) | A Notion page, ClickUp task or Google task whose answer was lost was made twice | High | FIXED |
| Offline queue (all) | Such an item or event came back after deleting it offline; a moved event stood in two calendars | Medium | FIXED |
| Offline queue (web) | A "timeout" from the server showed an error instead of waiting, so trying again could double the item | Medium | FIXED |
| Calendar sync (server) | An event that mentioned the sync label anywhere could be deleted as a leftover copy | Low | FIXED |

Not tested with a real account or device: the lookups run against imitations of Notion, ClickUp and
Google Tasks that follow their documentation. Left open: a lost item that someone changed in the
service before the app is back is made again; the check "changed elsewhere since" uses the device's
clock, so a clock that is minutes wrong can let the wrong change win; two website tabs that are both
offline share one copy of the settings, so the last one to save it wins.

## Third round, the same day

Three fresh reviewers (sync and server, offline and data loss, accounts) looked at the code with the
fixes of the second round in it, without its findings. No leak between accounts on the server.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Offline queue (all) | A timer started on a bad connection was still made twice: Notion drops seconds (gap in the second round's fix) | High | FIXED |
| Routines (all) | A tick made offline counted twice after it was sent, and later ticks failed | High | FIXED |
| Offline queue (all) | An older change without an answer was written over a newer one | High | FIXED |
| Offline queue (Android) | A change that was being sent while signing out could wait in the next account's queue | High | FIXED |
| Settings sync (server) | After "Delete your data" another device never saved its settings again | Medium | FIXED |
| Calendar sync (server) | All-day copies doubled or deleted between calendars in different time zones | Medium | FIXED |
| AI connector (server) | Changing or deleting could hit a whole series | Medium | FIXED |
| Calendar sync (server) | A run that ended just after Off could put the sign-in back | Low | FIXED |
| Sign-out (Android) | Names of people and the Time list of the old account stayed in memory | Low | FIXED |
| Website | A second tab kept the temporary id of an item another tab had sent | Low | FIXED |

Solved in the fourth round: a settings change made offline is lost when its tab closes and another
offline tab saves later.

## Fourth round, the same day

Four fresh reviewers (offline queue, synced documents and server, accounts, repeating events and the
new event options of #438), each finding with a failing test. This time the shared causes were fixed.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Offline queue (all) | A change made on another device was undone, or the change made here dropped, because the queue compared clocks instead of what was changed | High | FIXED |
| Offline queue (all) | A lost answer to a change, move or delete was taken for somebody else's change; a deleted event stayed | High | FIXED |
| Offline queue (all) | A temporary id could end up in Google or Notion for good, so a link or slot pointed nowhere | High | FIXED |
| Offline queue (all) | A server error after an item was made could make it twice | Medium | FIXED |
| Timer (all) | Stopping undid the text, start or end changed on another device meanwhile | High | FIXED |
| Settings sync (all) | Two devices that changed sources or fields of one project: one change was lost | High | FIXED |
| Settings sync (all) | An older app removed what a newer app had stored; new defaults counted as a change made here | High | FIXED |
| Settings sync (website) | Two offline tabs overwrote each other's settings | Medium | FIXED |
| Server | An account that signed in again got another id, so its projects lost their account; a fresh sign-in could be deleted right after it | High | FIXED |
| Accounts (all) | Signing out in the middle of an action could put plans of the old account in the next one's | High | FIXED |
| Accounts (all) | After replacing the first Notion or ClickUp account, waiting changes and new tasks went out under the wrong person | Medium | FIXED |
| Repeating events (all) | Moving or splitting a series: task links and notes lost, deleted days came back | High | FIXED |
| Repeating events (all) | "Does not repeat" put the first occurrence's time and text over the chosen one | Medium | FIXED |
| Repeating events (all) | A repeating event made offline and moved, or deleted and undone, lost its rule or days | Medium | FIXED |
| AI connector (server) | A timer could be stopped before it started | Low | FIXED |

### What kept producing them

1. The queue guessed from clocks who changed what. It now compares the fields themselves.
2. Temporary ids are plain texts, copied into other services. A write that names one now waits.
3. Google puts the start time and the series into the id of an occurrence. One function per platform
   now says how ids change, and every link goes through it.
4. The first account of a service is always called "0", whoever it is, and what belongs to an account
   is cleared by a list kept by hand.
5. Whole documents are exchanged, by apps of different versions.

## Fifth round, the same day

Four fresh reviewers went over the fourth round before it went live. They found four serious problems,
three of them made by the fourth round itself. Every fix has a test that failed before.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Offline queue (all) | A new item was dropped when another one with the same name was made or deleted around the same time | High | FIXED |
| Offline queue (all) | An event sent again under its own id (undo of a delete, a routine's series) was dropped because it was there already | High | FIXED |
| Timer (Windows, website) | A timer with a filled in required field couldn't be stopped | High | FIXED |
| Repeating events (all) | Moving a monthly or yearly series over the end of a month put it on the wrong day and lost its links | High | FIXED |
| Offline queue (all) | A rename and a delete made offline still deleted an event that was changed elsewhere later | Medium | FIXED |
| Offline queue (all) | Only another time zone, the same moment: not sent | Low | FIXED |
| Timer (all) | Text typed at Stop was lost when the timer had been stopped on another device | Medium | FIXED |
| Repeating events (all) | A day added by hand was in both parts after a split, or stayed after deleting this and following | Medium | FIXED |
| Settings sync (website) | Two open tabs: one could show, and then save, an older version | Medium | FIXED |
| Accounts (server) | A sign-in disconnected, deleted or replaced during its renewal came back | Medium | FIXED |
| Accounts (Android) | A call that was still under way when somebody else signed in could be repeated with the new account | Medium | FIXED |

A last check of only these fixes found nothing serious, and five smaller side effects in the offline
queue and the move of a series; those are fixed too.

What stays open is in the issue "Planner audit: what is left after five rounds".

## Sixth round, the same day

A fresh look at the rebuilt accounts and server storage (3.16.0), the move of existing data to it, and
older app versions against it. The move and older versions were sound. One serious problem, from before
the rebuild. Every fixed item has a test that failed before, except the Android guard.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Accounts (Windows, website) | An account disconnected while the server couldn't be reached and then connected again was disconnected on every device at the next sync | High | FIXED |
| Accounts (server) | An extra account connected before 3.15.1 gets another id when it is disconnected and connected again, so its projects lose it. The server didn't know the old id any more; it now keeps it (Wim's choice) | Medium | FIXED |
| Accounts (Windows, website) | An account connected or disconnected while a sync was under way could disappear or come back until the next sync | Low | FIXED |
| Server storage | When something was saved or deleted while an older version was being copied to KV, the backup copy could stay old | Low | FIXED |

## Seventh round, the same day

Four fresh reviewers (server, accounts and settings sync, offline queue, Android) read 3.16.1 and the
fix after it. Two serious problems, both from before the rebuild. Nothing writes to the wrong account.
Every fix has a test that failed before, except that the phone's screens use it (Android).

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Routines (all) | An "Altijd inplannen" series that wasn't among the loaded events was written again as from today: its past blocks and changes to single days disappeared, without anyone changing the routine (looking three months back was enough) | High | FIXED |
| Phone | Leaving the app right after a change could stop that change halfway, without a message | High | FIXED |
| Timer (all) | Changing the start of a timer that was stopped on another device meanwhile removed its end | Medium | FIXED |
| Planning (website) | Two changes in one go could undo what another open tab had just saved | Medium | FIXED |
| Google Tasks times (server) | An account connected while Google refused another one was forgotten | Low | FIXED |
| Server storage | A delete that was interrupted could come back after a day | Low | FIXED |

## Eighth round, the same day

Four fresh reviewers (server, PC and website, Android, the fixes of the seventh round). Two serious
problems: one from before the rebuild, one made by the seventh round's own fix and caught before it
went live. Every fix has a test that failed before.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Time slots (all) | Two devices changing the same slot: the second wrote its own list of tasks, so a task the other had just added disappeared from the slot, and one it took out came back | High | FIXED |
| Timer (all) | Changing the start just before Stop: the check of the start could land after the stop and take the end away | High | FIXED |
| Time slots (all) | A note typed in a slot in Google Calendar was removed at the next change | Medium | FIXED |
| Timer and routines (all) | Saving a form wrote every field, so it undid what another device had changed in a field nobody touched here | Medium | FIXED |
| Routines (all) | Changing something the calendar doesn't show (a reminder, the stock) still wrote the series again | Medium | FIXED |
| Planner connector (server) | `update_event` and a late start push worked from an old copy | Medium | FIXED |

## Ninth round, the same day

Four fresh reviewers again. Three serious problems: one from before the rebuild, two made by the
eighth round's fixes and caught before they went live. Every fix has a test that failed before.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Making things (Android) | When a connection dropped after a new task, page or timer was sent, the network library sent it again by itself: it could be there twice | High | FIXED |
| Routines (all) | Changing one time of an "Altijd inplannen" routine without a connection: the old time went and the new one was never written | High | FIXED |
| Time entries (PC, website) | "Ongedaan maken" after saving a time entry could say it was done and write nothing | High | FIXED |
| Time entries (all) | Text typed back while its autosave was still being sent was not saved | Medium | FIXED |
| Routines (all) | A routine that counts added one to the number known here and so took away what another device had counted | Medium | FIXED |
| Timer (Android) | Tapping ▶ on an old entry twice started two timers | Medium | FIXED |
| Planner connector (server) | Moving a timed event with only days made it an all-day event; one timer in a database shared by two projects counted as two; a write that timed out read as not done | Medium | FIXED |

## Tenth round, the same day

Four fresh reviewers again. One serious problem, mostly made by the ninth round's fix and caught before
it went live. Every fix has a test that failed before.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Routines (Android) | A phone that had only reloaded its calendar put back an "Altijd inplannen" series the PC had just taken out (another time, paused) | High | FIXED |
| Routines (all) | A tick or "Aangevuld" wrote the supply from the number known here and so took away what another device had changed | Medium | FIXED |
| Routines (all) | A tick made while the routines were loading showed as not ticked; ticking again made a second page | Medium | FIXED |
| Routines (Android) | Two quick +1's on a counting routine could count once | Medium | FIXED |
| Settings and planning (all) | A change undone after the answer to its save got lost came back | Medium | FIXED |
| Planner connector (server) | A write whose connection dropped said "try again"; an answer cut off half-way was read as an empty event and written over; a tick whose supply update failed read as not ticked | Medium | FIXED |

## Eleventh round, the same day

Four fresh reviewers again. The server and the ninth and tenth rounds' fixes had no serious problem;
the phone had one, from before the rebuild. The fixes have tests; the time screens themselves (Compose, React)
and the order of the watch's switch are only covered by reading.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Time entries (Android; Toggl also PC and website) | A timer's screen that was open while the timer was stopped on another device saved the time of when it was opened as the end | High | FIXED |
| Routines (all) | Changing a routine, or its category's calendar, on a device that hadn't loaded another device's new time or pause wrote the old "Altijd inplannen" series again | Medium | FIXED |
| Routines (all) | A stock typed in the form and a tick at the same moment: one of the two was lost | Medium | FIXED |
| Routines (PC, website) | The supply could be written as -1 when the routines were loaded anew during a tick | Medium | FIXED |
| Time slots (all) | A slot with a note of your own was deleted when one task was left in it | Medium | FIXED |
| Toggl (all) | Undoing a stop lost the entry's tags | Medium | FIXED |
| Watch | Switching timers stopped the old one before it was sure that the new one could start | Medium | FIXED |
| Planner connector (server) | Starting a timer stopped every running timer, and a timer that couldn't be read counted as "nothing runs" | Medium | FIXED |
| Settings (PC, website) | A new Notion source whose fields couldn't be read was kept as having no date fields | Low | FIXED |

## Twelfth round, the same day

Four fresh reviewers. The server and the eleventh round's fixes on it were clean; the phone and the PC
had one serious problem each, both from before the rebuild (the Toggl half of the second is a gap in the
eleventh round's fix). The fixes have tests; the forms themselves and the watch's check only by reading.

| Area | Finding | Severity | Status |
| --- | --- | --- | --- |
| Routines (Android) | "Done" or "Skip" on a routine's reminder after midnight saved nothing and showed no error | High | FIXED |
| Time entries (PC, website) | Changing the start of a running timer also moved a hidden end; stopped on another device, that end was saved over the real one | High | FIXED |
| Meetings (all) | A task taken out of a meeting on one device was planned back at the meeting's time by another that still had the old link | Medium | FIXED |
| Events (all) | Adding a file dropped one attached on another device | Medium | FIXED |
| Tasks (all) | Changing a Notion date that runs over several days erased its end, and undo didn't bring it back | Medium | FIXED |
| Routines (all) | A change made offline brought back an "Altijd inplannen" series that another device had ended since | Medium | FIXED |
| Planner connector (server) | Several ticks of a counted routine at the same moment counted as one | Medium | FIXED (`amount`) |
| Time slots (all) | A task title with a line break grew the slot's text with every save | Low | FIXED |
| Watch | Starting an entry of a project without time tracking stopped the running timer first | Low | FIXED |

## Thirteenth round, the same day

Four fresh reviewers: **no serious problem**. The server was clean. Fixed, all medium or small:

- A file added to or removed from an event while an earlier change of it still waited for the
  connection was lost or came back (made by the twelfth round's fix, never live). The undo of an added
  file also removed a file another device had attached.
- **Splitsen** worked from the copy shown: a note or task another device had added went along with the
  slot. It now reads the slot first, and a slot with text of your own stays, without tasks.
- The routine panel on the PC: when a later step was refused, Opslaan again repeated the steps already
  saved (a second "done" page, planned twice). Clearing only the end time ended the save without a message.
- Two quick taps on play in a widget or on the watch started two timers.
- Two quick ticks of one moment on the phone made two pages. "Done" after midnight on a reminder of the
  evening before didn't lower the supply.
- Undo was offered for a slot change Google had refused, and for a running Toggl timer (it could take
  away an end set elsewhere).

## Fourteenth round, the same day

Four fresh reviewers. The server was clean; one serious problem on the PC and the phone, from before the
rebuild:

- **Giving a routine a category could remove the categories of all routines.** A device remembers whether
  the routines database has the Categorie column. One that had seen it without the column "added" it again
  before saving, with an empty list of options, which tells Notion to remove every option. Only for a
  database that got the column later; one made by Planner has it from the start. The column is now looked
  for again first, and never sent with a list.

Smaller, also fixed:

- A moment ticked on two devices (two pages) marked the routine's next moment of that day done too.
- Linking a count routine to Health Connect counted days again that were ticked by hand.
- A task dropped on a slot that was gone or refused left its old slot or meeting (it goes back now).
- The undo of an added file could remove a file loaded from another device after it.
- The routine panel said a moment was moved back when it wasn't, after a save that failed halfway.

## Fifteenth round, the same day

Four fresh reviewers. The server was clean and nobody found anything serious. Smaller, all fixed:

- PC: a calendar file, an event link or a notification opened over a half-filled form closed it without
  "Wijzigingen weggooien?", and so did moving a whole series or deleting a time entry elsewhere on the screen.
- PC: a task dropped on a slot deleted on another device left its own slot (Google answers such a write as
  if it went well), and a refused drop put an older copy of that slot back, over a note or time changed
  elsewhere. A task now leaves its old slot only once the new one has it, on the PC and the phone.
- Phone: another opdracht on a running timer was lost when its screen was closed; it is saved at once now.
- Phone: Stop in a Toggl timer's screen, and "Voltooien" in a task's, threw away what was typed there.
- Phone: "Geschiedenis ophalen" could count an activity twice while a routine's history was still loading.

## Sixteenth round, the same day

The server was clean again. One serious problem, older than the rebuild, in two places:

- **Phone: a reminder tapped over an open form.** With an event being made or changed on the screen, tapping
  another event's reminder (or a widget or shortcut) changed the form's target but kept its text: Save then
  wrote that text over the other event. The same with a stopped time entry and the running timer's
  notification. Such a target now asks "Wijzigingen weggooien?" and opens as a new form.

Smaller, all fixed:

- Two tasks dropped on each other whose new slot Google refused, and (PC) a task linked to a meeting whose
  new time was refused, had already left their old slot. The new place is written first now.
- A guest added or taken out on another device was put back by a change to the guest list here, and guests
  who are in the series but not in one occurrence were removed from all of them. Only the change is written.
- PC: a Stop that needs input closed a half-filled form without asking; what was typed while a save was
  being sent stayed on the screen but was not saved; the undo of a task added to a slot left it in the slot;
  a linked meeting didn't show in the task's panel.
- Phone: "Voltooien" didn't wait for the planning changed in the same form; stopping a Toggl timer from its
  form saved the edit first and could then fail to stop; the opdracht put back to its first choice wasn't
  saved; a routine's history asked for during a load wasn't loaded.

## Seventeenth round, the same day

The server, the PC app and the phone app had nothing serious. The review of round 16's fixes had one, made by
that round and never released:

- **A guest whose invitation still waited to be sent was dropped by the next guest change** (and one just
  removed came back): the new "write only the change" compared with Google's list, which didn't have the
  waiting change yet. While a change of the event waits, the list as shown is used, as for attachments.

Smaller, all fixed:

- PC: a guest added elsewhere while the form was open was removed when the event was refreshed before saving.
- PC: a routine moment ticked in the list while its panel was open was logged, and its stock used, twice.
- PC: ▶ on a task could replace a half-filled new timer form when the running timer's stop needed input.
- Phone: undoing a routine's change also took back what another device had changed in it.
- Calendar sync: a moved event got a new copy, so a task linked to the copy stayed at the old time. The copy
  moves along now. In a shared calendar the label of another person's copies is no longer taken over.
- Connector: `update_event` can't replace the description of a sync copy (the sync would make a second one),
  and `start_timer` reads the time zone before it stops the running timer.

## Eighteenth round, the same day

Nothing serious. Smaller, all fixed:

- Calendar sync: an event switched between timed and whole-day no longer got its copy updated (Google refused
  it on every run). An event that had just ended could be copied back into its own calendar when a sync in
  both directions has a buffer after the event.
- Connector: `update_event` answered "updated" for a sync copy that the next run changed back. Only a copy's
  reminders can be changed now. Moving a time slot says that its tasks keep their times.
- PC: saving an event twice shortly after each other could remove a guest added elsewhere; a form was emptied
  when the window switched to the small timer view; an answer that came late closed the panel opened after it;
  a stopped time entry, a Toggl entry and the "Stoppen" form closed without asking about unsaved changes;
  "Opnieuw proberen" on a failed stop used the time of the retry; a routine set back to open and then to done
  in one form could be refused.
- Phone: what was changed since the last refresh was missing from the offline copy when Android stopped the
  app, so "Stoppen" on the notification did nothing for a timer just started, and the next offline change of
  a time slot was built on the old slot. The copy is saved a second after every change, as on the PC.
- Phone: ▶ in an open task, event or time entry threw away unsaved changes, and an event's own reminder
  tapped while its form was open could let the form write back older values. "Passend maken" reported success
  when Google had refused it.

## Nineteenth round (the extra round after a clean one)

Four fresh reviewers. Nothing serious. Fixed:

- Server: with calendar sync, a cancelled day of a series and a day that just came into the window
  were taken for one moved meeting (from round 17, never live). The cancelled day's copy moved to
  the far end of the window, and an open task linked to it went along. An occurrence's copy now
  only moves when it stood at that occurrence's original time.
- Windows and website: a load of the times that began before a running timer's text was saved
  brought the old text back in the open form.
- Windows and website: a late answer of Toggl closed another form.
- Android: the kept option lists of a timer's fields were gone after every load, so a stop without a
  connection didn't know them.

What stays open is in issue 441.

## Twentieth round, with fresh eyes

The server, the sync and the accounts were clean. Two things that lost data, both older than the rebuild:

- **Changing or pausing an "Altijd inplannen" routine removed its past blocks from Google Calendar.** It was
  listed as a small open point. The past now stays, as events of its own.
- **Phone: typed text could go without a question**, the same kind as round 16. A timer that started (▶ on a
  widget while another timer ran) closed a task with unsaved changes. A widget's "+", or a task tapped in an
  event that lay over it, replaced the open form. Now the form stays, or Planner asks first.

Smaller, fixed: on the PC ▶ on a task replaced a time entry or a new timer with unsaved changes; on the phone
the pencil of a routine dropped a name or plan that was not saved.

## Twenty-first round, focused on sync, accounts and lost data

Four new reviewers who saw only the code. Nothing that loses data in ordinary use. Fixed:

- Windows and website: with more than one ClickUp workspace, tasks of a space or folder vanished (also from
  the offline copy) when ClickUp couldn't be reached, and old plannings of them could be cleaned up.
- A daily count ticked on a planned block of another day counted for today, on every device.
- Android: a routine tick taken back on another device stayed for up to six hours, and one more on it was refused.
- Android: a project's name, its weekly goal and a routine's name were put back to the old value when they
  were changed elsewhere while their page was open. A project's name typed right before Back was lost. The
  PC's project name had the first of these too.
- Android: a running timer's start or extra field changed right before closing was not saved.
- Android: turning the phone set a new time slot's calendar and Busy/Free back; after zooming the calendar a
  tap could start a new item at the wrong hour.
- Windows and website: the only Toggl workspace looked chosen but was not saved.
- Claude's connector: a period with more than 300 entries gave a total that was too low without saying so,
  and a streak stopped at 500 log pages.

## Still open after both rounds

Fixed afterwards, on the same day (`docs/decisions.md`, "The root causes behind the last sync bugs"):
account ids are never used again (4), and the settings and sign-ins are kept in storage that always
answers with the latest version. Still open, low: a website event form in a foreign time zone during
the hour the clock skips.

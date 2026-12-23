# Full audit of Planner, 2026-12-22

Nine new reviewers, who were not told what earlier rounds had found, checked five areas: functional bugs,
screens, architecture, security and performance. Every finding below was checked again before it was fixed.
Scope, baseline and threat model: [scope.md](scope.md).

| Severity | Found | Fixed | Open |
| --- | --- | --- | --- |
| Critical | 1 | 1 | 0 |
| High | 3 | 3 | 0 |
| Medium | 38 | 37 | 1 (proposal) |
| Low | about 50 | about 25 | the rest in issue 441 |

## Critical and High

| Id | What went wrong | Where | Status |
| --- | --- | --- | --- |
| C1 | The watch app closed at start when its language or clock differs from the phone app's | `wear/.../PhoneLook.kt` | FIXED |
| H1 | The watch's timer screen showed no Stop button | `wear/.../ui/App.kt` (`TimerScreen`) | FIXED |
| H2 | A ClickUp deadline without a time got one (04:00 or 00:00) on the phone, and planning it wrote that time | `ClickUpClient.kt` (`dueMoment`) | FIXED |
| H3 | A timer started or stopped on the phone during a refresh disappeared, or ran on, until the next one | `PlannerRepository.kt`, `ListEdits.kt` | FIXED |

## Medium, fixed

- **Server:** an account later in the list was never synced when the budget ran out; one failing account
  could count as done; clearing copies said "done" when Google refused; "Google can't be asked now" was
  answered as "signed out"; the connector read only the first 2500 events; long texts could take seconds.
- **GitHub:** tests ran with a token that can write to the repository; actions of others were not pinned to a
  fixed version. Emulator results are published by a separate job now.
- **PC and web:** the end date of an all-day event wasn't shown; starting and stopping a timer without a
  connection could leave two; the routine log was put back in the wrong order after an undo; loading lists said "nothing here";
  dark placeholders were hard to read; closing a timer's form within a second lost the last words.
- **Phone:** a second tap could start two Toggl timers; a start from a widget or the watch skipped the
  fields a project requires; an .ics file with an absurd length stopped the import; a failed save in project
  settings kept its error; at 200% text size the day, week and month views, the bottom bar and the timer
  widget cut their text off; the month's last week stood behind the timer.
- **Watch:** another app could press a reminder's button; a form was empty after the app was recreated.

## Low, fixed

Times in Arabic digits in what is sent to Google; Health Connect history marked as read without permission;
the Day widget an hour off when the clock changes; permission warnings that stayed after giving it; "no notes"
shown when notes couldn't be loaded; a series without its category's colour on the phone; the connector
saying "no such task" when a service couldn't be asked; and small fixes to rows, menus and screen readers.

## Hostile review of the fixes

`/code-review` and a separate reviewer read the whole change. No Critical or High. They found ten slips in the
fixes, all repaired: among them the new-timer form that could stay busy, a calendar sync that could still run
for an account that had just turned it off, place suggestions that could stay away after a hiccup at Google,
and emulator results that weren't published when only one part ran.

## Verified sound

- **Accounts:** two test users can't read or change each other's settings, planning or sign-ins; ids are
  never reused; signing out clears what the device keeps; sign-ins are encrypted on the server and stored
  with `safeStorage` and `EncryptedSharedPreferences`.
- **Sync:** merge rules on both platforms, the offline queue, retries, deletions made on another device.
- **Calendar:** recurrence, whole-day events, time zones, clock changes, reminders.
- **Electron:** isolation, sandbox, CSP, navigation and permission blocking, fuses, the updater.
- **Scanners:** gitleaks (only the public Firebase key), OSV (only build tools, not in the apps), semgrep
  (150 leads, nothing beyond the watch finding), zizmor (the workflow findings above). `Gradle` libraries were not scanned.
- **Performance:** first screen in 0.16 s, 1.8 s on a slow PC and line; Taken with 510 tasks opens in about
  0.3 s; no growing memory after 50 week switches.

## Proposals

- One Medium stays open: changing an "Altijd inplannen" routine without a connection still loses its past
  blocks in the calendar. It needs a new kind of queued change (issue 441).
- Colour contrast of short texts on mid-tones in the month and check circles would change how the calendar
  looks, so it is left for a decision (issue 441).

## Only checkable in the live setup

- Cloudflare: `STATE_SECRET` long and random, `NOTION_WEBHOOK_SECRET` set, rate limits on `/auth/*`, `/mcp*`,
  `/tokens*` and `/places/*`, HSTS on.
- Google Cloud: `PLACES_API_KEY` limited to Places with a quota, Android keys limited to the apps, redirect
  addresses limited to Planner's, the Firebase account limited to sending messages.
- GitHub: two-step sign-in, `main` and `v*` tags protected.
- A real phone, watch and Windows PC, and real Notion, ClickUp, Toggl and Google accounts.

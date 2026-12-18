# Notification audit, 2026-12-18

Why: Wim turned off Google Calendar's own notifications, so Planner's reminders must not be missed.
Scope: only the notification path. That covers the phone's reminder alarms, restore and receivers, the watch's own alarms, the server's change pushes (FCM) and the PC/website reminders. Production hosts were not touched. Everything was checked by reading code and running unit tests.

## Gate

| | Before | After |
| --- | --- | --- |
| Windows `npm run check` | green | green (1023 tests) |
| Worker `npm test` | 177 pass | 178 pass |
| Android `RemindersTest`, `NotifyRestoreTest`, wear compile | green | green (CI runs the full suite and lint) |

## Findings

| id | area | title | severity | status | where |
| --- | --- | --- | --- | --- | --- |
| N1 | PC/web | A moved or renamed event or task kept its old reminder: it fired at the old time and showed the old time, and the new time never came, because the timer was keyed by an id with no time in it | Critical, CONFIRMED | FIXED (timer set again when time or text changes; moved later after it showed, it comes again) | `windows/src/lib/notify.js` createNotifier |
| N2 | PC/web | A reminder whose moment passed while the PC slept or Planner was closed was lost; Android already shows it late | High, CONFIRMED | FIXED (same late rule as Android, shown ids kept in localStorage, a missed 15 s tick reschedules) | `notify.js` buildSchedule, `store/useStore.js` |
| N3 | Phone + PC/web | Late rule: an earlier reminder of an item that never showed came after the later one had shown (two reminders for one meeting) | Medium, CONFIRMED | FIXED (only the latest passed one, and not when it showed) | `Reminders.build`, `notify.js` |
| N4 | Phone | Reminders were planned again only by the refresh job, which needs a network and can wait hours in Doze; the alarms reach 2 days and 64 ahead, so a phone offline for a weekend, or a busy day past 64, ran out of reminders | High, CONFIRMED | FIXED (a renew alarm every ≤6 h and at the last alarm when not all fit, from stored data) | `Alarms.schedule`, `Reminders.renewAt`, `ClockReceiver` |
| N5 | Phone | An exception while working out a reminder's buttons, or from the watch link, crashed the receiver before the notification was posted | Medium, CONFIRMED (reachable; no crash seen) | FIXED (buttons and watch link guarded; plain notification as a fallback) | `ReminderReceiver` |
| N6 | Phone | Allowing exact alarms later left the existing alarms inexact until the next change | Low, CONFIRMED | FIXED (manifest receiver for `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`) | `ClockReceiver`, manifest |
| N7 | Watch | The reminders file was rewritten in place while an alarm could read it on another thread; a half-written file meant an empty list and a lost reminder | Medium, SUSPECTED (race) | FIXED (AtomicFile, one lock for receive/schedule/fire) | `WatchAlarms` |
| N8 | Watch | One notification that failed to post stopped the others due in the same alarm | Low, SUSPECTED | FIXED | `WatchAlarms.fire` |
| N9 | Watch | Without exact alarms, which the watch can't grant (it has no screen for it), a reminder can come up to an hour late in Doze, or be dropped past `LATE_MS`, while the phone already kept its copy off the watch | High, CONFIRMED | FIXED (Wim chose `USE_EXACT_ALARM` on phone and watch, follow-up PR) | `wear/.../WatchAlarms.kt` |
| N10 | Server | Change messages expired after 10 minutes in FCM, so a phone without a network for a while kept old reminder times until its next refresh | Medium, CONFIRMED | FIXED (TTL 24 h for calendar/tasks/time; one per collapse key) | `worker/src/push.js`, `fcm.js` |
| N11 | Server | One 5xx/429 from FCM or the token endpoint lost the change silently, and Google got 200 | Medium, CONFIRMED | FIXED (one more try, a warning log, 503 to Google when Firebase can't be reached so it resends) | `push.js` sendToAccount, handleCalendar |
| N12 | Server/phone | A calendar channel that Google ends early is only renewed in its last day | Medium, SUSPECTED | OPEN (renew alarm N4 keeps reminders right from stored data; refresh still runs) | `CalendarWatcher` |
| N13 | PC/web | While the window is in the tray, tasks are not reloaded, so a task planned on the phone gets no PC reminder until the window opens | Medium, CONFIRMED | OPEN (design choice to limit API calls; the phone does remind) | `windows/src/lib/poll.js` |
| N14 | PC/web | Routine reminders missed while the PC slept didn't come late (the phone's did) | Medium, CONFIRMED | FIXED (`lateRoutines`, the same rule as Android's NotifyRestore.lateRoutines) | `notify.js`, `useStore.js` |
| N15 | Server | High-priority pushes that never show a notification may be downgraded by FCM | Low, SUSPECTED | OPEN (renew alarm N4 limits the impact) | `push.js` |

## Checked and sound

- Phone: alarms are exact when allowed, with a fallback. PendingIntents are unique per reminder id and action. Reboot, app update, clock and time zone changes all reschedule. Snoozes and showing notifications come back after a reboot, a stop or a crash (PR 354). Channels are IMPORTANCE_HIGH. The receiver uses `goAsync` with watch timeouts (4 s + 2 s) inside the broadcast limit.
- Watch: dedup by parts. Boot is handled. Held-back reminders are shown up to an hour late.
- Server: channel tokens are HMAC-signed and checked in constant time. FCM token refresh re-registers. Only `UNREGISTERED` removes a phone. Changes use HIGH priority and a collapse key.
- PC/web: no timer overflow (24 h window). Times are absolute, so summer time and zone changes are handled (15 s zone check). One failing notification doesn't stop others. Closing to the tray keeps reminders running.

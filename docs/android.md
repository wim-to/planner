# Android app

Planner for Android (`android/`, Kotlin, Jetpack Compose, Material 3) follows the same product
rules as Windows and the website ([planner-spec.md](planner-spec.md)) and reads and writes the
same synced documents. It calls Google Calendar, Notion and ClickUp directly with your own
sign-ins, and the Planner server only for sign-in, the Notion and ClickUp sign-ins it keeps per
Google account, and the two synced documents.

## Components

| Component | Package / file | Responsibility |
|---|---|---|
| `PlannerApp` | root | Creates the accounts, the repository and the stores; starts the notification channels, the background watcher and the periodic refresh |
| `MainActivity` | root | Compose host. Handles sign-in links (`planner://auth`, `planner-debug://auth` for Dev), the `open` extra from notifications and widgets, and text shared from another app |
| `Accounts`, `Auth` | `data/auth` | PKCE sign-in through the server for Google, Notion and ClickUp, token renewal, "sign in again"; several accounts per service: the main Google account (`main`) on the phone, every other account (extra Google accounts, Notion, ClickUp, Toggl; id `0` or `a` + 10 characters) added on and taken from the server (`TokenServer`, `data/api/TokensClient`). API clients pick the account with `account(acct)`; `AccountGroups` (`data/model`) tells which Google account a calendar belongs to |
| `GoogleCalendarClient`, `GoogleTasksClient`, `NotionClient`, `ClickUpClient` | `data/api` | The four APIs: paging, retries, parsing (reminders, recurrence, video links, RSVP), task creation |
| `SyncClient`, `DocSyncer` | `data/api`, `data/repo` | The synced `settings` and `planning` documents: offline copy, debounced save, merge on a 409 |
| `PlannerRepository` | `data/repo` | Loads the visible days from every source, keeps the last good data per source, writes plans, slots, events and time entries, emits notices with undo |
| Plain logic | `data/model` | Settings codec, slots, membership (slot and meeting tasks), planning, time tracking, reminders, recurrence, agenda and search, Notion property edits. No Android types; unit tested on the JVM |
| `PlannerViewModel` | `viewmodel` | Screen state as `StateFlow`: view and date, the 60 s refresh, dialogs, timers, notices |
| UI | `ui/` | Calendar (day, 3 days, week, month, planning), Tasks sheet or pane, dialogs, settings, onboarding, search, drag and drop, the Tijd screen (`ui/time/TimeScreen.kt`: Lopende timers, Recent); "+" (FAB menu, or a bottom sheet at a tapped free time) is the only way to make something new, forms are bottom sheets (`InputSheet`) or full screens |
| Notifications | `notify/` | Alarms for reminders, the ongoing timer notification with Stop, the periodic background refresh, the boot receiver, timer pushes from Windows and the website (`TimerPushService`, Firebase Cloud Messaging) |
| Timer pushes | `data/repo/PushRegistrar.kt`, `data/api/PushClient.kt`, `data/model/RemoteTimer.kt` | Registers the phone's Firebase push token with the Planner server while signed in with Google; applies a pushed timer to the loaded entries ([architecture.md](architecture.md#timer-notifications-on-the-phone-firebase-cloud-messaging)) |
| Widgets | `widget/Widgets.kt` | Planning, Agenda en taken, Taken, Nu, Dag, Week, Tijd, Maand and Routines home-screen widgets (Glance) |
| Phone calendars | `data/repo/DeviceCalendarStore.kt`, `data/model/DeviceCalendars.kt` | Reads the phone's own calendars through Android's Calendar Provider (read only), when turned on in Settings |

## Flow

- **Start:** the first run shows the setup steps (Google, calendars, slot calendar, Notion or
  ClickUp, first project). After that the calendar opens on the last view and date.
- **Loading:** the whole month around what is shown (from the week before to the week after) is
  loaded from Google Calendar, Notion and ClickUp in parallel, so switching between day, 3 days,
  week and month, or moving inside that stretch, shows what is loaded at once without a new load.
  Weeks loaded before stay next to it (up to 400 days of events, 120 of tracked time), and the events of
  the three months before and after load in the background (`LoadedSpan`, spec section 6). Scrolling on
  asks Google for the missing events only (`PlannerRepository.loadStretch`), beside a refresh that may
  be running; the tracked time follows on its own (`loadTime`). Weeks read more than five minutes ago, or
  before a change elsewhere, show at once and are read again when they are scrolled to.
  A source that fails keeps its last good data and shows its own error above the calendar. The
  screen refreshes every 60 seconds while it is open, and on pull to refresh. The refresh
  indicator only shows for a pull and for the load when the app opens, not for the refreshes in
  between (Wim, 2026-12-07, `RefreshShown`). The last loaded data
  is kept on the phone, so the app opens offline with what it last saw. Changes made without a
  connection wait on the phone and are sent before the next refresh (spec section 6, "Offline");
  meanwhile a cloud icon with the number of waiting changes sits in the top bar.
- **The coming days:** apart from the visible range, the repository keeps today and the next 14
  days (`ahead`) for the widgets and the reminders, so they don't depend on what the app shows. A
  load that covers those days renews them; otherwise they are loaded on their own at most every
  10 minutes while the app is open, and every 30 minutes in the background. Inside the visible
  range the app's own list wins (`Agenda.withAhead`), so a change made in the app shows at once.
- **Calendars on this phone** (Settings, Agenda's): when turned on, Planner asks for
  `READ_CALENDAR` and reads the phone's calendars through the Calendar Provider. A calendar Planner
  already reads from Google (same Google calendar id) is not shown again; the others (local
  calendars, other accounts) are added read only, marked "Op dit toestel", and an event in both
  places (same iCalendar UID and start) shows once. Planner never writes to the Calendar Provider,
  so nothing can conflict with what Google syncs. When Google can't be reached and there is no
  copy for the range, a Google calendar falls back to the phone's copy of it. Tapping such an event
  shows it read only, with a button to open it in the phone's calendar app. Its reminders stay with
  the phone's calendar app (Planner adds none, so nothing rings twice). The switch is kept on
  the phone only.
- **Planning:** long-press a task to drag it into the calendar (a time or the all-day row), into a
  time slot or meeting (it joins it at the drop position), or back onto Tasks (unplanned). The date
  is written to Notion, or for ClickUp to the synced `planning` document. Moving a slot moves its
  tasks along.
- **Events:** creating, moving and deleting use `sendUpdates=none`; for an event with guests the app
  first asks "Genodigden verwittigen?". A recurring event asks "Deze afspraak / Deze en volgende /
  Alle afspraken". "This and following" ends the old series just before the instance (RRULE UNTIL)
  and starts a new one with the same rule.
- **Undo:** moving or deleting an event and saving a task show a snackbar with Undo for 6 seconds.
- **Moving around:** tap the month in the top bar to fold out the months (`ui/calendar/MiniMonth.kt`; as many side by side as fit, `MiniMonthLayout.kt`, with a band under the days on screen)
  and tap a day to go there. The view (Dag, 3 dagen, Week, Maand, Planning: `ui/calendar/ScheduleView.kt`) is chosen in the floating toolbar at the bottom (`ui/ViewToolbar.kt`; it leaves on scrolling down and while the Taken sheet is pulled up), with the week row (`ui/calendar/WeekRow.kt`) for another day of the week, or on a wide screen (tablet, unfolded phone) with the
  segmented buttons in the top bar.
- **Time:** the menu's **Tijd** opens Recent (the last 15 stopped entries, with ▶) and, when more
  than one timer runs, Lopende timers ("Hier verdergaan" makes one this phone's timer for the
  bar, the notification and the widgets). The timer notification is public, so it shows on the
  lock screen. Clock times and numeric dates use the synced `timeFormat` and `dateFormat`
  (`ui/Format.kt` through `data/model/DisplayFormat.kt`; the time picker switches to AM/PM with
  12h). **Dynamische kleuren** (Android 12+, device-only, off by default) uses
  `dynamicLightColorScheme`/`dynamicDarkColorScheme` in `PlannerTheme`.

## Notifications and the background

- `Reminders.build` (plain, tested) works out every reminder of the next two days from the cached
  data and the synced `notify` settings: event and slot reminders follow each event's Google popup
  reminders (or its calendar's defaults), planned tasks and deadlines get the chosen lead time,
  all-day items come at the chosen time (a day lead: the day before), and a timer running longer
  than the chosen hours gets one reminder.
- `Alarms` schedules them with `setExactAndAllowWhileIdle` when exact alarms are allowed, otherwise
  `setAndAllowWhileIdle` (a few minutes late at most). The ids of scheduled alarms are kept in a
  device-only file, so a reschedule cancels the ones that are gone. A tap opens the event or task.
- `Background.watch` reschedules, updates the timer notification and refreshes the widgets a second
  after the data or the settings change. A `JobScheduler` job does the same every 30 minutes with a
  network (sync both documents, load today and the next 14 days; while the app is open only those
  days' events, so the visible range stays); the boot
  receiver schedules it again after a restart or an update.
- The running timer has an ongoing notification with its running time and **Stop**. Stop writes to
  Notion itself, so it works with the app closed. When it fails, the notification says so and offers
  **Opnieuw proberen**; an opdracht that cannot be chosen alone sends you to the app. The
  notification has the project's colour.
- **A timer started, changed or stopped on Windows or the website** arrives as a Firebase push
  message (`TimerPushService`): the notification and the widgets follow within seconds, also with
  the app closed. A timer started on the phone is never replaced, and removing the notification for
  a timer stopped elsewhere writes nothing to Notion.
- Notifications are asked for once (Android 13+). Settings show when they or exact alarms are off,
  with a link to the phone's settings.

## Widgets

Glance widgets, refreshed by `Background.update`:

| Widget (receiver) | Shows | Taps |
|---|---|---|
| Planning (`PlanningWidgetReceiver`) | The next 14 days per day, one list that scrolls (a very full one stops earlier with "+N more", see `WidgetBudget`) | An item opens it; a day heading opens that day; + the "+" choice |
| Agenda en taken (`OverviewWidgetReceiver`) | The coming days and the tasks late or due today; from 260dp side by side, each column scrolling on its own | An item or task opens it; ▶ starts a timer; + the "+" choice |
| Taken (`TasksWidgetReceiver`) | Open tasks by deadline group with counts, with Taken's own filters | ▶ starts a timer (or opens the app when one runs), ■ stops it; a task opens it |
| Nu (`NextWidgetReceiver`) | The running timer large, or play with today's total and the last thing timed; wide, what comes next | ■ stops; ▶ opens the new-timer form; the chip starts that entry again |
| Dag (`TodayWidgetReceiver`) | Today as a timeline with a now line | A block opens it |
| Week (`WeekWidgetReceiver`) | This week: rows with load, titles and deadlines, or seven mini timelines; planned routines too | A day opens it in the day view |
| Tijd (`TimerWidgetReceiver`) | Time worked today per project, the running timer; wide, a bar per day of the week | ■ stops; ▶ opens the new-timer form; the time and the week open Tijd |
| Maand (`MonthWidgetReceiver`) | This month, today, deadline rings, dots or titles with "+N"; planned routines too | A day opens it |
| Routines (`RoutinesWidgetReceiver`) | Today's routines and the counted ones under the Routines tab's headings, the icon drawn from the app's own icons (`IconBitmaps`) | The tick circle ticks the next moment off (or +1); a row opens the routine, the title Routines; + a new routine |

The receivers keep the class names of the first widgets so widgets already on a home screen keep
working. What the widgets compute (timeline blocks and lanes, hours shown, worked time, week and
month days, week numbers) is in `data/model/WidgetData.kt`, unit tested.

A tap on a widget's title opens the app at the matching place (Kalender, Taken, Routines or Tijd;
`PlaceTargets`). Task and routine rows start with the app's tick circle (`TickBitmaps`,
`TickMarks`); a routine's ticks at once, a task opens in the app. In Dag and Maand every item is a filled
block, and an icon tells the kinds apart, as in the app's calendar (`blockTint`, `BlockMark`). Nu and Tijd show
the timer the timer bar shows (`Toggl.barTimer`), so a running Toggl timer too.

Each widget has its own calendars and projects (`widget/WidgetConfigActivity.kt`, the
`android:configure` page of every widget, reconfigurable with a long press): stored per widget id
as `WidgetScope` (`data/model/WidgetScope.kt`, unit tested) in `planner_device`, applied to the
loaded data before a widget draws it, and removed with the widget (`PlannerWidgetReceiver`).
Each widget reads those values before it draws (`deviceNow`): `Widgets.draw` keeps the first
picture a widget makes, so one drawn before the values arrived ignored a new choice until the app
was opened (Wim, 2026-12-07).

The scrolling lists (Planning, Agenda en taken and Taken when narrow) give every row a fixed id
(`WidgetData.ListIds`: a day heading by its date, an item by day and key, a task by its id,
never negative). Android brings a widget list back to where it was scrolled after a redraw only
when the rows have such ids; with Glance's own ids the list jumped back to the top on a refresh.

Every widget shows the coming days whatever the app has open (see "The coming days" above).

## Data storage

| What | Where | Backed up |
|---|---|---|
| Synced settings and their sync state | DataStore `planner_settings` | Yes (Android backup) |
| Device-only state: view, date, the chosen list and its size (`side_list`, `sheet_open`), Tijd period, Taken/Tijd filters and grouping, the planning document, remembered choices, the push token the server has, Dynamische kleuren, which notifications come (`notify`) | DataStore `planner_device` | No |
| Sign-ins (the main Google account; for the other accounts only the access token, the server keeps the rest). Keys `<service>_*` for the main Google account and account `0`, `<service>:<acct>_*` for the others, the list in `<service>_accts`, disconnects still to send in `<service>_unlink` | EncryptedSharedPreferences `planner_tokens` | No |
| Last loaded data (offline copy, with Recent, the option lists of opdrachten, people and related pages, and the timer chosen with "Hier verdergaan") | One JSON file in the no-backup folder | No |
| Last loaded routines and their log, with the names of their Notion columns (offline copy) | `planner_routines.json` in the no-backup folder | No |
| Changes made offline that wait to be sent (outbox) | `planner_outbox.json` in the no-backup folder | No |
| The main Google account's name and photo for the account button | `planner_profile.json` and `planner_profile_photo` in the no-backup folder | No |
| "Calendars on this phone" switch | DataStore `planner_device` | No |
| Scheduled reminder ids | SharedPreferences `planner_alarms` | No |

`res/xml/backup_rules.xml` and `data_extraction_rules.xml` include only `planner_settings`
(`BackupRulesTest` checks this). The `calsync` key and any other key Android does not use are kept
when it saves the settings document.

## Watch (Wear OS)

A second app in `android/wear`, for a watch paired with the phone. It never goes online: the phone
does every call and the watch only shows what the phone sent and asks the phone to do things
(docs/decisions.md, 2026-12-06).

**Phone side** (`app/…/watch/`):
- `WatchSync.push` builds a `WatchSnapshot` (`data/model/WatchData.kt`, plain logic) from the
  repository with the coming days, Taken's own filter on this phone, the running timer, today's
  entries and what "Timer starten" offers, and puts it in the Data Layer at `/planner/snapshot`.
  It carries the phone's language and clock format, and per task whether it keeps only a start
  (`Planning.noEnd`) and its status group.
  It runs with `Background.update` (whenever the widgets are redrawn) and only sends when the
  content changed.
- `WatchListener` receives the watch's messages at `/planner/action`: start a timer (on a task or
  again on an entry; `switch` stops the running one first), stop it, tick a task off, or send a
  fresh snapshot. `WatchActions` does them with the phone's own code (`Background.stopTimer`,
  `startTimer`, `completeTask`) and answers at `/planner/result`: ok, `on_phone` (something must
  be filled in on the phone), `failed` or `gone`.
- The phone app declares the capability `planner_phone` (`res/values/wear.xml`), so the watch can
  find it.

**Watch side** (`wear/`):
- `PhoneLook` gives the app, tiles, complications and notification the phone's language and
  clock format from the snapshot, so the watch reads as the phone does.
- `WatchStore` keeps the last snapshot in memory and in a file, so the app, tiles and
  complications show it at once; `PhoneListener` receives snapshots and answers, also while the
  app is closed. Opening the app asks the phone for a fresh snapshot.
- The app: Kalender, Taken, Routines and Tijd as four pages to swipe, in the order of the phone's four places (`WatchView.PAGES`). Tasks and routines show the phone's tick circle (`WatchView.taskTick` / `routineTick`; Routines: a tap is Gedaan or +1, sent to the phone as `WatchAction.ROUTINE`). A task opens
  with its project, planning, deadline and status; **Voltooien** asks "Taak voltooien?" first,
  **Starten** (edge button) starts a timer and asks "Timer wisselen?" when one runs. An
  appointment or time slot opens with its time, place and tasks. The timer screen shows the time
  so far, a ring for the task's planned time and **Stoppen**.
- Tiles: Timer (the running timer with Stoppen, or the first one or two things to start, by screen size), Volgende
  afspraak, Taken vandaag, Routines vandaag (`RoutinesTile`). Complications: Date, Day of week, Day and date, Day and month and Time and date (as Wear OS's own), the timer (counting up; as a ring for the planned time),
  the next appointment, the number of tasks for today, the routines left today (`RoutinesComplication`; as a ring, those done).
- Routines: the page groups the rows by `WatchRoutine.group` under the Routines tab's headings; a
  planned routine on Kalender is a `WatchItem` with `routine` set (the phone adds them with
  `Agenda.withRoutines`), drawn as the routine's row.
- While a timer runs, an ongoing notification shows it on the watch face (Wear OS's ongoing
  activity). The phone's own timer notification stays on the phone.
- Reminders: when a reminder goes off, `ReminderReceiver` first sends it (`WatchSync.notice`) as a
  `WatchNotice` message at `/planner/notice` to the watches nearby that declare the capability
  `planner_watch_notices`. The watch app declares it only while notifications are allowed there
  (`Notices.advertise`, when the app opens and when a reminder comes in). The app asks for the
  notification permission when it opens; while notifications are off, Kalender shows "Notifications
  are off" at the top, which asks again or opens the watch's notification settings. `PhoneListener` hands it
  to `Notices`, which posts it as the watch's own notification; a tap opens the appointment or task
  in the watch app (`WatchView.noticeScreen`: its page when the watch doesn't have it, the timer for
  a long-running timer). When a watch got it, the phone's own notification is local only, so it
  shows once on the watch; when none did (no watch in reach, notifications off on the watch, no
  Play services, more than 4 seconds), Android copies the phone's notification to the watch as
  before. Swiping one away clears the other: the apps tell
  each other (`/planner/dismiss`). Only the watch's copy has a Wear OS dismissal id
  (`WatchCodec.dismissalId`), with the moment of that showing. The phone's has none: Wear OS remembers
  dismissed ids for days and would take a reminder that comes back from a snooze by Android or
  another app away at once.

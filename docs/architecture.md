# Architecture

Planner on Windows and the web is one React UI (`windows/src/`) that runs in two shells: the Electron app and the website at planner.wim.to. The Android app (`android/`) is native Kotlin and Compose ([android.md](android.md)). The product rules for every platform are in [planner-spec.md](planner-spec.md).

## General design

```
     Google Calendar API        Notion API            ClickUp API
     (www.googleapis.com)    (api.notion.com)     (api.clickup.com)
            ▲    ▲                ▲      ▲              ▲      ▲
            │    │ direct         │      │ direct       │      │ direct
            │  ┌─┴────────────────┴──┐   │              │      │
            │  │ Windows (Electron)  │───┼──────────────┼──────┘
            │  │ main: apiRequest.cjs│   │              │
            │  │   ▲ IPC (preload)   │   │              │
            │  │ React UI + Zustand  │   │              │
            │  └─────────┬───────────┘   │              │
            │            │ /sync/ /calsync/ /auth/       │
            │  ┌─────────▼───────────────┴──────────────┴──┐
            │  │ Planner server (worker/, planner.wim.to)   │
            ├──│ sign-in · sync docs, Notion and ClickUp    │
            │  │ sign-ins (/tokens)     · proxy for the     │
            │  │ website · calendar sync every 15 min ·     │
            │  │ serves web/dist                            │
            │  └─────────▲──────────────────────────────────┘
            │            │ /api/notion/ /api/clickup/ /sync/ /calsync/ /tokens /auth/
            │  ┌─────────┴───────────┐
            └──│ Website (browser)   │  same React UI, Google called directly
               └─────────────────────┘
```

- **The external service is the source of truth.** Events live in Google Calendar, tasks in Notion, ClickUp or Google Tasks, time entries in Notion or Toggl Track. Planner keeps only a local copy to open quickly and offline.
- **Two synced documents** on the server, per Google account: `settings` (projects, calendars, colours, notifications, calendar sync) and `planning` (the plannings and deadlines Planner keeps itself, for sources set to Enkel in Planner; which tasks belong to which meeting). Plannings of tasks that are done or gone and ended more than 90 days ago are dropped after a full load (`prunePlans` / `Planning.prunePlans`, deadlines likewise with `pruneDeadlines`). See [planner-spec.md](planner-spec.md), sections 3 and 4, and `src/lib/syncDoc.js`.
- **One UI, one platform door.** The UI reaches the system only through `src/platform/` (`kind`, `storage`, `request`, `signIn`, `notify`, `openExternal`, ...). On Windows that is `window.plannerAPI`; on the web, `platform/web.js` and `lib/webSession.js`.

## Components (Windows and website)

| Component | File | Responsibility |
|---|---|---|
| Main process | `windows/electron/main.cjs` | Window (size and position remembered), tray with the running timer, close to tray, start with Windows (`--hidden`), notifications, single instance, `app://` protocol, CSP, navigation and permission blocking. Registers every IPC handler through `handle()` (sender check). |
| Network door | `windows/electron/apiRequest.cjs` | One fixed base address per service (Google Calendar, Google Tasks, Google Contacts, Notion, ClickUp, Toggl Track, `planner.wim.to/sync/`, `/calsync/`, `/push/timer`, `/gtasktimes/` and `/places/`); checks the path so a request can never leave that base (no `..`, `.` or empty parts, no encoded dot, slash or backslash, no `scheme:` at the start, and the finished address must still start with the base; the website does the same in `lib/webSession.js`, `buildWebUrl`); adds the token the renderer never sees; renews once on 401. |
| Sign-in | `windows/electron/auth.cjs`, `tokens.cjs` | Sign-in through the server with a local callback; tokens encrypted with `safeStorage`; the main Google account on the device; extra Google, Notion, ClickUp and Toggl accounts (several per service) taken from and handed to the server (`/tokens`). |
| Preload bridge | `windows/electron/preload.cjs` | `window.plannerAPI` through `contextBridge` ([api.md](api.md)). |
| Platform adapter | `windows/src/platform/` | The same interface on Windows and the web. |
| Store | `windows/src/store/useStore.js` | Loading calendars, events, tasks and timers; planning, saving, undo; synced documents; notifications. |
| API clients | `windows/src/lib/google.js`, `notion.js`, `clickup.js` | Calls through `platform.request`; never notify guests unless the user confirms. |
| UI | `windows/src/App.jsx`, `components/` | Top bar, the rail of four places (Kalender, Taken, Routines, Tijd; a bar at the bottom under 600 px), the round "+" with the timer beside it, the calendar (Planning, month, week, 3 days, day) with its side panel (project chips, `ProjectChips.jsx`, and one list of tasks and routines; a sheet under the calendar under 900 px), the Taken, Routines and Tijd boards (`TabTop.jsx`: grouping, the list's period per project, filter; the summary's own period menu in `StatsStrip.jsx`), side panels (one shell, `SidePanel`/`PanelActions`/`PanelForm` in `ui.jsx`, for every panel: event, task, time entry, "+", Tonen, Zoeken, the stop form, Settings and its pickers; pop-ups only for yes / no / OK), first-run setup. Open panels, pop-ups, menus and colour palettes register as layers (`lib/layers.js`, `useLayer`): Escape closes the top one only. Form rules that need no window are in `lib/formState.js` (what a reload may overwrite, end after start), `lib/emptyStates.js` (why a list is empty, one combined load error) and `lib/uiHelpers.js` (keyboard clicks, arrow keys, the Tab order inside a modal layer). |

The website build (`npm run build:web`, Vite `--mode web`) writes `web/dist`, which the worker serves with Workers static assets. Its CSP allows `connect-src 'self' https://www.googleapis.com https://people.googleapis.com`: Google Calendar, Google Tasks and Google Contacts (read only) are called directly, Notion and ClickUp through the same-origin proxy (their APIs refuse browser calls).

## System flow

### Sign-in

Every service signs in through the server, which holds the client secrets ([sign-in-setup.md](sign-in-setup.md)). Windows uses PKCE with a local `127.0.0.1` callback; the website uses PKCE with a redirect back to planner.wim.to (verifier in `localStorage` for at most 15 minutes, so a callback in another tab still works; tokens in `localStorage`). Google tokens are renewed on expiry or a 401; a refused renewal marks the account "sign in again". Refused means the server answered 400 (`invalid_grant`): a 429 (`rate_limited`) or a 5xx (`service_error`) is temporary and keeps the sign-in, on every platform (`auth.cjs`, `lib/webSession.js`, Android's `AuthClient.parse`). The server's Google token answer carries `email`, read from Google's ID token and not stored or logged; the apps use it as the account's label (an `id_token` is still read for older answers).

Google is signed in on each device; **Notion and ClickUp follow the Google account**. After a Notion or ClickUp sign-in the app hands the token answer to the server (`PUT /tokens/<service>`); on start, after the Google sign-in, on focus and after a 401 it takes them from there (`GET /tokens`, `POST /tokens/<service>/refresh`). The device keeps only the access token: the server keeps the refresh token, encrypted, and renews Notion itself (Notion rotates refresh tokens, so two devices renewing on their own would lock each other out). A sign-in from before this is uploaded once. **Loskoppelen** deletes it on the server, so every device loses it. When two devices renew the same sign-in at once the second is refused by the service; the server then reads the stored sign-in again (once more after about 1.5 s) and hands out the other device's token instead of removing the account. When it finds no other token it still keeps the account and notes the time; the account is removed ("sign in again") only when the service refuses again at least 5 minutes later, so a renewal that crossed with another one somewhere else never costs a sign-in. Until then the apps get a 502 and try again later. Windows (`auth.cjs`), the web (`lib/webSession.js`) and Android (`data/auth/Accounts.kt`, `data/api/TokensClient.kt`) do the same ([planner-spec.md](planner-spec.md), section 3).

**One account's data never reaches the next** (2026-12-04). Signing out of the main Google account removes every other sign-in on the device (also one the server never got), the disconnects that still waited, both synced documents with their unsent changes, the offline copy, the waiting writes and the device's choices that name the account's projects (left-out projects and filters of Taken and Tijd, the last timer's project, the remembered opdracht). The sign-out is marked on the device until all of that is gone (`planner.signingOut`, Android `DeviceKeys.SIGNING_OUT`), so one that is cut short is finished at the next start; a start without a main account and a first sign-in drop what is still loaded (`forgetLoaded`). A sign-in after an expired one keeps the device's data only when both e-mail addresses are known and equal (`mainOwner` in `lib/pkce.js` and `auth.cjs`, the store's `claimDevice`; Android `Accounts.beforeMainSignIn`); otherwise the device starts empty. On Android every load remembers the account session it started in (`PlannerRepository.sessions`) and keeps nothing when a sign-out came in between. The two documents note whose they are (`SyncState.owner`), so a backup of another account that Android put back is forgotten at the sign-in (`DocSyncer.claim`). On the PC and the website the store ends every running request at that moment (`lib/sessionGate.js`), and the sign-ins drop a renewal that answers later. The website's tabs share one `planner.session` id per main sign-in: a tab that started with another id stores and asks nothing and reloads (`platform/web.js`).

**Several accounts per connection** (2026-11-30). Besides the main Google account (the identity, kept on the device) the user can add extra Google accounts and several Notion, ClickUp and Toggl accounts; the server keeps them all (`POST /tokens/<service>` adds one and answers its `acct`, `GET /tokens` lists `accounts`, `POST /tokens/<service>/<acct>/refresh`, `DELETE /tokens/<service>/<acct>`). On Windows and the web `platform.accounts()` returns, besides the per-service `connected` flags, `list: { google: [{acct: 'main', name, main: true}, ...], notion: [{acct, name, expired?}], ... }`; `signIn(service, {add})`, `signOut(service, acct)` and `request({account, acct, ...})` take the account. A Notion database, ClickUp list, Google Tasks list, time database or Toggl setting keeps the `acct` it was picked with (`lib/settings.js`: `acctOf`, `googleAcctOf`, `sourceConnected`); calendars carry the Google account they came from (`lib/calendars.js`: `calendarAcct`, `calendarsByAccount`), so `lib/google.js` reads and writes each event with its own account. The store keeps one API client per service and account; Toggl is loaded with one `me/time_entries` call per account, throttled per account. Calendar sync on the server works with the main account's calendars only, and an event can't be moved to a calendar of another account. A sign-in from before the server kept the accounts shows as account `"0"` until it is uploaded once; when `"0"` turns out to be another account's, the server answers with this account's own id and the device moves its copy there. An id is never given to another account (spec, section 3).

**Toggl editing** (2026-11-30). The Toggl panel (`components/Panels.jsx`, `TogglPanel`) changes the description, the Toggl project and the times (`PUT workspaces/{wid}/time_entries/{id}`, `lib/toggl.js` `togglEntryBody`) and deletes an entry after a yes/no question (`DELETE`); the answer replaces or removes the entry in the shown list without loading Toggl again (`replaceTogglEntry`). Planner also starts and stops Toggl timers (2026-12-03). Besides the GET calls the Windows network door accepts only writes to time entries: start (`POST workspaces/{wid}/time_entries`), stop (`PATCH …/time_entries/{id}/stop`), edit (`PUT …/time_entries/{id}`) and delete (`DELETE …/time_entries/{id}`). The web pass-through (`worker/src/proxy.js`) forwards Toggl calls as it does Notion's and ClickUp's, with the user's own key.

### Planning

- **A task in the calendar:** dragging a Notion task writes its planning date property; a ClickUp or Google Tasks task whose date is its deadline, or a task of a Notion source without a planning field, keeps its plan date in the synced `planning` document.
- **A time slot:** an event in a project's time slot calendar (each project picks one, several may share it) whose description lists the project and its tasks with links ([planner-spec.md](planner-spec.md), section 4 and section 6, "Slot description"; `slotDescription` / `parseSlot` on Windows, `Slots.format` / `Slots.parse` on Android) and which carries its project's id as the private property `plannerProject` (`slotProject` / `slotProjectProp`, `Slots.parse(event, settings)` / `Slots.projectProp`). A task listed in a slot is inside it only while it is open and its own planning lies inside the slot's window; it keeps that time (shown before its title when it differs from the slot's), and one planned outside the window is no longer in the slot and is not planned back (`slotMembership` / `inSlotWindow` / `slotOwnTime` on Windows/web, `MembershipRules.compute` / `Slots.inWindow` / `Slots.ownTime` on Android). A task joining a slot keeps a time inside it, else gets the slot's times (`slotJoinPlan`, `Slots.joinPlan`); a moved or resized slot takes its tasks along inside its new window (`followSlot` / `planSlotTasks`, `Slots.follow`). What an event is (routine moment, status event, slot, meeting, plain event) is decided in one place per platform: `eventKind` / `eventProjectId` in `windows/src/lib/planning.js`, `EventKinds` on Android. Reordering or adding tasks rewrites the description. The tasks inside a slot or meeting can be dragged out (planned on their own), into another slot or meeting, or within their slot (reorder); the list after a drop comes from one rule on both platforms (`dropIntoList` in `windows/src/lib/planning.js`, `Slots.dropInto` on Android), the insertion index counting the rows as drawn. A meeting keeps its order in the optional order number `o` of each link in the `planning` document (`orderMeeting` / `placeInMeeting` on Windows, `MeetingOrder` on Android).
- **Snapping into a slot and the block menu:** a task dropped on or against a planned task or slot of its project snaps into a slot (`snapTarget` / `SlotSnap.target`); each task's own length is kept on its line in the slot description (`slotAfterLeave` / `Slots.afterLeave` shrink or dissolve a slot a task leaves). The block menu (`blockMenu` / `BlockMenu.actions`) converts or copies an event as a slot (`convertToSlot`, `cloneAsSlot` in the store and the repository; converting moves the event inside one Google account and copies it only to a calendar of another account: `transferMode` / `eventCopyBody` in `lib/calendars.js`, `EventCopy` on Android) and splits or fits a slot (`splitSlot`, `fitSlot`, `slotSequence` / `BlockMenu.sequence`). Every change is undone from a snapshot of the slots and tasks it touches (`captureUndo` / `restoreUndo`, `capture` / `restore`).
- **A meeting (or any other timed event):** tasks linked to an event are kept in `planning.meetings`, so nothing is written into the event or invitation. Since 2026-12-02 every timed event that is not a slot takes tasks this way (`hostsTasks` in `windows/src/lib/planning.js`, `CalendarModel.takesTasks` on Android); the link format is unchanged. After a load the links are checked against their events; a link to a calendar that is not loaded is neither checked nor dropped (`meetingLinkStep`, `MembershipRules.checkable`). Writes to events with guests ask first whether to notify them.
- **Filters and defaults** (2026-12-16, every platform alike): Taken, Routines and Tijd each keep their current period, grouping and filter on the device until Wissen (Windows/web: `device.tasksHidden` / `device.timeHidden`, `tasksFilter`, `routinesFilter` … in `planner.device`, `src/lib/projectFilter.js`; Android: `tasks_hidden` / `time_hidden` … in the device DataStore, `PanelFilter`). "Opslaan als standaard" writes the synced `listDefaults` (`src/lib/listDefaults.js`, Android `ListDefaults.kt`, the same keys and texts), which Wissen returns to. The calendar's filter lists calendars only; its default is each calendar's `cal.<id>.on`. The side panel next to the calendar has its own filter (projects `p:`, task sources `s:`, routine categories `rc:`; default `listDefaults.drawer`) that filters only its list, never the grid. Both keep what they leave out on the device in `device.calFilter` (`src/lib/drawerFilter.js`, Android `PanelFilter.kt`).
- **The chosen place, periods and property filters** (2026-12-03; the four places 2026-12-16) are device-only too. Windows/web: `device.main`, `device.timePeriod`, `device.tasksFilter`, `device.timeFilter`, `device.tasksGroup`, `device.tasksDates` (`src/lib/taskRange.js`) (`src/lib/facets.js`, `src/lib/timePeriod.js`); Android: `main_tab`, `time_period`, `tasks_filter`, `time_filter`, `tasks_group`, `tasks_dates` in `planner_device` (`Facets.kt`, `TimePeriod.kt`, `TaskRange.kt`). Where a task's planning lives follows from its source's chosen dates (`src/lib/taskDates.js`, `TaskDates.kt`).
- **Which notifications come** (2026-12-18) is device-only: Windows/web `device.notify`, Android `notify` in `planner_device` (`src/lib/deviceNotify.js`, `DeviceNotify.kt`, the same JSON). A device without its own choice starts from the synced switches; the times (Vooraf, Hele dag, birthdays, the timer's hours) stay in the synced `notify`. The phone builds its reminders from `DeviceNotify.applyTo(settings)` and sends that list to the watch, so the watch follows the phone.
- **Dragging (Android):** `DragController` lets one source own a drag at a time (`start` returns false while another runs), so a task inside an event that is lifted together with the event never leaves a stuck box. A "cancel" drop target over the top bar ends a drag without a drop. Only the list beside the calendar (the drawer) is a "taken" drop target; the Taken tab, which stays built but hidden once opened, is not, and a list that goes away only removes its own target (`unregister(key, resolver)`). The drawer's list passes no leftover fling speed to the bottom sheet while the sheet sits still (`SheetFlingGuard`), so the drawer doesn't bounce when a scroll ends.
- **Guests:** the guest chips, suggestions and the attendees written to Google follow the same rules in `windows/src/lib/guests.js` and Android's `data/model/Guests.kt` (kept attendees are sent back unchanged, like an RSVP). A new or changed guest list asks whether Google should e-mail the guests (`sendUpdates=all` or `none`).
- **Undo:** the last change can be undone for six seconds. Recurring events ask "this event / this and following / all". "This and following" inserts the new series first and then shortens the old one, and takes the new one away again when that fails; a COUNT is shared out between the two (`lib/recurring.js`: `splitRecurrence`, `followingSeriesBody`; Android: `Recurrence`, `PlannerRepository.splitSeries`).
- **Stale loads (Windows/web):** every load of events or tasks gets a ticket (`createLoadGuard` in `lib/loadedSpan.js`). An answer that a newer load has overtaken is dropped; one that started before a change made here is loaded once more, so an old answer never overwrites newer state.

### Time tracking

A timer is a page in the project's Notion time-entries database, with the same properties as Time Tracker for Notion, so either app adopts the other's running timer; a project may track time in Toggl Track instead ([planner-spec.md](planner-spec.md), section 5). The extra fields of a time database (`project.time.extraProps`) have their rules in `src/lib/extraFields.js` and, on Android, `data/model/ExtraFields.kt`, the same per Notion type; the poll's guards (`reconcileEntries` / `TimeTracking.reconcile`) keep a timer this device just started or stopped as it is for 60 seconds.

"Recent" (the last 15 stopped entries, `recentQuery`/`mergeRecent` in `src/lib/timeTracking.js`, `TimeTracking.recentFilter`/`mergeRecent` on Android) is one Notion query per time project, run with every refresh next to the running timers; a failed project keeps its old entries and shows "Opnieuw proberen". When several timers run, `currentRunning(entries, activeTimerId)` / `TimeTracking.current(entries, activeTimerId)` picks this device's timer: the one chosen with "Hier verdergaan" while it runs, else the newest. The choice is device-only (Windows/web `localStorage` `planner.activeTimer`, Android the cache file). Date and time display goes through `src/lib/format.js` and `data/model/DisplayFormat.kt` (the same output); the synced `dateFormat` also names a timer without a description.

### Making something new: one "+"

"+" is the only way to create an item, the same in both apps: Afspraak, Tijdslot, Taak, Timer and Routine in that order (`offeredKinds` in `src/lib/newKinds.js`, `NewKinds.offered` on Android; Timer only with time tracking). Windows and the web open it in the side panel (panel type `new`, with `kind`, `start`/`end` and an optional `task`; `newTimer` from the tray is the same panel with Timer); Android opens the FAB menu, or for a tapped free time a bottom sheet with the same choice. A tap on the hour column (`TimeMark.hourAt`; Windows `minutesAt` with a step of 60) or on the all-day row (panel `allDay`, Android `newAllDay`; `offeredKinds({ allDay })` / `NewKinds.offered(allDay = true)`: Afspraak and Taak) starts there too; "+" in Kalender uses the shown day (`plusDay` / `NewKinds.plusDay`; panel `day`), and a new all-day event starts free (`newEventTransparency` / `NewKinds.defaultFree`). Timer starts now (`startTimer`) without a chosen time and records the chosen range otherwise (`createEntry` / `PlannerRepository.createEntry`, `TimeTracking.entryProperties`). Every form is in a side panel (`SidePanel` in `components/ui.jsx`, the one shell all panels share: header, body, actions footer) or, on Android, a bottom sheet (`InputSheet`) or full screen; `Dialog`/`Confirm` and `AlertDialog` are only for yes / no / OK.

### Mini timer (Windows)

The mini timer is the same window in a compact mode, not a second window: one renderer, one store, so there is no second poll or second set of notifications. `window:setMini` (through `handle()`, a boolean) resizes the window to `MINI` (`electron/windowState.cjs`, kept on screen with `miniBounds`), makes it always on top when "Mini-timer altijd bovenop" is on and tells the renderer (`window:mini`), which shows `MiniTimer`. The mini position and the always-on-top choice are device-only (electron-store). On Windows 11 22H2+ the window uses `backgroundMaterial: 'mica'` and the renderer makes its background transparent (`?mica=1`); older Windows keeps the solid background. The security setup is unchanged (sandbox, contextIsolation, CSP, sender checks).

### Timer notifications on the phone (Firebase Cloud Messaging)

Each device sees the others' timers by loading Notion (every 60 seconds while open, 5 minutes on Android, every 15
minutes in the background on Android). So that a timer started on the PC shows on the phone at once,
the timer actions go through the Planner server to the phone as a push message:

1. **Android registers** (`data/repo/PushRegistrar.kt`, `data/api/PushClient.kt`): while signed in
   with Google (which settings sync uses) the app asks Firebase for a push token (auto-init is off,
   so none exists before) and hands it to `PUT /push/devices`. At start, and after every Google
   sign-in; a new token from Firebase (`onNewToken`) is registered too. **Uitloggen** of Google first
   removes it (`DELETE /push/devices`) and deletes the Firebase token. The registered token is kept
   in the device-only DataStore (`planner_device`, never backed up).
2. **Windows and the website send** (`windows/src/lib/timerPush.js`, called from the store): after
   starting, editing (description, start, opdracht), stopping or discarding a running timer on that
   device, `POST /push/timer` through the platform door (`request('push', …)`, Google bearer). Only
   actions on the device itself are sent, never what a refresh brings in, so two open devices don't
   echo each other. Events go out in order; the entry stopped last is named in the next start
   (`previousEntryId`), because push messages can arrive out of order. Tied to the Google sign-in,
   like settings sync; no extra switch. A failure changes nothing in the app.
3. **The worker passes it on** (`worker/src/push.js`, `fcm.js`) to every phone of that Google
   account as a high-priority data message (FCM HTTP v1 API, service account key in the secret
   `FCM_SERVICE_ACCOUNT`, JWT signed with WebCrypto). It keeps only the phones' tokens (at most 10
   per account, `dev:<sub>` in KV) and forgets tokens Firebase reports gone. Without the secret it
   sends nothing. At most 12 outgoing calls per message (Workers Free allows 50).
4. **Android shows it** (`notify/TimerPushService.kt`, rules in `data/model/RemoteTimer.kt`): the
   running entry is added to or updated in the loaded entries (or marked stopped), and
   `Background.update` shows, updates or removes the existing timer notification (in the project's
   colour) and refreshes the widgets. A start is followed only while the phone runs no timer of its
   own, or shows that one or the one the sender switched away from: **a timer started on the phone
   is never replaced**. A stop only ends the entry it names. Nothing is written to Notion; the next
   refresh reads the real entries.

Only Windows and the website send; the phone sends no pushes (the PC sees a phone's timer at its
60-second refresh). See [decisions.md](decisions.md) (2026-11-29).

### How fast changes from elsewhere show (2026-12-05)

- **Google calendars on Android: pushed.** The phone keeps a Google Calendar push channel
  (`events.watch`) on every Google calendar the app shows and on the projects' time slot calendars
  (`data/repo/CalendarWatcher.kt`, rules in `data/model/CalendarWatch.kt`, calls in
  `data/api/PushClient.kt` `CalendarWatchApi`). The channel's address and token come from
  `GET /push/watch`: the token is the Google account id signed with `STATE_SECRET`, so the server
  stores nothing for it. A channel lives 7 days and is renewed on its last day (the old one is
  stopped after the new one exists); the channel id is a hash of the token, account, calendar and
  day, so a second phone of the same account that day gets Google's refusal instead of a duplicate
  channel. A refused attempt waits 6 hours. Checked at start and at every background refresh; the
  channels are device-only (`calendar_watch` in `planner_device`, gone with the account). When a
  calendar changes, Google posts to `POST /push/calendar`; the worker checks the token and sends the
  account's phones `{type: 'calendar'}` at high priority with collapse key `calendar` (high, because
  at normal priority a dozing phone gets the message only at its next maintenance window, which left
  the widgets behind; collapsed, a dozing phone gets one message, not one per change). The phone
  (`TimerPushService` → `Background.changedElsewhere`) loads at once when the app is in front, else
  schedules a one-off job with a network (`Alarms.refreshSoon`): on Android 12 and later an expedited
  job, which starts at once also for an app Android ranks as rarely used, else (or when the day's
  quota for those is used up) an ordinary job 5 seconds later. A change that comes in while that job
  runs does not restart it: `RefreshGate` notes it and the job loads once more when done. The job
  loads the coming days, reschedules the reminders and redraws the widgets.
- **ClickUp and Toggl on Android: pushed.** The phone keeps a webhook at ClickUp on every ClickUp
  source of the projects (workspace, space, folder or list, with that source's account) and one at
  Toggl on every Toggl workspace a project uses (`data/repo/HookWatcher.kt`, rules in
  `data/model/ServiceHooks.kt`, calls in `ClickUpClient`/`TogglClient`). Their address is
  `/push/hook?s=<clickup|toggl>&t=<the same signed token>`, so the server knows whose phones to tell
  and every phone of the account recognizes the same hooks as its own. Checked twice a day, or at
  once when the sources change; a source taken away loses its hook, a hook ClickUp suspended is
  switched on again, Toggl's validation ping is answered by the server. The worker sends
  `{type: 'tasks'}` (ClickUp) or `{type: 'time'}` (Toggl, which also makes the phone ask Toggl at
  once instead of after its usual wait). Toggl's free plan allows one webhook per workspace; if
  another one is already there, the phone keeps polling Toggl.
- **Notion on Android: pushed, after a one-time step in Notion.** Planner's Notion connection has a
  webhook (Notion's integration settings, Webhooks) to `https://planner.wim.to/push/notion`, set up by
  hand (`docs/sign-in-setup.md`, section 6). Notion signs every event with its verification code,
  kept as the `NOTION_WEBHOOK_SECRET` secret. An event only names the workspace; the worker keeps
  which Google accounts' Notion sign-ins reach a workspace (`nw:<workspaceId>`, filed when a Notion
  sign-in is stored or listed, removed with it) and sends those accounts' phones `{type: 'tasks'}`.
  Notion bundles its events, so a change arrives within about a minute.
- **Everything else on Android:** every 60 s while the app is in front, every 15 minutes in the
  background (JobScheduler, the shortest period Android allows; it batches it with other work).
  Google Tasks offers no push at all.
- **Changes made in Planner** redraw the widgets a second after the change (`Background.watch`);
  an edit, move or delete also updates the widgets' coming days when the event lies outside the
  range the app loaded.
  A load that started before such a change and ends after it no longer brings the old event back:
  the repository keeps the event changes of the last 10 minutes (`EventEdits`) and lays the ones
  made during a load over its result, for the app's range and for the widgets' coming days.
- **Tasks deleted, ticked off or changed in Planner** don't come back with the next sync (Android
  `TaskEdits`, Windows and the website `lib/taskEdits.js`, the same rules). A change counts for
  every load that started before it and, for 2 minutes after it, for every load: Notion's database
  query can still give a page just moved to the trash. Only the latest change of a task counts (an
  undo puts it back), and a changed task a load doesn't give is never added. A Google task deleted
  or ticked off here is also marked done in Google's times as read last, so a repeating occurrence
  doesn't return as a task only Google's sync service shows until the times are read again, and the
  next occurrence of its series shows at once (`gttDone`).
- **Reminders that come late.** A reminder whose moment passed before the phone knew of the item
  (a Google task given a time elsewhere, loaded by the 15-minute refresh) is shown at once, as long
  as the item has not started yet and no later reminder for it is still to come. The phone keeps
  the ids of the reminders it showed in the last 3 days (`fired` in `planner_alarms`, device-only),
  so none is shown twice. A routine's reminder that never showed (the phone was off) comes the same
  way while its moment is still open (looked for up to 6 hours back). The kept ids start with the
  time keeping began (`@since`): the very first time (a new device, or the first start of a version
  that keeps them) nothing that passed before comes late, since whether it showed is unknown. The
  PC and website do the same (`planner.notifyFired` in local storage, `lib/notify.js`).
  A whole day's reminder has begun by then, so it comes late only when the device was really off at
  its moment and has just come back, and only after a first load: the phone was restarted since it last planned (`run` in
  `planner_alarms`, `Reminders.markRun`), the PC hadn't planned for 20 minutes (`planner.notifyRun`).
- **After a restart, a stopped app or a crash** (Android, `NotifyRestore`, `notify/Restore.kt`):
  Android forgets alarms and shown notifications. The phone keeps, in `planner_alarms`
  (device-only, not backed up), the snoozed reminders (`snoozed`, set again with every reschedule,
  at once when their time passed) and the reminder notifications that show (`showing`, forgotten
  when swiped away, tapped or answered with a button). When Planner's process starts, each one that
  no longer shows comes back quietly: a task's or routine's for a day unless it was ticked off, an
  event's until it starts, a birthday's or whole-day event's until its day ends.
  Each refresh in the background takes away reminders whose task or routine was ticked off, whose event was
  declined or deleted, or whose timer was stopped on another device; one of an event that was moved says
  the new time, unless a reminder of that time is still to come (`Restore.clearDone`).
  A reminder out of sight can also be snoozed, by Android's own Snooze or by another app; Android
  doesn't tell Planner. So `showing` also keeps each one's bundle: shown again it goes in that bundle,
  where Android only updates the hidden copy, and taken away it takes the bundle's summary along.
- **Windows and the website:** everything on focus and when the window comes back in sight, and every
  60 s while in sight (calendars, time entries and tasks; the tasks quietly, without a loading
  state). Minimized, closed to the tray or in a background tab only the calendars and time entries,
  every 5 minutes, for the reminders (`src/lib/poll.js`).

### Offline

Spec section 6, "Offline". Every request of the UI goes through one `send` in `useStore.init`:
its answers set `online` and `lastOnline` (no answer = offline, any answer = online; back online
sends the queue and refreshes). The API clients get `outbox.request` (`src/lib/outbox.js`) as
their request door: reads and non-item writes pass straight through; an item write that gets no
answer, or that comes while its service has writes waiting, is queued and answered with a made-up
answer (`optimisticAnswer`: the request's fields on top of the item as the app has it,
`toGoogleRaw` for events, a temporary `local-…` id for new pages and tasks). `flushOutbox` runs
before every refresh and poll; `remapId` swaps a temporary id for the real one everywhere, and the last 50 pairs stay in
`planner.outbox.ids` so another window learns them (Android: in memory, one process). Writes to one
item take turns (`turns`; Android a `Mutex` per item); emptying the queue ends the turns too.
Loads pass their results through `overlay` with `outbox.targets(service)`, so a waiting change is
never undone by a refresh. The queue waits per service and account (`queueKey`): a write that can't
be sent now (no answer, 401, 429, a server error, or Google's 403 "rate limit exceeded",
`isGoogleRateLimit`) holds back only the later writes of the same account. A write whose account is
no longer on the device is dropped and reported (`accountKnown`; Android: `Outbox.accountExists`,
`Outbox.NO_ACCOUNT`). A create that was sent without an answer keeps `tried` (when, and with what);
it is written before every send of the queue, so a closed app leaves it behind too. Before the next
send `findMade` looks for the item (`lookupRequest`, `isMadeFrom`; Android: `OutboxLookup`), and
`adopt` turns what is left of the create into a change or delete of the item it found. What a waiting write
may still write is decided per field (`lib/outboxFields.js`, `settle`; Android `OutboxFields.kt`): the
write remembers what the item said before (`base`) and what an earlier try sent (`tried`), and only a
field that matches none of these was changed by somebody else. A write that names a temporary id waits
until that id is known. The offline
copy (`planner.cache`, dates packed as `{$d}`) is saved a
second after any cached slice changes. Option lists (opdrachten, people, related pages) keep their
last successful answer in `planner.options` for use without a connection. Android does the same
in `data/model/Outbox.kt`: `ServiceCaller` sends every Google, Google Tasks, Notion and ClickUp
write through it and reports each answer (`answered`), `PlannerRepository.flushOutbox` runs before
every refresh and as soon as an answer comes after none, `keepQueued` keeps waiting changes over a
load, and `remap` swaps a temporary id in the loaded data and the planning document. The queue is
`planner_outbox.json` in the no-backup folder; `PlannerData.onlineAt` is the last time a refresh
reached every service (the indicator's "last updated").

### Time limits

Every request gives up after 30 seconds, on every platform. Android: OkHttp's 20 s to connect and 30 s to read (`data/api/Http.kt`); OkHttp's own second try after a dropped connection is off for calls that make something, so nothing is made twice. Windows: `electron/timeoutFetch.cjs` around the main process's `fetch` and `net.fetch`. Website: `src/lib/timeoutFetch.js` around `window.fetch`. Server: `worker/src/timeout.js` around its calls to Google, Notion, ClickUp, Toggl and Firebase; a call that runs out of time answers the app with `504 {error: "timeout"}`. A request that ran out of time is treated exactly like one without a connection: the app shows the last known data with the offline line, and a change waits in the outbox and is sent again later ("Offline" above).

### Time zones and travelling

Every app shows times in the device's time zone of the moment, read fresh each time (Android `ZoneId.systemDefault()`, JavaScript `Date`); nothing keeps a zone of its own. Timed events, time entries, a running timer and Toggl entries are moments (epoch ms or a time with an offset), so they stay right in any zone; an event with its own `timeZone` is shown at its moment in the device's zone, as Google Calendar does. New and moved timed events are written with the device's zone. Task dates are kept as text (`YYYY-MM-DD` or a time with an offset), and ClickUp dates use the ClickUp profile's zone.

All-day events are the exception: they are kept as midnight in the zone they were loaded in. When the zone changes (landing abroad), `AllDayZone` (Android) and `lib/allDayZone.js` (Windows, website) move them to midnight of the same dates in the new zone, so they never show on the day before or after. The loaded data and the saved copy remember the zone they were placed in (`PlannerData.zone`, the cache's `zone`), so a start in another zone moves them too. Android also has `ClockReceiver` (`TIMEZONE_CHANGED`, `TIME_SET`): the reminders are planned again, the widgets redrawn and the shown days loaded again at once, also when the app is closed. Windows and the website check the zone every 15 seconds and then plan the notifications again and load the shown days.

### Settings and planning sync

`src/lib/syncDoc.js` keeps a local copy, saves 1 s after a change with the version it was based on, pulls on start, on focus and every minute, and on a 409 merges the local unsaved keys onto the newer copy. On Android `DocSyncer` does the same, one sync of a document at a time (a mutex), reading the local state after the server's answer so a change made meanwhile is merged.

On the server (`worker/src/sync.js`) a save is "read the stored document, refuse when it is newer than the device's base, else store". Each Google account has its own Durable Object, `AccountWriter` (binding `WRITER` in `wrangler.toml`, `worker/src/writer.js`), which keeps the two documents, the sign-ins (`tokens.js`) and the Google Tasks (advanced) keys in its own storage and runs changes one after the other. So a read always gives the last version saved, two saves can't both pass the check, and two devices can't renew the same sign-in at once. Reads go through it too. When it can't be reached the answer is `503`, never "nothing stored"; the app keeps what it has and asks again.

**From Workers KV to the Durable Object** (`worker/src/accountstore.js`, 2026-12-22). Until then all of this was in Workers KV, which can answer with an older version for up to a minute. Nothing was moved in one go: the first read of a key takes KV's value over, and for 10 minutes after that KV is looked at again (it may have been showing an older version just then) unless something was saved in the meantime. Every change is also written to KV, as a copy nobody reads, so an older version of the worker can be put back without losing anything; a copy that failed is written later by the object's alarm. Going back and then forward again: raise `GENERATION` in `accountstore.js` first, so KV is taken over again. The calendar sync state, phones' push addresses and Notion workspace lists stay in KV: they are read for all accounts at once, or an older version does no harm.

Signing out of the main Google account clears what belongs to it on that device: both documents with their unsent changes (`reset` / `clearSyncState`; Android `DocSyncer.clear`), the offline copy and the waiting writes (`outbox.clear`), in `forgetAccountData` in the store and `PlannerRepository.clear` on Android. An answer that arrives for the account that left is not taken, and an action that was busy stops there (`sessionGate.ended`). A waiting write also remembers the name of its account (`who`) and is dropped when another person sits in that place. Nothing is deleted on the server.

### Calendar sync (Agendasynchronisatie)

Settings (key `calsync`, the owner's Apps Script field names) are edited in Settings, hidden on screens of 599 px and narrower. Each source is read from now minus its after-buffer to the end of the window plus its before-buffer, so a source event that just ended still has its running copy; a copy is matched to its source by the label and the id after it (any id without spaces, so copies of events with unusual ids are not made again); the outcome of a run is saved on top of the state as it is then, so switching the sync off during a run stays off. The last run has its own key (`cs:run:…`) next to the one with the encrypted token, so a run never writes the token back after Off or "Delete your data". All-day events are read a day wider on both sides, because two calendars can have different time zones: a copy stays when its source is in the window in either zone, and is made only when it is in both. Choosing a frequency hands the Google renewal token to the server (`PUT /calsync/token`); **Uit** takes it back (`DELETE`). The server copies events every 15 minutes (cron) at the chosen frequency. After a settings change, or with **Nu synchroniseren**, the app asks for a run (`POST /calsync/run`) and shows "N nieuw, N bijgewerkt, N verwijderd". Copies carry a label (`Sync-NNNNN:`); a label already in the destination calendar is adopted. **Kopieën wissen** removes them in rounds.

### Google Tasks (advanced)

Off until connected, per Google account (Wim 2026-12-06): every Google account on Settings › Accounts (the main one too) opens a page of its own (Windows and web: a page inside Settings, `GoogleAccountPage`, the header arrow back to Accounts; Android: a page of the Settings dialog, Back to Accounts) titled with its address, holding "Google Tasks (geavanceerd)": an information block (`gtt.intro` and `gtt.warning`), then that account's connection with its counts and Loskoppelen, or the three steps and the `oauth_token` field (the address field only when the account has none). The row of an account whose times are on says so (`gtt.rowOn`). The server (`worker/src/gtasktimes.js`) exchanges the pasted token for an Android master token, checks it against that account's own Tasks API list ids (the app reads them with that account's sign-in, else sends the list ids of Planner's sources of that account), and keeps every account's sign-in sealed under `gtt:<googleSub>` as `{accounts: [{email, master, device}]}` (at most 10; the same account again replaces its sign-in; the first version's single `{email, master, device}` reads as a list of one). `GET /gtasktimes/tasks` reads every connected account and answers `accounts` and all tasks, each with the `email` of its account; `DELETE /gtasktimes/connect?email=` forgets one account (without `email`, as older apps send it, all); disconnecting an extra Google account forgets its own too (`tokens.js`). The apps match an account by its e-mail (`accountTimes` / Android `GtaskTimes.accountView`); a connection whose e-mail matches no Google account shows on the main account's page. Google's Android sign-in refuses clients that offer ALPN, so the worker writes that request over a TLS socket. `GET /gtasktimes/tasks` signs in as the Google Tasks app (access token kept in the worker's memory for at most 30 minutes), reads `TasksApiService/Sync` and answers per task the day, time, time zone, Google's deadline (a day, `details[18]`), title, done, whether it repeats and its series id. A repeating task comes as one task per future occurrence, each with its own id that the Tasks API never shows, so the apps match a task by id (the private id or its base64url form) or else by title and day (`lib/gtasktimes.js` `timesIndex`/`withGoogleTime`; Android `GtaskTimes`). The apps read it before they put Google tasks on screen (at most every 5 minutes, at once on the refresh button or pull-to-refresh, and once more within a load that finds an open task those times don't know, made in Google since, at most 3 times for the same task (`withoutTimes`, `askAgain`); the last answer is kept with the cached data, so a start shows the times at once) and put Google's moment on the task: the planning (1 hour long, shown as its start) for a source whose date is the planning, the deadline otherwise. Changing the time in Planner writes the day and time to Google with `PUT /gtasktimes/time` (the Google Tasks app's own Sync write, read back to confirm), and changing the deadline writes its day with `PUT /gtasktimes/deadline` (the same write with only `details[18]`, read back to confirm; `PUT /gtasktimes/done` ticks one occurrence of a repeating task off, or opens it again, with only `details[0]`, and checks that the later occurrences stayed as they were; the Tasks API's own `deadline` field is read, never written, since Google ignores it there); when the write fails, nothing is kept in Planner (the change is undone and the error shown). A repeating task's date and time are read-only in Planner (`planAccess`/`deadlineAccess`, spec "Read-only where the service can't hold it"). A master token Google refuses is deleted and named once as `expired` in `accounts` (410 when none is left); the apps remember it (`expiredEmails`) and that account's page asks to connect again. The Tasks API leaves most repeating tasks out, so the apps add them from this answer (`googleOnlyTasks`): per series the first open occurrence (as the Google Tasks app shows it), only from the source's own Google list (by its Tasks API id, else the list holding the source's own tasks), so a source of another Google account or list never gets them, and the title-and-day match also only looks in the task's own list. These have `gOnly`: read-only in Planner; completing, deleting, editing and planning them happens in Google Tasks (the panel says so; Openen in Google Tasks opens tasks.google.com itself, since these tasks have no link of their own). A task planned in its service's one date (Google Tasks or ClickUp, planning model) shows only its start, never an end, in the panel, the calendar's schedule and month lists and the widget (`startOnly`): the service keeps no end. In the day grid it is one row high (`noEnd`, planning.js / Android `Planning.noEnd`). Planned in Planner, it keeps its end.

### Notifications (Meldingen)

`src/lib/notify.js` works out, from the loaded data, which reminders to show: events (their own popup reminders, else the calendar's defaults), planned tasks and deadlines (with a lead time), all-day items at a chosen time, and timers running longer than a set number of hours. Windows shows them as Windows notifications; the web uses browser notifications while the tab is open.

## Data storage

| What | Windows | Website |
|---|---|---|
| Sign-ins | `%APPDATA%\Planner`, encrypted with `safeStorage` | `localStorage` (`planner.auth.<service>`) |
| Local copy of data, device settings (view, open tab, first-run done, the timer chosen with "Hier verdergaan") | `%APPDATA%\Planner` (the window's local storage) | `localStorage` |
| Writes waiting to be sent (outbox, `planner.outbox`), last option lists (`planner.options`), last answer time (`planner.lastOnline`) | same | same |
| Synced settings and planning | Server (the account's Durable Object, with a copy in Workers KV) | same |
| Calendar sync token | Server, encrypted, only while a frequency is on | same |
| Notion and ClickUp sign-ins | Server, encrypted, per Google account (`/tokens`); on the PC only the access token | same; in the browser only the access token |
| Phones' push tokens (timer notifications) | Server, per Google account (`/push/devices`), at most 10; the PC sends but stores none | same |

Window size and position, the mini timer's position and "Mini-timer altijd bovenop" are in the main process's electron-store file in the same folder (Windows only).

The Dev build uses `%APPDATA%\Planner Dev`.

## Android app

The Android app is described in [android.md](android.md): its components, how it loads and plans,
notifications and the background refresh, the widgets, the Wear OS watch app and where it stores
what. It follows the same
rules as above and reads and writes the same two synced documents.

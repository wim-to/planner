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
            │  │ sign-ins (KV, /tokens) · proxy for the     │
            │  │ website · calendar sync every 15 min ·     │
            │  │ serves web/dist                            │
            │  └─────────▲──────────────────────────────────┘
            │            │ /api/notion/ /api/clickup/ /sync/ /calsync/ /tokens /auth/
            │  ┌─────────┴───────────┐
            └──│ Website (browser)   │  same React UI, Google called directly
               └─────────────────────┘
```

- **The external service is the source of truth.** Events live in Google Calendar, tasks in Notion or ClickUp, time entries in Notion. Planner keeps only a local copy to open quickly and offline.
- **Two synced documents** on the server, per Google account: `settings` (projects, calendars, colours, notifications, calendar sync) and `planning` (ClickUp plan dates, which tasks belong to which meeting). See [planner-spec.md](planner-spec.md), section 3, and `src/lib/syncDoc.js`.
- **One UI, one platform door.** The UI reaches the system only through `src/platform/` (`kind`, `storage`, `request`, `signIn`, `notify`, `openExternal`, ...). On Windows that is `window.plannerAPI`; on the web, `platform/web.js` and `lib/webSession.js`.

## Components (Windows and website)

| Component | File | Responsibility |
|---|---|---|
| Main process | `windows/electron/main.cjs` | Window (size and position remembered), tray with the running timer, close to tray, start with Windows (`--hidden`), notifications, single instance, `app://` protocol, CSP, navigation and permission blocking. Registers every IPC handler through `handle()` (sender check). |
| Network door | `windows/electron/apiRequest.cjs` | One fixed host per service (Google Calendar, Notion, ClickUp, `planner.wim.to/sync/`, `/calsync/` and `/push/timer`); adds the token the renderer never sees; renews once on 401. |
| Sign-in | `windows/electron/auth.cjs`, `tokens.cjs` | Sign-in through the server with a local callback; tokens encrypted with `safeStorage`; the main Google account on the device; extra Google, Notion, ClickUp and Toggl accounts (several per service) taken from and handed to the server (`/tokens`). |
| Preload bridge | `windows/electron/preload.cjs` | `window.plannerAPI` through `contextBridge` ([api.md](api.md)). |
| Platform adapter | `windows/src/platform/` | The same interface on Windows and the web. |
| Store | `windows/src/store/useStore.js` | Loading calendars, events, tasks and timers; planning, saving, undo; synced documents; notifications. |
| API clients | `windows/src/lib/google.js`, `notion.js`, `clickup.js` | Calls through `platform.request`; never notify guests unless the user confirms. |
| UI | `windows/src/App.jsx`, `components/` | Top bar, calendar (day, 3 days, week, month), tasks and time sidebar (a dock on the phone), side panels (one shell, `SidePanel`/`PanelActions`/`PanelForm` in `ui.jsx`, for every panel: event, task, time entry, "+", Tonen, Zoeken, the stop form, Settings and its pickers; pop-ups only for yes / no / OK), first-run setup. |

The website build (`npm run build:web`, Vite `--mode web`) writes `web/dist`, which the worker serves with Workers static assets. Its CSP allows `connect-src 'self' https://www.googleapis.com https://people.googleapis.com`: Google Calendar, Google Tasks and Google Contacts (read only) are called directly, Notion and ClickUp through the same-origin proxy (their APIs refuse browser calls).

## System flow

### Sign-in

Every service signs in through the server, which holds the client secrets ([sign-in-setup.md](sign-in-setup.md)). Windows uses PKCE with a local `127.0.0.1` callback; the website uses PKCE with a redirect back to planner.wim.to (verifier in `localStorage` for at most 15 minutes, so a callback in another tab still works; tokens in `localStorage`). Google tokens are renewed on expiry or a 401; a refused renewal marks the account "sign in again".

Google is signed in on each device; **Notion and ClickUp follow the Google account**. After a Notion or ClickUp sign-in the app hands the token answer to the server (`PUT /tokens/<service>`); on start, after the Google sign-in, on focus and after a 401 it takes them from there (`GET /tokens`, `POST /tokens/<service>/refresh`). The device keeps only the access token: the server keeps the refresh token, encrypted, and renews Notion itself (Notion rotates refresh tokens, so two devices renewing on their own would lock each other out). A sign-in from before this is uploaded once. **Loskoppelen** deletes it on the server, so every device loses it. Windows (`auth.cjs`), the web (`lib/webSession.js`) and Android (`data/auth/Accounts.kt`, `data/api/TokensClient.kt`) do the same ([planner-spec.md](planner-spec.md), section 3).

**Several accounts per connection** (2026-11-30). Besides the main Google account (the identity, kept on the device) the user can add extra Google accounts and several Notion, ClickUp and Toggl accounts; the server keeps them all (`POST /tokens/<service>` adds one and answers its `acct`, `GET /tokens` lists `accounts`, `POST /tokens/<service>/<acct>/refresh`, `DELETE /tokens/<service>/<acct>`). On Windows and the web `platform.accounts()` returns, besides the per-service `connected` flags, `list: { google: [{acct: 'main', name, main: true}, ...], notion: [{acct, name, expired?}], ... }`; `signIn(service, {add})`, `signOut(service, acct)` and `request({account, acct, ...})` take the account. A Notion database, ClickUp list, Google Tasks list, time database or Toggl setting keeps the `acct` it was picked with (`lib/settings.js`: `acctOf`, `googleAcctOf`, `sourceConnected`); calendars carry the Google account they came from (`lib/calendars.js`: `calendarAcct`, `calendarsByAccount`), so `lib/google.js` reads and writes each event with its own account. The store keeps one API client per service and account; Toggl is loaded with one `me/time_entries` call per account, throttled per account. Calendar sync on the server works with the main account's calendars only, and an event can't be moved to a calendar of another account. A sign-in from before the server kept the accounts shows as account `"0"` until it is uploaded once.

**Toggl editing** (2026-11-30). The Toggl panel (`components/Panels.jsx`, `TogglPanel`) changes the description, the Toggl project and the times (`PUT workspaces/{wid}/time_entries/{id}`, `lib/toggl.js` `togglEntryBody`) and deletes an entry after a yes/no question (`DELETE`); the answer replaces or removes the entry in the shown list without loading Toggl again (`replaceTogglEntry`). The Windows network door and the web pass-through accept only those two writes besides the GET calls.

### Planning

- **A task in the calendar:** dragging a Notion task writes its planning date property; a ClickUp task's plan date is kept in the synced `planning` document (ClickUp gets only the deadline and status).
- **A time slot:** an event in the chosen time-slot calendar whose description lists the project and its tasks with links ([planner-spec.md](planner-spec.md), section 4). Reordering or adding tasks rewrites the description. The tasks inside a slot or meeting can be dragged out (planned on their own), into another slot or meeting, or within their slot (reorder); the list after a drop comes from one rule on both platforms (`dropIntoList` in `windows/src/lib/planning.js`, `Slots.dropInto` on Android), the insertion index counting the rows as drawn. A meeting keeps its order in the optional order number `o` of each link in the `planning` document (`orderMeeting` / `placeInMeeting` on Windows, `MeetingOrder` on Android).
- **Snapping into a slot and the block menu:** a task dropped on or against a planned task or slot of its project snaps into a slot (`snapTarget` / `SlotSnap.target`); each task's own length is kept on its line in the slot description (`slotAfterLeave` / `Slots.afterLeave` shrink or dissolve a slot a task leaves). The block menu (`blockMenu` / `BlockMenu.actions`) converts or clones an event as a slot (`convertToSlot`, `cloneAsSlot` in the store and the repository) and splits or fits a slot (`splitSlot`, `fitSlot`, `slotSequence` / `BlockMenu.sequence`). Every change is undone from a snapshot of the slots and tasks it touches (`captureUndo` / `restoreUndo`, `capture` / `restore`).
- **A meeting (or any other timed event):** tasks linked to an event are kept in `planning.meetings`, so nothing is written into the event or invitation. Since 2026-12-02 every timed event that is not a slot takes tasks this way (`hostsTasks` in `windows/src/lib/planning.js`, `CalendarModel.takesTasks` on Android); the link format is unchanged. Writes to events with guests ask first whether to notify them.
- **Panel filters:** Taken and Tijd each keep their own project filter on the device (Windows/web: `device.tasksHidden` / `device.timeHidden` in `planner.device`, `src/lib/projectFilter.js`; Android: `tasks_hidden` / `time_hidden` in the device DataStore, `PanelFilter`). "Tonen" (the project `hidden` flag in the synced settings) filters the calendar only.
- **Main tab, Tijd period and property filters** (2026-12-03) are device-only too. Windows/web: `device.main`, `device.timePeriod`, `device.tasksFilter`, `device.timeFilter`, `device.tasksGroup`, `device.tasksDates`, `device.tasksShowDone` (`src/lib/taskRange.js`) (`src/lib/facets.js`, `src/lib/timePeriod.js`); Android: `main_tab`, `time_period`, `tasks_filter`, `time_filter`, `tasks_group`, `tasks_dates`, `tasks_show_done` in `planner_device` (`Facets.kt`, `TimePeriod.kt`, `TaskRange.kt`). Where a task's planning lives follows from its source's chosen dates (`src/lib/taskDates.js`, `TaskDates.kt`).
- **Dragging (Android):** `DragController` lets one source own a drag at a time (`start` returns false while another runs), so a task inside an event that is lifted together with the event never leaves a stuck box. A "cancel" drop target over the top bar ends a drag without a drop.
- **Guests:** the guest chips, suggestions and the attendees written to Google follow the same rules in `windows/src/lib/guests.js` and Android's `data/model/Guests.kt` (kept attendees are sent back unchanged, like an RSVP). A new or changed guest list asks whether Google should e-mail the guests (`sendUpdates=all` or `none`).
- **Undo:** the last change can be undone for six seconds. Recurring events ask "this event / this and following / all".

### Time tracking

A timer is a page in the project's Notion time-entries database, with the same properties as Time Tracker for Notion, so either app adopts the other's running timer ([planner-spec.md](planner-spec.md), section 5). The extra fields of a time database (`project.time.extraProps`) have their rules in `src/lib/extraFields.js` and, on Android, `data/model/ExtraFields.kt`, the same per Notion type; the poll's guards (`reconcileEntries` / `TimeTracking.reconcile`) keep a timer this device just started or stopped as it is for 60 seconds.

"Recent" (the last 15 stopped entries, `recentQuery`/`mergeRecent` in `src/lib/timeTracking.js`, `TimeTracking.recentFilter`/`mergeRecent` on Android) is one Notion query per time project, run with every refresh next to the running timers; a failed project keeps its old entries and shows "Opnieuw proberen". When several timers run, `currentRunning(entries, activeTimerId)` / `TimeTracking.current(entries, activeTimerId)` picks this device's timer: the one chosen with "Hier verdergaan" while it runs, else the newest. The choice is device-only (Windows/web `localStorage` `planner.activeTimer`, Android the cache file). Date and time display goes through `src/lib/format.js` and `data/model/DisplayFormat.kt` (the same output); the synced `dateFormat` also names a timer without a description.

### Making something new: one "+"

"+" is the only way to create an item, the same in both apps: Afspraak, Tijdslot, Taak and Timer (`offeredKinds` in `src/lib/newKinds.js`, `NewKinds.offered` on Android; Timer only with time tracking). Windows and the web open it in the side panel (panel type `new`, with `kind`, `start`/`end` and an optional `task`; `newTimer` from the tray is the same panel with Timer); Android opens the FAB menu, or for a tapped free time a bottom sheet with the same choice. Timer starts now (`startTimer`) without a chosen time and records the chosen range otherwise (`createEntry` / `PlannerRepository.createEntry`, `TimeTracking.entryProperties`). Every form is in a side panel (`SidePanel` in `components/ui.jsx`, the one shell all panels share: header, body, actions footer) or, on Android, a bottom sheet (`InputSheet`) or full screen; `Dialog`/`Confirm` and `AlertDialog` are only for yes / no / OK.

### Mini timer (Windows)

The mini timer is the same window in a compact mode, not a second window: one renderer, one store, so there is no second poll or second set of notifications. `window:setMini` (through `handle()`, a boolean) resizes the window to `MINI` (`electron/windowState.cjs`, kept on screen with `miniBounds`), makes it always on top when "Mini-timer altijd bovenop" is on and tells the renderer (`window:mini`), which shows `MiniTimer`. The mini position and the always-on-top choice are device-only (electron-store). On Windows 11 22H2+ the window uses `backgroundMaterial: 'mica'` and the renderer makes its background transparent (`?mica=1`); older Windows keeps the solid background. The security setup is unchanged (sandbox, contextIsolation, CSP, sender checks).

### Timer notifications on the phone (Firebase Cloud Messaging)

Each device sees the others' timers by loading Notion (every 60 seconds while open, every 30
minutes in the background on Android). So that a timer started on the PC shows on the phone at once,
the timer actions go through the Planner server to the phone as a push message:

1. **Android registers** (`data/repo/PushRegistrar.kt`, `data/api/PushClient.kt`): while signed in
   with Google (which settings sync uses) the app asks Firebase for a push token (auto-init is off,
   so none exists before) and hands it to `PUT /push/devices`. At start, and after every Google
   sign-in; a new token from Firebase (`onNewToken`) is registered too. **Afmelden** of Google first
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

### Offline

Spec section 6, "Offline". Every request of the UI goes through one `send` in `useStore.init`:
its answers set `online` and `lastOnline` (no answer = offline, any answer = online; back online
sends the queue and refreshes). The API clients get `outbox.request` (`src/lib/outbox.js`) as
their request door: reads and non-item writes pass straight through; an item write that gets no
answer, or that comes while its service has writes waiting, is queued and answered with a made-up
answer (`optimisticAnswer`: the request's fields on top of the item as the app has it,
`toGoogleRaw` for events, a temporary `local-…` id for new pages and tasks). `flushOutbox` runs
before every refresh and poll; `remapId` swaps a temporary id for the real one everywhere.
Loads pass their results through `overlay` with `outbox.targets(service)`, so a waiting change is
never undone by a refresh. The offline copy (`planner.cache`, dates packed as `{$d}`) is saved a
second after any cached slice changes. Option lists (opdrachten, people, related pages) keep their
last successful answer in `planner.options` for use without a connection. Android does the same
in `data/model/Outbox.kt`: `ServiceCaller` sends every Google, Google Tasks, Notion and ClickUp
write through it and reports each answer (`answered`), `PlannerRepository.flushOutbox` runs before
every refresh and as soon as an answer comes after none, `keepQueued` keeps waiting changes over a
load, and `remap` swaps a temporary id in the loaded data and the planning document. The queue is
`planner_outbox.json` in the no-backup folder; `PlannerData.onlineAt` is the last time a refresh
reached every service (the indicator's "last updated").

### Settings and planning sync

`src/lib/syncDoc.js` keeps a local copy, saves 1 s after a change with the version it was based on, pulls on start, on focus and every minute, and on a 409 merges the local unsaved keys onto the newer copy.

### Calendar sync (Agendasynchronisatie)

Settings (key `calsync`, the owner's Apps Script field names) are edited in Settings, hidden on screens of 599 px and narrower. Choosing a frequency hands the Google renewal token to the server (`PUT /calsync/token`); **Uit** takes it back (`DELETE`). The server copies events every 15 minutes (cron) at the chosen frequency. After a settings change, or with **Nu synchroniseren**, the app asks for a run (`POST /calsync/run`) and shows "N nieuw, N bijgewerkt, N verwijderd". Copies carry a label (`Sync-NNNNN:`); a label already in the destination calendar is adopted. **Kopieën wissen** removes them in rounds.

### Notifications (Meldingen)

`src/lib/notify.js` works out, from the loaded data, which reminders to show: events (their own popup reminders, else the calendar's defaults), planned tasks and deadlines (with a lead time), all-day items at a chosen time, and timers running longer than a set number of hours. Windows shows them as Windows notifications; the web uses browser notifications while the tab is open.

## Data storage

| What | Windows | Website |
|---|---|---|
| Sign-ins | `%APPDATA%\Planner`, encrypted with `safeStorage` | `localStorage` (`planner.auth.<service>`) |
| Local copy of data, device settings (view, open tab, first-run done, the timer chosen with "Hier verdergaan") | `%APPDATA%\Planner` (the window's local storage) | `localStorage` |
| Writes waiting to be sent (outbox, `planner.outbox`), last option lists (`planner.options`), last answer time (`planner.lastOnline`) | same | same |
| Synced settings and planning | Server (Workers KV, per Google account) | same |
| Calendar sync token | Server, encrypted, only while a frequency is on | same |
| Notion and ClickUp sign-ins | Server, encrypted, per Google account (`/tokens`); on the PC only the access token | same; in the browser only the access token |
| Phones' push tokens (timer notifications) | Server, per Google account (`/push/devices`), at most 10; the PC sends but stores none | same |

Window size and position, the mini timer's position and "Mini-timer altijd bovenop" are in the main process's electron-store file in the same folder (Windows only).

The Dev build uses `%APPDATA%\Planner Dev`.

## Android app

The Android app is described in [android.md](android.md): its components, how it loads and plans,
notifications and the background refresh, the widgets and where it stores what. It follows the same
rules as above and reads and writes the same two synced documents.

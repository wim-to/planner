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
| Network door | `windows/electron/apiRequest.cjs` | One fixed host per service (Google Calendar, Notion, ClickUp, `planner.wim.to/sync/` and `/calsync/`); adds the token the renderer never sees; renews once on 401. |
| Sign-in | `windows/electron/auth.cjs`, `tokens.cjs` | Sign-in through the server with a local callback; tokens encrypted with `safeStorage`; Notion and ClickUp taken from and handed to the server (`/tokens`). |
| Preload bridge | `windows/electron/preload.cjs` | `window.plannerAPI` through `contextBridge` ([api.md](api.md)). |
| Platform adapter | `windows/src/platform/` | The same interface on Windows and the web. |
| Store | `windows/src/store/useStore.js` | Loading calendars, events, tasks and timers; planning, saving, undo; synced documents; notifications. |
| API clients | `windows/src/lib/google.js`, `notion.js`, `clickup.js` | Calls through `platform.request`; never notify guests unless the user confirms. |
| UI | `windows/src/App.jsx`, `components/` | Top bar, calendar (day, 3 days, week, month), tasks and time sidebar (a dock on the phone), side panels, settings, first-run setup, search palette. |

The website build (`npm run build:web`, Vite `--mode web`) writes `web/dist`, which the worker serves with Workers static assets. Its CSP allows `connect-src 'self' https://www.googleapis.com`: Google Calendar is called directly, Notion and ClickUp through the same-origin proxy (their APIs refuse browser calls).

## System flow

### Sign-in

Every service signs in through the server, which holds the client secrets ([sign-in-setup.md](sign-in-setup.md)). Windows uses PKCE with a local `127.0.0.1` callback; the website uses PKCE with a redirect back to planner.wim.to (verifier in `localStorage` for at most 15 minutes, so a callback in another tab still works; tokens in `localStorage`). Google tokens are renewed on expiry or a 401; a refused renewal marks the account "sign in again".

Google is signed in on each device; **Notion and ClickUp follow the Google account**. After a Notion or ClickUp sign-in the app hands the token answer to the server (`PUT /tokens/<service>`); on start, after the Google sign-in, on focus and after a 401 it takes them from there (`GET /tokens`, `POST /tokens/<service>/refresh`). The device keeps only the access token: the server keeps the refresh token, encrypted, and renews Notion itself (Notion rotates refresh tokens, so two devices renewing on their own would lock each other out). A sign-in from before this is uploaded once. **Loskoppelen** deletes it on the server, so every device loses it. Windows (`auth.cjs`), the web (`lib/webSession.js`) and Android (`data/auth/Accounts.kt`, `data/api/TokensClient.kt`) do the same ([planner-spec.md](planner-spec.md), section 3).

### Planning

- **A task in the calendar:** dragging a Notion task writes its planning date property; a ClickUp task's plan date is kept in the synced `planning` document (ClickUp gets only the deadline and status).
- **A time slot:** an event in the chosen time-slot calendar whose description lists the project and its tasks with links ([planner-spec.md](planner-spec.md), section 4). Reordering or adding tasks rewrites the description.
- **A meeting:** tasks linked to an event with guests are kept in `planning.meetings`, so nothing is written into the invitation. Writes to events with guests ask first whether to notify them.
- **Undo:** the last change can be undone for six seconds. Recurring events ask "this event / this and following / all".

### Time tracking

A timer is a page in the project's Notion time-entries database, with the same properties as Time Tracker for Notion, so either app adopts the other's running timer ([planner-spec.md](planner-spec.md), section 5). The extra fields of a time database (`project.time.extraProps`) have their rules in `src/lib/extraFields.js` and, on Android, `data/model/ExtraFields.kt`, the same per Notion type; the poll's guards (`reconcileEntries` / `TimeTracking.reconcile`) keep a timer this device just started or stopped as it is for 60 seconds.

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
| Local copy of data, device settings (view, open tab, first-run done) | `%APPDATA%\Planner` (the window's local storage) | `localStorage` |
| Synced settings and planning | Server (Workers KV, per Google account) | same |
| Calendar sync token | Server, encrypted, only while a frequency is on | same |
| Notion and ClickUp sign-ins | Server, encrypted, per Google account (`/tokens`); on the PC only the access token | same; in the browser only the access token |

The Dev build uses `%APPDATA%\Planner Dev`.

## Android app

The Android app is described in [android.md](android.md): its components, how it loads and plans,
notifications and the background refresh, the widgets and where it stores what. It follows the same
rules as above and reads and writes the same two synced documents.

# Project structure

```
planner/
├── .editorconfig                     Editor rules (LF, 4 spaces; Kotlin 140 columns)
├── .gitattributes                    LF everywhere; *.bat, *.ps1 → CRLF; binaries
├── .github/
│   ├── dependabot.yml                Weekly npm (windows/), Gradle (android/) and Actions updates
│   ├── pull_request_template.md      Plain-language PR description, PC and phone test steps, checklist
│   └── workflows/
│       ├── ci.yml                    Windows checks (+ website build), Windows installer smoke test, Android, Worker
│       ├── screenshots.yml           Screenshot run: the Windows app on Windows, a picture of every step (started by hand)
│       ├── emulator.yml              Emulator tests: the Android app on an emulator in demo mode (started by hand)
│       ├── agent-testers.yml         AI testers: Claude Code agents use the phone app and the PC screens, report and score (started by hand)
│       └── release.yml               Version → Windows installer + Android APK → GitHub Release
├── .gitignore                        Build outputs (windows/dist, web/dist, release/), keystores, .env
├── CLAUDE.md                         Rules for Claude Code sessions
├── LICENSE                           Copyright notice: all rights reserved, no open-source licence
├── PRIVACY.md                        Privacy policy (web/public/privacy.html is made from it)
├── README.md
├── docs/                             planner-spec.md is the product specification for every platform
├── testers/                          AI testers (docs/testing.md): AGENT_BRIEF.md, personas.json, run_agent.sh,
│                                     summarize.py (matrix, SUMMARY), android/phone.py (the phone tools),
│                                     desktop/ (desktop.mjs: PC tools in Chrome; demo-api.js: made-up accounts and data)
├── web/
│   ├── public/                       Static files copied into the website: privacy policy, icons
│   └── dist/                         The website, built by `npm run build:web` in windows/ (git-ignored)
├── worker/                           Planner's server at planner.wim.to (Cloudflare Worker, no dependencies)
│   ├── wrangler.toml                 Worker name, planner.wim.to, public client IDs, KV, cron, [assets] = ../web/dist, [build]
│   └── src/                          index.js (routes), oauth.js (sign-in with Google, Notion, ClickUp), sync.js (settings
│                                     and planning documents), writer.js + writerclient.js + accountstore.js (the storage of one
│                                     account: a Durable Object, how to ask it, and how it took over from Workers KV), timeout.js (30 second limit on its own calls), proxy.js (Notion/ClickUp/Toggl pass-through for the web),
│                                     calsync.js (calendar sync on a schedule), tokens.js (Notion, ClickUp and Toggl
│                                     sign-ins per Google account), push.js + fcm.js (timer notifications to the
│                                     phones through Firebase Cloud Messaging), gtasktimes.js (Google Tasks (advanced)
│                                     test: unofficial Android sign-in and Tasks sync), places.js (Google Maps place
│                                     suggestions for an event's location), weather.js (an opened item's weather: Google finds the place, Open-Meteo the forecast), drive.js (the files chosen in Google's picker, for an event's attachments), mcp.js + mcptools.js + mcptasks.js + mcptime.js + mcproutines.js + mcpauth.js
│                                     (MCP server for Claude, its tools, its task, time and routine tools and its sign-in, docs/mcp.md), routinesources.js
│                                     (every project's routine databases, as the phone's RoutineSources), page.js
│                                     (browser pages), tests
├── windows/                          The Electron app, and the React UI shared with the website
│   ├── .nvmrc                        Node.js version (24), used by CI and for development
│   ├── package.json                  Scripts (dev, build, build:web, check, dist, dist:dev), electron-builder config
│   ├── vite.config.js                One UI, two modes: Electron (app://, CSP connect-src 'self') and `--mode web`
│   │                                 (out to ../web/dist, CSP allows www.googleapis.com, people.googleapis.com)
│   ├── index.html                    Entry HTML (title "Planner")
│   ├── assets/                       icon.ico, icon-256.png (d-kalender-taart)
│   ├── electron-builder.dev.cjs      Dev installer: same build, installs as "Planner Dev" with its own NSIS guid
│   ├── eslint.config.js              Lint rules (the UI may not import Node.js/Electron)
│   ├── scripts/smoke-test-installer.ps1  CI: install, start and uninstall the installer on Windows
│   ├── scripts/privacy.mjs           Makes web/public/privacy.html from PRIVACY.md; its test fails when they differ
│   ├── scripts/screenshots.mjs       Screenshot run: starts the app and walks through it over the DevTools Protocol (testing.md)
│   ├── scripts/screenshots-lib.mjs   Its testable parts (find the page, match labels, the report table), with screenshots-lib.test.mjs
│   ├── electron/                     Main process; every file but main.cjs/preload.cjs is Electron-free and unit tested
│   │   ├── main.cjs                  Window, tray, notifications, start with Windows, IPC handlers (sender-checked), app:// protocol
│   │   ├── preload.cjs               contextBridge → window.plannerAPI
│   │   ├── apiRequest.cjs            The one network door: fixed base address per service (the path is checked so a request can't leave it), adds the token, renews on 401
│   │   ├── timeoutFetch.cjs          The 30 second limit on every request of the main process
│   │   ├── auth.cjs                  Sign-in with Google, Notion and ClickUp (browser + local callback), token renewal
│   │   ├── tokens.cjs                The sign-ins encrypted at rest with safeStorage (DPAPI)
│   │   ├── tray.cjs                  Tray menu and tooltip (with the running timer), taskbar jump list
│   │   ├── updater.cjs               Automatic updates from GitHub Releases (not in the Dev build)
│   │   ├── windowState.cjs           Window size and position (and the mini timer's), kept on a screen that still exists
│   │   ├── bundlePath.cjs            Safe app://bundle/ → dist/ file mapping
│   │   └── openArgs.cjs              .ics files and webcal links Windows opens Planner with (command line)
│   └── src/
│       ├── main.jsx                  React root
│       ├── App.jsx                   Theme, first-run gate, top bar, rail of four places, "+" and timer, views, the calendar's side panel/sheet, shortcuts, shortcuts help
│       ├── index.css                 Fluent 2 tokens (light and dark, contrast-checked) and all component styles
│       ├── i18n.js, i18n.test.js     translate(), the six locale tables; the test checks every language has the same keys
│       ├── dnd.js                    Pointer drag and drop (mouse, pen, touch)
│       ├── platform/                 The only place the UI touches the system: electron.js (window.plannerAPI),
│       │                             web.js (redirect sign-in, localStorage), storage.js
│       ├── store/useStore.js         All state and actions (Zustand): load, plan, save, undo, timers, sync
│       ├── components/               Calendar, Tasks, Routines, Time (with Lopende timers, Recent, the Windows mini timer), TabTop (period and grouping chips, filter), TickCircle, ProjectChips, CalendarFilter, MoveArrows (up/down arrows on sortable rows), RoutineSettings (a project's routine databases and order), Panels (event, slot, task, time, "+", Tonen, Zoeken, stop, Settings), Settings, BlockMenu (a calendar block's right-click menu), FormParts (an item form's cards, status button, read-only field), DateChips (deadline and planning labels), ui (SidePanel: the one panel shell), Onboarding, ui
│       ├── lib/                      Plain modules, each with a *.test.js where it has logic
│       │   ├── google.js, notion.js, clickup.js   The Calendar, Notion and ClickUp clients (through the platform's request door)
│       │   ├── gtasks.js             Google Tasks client and task mapping (with the Google sign-in)
│       │   ├── toggl.js              Toggl Track: client (GET, start, stop, edit, delete), scope matching, load throttle
│       │   ├── planFields.js         A task's Wanneer fields: day, start, end, quick days, its project's time slots
│       │   ├── planning.js           Time-slot descriptions, meeting links, deadline buckets, day layout
│       │   ├── meetingNotes.js       Meeting notes per project: link on the Google event, new note, notes to link
│       │   ├── timeTracking.js       Timer rules shared with Time Tracker for Notion (also Recent, running timers, start again)
│       │   ├── format.js             Date and time formats of Settings (as Time Tracker), also for the date and time fields
│       │   ├── settingsOverview.js   The line under each page in the list of settings pages
│       │   ├── listDefaults.js       "Save as default" of Taken, Routines, Tijd and the drawer (synced `listDefaults`, the phone's texts)
│       │   ├── drawerFilter.js       The calendar's filter (calendars) and the side panel's filter (projects, sources, categories)
│       │   ├── tickState.js          The tick circle of tasks and routines: how full, done, what a click does
│       │   ├── routineSources.js     A project's routine databases (`projects[].routineSources`), or the shared pair
│       │   ├── listReorder.js        Moving rows with the up and down arrows
│       │   ├── taskTemplate.js       Planner's own Notion task database (New Notion database)
│       │   ├── headerLines.js        The lines under the weekday and date, only as many as the days need
│       │   ├── language.js           The language setting: System and the six languages, which one is used, the date locale
│       │   ├── settings.js, syncDoc.js  The synced settings/planning documents, offline copy and merge
│       │   ├── outbox.js             Offline writes: the queue at the request door, made-up answers, sending again, conflicts
│       │   ├── calsync.js            Calendar sync settings and server calls
│       │   ├── gtasktimes.js         Google Tasks (advanced): server calls and matching Google's times to tasks
│       │   ├── places.js             Google Maps place suggestions for an event's location (POST /places/)
│       │   ├── weather.js            Which opened items show the weather, and asking for it (POST /places/weather)
│       │   ├── timerPush.js          Tells the phones about timer actions (POST /push/timer)
│       │   ├── notify.js             Which reminders to show when
│       │   ├── statusEvents.js       Out of office, focus time, working location: where Google takes them, their fields
│       │   ├── commands.js           Search, keyboard shortcuts, undo
│       │   ├── newKinds.js           What "+" offers (Afspraak, Tijdslot, Taak, Timer), timer now or for a chosen range, where a task can go
│       │   ├── calendarImport.js     Calendar files (.ics) and links (Google Calendar, Outlook, webcal) opened, dropped or pasted
│       │   ├── recurring.js          "This event / this and following / all" edits; the new series of a split (its COUNT or UNTIL)
│       │   ├── layers.js             The open layers (panels, pop-ups, menus): Escape closes the top one only
│       │   ├── formState.js          Form rules: what a reload may overwrite, end after start, when a range needs an end date
│       │   ├── emptyStates.js        Why Taken or Tijd shows nothing (loading, not set up, filtered, empty); one combined load error
│       │   ├── uiHelpers.js          Interface rules without a window: keyboard clicks, arrow keys, Tab inside a modal layer
│       │   ├── guests.js             Guest chips, suggestions and the attendees written to Google
│       │   ├── calendars.js          Calendars of others: grouping, busy-only events; a calendar's Google account, moving or copying an event between calendars
│       │   ├── onboarding.js         First-run steps
│       │   ├── loadedSpan.js         The weeks kept loaded; the load guard (an older load never overwrites newer state)
│       │   ├── webSession.js         The website's sign-ins and request door (same path check as apiRequest.cjs)
│       │   ├── timeoutFetch.js       The 30 second limit on every request of the website
│       │   ├── dates.js, pkce.js
│       └── locales/                  nl-BE (default), en-GB, fr, de, es, it
└── android/                          Android app (Gradle project root)
    ├── build.gradle.kts              Plugin declarations (versions come from the catalog)
    ├── settings.gradle.kts           rootProject.name "Planner" (the APK file name prefix)
    ├── gradle/
    │   ├── libs.versions.toml        Version catalog: AGP 9.4, Kotlin 2.4, all libraries (Glance for widgets)
    │   └── wrapper/                  Gradle 9.8.1
    ├── gradlew, gradlew.bat
    ├── scripts/                      Release helpers, shared with the android-app template
    │   ├── release_version.py        Tag parsing, next version, versionCode, "is newer" (also used for the Windows version)
    │   ├── decode_keystore.py        Decodes the keystore secret tolerantly, explains failures
    │   ├── VerifySigningKey.java     Checks the key password before the build
    │   ├── emulator-flows.sh         Emulator tests: walks through the app in demo mode (testing.md)
    │   ├── emulator_ui.py            Reads the emulator's screen and the app's DataStore for those tests
    │   └── tests/                    unittest suites for the Python scripts
    ├── shared/kotlin/…/watch/        WatchModel.kt: what phone and watch send each other; CompactIcons.kt: the compact calendars' icons (compiled into both apps)
    ├── wear/                         The Wear OS watch app (same app ID and key as the phone app)
    │   ├── build.gradle.kts          Version from the root project, release signing, printApkBaseName (Planner-Watch-x.y.z)
    │   ├── src/main/kotlin/…/wear/   MainActivity, WatchStore (the copy of the phone's snapshot), PhoneListener (Data Layer),
    │   │                             Surfaces (tiles, complications, the timer chip), WatchView (plain logic), ui/, tiles/, complications/
    │   ├── src/main/res/             Strings in the six languages, icons, backup rules (nothing backed up)
    │   └── src/test/kotlin/…/        WatchViewTest
    └── app/
        ├── build.gradle.kts          App ID to.wim.planner, versioning, signing, lint, dependencies, printApkBaseName
        ├── proguard-rules.pro        Notes on R8 and the keep rules it needs (Firebase brings its own)
        ├── google-services.json      Firebase project planner-wim (timer notifications); no secrets
        ├── src/debug/res/values*/    Debug build only: the "Planner Dev" name, in every language
        ├── src/debug/kotlin/…/demo/  Debug build only: demo mode for the emulator tests (made-up data, no network)
        ├── src/release/kotlin/…/demo/ Release build: a DemoSetup that never turns demo mode on
        ├── src/test/kotlin/…/        JVM unit tests (see testing.md)
        ├── src/testDebug/kotlin/…/   JVM unit tests of the debug-only demo mode
        └── src/main/
            ├── AndroidManifest.xml   Permissions, sign-in link, share target, calendar files and links, receivers, refresh job, widgets
            ├── kotlin/to/wim/planner/
            │   ├── PlannerApp.kt     Creates accounts, repository and stores; starts notifications and the refresh
            │   ├── MainActivity.kt   Compose host; sign-in links, notification and widget targets, shared text, calendar files and links
            │   ├── data/
            │   │   ├── api/          GoogleCalendarClient, GoogleTasksClient, GoogleScope, NotionClient, ClickUpClient, SyncClient, PushClient, Http (retries)
            │   │   ├── auth/         Accounts and Auth: PKCE sign-in through the server, token renewal
            │   │   ├── model/        Plain logic: Settings, DisplayFormat, Slots, Membership, EventKinds (what an event is), Planning, PlanForm (the task's Wanneer card), TimeTracking, NewKinds, RemoteTimer, Reminders, Recurrence, Guests, Agenda, LoadedSpan (weeks kept loaded), WatchData (what the watch shows), TaskProps, TaskCompletion (ticking a task off), SyncMerge, Outbox (offline writes), OutboxLookup (finds an item whose create got no answer), EventCopy (an event copied to a calendar of another Google account), CalendarImport (.ics files and calendar links)
            │   │   └── repo/         PlannerRepository, DocSyncer (synced documents), PushRegistrar (push token), AndroidStores (DataStore, tokens, offline copy, outbox file), Notices
            │   ├── health/           Health Connect: reading (HealthConnect), ticking routines off (HealthSync), its privacy link
            │   ├── notify/           Notifications, Alarms, Background (reschedule, timer notification), Receivers (reminder, Stop, boot, refresh job), TimerPushService (timer pushes)
            │   ├── widget/           Widgets.kt: the eight Glance widgets and their receivers
            │   ├── watch/            WatchSync (snapshot to the watch), WatchListener and WatchActions (the watch's taps)
            │   ├── ui/
            │   │   ├── calendar/     Stages (month and hours, and the handle between them), TimeGrid (the hours of a day or week; marking a range), EdgePull (past the end to the next day), ScheduleWeeks (the list per week), MonthView, ScheduleView, DateTile, TimeMark
            │   │   ├── tasks/        TasksPanel (the Tasks sheet or pane), PanelFilterSheet (Taken's and Tijd's own filter)
            │   │   ├── dialogs/      EventDialog, EventExtraRows (its time zone, visibility, Google Meet, guest permissions and attachments), TaskDialog (with its Wanneer card), TimeDialogs (time entry; the new timer, timer-for-a-time, stop and new task sheets), AsSlotSheet (an event into a time slot, from the block menu), ImportSheet (several events of a calendar file)
            │   │   ├── settings/     SettingsScreen (the list of pages and the pages), SettingsOverview, ThemePreview, ProjectEditor, ColorPicker
            │   │   ├── time/         TimeScreen (the menu's Tijd: Lopende timers, Recent)
            │   │   ├── onboarding/   First-run steps
            │   │   ├── drag/         Drag and drop between Tasks and the calendar
            │   │   ├── components/   Shared rows, pickers, InputSheet (bottom-sheet forms), confirmation dialogs, StatusButton, DateChips (deadline and planning labels), place hints, Kept (form state that survives a rotation; messages above an open form)
            │   │   ├── theme/        Material 3 theme
            │   │   └── MainScreen.kt, PlannerRoot.kt, SearchScreen.kt, Format.kt
            │   └── viewmodel/        PlannerViewModel, CalendarRange, PanelFilter, FormStore (what open forms hold over a rotation)
            └── res/
                ├── drawable/, mipmap-anydpi-v26/   Launcher icon layers, place and widget icons
                ├── layout/                         The widget timer (a ticking Chronometer, small and large)
                ├── values/, values-nl, -fr, -de, -es, -it/   Strings (English, Dutch, French, German, Spanish, Italian), colours, themes
                └── xml/                            Backup rules (only the settings file), widget definitions, locales_config (per-app language)
```

## Responsibilities and layers

### Windows and the website

| Layer | Location | Rule |
|---|---|---|
| Privileged | `electron/` | Only place with Node APIs, the sign-in tokens, the file system and network |
| Bridge | `electron/preload.cjs` | One function per IPC channel, no logic beyond queueing early events |
| Platform | `src/platform/` | The UI's only door to the system: Electron bridge or the browser (localStorage, redirect sign-in) |
| State and logic | `src/store/useStore.js` | All async flows, persistence calls and API orchestration |
| Pure logic | `src/lib/` | No React, no `window`; network only through the `request` function passed in. Unit tested with `node --test`. |
| Presentation | `src/App.jsx`, `src/components/` | Render state and call store actions |

### Android

| Layer | Location | Rule |
|---|---|---|
| Data | `data/api`, `data/auth`, `data/repo` | HTTP, sign-in, persistence, caching, sync. No Compose. |
| Plain logic | `data/model` | No Android types, so it runs on the JVM and is unit tested |
| Logic | `viewmodel/` | Screen state as `StateFlow`; calls the repository |
| Background | `notify/`, `widget/`, `watch/` | Alarms, the timer notification and its Stop, the periodic refresh, the widgets, the watch |
| Watch app | `android/wear` | Only shows the phone's snapshot and sends taps to the phone; no network, no sign-in |
| UI | `ui/` | Compose functions driven by ViewModel state |

## What should NOT go where

- **Windows `src/`:** no direct `fetch` and no access to tokens. Go through `platform.request` (Electron: `apiRequest.cjs`; web: `lib/webSession.js`). A new host needs approval first (CLAUDE.md).
- **Windows `src/lib/`:** no imports of the store, `window.plannerAPI` or React. Keep it pure so tests run without Electron.
- **Android `ui/`:** no repository calls. Go through a ViewModel.
- **Every platform:** changes to the synced settings or planning documents follow docs/planner-spec.md, section 3, so every device keeps reading them.
- **`release/`** (created by `npm run dist`) and keystores are build outputs and are git-ignored.

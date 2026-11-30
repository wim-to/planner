# Planner: product and data specification (all platforms)

Planner plans Notion, ClickUp and Google Tasks tasks into Google Calendar and tracks time in Notion. Three
clients share this contract: **web + Windows** (one React UI, `windows/`, built for Electron and
for the browser) and **Android** (Kotlin, Jetpack Compose, Material 3, `android/`). The
feature reference is the Planner artifact sources in `/mnt/project-files/planner-shadcn/src/`
(vanilla JS that talks to Google/Notion/ClickUp through Claude connectors via `call(...)`; the
native apps talk to the REST APIs instead). UI languages: Dutch (nl-BE, the default), English, French, German, Spanish and Italian, plus
"System" (the language of Windows, the browser or the phone; English when Planner doesn't have
it). Every user-visible string goes through the translation files.

## 1. Sign-in (server already live: https://planner.wim.to, `worker/`, see docs/sign-in-setup.md)

PKCE through the worker, never a client secret in an app:
1. App makes `verifier` (43-128 chars, base64url random) and `challenge = base64url(sha256(verifier))`.
2. Open `https://planner.wim.to/auth/<google|notion|clickup>/start?platform=<web|windows|android|android-debug>&challenge=<challenge>[&port=<p>]`
   (Windows listens on `http://127.0.0.1:<port>/callback`; Android receives `planner://auth` or
   `planner-debug://auth`; web comes back to `/` on the same origin).
3. The callback carries `service`, `code`, `state`. App POSTs `{code, state, verifier}` as JSON to
   `/auth/<service>/token` and gets the provider's token JSON back (Google: access_token,
   refresh_token, expires_in, id_token; Notion: access_token, refresh_token, workspace_name,
   bot_id, owner; ClickUp: access_token, no expiry).
4. Renew: POST `{refresh_token}` to `/auth/<google|notion>/refresh`. Renew Google ~5 min before
   expiry and on any 401; if renewal fails the account shows "Opnieuw aanmelden".
Tokens are stored encrypted per device (Windows: Electron `safeStorage` in the main process;
Android: EncryptedSharedPreferences, never backed up; web: localStorage). Google is required to
use the app; Notion and ClickUp are optional and each can be connected/disconnected in Settings.

## 2. APIs

- Google Calendar v3 (`https://www.googleapis.com/calendar/v3`, bearer token): `users/me/calendarList`
  (list; insert `{id}` to add a calendar someone shared), `calendars/{id}/events` (singleEvents=true, orderBy=startTime, timeMin/timeMax, eventTypes
  default/outOfOffice/focusTime/fromGmail), insert/patch/delete events. Allows CORS, so the web
  calls it directly.
- Notion (`https://api.notion.com/v1`, `Notion-Version: 2022-06-28`): `search` (filter object
  database) to pick databases, `databases/{id}` (schema), `databases/{id}/query` (filter + sorts,
  paging), `pages` create, `pages/{id}` patch (properties, `archived: true`), `users`.
  Web must go through `https://planner.wim.to/api/notion/<path>` (same origin); Windows calls
  from the Electron main process; Android calls directly.
- Google Tasks v1 (`https://www.googleapis.com/tasks/v1`, bearer Google token): see section 4.
  Allows CORS, so the web calls it directly.
- ClickUp (`https://api.clickup.com/api/v2`, header `Authorization: <token>`): `team`, `team/{id}/space`,
  `space/{id}/folder`, `folder/{id}/list`, `space/{id}/list` (folderless), `list/{id}` (statuses),
  `team/{id}/task` (filtered: space_ids[], list_ids[], assignees[], include_closed=false,
  subtasks=true, page), `task/{id}` get/put, `team/{id}/member` or list members, `user`.
  Web goes through `/api/clickup/<path>`.

## 3. Settings (synced across devices: Wim, 2026-11-28, a basic function)

Synced through the worker (Cloudflare KV, `worker/src/sync.js`), per Google account:
`GET https://planner.wim.to/sync/settings` → `200 {updatedAt, data}` or `404` (nothing yet);
`PUT /sync/settings` with JSON `{data, baseUpdatedAt}` → `200 {updatedAt}` or `409 {updatedAt, data}`
when another device saved since `baseUpdatedAt` (then merge and PUT again with the new base).
Header `Authorization: Bearer <Google access token>` (renew first if expired; 401 = renew and
retry once). Same for `/sync/planning`. Max 256 KB per document.
Each device keeps a local copy (works offline), saves debounced (~1 s) after a change, pulls on
start, on window focus/app resume and every 60 s. Merge on 409: take the remote document and
re-apply the local keys changed since the last successful sync (top-level keys for settings,
per task id for the ClickUp plan and per task key for the meeting links). The `planning`
document is `{ updatedAt, plans: {…}, meetings: { "<notion|clickup>:<taskId>": { cal, ev, o? } } }`
(section 4); `o` (Wim, 2026-11-29) is an optional order number inside the meeting: apps that
don't know it ignore it, and a link without it sorts after the numbered ones. Device-only state (window size, current view and date, dock
height, panel widths, the Google sign-in) is NOT in the synced document. Settings also offers
"Exporteren"/"Importeren" (JSON) as a backup.

```
{ v: 1,
  theme: "system"|"light"|"dark", lang: "system"|"nl"|"en"|"fr"|"de"|"es"|"it", weekStart: 1, hours: {from: 7, to: 20},
  dateFormat: "DD/MM/YYYY"|"MM/DD/YYYY"|"YYYY-MM-DD", timeFormat: "24h"|"12h",
  showNotionLink: true, showArchiveAction: true,
  view: "day"|"3day"|"week"|"month", cal: { <calendarId>: {on: bool, color: "#hex"|null} },
  slotCal: <calendarId>|null,            // the "Planner" calendar for time slots
  projects: [ { id, name, color: "#hex", hidden: bool,
     sources: [ {type: "notion", db: <databaseId>, title, planning: <date prop>|null, deadline: <date prop>|null},
                {type: "clickup", level: "workspace"|"space"|"folder"|"list", id, title, mine: bool} ],
     time: null | { db: <time-entries databaseId>, title: <title prop>, date: <date prop>,
                    status: <status/select prop>, running: <option>, done: <option>,
                    taskRelation: <relation prop>|null, opdracht: <relation prop>|null,
                    roundingMinutes: 0|5|10|15|30, descriptionRequired: bool,
                    extraProps: [ {propName: <property>, type: <Notion type>|null,
                                   required: bool, defaultValue: <text>|null} ] },
     toggl: null | { workspaceId: <number>, workspaceName: <text>,
                     scope: "workspace"|"client"|"project", id: <number>|null, name: <text>|null } } ],
  groupByProject: false }
```
`time.extraProps` (Wim, 2026-11-29, for parity with Time Tracker; the same shape as Time Tracker's
"extra properties"): at most 5, each property once, not one of the fields above. `type` is the type
when it was chosen; the live type from the database schema wins. `defaultValue` is text (Android's
form): multi-select comma-separated, checkbox `"true"`/`"false"`, people/relation one id. A bare
string in the list is read as `{propName}`; unknown keys are kept. Older apps ignore the key.
`dateFormat`, `timeFormat`, `showNotionLink` and `showArchiveAction` (Wim, 2026-11-29, Time
Tracker's keys with its options and defaults; an unknown value reads as the default, older apps
ignore them): numeric dates (and the empty-description title) and every clock time (24h `14:05`,
12h `02:05 PM`; the calendar's hour lines `14:00` / `2 PM`) use the formats, written-out dates
follow the language; the two switches show or hide "Openen in Notion" and delete/discard on time
entries (the panel, Recent and Lopende timers). Device-only, not synced: Android's "Dynamische
kleuren" and Windows' "Mini-timer altijd bovenop".
Planning and deadline props are guessed from names when not set (plan|gepland|inplan|schedul|
werkdatum|do date; deadline|due|vervaldatum|einddatum|uiterlijk), editable in Settings.

**Connections follow the Google account** (Wim, 2026-11-28: "alle koppelingen moeten behouden
blijven"). Google is the identity and is signed in on each device; the Notion and ClickUp sign-ins
are kept by the server per Google account (`worker/src/tokens.js`, KV key `tk:<googleSub>:<service>`,
sealed with AES-GCM, key from `STATE_SECRET` with the label `planner-tokens:`). All calls take
`Authorization: Bearer <Google access token>` like `/sync`; `<service>` is `notion` or `clickup`.
- `PUT /tokens/<service>` with the token answer the app got from `/auth/<service>/token`
  (`access_token, refresh_token, expires_in`, and `workspace_id, workspace_name, bot_id` for Notion)
  → `200 {access_token, expires_at, workspace_name, workspace_id}`.
- `GET /tokens` → `{notion: {access_token, expires_at, workspace_name, workspace_id} | null,
  clickup: {...} | null, expired: [<service>…]}`. Refresh tokens never leave the server. A Notion
  token that expires within 5 minutes is renewed by the server first (Notion rotates refresh tokens,
  so only the server renews); a refused renewal deletes the entry and lists the service in `expired`.
  At most one tokeninfo call and one renewal per request.
- `POST /tokens/<service>/refresh` `{access_token: <the token that got a 401>}` → `200` with a fresh
  token (or the one another device already renewed), `410` when it can't be renewed (deleted;
  ClickUp tokens can't be renewed), `502` when Notion has trouble (the entry stays).
- `DELETE /tokens/<service>` → `200`: disconnected on every device.

The apps (web, Windows, Android, the same behaviour):
- Notion and ClickUp can only be connected after Google (Settings shows "Meld je eerst aan met
  Google" and a disabled Verbinden). After a sign-in the app PUTs the token answer.
- On start, after the Google sign-in, on window focus / app resume (Android also every 60 s, with
  the documents) the app calls `GET /tokens` and uses the server's tokens; an account is connected
  when the server has it. The device keeps only the access token (no Notion refresh token).
- A Notion token close to expiry is fetched again with `GET /tokens`; a Notion 401 calls
  `POST /tokens/notion/refresh` (410 → "Aanmelding verlopen"). A ClickUp 401 only fetches
  `GET /tokens` again and retries if another device connected with a newer token.
- Migration: a device with a Notion or ClickUp sign-in from before this (with its own refresh token)
  that finds none on the server uploads it once (PUT, refresh token included) and then drops the
  refresh token. A sign-in that came from the server and is gone there was disconnected elsewhere:
  it is removed, never uploaded back.
- **Loskoppelen** of Notion or ClickUp → `DELETE` on the server and locally (when the server can't
  be reached, the DELETE is sent on the next sync). Signing out of Google removes only this
  device's copies; they come back with the next Google sign-in.

## 4. Where planning lives (the source of truth is always the external service)

- **Notion task**: date range on the source's planning property (start/end with time, or a
  date for all-day). Deadline = deadline property. Done = status group "complete" (hidden).
- **ClickUp task** (Wim, 2026-11-28): the planning is kept by Planner only, never written to
  ClickUp. It lives in the second synced document `planning` (section 3), key `plans`: `{ <taskId>: { ps: <ISO start or YYYY-MM-DD>, pe: <ISO end>|null } }`
  (merged per task id). Full document: `{ updatedAt, plans: {…}, meetings: {…} }`. Deadline = ClickUp `due_date` (editable).
  Done/closed statuses hidden. ClickUp shows date-only values at 00:00/04:00 in the account's
  time zone (`GET user` → timezone); write due dates in that zone.
- **Google Tasks task** (Wim, 2026-11-30: "full read and edit support for Google tasks"): a
  project source `{ type: "gtasks", id: <task list id>, title: <list name> }` (one Google Tasks
  list per source; Google Tasks has no assignees, so there is no "mine" filter). It uses the
  Google sign-in (scope `https://www.googleapis.com/auth/tasks`, section 1): no extra account.
  API `https://www.googleapis.com/tasks/v1` (the same host as Calendar, Bearer Google token):
  `users/@me/lists` (maxResults 100, pageToken) for the list picker; `lists/{list}/tasks`
  (showCompleted=false, showHidden=false, maxResults 100, pageToken, at most 20 pages) to load;
  `POST lists/{list}/tasks` `{title, notes?, due?}` to create; `PATCH lists/{list}/tasks/{task}`
  for title, notes, due and `status: "completed"`; `DELETE lists/{list}/tasks/{task}`.
  Task key `gtasks:<task id>`, URL the task's `webViewLink`, else `https://tasks.google.com/task/<id>`.
  Planning: like ClickUp, only in Planner's `planning` document (`plans[<task id>]`, never written
  to Google Tasks); meeting links under `gtasks:<task id>`. Deadline = `due`, which Google keeps as
  a date only: read the first 10 characters (`YYYY-MM-DD`), write `<YYYY-MM-DD>T00:00:00.000Z`
  (a deadline with a time is written as its local date). Subtasks are shown as ordinary tasks.
  Done = `status: "completed"`: hidden like Notion's complete group. The task panel shows title,
  **Notities** (the task's notes, multi-line, saved on leaving the field), deadline (date only),
  **Voltooid** (marks it completed; undo sets `needsAction` again), **Verwijderen** (asks
  "Taak verwijderen?" first) and "Openen in Google Tasks". "+" → Taak can create in a Google
  Tasks list (title, deadline; planning goes to the `plans` document as for ClickUp).
  A Google sign-in from before this scope gets `403` with reason `ACCESS_TOKEN_SCOPE_INSUFFICIENT`
  (or message "insufficient authentication scopes"): the source shows "Meld je opnieuw aan bij
  Google om Google Tasks te gebruiken" with **Opnieuw aanmelden** (the normal Google sign-in),
  in the task list's source error and in the Settings list picker.
  Apps from before 2026-11-30 drop a `gtasks` source they don't know when they rewrite the
  settings, so every device updates together (one release).
- **Time slot**: an event in `slotCal`. Its description is the only place the task order lives:
  ```
  Tijdslot van de Planner
  Project: <project name>

  Taken:
  1. <task title>
  <task url>
  ```
  Parse: project by `Project:` line (else event title = project name); task ids from Notion URLs
  (32 hex), `app.clickup.com/t/<id>` and `tasks.google.com/task/<id>` URLs, in order. A task "in" a slot gets its planning set
  to the slot's time as well, so it also looks planned in Notion/ClickUp.
- **Meeting membership** (Wim, 2026-11-28): explicit, stored only in the synced `planning`
  document, key `meetings`: `{ "<notion|clickup|gtasks>:<taskId>": { cal: <calendarId>, ev: <eventId>, o?: <number> } }`
  (merged per key). The meeting itself is never written: private tasks must never end up in a
  shared event or trigger invitations. A task planned at the same time as a meeting WITHOUT a link
  is a loose task and is drawn as its own block beside the meeting. Adding a task to a meeting =
  write the link + set the task's planning to the meeting's time. If the meeting moves, the
  Planner moves the linked tasks' planning along on the next load; if the meeting is gone
  (deleted / declined), the link is dropped and the task stays a loose task at its planning.
  Removing a task from a meeting = drop the link (planning stays). Order inside a meeting =
  the links' order number `o` (Wim, 2026-11-29: optional, 0, 1, 2, …), then planning start, then
  title (links without `o`: written before 2026-11-29, by an older app, or added from the event
  panel's task picker, come after the numbered ones in that old order). Dropping a task at the
  insertion line of a meeting (or reordering inside it) writes `o` for every task of that
  meeting; a link written again without the drop (e.g. by an older app) loses its `o`.
- **Never touch other events implicitly**: only events in `slotCal` without attendees get a
  Planner description. Any event write uses `sendUpdates=none`, except when the user saves a
  change to an event with guests in the Afspraak panel: then a confirmation dialog asks
  "Genodigden verwittigen?" with "Niet verwittigen" (default, `none`) and "Verwittigen" (`all`).
- **Gasten** (Wim, 2026-11-29: "Ik wil een afspraak met genodigden ook kunnen aanmaken"): the new
  and the edit Afspraak form have a "Gasten toevoegen" row (people icon). Typing an address and
  pressing Enter (Android: Done), a comma or a semicolon makes a chip; "Naam <adres>" works too;
  a chip's × (Android: tapping the chip) removes it. Only plausible addresses (something@domain.tld)
  become a chip, others stay in the field with "Geen geldig e-mailadres"; duplicates (case
  ignored) and your own addresses (the primary calendar, the event's calendar, your own attendee
  entry) are skipped. While typing, up to five suggestions come from the guests of
  the loaded events, by name or address, a match at the start first: no contacts, no other API.
  The list is editable on a new event, on one you organize, or on one without guests, never in the
  slot calendar; an invitation you received keeps the read-only list and Ja/Nee/Misschien. Written
  as `attendees`: entries that stay are sent back exactly as Google had them (responseStatus and
  all), you and rooms are always kept, new guests are `{email, displayName?}`. On save, a new event
  with guests or a changed guest list (added or removed, case ignored) asks "Gasten mailen?" with
  "Verwittigen" (primary, `sendUpdates=all`: invitations to new guests, cancellations to removed
  ones) and "Niet verwittigen" (`none`); cancel saves nothing. Other changes to an event with guests
  keep the "Genodigden verwittigen?" question. A new event with guests is a meeting like any other
  (meeting icon, never a slot, tasks can be linked to it).

## 5. Time tracking (same rules as Time Tracker for Notion, so its apps adopt Planner's timers)

A timer is a page in the project's time-entries database: title = description, date `{start}`
and status = running option while running; on stop date `{start, end}` (start and end each
rounded to the nearest `roundingMinutes`, half up, the end at least one step after the start; with
rounding off, whole minutes) and status = done option. An empty description is written as the start
date in the chosen `dateFormat` (default DD/MM/YYYY), and such a title (also D/M/YYYY or YYYY-MM-DD) reads back as an empty description.
Task link: relation to the Notion task when `taskRelation` is set. `opdracht` relation, when set,
is required at Stop (auto-filled when the task/opdracht has exactly one active option; else
picker, remembering the last one per task). Starting a timer while one runs asks
"Timer wisselen?". A new timer can take "Start" (HH:MM, the latest such moment not after
now, so a later time is yesterday; empty = now) and a running one "Einde" (the first such
moment after the start, so an earlier time is the next day; empty = now; rounded like a normal
stop, kept through the stop questions). In the entry panel an end before the start asks "Bedoel je
de volgende dag?" (Volgende dag / Aanpassen). Poll every 60 s; a running page made by any app
is adopted (the newest when there are several). When more than one runs (started elsewhere),
"Lopende timers" lists them all with Stop, Openen in Notion, Verwijderen and **Hier verdergaan**,
which makes that one this device's timer (bar, tray/notification, Stop; device-only, as long as it
runs).

**Recent** (as Time Tracker): the last 15 stopped entries over all time projects (status = done,
newest first, one Notion query per project, loaded with every refresh). A row shows a short date
(weekday, day and month, the year only when it isn't this year) so it fits narrow phones. Each opens its panel and
has ▶ (start again with the same description, task, opdracht and extra fields; "Timer wisselen?"
when one runs), Openen in Notion and Verwijderen. Its second line is the project (left out when
grouped by project: the block's heading names it), then a short date (the weekday and day and month
in the order of `dateFormat`, e.g. `di 24/11`; the year only for another year; Lopende timers use
the same for a timer from another day) and the times. When it can't load, a line with **Opnieuw
proberen** shows and the old list stays. ▶ is also in the panel of a stopped entry. For 60 s after this device started or stopped a
timer, the poll keeps it as it is (Notion's search lags); a timer that disappears otherwise shows
"Timer is op een ander apparaat gestopt." A page Notion no longer finds (404) on stop, save or
delete opens "Pagina niet gevonden in Notion" and drops the entry; any other failed stop shows a
message with **Opnieuw proberen**. The new-timer form preselects the last project used on this device
(device-only).

**Auto-save of a running timer:** the description saves 800 ms after the last keystroke (Enter or
leaving the field saves at once), the start and the extra fields 600 ms after a change. The 60 s
poll fills in only fields that are not being edited.

**Extra fields** (`time.extraProps`): edited in Settings in the project's time card (property,
"Verplicht", remove, "Veld toevoegen"). Shown with the property's own name on the new-timer form,
the entry panel and the stop form, one input per type: text, number, select/status (options from
the schema), multi-select (toggle chips), date (date and time), checkbox, url, email, phone, files
(an external URL), people (the workspace's Notion users) and relation (the pages of the related
database). Values are written at start (empty ones left out, so Notion's own defaults stay; a start
from a task uses the default values), auto-saved while running, cleared in Notion when emptied, and
read back from each page. A required empty field blocks Stop: the stop form asks for it, and the
tray/notification Stop opens the app for it. Fields that were renamed or deleted in Notion are
skipped with the warning "Sommige velden van dit project kunnen niet getoond worden: …"; options that can't be
loaded show a warning too.
The top bar shows the running timer (chip with stop) only while one runs; a new timer is made with "+".
A running entry can be edited like a stopped one (description, opdracht, date, start); Stop saves
the edits first. Logged entries
show as a thin lane on the right of each day column (striped while running), day totals under
the dates, and a "Tijd" section in the task panel (logged vs planned).

Timer notifications on the phone (as Time Tracker, through Firebase Cloud Messaging, Wim
2026-11-29): starting, editing, stopping or discarding a running timer on Windows or the website
sends that action through the Planner server (`POST /push/timer`) to every phone signed in with the
same Google account, which shows, updates or removes its timer notification and refreshes the
widgets at once instead of at its next refresh. Only actions on the sending device are sent. While
signed in with Google (settings sync) there is no extra switch. The phone follows only while it runs
no timer of its own (or shows that same timer, or the one the sender switched away from) and never
writes to Notion for it. Messages: [api.md](api.md), Planner server.

### Toggl Track (read only, Wim 2026-11-29)

A project's time tracking is either a Notion time database (`time`, above) or **Toggl Track**
(`toggl`), never both: choosing one clears the other. Toggl entries are only shown, never written:
no timer, Stop, edit, delete, ▶ or extra fields for them in Planner, and they are not in Recent,
Lopende timers, the running timer chip, reminders or the phone's timer notification. A Toggl
project is not offered in the new-timer dialog.

- **The key**: Toggl's personal API token (Toggl: Profile settings → API Token), entered in the
  project's time card. One Toggl key per Google account, shared by every project, kept by the
  Planner server like the Notion and ClickUp sign-ins (`PUT /tokens/toggl` with
  `{access_token: <API token>, workspace_name: <Toggl e-mail>}`, `GET /tokens` → `toggl`,
  `DELETE /tokens/toggl`; no renewal: a refused key (401/403) only fetches `GET /tokens` again).
  Before it is sent to the server the app checks it with `GET me` (401/403 → "Toggl weigert deze
  sleutel"). Settings › Accounts lists Toggl with its e-mail and Loskoppelen once connected.
- **Scope** (always the key's own user): `workspace` (all of my entries in that workspace),
  `client` (my entries on the projects of that Toggl client) or `project` (my entries on that Toggl
  project). `id` is the client or project id (null for workspace); `name` and `workspaceName` are
  labels for Settings.
- **API** (`https://api.track.toggl.com/api/v9/`, only GET, header
  `Authorization: Basic base64(<token>:api_token)`; the web goes through
  `https://planner.wim.to/api/toggl/<path>`, which allows only GET): `me`, `me/workspaces`,
  `workspaces/{wid}/clients`, `workspaces/{wid}/projects?per_page=200&page=<n>` (until a page has
  fewer than 200; `client_id` per project), `me/time_entries?start_date=<ISO>&end_date=<ISO>`
  (every workspace; `workspace_id`, `project_id`, `description`, `start`, `stop`, `duration`
  negative while running).
- **Loading**: one `me/time_entries` call for all Toggl projects, for the loaded calendar range
  (one day before to one day after, as the Notion query), with the projects list per workspace
  cached for 6 hours. Toggl allows only about 30 calls an hour on its free plan, so Toggl is loaded
  at most once every 5 minutes for the same range (a range not loaded yet, and Vernieuwen, load at
  once but never twice within 60 s). A refused call keeps the entries shown; 402/429 shows "Toggl:
  limiet van het aantal opvragingen bereikt, probeer het later opnieuw." in the time errors.
- **Shown**: an entry is the project's when it is in the workspace and matches the scope; an entry
  that matches several Planner projects shows once, for the first. Entries show in the day columns'
  time lane (project colour, striped while running), in the day totals and the day's list in Tijd.
  Clicking one opens a read-only panel (the shared side panel; on Android full screen, as a time entry): description,
  project (the Toggl project name), date, start–end and duration, and **Bewerken in Toggl**, which
  opens `https://track.toggl.com/timer` (Toggl has no link to a single entry).

## 6. Screens and behaviour (reference: planner-shadcn artifact; Android: mockups canvas)

- **Loading window** (Wim, 2026-11-29, every platform): events, time entries and Toggl are loaded
  for the whole month(s) around the shown days, from the week before to the week after. A view or
  date change inside that window shows at once without loading; outside it the new window loads.
  The 60 s poll and Vernieuwen reload the current window.
- **Planning view** (Wim, 2026-11-29, every platform; settings `view` value `schedule`, "Planning"
  in Dutch): four weeks from the chosen day as one list, as Google Calendar's schedule. Each day
  with something on it shows its date (weekday and number, today in a filled circle) and its items
  in order (all-day first, then by start), each a card in its colour with the time and the tasks of
  a slot or meeting. Days without items are left out, today always shows ("Niets gepland"); a month
  heading starts each new month. Previous/next (or a swipe) moves four weeks; a tap on a date opens
  that day; a task dropped on a day is planned on it for the whole day.
- **Fold-out month** (Wim, 2026-11-29, every platform): a tap on the period title folds a month out
  under the top bar, as in Google Calendar (the arrow turns). Its arrows show another month; a tap
  on a day goes there in the current view and folds it back. It replaces the date picker. Where
  Taken and Tijd sit below the calendar (the website on a phone or narrow window, the Android
  phone), the whole month always shows above them: opening it folds Taken down to its tab row (the
  website) or its peek (Android), and opening Taken again (a tab, the arrow, pulling the sheet up)
  folds the month back. On a very short screen the month scrolls instead of running under Taken.
- **Month view drag and drop** (Wim, 2026-11-29): a task dropped on a day is planned on it for the
  whole day. While something is dragged, every day gets a thin primary outline, and the day under
  the finger a thick one with a light fill. On Android an event or task can be dragged from the
  chosen day's list below the month onto another day: an event keeps its time, a task becomes
  planned for the whole day.

- **Calendar**: Day / 3 days / Week / Month, today button, prev/next, 15-min snap, now line,
  overlapping events side by side, an all-day row only when a shown day has an all-day item (or
  while a task is dragged), day headers on one line (weekday, date, logged time with a timer icon as "1 u 42"), past items
  with strongly faded fill and border (their text stays solid, for contrast), kind icon per event
  (afspraak / with guests / tijdslot), slot events in project colour with their task list. Planned
  tasks of a day only show once that day's events are loaded, so a task in a slot or linked to a
  meeting never shows as a loose block first.
- **Taken** (tasks): grouped by deadline into periods relative to today, in time order: Te laat,
  Vandaag, Morgen, Rest van deze week, Volgende week, Over twee weken, Rest van deze maand, Volgende
  maand, Later, Zonder deadline. Each period starts where the one before ends (so at the end of a week
  or month some are empty), the groups don't depend on the calendar view, and empty groups are hidden;
  planned tasks collapse behind "N ingepland". Card = title,
  project colour bar + name, deadline, and a drag handle (shown on hover or focus on a PC, always
  on touch screens). Filter "Tonen" (calendars + projects) sits in the top bar
  next to search (it changes the whole view) with a dot while something is hidden. Desktop ≥900 px:
  right sidebar with tabs Taken / Tijd; below that a dock under the calendar; Android: the same two
  tabs in the bottom sheet (phone) or side pane (tablet), Tijd only with time tracking set up
  (Wim, 2026-11-29). Task rows show a drag handle. Full-screen Taken board option (Windows/web).
- **Plan by dragging** a task onto the calendar (creates the planning), into a slot (adds to it),
  onto Taken (unplans), reorder inside a slot with an insertion line. Android: long-press lifts.
  The tasks drawn inside a slot or meeting can be dragged too (Wim, 2026-11-29): onto an empty spot
  in the grid (or the all-day row) = planned there on their own and out of the slot / meeting
  link; onto another slot or meeting = out of the old one, into the new one (slot: at the
  insertion line); inside their own slot or meeting = reorder (slot: the description order;
  meeting: the links' order numbers `o`, section 4); the event panel lists a slot's and a
  meeting's tasks the same way, with Hoger / Lager as the keyboard way to reorder. The insertion
  index counts the rows as drawn, the dragged one included. A slot only takes or lets go of tasks
  when its calendar is writable; a meeting always can, because its links live in the `planning`
  document and the meeting is never written. Planning a task at a time of its own (a drop on the
  grid, or the task's Planning section) always takes it out of its slot and meeting; undo puts it
  back. Windows/web: a task in a slot or meeting also moves up/down with Alt+↑ / Alt+↓.
  **Drop targets** (Wim, 2026-11-29): while a task is dragged, every slot and meeting that takes it
  gets a primary-colour outline, and the one it would land in a thicker outline with a light fill
  and the insertion line. A finger (or pointer) up to 12 dp outside a slot or meeting still lands
  in it, so a short meeting is easy to hit; side-by-side events count by the one under it.
- **Side panel** (Windows/web) or full screen (Android) for an event (Afspraak: title, time, calendar, free/busy; Tijdslot:
  project + ordered tasks; Tijd: time entry edit; Taak: Notion/ClickUp properties: status,
  deadline, people, other simple props, then Planning section).
- **One "+" to make anything** (Wim, 2026-11-29: "veel manieren om exact hetzelfde te doen"; as
  Google Calendar): the "+" in the top bar (Windows/web) or the + button (Android) is the only
  place to create: **Afspraak · Tijdslot · Taak · Timer** (Timer only when Notion is connected and
  a project has time tracking; Taak without a Notion database or ClickUp list says to add one in
  Settings). A drag on the empty grid (Windows/web) or a tap on a free time (Android) opens the same
  choice at that time. Taak: title, database/list, deadline and, for a Notion database, its other
  simple properties (status first, then the database's order: select, multi-select, checkbox,
  number, text, URL, e-mail, phone, date; not the title, planning or deadline; empty ones are left
  to Notion's defaults), the same fields in the same order on every platform (Android also link
  and planning, after them; each row led by an icon as in the event editor);
  adding keeps the form open with empty fields for the next task, and confirms it. Timer: without a
  chosen time it starts now (omschrijving, project, "Begonnen om", opdracht (optional: "Kiezen bij
  het stoppen"), extra fields; the same on every platform); with a
  chosen time it records that range as a stopped entry (omschrijving, project, date, start, end).
  There are no other "new task" or "new timer" buttons (not in Taken, the Tijd tab or screen, or
  the top bar); the play button on a task card or in its panel still starts a timer for that task
  (the panel's opens Timer in "+" with the task filled in). The mini-timer (no "+") keeps a "Nieuwe
  timer" button, and the tray's "Timer starten", N and the widgets open "+" with the right kind.
- **Pop-ups only for yes / no / OK** (Wim, 2026-11-29: "Popups enkel gebruiken voor ja/nee/ok
  dialogen, niet voor input, daarvoor gebruiken we de zijbalken"): every form opens in the side
  panel on Windows/web (new item, the stop form, Tonen, Zoeken, Settings and its Notion database
  and ClickUp pickers) and in a bottom sheet or full screen on Android (new timer, new task, the stop
  questions, people, tasks of a slot, database and ClickUp pickers, colour). Pop-ups remain for
  questions (confirmations, "Timer wisselen?", "Deze afspraak / Deze en volgende / Alle
  afspraken", which answers with a button each), the keyboard shortcut list and the system's own
  date and time pickers. Settings is a side panel as well; every side panel has the same design
  (width, header with title and Sluiten, field spacing, actions in the footer: primary first,
  delete on the far right), and every Android bottom sheet the same layout.
- **Timer**: header chip with running time + stop; start from task card/panel play button or with
  "+" → Timer. The Tijd tab (every platform) holds Lopende timers (when more than one runs), the shown
  day's entries with their total (Notion and Toggl Track, earliest first; a Toggl entry opens
  read only) and Recent (section 5).
  **Per project groeperen** (Wim, 2026-11-29; a switch on the Tijd tab / Tijd screen, the synced
  setting `groupByProject`, so it follows you across devices): the day's entries and Recent become one block per project, with the project colour and name and the
  total time of the block, in the order of the projects in Settings; entries without a project
  ("Geen project") come last, and inside a block the order stays as without grouping.
- **Vernieuwen** (Windows and web, top bar, as Time Tracker's refresh): loads the calendars, tasks,
  time entries and Recent again at once (the 60 s poll).
- **Mini-timer** (Windows only, not the website; Wim 2026-11-29, as Time Tracker's mini window): the
  same window shrinks to a small timer (340×620: refresh, back to the full window, the running timer,
  "Nieuwe timer" while none runs (it opens the new-timer form full width), Lopende timers and Recent), from the top-bar button or the tray menu. "Mini-timer altijd
  bovenop" (Settings › Windows, device-only, on by default) keeps it above other windows. The mini
  size and position are remembered on this PC. On Windows 11 (build 22621+) the window uses Mica.
- **Settings**: accounts (Google, Notion, ClickUp: connect / disconnect / status), calendars
  (on, colour, slot calendar; see "Shared calendars" below), projects (name, colour, order, task sources, time tracking),
  display (theme, hours, week start, language, date and time format, "Toon Openen in Notion",
  "Toon verwijderen"; Android 12+ also "Dynamische kleuren", device-only, off by default), Notion
  "Pagina's kiezen" while connected (Notion's page picker again), export/import.
- **Shared calendars** (Wim, 2026-11-30; Windows, web and Android alike). Every calendar in your
  Google calendar list shows, also the ones others shared with you or you subscribed to. Its
  `accessRole` decides what Planner does with it: `owner` and `writer` are editable (events,
  dragging, slots, slot calendar and calendar sync destination); `reader` is read only;
  `freeBusyReader` is read only and its events, which come without details, are titled "Bezet".
  An event on a writable calendar that the calendar itself organizes (a colleague's calendar you
  may edit) counts as your own. In Settings › Agenda's, when there are calendars of others, the
  list is split into "Mijn agenda's" (owner) and "Gedeeld en andere"; a read-only calendar shows a
  lock (Windows/web) or "Alleen lezen" / "Alleen vrij/bezet" under its name (Android), a phone
  calendar keeps "Op deze telefoon". Under the list, **Gedeelde agenda toevoegen** takes an
  e-mail address, a calendar ID or a Google Calendar link (`cid=` or `src=`) and adds that calendar
  to your Google calendar list (`calendarList.insert`), so it also appears in Google Calendar; a
  calendar that doesn't exist or isn't shared with you gives "Geen agenda gevonden…", a sign-in
  without the `calendar.calendarlist` scope gives "Meld je opnieuw aan bij Google…". Logic:
  `windows/src/lib/calendars.js`, `android/.../data/model/SharedCalendars.kt`.
- **Agendasynchronisatie** (calendar sync; Wim, 2026-11-28: advanced, desktop and web only, NOT on
  Android or the phone layout ≤599 px; it must really copy events). A port of Wim's Apps Script
  "Calendar Sync", same settings key `calsync` in the synced settings document, same field names:
  `{frequency: 0|15|30|60|1440, jobs:[{DESTINATION_CALENDAR_ID, SYNC_DAYS, SYNC_TAG, SOURCES:[{id,
  syncMode: full|private|custom, skipFreeEvents, titleMode: keep|prefix|replace, titleContent,
  stripDescription, stripLocation, stripAttachments, color: ""|1..11, transparencyOverride:
  ""|busy|free, visibilityOverride: ""|source|private|public, bufferBeforeH, bufferBeforeM,
  bufferAfterH, bufferAfterM}]}]}`. UI as the artifact (`planner-shadcn/src/c14.js`).
  The copying runs on the worker (`worker/src/calsync.js`, cron every 15 min), so no app has to be
  open. The app:
  - frequency set above 0 → `PUT /calsync/token {refresh_token}` (the app's Google refresh token;
    the worker stores it encrypted); frequency 0 → `DELETE /calsync/token`.
  - after saving the calsync settings (settings doc PUT done) → `POST /calsync/run`, show
    "N nieuw, N bijgewerkt, N verwijderd" as a toast; `incomplete: true` → "Rest volgt binnen 15 min".
  - `GET /calsync/status` on opening the section: show "Laatst gesynchroniseerd <time>" under the
    frequency; `result.error === "reauth"` → "Opnieuw aanzetten" button (PUT token again).
  - "Kopieën wissen" per destination → confirm dialog, then `POST /calsync/clear {calendarId}`
    repeated while `more: true`. Only the sync's own copies are deleted, never other events.
  - New job: SYNC_TAG = `Sync-<random 5 digits>:`, EXCEPT when the chosen destination already holds
    copies: the app lists a few events in it (`q=Sync-`) and adopts the label it finds
    (`/Sync-\d+:/`), so copies made by the Apps Script are taken over, not duplicated.
  All Bearer = Google access token. Android never shows it and keeps the `calsync` key untouched.
- **Notifications** (Wim, 2026-11-28). Android and Windows (Electron notifications); the web only
  while the page is open. Settings section "Meldingen":
  - **Afspraken en tijdsloten**: one global switch (default on). When on, Planner follows each
    event's own Google reminders (`reminders.useDefault` → that calendar's `defaultReminders`
    from `calendarList`; method `popup` only), for visible calendars only. A link "Herinneringen
    aanpassen in Google Agenda" opens https://calendar.google.com/calendar/r/settings.
  - **Taken**: switch "Melding bij planning" (at the planned start, minus the lead time) and
    switch "Melding bij deadline"; "Vooraf": Op het moment zelf / 5 / 10 / 15 / 30 min / 1 uur /
    1 dag (default 15 min, applies to timed items); "Om … bij een hele dag" time picker (default
    09:00) for date-only planning/deadlines (on that day; 1 dag vooraf = the day before at that
    time). Done tasks never notify.
  - **Tijdregistratie**: as Time Tracker: an ongoing notification while a timer runs, titled
    "⏱ Project – description", the elapsed time as 00:12:34 ticking every second, the whole
    notification in the project's colour and one Stop button (a tap opens the timer). On Android it is a
    foreground service (`notify/TimerService.kt`, type `specialUse`) while the timer runs; when
    Android doesn't allow starting one (Android 12+ from the background), the same notification is
    posted plainly and Android's clock counts in the header instead. Stop
    writes the end to Notion itself, so it works with the
    app closed; failed stop → failed state with retry. Improvement over Time Tracker: a reminder
    "Timer loopt al <n> uur" after 8 hours (setting "Herinner na", Uit / 4 / 8 / 10 uur).
    When the project requires a description and the timer has none, Stop opens the timer in the
    app instead (a notification can't ask for text). The notification has the project's colour,
    and follows a timer started, changed or stopped on Windows or the website within seconds
    (push, section 5).
  - Tapping a notification opens the event/task panel. Notifications are scheduled from the
    cached data and rescheduled after every refresh (Android: a periodic background refresh,
    ~30 min, plus on boot; exact alarms where allowed, else inexact). Settings are in the synced
    settings document (key `notify`), except the device's own on/off for the whole app, which is
    the system setting.
- **Android main screen and forms** (Wim, 2026-11-28: "fewer words, more icons, like Google
  Calendar"):
  - Day header: weekday and date on one line (today's date in a filled circle), logged time beside
    it or, in a narrow column, small below it. The all-day row only shows when a shown day has an
    all-day item, or while a task is dragged (so it can still be dropped there); no label.
  - Swipe sideways on the calendar (all four views) for the previous or next period; the content
    follows the finger and slides on past a quarter of the width or with a fling. The 3-day view
    moves day by day: as many days as columns dragged (at least one for a fling; Wim, 2026-11-29).
  - The day, 3-day and week grid always covers 00:00-24:00, as on the PC; "Dag begint om" sets
    where it opens (today: an hour before now). Android's Settings offer only "Dag begint om": the
    PC's "Dag eindigt om" fits its hour rows to the window, and the phone keeps a fixed row height. Planned tasks of a day show once that day's events
    are loaded, so a task inside a slot or meeting never flashes up as a loose block first. The drawer opens
    with the menu button only. On a phone the top bar has no previous/next arrows (a wide window
    keeps them) and no timer button: a new timer is made with +. While the Taken sheet is pulled up the + button rides on its top edge (the sheet never slides under it) and hides once the sheet opens fully; it also hides while a panel is open.
  - Month: a chosen day without events shows "Geen afspraken" (adding goes through +), in an area
    of fixed height so the weeks above don't move.
  - Afspraak and Tijdslot form as in Google Calendar: a large title without a box ("Titel
    toevoegen"; a slot shows its project there), "Opslaan" filled in the top bar, then rows led by
    an icon and separated by dividers: Hele dag, start date and time, end date and time, calendar
    (dot and name) or the slot's tasks, Bezet/Beschikbaar, Locatie toevoegen, Beschrijving
    toevoegen, Gasten toevoegen (your own events); for an invitation Deelnemen, Ja/Nee/Misschien
    and the guests. The slot's tasks are list rows: a drag handle (drag to reorder; move up and
    down for TalkBack), the title over the project's dot and name, and remove; then "Taak
    toevoegen" (a bottom sheet). Empty, a new slot says only "Nog geen taken." (nothing can be
    dragged onto it yet); a saved one adds that a task can be dragged onto it in the calendar.
  - Colours: Google Calendar's eleven event colours (Tomaat … Grafiet, in Google's order) plus
    "Andere kleur" (hue or hex), for projects and calendars. New projects take them in the order
    #039BE5, #0B8043, #F4511E, #8E24AA, #D50000, #3F51B5, #F6BF26, #E67C73, #33B679, #7986CB,
    #616161; a project without a valid colour shows #039BE5. Same lists as the website.
  - Tijd: a running entry is edited like a stopped one (description, opdracht, date, start);
    "Stoppen" saves the edits first, "Bewaren" saves without stopping. Stop asks for a required
    description first, then a missing opdracht (bottom sheets); those prompts and the dialog offer "Timer
    verwijderen" (the page goes to the trash, nothing is recorded), which is never blocked. Tapping
    the timer bar edits it.
  - Project editor: task sources and the time database are cards; every time field (description,
    date, status, running and done value, task and opdracht relation) is a drop-down, guessed when
    the database is chosen (another status field guesses its values again) and changeable later.
- **Android widgets** (Wim, 2026-11-28: as many as useful; Jetpack Glance, M3, dynamic colour,
  resizable, light/dark, all text translated, tap opens the right screen):
  1. **Vandaag**: today's agenda (events, slots with their tasks, planned tasks) with a now marker;
     header with date and "+" (new appointment). Resizes from 2×2 (next 3 items) to 4×4+.
  2. **Volgende**: compact 2×1/3×1 "next item" (title, time, countdown) and the running timer if any.
  3. **Taken**: deadline-ordered list (Te laat, Vandaag, Morgen, …) like the Taken panel; tap a
     task = open it; play button = start timer. Configurable: project filter.
  4. **Timer**: 2×1 start/stop with elapsed time and description/project; when idle, a start
     button that opens the new-timer form (as Time Tracker's widget, if any; else new).
  5. **Week**: 4×2+ seven-day overview with dots/bars per day and the day's load.
  6. **Planning** (Wim, 2026-11-28, like Google Agenda's Planning widget): a scrollable list of
     everything in the next 14 days, per day (only days with something on them), "+" for a new
     appointment; tap a day heading to open that day.
  7. **Agenda en taken**: today's agenda, then the open tasks that are overdue or due today, with
     the play button.
  Every widget shows today and the coming days whatever range the app has open (Wim, 2026-11-29:
  the widgets showed only what the app had last loaded). Widgets refresh with the background
  refresh and right after changes in the app; the running
  timer ticks via Chronometer-style text, not by refreshing every second.
- **Calendars on this phone** (Android only; Wim, 2026-11-29: "lokale agendaopslag, zonder risico
  op conflicten met de Google cloud"): a switch in Settings, Agenda's. Planner then reads the
  phone's calendars (Calendar Provider, `READ_CALENDAR`) and shows those Google doesn't already give
  (local calendars, other accounts) as read-only calendars; an event in both shows once. Planner
  never writes to the phone's calendars. Offline, a Google calendar without a cached copy falls
  back to the phone's copy. The switch is per phone; showing or hiding such a calendar and its
  colour are normal calendar settings.
- **Also in this release** (Wim, 2026-11-28: all except the Android tile/shortcuts):
  1. Search tasks and events (desktop Ctrl+K / Cmd+K or / opens Zoeken in the side panel; Android search bar in the top app bar).
  2. Desktop keyboard shortcuts like Google Calendar: D/X/W/M views, T today, J/K or arrows
     prev/next, N new appointment, / or Ctrl+K search, Esc closes the panel, ? shows the list.
  3. Recurring events: editing or deleting asks "Deze afspraak / Deze en volgende / Alle afspraken"
     (instance id vs recurringEventId; "this and following" splits the series via RRULE UNTIL).
  4. Undo: after a drag, unplan, delete or status change a snackbar "Ongedaan maken" (6 s) reverts it.
  5. Quick add task: "+" → Taak (choose source Notion DB / ClickUp list of a project, title,
     optional deadline/planning). Android share target "Delen naar Planner": shared text/link →
     new task form prefilled (title = text or page title, URL in the task's URL/description).
  6. Invitations: in the Afspraak panel for an event with guests where you are an attendee:
     Ja / Nee / Misschien (writes only your own responseStatus, sendUpdates=all as Google does for
     RSVPs) and an "Deelnemen" button for hangoutLink / conferenceData entry points.
  7. Windows: tray icon with the running timer (start/stop, open; the icon takes the running
     project's colour, as in Time Tracker), "Start bij aanmelden" setting,
     automatic updates (electron-updater from GitHub releases, as Time Tracker).
  8. (dropped by Wim: no Quick Settings tile, no app-icon shortcuts.)
  9. First run: a short guided setup (sign in to Google → choose calendars → choose or note the
     time-slot calendar → connect Notion/ClickUp → first project). Skippable, never shown again.
- **"Where is this stored" icons** (Wim, 2026-11-28: icon only, no sentences): a small muted
  monochrome icon (16 px) of the place where a setting's data lives, right of the heading. No
  popover, no help text; its accessible label (and desktop hover title) is only the place's name
  ("Google Agenda", "Notion", "ClickUp", "Planner"). Icons: Google Calendar glyph, Notion glyph,
  ClickUp glyph, and a cloud for Planner's own synced storage. Only where it is not obvious:
  - Settings section header: cloud (Planner).
  - Slot calendar: Google Calendar.
  - Notion planning property (per task source): Notion.
  - ClickUp source, next to "Planning": cloud (Planner); next to "Deadline": ClickUp.
  - Time tracking database: Notion.
  - Task list inside an event with guests (Afspraak panel): cloud (Planner).
  Labels are translated like any other UI text.
- Errors are shown per source (not one global failure); a request that gets no answer at all
  shows one translated "no connection" line instead of the browser's own text, and Taken does not
  claim "no open tasks" while a source failed to load. Everything works offline-read from the
  last cache where cheap; never lose a user edit silently.
- **Offline** (Wim, 2026-11-30: "zorg dat Electron en Android offline kunnen werken in de mate van
  het mogelijke"). Same rules on Windows, the website and Android:
  - **Reading:** each device keeps a copy of what it last loaded (calendars, events, tasks, the
    Notion schemas, time entries, Recent, Toggl entries, the ClickUp user, the option lists of
    opdrachten, people and related pages) and opens from it; a load that fails keeps what is shown.
  - **Writing:** a write to an item (create, change or delete of an event, a Google task, a Notion
    page or a ClickUp task) that gets no answer waits in a queue on the device (the "outbox",
    `windows/src/lib/outbox.js`, `android/…/data/model/Outbox.kt`) and the app goes on as if it
    was saved: a new item gets a temporary id (`local-…`; a new Google event gets its real id from
    the app, so it is never made twice). While a service has waiting writes, new writes to it join
    the queue, so the order is kept. A change of a waiting item is merged into the waiting write;
    deleting an item made offline drops it. The synced settings and planning documents already
    work offline (section 3). Things that need a read first (changing "this and following" or all
    events of a series, a calendar shared by address, sign-ins) still say "no connection".
  - **Sending:** on the next answer from a service, on window focus or app resume, every 60 s and
    with Vernieuwen, the queue is sent first, then everything is loaded again. Before a waiting
    change or delete the item is read: changed elsewhere **after** the change was made here, the
    other change wins and the user is told (“… is intussen elders gewijzigd. Je offline wijziging
    is niet bewaard.”); changed before, the change from here is written (only the fields it
    changes, so other fields stay). A gone item drops the change (and is told); a refused write is
    dropped and told with the service's reason; no answer, 401, 429 or a server error keeps it.
    A new item's real id replaces the temporary one in the waiting writes and in the app (tasks,
    timers, the timer chosen with "Hier verdergaan", plans and meeting links in the planning
    document). A timer started offline reaches the phones once it has its real id. A load never
    undoes a waiting change: items with a waiting write keep their local version.
  - **Showing it:** offline, or while changes wait, the refresh button becomes a cloud icon
    (Windows/web: "Offline" and the number of waiting changes; Android: the icon with a badge);
    its label says when the data was last updated and how many changes wait, and pressing it tries
    again. After sending: "Offline wijziging bewaard" / "N offline wijzigingen bewaard".

## 7. Identity

App name "Planner". Android applicationId `to.wim.planner` (debug suffix `.debug`, name
"Planner Dev"), deep link schemes `planner` / `planner-debug`. Windows appId `to.wim.planner`,
productName "Planner" (Dev build "Planner Dev"), new NSIS guid. Icon: chosen
`/mnt/project-files/planner/icon/blauw/d-kalender-taart/` (blue gradient #62C6FF → #2D7FF9 →
#1F4FD1, seed colour #2D7FF9). Brand accent for UI: #2D7FF9.

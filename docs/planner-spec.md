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
   `/auth/<service>/token` and gets what the apps need from the provider's token answer:
   `service, access_token, refresh_token, expires_in` (null when the service gives none), plus for
   Google `scope` and `email` (the address read from Google's ID token; the ID token itself is not
   passed on, and the server neither stores nor logs the address) and for Notion `workspace_id,
   workspace_name, bot_id`. ClickUp tokens have no expiry.
4. Renew: POST `{refresh_token}` to `/auth/<google|notion>/refresh`. Renew Google ~5 min before
   expiry and on any 401.
5. Errors of `/token` and `/refresh` (2026-12-03): `400 {error: "invalid_grant"}` only when the
   service refused the code or the refresh token; `429 {error: "rate_limited"}` when the service
   asks to slow down; `502 {error: "service_error"}` for any other trouble at the service (`503
   not_configured` when the server has no secret for it). **Only a 400 signs an account out** (it
   shows "Opnieuw aanmelden"); 429 and every 5xx are temporary: the app keeps the sign-in and tries
   again later. The same on Windows, the website and Android.
Tokens are stored encrypted per device (Windows: Electron `safeStorage` in the main process;
Android: EncryptedSharedPreferences, never backed up; web: localStorage). Google is required to
use the app; Notion and ClickUp are optional and each can be connected/disconnected in Settings.

## 2. APIs

- Google Calendar v3 (`https://www.googleapis.com/calendar/v3`, bearer token): `users/me/calendarList`
  (list), `calendars/{id}/events` (singleEvents=true, orderBy=startTime, timeMin/timeMax, eventTypes
  default/outOfOffice/focusTime/workingLocation/fromGmail), insert/patch/delete events. Allows CORS, so the web
  calls it directly.
- Notion (`https://api.notion.com/v1`, `Notion-Version: 2022-06-28`): `search` (filter object
  database) to pick databases, `databases/{id}` (schema), `databases/{id}/query` (filter + sorts,
  paging), `pages` create, `pages/{id}` read (titles of related pages, task pages Tijd's filter needs) and patch (properties, `archived: true`), `users`.
  Property order: `views?database_id=…&page_size=1` and `views/{id}` (with `Notion-Version: 2026-03-11`)
  give the database's first view (its first tab in Notion); a schema lists its properties in that view's
  column order, hidden columns included, then any it doesn't name. Kept per database for 30 minutes; without
  access to the view (or offline) the order is Notion's `properties` map as before. Both apps.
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

Synced through the worker (`worker/src/sync.js`; kept in the storage of the account's Durable Object,
which always answers with the last version saved, 2026-12-22), per Google account:
`GET https://planner.wim.to/sync/settings` → `200 {updatedAt, data}` or `404` (nothing yet);
`PUT /sync/settings` with JSON `{data, baseUpdatedAt}` → `200 {updatedAt}` or `409 {updatedAt, data}`
when another device saved since `baseUpdatedAt` (then merge and PUT again with the new base).
Header `Authorization: Bearer <Google access token>` (renew first if expired; 401 = renew and
retry once). Same for `/sync/planning`. Max 256 KB per document. `data` must be a JSON object: an
array, or anything else, is refused with `400 invalid_request`. An app sends one sync of a document
at a time (Android: a lock in `DocSyncer`), so two saves never push from the same base. On the
server the saves of one Google account go through that account's Durable Object, one after the other, so two devices saving at the same moment can't both pass the
`baseUpdatedAt` check: the second gets the 409. `DELETE /sync/all` deletes everything the server
keeps for the account (**Delete your data from Planner’s server** on the main Google account's page,
after a question) and signs this device out; a later save that builds on a deleted document gets `503 no_document`. A device whose sign-in still
works and that gets this answer for 6 minutes (the server knows a sign-in for at most 5 minutes after
it ended) saves its copy as a new document (`GONE_MS` in `lib/syncDoc.js` and `DocSyncer`).
Each device keeps a local copy (works offline), saves debounced (~1 s) after a change, pulls on
start, on window focus/app resume (Windows/web: not again within 60 s of the last full load, since
every Alt+Tab is a focus; audit 2026-12-16) and every 60 s. Merge on 409 (and when a pull finds a newer copy while
local changes wait): a three-way merge against the version this device last synced (never synced:
the empty document, so a change made on a new device before its first sync never replaces the
account's projects or calendars; 2026-12-22). Only what this
device changed since then is put on the remote document, as deep as it goes: objects per key (a
calendar in `cal`, a task in `plans`, a link in `meetings`, a field of a project) and lists whose
items can each be told apart per item, with this device's order when it reordered them: `projects` by
`id`, a project's task sources by where the tasks come from, extra fields by property, routine
sources by their databases, plain texts by themselves (2026-12-22; `idOf`). Any other list is one
value. What a newer version of the app stores and this one doesn't know goes back as it was, and a
default this version adds is no change of the device (2026-12-22). Where both devices changed the same value,
the device that saves last wins (Wim, 2026-12-06: no change of another device may be lost
otherwise). A pull never goes back to an older copy than the device last had (the server's reads
can lag a moment behind its saves). A task's planned start and end (`ps`, `pe`) and a meeting link's calendar and event (`cal`, `ev`) are one
value in the merge. Windows/web: `lib/merge3.js`; Android: `SyncMerge`. The `planning`
document is `{ updatedAt, plans: {…}, meetings: { "<notion|clickup>:<taskId>": { cal, ev, o? } } }`
(section 4); `o` (Wim, 2026-11-29) is an optional order number inside the meeting: apps that
don't know it ignore it, and a link without it sorts after the numbered ones. Device-only state (window size, current view and date, dock
height, panel widths, the Google sign-in) is NOT in the synced document. Settings also offers
"Exporteren"/"Importeren" (JSON, the same file on the PC and the phone) as a backup, and an "AI assistants" page (Claude, ChatGPT or any MCP client; Wim, 2026-12-08) with the MCP server's address
(copy button), and the three steps to add it in Claude (no button to Claude itself; Wim, 2026-12-12)
(docs/mcp.md; Windows/web `lib/claude.js`, Android `ClaudeConnector`).

```
{ v: 1,
  theme: "system"|"light"|"dark", lang: "system"|"nl"|"en"|"fr"|"de"|"es"|"it", weekStart: 0..6, hours: {from: 7, to: 20},
  dateFormat: "DD/MM/YYYY"|"MM/DD/YYYY"|"YYYY-MM-DD", timeFormat: "24h"|"12h",
  showNotionLink: true, showArchiveAction: true, showStats: true,
  view: "day"|"3day"|"week"|"month"|"schedule", cal: { <calendarId>: {on: bool, color: "#hex"|null, notify?: false, compact?: bool, icon?: "cake"|"flag"|…, away?: false, location?: false, private?: bool} },   // private: written 2026-12-15 only, no longer used
  compactOrder?: ["<calendarId>", "<calendarId>::away", "<calendarId>::location", …],
  calOrder?: ["<calendarId>", …],      // the user's order of the ordinary calendars (2026-12-12)
  routineOrder?: ["<routineId>", …],   // the user's order of the routines: Notion page ids without dashes (2026-12-14)
  routineCatOrder?: ["<category>", …], // the user's order of the routine categories (2026-12-14)
  home?: "<text>",                    // the home location, for the weather of items without one (2026-12-26)
  listDefaults?: {tasks?|routines?|time?|drawer?: {<key>: "<text>"}}, // "Save as default" of a list: period, grouping, filter; drawer.hidden = the calendar drawer filter's default projects ("p:<id>"), task sources ("s:<key>") and routine categories ("rc:<name>"), one per line (2026-12-16, Android first; the calendar filter's default is cal.on)
  routines?: {acct, db, log, dbTitle, logTitle, cats?: {<category>: {cal, free, color, minutes, weather?: true}}}|null,  // Routines (2026-12-14)
  projects: [ { id, name, color: "#hex", notify?: false,
     slotCal: <calendarId>|null,         // where this project's time slots are saved (2026-12-08)
     slotFree: bool,                     // new time slots of this project show as free (default busy)
     sources: [ {type: "notion", db: <databaseId>, title, planning: <date prop>|null, deadline: <date prop>|null,
                 manual: bool, mine: bool, assignee: <people prop>|null, openOnly: bool,
                 doneStatus: <Complete status>|null, acct?,
                 planFrom?: "none"|"planner"|null, dueFrom?: "none"|"planner"|null}, // where the property is null (2026-12-28)
                {type: "clickup", level: "workspace"|"space"|"folder"|"list", id, title, mine: bool,
                 dateIs: "deadline"|"planning", openOnly: bool, acct?,
                 planFrom?, dueFrom?: "none"|"planner"|"start_date"|"due_date"},     // 2026-12-28
                {type: "gtasks", id: <listId>, title, dateIs: "planning", openOnly: bool, acct?,
                 planFrom?: "none"|"planner"|"date", dueFrom?: "none"|"planner"|"date"|"deadline"} ],
                                         // every source may hold color?: "#hex" (2026-12-15), only written
                                         // once set: see "Colour per source"; and notify?: false
                                         // (2026-12-16), only read as a new device's start: see "Per device"
     time: null | { db: <time-entries databaseId>, title: <title prop>, date: <date prop>,
                    status: <status/select prop>, running: <option>, done: <option>,
                    taskRelation: <relation prop>|null, opdracht: null,
                    roundingMinutes: 0|5|10|15|30, descriptionRequired: bool,
                    taskRequired?: bool,   // only written once set; true: a timer only starts
                                           // with a linked task (needs taskRelation)
                    invoiced?: <option>|"",   // only written once set (2026-12-08): the invoiced
                                              // value ("Gefactureerde tijdsregistratie"), "" none
                    invoiceOnStop?: bool,     // only written once set: a stopped timer gets
                                              // `invoiced` at once instead of `done`
                    extraProps: [ {propName: <property>, type: <Notion type>|null,
                                   required: bool, defaultValue: <text>|null} ], acct? },
     toggl: null | { workspaceId: <number>, workspaceName: <text>,
                     scope: "workspace"|"client"|"project", id: <number>|null, name: <text>|null, acct? },
     notes?: null | { db: <meeting notes databaseId>, dbTitle, title: <title prop>,   // only written once set (2026-12-10)
                      date: <date prop>|null, people: <people prop>|null, acct? },
     routineCats?: [ <routine category> ],   // only written once set (2026-12-15); "" = Geen categorie
     routineSources?: [ { acct, db, log, dbTitle, logTitle, cats?: [ <routine category> ] } ],  // only written once set (2026-12-16)
     private?: bool } ],                     // written 2026-12-15 only, no longer used ("Private mode")
  groupByProject: false }
```
**Time slot calendar per project** (Wim, 2026-12-08): each project chooses the Google calendar its
time slots are saved in (`slotCal`, any writable calendar of any connected Google account; several
projects may share one) and whether its new slots show as busy
or free (`slotFree`, default busy). The new-slot form and a slot's own panel show Tonen als
(busy/free) in every app, also on the phone (Bezet / Beschikbaar under the time); a new slot starts as its project says, and picking another project
starts it again from that project's setting (Wim, 2026-12-09). A project without its own `slotCal` key takes the top-level
`slotCal` when read (the one calendar of before 2026-12-08) and the apps write it on the project at
the next save; since 2026-12-15 the top-level key is no longer written. **The slot calendar is mandatory**
(Wim, 2026-12-15; this replaces "no default" of 2026-12-08): the setting has no "None"; a project
that never chose one uses the main Google account's own (primary) calendar, and the apps save that
on the project (`slotCal`) when its first time slot is made, so the slot stays where it is if the
calendars change later. Only when no such writable calendar is known (not signed in to Google) do
the slot forms say "This project has no calendar for time slots yet". The new-slot form also has
Agenda (Wim, 2026-12-17): it starts on the project's slot calendar (and again when another project is
picked), and another writable calendar can be chosen for this one slot; a project that has no
`slotCal` yet keeps the calendar of its first slot. Logic:
`windows/src/lib/slotCal.js`, Android `data/model/SlotCalendar.kt`. A project's `hidden` (the calendar filter of before
2026-12-08) is dropped when read (2026-12-15).
`routines` (Wim, 2026-12-14): the Notion account (`acct`) and the two databases of Routines, the
routines (`db`) and their log (`log`), with their titles; absent or null when Routines is not set
up. Routines and their log are never in the settings or planning documents (see "Routines").
`routines.cats` (Wim, 2026-12-14, "a routine category is kinda like a project"): per routine
category its Google Calendar (`cal`, a calendar id), whether a planned moment is free (`free`,
default busy), its colour (`color`, "#hex", from the project palette) and its default duration in
minutes (`minutes`); the key `""` holds the defaults for routines without a category. Older apps
ignore it.
**Routines under projects** (Wim, 2026-12-15): a project's `routineCats` lists the routine
categories it holds. A category is in one project at most (the first project in the projects' order
wins when a document says otherwise; picking it for a project takes it out of the others). A
routine of a project is planned in the project's Projecttijd calendar (`slotCal`, busy or free as
`slotFree`; without a `slotCal` the category's calendar as before) and has its category's own
`color` when one is set, else the project's colour (Wim, 2026-12-16); its length still comes from the
routine, else its category's `minutes`. A category in no project keeps its own `routines.cats`
settings. A category's colour and default length (Standaardduur) are set on the Routines page of its
project, in a card per category (2026-12-16).
**Routine databases per project** (Wim, 2026-12-16; phone, PC, website and the server's assistant tools): a project's `routineSources`
lists its own pairs of routines and log databases, several allowed, as its task sources. `cats`
limits a pair to those categories (`""` = Geen categorie); without it the pair gives the project
every routine that no source of the same pair claims by category. Once any project has
`routineSources`, they replace `routines` and `routineCats` for which routines a project holds; until
then the shared `routines` pair splits over the projects by `routineCats` (the first project takes
the rest). `routines` keeps the first pair (and `routines.cats`) so apps that only read it keep
working. On the project's page › Routines: "Make databases in Notion" (Planner's template, the
default) and "Link existing database" (the routines database, then its log); each pair has its
arrows and Disconnect. No app offers the Categories choice per pair any more (Wim, 2026-12-16: not
needed); a stored `cats` keeps applying, so no routine changes project. A new routine picks the project (and pair) when
there is more than one. A routine of a project uses its project as above.
**Task database from a template** (Wim, 2026-12-16; phone, PC and website): next to "Add Notion database"
(linking, the default), a project's task sources offer "New Notion database": Planner makes a
database in a chosen page with the columns Name (title), Status (Notion's Not started / In progress
/ Done), Planning and Deadline (dates), in the app's language, and adds it as a source with those
dates chosen. Made with Notion-Version 2026-03-11, the only version that can make a Status column.
**Colour per source** (Wim, 2026-12-15): a task source can have its own colour (`color` on the
source). Since 2026-12-16 (Wim) every app shows it again as "Kleur", first on the source's card,
as a routine category's: "Project color" until one is picked, and picking that again drops the
key. Time tracking has no colour of its own. The tasks of
that source show in it everywhere a task shows its colour (calendar, Taken, search); a source
without one uses the project's colour. Events keep their calendar's colour. Logic:
`windows/src/lib/sourceColor.js`, Android `SourceColors`.
**Phone round 3** (Wim, 2026-12-16; PC and web follow the same day): the calendar filter holds calendars only
(Save as default = `cal.on`); the drawer under the calendar has its own filter button (projects, task
sources, routine categories; Clear and Save as default = `listDefaults.drawer`), which filters the
drawer and its project chips, not the calendar grid. Period menus and filters offer "Last month"
(the whole previous month, compared with the month before). The summary card is the first row of the
Taken, Routines and Tijd lists and scrolls away with it; routine categories with nothing done show at
0. A project's task sources: one "Add" button beside the heading (menu: Notion database, new Notion
database, ClickUp, Google Tasks). **One way to sort** (Wim, 2026-12-16): up/down arrows at the end of
each row, right where the list is, no order page, no drag handle: calendars
(Settings › Calendars), projects (the avatar's page), a project's task databases, routine databases,
routine categories and routines (Project › Routines, under the databases; they keep their places
among other projects' in `routineCatOrder`/`routineOrder`), extra time fields, and the tasks of a
time slot or meeting (dragging a task onto the calendar still reorders there). Tasks themselves
follow their deadline and planning. PC and web have no Volgorde pages either. Accounts shows "On this
device" (Health Connect, phone calendars; on Windows the start-up and mini-timer switches) and, since the next round, the Backup (export, import). On a phone the running timer shows
only on **Tijd** (Wim, 2026-12-28): a card under the summary with its stop button, and a small dot in the primary color
on Tijd in the bottom bar, in view on every tab (Wim, 2026-12-29: no time in it; a screen reader still says it). A tablet keeps the timer bar above the drawer, next to +, as high as + (56dp).
With the drawer pulled up so far that it would reach the top bar, + fades away until it comes down again.
The drawer's project chips fade
out at an edge where more chips are hidden (toward the filter, and at the start once scrolled). A tap on
the drawer's handle opens it half or folds it shut, with a pill-shaped highlight around the line only;
shut, the drawer shows only its handle (24dp; Wim, 2026-12-28). A project chip (PC and website: card) has a grip: dragging it onto
the calendar makes project time, a tap shows only that project's tasks and routines in the list under it and a second tap
all of them (Wim, 2026-12-28, every platform). One project at a time, never stored, and gone once the drawer shuts. A week column's event title wraps only between words; a word that doesn't fit gives
one clipped line instead of letters broken over lines. Tijd lists only projects (or days) with time
in the period; with none, one line says so. A count routine counts in times in the Routines summary,
its running period too ("1 of 2", as its own row). The phone keeps the calendar and the last list tab
built when switching tabs (only the chosen one is laid out), and reopening Routines asks Notion again
only after 5 minutes (the refresh button always does). No "Reset zoom" button on the phone.
One tick circle for tasks and routines on every device (drawer, Taken, Routines; PC and web `TickCircle.jsx`, widgets and watch too): a ring in the item's
colour, a routine's icon inside it, filled with a check when done (a counted routine at its goal too, still +1
per tap) or a cross when all of today was skipped (Wim, 2026-12-27). A task's circle is half filled while in
progress and asks before completing. A routine's circle fills per moment of its period, or per +1 for a
count routine, and a tap marks the next moment, also hours ahead (he sometimes finishes earlier), or +1, with an Undo toast
that names the moment's time when the day has several; a routine that can be skipped
has a skip button next to it. Routines can be ticked in the drawer too. Pinch zoom on the calendar stretches
the drawn grid and lays it out again only every 15% and when the fingers lift, so it doesn't stutter.
The new layout and its scroll position show in the same frame, and how a title wraps is known before it is
drawn, so no text of other hours or other line breaks flash up while pinching (Wim, 2026-12-28).
The summary on top of Taken, Routines and Tijd folds: a tap on its top or the chevron in its corner
hides everything under the bar (the list per project or category and the line under it), kept per tab
on this device (the key `summary` in that tab's folded groups). On the PC and website only a
phone-width window (under 600 px) folds the summary and the groups; wider, they always stay open
(Wim, 2026-12-16). A new time slot of a project with a
weekly goal shows the goal as a bar in its form: tracked (solid), planned in other slots (striped),
this slot (outlined) and still to go, with "5 u 31 gepresteerd · 2 u gepland · +1 u nu · 5 u 29 nog"
under it (what goes past the goal as "… extra").
The hours of Dag, 3 dagen and Week end at midnight on every platform (Wim, 2026-12-28; before, the phone showed the next
day's first hours). On a phone the toolbar and + are out of the way there, as scrolling down hides them. In a narrow week column the logged
time is closed up ("4u11") but keeps its timer icon, also on PC, the website and the widgets (Wim,
2026-12-16; only a column under 40 dp drops the icon), and a routine moment shows only its icon and name. Every period list
runs from long ago to far ahead (Wim, 2026-12-17): Vorige maand, Vorige week, Vandaag, Deze week,
Deze maand, Volgende week (Taken starts with Te laat and adds Zonder datum after them), then
Aangepast and Alle; a filter's Groeperen uses the same words as
the grouping chip. A project whose routine categories came from the shared routines databases, and
that is also the first project, gets those databases once (all categories), not twice.
Under the weekday and date of Dag, 3 dagen and Week the all-day items and routine moments without a time
are stacked per day, bars over several days on top ("All-day events" below). The row is only as
high as the busiest shown day needs, and absent when nothing is on it. The time you logged is not in the
calendar (Wim, 2026-12-29: "neemt te veel plek in, je ziet dit bij Tijd"): no time lane, no total at the date, also
not in the calendar widgets; Tijd and its widget keep it. With no all-day row, a task dragged over the dates plans it for that whole day (only the date or
all-day cell under the pointer lights up; PC/web: no dashed frames on every day, Wim 2026-12-17). On
the PC and the website the views are buttons side by side too (Wim, 2026-12-17, instead of a
dropdown). The views read Maand, Week, 3 dagen, Dag, Planning everywhere.
**On a phone (Android) they are icons in a Material 3 floating toolbar at the bottom, with + beside it** (Wim, 2026-12-28), together in the
middle of the screen. There is no Vandaag button on a phone (Wim, 2026-12-29): tapping the chosen view again, or Kalender in the
bottom bar while the calendar shows, goes to today and to the current hour. Both leave while the calendar
scrolls down and come back on scrolling up a little (never with a screen reader on). Pulling the drawer up takes the toolbar and +
along on its edge while they fade away together (Wim, 2026-12-29). The drawer also follows a finger that drags up or
down on the bottom bar (Wim, 2026-12-29). The
default view in settings lists the views in the same order.
The avatar's page is called Settings (Instellingen; Wim, 2026-12-16): Calendars and Projects as two
big tiles side by side on top (2026-12-17; each with its state, "3 of 5 shown", "4 projects";
Projects opens the projects with their arrows and New project), then Accounts, AI assistants (a page of its own),
Notifications and Appearance, each row with its current state (AI assistants none), and the app's
version at the bottom; the separate Settings page is gone and Backup moved to Accounts. Back from a
page returns to Settings, from Health Connect to Accounts. The main Google account on Accounts shows
its profile photo (the top bar's) and "You sign in to Planner with this account" instead of
Hoofdaccount. A calendar's page has the usual gap between the preview and Color, and a page's first
heading sits at its top. Health Connect asks for every kind Planner reads (workouts, steps, water,
mindfulness, sleep, with background and history) in one request: from the Connect button, from
"Allow all" while one is still missing, and when a routine is linked. The new-timer form shows a
spinner while the project's fields load (as the new-task form) and "Loading…" for Toggl's projects;
a timer it starts doesn't open its screen, since the timer bar shows it (▶ on a task or entry still
does).
**Private mode** (2026-12-15) was removed from every app on 2026-12-16 (Wim).
The `private` keys stay in the synced settings as they are (unknown keys are kept).
`weekStart` is the first day of the week: 0 = Sunday, 1 = Monday (the default) … 6 = Saturday. Every
app writes these numbers; a reader takes 7 as Sunday (Android wrote Sunday that way before
2026-12-03) and anything else as Monday. Settings offers every weekday on Windows, the website and
Android.
`acct` (Wim, 2026-11-30, several accounts per connection, see "Connections" below): the account a
source, time database or Toggl setting is read with; missing means account `"0"` (for `gtasks`:
the main Google account). Older apps keep the key (they copy unknown keys) but use account 0.
`time.extraProps` (Wim, 2026-11-29, for parity with Time Tracker; the same shape as Time Tracker's
"extra properties"): at most 5, each property once, not one of the fields above. `type` is the type
when it was chosen; the live type from the database schema wins. `defaultValue` is text (Android's
form): multi-select comma-separated, checkbox `"true"`/`"false"`, people/relation one id. A bare
string in the list is read as `{propName}`; unknown keys are kept. Older apps ignore the key.
`dateFormat`, `timeFormat`, `showNotionLink` and `showArchiveAction` (Wim, 2026-11-29, Time
Tracker's keys with its options and defaults; an unknown value reads as the default, older apps
ignore them): numeric dates (the empty-description title; Tijd's rows write the day out as "za 5 dec",
the same as Taken, Wim 2026-12-05) and every clock time (24h `14:05`,
12h `02:05 PM`; the calendar's hour lines `14:00` / `2 PM`) use the formats, written-out dates
follow the language. The two switches showed or hid "Openen in Notion" and delete/discard on time
entries; since 2026-12-16 (Wim) no app shows them and both are always shown (the keys are kept). `showStats` (Wim, 2026-12-14, default true; older
apps ignore it): Weergave › **Overzicht bovenaan**, the summary on top of Routines, Taken and Tijd
(section 6); the phone dropped the switch on 2026-12-16 (Wim) and always shows the summary; PC and web too (the summary folds with its chevron or a click on its top, remembered per device). Device-only, not synced: Android's "Dynamische
kleuren" and Windows' "Mini-timer altijd bovenop".
**Task sources, one model** (Wim, 2026-12-03). There is no "Automatisch" any more: a Notion source
uses exactly the `planning` and `deadline` properties chosen in Settings (`manual: true`; either
may be "Geen"). A source saved before the choice (`manual` missing) keeps its stored names, else
the old guess from names (plan|gepland|inplan|schedul|werkdatum|do date; deadline|due|vervaldatum|
einddatum|uiterlijk), and the apps write it back with `manual: true` the next time Settings shows
it. **Every source has the same two drop-downs, Planning and Deadline** (Wim, 2026-12-28; Windows/web
`lib/taskDates.js`, Android `TaskDates`), each with Geen, Enkel in Planner and the service's date
fields: Notion its date properties; ClickUp Startdatum and Vervaldatum; Google Tasks Datum
and Deadline (Deadline as the planning too since 2026-12-29, Wim). The line under each says where the date shows: "Deze datum verschijnt in de
kalender" / "Deze datum verschijnt in Taken", with Geen "Deze taken verschijnen niet in de kalender" /
"Deze taken verschijnen niet in Taken".
- Geen is strict: with Planning Geen the source's tasks never show in the calendar and can't be planned,
  with Deadline Geen they never show in Taken, also not those without a date.
- Picking a field the other drop-down uses swaps the two (2026-12-29; before, it was greyed, so Google's deadline could not
  become the planning). A task must always show somewhere, so Deadline
  Geen needs a planning in a field of the service: both Geen is impossible, and so is Planning Enkel in
  Planner with Deadline Geen (a task starts without a planning, so it would show nowhere). The
  choices that would lead there are greyed.
- Saved as `planFrom` and `dueFrom` (section 3). Without them a source keeps what it did: ClickUp from
  `dateIs` (planning: Vervaldatum and Geen; else Enkel in Planner and Vervaldatum), Google Tasks Datum and
  Deadline, Notion its two properties, where no planning property means Enkel in Planner and no deadline
  property Geen (neither: Enkel in Planner for both). `dateIs` is still written for older versions of
  the app, and wins when one of them changed it since.
By default Google's date (and time) is the planning, and Google's own deadline field
(a day; Google keeps no time for it) is the deadline. The Tasks API documents no deadline field
(its `due` "doesn't represent the deadline", reference of 2026-12-01), but returns an undocumented
`deadline` (`{date: {year, month, day}}`) on a read and ignores it on a write. So every Google task
shows its deadline; Planner writes it (a day, not on a repeating task) only through Google Tasks
times, and without them it is read-only. As the planning it follows the same rule: a day, read-only without Google Tasks times. Its
tasks sort into the Taken buckets by that deadline. What follows from the choice, the same for
every source:
- both dates: as before, planning and deadline in the service;
- Enkel in Planner: that date is kept in Planner's `planning` document (`plans` for the planning,
  `deadlines` for the deadline, section 4) and never written to the service;
- Deadline Geen: the task is shown in the calendar only (no deadline, not in the Taken deadline
  buckets) and planning it writes the service's date. The service keeps no end, so such a task shows
  only its start, never an end (`startOnly`). A task with a start and no end (this one, or a
  Notion planning with a start time only, `noEnd`) is one row high in the day grid, as a task in a
  time slot, with its title on one line; it takes half an hour of room, so what starts
  half an hour later stands under it (Wim, 2026-12-04; every platform). Google Tasks keeps a day
  only (its API can neither read nor write a time): without Google Tasks (advanced) the planning is a
  day, with no start, end or time slot (Wim, 2026-12-04, see "Read-only where the service can't
  hold it" below; before, a time was kept in `plans`, which is now ignored and removed when the
  task is planned again). **Google Tasks (advanced) (shown as "Google Tasks (geavanceerd)"; called "echte uren" before 2026-12-12; Wim 2026-12-04, every platform,
  off until connected):** every Google account (the main one too) opens a page of its own from
  Settings › Accounts, "Google Tasks (geavanceerd)", with an information block (Wim 2026-12-06:
  the one allowed explanation) and that account's own connection: an unofficial Google access on
  the server (`/gtasktimes/`, `worker/src/gtasktimes.js`, docs/decisions.md) with a temporary
  `oauth_token` pasted once, checked against the address Google names for it (case, and for
  Gmail dots, `+tags` and googlemail.com, don't count), else against that account's own task
  lists in any id form (2026-12-06: the lists alone refused the right account). Each Google account
  connects (and disconnects) its own; the account's row says when it is on. A connection made
  before 2026-12-06 keeps working and shows on the page of the account with its address (else
  the main account's). Then Google's real time
  goes onto the task (the planning, or the deadline), matched by id or, for an occurrence of a
  repeating task, by title and day; a time changed in Planner is written to Google (day and time
  together). Google tasks appear only once
  Google's times are read (the last ones are cached), never first without their time (Wim,
  2026-12-04). Repeating tasks the Tasks API leaves out come from this access: per series its first
  open occurrence, which Planner can tick off (only that occurrence, `PUT /gtasktimes/done`; Ongedaan maken opens it
  again) but otherwise shows read-only (edited and planned in Google);
  Openen in Google Tasks opens tasks.google.com for them. A repeating task's date and time are
  read-only in Planner.
`openOnly` on every source (Wim, 2026-12-03, "Alleen open taken", default true; missing =
true): off, complete tasks load too (Notion: the complete pages edited in the last 90 days;
ClickUp `include_closed=true`; Google Tasks `showCompleted=true&showHidden=true`).
`mine` on a Notion source (Wim, 2026-12-03, "Alleen taken die aan mij toegewezen zijn"): only
pages whose people property `assignee` (the first people property when null) holds the Notion user
of the connection (`GET users/me` → `bot.owner.user.id`).
**A new task is the maker's own** (Wim, 2026-12-12, on phone, PC, website and watch, with or
without `mine`): a new Notion page gets that same person in the `assignee` property (the first people
property when null; nothing without a people property or a known person, e.g. an internal
integration; offline the PC and website use the person Notion named last, kept in the device's copy), a new ClickUp task gets the signed-in ClickUp user in `assignees`. Google
Tasks has no assignee.
**Read-only where the service can't hold it** (Wim, 2026-12-04: "Als het niet naar de service kan
geschreven worden, moet het alleen-lezen zijn, punt. Voor alle services. Eén uitzondering: als de
service geen planner datum veld heeft (notion, clickup) dan mag dat in Planner bewaard worden.").
Every field Planner offers to change is written to the task's service; what the service can't take
is shown as text. The only things Planner keeps of its own are the planning and the deadline of a
source where the user chose Enkel in Planner for them (2026-12-28; until then only a planning):
`plans` and `deadlines`. Per service (`planAccess` / `deadlineAccess`, Windows
`lib/gtasktimes.js`, Android `GtaskTimes`):
- Notion: title, status, deadline (day and time) and the planning property (start and end) are
  written; the other properties are shown only. With Enkel in Planner: kept in Planner.
  **Verwijderen** archives the page (`PATCH pages/{id}` with `{"archived": true}`: Notion's trash).
- Every kind of task can be deleted (see "Verwijderen").
- ClickUp: title, status, people and the start and due date (day and time) that Settings gives a
  meaning are written; as the planning such a date shows only its start (Planner writes no end). **Verwijderen** deletes the task
  (`DELETE task/{id}`).
- Verwijderen (Wim, 2026-12-05) is in the task panel for every source, with the same yes/no question
  as an event's ("Taak verwijderen?", what happens to it in the service); afterwards the task leaves
  the lists, its time slot and meeting link, and any plan Planner kept for it.
- Notion people (Wim, 2026-12-05) are shown by name, never by user id: the name the page carries,
  else the workspace's users list, else "Onbekend". A people picker offers the workspace's users and
  the people known only from pages (Windows `lib/people.js`).
- Google Tasks: title, notes, done and delete through the Tasks API; the date (the planning, or the
  deadline when Settings says so) its day
  through the Tasks API, its time only through Google Tasks (advanced); the deadline (a day) only
  through Google Tasks (advanced), read-only without them. A
  repeating task (`gRecurring`): its date and
  time are read-only ("Datum en uur van een herhalende taak wijzig je in Google Tasks."). A task only
  Google's sync service shows (`gOnly`, always an occurrence of a repeating task: the Tasks API decides
  which tasks exist, so a single task it no longer gives was deleted and never comes back):
  everything read-only. Without Google Tasks (advanced), a planning
  in Google's date is a day only ("Google Tasks bewaart hier alleen de dag.").
- Google Calendar: an event in a calendar Planner can't write, or an invitation organized by someone
  else, is shown only; it can't be dragged or resized either.
- Toggl and the Notion time database: every field shown is written.
A task whose planning is read-only can't be dropped on the calendar; one that takes only a day can
be dropped on a day but not on a time, a time slot or a meeting, and isn't offered in a slot's or
meeting's task picker. The new-task form shows a planning and a deadline only where the source's settings don't say Geen and the date can be kept (`newTaskDates`; Google Tasks' own deadline: a day, where Google Tasks (advanced) is connected for the list's own account, which also decides whether a time can be picked), and no end where the planning is the service's one date (Google Tasks, ClickUp): those keep only a start.
**Time database** (Wim, 2026-12-03): the description is always the database's title property
(`title` follows the schema, there is no choice). `opdracht` is no longer a separate field: an
`opdracht` from before moves into `extraProps` as the first entry, a required `relation`, and is
set to null. A relation field offers only pages that are not complete, and a required relation
with exactly one such page is filled in by itself when the timer stops. Extra fields have a
default value (`defaultValue`, set in Settings), used when a timer starts.

**Connections follow the Google account** (Wim, 2026-11-28: "alle koppelingen moeten behouden
blijven"). The **main Google account** (hoofdaccount) is the identity: it is signed in on each
device, its access token authorizes `/sync`, `/tokens`, `/calsync` and `/push`, the settings and
planning documents belong to it. A project's time slot calendar may be a calendar of any connected Google account. Every
other connection is kept by the server per main account (`worker/src/tokens.js`, sealed with
AES-GCM, key from `STATE_SECRET` with the label `planner-tokens:`). All calls take
`Authorization: Bearer <main Google access token>` like `/sync`.

**The main account stays the same account** (2026-12-04, after the phone's main sign-in became an
extra Google account and every other connection disappeared). Each app remembers the main account's
e-mail, also after its sign-in expired, and refuses a main sign-in with another Google account
("This isn't your main Google account, <e-mail>. Choose that account, or sign out first.") without
touching the current sign-in. Only after signing out of the main account may another account become
the main one. Android keeps the e-mail as the main account's label, Windows in the flag
`main.email`, the website in `planner.main.email`.

**An extra Google account is no Planner account** (Wim, 2026-12-04: "the main one should create a
planner account, the other ones should only be used for calendar and tasks etc"). The apps start an
extra Google sign-in with `extra=1` (`/auth/google/start`); the server then asks Google for the same
scopes without `profile` and without the scopes that account was given before. `/sync`, `/tokens`,
`/calsync`, `/push` and `/gtasktimes` only accept a token that carries `profile`
(`worker/src/sync.js`, `isMainToken`), so an extra account's token can't read or change that
account's own Planner data. Extra accounts connected before this keep their old sign-in until they
are connected again.

**Several accounts per connection** (Wim, 2026-11-30). `<service>` is `google` (extra Google
accounts: only a source of calendars and Google Tasks lists, never the main account), `notion`,
`clickup` or `toggl`. Each service holds up to 10 accounts. An account id (`acct`) is
`a` + 10 lowercase letters/digits, made by the server from who the account is (key
`tk:<sub>:<service>:<acct>`, listed in `tki:<sub>:<service>`), or `"0"` for the first account a
service ever had (key `tk:<sub>:<service>`, where the single sign-in always lived, so older apps
keep working with it). **An id is an account's for good** (2026-12-22): it never comes to mean another
account, also not after disconnecting, and the same account gets its own id back when it is connected
again. An extra account connected before 3.15.1 has a random id; when it is
disconnected the server keeps that id in `tko:<sub>:<service>:ids` (the id made from the account → the id it had). The server remembers whose `"0"` is in `tko:<sub>:<service>` (the id made from that account, not
its name or address).
- `POST /tokens/<service>` adds an account: the token answer the app got from
  `/auth/<service>/token` (`access_token, refresh_token, expires_in`, and `workspace_id,
  workspace_name, bot_id` for Notion), plus `account_key` (who it is: ClickUp's `user.id`, Toggl's
  `me.id`; Notion uses `workspace_id`) and `workspace_name` (the label: ClickUp `user.email`, Toggl
  `me.email`) → `200 {acct, access_token, expires_at, workspace_name, workspace_id}`. An account
  with the same `account_key` is replaced (same `acct`) instead of added twice; the first account the
  service ever had becomes `"0"`; an 11th → `409 too_many_accounts`. For a ClickUp or Toggl sign-in
  without `account_key` (older apps) the server asks the service who it is.
  For `notion` the server asks Notion itself which workspace the token reaches
  (`GET /v1/users/me`, `bot.workspace_id`) and keeps that one, whatever the app sent: only then is the
  account put on the workspace's list for Notion change messages. A token Notion refuses is saved
  but not put on a list; when Notion can't be asked, the question follows at the next `GET /tokens`
  (a refused one at most once a day). When Notion takes the token without naming a workspace, the
  app's `workspace_id` counts.
  For `google` the server asks Google's tokeninfo whose token it is (it must be a Planner token and
  carry a refresh token): its Google id is the `account_key` and its e-mail the `workspace_name`;
  the main account itself → `409 main_account`.
- `PUT /tokens/<service>[/<acct>]` replaces account `acct` (default `0`); apps from before accounts
  use `PUT /tokens/<service>` for account 0. When `"0"` is another account's, the sign-in is kept under
  its own id and the answer says so in `acct`; the app takes that id over. An `acct` other than `0` that the server never gave
  out → `404 not_found` (new ids only come from `POST`).
- `GET /tokens` → `{accounts: {google: [...], notion: [...], clickup: [...], toggl: [...]},
  expiredAccounts: [{service, acct}…]}`, each account `{acct, access_token, expires_at,
  workspace_name, workspace_id}`, account 0 first, plus, for older apps, `notion`, `clickup`,
  `toggl` (account 0 without `acct`, or null) and `expired` (services whose account 0 expired).
  Refresh tokens never leave the server. Notion and Google tokens that expire within 5 minutes are
  renewed by the server first (at most 8 renewals per call); a renewal refused twice deletes the
  account and lists it in `expiredAccounts`. Refused means the service answered `invalid_grant` and
  no other device renewed meanwhile: two devices can renew at once, and the one that comes second is
  refused because the refresh token was already used. The server renews one sign-in at a time, so this
  can only still happen around an update of the server itself. So after a refusal the server reads the
  stored sign-in again, at once and once more after about 1.5 s, and hands out the other device's
  token when it finds one. When it finds none, one refusal is still not proof (the service can
  have a bad moment): the server notes the time (key
  `tkr:<sub>:<service>[:<acct>]`, kept a day at most) and keeps the account; it deletes the account
  when the service refuses the same sign-in again at least 5 minutes after that note. A 429 or
  other trouble at the service keeps the account.
- `POST /tokens/<service>[/<acct>]/refresh` `{access_token: <the token that got a 401>}` → `200`
  with a fresh token (or the one another device already renewed), `410` when it can't be renewed
  (deleted; ClickUp and Toggl tokens can't be renewed, so the server asks the service itself
  whether it still takes the stored token and deletes the account only after it refused twice, at
  least 5 minutes apart; Notion and Google only after the second refusal, above), `429 rate_limited` when the service asks to slow down and `502` when it has
  other trouble or refused for the first time (`refused`); the account is kept in both cases.
- `DELETE /tokens/<service>[/<acct>]` → `200`: that account is disconnected on every device.

Which account a thing uses: sources, time databases and Toggl settings carry an optional `acct`
(section 3 above); without one they use account `"0"` (or, when that is gone, nothing: the source
shows its load error). Google calendars need no setting: each account's `calendarList` is loaded
and a calendar belongs to the account that owns it (its primary calendar, or the account whose
e-mail the `calendarList` entry gives as `dataOwner`; else an `owner` listing, which someone who may
"make changes and manage sharing" also has; Wim, 2026-12-07, #172), else to the first account that lists it (the main account first,
then the extra accounts in their order). It shows under that account in Settings and the calendar
lists, and is read and written with it; its colour, access and name are that listing's, since
Google keeps a colour per account and the owner's is the one people change (2026-12-05). Windows/web load the calendar list on every refresh,
as Android, so a colour or name changed in Google shows without a restart. A colour changed in
Planner (Settings, Agenda's) is written to Google (Wim, 2026-12-05): `PATCH
users/me/calendarList/<id>?colorRgbFormat=true` with `backgroundColor` and a black or white
`foregroundColor`, through the account the calendar uses; Planner's own `cal.<id>.color` is then
dropped. Only the Verjaardagen calendar and phone calendars keep their colour in Planner's
settings (Google holds none for them). A failed write puts the old colour back and says so. `cal`, the projects' `slotCal` and the meeting links keep plain calendar ids. Google
Tasks sources carry the `acct` of the extra account (`"main"` or no `acct` = the main account).
A meeting link whose calendar is not in the loaded calendar list (its Google account failed to
load, or is not connected on this device) is left alone: its event is not looked up and the link
is not dropped (2026-12-03; asked through the main account, Google would answer "not found" and
the link would be lost). Windows and the website also skip a link whose calendar failed to load
its events. A linked task without a planning (taken off the calendar here, on another device or in
its service) is not in the meeting and is never planned back at the meeting's time; taking a task
off the calendar drops its link before the service is written (issue #244, 2026-12-10).

The apps (web, Windows, Android, the same behaviour):
- Other accounts can only be connected after the main Google sign-in (Settings shows "Meld je eerst
  aan met Google" and a disabled Verbinden). After a sign-in the app POSTs the token answer.
- On start, after the main sign-in, on window focus / app resume (Android also every 60 s, with
  the documents) the app calls `GET /tokens` and uses the server's tokens. The device keeps only
  the access tokens (no refresh tokens of other accounts).
- A token close to expiry is fetched again with `GET /tokens`; a Notion or extra-Google 401 calls
  `POST /tokens/<service>/<acct>/refresh` (410 → that account shows "Aanmelding verlopen"). A
  ClickUp or Toggl 401 only fetches `GET /tokens` again and retries if another device connected
  with a newer token.
- Migration: a device with a Notion or ClickUp sign-in from before the server kept them (with its
  own refresh token) that finds none on the server uploads it once (PUT, refresh token included)
  and then drops the refresh token. An account that came from the server and is gone there was
  disconnected elsewhere: it is removed, never uploaded back. Android removes it only when two lists
  in a row leave it out, so one wrong answer doesn't sign the phone out. An answer without an
  `accounts` object is no list; the worker answers 500 rather than leave accounts out when it can't
  read its index.
- Connecting an account drops a disconnect of the same id that still waits for the server, and an
  account list that was asked for before an account was connected or disconnected here isn't used
  (Windows and website ask again; Android waits for two lists).
- When `GET /tokens` fails, Android says why instead of "sign in again": Settings › Accounts shows
  "Je verbindingen konden niet opgehaald worden van de Planner-server (<reason>)" and a source whose
  account is missing shows the same reason in the error bar. "Meld je opnieuw aan bij …" is only for
  an account marked expired; one the phone doesn't have says "niet verbonden met … op deze telefoon".
- **Settings › Accounts** lists the main Google account first with the label **Hoofdaccount** (Android since
  2026-12-16: its photo and "Hiermee meld je aan bij Planner") and
  only **Uitloggen** (signing out of the main account removes this device's copies of every
  account; they come back with the next sign-in. It also clears, on that device only, the local
  copy of the two synced documents with their unsent changes, the offline copy of what was loaded
  and the writes that waited in the offline queue (2026-12-03), and since 2026-12-04 a sign-in the
  server never got, a disconnect that still waited and the device's own choices that name the
  account's projects (left-out projects and filters of Taken and Tijd, the last timer's project,
  the remembered opdracht), so the next account that signs in never sees or uploads anything of
  this one. A sign-in after an expired one keeps the device's data only when it is known to be the
  same e-mail address. Windows and the website first send the changes of
  the last second, where the server can be reached. Nothing is deleted on the server. Every app asks first; Android: "Uitloggen
  bij Planner?"). Under it, per service (Google, Notion, ClickUp,
  Toggl Track), every connected account with its label and **Loskoppelen** (a yes/no confirmation;
  `DELETE` on the server and locally, sent on the next sync when the server can't be reached), and
  one **Account toevoegen** per service (Google and Notion and ClickUp open the sign-in page,
  Toggl asks for the API key in the side panel / bottom sheet; on Windows and the website that key
  form is the only place a Toggl key is typed: a project's time card opens it with
  "Toggl-account toevoegen"). Adding an account that is already
  connected replaces it. A Google sign-in for an extra account with the main account's e-mail shows
  "Dit is al je hoofdaccount".
- **Pickers** (Notion databases, ClickUp workspaces/spaces/folders/lists, Google Tasks lists, Toggl
  workspaces/clients/projects) list every connected account of that service, grouped under the
  account label when there is more than one; the chosen item stores its `acct`. The calendar list
  in Settings and the calendar side list group calendars per Google account (the main account
  first), each group headed by the account's e-mail when there is more than one account.
- Events in a calendar of an extra account are read and written with that account's token;
  creating a time slot or meeting in such a calendar works the same where the account may write.

### Toggl Track (Wim 2026-11-29; editing 2026-11-30)

A project's time tracking is either a Notion time database (`time`, above) or **Toggl Track**
(`toggl`), never both: choosing one clears the other. Toggl entries can be read and **edited**
(Wim, 2026-11-30: "we kunnen evengoed edit implementeren"), and since 2026-12-03 Toggl timers can
be **started and stopped** from Planner: a Toggl project is offered in the new-timer form (without
extra fields), a running Toggl entry shows in the timer chip with Stop, and a Toggl entry in Tijd
has Stop or ▶ (start again). The new-timer form and the entry panel offer
Toggl's own fields (Wim, 2026-12-03): the **Toggl project** (only those of the scope, so the entry
stays the Planner project's), its **task** when the Toggl project has active tasks
(`workspaces/{wid}/projects/{pid}/tasks`, a paid Toggl feature) and **Factureerbaar** (default: the
Toggl project's own "billable by default", and again whenever another Toggl project is chosen; Toggl's
API itself would make every new entry non-billable, so Planner always sends it). ▶ (start again)
keeps the entry's own Toggl project, task and billable, like Toggl's Play. By default a client scope starts on the client's first active project (by name);
a workspace scope starts without a Toggl project. Starting a timer marks the account's other
running entries as stopped (Toggl stops them itself).

- **The key**: Toggl's personal API token (Toggl: Profile settings → API Token). Several Toggl
  accounts can be connected (Settings › Accounts › Toggl Track › Account toevoegen, or in the
  project's time card when none is connected), each kept by the Planner server
  (`POST /tokens/toggl` with `{access_token: <API token>, account_key: <me.id>, workspace_name:
  <me.email>}`; no renewal: a refused key (401/403) only fetches `GET /tokens` again). Before it is
  sent to the server the app checks it with `GET me` (401/403 → "Toggl weigert deze sleutel").
  `project.toggl.acct` names the account (missing = `"0"`).
- **Scope** (always the key's own user): `workspace` (all of my entries in that workspace),
  `client` (my entries on the projects of that Toggl client) or `project` (my entries on that Toggl
  project). `id` is the client or project id (null for workspace); `name` and `workspaceName` are
  labels for Settings.
- **API** (`https://api.track.toggl.com/api/v9/`, header
  `Authorization: Basic base64(<token>:api_token)`; the web goes through
  `https://planner.wim.to/api/toggl/<path>`): `me`, `me/workspaces`,
  `workspaces/{wid}/clients`, `workspaces/{wid}/projects?per_page=200&page=<n>` (until a page has
  fewer than 200; `client_id` per project), `me/time_entries?start_date=<ISO>&end_date=<ISO>`
  (every workspace; `workspace_id`, `project_id`, `description`, `start`, `stop`, `duration`
  negative while running; an entry with `server_deleted_at` was deleted in Toggl and is skipped; a
  stopped entry that comes without `stop` ends `duration` seconds after its `start`; archived
  clients are not offered); edits: `PUT workspaces/{wid}/time_entries/{id}` with
  `{description, project_id, start, stop, duration}` (ISO times in UTC; `duration` in seconds =
  stop − start), only the fields that differ from the entry the form was filled from, and never the
  `stop` and `duration` of a running entry: it may have been stopped or changed in Toggl since; a new entry
  that gets no answer is looked up in Toggl's own list, so it isn't made twice) and `DELETE workspaces/{wid}/time_entries/{id}`; start: `POST
  workspaces/{wid}/time_entries` with `{created_with: "Planner", workspace_id, description,
  project_id, start, duration: -1}`; stop: `PATCH workspaces/{wid}/time_entries/{id}/stop`.
- **Loading**: one `me/time_entries` call per connected Toggl account used by a project, for the
  loaded calendar range (one day before to one day after, as the Notion query), with the projects
  list per workspace cached for 6 hours. Toggl allows only about 30 calls an hour on its free plan,
  so Toggl is loaded at most once every 5 minutes for the same range (a range not loaded yet, and
  Vernieuwen, load at once but never twice within 60 s). An edit does not load again: the answer
  of the PUT replaces the entry in the shown list (a DELETE removes it). A refused call keeps the
  entries shown; 402/429 shows "Toggl: limiet van het aantal opvragingen bereikt, probeer het later
  opnieuw." in the time errors.
- **Shown**: an entry is the project's when it is in the workspace and matches the scope; an entry
  that matches several Planner projects shows once, for the first. Entries show in Tijd.
  Clicking one opens the time entry side panel (on Android full screen, as a Notion time entry):
  the title (the entry's description) as the heading, **Toggl-project** (the projects of that workspace, or none), date, start and end
  (end not shown while running) and the duration, with **Opslaan**, **Stoppen** while it runs and **Verwijderen** (yes/no
  confirmation) and **Openen in Toggl** (`https://track.toggl.com/timer`; Toggl has no link to a
  single entry; on Android the open icon in the top bar, as an event's "Openen in Google").

## 4. Planning document, time slots and recognising events

**The `planning` document** (synced like the settings, section 3): `plans` holds the planning that
Planner keeps itself, per task id (`{ps, pe}`, the same values as on a task): for sources whose
Planning is Enkel in Planner. `deadlines` (2026-12-28, optional) holds the deadlines of sources whose
Deadline is Enkel in Planner, per task id: a day or a day and time, as on a task. `meetings`
holds the explicit task-to-meeting links (`"<notion|clickup>:<taskId>" → {cal, ev, o?}`). The
document has the same 256 KB limit as the settings, so after a load in which every task source
answered, each app drops the `plans` of tasks that are no longer loaded (completed or deleted in
their service) whose planning ended more than 90 days ago, and `deadlines` that long past; ids are compared without dashes and
case (2026-12-15; Windows/web `prunePlans`, Android `Planning.prunePlans`; `pruneDeadlines` on both).

**Time slots** are Google Calendar events, normally in the project's slot calendar (section 3). Their
description starts with "Tijdslot van de Planner", then `Project: <name>` and the numbered tasks
with their links, so Google Calendar shows them too. Since 2026-12-15 every slot Planner makes or
changes also carries the project's id as the private extended property `plannerProject` (the same
key an event with a project uses), so a renamed project keeps its slots. A slot's project is, in
this order: `plannerProject`; the `Project:` line (a name no project has: none); the title; the one
project that keeps its slots in that calendar. Windows/web `slotProject` / `slotProjectProp`,
Android `Slots.parse(event, settings)` / `Slots.projectProp`. An event is a slot when it has no
guests, is not all day and is no status event, and either has the slot description and the id of a
project that exists in `plannerProject` (in any calendar, since 2026-12-17, so a slot saved in another
calendar or moved to one stays a slot), or is in some project's slot calendar with the slot
description or a project's name as its title (Windows/web `isSlot`, Android `Slots.isSlot`).

**Two devices, one slot** (every app, 2026-12-22): the task list is changed on the slot as Google has it
at that moment, so a task another device added stays and one it took out doesn't come back. Text
other than Planner's own lines stays in the description.

**Tasks in a slot** (every app, the same rule; Wim, 2026-12-19): a task keeps a planning of its
own inside its slot, e.g. 15:00-16:00 in a slot of 10:00-17:00. A task listed in a slot is inside it
only while it is open and its planning lies inside the slot's window (timed, starting at or after
the slot's start and ending by its end; a task with only a start counts by its start, before the
slot's end), and in one slot at most. Its row in the slot shows that time before its title ("15:00")
when it differs from the slot's times (the day grid, the Agenda list, the slot's panel or dialog
with start and end, the widgets and the watch). Planned outside the window (another time that day,
another day, whole days, not at all), it shows at its own planning and not in the slot, and nothing
plans it back. Windows/web `slotMembership` / `inSlotWindow` / `slotOwnTime`, Android
`MembershipRules.compute` / `Slots.inWindow` / `Slots.ownTime`.
**Tasks in an event** follow the same rule (Wim, 2026-12-20): a task linked to a timed event (a
meeting or any event that holds tasks) whose planning lies inside the event keeps it, also when it
joins (dropped on it, "Taak koppelen") and when it is planned again inside it in Planner; its row
shows its time as in a slot. A move of the event in Planner takes its tasks along (followSlot /
Slots.follow). After loading, only a linked task planned outside its event is planned at the event's
times (a meeting moved in Google Calendar), as before (`checkMeetingLink`, `MembershipRules`).
In a narrow block (Week on the phone, events side by side) that task's own time is left out; the dialog or
panel shows it.
- **Joining** (dropped on the slot, its "Taak toevoegen" row, the new slot form, merged into one): a
  task whose planning already lies inside the window keeps it; any other is planned at the slot's
  times (`slotJoinPlan`, `Slots.joinPlan`).
- **Planned again in Planner** (dragged in the grid, the task's panel or dialog): at a time inside its
  slot's window it stays in the slot; anywhere else it leaves it, as before.
- **The slot moves or changes length** (dragged, resized, its times edited, Lengte aanpassen, a task
  leaving): every task it held moves along by as much as the slot's start moved and stays inside the
  new window, pushed in at the edge; a task that had the slot's times, or is as long as the slot or
  longer, gets the slot's times; one without an end keeps having none (`followSlot`, `Slots.follow`).
- **Opsplitsen**: a task with a time of its own and one planned elsewhere since keep it; the others follow one another
  from the slot's start. With one open task left the slot turns back
  into that task: one with a time of its own keeps it. A completed task alone keeps its slot.

**Recognising events** (one function per platform: Windows/web `eventKind` / `eventProjectId` in
`lib/planning.js`, Android `EventKinds`), in this order: a planned routine moment
(`plannerRoutine`); Google's status events (out of office, focus time, working location); a time
slot; a meeting (it has guests); an ordinary event. An event's project is its slot project for a
slot, else its `plannerProject`.

## 5. Time tracking and timers

A timer is a page in the project's Notion time-entries database (section 3, `time`), with the
same properties as Time Tracker for Notion, so either app adopts the other's running timer; a
project may track time in Toggl Track instead (section 3, "Toggl Track"). In a database shared with
others, a running entry whose person field names only other people than that field's default here is
theirs: it isn't shown, stopped or counted as running (`ownTimer`, 2026-12-23). A project whose timer
runs can't be deleted and keeps its time tracking until the timer is stopped. A timer started,
changed or stopped on Windows or the website reaches the phones within seconds through the
Planner server's push (Firebase Cloud Messaging, `/push`, `docs/sign-in-setup.md`). The screens
and actions are in section 6 (Tijd, the timer panel, notifications).

## 6. Screens and behaviour (reference: planner-shadcn artifact; Android: mockups canvas)

- **Loading window** (Wim, 2026-11-29, every platform): events, time entries and Toggl are loaded
  for the whole month(s) around the shown days, from the week before to the week after. A view or
  date change inside that window shows at once without loading, also a day tapped to open it in Dag
  or Planning (Android reloaded on every tapped day up to 1.49.8); outside it the new window loads.
  The 60 s poll and Vernieuwen reload the current window (Android: every 5 minutes while open, the routines with it,
  since push messages from the Planner server bring changes made elsewhere at once; Wim, 2026-12-16). What was loaded before stays next to
  the new window (Wim, 2026-12-03, every platform): up to 400 days of events and 120 days of tracked time,
  cut on the side away from the new window, so going back to a week seen before shows it at once. The events of
  the three months before and after are loaded in the background and filled up again when less than
  46 days of them are left (Wim, 2026-12-30), so scrolling lands on days that are there. Beyond those, the events of the
  shown days are asked for on their own and wait for no other service. Tracked time loads two weeks further either way when the
  shown days come within a week of its edge. Start,
  sign-in, Vernieuwen and a change of calendars or projects keep only the new window.
- **Links in long texts** (Wim, 2026-12-07, every platform): an event's description and a Google
  task's notes show their web addresses (`https://…` and `www.…`, the latter opened as https) as
  links while the text is not being edited, so a click or tap opens them in the browser. A click or
  tap on the text outside a link edits it (the cursor at the end); leaving the field shows the
  links again. A text without an address is an ordinary text field. An event you can't edit shows
  its description this way, read-only (`splitLinks` in `windows/src/lib/links.js`, `Links.split`
  on Android).
- **Planning view** (Wim, 2026-11-29, every platform; settings `view` value `schedule`, "Planning"
  in Dutch): four weeks from the chosen day as one list, as Google Calendar's schedule. Each day
  with something on it shows its date (weekday and number, today in a filled circle) and its items
  in order (all-day first, then by start), each a card in its colour with the time and the tasks of
  a slot or meeting. Days without items are left out, today always shows ("Niets gepland"); a month
  heading starts each new month. The list scrolls on without end both ways (Wim, 2026-12-02 and
  2026-12-03): near its end the next four weeks load and join it, and at its top the four weeks
  before, up to ten years either way, keeping the place on screen; there is no sideways swipe here,
  and previous/next or a new date starts again from that day, with that day on top. Another view opens on the day on top of the list. A timed item is as high as its length
  asks (44 px at least, about 17 px more per hour, 112 px at most), an all-day item 36 px, one line. A tap on a date opens that day; a task
  dropped on a day is planned on it: one with a time keeps that time, any other gets the whole day. An item for several days moves as many days
  as the finger or pointer did, and putting it back where it was, or letting go of a long press without moving, changes nothing.
  The list fills the screen by itself for at most half a year; past that it grows only by scrolling, so an empty stretch never
  loads years. On the PC and the website the list is one stop for the Tab key; the up and down arrows go through it.
- **Left open past midnight** on today, the calendar goes along to the new day, once no form is open (every platform).
- **Fold-out month** (Wim, 2026-11-29, every platform): a tap on the period title folds a month out
  under the top bar, as in Google Calendar (the arrow turns). Its arrows, a sideways swipe (Android),
  the mouse wheel or PageUp/PageDown (Windows/web) show another month; a tap on a day goes there in
  the current view and folds it back. Today is a filled circle in
  the accent colour, the chosen day one in its soft container colour (Wim, 2026-12-29); today chosen stays as it is. Under each day up to three
  small dots in the colours of that day's visible events and planned tasks (Wim, 2026-12-02). It replaces the date picker. Where
  Taken and Tijd sit below the calendar (the website on a phone or narrow window, the Android
  phone), the whole month always shows above them: opening it folds Taken down to its tab row (the
  website) or its peek (Android), and opening Taken again (a tab, the arrow, pulling the sheet up)
  folds the month back. On a very short screen the month scrolls instead of running under Taken.
- In the month view the period title is the month's name only: no arrow and no fold-out month, the
  view itself is the month (Wim, 2026-12-05, every platform).
- **Month view** (Wim, 2026-12-05, every platform, as Google Calendar's): the weeks fill the whole
  calendar area and each day shows as many items (events, time slots, planned tasks; all-day first,
  then by start) as fit its cell, each a small chip in its colour; when not all fit, the last line
  is "+N meer". An item on several days of a week is one bar across those days, on the lowest free
  line (the same rule in the all-day row of Dag, 3 dagen and Week). A tap on a day (Android) or its
  number or "+N meer" (Windows/web) opens it in the day view. Android shows a rounded tile per day
  with events and time slots as chips filled in their colour (a time slot with the slot icon; Wim, 2026-12-09) and planned
  tasks and routine moments filled the same way, as in every other view (a task with a
  check icon, a routine with its icon; Wim, 2026-12-30), and has no list of the chosen day under the month
  any more.
- **Maand scrolls up and down** (Wim, Android 2026-12-24, the PC and the website 2026-12-28): five weeks fill the screen and the weeks go
  on without end both ways, so a week under the phone's toolbar and "+" can always be moved clear of them.
  The title is the month in the middle of the screen, the days of other months are dimmed. Maand opens with
  the current week on the second row (Wim, 2026-12-27), also when it is chosen from another view, and Vandaag goes
  back there. Another month opens on the week with its 1st. When fewer than three weeks fit (a phone on
  its side) the current week is at the top. Back from a tapped day finds the same weeks. There is no sideways swipe in Maand. On the PC and the website the mouse wheel, a trackpad, a finger or
  Page Up / Page Down scroll; the arrows still go a month at a time; a search result opens with its own week on
  the second row; and the weeks scroll on while a dragged task is held near the top or bottom edge.
- **Month view drag and drop** (Wim, 2026-11-29): a task dropped on a day is planned on it for the
  whole day (a task dragged in from the task list). While something is dragged, every day gets a
  thin primary outline, and the day under the finger a thick one with a light fill. Items in the
  month itself don't move (Wim, 2026-12-11, every platform): holding or dragging a chip does nothing
  to it; to move an item, open it or use Dag, 3 dagen or Week.
- **Hold a day to make something** (Wim, 2026-12-11, every platform): holding a day in the month
  (half a second, on an empty spot or on an item; a finger, pen or mouse) starts a new item for that
  whole day, as a tap on the all-day row: the choice of what to make (Afspraak or Taak for a whole
  day) with the day above, then that form. Android gives a short vibration; screen readers get it
  as the day's long-press action ("New").
- **Where the date stands** (Wim, 2026-12-29, as Google Calendar): in Dag in the hour column, the day over the number, beside the all-day
  items and without a row of its own (phone, PC, website; a tablet keeps it above the hours). The row beside it is always there, at least as
  high as the date. In 3 dagen and Week the dates stand above their columns, on a phone with the day over the number.
- **A date above the hours** (Wim, 2026-12-18, every platform): in Dag a tap or click on the date
  starts a new item for that whole day, as the date has nothing else to open there. In 3 dagen and
  Week a tap opens that day in Dag (with Back, as a tapped day below); holding the date starts a new
  whole-day item, as holding a day in the month. On the PC and the website a small "+" appears beside
  the date on hover or keyboard focus (not on a touch screen) and a right-click on the date does the
  same. **The free room beside the date** (Wim, 2026-12-29, "I want to tap here to create a new all day event"; every
  platform) starts a new whole-day item for that column's day in Dag, 3 dagen and Week. A free spot in the all-day row, when
  it shows, still starts one too. A tap on the chosen day in the phone's week row makes nothing.
- **A tapped day** (Wim, 2026-12-05, every platform, as Google Calendar): a day tapped or clicked in
  the week, 3-day or month view (its date, or anywhere on the day in the month that is not an
  item: Windows/web too since 2026-12-10, Wim) or a date in Planning always opens in Dag (Wim,
  2026-12-17; before, Dag or Planning, whichever was chosen last). Back (Android) or the mouse's back button or Alt+Left (Windows/web)
  returns to the view and day it came from, such as Maand (Wim, 2026-12-17; 2026-12-16 to 12-17 it
  didn't); Planning opens on the tapped day again; choosing a view with the buttons on top ends that.
- **Vandaag only when today is out of view** (Wim, 2026-12-15; the PC, the website and a tablet, a phone has no button since 2026-12-29): Dag on another
  day, 3 dagen and Week without today, Maand with today's week scrolled off screen, Planning with today's row scrolled off
  screen. Only the day counts: Week scrolled to the evening of this week keeps it hidden.
- **Vandaag in Planning** (Wim, 2026-12-05): the list starts at today again and scrolls back to it,
  also when it already started at today and was only scrolled away.
- **The day Planning is on** (Android, 2026-12-29; the PC and website too since audit round 3 of that day, J and K included): the day on top of the list, not where the loaded list begins. The title names its
  month only ("januari 2027"; the PC and website too, Wim, 2026-12-29), never a range of dates, and another view opens on it.

- **Planned tasks that are not done stay in sight** (Wim, 2026-12-08, every platform and widget;
  mockups approved): an open task whose planning ended before today (the same rule as Taken's
  Niet ingepland) shows on today, first in the all-day row (Dag, 3 dagen, Week, Maand, Planning and
  the widgets), until it is ticked off or planned again. **These are two separate items, never one
  bar, and nothing shows on the days between** (Wim, 2026-12-22). It also stays on its own day, loose or in
  its time slot or meeting (Wim, 2026-12-12). It comes to today loose (option B). A task planned
  earlier today stays at its time.
  **Only tasks without a deadline carry over** (Wim, 2026-12-12): a task with a planning and a
  deadline (even a deadline that has passed) stays on its own day only and is found in Taken; it
  also gets no daily "Gepland op" notification, its deadline notice is enough.
  Windows/web: `carriesOver`; Android: `Planning.carriesOver`. The cue is its old
  day in the error colour where the time would be ("ma 7 dec", lowercase like every date in a row or chip; in Planning with its start time; no
  time slot name or icon, Wim 2026-12-12). In the widgets' lists (Planning, Agenda en taken) an
  open task of today whose time has passed stays too, at its time and not in red (red only from
  the next day on), and an ended time slot or meeting stays while it holds an open task (Wim,
  2026-12-08). The widgets have no heading or "Achterstallig" text:
  the red day replaces the time on the task's one line. On the Android month view, whose chips are too small for the date, a red dot stands where
  the check icon is. Taken's calendar mark turns red too. Windows/web: `plannedPast`,
  `overdueTasks` and `dayBlocks({today})` in `lib/planning.js`; Android: `Planning.plannedPast`,
  `Agenda.overdue` and `Agenda.day(…, today)`.

- **Where Planner opens** (Wim, 2026-12-03 and 2026-12-04, every platform): always on the Kalender
  tab, on today, whatever tab or date was shown when it closed; the chosen view (Dag, Week, …)
  stays. It also comes back there after it was out of sight for 10 minutes or more (Android: in the
  background; Windows: minimized or closed to the tray; website: another tab or a minimized
  browser). A quick look at another app keeps the place, and on Windows and the website an open
  side panel keeps it too. Windows/web: `lib/startView.js`; Android: `StartView`.
- **Calendar**: Day / 3 days / Week / Month, today button, prev/next, 15-min snap, now line,
  overlapping events side by side, an all-day row that is the one place to drop a task for a whole
  day (Wim, 2026-12-03); on the PC, the website and a tablet day headers with the weekday and date on one line, slot events in project colour with their task list. **Completed
  tasks leave a time slot** (Wim, 2026-12-11, every view and platform, widgets and watch too): a slot
  draws only its open tasks. A ticked-off task (or one Planner no longer has among the open tasks,
  which is how a done task looks after a reload) stays in the slot's description, after the open
  ones, and in the slot's panel / dialog as a completed row: a check, its title struck through, no
  reorder, Remove (and it opens when Planner still has it). Every write keeps the completed tasks at
  the end, so a drop counts only the open rows; a slot that still holds completed tasks is not turned
  back into a task; splitting or fitting a slot uses only its open tasks. Planned
  tasks of a day only show once that day's events are loaded, so a task in a slot or linked to a
  meeting never shows as a loose block first. **What is past looks like the rest** (Wim, 2026-12-29, "Don't put past events and
  items lighter anymore"): nothing gets lighter because its time is over, in no view, widget or platform. Only what is
  done looks different: a ticked-off task, a done or skipped routine. **Weekend days look like the other days** in every
  view (Wim, 2026-12-29, "it's calmer"); in Maand the days of another month keep their own shade. **Today and the
  chosen day** (Wim, 2026-12-29, as Google Calendar): wherever a date is marked, today is a filled circle in the
  strong primary colour and the chosen day one in its soft container colour; today chosen keeps the strong one.
  A timed event shorter than a day that runs past midnight is drawn on
  each of its days, on the last one from 00:00 to its end (at least a quarter high). **Events from midnight to midnight** (Wim, 2026-12-07, every platform): a timed event that
  starts and ends at 0:00 in the device's zone (one day or several) is shown as an all-day event,
  everywhere all-day events show. Only how it is shown: Google keeps its times, also when it is
  moved or copied (it is written from 0:00 to 0:00 again, `timedAllDay`). Windows/web:
  `isWholeDays` in `lib/dates.js`, `asDates` in `lib/google.js`; Android: `Dates.isWholeDays`,
  `GoogleCalendarClient.asDates`, also for the phone's own calendars. The logged
  time in a day header counts an entry that runs past midnight on each day for the part that falls
  on it. A task planned for whole days with a date-only end (`pe`) spans up to and including that
  day, on Windows and the website as on Android. Windows/web (2026-12-03): while events load, a
  small turning ring shows in the calendar's toolbar (its place is always kept, so nothing jumps);
  a block and each task in it is a button, so Tab reaches it and Enter or Space opens it; an older
  load never overwrites a newer one or a change made meanwhile (`lib/loadedSpan.js`,
  `createLoadGuard`: it is dropped, or loaded once more).
- **Taken** (tasks): grouped by deadline into periods relative to today, in time order: Te laat,
  Vandaag, Morgen, Rest van deze week, Volgende week, Over twee weken, Rest van deze maand, Volgende
  maand, Later, Zonder deadline. Te laat is never hidden by the period filter (Wim, 2026-12-16,
  every platform): an open task with a deadline before today always shows. Each period starts where the one before ends (so at the end of a week
  or month some are empty), the groups don't depend on the calendar view, and empty groups are hidden;
  every open task shows in its group, planned or not (Wim, 2026-12-02: one list, no "N ingepland");
  a planned task has a small calendar mark before its planned day and time. A deadline with a
  time counts on the day it falls on in the device's time zone (a date-only deadline is that
  date). **Default task order** (Wim, 2026-12-11), in every task list and picker on every
  platform (Taken in both groupings, the widgets and the watch, a slot's or meeting's "Taak
  toevoegen" list, the timer's task, Claude's list_tasks): deadline first, then planning (a
  whole day counts from its start), a task without either after the ones with it, then title
  (Windows `lib/taskOrder.js`, Android `TaskOrder`). Inside a Taken group the project's place in
  Settings breaks a tie before the title. So Zonder deadline goes by planning (Wim, 2026-12-06):
  planned tasks first, then the unplanned ones. Card = title,
  project colour bar + name, deadline, and a drag handle (shown on hover or focus on a PC, always
  on touch screens).
  **Filters and defaults** (Wim, 2026-12-16, every platform alike). The calendar's filter (in its
  toolbar, a dot while something is hidden) lists every calendar of every account (all of them
  load) and filters the calendar only. Its **Opslaan als standaard** switches the hidden calendars
  off in the synced `cal.<id>.on` (which forms and reminders follow) for every device. The drawer's
  filter lists the projects (`p:`), the task sources (`s:`) and the routine categories (`rc:`, with
  Geen categorie `rc:` last when some routines have none; 2026-12-19 on the phone too) and
  filters only the drawer's list and chips, never the grid; its default is `listDefaults.drawer`.
  Taken, Routines and Tijd each have a filter button (phone: in the top bar; PC and web: at the
  end of the place's toolbar row) with Groeperen and the period too. The calendar filter's title is
  **Agenda filteren** like the others, and with one Google account its calendars have no heading
  (Wim, 2026-12-17). **Opslaan als standaard** is a quiet text button in the filter's button row,
  apart from Klaar and Wissen (phone: at the start of the row; PC and web: at its end; Wim,
  2026-12-17). What a list or filter shows now stays on this device until its **Wissen**;
  **Opslaan als standaard** keeps it in the synced `listDefaults` (the same keys and texts on every
  platform; Windows/web `lib/listDefaults.js`, Android `ListDefaults.kt`), which every device opens
  with and Wissen returns to. A dot on the filter button means the list differs from its default.
  The filter panels of Taken and Tijd also filter on what the service tells (Wim, 2026-12-03, kept
  on the device only): the service, status, priority, assignee, tags (ClickUp, Toggl), billable
  (Toggl) and the select, multi-select, status, people and checkbox properties of Notion pages and
  the extra fields of time entries; a group only shows with at least two values, each value with
  its count. Every filter panel (Kalender, Taken, Tijd; Android sheets and the side panels on
  Windows and the website) has one **Wissen** button that puts all its filters back at their start
  (every project, calendar and property shown, any date), only enabled while a filter is on; the
  grouping of Taken stays (Wim, 2026-12-05). Every change in a filter panel applies at once: the
  calendar and the lists follow while it is open, and its Klaar only closes it (Wim, 2026-12-06). A section's heading sits nearer its own rows than the
  section above. Taken can be grouped by deadline (the periods above)
  or by project (a block per project in the order of Settings, inside it in the default task order). Tijd's
  filter also offers the select, multi-select, status, people and checkbox properties of the Notion
  time entry pages; its **Status** is the time entry's own status, with every option of the time
  database in Notion's order (Lopende, Voltooide, Gefactureerde tijdsregistratie; Wim, 2026-12-06),
  and, the same as Taken, the status (there called **Taakstatus**) and properties
  of the Notion task each entry is logged on (Wim, 2026-12-04): from the tasks Taken loaded, else
  read from the task page itself (at most 60 pages a time, kept until a refresh). Notion
  **relation** properties are no filters (Wim, 2026-12-05). **Scope is a filter** (Wim, 2026-12-15, replaces the scope row of 2026-12-14): the choice Niet ingepland / Alle (Taken, Routines) and Niet gefactureerd / Alle (Tijd) lives only in the filter panel; it counts as a filter (the dot on the filter button, and Wissen sets it back to Alle). Since 2026-12-16 each list place has one top row (period chip, grouping chip, filter; see "Four places") with the summary as the list's first row. What follows describes the earlier two rows where it still names them. **Two rows of buttons on every tab** (Wim, 2026-12-14,
  Taken, Routines and Tijd alike, phone and PC/web): the period **Deze week / Deze maand / Alle**
  and the scope, **Niet ingepland / Alle** (Taken, Routines) or **Niet gefactureerd / Alle** (Tijd,
  only when a project has an invoiced status); Alle is the default scope. Order on every tab (Wim, 2026-12-15): the period row, the summary, then the list's row with the scope and the filter button at its end, then the list. The scope narrows only the list, never the summary. On a phone and a narrow website the rows scroll away with the list and come back on the first scroll up. Each tab's filter holds
  the same settings ("quick filter = filter"): the scope, and **Periode** with the same list on
  every tab, from long ago to far ahead: Vorige maand, Vorige week, Vandaag, Deze week, Deze maand,
  Volgende week, Aangepast (a from and a to day) and Alle; Taken also keeps Achterstallig and Zonder datum. A period outside the three
  buttons lights none of them and lights the filter mark; Wissen sets it back (Tijd and Routines:
  Deze week; Taken: Alle) and keeps a button's period and the scope. **Gefactureerd** (Wim, 2026-12-08): a project's time database can name the
  status value of an invoiced entry (Settings, under the switch "Facturatie bijhouden", which is off
  while none is set and offered only when the status has a value besides running and done; switching it
  on picks one, guessed from the options,
  "Gefactureerde tijdsregistratie", Invoiced, Abgerechnet, Facturé, Facturado, Fatturato, never
  "Factureerbaar" or "Niet gefactureerd"). Only then do Tijd's bar and filter show
  **Niet gefactureerd / Alle** (Alle by default, this device only: Windows/web
  `device.timeInvoiced`, Android `time_invoiced`); Niet gefactureerd leaves the invoiced entries out
  of Tijd and its summary. Like Taken's scope it is a view choice: no filter mark, Wissen keeps it. With "Meteen gefactureerd bij
  stoppen" on, a stopped timer and time saved afterwards get the invoiced
  value instead of the done value (also the MCP server's stop_timer). Recent lists done and
  invoiced entries. **Niet ingepland / Alle** (Wim, 2026-12-06) is a toggle on Taken's tab and in
  Taken's filter, one value on the device (`tasksScope`, "unplanned" or "all", default Alle).
  Niet ingepland keeps the tasks with no planning and those whose planning ended before today (they
  have to be planned again, as the Taken widget's rule); it applies wherever Taken's filter does (the
  Kalender sidebar, the Taken widget). It is a view choice like Tijd's toggles: no filter mark,
  Wissen keeps it, and with nothing left the list says "Alle taken zijn ingepland." It is separate
  from the date filter, so it combines with a deadline range. Taken's filter has a **date filter** (Wim,
  2026-12-03, device-only): Deadline or Planning, and the shared period list above plus
  Achterstallig and Zonder datum. Complete tasks, from sources
  with "Alleen open taken" switched off, show only when Taken's status filter picks their
  status (Google Tasks: "Voltooid"; no separate switch, Wim 2026-12-03), in a last bucket "Voltooid".
- **Ticking a task off** (Wim, 2026-12-06: always after a confirmation, on the phone, the PC, the
  website and the widgets): the status circle at the start of a task row in Taken (and the tasks
  panel next to the calendar) and Voltooien on the task panel ask "Taak voltooien?" with the task's
  title (Annuleren / Voltooien); only then is it written. Google Tasks: completed. Notion: the source's
  "Status bij voltooien" (`doneStatus`, one of the database's Complete group, chosen in the
  project's settings); with one status in that group, that one. Planner never guesses (Wim,
  2026-12-11): with several and none chosen, "Taak voltooien?" asks which (PC/web: a button per
  status; phone: a choice, then Voltooien) and keeps the answer as the source's choice, synced to
  every device. The setting shows in red ("Kies een status") until chosen. A notification's
  Voltooien and the watch can't ask: they say to open the task in the app. ClickUp: the list's first status of type done, else
  closed. The task leaves the lists at once and the toast or snackbar offers Ongedaan maken (the old
  status back). Where the source can't hold "done" (a Notion database without a Complete status) there is no circle or button
  (Windows/web `lib/taskCompletion.js`, Android `TaskCompletion`; one entry point,
  `PlannerRepository.completeTask`, also for the watch).
  The status filter lists every status of the Notion databases (their schema), not only the
  ones the loaded tasks have and not the groups (Wim, 2026-12-05); complete ones only for a
  source that loads complete tasks. The calendar and reminders never show complete
  tasks. The Kalender sidebar has no "+" (Taken's tab keeps its "Nieuwe taak").
  **Nothing to show** (Windows/web, 2026-12-03; `lib/emptyStates.js`): Taken says why. Still
  loading: "Laden…"; no task source in any project: a line on what to add and the button "Naar
  instellingen"; everything hidden by the filters: "Geen taken met deze filters." and "Filters
  wissen"; else "no open tasks". Tijd does the same (no project tracks time: "Naar instellingen";
  filtered: "Filters wissen"); Android's Tijd shows "Nog geen tijdregistratie" with "Naar
  instellingen". **Load errors**: when every source failed (offline, a service down) one message
  shows instead of one per source, always with one "Opnieuw proberen"; a source that needs a new
  sign-in keeps its own line. Offline is not told here (Wim, 2026-12-29): the Offline button on top says it, so these lines
  stay away then, unless the list has nothing to show or a sign-in expired (`loadErrorShown`). Android shows what went wrong with a retry button where a list or
  form failed to load.
- **Four places** (Wim, 2026-12-16; replaces the one screen with a drawer of 2026-12-15): Kalender,
  Taken, Routines and Tijd, in this order everywhere: the phone's bottom bar (a rail on a tablet),
  a rail on the left on the PC and website (a bar at the bottom under 600 px), the watch's pages.
  The chosen place is kept on the device. Back on Taken, Routines or Tijd (phone) returns to
  Kalender. Everything that opened a tab (widgets, launcher shortcuts, the watch, notifications,
  the tray) opens the matching place. "+" is the same round button at the bottom right of every
  place and offers **Afspraak, Projecttijd, Taak, Routine, Timer**, in this order; the running timer
  floats beside it on the same line. Settings (Instellingen) open from the avatar at the end of the
  top bar. The avatar shows the main Google account's profile photo; without a photo, or when it
  can't load, the first letter of the name (or e-mail address); signed out, the plain account
  icon. Only the main account, never an extra one. The name and photo are read from Google
  (`people/me`) at every start and refresh and kept on the device only, so they also show offline.
  **Projecttijd** (formerly "Tijdslot"; Wim, 2026-12-15) is an appointment with a project, made
  with "+" › Projecttijd (which shows what of the week's goal is still to plan) or with a project
  chip (below). A task can still be planned into a block of projecttijd.
  **The calendar's drawer** (the phone's sheet under the calendar; the side panel beside it on the
  PC and website from 900 px, a sheet under it below that): the projects as chips on top (colour,
  name, and the hours still to plan this week when the project has a weekly goal: goal − tracked −
  planned from now to the week's end, `WeekGoal.chipToPlan` / `lib/weekGoal.js`). Dropping a chip
  on the calendar makes projecttijd of the usual length (60 minutes) there; a tap or click on a chip
  opens "+" › Projecttijd with that project. Under the chips, tasks and routines in **one list**
  (Te laat, Vandaag, Deze week …; `lib/todoList.js`, Android `TodoList.kt`). A routine row ticks,
  plans and drags as on Routines, and a planned routine dropped on the list leaves the calendar.
  A routine with nothing left in its period is not in the list until the next one, as a finished task (Wim,
  2026-12-26): its target met, or every moment of today done or skipped; the Routines tab keeps it (`finishedNow`).
  A routine with fixed days that isn't due today stands under its next date, as a task with that deadline (Wim,
  2026-12-27; Morgen, Rest van deze week, Volgende week …, the soonest first; `nextDue`), so one finished
  yesterday is back under its next day. It shows its icon without a tick circle, as there is nothing to tick
  yet. A routine that is planned shows its next planned day and time as a label, as a task (never red).
  A "X keer per week/maand" routine is spread over its period (Wim, 2026-12-17: 2× per week fitness
  is not twice on Sunday): time k of n is due on day ⌊k × days / n⌋ of the period (2 per week: the
  first and fourth day; 3 per week: the first, third and fifth), counting the times done and those
  planned from today on. On and after that day it stands under Vandaag; before it, under Deze week /
  Deze maand. `countDue` in `lib/routines.js`, Android `Routines.countDue`.
  The drawer has its own filter button (see "Filters and defaults"). On the PC and website it folds
  to a narrow strip; on the phone it is a sheet with a peek.
  Date navigation (the arrows, the period title), the views (Planning, Maand, Week, 3 dagen,
  Dag; on a phone the floating toolbar) and the calendar's filter belong to the calendar's own toolbar; search stays in
  the top bar.
  **Taken, Routines and Tijd** each fill the window with one list. **No quick filters** (Wim,
  2026-12-17): the list's filter button sits in the top bar on the phone and at the end of the
  place's own toolbar row on PC and web, as the calendar's (a dot while the list differs from its
  default); grouping and the list's period live in that filter. The summary is the list's first row,
  scrolls away with it and folds. **The summary is separate from the list's filter** (Wim,
  2026-12-17): the list's filter filters only the list. The summary only shows (its parts are not
  buttons) and has a filter of its own behind the tweak button on its card ("Overzicht filteren"):
  its period (Vorige maand, Vorige week, Vandaag, Deze week, Deze maand, Volgende week, Alle; this
  week by default, shown as text on the card, "Deze week · 14–20 dec"), Taken's date (Deadline |
  Planning), the projects (Routines: categories) it counts and, on Taken and Tijd, the same property
  filters as the list. Herstellen (Wim, 2026-12-18: not Wissen) goes back to Deze week and everything; the tweak button never shows a dot (Wim, 2026-12-18: the card already shows the period).
  Kept on this device only (`tasksStats` / `routinesStats` / `timeStats` beside the period; never
  part of a list default). The summary's period also sets what Tijd's weekly goals measure. The list
  shows everything unless its own period (in its filter, with Aangepast and Taken's Achterstallig
  and Zonder datum) limits it; Routines' list has no period. **Te laat is never hidden**: an open task with a deadline
  before today passes every date filter. A device from before keeps the period it had for the
  summary, and its lists show everything again. **Tijd on Alle loads only what it needs** (Wim,
  2026-12-16): this month and the three before it (plus the summary's period and the one before
  it), with **Oudere registraties laden** at the end of the list for three months more each time;
  Toggl Track answers no more than three months back anyway, so only Notion is asked again.
  **One card** for tasks and routines: the tick circle first; a tap opens the item, dragging onto an
  hour plans there. While something is dragged from the phone's sheet the sheet folds shut and **the
  cancel area is the folded sheet itself** (Wim, 2026-12-15), not the top bar; drags that start in
  the calendar keep the top bar's area.
- **Weekdoel** (Wim, 2026-12-15): a project that tracks time can have a goal in hours per week
  (`weekGoal` on the project, synced; empty or 0 = none), set on the project's Tijdregistratie page.
  Rules, the same on every platform (Windows `lib/weekGoal.js`, Android `WeekGoal`):
  *tracked* = the project's entries of the week, with the running timer up to now;
  *te presteren* = goal − tracked; *ingepland* = the project's time slots from now to the end of
  the week (of a slot that is running only the rest; all-day slots don't count);
  *in te plannen* = te presteren − ingepland. Never below zero; past the goal it reads "Doel
  gehaald" with the extra time. It shows where the period is a week (Deze week, Vorige week, Volgende week; slots count
  from now, so a week that is over has none left and next week counts whole; while the week's
  slots are not loaded only "te presteren" shows): one line in
  Tijd's summary for all projects with a goal (only with more than one goal), and per project "6 u 30 van 20 u", a bar (solid =
  tracked, striped = planned, empty = still to plan) and the two figures, in the full list's
  project heading and on the short list's project card. Time slots themselves stay the calendar's:
  Tijd only reads how much is planned. The Tijd widget shows the week's total against the goal.
  The watch has no goal (a light version).
- **Weekly goal in the new time slot form** (Wim, 2026-12-15): for a project with a weekly goal the
  form "Nieuw tijdslot" shows, under the times, "Weekdoel: daarna nog 2 u 30 in te plannen" or
  "Weekdoel: daarmee alles ingepland": what is left to plan in the slot's week once this slot is
  saved. Not for a whole day, a slot that is already over, a week that isn't loaded, or an existing
  slot. Logic: `goalAfterSlot` in `windows/src/lib/weekGoal.js`, Android `WeekGoal.afterSlot`.
- **What "+" makes** (Wim, 2026-12-15): every new item that can stand in the calendar: Afspraak,
  Tijdslot, Taak, Timer, Routine. The plan button and dragging give something that already exists
  (a task, a routine, a project's time) a place in the calendar.
- **Routines** (Wim, 2026-12-13/14; mockups and review in project files `routines/`). Things done
  again and again (medication, vitamins, plants, a backup), never shown among tasks. Stored only in
  the person's own Notion, in two databases Planner makes under Instellingen › Routines (the
  `routines` setting): the routines (properties `Naam` title, `Icoon` (a key of the icon set), `Tijden` text "08:00, 20:00",
  `Herhalen` select Elke dag / Bepaalde dagen / Om de X dagen / X keer per periode, `Dagen`
  multi-select Ma…Zo, `Om de` number, `Vanaf` date, `Aantal` number, `Periode` select Dag / Week /
  Maand, `Altijd inplannen`, `Herinneren`, `Blijven herinneren`, `Gepauzeerd` checkboxes) and the
  log (`Naam` title, `Routine` relation, `Moment` date with time when the moment has one, `Status`
  select Gedaan / Ingepland / Overgeslagen, `Aantal` number). Both may also have the optional
  rich-text column `Health Connect` (see "Automatisch afvinken" below); it is never required. These
  are the Dutch names; every app language has its own (Wim, 2026-12-14; `lib/routineNames.js`,
  Android `RoutineNames.kt`, the same table, a test compares them). "Databases aanmaken in Notion"
  (the main way, Wim 2026-12-14) makes both under a page the connection can see, named in the app's
  language, after a question naming that page. "Bestaande database koppelen" is only for recovery
  (pointing the app at its databases again after something broke). A database is read
  and written in the language its columns are in (the language with the most of its columns; Dutch
  on a tie), so one made in Dutch keeps working in an English app; option and day names are read in
  any language. A linked database that lacks a column is refused (not linked) with the missing names, in its
  own language. Notion's API can't rename options, so existing databases are never translated.
  One log page per moment done, skipped or planned; a "X keer per …" routine keeps one log page per
  day with `Aantal` (each +1 adds one). A +1, also from the widget, the watch, a reminder or the MCP
  server, is for the moment planned today (the one the panel was opened from, else the first; per dag
  only one whose time has come): per week or month that moment's own page is Gedaan, at its time; per
  dag the day gets one more and the planned moment goes (audit 2026-12-23, round 9). A log page's creation time (Notion's created_time) is when
  the moment was ticked off: a routine's history shows "Gedaan om 07:32" (Wim, 2026-12-18; only on
  the moment's own day, not for count routines or Health Connect ticks), and the MCP server's
  routine_history gives it as `checked_off_at`. **A status per occurrence** (Wim, 2026-12-29: a recurring
  thing has no single status): the history lists the last 8 past occurrences, missed ones too, each with a
  status menu (Gedaan, Overgeslagen, Gemist), saved at once with Ongedaan maken. Gemist means there is
  no log page: choosing it deletes the page, undo brings the same one back. A counted routine's
  history has a line per day with its count and a delete button instead, so there is no −1 button. What Health
  Connect ticked off can't be changed. A supply gets today's dose back. The Google event of a planned moment stays. Missed moments are never stored: a moment is missed on a
  past day, or 60 minutes after its time, or once the next moment of the day has come. One planned for a whole day has no
  time: it is missed only after that day.
  The Routines tab: **Vandaag** (today's routines with fixed moments, by first time; each moment a
  small label with its state; **Gedaan** and **Overslaan** act on the moment whose time has come or
  comes within the hour, else on the last one missed (08:00 ticked at 09:10 is 08:00, not 20:00),
  else on the next one; audit 2026-12-23, round 2), **Per
  dag**, **Deze week**, **Deze maand** (the counted routines with a bar and "1 van 3", and +1; the
  week starts on `weekStart`) and **Gepauzeerd** (Hervatten). Gedaan, +1 and Overslaan never ask:
  a toast with Ongedaan maken. A routine's panel shows the streak (due days, or periods, fully
  done in a row; today counts once done and never breaks it, also not with a moment that is late; skipped days
  neither break nor add, and a skipped moment leaves the day to its other moments),
  the share done in the last 30 days (today left out), a 4-week grid under the letters of its days (an amount per day or a few of the
  day's moments: half filled) and the past occurrences. All of them judge each day by the schedule the
  routine had then (Wim, 2026-12-29): a pause neither breaks nor adds, and another time, day or
  amount only counts from the day it was changed. That day counts by the old schedule when that one was
  finished; on the day of a pause or its end nothing is missed; a week or month that is over counts with the lowest
  amount it had. A routine that was counted another way before (moments, now times per week) is judged
  by today's way. The schedules before are kept in Notion in the optional text column
  **Eerdere schema's** (in the database's language, added at the first change; a line per schedule,
  "< 2026-12-29: daily 08:00 20:00 paused" is what held on every day before that one, 400 days
  back). On the day of a change the lighter of the two schedules counts: nothing is missed on the day a pause
  ends, a number goes up or a day is added. Without that column, or changed in Notion itself or by an older app: today's schedule counts for
  every day, and a paused routine up to its last entry. The panel has
  Pauzeren / Hervatten (Pauzeren keeps the history). Its fields are not on that screen (Wim,
  2026-12-14: "the main screen is only planning and history"): **Bewerken** (the pencil in the
  phone's top bar, a button in the PC/web panel) opens them on a page of their own with Opslaan,
  and Verwijderen there asks first (red) and archives the routine and every log page. Unlike a
  task, whose panel is its form, a routine's panel is for planning it. A routine can be planned
  any number of times: every drag onto the calendar adds a moment, and the Planning card lists
  every moment planned from today, each with its own day and time, no bin or cross beside it (Wim,
  2026-12-16): Wissen in its picker takes the moment away (with several its row goes, the only one
  becomes Niet ingepland), and **Moment toevoegen** for one more (Wim, 2026-12-14: "I can't
  schedule more than one entry"; Opslaan moves, removes and adds them, `planChanges`). "+" offers Routine as a fifth kind, also at a time picked in the calendar or on the
  all-day row (Wim, 2026-12-14): the new routine is then planned there once made; on the Routines
  tab "+" opens on it. The PC and website show it as a fifth tab in Nieuw. Rules: Windows/web
  `lib/routines.js`, Android `Routines.kt`, with the same cases tested in both.
  **Categories and filter** (Wim, 2026-12-14: "categories, and filters like tasks"): a routine
  has an optional **Categorie** (pick one in use, none, or type a new one; a Notion select column
  `Categorie` in the app's language, added to the database the first time a category is set). The
  Routines tab has a filter button like Taken's (a dot while it leaves something out), kept on
  this device: **Groeperen** Periode (the sections above) or Categorie (one section per
  category in the user's order, then Geen categorie, then Gepauzeerd), **Niet ingepland / Alle** and **Periode** (the
  same as the tab's buttons, see "Two rows of buttons on every tab"),
  **Gepauzeerde routines tonen**, and a
  checkbox per category with **Geen categorie** last; Wissen puts the filters back, the grouping
  stays. As Taken's filter does for the tasks, it also filters the Routines side list beside the
  calendar (with its own filter button); nothing left: "Geen routines met deze filters." with
  Filters wissen. The Routines widget has its own categories instead (as a Taken widget's own
  projects), so do Planning, Agenda en taken, Dag and Week for their planned routines, and the
  watch's Filter has a Routinecategorieën group.
  **Order** (Wim, 2026-12-14; arrows instead of order pages 2026-12-16, every platform): under
  Instellingen › a project › Routines, after the databases, the categories (Geen categorie always
  last, not in the list) and then the routines, paused ones included, each row with up/down
  arrows. The order is synced (`routineOrder`, `routineCatOrder`; a project's rows keep their places
  among other projects'); routines and categories not in it follow by name. It is the order
  everywhere routines are listed: the Routines list (Vandaag stays in time order, routines at the
  same time follow the order), the drawer, the widget, the watch, the filter and notification
  switches, the category choice in the form and Claude's `list_routines`.
  **Summary** (Wim, 2026-12-14; always shown since 2026-12-16, the `showStats` switch is gone): the
  first row of the Routines, Taken and Tijd lists (it scrolls along and folds), sums up the tab's period with its project or category filters, not the scope (Niet ingepland / Niet gefactureerd narrow only the list; Wim, 2026-12-15). One
  design for all three: a calendar icon and the period's name and days ("Deze week · 14–20 dec", as Intl formatRange writes them; a read-out, not a control), a big number with a small unit, a line of detail (its red part for what went
  wrong), the comparison with the same point of the period before ("↑ 3 meer dan vorige week";
  none for Alle and Volgende week), one bar split per project or category with the legend as a list
  (dot, name, value on the right; more than five parts fold the smallest into a grey **Overig**),
  and a bottom line. It stays when the period is empty (zero). **Tijd**: the time of the list
  ("12 u 30", the app's own duration format everywhere), bar per project, "a gefactureerd · b nog
  niet" when a project has an invoiced status, with either scope. **Taken**: the open tasks of
  the list ("8 open"), "x van y afgerond" for a period with bounds (the period's done tasks pass the
  same date filter; a ClickUp or Google task counts on the day it was done, whatever its dates, a Notion one at its
  deadline or planning, without one at its last edit), "n te laat" in red (a deadline before today), bar per
  project, "a ingepland · b nog niet". **Routines**: the share of the period's past moments done
  ("87 %"; skipped ones and the ones still ahead today left out; paused routines don't count, and each day by the schedule it had then; a
  count routine counts per finished period; Alle starts at the first logged day), "a van b
  momenten", "n gemist" in red, bar per category in its colour (primary without one) with "a van b"
  per category, and a red line naming the routines running low on supply. A part's tap shows only
  that project or category; a second tap shows all again. The Routines list beside the calendar
  has no buttons (as Taken's there): the tab's scope applies to it.
  **Voorraad** (Wim, 2026-12-14, every platform): a routine can keep a supply (edit page, switch
  **Voorraad bijhouden**): how much is left and its unit ("pil(len)"), what one tick-off uses
  (**Per keer**, decimals allowed: 1,5), a **Verpakking** and **Waarschuwen**: never, at an amount
  left, or a number of days before it runs out (days from the schedule). Gedaan and +1 (also from a
  notification, the watch, the widget and Health Connect) take Per keer off for each count;
  Ongedaan maken, Overslaan and undoing give it back; a log entry of a day before today never
  changes it. The routine's page shows what is left, "± N dagen" and **Aangevuld (+pack)** (adds
  one pack, toast with Ongedaan maken) and **Ander aantal** (a number of its own, decimals allowed,
Wim 2026-12-14); a low supply shows "Bijna op: nog N" in red under the
  routine on the Routines tab, and reminds once a day (at its first time, else 10:00; also without
  Herinneren; phone and watch, PC/web per the notification rules), with no buttons. Stored in six
  optional number/text columns of the routines database in its own language (Voorraad, Eenheid,
  Per keer, Verpakking, Waarschuwen bij, Waarschuwen dagen), added the first time a routine gets a
  supply.
  **In the calendar** only planned moments show (no counter or row of everything due): a log page
  in state Ingepland (from before 2026-12-14), a Google Calendar event of a routine, and every
  moment of an "Altijd inplannen" routine. They look exactly like planned tasks (Wim, 2026-12-14:
  "just make it look like scheduled tasks"): a task's block with the category's colour (as a task
  takes its project's; neutral without one) and the routine's icon in place of the task icon. A
  moment planned in Google Calendar is as long as its event in Dag, 3 dagen and Week (Wim,
  2026-12-16: "Fitness" 10:00–11:30 showed as a thin bar), with the time range when it fits; its end
  is dragged as an event's (PC/web: the bottom edge; phone: hold, then the handle), and a dragged
  moment keeps its length (one from the list lands as long as it plans). A moment without an event
  (an old page Ingepland, "Altijd inplannen" without a calendar) is one line with name and time,
  as a task without an end; without a time it is in the all-day row (and in the month and the Planning
  list as a planned task is). A routine's **icon takes its category's colour** everywhere
  (Routines, the drawer, calendar, widgets, watch; Wim, 2026-12-14; since 2026-12-16 inside the tick circle, in its project's colour when its routine databases belong to a project); a symbol beside the name says done (check) or skipped (cross);
  a missed one has no symbol (Wim, 2026-12-14: no "!", also not in the widget, on the watch or in
  the 4-week grid, where a missed day has the error fill and border). In the calendar a missed moment
  is no overdue item: it is never drawn in the overdue colour (Wim, 2026-12-20), and looks like any other moment
  (Wim, 2026-12-29); done and skipped ones are lighter. A planned page on a past day is missed. Planning: the drawer lists the active routines with the tasks (see "Four places");
  a routine dragged from there onto the grid is planned at that time (a new event, see below), onto a day (the all-day row, a month day, a Planning day) for that day without a
  time (a moment moved to another Planning day keeps its time). A moment in the calendar drags to another time or day, and back onto the Routines side to
  leave the calendar. **Routines work as tasks** (Wim, 2026-12-14): a click or tap on a routine,
  anywhere (calendar moment, side list, Routines tab, widget, watch), opens its details, never a
  menu or a planning sheet; on the PC and the website a right-click opens its menu ("Block menu"), as on a task. A routine's details start
  in the task panel's order (Wim, 2026-12-14: "experience should be exactly the same"): the
  name and category, the **next occurrence** (Volgende herhaling: "Vandaag · 20:00") with **Gedaan** and
  **Overslaan**, or the one it was opened from in the calendar (Deze herhaling; once ticked its status as a
  menu), a counted routine its day, week or month with "2 van 6" and +1, all saved at once with Ongedaan
  maken (Wim, 2026-12-29; the next one is the first still to do, a missed one of today is in the history), the **Planning** card as a task's
  (day, time, duration, one block per planned moment, no Bezet/Vrij; opened from a calendar moment
  that moment comes first, clearing a day or removing a block takes it out of the calendar as for
  a task, so there is no Uit de kalender button),
  then the history, then Voorraad. The day and time are saved with Opslaan. Every task card and routine card next to the
  calendar has a **calendar button** (Inplannen): it opens the details at the Planning card with
  an empty block for one more moment (the phone opens its day and time picker at once). Empty, loading and failed states of the Routines
  side use the app's empty state (icon, text, button). Each change shows a toast with
  Ongedaan maken. A per-day count routine ticked in the calendar adds one to its day and its
  planned page goes.
  **Planning is a Google Calendar event** (Wim, 2026-12-14, reversing "never in Google Calendar"):
  planning a routine (drag, the Planning card, "+" Nieuw at a picked time, the MCP server) creates
  an event in its project's Projecttijd calendar when its category is in a project (2026-12-15),
  else in its category's calendar (`routines.cats`, falling back to the `""` defaults), busy
  or free as the project or category says (set in Settings, not in the routine's form, Wim
  2026-12-16; a moment that already has an event keeps its own; nothing is stored per routine), coloured with the nearest Google event colour to the category's colour, without
  reminders (Planner reminds itself). Its length is the routine's own **Duur** (an optional Notion
  number column in the app's language, added on first need), else the category's, else 15
  minutes. The event carries the routine's id in its private extended properties
  (`plannerRoutine`), so every app finds it again; moving it moves the event, clearing it deletes
  the event. Without a calendar for the category, planning says so and opens nothing in Google.
  **Altijd inplannen** puts the fixed-time moments in as a recurring Google series per time
  (`plannerRoutineAt` HH:MM, ids `rt<routine><HHMM>`), rewritten when the times or days change
  and removed when the routine pauses, stops always-planning or is deleted. What already passed stays in
  the calendar (2026-12-22): before a series is rewritten or removed, its past is written as events of
  its own; only deleting the routine takes its past along. A series its routine no longer wants (the delete failed, or Planner closed
  before it) goes at a later load, when Planner made it, under an account signed in here, and nobody changed it for ten
  minutes. Another Projecttijd calendar or busy/free takes the project's series along. A series that is only not among
  the loaded events is left as it is; a missing or deleted one is written. Ticking a planned
  moment off writes the log page (Gedaan / Overgeslagen) and keeps the event. Log pages Ingepland
  from before become events (2026-12-15): once the routines and the calendar are loaded, each such
  page gets an event in its category's calendar (none when an event already holds that moment) and
  the page goes; a category without a calendar keeps its pages until it gets one (Windows/web
  `migratePlannedRoutines`, Android `RoutineStore.migratePlanned`, both from `legacyPlanned`). Widgets, the watch and the MCP server read the same
  events.
  **Reminders** (Wim, 2026-12-13/14): a routine with Herinneren reminds at each of its times
  that is still open or planned (and at a moment planned at another time or day), with Blijven
  herinneren again every 30 minutes for the rest of the day (Wim, 2026-12-14; until midnight, or
  until the routine's next open moment that day takes over), until it is done or skipped; also
  once the moment counts as missed an hour after its time (2026-12-19: the repeats used to stop
  there as soon as the reminders were planned again). Each
  new reminder takes the place of the earlier notification of the same moment (phone, watch,
  Windows and website), so only the newest shows; a combined one goes only when the new one covers
  all its routines (Wim, 2026-12-14). On the phone
  the notification (own channel "Routines" with the Repeat icon, in the tasks bundle) has **Gedaan**, **Later** (30 minutes, as a task's snooze)
  and **Overslaan**, without a question first; a tap opens the routine, as a task's reminder opens
  the task. The watch shows the
  same reminder from the phone's list, with the same buttons. Windows and
  the website show it as their usual notification ("Routine om 08:00"; no buttons, as for the
  other kinds there). A "X keer per …" routine (Wim, 2026-12-14) reminds once, only when it is behind: on the last day of its period (every day for "per dag", the week's last day by the first-day-of-week setting, the month's last day) at "Herinneren om" (default 20:00, kept as its only time in Tijden), saying "Nog 3 te gaan", with +1 and Later on the phone. Rules: `routineReminders` in
  `lib/routines.js`, `Routines.reminders` in Android, tested alike.
  **Automatisch afvinken** (Wim, 2026-12-14; mockups `routines/24-health-connect-telefoon.png`,
  `25-health-connect-pc.png`): a routine can be linked to Android Health Connect in its form
  (switch **Via Health Connect**, **Wat telt**: Trainingen / Stappen / Water / Mindfulness /
  Slaap). Trainingen: training types as chips (none: every training counts; **+ Soort** opens a
  searchable, grouped list of 61 types) and **Minstens** (elke duur, 10 to 90 minutes, default 20);
  Mindfulness and Slaap: **Minstens**; Water: **Elke** "250 ml telt als 1"; Stappen: **Gedaan
  vanaf** "10.000 stappen op een dag". The link is stored as text in the routine's optional
  Notion column `Health Connect` (rich text, "exercise types=running,biking min=20", "steps
  goal=10000", "water ml=250", "mindfulness min=10", "sleep min=420"; added to the database the
  first time a routine is linked), so the PC and the website set it too; only the Android app reads
  Health Connect. It reads when Planner opens or comes back to the front, after routines load, after
  a linked routine is saved, and with the background refresh (about every 15 minutes, only with
  Health Connect's permission to read in the background). It looks at yesterday and today, but never
  before the phone first saw the link. Each training or session long enough counts once per routine (one that two apps logged at nearly the same times is one)
  on the day it started (sleep on the day you woke up), steps once per day when the goal is reached,
  water once per full amount: a "X keer per …" routine gets +1 per unit on that day's log page, a
  fixed-moment routine gets the day's first open moment Gedaan (nothing when every moment is done or
  skipped). The log page keeps the Health Connect record ids in its optional `Health Connect`
  column (newest within Notion's limit) and is named after what counted ("Hardlopen, 32 min",
  "10.412 stappen"). What counted is remembered on the phone for 7 days and by the ids on the log
  page, so a tick undone in Planner or a session deleted in Health Connect never counts again. Each
  automatic tick shows a toast "Sporten +1: Hardlopen, 32 min" with Ongedaan maken; a heart marks
  automatic ticks on the Routines tab and in a routine's history (**Health Connect · …**, on
  every platform; a tick of your own has no such line, Wim 2026-12-18). Permissions are asked only for the kind a routine is linked to,
  when it is linked. Instellingen › Routines › **Health Connect** (phone only): connected or not,
  **Wat Planner mag lezen** per kind and **Op de achtergrond**, **Rechten in Health Connect** and
  **Loskoppelen** (gives every permission back). Without Health Connect the switch is
  off with "Health Connect staat niet op deze telefoon". **History** (Wim, 2026-12-14): when a
  routine is linked (or saved with a new link), Planner also reads the days before yesterday once,
  up to 120 days back with Health Connect's "Eerdere gegevens" permission, else the 30 days Health
  Connect allows; **Geschiedenis ophalen** on the Health Connect page reads them again for every
  linked routine. Past days never change Voorraad. Rules: `lib/health.js`, Android
  `HealthLinks.kt`, tested alike; reading `health/HealthConnect.kt`, ticking `health/HealthSync.kt`.
- **Plan by dragging** a task onto the calendar (creates the planning), into a slot (adds to it),
  onto any other timed event (links it to that event through the `planning` document, as a meeting;
  Wim, 2026-12-02: not only meetings and slots), onto the all-day row (planned
  for that whole day; also with the hours scrolled down, the hidden hours never take it), onto Taken (unplans), reorder inside a slot with an insertion line.
  Held near the top or bottom of the hours (Dag, 3 dagen, Week) for a moment (passing through on the
  way to the all-day row doesn't count), they scroll on, faster the closer to the edge, so an hour off screen can be reached; on a phone the bottom edge lies where the folded
  list starts (2026-12-19, every platform; `EdgeScroll.kt`, `lib/edgeScroll.js`). What lies under a
  finger or pointer held still is asked again as the hours or the Planning list scroll under it.
  On the website a finger drags too: once the hold lifted the item, the page and the list under it
  no longer scroll with the finger (which cancelled the drag before, 2026-12-19).
  **Planning** (the list view) drags the same way on every platform (Wim, 2026-12-14): tasks,
  routine moments and events you may move are picked up there too and go onto a day of the list,
  a slot or meeting card (at the row under the pointer; its own tasks drag out of it), Taken or the
  Routines side. Planning has no hours, so an item planned at a time keeps that time of day on the
  day it is dropped on (a task its length, or no end), and one without a time gets the whole day;
  an all-day event moves as many days as the pointer did. Held near the top or bottom of the list,
  it scrolls on. Android:
  long-press lifts; while something is dragged a "Laat hier los om te annuleren" bar covers the top
  bar, and letting go there puts everything back (Windows/web: Escape). Only one drag runs at a
  time, so a lifted task inside an event never leaves a stuck box behind.
  The tasks drawn inside a slot or meeting can be dragged too (Wim, 2026-11-29): onto an empty spot
  in the grid (or the all-day row) = planned there on their own and out of the slot / meeting
  link; onto another slot or meeting = out of the old one, into the new one (slot: at the
  insertion line); inside their own slot or meeting = reorder (slot: the description order;
  meeting: the links' order numbers `o`, section 4); the event panel lists a slot's and a
  meeting's tasks the same way, with Omhoog / Omlaag as the keyboard way to reorder. The insertion
  index counts the rows as drawn, the dragged one included. A slot only takes or lets go of tasks
  when its calendar is writable; a meeting always can, because its links live in the `planning`
  document and the meeting is never written. Planning a task at a time of its own (a drop on the
  grid, or the task's Wanneer fields) always takes it out of its slot and meeting; undo puts it
  back. Windows/web: a task in a slot or meeting also moves up/down with Alt+↑ / Alt+↓.
  **Drop targets** (Wim, 2026-11-29): while a task is dragged, every slot and meeting that takes it
  gets a primary-colour outline, and the one it would land in a thicker outline with a light fill
  and the insertion line. A finger (or pointer) up to 12 dp outside a slot or meeting still lands
  in it, so a short meeting is easy to hit; side-by-side events count by the one under it.
  **Drops follow the pointer** (Wim, 2026-12-03): a drop lands where the pointer or finger is,
  snapped to 15 minutes, keeping the spot where a block was picked up. A block always stays inside
  the day: dropped near the end of the day it starts at 24:00 minus its own length at the latest
  (two hours dropped at 23:30 start at 22:00), never before 00:00. Nothing moves the grid while
  a drag runs: the all-day row is always there (low when empty) and is the only whole-day drop
  target; a day's header takes no drop (Wim, 2026-12-03).
  **Snapping into a time slot** (Wim, 2026-12-03): a task dropped onto, or right against, a planned
  task of the same project on the same day becomes a time slot of that project with it, in the
  project's time slot calendar; dropped on or against a slot of its project it joins that slot. The preview shows
  this in the project colour ("Samen in een tijdslot"). A new slot starts at the earliest task and
  lasts as long as its tasks together. After that only you change its length (Wim, 2026-12-08): a
  task joining or leaving a slot never makes it longer or shorter ("Lengte aanpassen aan de taken"
  in the block menu fits it to its tasks). With one open task left (and no text of your own in the event) the slot turns back into that planned
  task, for its own length (unknown: the slot's). However a task joins a slot (dropped on it, its
  "Taak toevoegen" row, the new slot form), it is planned in it, so Taken's Niet ingepland no longer
  lists it (Wim, 2026-12-11: the PC planned only a task moved within its slot): at its own time when
  that lies inside the slot, else at the slot's times (Wim, 2026-12-19, "Tasks in a slot" above). So a short slot still shows all its tasks (both
  apps, same rule: `chipLayout` / `ChipLayout`): with room for every task, one task per line; with more tasks than lines,
  they share the lines side by side, equally wide (the first lines take one more, a chip sharing
  its line drops its handle to keep its title); with no line under the title, they share the
  title's line. A task dropped there lands where the chips are drawn. Tasks of different projects never merge into a new
  slot, but any task joins an existing slot when dropped on it, whatever its project, as on any
  event (Wim, 2026-12-20). The slot's task picker and a task's Tijdslot menu list the project's own
  tasks and slots; other projects' tasks and coming slots appear only when you type in the search
  (labelled "Project · date, time"). The slot's
  Google event gets the nearest of Google's 11 event colours to the project colour. Undo puts
  everything back, merges included.
  **Event project and colour** (Wim, 2026-12-06, both apps): an appointment's panel has a
  Project row (Geen or a Planner project) and a Kleur row (Google's 11 event colours, or "Kleur van
  het project" / "Kleur van de agenda" for none of its own). Both are kept on the Google event, so
  every device and Google Calendar see them: the project as
  `extendedProperties.private.plannerProject` (the project's id, `""` = none) and the colour as
  `colorId`. With a project and no colour of its own Planner writes the event colour nearest to the
  project's and notes it in `extendedProperties.private.plannerAutoColor`; that colour still counts
  as the project's (also once the project's colour changes, until the event is saved again), and a
  colour picked later in Google Calendar counts as the event's own. Which colour shows: the event's
  own colour, else its project's, else its calendar's (Planner's calendar colour or Google's). A
  slot keeps its project's colour. The linked-task picker of an event or slot with a project lists
  only that project's tasks. The linked-task pickers (event, slot, timer) list only open tasks: a
  completed task is never offered, but one that is already linked stays in the linked list
  (Wim, 2026-12-06; `linkPickable`/`timerLinkable`, Android `NewKinds`). Only the changed fields are written (a patch merges extended
  properties key by key).
  **Timer from an event** (Wim, 2026-12-10, every platform): an appointment, meeting or time slot
  that belongs to a project whose time is tracked (Notion time database or Toggl Track) has
  "Timer starten" (▶): in the side panel's actions (PC/web) and the event screen's top bar
  (Android). It opens the new-timer form filled in, as a task's "Timer starten" does. The project:
  a slot's own, else the event's Project row, else the project of its first open linked task that
  tracks time. The linked task: the first open Notion task of that project among the slot's tasks
  (in their order) or the event's linked tasks. The description: the event's title; for a slot
  (named after its project) the linked task's title, empty without one. Out of office and a
  working location never get it. The watch's appointment screen (Starten) and the phone's event
  reminder (Timer starten) start that same timer at once when the project has a Notion time
  database; a Toggl project, a required description or task the form would ask for: "open it on
  the phone". Rules in `lib/eventTimer.js` and Android `EventTimer`.
  **Project and colour on invitations** (Wim, 2026-12-07, both apps): the Project and Kleur rows can
  be set on every event in a calendar you can write, also on a meeting someone else organised
  (the other fields stay read-only there). Both live on your own copy of the event (a private
  extended property and `colorId`), so the organizer and the other guests never see the change.
  A change of only the project or colour never asks whether to tell the guests, and on an
  invitation that repeats the scope question offers only "Deze afspraak" and "Alle afspraken" (splitting the series
  would make a new event of your own).
  **Meeting notes** (Wim, 2026-12-10, every app): a project can name a Notion database for its
  meeting notes (`notes`, section 3; Instellingen → project → Vergaderverslagen, or Kalender → Vergaderverslagen; the date and
  attendees fields are guessed and can be changed). An event of that project (not a slot, out of
  office or working location; in a calendar you can write, also an invitation) shows a **Verslag**
  section: **Verslag koppelen** lists the database's notes (the event's day first, then the
  nearest days, with a search field) and **Nieuw verslag** makes a page with the event's title, its
  date (date only for an all-day event, else start and end) and, in the attendees field, the guests
  whose address is a person of the Notion workspace; the page's body links the event in Google
  Calendar and lists the guests. A linked note shows its title (opens it in Notion) and a remove
  button. The link is kept on your own copy of the Google event as
  `extendedProperties.private.plannerNote` (the page id, `""` = none) and `plannerNoteTitle` (its
  title when linked), so guests never see it, no one is told, every device reads the same link and
  nothing is written into the note. Linking, unlinking and a new note each confirm with
  "Ongedaan maken" (undo of a new note archives it and puts the old link back). Windows/web
  `lib/meetingNotes.js`, Android `MeetingNotes`.
  **What is a slot** (2026-12-08): a timed event without guests, not a status event, in a
  calendar that is some project's time slot calendar, whose description has the
  `Tijdslot van de Planner` line or whose title is the name of a project keeping its slots in that
  calendar. Other events in such a calendar stay ordinary events. Windows/web `isSlot`
  (`lib/planning.js`), Android `Slots.isSlot`.
  **Slot description** (synced, every app reads it): `Tijdslot van de Planner`, `Project: <name>`,
  an empty line, `Taken:`, then per task `N. <title>` with its own length as ` (45 min)` when known
  (2026-12-03; older apps read the line without it) and the task's link on the next line. A task
  without a length counts for an equal share of the slot. The `Project:` line is left out when
  there is no project name and the `Taken:` line when there are no tasks (2026-12-03, both apps
  write it the same). Reading: a Notion link may be on `notion.so`, `notion.site` or `notion.com`,
  its page id with or without dashes; a ClickUp link `app.clickup.com/t/[<team>/]<id>` may hold a
  custom task id such as `DEV-123`; a Google Tasks link is `tasks.google.com/task/<id>`. Google's own link holds a web id whose base64 is the task's API id (`Xk7_qR2mVb9cT4Lw` → `WGs3X3FSMm1WYjljVDRMdw`); every app reads it as that API id, and a link that already holds the API id (Planner's fallback link) stays as it is. Read as written, an open Google task in a slot counted as completed (2026-12-20).
  **Block menu** (Wim, 2026-12-03; reworked 2026-12-17): right-click, the menu key or Shift+F10 on
  a block (PC/web); a long-press let go without moving (Android; long-press and move still drags).
  On a slot it holds "Opsplitsen in taken" (the slot goes, or stays without tasks when it holds a text of your own; its tasks follow one another from its
  start, each for its own length) and "Lengte aanpassen aan de taken" (its length becomes its tasks'
  total); each can be undone, and both are also in the slot's own screen: "Meer acties" (⋯) in the
  side panel's footer (PC), ⋮ in the top bar (Android). "Omzetten naar projecttijd" and "Kopiëren als
  projecttijd" are gone on every platform (Wim, 2026-12-17). On the PC and the website the
  right-click menu also holds the everyday actions of what was clicked (Wim, 2026-12-17: "useful
  right-click options"): an event: Openen, Timer starten (when it can start one), Openen in Google
  Agenda, Verwijderen (writable); a task (in the calendar, the side panel and the Taken tab):
  Openen, Inplannen / Niet meer inplannen, Timer starten, Voltooien, Openen in Notion/ClickUp; a
  routine card: Openen, Gedaan, Overslaan, Inplannen; a planned routine in any calendar view (Wim,
  2026-12-24): the same for that moment, and Uit de planning halen. Rules: `lib/contextMenus.js`. Android keeps
  the long-press for dragging, so its menu holds only the slot actions. A long press on Android
  counts as let go "without moving" while the finger stays within the touch slop of where it
  pressed (a wobbling finger still opens the menu).
  **Moving events to another day** (Wim, 2026-12-14, every platform): an all-day event you may
  move (writable calendar, your own event, not a birthday) drags along the all-day row of Dag and
  Week (PC: drag; Android: long-press and drag). It moves as many days as the pointer did, so a
  trip of several days picked up on its second day lands with that day under the pointer, and it
  keeps its number of days (also over a clock change). It stays all-day: the hour grid takes no
  all-day event. A timed event dropped on the all-day row keeps its times on that day. Guests are
  asked about as for any move, and the toast offers Ongedaan maken. Rules: `lib/eventMove.js`,
  Android `EventMove.kt`, tested alike. Planning and Maand (PC, website) move them by days too, also one that runs past midnight
  and is held on its second day.
  **Changing an end by dragging** (Wim, 2026-12-03): the bottom edge of an event or slot you may
  change (writable calendar, you organise it) drags to a new end in quarter hours, at least a
  quarter after its start; it keeps its start, and guests are asked about as for a move. PC: drag
  the block's bottom edge (a small bar shows on hover); on the website by touch only after holding it as long as for moving
  the block, so a swipe scrolls. Android: a long press let go selects the
  block (outlined, with its menu) and puts a round handle on its end; drag the handle. A tap
  elsewhere, Back or a finished drag lets the block go.
- **Side panel** (Windows/web; on Windows' Mica a rounded card inside the content frame, and Taken's filter on the Kalender tab exactly on top of the tasks sidebar it belongs to, Wim 2026-12-04) or full screen (Android) for an event (Afspraak: title, time, calendar, free/busy; Tijdslot:
  project + ordered tasks; Tijd: time entry edit; Taak: the status as a button beside the project
  under the title, then the Deadline card, the Planning card, Eigenschappen (people, other props,
  relations by the related pages' titles, read-only ones with a lock), then Tijd; see "Task form
  cards" below).
- **An event's own reminders** (Wim, 2026-12-10, "zoals in Google agenda"; PC, web and phone alike;
  not on the watch). The Afspraak form (new and existing) has **Herinneringen** after Locatie:
  while the event follows its calendar, the calendar's default popup reminders with "Standaard van
  de agenda"; one row per reminder with a remove button, then "Herinnering toevoegen" (a menu of what
  isn't there yet: Bij aanvang, 5, 10, 15, 30 minuten, 1, 2 uur, 1, 2 dagen, 1 week van tevoren; for
  a whole day 1 dag, 2 dagen, 1 week van tevoren om 09:00) and "Standaard gebruiken" once the list is
  its own; "Geen herinneringen" when empty. Adding or removing one makes the list the event's own.
  Written to Google as `reminders` (`useDefault: true`, or `useDefault: false` with `overrides`
  `{method: "popup", minutes}`), so Google Calendar and every device follow it; e-mail reminders
  Google has on the event stay as they are, together at most 5 (Google's limit). In a calendar you
  can write, also on an invitation (reminders are your own; the guests are never told, as the
  project and colour), never on a time slot, out of office, focus time, a working location, a
  birthday or a phone calendar. Saved with Opslaan, with "Ongedaan maken" as every save (4.4).
  Planner's own notifications follow the new list (Meldingen, below). Rules: `lib/eventReminders.js`,
  Android `EventReminders`.
- **Choices in the task panel** (Wim, 2026-12-05, every platform): select, status, multi-select and
  people are dropdowns: the property's name above its value (the chosen values joined with ", ", or
  "Geen") with a dropdown arrow; a multi-select or people menu has a check box per option and stays
  open while they are ticked. The extra fields of time entries show a multi-select the same way.
  Filters keep their chips.
- **People's names** (Wim, 2026-12-05, every platform): a person is never shown by their id. The
  names come from the service's users (Notion's users list holds only the workspace's members), the
  names on the task's own page and those seen on other tasks of the same account (kept while the
  app runs); a person without a name is "Onbekend" (en Unknown, de Unbekannt, fr Inconnu, es
  Desconocido, it Sconosciuto). The people menu lists the people known only from pages too, so
  they stay chosen or can be taken off.
- **Verwijderen** (Wim, 2026-12-05, every platform): every task's panel has Verwijderen below its
  fields, asking first ("Taak verwijderen?" with the title). Notion: the page goes to Notion's
  trash (`PATCH /pages/{id}` with `archived: true`); ClickUp: `DELETE /task/{id}`; Google Tasks:
  delete through the Tasks API (not a task only Google's sync service shows). The task leaves the
  lists at once (back when the call fails), and its plan and meeting link leave the `planning`
  document; "Taak verwijderd" confirms it.
- **Task form cards** (Wim, 2026-12-12, every platform; mockups in the project files task-dates/):
  under the title first the **status** as a menu button (a neutral button whose dot or circle has
  the status's colour: Notion's option colour, ClickUp's status colour; never a coloured fill), then
  the project and its service icon (Wim, 2026-12-12: status before project). Then the deadline and
  the planning each in their own card under a heading: **Deadline** (the day and its time, with the
  coloured label at the end of that same row, only when late, today or tomorrow: a later deadline's
  label would repeat the date; Wim, 2026-12-12) and **Planning** (the day with start
  and end, Tijdslot, Afspraak); the rows inside are called "Dag" (en Day, de Tag, fr Jour, es Día,
  it Giorno). No help text about what happens after the planned day. A card with nothing to show or
  change is left out. Every other property goes in one card **Eigenschappen**, in the order of the
  database's first view; what Planner can't change (relations, and on PC the other read-only
  properties) carries a lock (PC: also a grey field). The heading of an item's date and time is
  never "Wanneer" (Wim: a date and time speak for themselves).
- **Task description** (Wim, 2026-12-12, every platform): a Notion task's form shows its page
  text read-only in a card **Beschrijving** with a lock, between Planning and Eigenschappen: the first
  12 lines (headings, paragraphs, lists, to-dos, quotes, callouts, code; `GET
  /blocks/{page}/children`, read when the form opens and kept nowhere), then **Verder lezen in
  Notion** when the page holds more (more lines, images, tables, child pages, nested blocks). No
  card when the page has no text. Rules: `lib/notionBlocks.js`, Android `NotionBlocks`.
- **ClickUp details** (Wim, 2026-12-12, every platform; mockup task-dates/ image 8): a ClickUp
  task's form reads `GET task/{id}` with `include_markdown_description` and `include_subtasks` when
  it opens (kept nowhere) and shows, all read-only: its **priority** beside the status (a bars icon,
  never a flag, which belongs to the deadline; Dringend, Hoog, Normaal, Laag) and its **tags** under
  it; the **start date** and **time estimate** in the Planning card; the **description** (markdown as
  plain lines, like a Notion page's text) with **Verder lezen in ClickUp**; each **checklist** in a
  card with "2 van 4"; **subtasks** and **attachments** in cards, each opening in ClickUp or the
  browser. Cards with a lock in their heading; nothing shown for what the task doesn't have. Rules:
  `lib/clickupDetails.js`, Android `ClickUpDetails`.
- **Event, slot and timer forms** (Wim, 2026-12-12, every platform; mockups task-dates/ images 6
  and 7): the task form's pattern. Under the title one state: an invitation's answer as a button
  in the look of the status button (Ja green, Nee red, Misschien yellow; choosing one asks and sends
  as before), a slot's progress "1 van 3 taken klaar", a running timer's "Loopt · 0:42:10" beside its
  project, where a running timer's main button is Stoppen (it saves itself as it is edited). The
  date and time come first, without a heading; then the cards **Agenda** (calendar, busy/free,
  project and colour) and **Details** (call, guests, place, reminders, description); the tasks of a
  slot or meeting show their deadline label.
- **Deadline labels** (Wim, 2026-12-12, every platform; `lib/deadlineLabel.js`, Android
  `DeadlineLabel`): wherever a task's deadline shows as a label (Taken's rows, the task form), it is
  coloured by the time left, in three steps only: **late** (error colours, a filled flag, "4 dagen
  te laat"; a time passed earlier today says "Vandaag, 17:00"), **today or tomorrow** (a fixed
  orange that never follows the wallpaper, a filled flag, "Vandaag, 17:00" / "Morgen") and
  **later** (neutral with an outlined flag and the date). The words always say what the colour
  says; only the label is coloured, never the card or row; a label never wraps. A finished task's
  deadline is never late or urgent. The planning beside it is a neutral tinted label with its day
  and time (error colours once it is past).
- **Deadline and planning fields** (Wim, 2026-12-04, every platform; the task's side panel or task screen; since
  2026-12-12 each in its own card, above): the deadline and the planning, the deadline working as before (with an optional time for Notion and ClickUp, Wim
  2026-12-04; Google Tasks keeps a date only). The planning is a day, a start and an optional
  end (`lib/planFields.js`, Android `data/model/PlanForm.kt`): picking a day plans the task for
  that whole day, a start makes it a moment without an end (Wim, 2026-12-04: one row high in the
  calendar, nothing stored as its end), an end makes it a timed planning (a timed one keeps its
  length when the start or the day changes), the cross after the end ("Geen einde") takes the end
  away again, the cross after the start makes it the whole day again, and the
  cross after the day (or clearing it) takes the task off the calendar. There are no quick-day
  buttons (Wim, 2026-12-05: clutter). Deadline always carries a flag icon and Planning a calendar
  with a check, in lists, task screens, the new-task form and search, on every platform (Wim,
  2026-12-05); the new-task form calls its list picker **Project**. "Tijdslot" lists the
  project's time slots that have not ended (soonest first, at most 10, and the one the task is in):
  picking one puts the task into it, "Geen" plans it on its own at the slot's start for its own
  length; while it is in a slot the start and end are not shown. A task linked to a meeting shows
  "Afspraak" with the meeting's title and a cross that unlinks it. On Android the deadline and the planning are one row each (Wim, 2026-12-05): a
  button with the day and times opens one picker with tabs for the day, Begin and Einde (the
  deadline: the day and its time), each with the date picker or time dial. On a time tab the
  button that takes the time away (Hele dag, Geen einde, Geen uur) sits on the left of the
  dialog's action row, before Annuleren and OK (on its own line with large text); the dial scrolls
  above the action row on a short screen. There are no buttons Inplannen,
  Planning opslaan or Terug naar Taken and no help texts. Every platform keeps the whole task panel
  (title, notes, status, deadline and Wanneer) as a draft and saves it with the one "Opslaan"
  (Wim, 2026-12-04: save live only where that makes sense). A date field that is typed in only
  counts once the date is complete, so a half-typed year is never saved or shown back. An end at or before the start is refused with an error under the fields.
  Without a Notion planning property only the deadline shows.
- **One "+" to make anything** (Wim, 2026-11-29: "veel manieren om exact hetzelfde te doen"; as
  Google Calendar): the round + button at the bottom right of every place is the only
  place to create: **Afspraak · Tijdslot · Taak · Timer** (Timer only when Notion is connected and
  a project has time tracking; Taak without a Notion database or ClickUp list says to add one in
  Settings). On Android "+" first asks what to make, in a list with an icon each (the + button's
  menu, its "Nieuw" sheet), then opens that kind's form. On Windows/web the "Nieuw" panel shows the
  kinds as tabs at the top and opens on Afspraak (Wim, 2026-12-11: "We used to have a tabbed
  interface for this on desktop"). On Taken "+" makes a task and on Tijd a timer straight away
  (Windows/web: the panel opens on that tab, issue #245, Wim 2026-12-10). A click or drag on the
  empty grid (Windows/web; a tap on the website on a touch screen) or a tap on a free time
  (Android) opens the same at that time (Windows/web: on Afspraak with that time filled in). On
  Windows/web a right-click on a free time, a free part of the all-day row or a day in Maand opens
  it there too (every view but Planning; Wim, 2026-12-11), and Taken and Tijd have no "+" or ▶ of
  their own in their bar: "+" opens on Taak or Timer there. A
  click or tap on an hour in the hour column opens it at that hour on the
  first day shown; one on a free part of the all-day row (or its label beside it) opens it for
  that whole day, with only Afspraak (an all-day event) and Taak (planned for that day). In
  Kalender, "+" makes the item on the day shown: today when today is in view, else the day the
  view was opened on (an Afspraak at the next hour on that day, a Taak planned for that day;
  Wim, 2026-12-09). A new all-day event starts as free (Google's "transparent"), as in Google
  Calendar, and is shown as usual; a timed one starts busy. The new-event form shows busy/free
  in both apps; until it is chosen it follows the all-day switch. Taak: title, database/list, deadline (an optional time next to it for
  Notion and ClickUp, not Google Tasks) and, for a Notion database, its other
  simple properties (status first, then the database's order: select, multi-select, checkbox,
  number, text, URL, e-mail, phone, date, relation (one of the related database's open pages);
  not the title, planning or deadline; empty ones are left
  to Notion's defaults), the same fields in the same order on every platform (Android also
  planning, after them, and the link only for a link shared to Planner, Wim 2026-12-04; each row
  led by an icon as in the event editor);
  adding closes the form and confirms it in a snackbar (Windows/web: a toast), as making an
  appointment, a time slot or a timer does (Wim, 2026-12-05); a failure shows and keeps the form.
  Afspraak and Tijdslot hold the same fields as the event's own panel on every platform (2026-12-09,
  phone and PC alike): an Afspraak also its description, a Tijdslot also its tasks ("Taken in dit
  tijdslot", picked and ordered before it is made; they join it once it exists). Timer:
  omschrijving, project (also Toggl projects), the linked task (an open Notion task of the project,
  in the default task order; its title fills an empty omschrijving; Wim, 2026-12-05), the day and its times,
  opdracht and extra fields (not for Toggl), filled with their default values; the same on every
  platform. The day and times are given the way an appointment's and a task's are (Wim,
  2026-12-06): Windows/web the appointment's Datum / Start / Einde fields, Android one row without a
  label ("zo 6 dec, 12:17–13:00", no "Wanneer") with the task planning's picker. Start shows today and the current time until changed (a
  past day starts the timer then, never later than now; a time later than now is shown and saved as
  yesterday's, also when a running timer's start is changed. Corrected, it is today's again. An end
  filled in keeps the day the form shows); Einde stays empty. Without an end the
  button is "Timer starten" and the timer runs; once an end is filled in it becomes "Opslaan" and
  the time is saved as a stopped entry (Notion: with the linked task, opdracht and extra fields,
  not rounded; Toggl: a stopped entry), confirmed in a snackbar or toast. A time range picked in
  the calendar opens the same form with its start and end filled in. A required linked task is
  checked for both. A running timer and a logged entry edit their day and times the same way
  (Android: that one row; a running timer's end is "Stoppen om", empty = now).
  A new entry without an omschrijving gets the linked task's title as its Notion page title, and
  stays empty without a task (Wim, 2026-12-06; Time Tracker's date title is no longer written, an
  old one still reads as empty).
  The only other ones are Taken's "Nieuwe taak" and Tijd's "Timer starten" buttons (Wim,
  2026-12-02), which open the same forms; there are none in the top bar; the play button on a task card or in its panel still starts a timer for that task
  (the panel's opens Timer in "+" with the task filled in). The mini-timer (no "+") keeps a "Nieuwe
  timer" button, and the tray's "Timer starten" and N open "+" with the right kind; a widget's "+" opens the choice itself (Android).
- **Pop-ups only for yes / no / OK** (Wim, 2026-11-29: "Popups enkel gebruiken voor ja/nee/ok
  dialogen, niet voor input, daarvoor gebruiken we de zijbalken"): every form opens in the side
  panel on Windows/web (new item, the stop form, Tonen, Zoeken, Settings and its Notion database
  and ClickUp pickers) and in a bottom sheet or full screen on Android (new timer, new task, the stop
  questions, people, tasks of a slot, database and ClickUp pickers, colour). Pop-ups remain for
  questions (confirmations, "Timer wisselen?", "Deze afspraak / Deze en volgende / Alle
  afspraken"), the keyboard shortcut list and the system's own
  date and time pickers. Settings is a side panel as well; every side panel has the same design
  (width, header with title and Sluiten, field spacing, actions in the footer: primary first,
  delete on the far right), and every Android bottom sheet the same layout.
  An Android bottom sheet stops under the status bar and never moves on its own once open
  (2026-12-04). The Taken sheet on Kalender is down at its peek again whenever Kalender comes back
  after another tab, Settings or Search, and when the Kalender tab is tapped on Kalender (Wim, 2026-12-04).
  Back with the Taken sheet pulled up folds it down to its peek, before any other step back (Wim, 2026-12-07).
  Windows/web (2026-12-03): a question opens in front of the side panels, never behind them.
  **Escape closes the top layer only** (`lib/layers.js`): a menu before its panel, a question
  before the panel under it, a picker before Settings; a drag in progress keeps Escape for
  itself. A side panel takes the focus when it opens and gives it back to what opened it when it
  closes; where it covers the page (under 900 px, the mini timer) it is modal and keeps Tab
  inside. The footer of every panel has one layout on one line: the primary action and the other
  buttons on the left, then the icon actions (open in the service, ⋯) and delete or discard on the
  right.
- **Forms** (2026-12-03). Windows/web: a form keeps what was typed or chosen when the data behind
  it loads again (the 60 s poll); only untouched fields follow the reload (`lib/formState.js`,
  `mergeClean`). An end that is not after the start is refused: "Het einde moet na het begin
  liggen." shows under the fields and the save button stays off. An event over more than one day
  has an "Einddatum" field. A save or stop button does nothing on a second click while the first
  is still busy. A required extra field is marked "* verplicht" and shows "Vul dit veld in." once
  it was left empty, or after a try to stop. When Notion can't be reached, the extra fields come
  from the time database's schema read last (as the Stop check does), so a required field can
  always be filled in; with no schema at all the form says "De velden van dit project konden niet
  geladen worden. Controleer je verbinding en probeer opnieuw." instead of the line about renamed
  fields (2026-12-10, both platforms). Removing a task source, removing an extra field and
  switching a project's time tracking off ask first (yes/no). The text typed in "+" stays when
  another kind is chosen. Closing a form with changes asks "Wijzigingen weggooien?" (Weggooien /
  Verder bewerken) on every platform (PC and website since 2026-12-09: the panel's cross, Escape or
  opening another panel; a save, create or delete closes without asking; `lib/leaveGuard.js`).
  Android: an open form and what was typed in it survive a rotation
  (`viewmodel/FormStore.kt`, `ui/components/Kept.kt`); messages (an error, "Ongedaan maken")
  show above the open form or sheet; "Opslaan" on a task also saves a planning, time slot or
  meeting link changed in its Wanneer card (`data/model/PlanForm.kt`); a required extra field says "(verplicht)" in its label; a guest
  is removed only with the cross on its chip; each form has one filled button.
- **Timer**: the timer bar beside "+" with running time + stop (Notion or Toggl); start from task card/panel
  play button or with "+" → Timer. A Notion time entry runs only while its status is the
  project's running value (`time.running`); an entry with another status, or none, is a stopped
  entry, also without an end (it then takes no time). The same on every platform (2026-12-03).
- **Tijd** (Wim, 2026-12-03, every platform; top row 2026-12-16): one list of the entries per day
  or per project (Op dag by default for a new device, Wim 2026-12-17; the grouping is in the
  filter), projects in the order of Settings, entries without a project
  last. Above it the place's filter button, see "Four places"; the
  summary is the list's first row; the period is kept on the device (no separate
  total any more, Wim 2026-12-14). Toggl gives at most about three months back, so Alle shows Toggl entries of the last 89
  days. Each column shows the project colour, name and
  total, and its entries (running first, then newest first) with description, a Notion or Toggl
  mark, date, start–end ("nu" while running), duration and the actions: stop when running, else ▶
  (start again), open and delete (always shown since 2026-12-16; delete asks first). Entries
  are loaded for the period (Notion: each time database by its date property, asked one day wider
  on each side because Notion compares days in its own time zone, and only the entries inside the
  period are shown; Toggl: one call per
  account, within the 5-minute limit), and what this device just changed wins over the period's
  copy. The synced `groupByProject` is no longer used (older apps keep it).
  Tijd's filter has **Groeperen** like Taken (Wim, 2026-12-07, #170; this device only, Windows/web
  `device.timeGroup`, Android `time_group`): **Project** (the columns above, the default) or
  **Datum**: the same entries and total in a block per stretch of days, from today back:
  Vandaag (a day ahead counts as today), Gisteren, Eerder deze week, Vorige week, Eerder deze
  maand, Vorige maand, Eerder (the first that fits; an entry counts on the day it starts), each
  entry with its project's colour. A tap on a block's heading folds it shut or open (a chevron;
  kept on the device, `timeCollapsed` / `time_collapsed`). Wissen keeps the grouping. Windows' mini timer
  keeps Lopende timers and Recent; on every platform a "Lopende timers" list shows on top of Tijd
  when more than one timer runs (PC and website since 2026-12-09).
- **Groepen inklappen** (Wim, 2026-12-14, phone, PC and website): every project group of Taken
  (Groeperen › Project), category group of Routines (Groeperen › Categorie, Gepauzeerd
  included) and project block of Tijd folds shut or open with a tap on its heading, a chevron at
  its end, as Tijd's blocks (#170). Since the audit of 2026-12-15 every grouping folds (Taken's deadline columns, Routines' period sections too), every heading shows its count (Tijd: its total), headings stick to the top while their group scrolls (phone), and a screen reader hears whether a group is open. The same groups beside the calendar (Taken's and Routines' side
  list or bottom sheet, the PC's Recent per project) share the choice with their tab. Kept on this
  device per list by key (`p:<project id>`, `c:<category>`, `paused`): Windows/web
  `device.tasksCollapsed`, `routinesCollapsed`, `timeCollapsed`; Android `tasks_collapsed`,
  `routines_collapsed`, `time_collapsed`. Deadline and period groups don't fold.
- **Vernieuwen** (Windows and web, top bar, as Time Tracker's refresh): takes the sign-ins from the
  server again and loads the calendar list, events, tasks, time entries, Toggl and Recent at once
  (the 60 s poll loads events, time entries and Recent only).
- **Mini-timer** (Windows only, not the website; Wim 2026-11-29, as Time Tracker's mini window): the
  same window shrinks to a small timer (340×620: refresh, back to the full window, the running timer,
  "Nieuwe timer" while none runs (it opens the new-timer form full width), Lopende timers and Recent), from the top-bar button or the tray menu. "Mini-timer altijd
  bovenop" (Settings › Windows, device-only, on by default) keeps it above other windows. The mini
  size and position are remembered on this PC. On Windows 11 (build 22621+) the window uses Mica.
- **Settings** (Instellingen, from the avatar; Wim, 2026-12-16, every platform alike): **Agenda's**
  and **Projecten** as two big tiles side by side on top (2026-12-17), each with its state;
  **Projecten** opens the projects (each a row with up/down arrows, then New project / Project
  toevoegen, which makes one and opens its page with the name selected); **Agenda's** (every calendar of every
  account on one page with arrows for the order; a calendar opens its page: colour, notifications), **Accounts** (Google, Notion, ClickUp,
  Toggl: connect / disconnect / status; then "Op dit toestel": Health Connect and phone calendars
  on the phone),
  **AI-assistenten**, **Meldingen**, **Weergave**, then **Windows** (PC app only: start-up and
  "Mini-timer altijd bovenop") and **Back-up** (export/import; its own page right after Weergave on
  every platform, Wim 2026-12-17). Weergave holds the theme, language, week start (any weekday),
  default view, hours, date and time format; no sync status line; Android 12+ also "Dynamische
  kleuren", device-only, off by default. Each row shows its current state. No order pages
  anywhere: a list with an order has up/down arrows on its rows.
  A project's page holds its colour and name and a row per part, each its own page: Projecttijd
  (the calendar for its project time, busy/free), Takenbronnen (one "Toevoegen" menu: a Notion
  database, a new Notion database from Planner's template, a ClickUp list, a Google Tasks list;
  each card starts with its Kleur, default the project's),
  Routines (built like Takenbronnen, Wim 2026-12-16: one "Toevoegen" menu with Databases aanmaken in
  Notion and Bestaande database koppelen; a card per pair of databases with its arrows and delete;
  a card per category with its arrows, Kleur (default: the project's) and
  Standaardduur; then the order of its routines, where a tap opens the routine),
  Tijdregistratie (with the weekly goal) and Vergaderverslagen; then delete. The notification
  switches per calendar, project, task source and category are on Meldingen (see Notifications,
  "Per device"). Changes are saved at once.
  A new project on the phone is still
  made in the full form with Opslaan. Forward opens a page at its top. Back (the phone's system or predictive back, Esc or the back
  arrow on PC/web) returns to the page it came from at the same scroll position, with focus on
  the row; the PC/web settings panel keeps its own back stack, not the browser history.
- **Shared calendars** (Wim, 2026-11-30; Windows, web and Android alike). Every calendar in your
  Google calendar list shows, also the ones others shared with you or you subscribed to. Its
  `accessRole` decides what Planner does with it: `owner` and `writer` are editable (events,
  dragging, slots, slot calendar and calendar sync destination); `reader` is read only;
  `freeBusyReader` is read only and its events, which come without details, are titled "Bezet".
  An event on a writable calendar that the calendar itself organizes (a colleague's calendar you
  may edit) counts as your own. In Settings › Agenda's, when there are calendars of others, the
  list is split into "Mijn agenda's" (owner) and "Gedeeld en andere"; a read-only calendar shows a
  lock (Windows/web) or "Alleen lezen" / "Alleen vrij/bezet" under its name (Android), a phone
  calendar keeps "Op deze telefoon". Adding a shared calendar is done in Google Calendar (the
  "Gedeelde agenda toevoegen" field was removed, Wim, 2026-12-03). Logic:
  `windows/src/lib/calendars.js`, `android/.../data/model/SharedCalendars.kt`.
- **All-day events** (Wim, 2026-12-29, "een all-day event moet meer op een gewoon event lijken, maar
  compacter"; Windows, web, Android, widgets and watch alike). They look like any other event, only slimmer:
  one line with the title, no icon, no "Hele dag". Holidays, birthdays, a whole day out of office and the working
  location are drawn the same way. The Compact setting, its icons at the date and its own order are gone; the
  keys `compact`, `icon`, `away`, `location` and `compactOrder` stay in the synced settings for older versions
  and are no longer read. **Order**: where days stand side by side (Maand, the all-day row of Week and 3 dagen), items on several of the days go on top and one-day items under them, so no bar leaves an empty line on its other days (Wim, 2026-12-30). Within each of the two, and everywhere else, events follow the order of the calendars (`calOrder`), within a calendar the
  longest first, then the earliest; after them open tasks brought to today, tasks planned for the day, and routines. Each item
  goes under everything already on its days, so a free line above is filled with something that belongs
  later only when that would not fit otherwise. Maand, the month dots, the widgets and the watch leave the working location out (it is on almost every day).
  Logic: `windows/src/lib/wholeDay.js`, `android/.../data/model/WholeDay.kt`.
- **An event or task with times that runs over several days** (Wim, 2026-12-29) is one slim line on each of its days in Planning,
  the widgets and the watch (which list it once, on the first day it is still on), at its place by start time. The first day
  says "vanaf 19:30", the last "tot 19:00", a day between them the dates it runs ("9 jan – 12 jan"). One shorter than a
  day (22:00–02:00) stays an ordinary item with both times on its first day. One of a day or longer is "Volgende" (widget,
  watch) only until it starts. Logic: `dayPart` in `windows/src/lib/planning.js`, `android/shared/.../watch/DayPart.kt`.
  In **Dag, 3 dagen and Week** one of 24 hours or longer is a single bar above the hours, over all its days and in the order
  of the all-day events; shorter ones past midnight stay in the hours. It stays an event with times: opening it shows them, and
  dragging the bar moves it whole days and keeps them. It can't be dropped on the hours.
  A time slot always stays in the hours, as its tasks need the room; a task linked to an event in a bar
  shows at its own time. Logic: `isLong` in `windows/src/lib/planning.js`, `WholeDay.long` on Android.
- **How many show**: the all-day row shows 6 lines, or fewer in a low window (at most two fifths of its height,
  never under 3), before it folds into "+N" (Wim, 2026-12-29). Phone and the narrow website; a wide window shows
  them all and scrolls the row past two fifths. **Where there is too little room, all-day events fold first** (Wim, 2026-12-29), one line less at a time until
  the rest fits, down to one; only then do timed events, tasks and routines. Everything shows while it fits. In **Maand**
  (every platform) "+N" counts all that is left out on that day. One-day items make room before a bar over several days, which would look wrong gone on one of its days; only where the bars alone are too many one makes room, on the full days only, so no day says "+N" while it has room (Wim, 2026-12-30; the all-day row of Week and 3 dagen too). In the **Planning** and
  **Agenda en taken** widgets, which scroll, nothing folds (Wim, 2026-12-30): all-day events stand two beside each other, as in Dag. The
  last of an odd number, one with tasks under it, one with times over several days, and all of them in a list too narrow for two titles have the whole row. The Month widget folds them; the Week widget names them last.
- **Beschikbaar has no sign in the calendar** (Wim, 2026-12-29, every platform): an event or time slot shown as free looks
  like any other; only its details say it.
- **Icons: only what must be told apart** (Wim, 2026-12-29), the same in every calendar view, the widgets, the
  watch, the PC and the website. All are filled in their colour alike, tasks and routines too (Wim, 2026-12-30: their
  outline, dashed on the PC, was too harsh). The icon alone tells them apart, so it shows in the narrowest column too: an
  appointment has none, a time slot its list icon, a task its tick, a routine its own icon. A
  meeting with guests, out of office, focus time and a working location are appointments: no icon.
  Logic: `windows/src/lib/itemKind.js`, `android/.../data/model/ItemKind.kt`.
- **Settings › Agenda's** lists every calendar under its own Google account (Wim, 2026-12-12), each row opening
  its page (colour, notifications) with its show switch after a divider, in one order with up/down arrows
  (`calOrder`; calendars not in it follow, your own before the shared ones). That order counts in lists, the filter, every
  calendar choice and for the all-day events. The phone's own calendars follow under their own heading.
- **Verjaardagen** (Google's birthdays; Wim, 2026-12-05; Windows, web and Android alike). Google
  keeps birthdays as events of type `birthday` in each account's primary calendar; they are not in
  the calendar list and the ordinary event loads leave them out. Planner adds, after every owned
  primary calendar, a calendar of its own named "Verjaardagen" (translated), id
  `<primary id>#birthdays`, colour #33B679 until changed, on until turned off, read only (whatever
  Google allows to change on a birthday, Planner shows without editing, as for any read-only
  calendar). Its events are read from the primary calendar with `eventTypes=birthday`. It is never
  a calendar sync source, slot calendar or push-channel target. Logic: `windows/src/lib/google.js`
  (`withBirthdays`), `android/.../data/api/GoogleCalendarClient.kt` (`withBirthdays`).
  **Age** (Wim, 2026-12-09): a birthday's title gets the age in that year, "Jan (42)", everywhere
  the title shows (agenda, notifications, widgets, watch). Google's birthday event has no year of
  birth, only its contact (`birthdayProperties.contact`, "people/c123", type `birthday`; an
  anniversary or a birthday without a contact gets nothing). Planner reads the year from that
  contact in Google Contacts with `people:batchGet?personFields=birthdays` (up to 200 per call,
  the account of the birthdays calendar, the contacts scope the guest suggestions already have).
  A contact without a year, or a failed read (offline, an old sign-in without contacts), shows the
  title as Google has it. Years are kept in memory and asked again after 12 hours. Logic:
  `windows/src/lib/birthdays.js`, `android/.../data/model/Birthdays.kt`.
- **Afwezig, Focustijd, Werklocatie** (Google's status events, eventType `outOfOffice`, `focusTime`,
  `workingLocation`; Wim, 2026-12-07; Windows, web and Android alike). Read from every calendar.
  Out of office for some hours is a striped block, focus time an ordinary block
  (it takes linked tasks like any timed event); a whole day out of office and a working
  location (also when it is for some hours) are among the all-day events ("All-day events", above) with the place
  as the working location's name ("Thuis", "Kantoor" or its own label, else "Elders"). Out of office and a working
  location take no tasks, are never a time slot and have no block menu; a working location gives no
  reminder. Google allows them only on the primary calendar of a work or school account, so the
  new-event form shows "Soort" (Afspraak, Afwezig, Focustijd, Werklocatie) only when the chosen
  calendar is your own primary calendar and its address does not end in gmail.com or
  googlemail.com (not for an event from a calendar file). A status event has no guests, place or
  Tonen als; its type and calendar can't change. Out of office and focus time: "Nieuwe
  uitnodigingen weigeren" (on by default for out of office; Google's
  `declineOnlyNewConflictingInvitations`, else `declineNone`) with "Bericht bij weigeren"; focus
  time sets Chat to do not disturb. They are never all-day events in Google: whole days are written
  from midnight to midnight. A working location: Thuis / Kantoor / Elders with a name for the last
  two (`homeOffice`, `officeLocation.label`, `customLocation.label`), always free and public; an
  all-day one is one day. Logic: `windows/src/lib/statusEvents.js`,
  `android/.../data/model/StatusEvents.kt`.
- **Agendasynchronisatie** (calendar sync; Wim, 2026-11-28: advanced, desktop and web only, NOT on
  Android or the phone layout ≤599 px; it must really copy events). A port of Wim's Apps Script
  "Calendar Sync", same settings key `calsync` in the synced settings document, same field names:
  `{frequency: 0|15|30|60|1440, jobs:[{DESTINATION_CALENDAR_ID, SYNC_DAYS, SYNC_TAG, SOURCES:[{id,
  syncMode: full|private|custom, skipFreeEvents, titleMode: keep|prefix|replace, titleContent,
  stripDescription, stripLocation, stripAttachments, color: ""|1..11, transparencyOverride:
  ""|busy|free, visibilityOverride: ""|source|private|public, bufferBeforeH, bufferBeforeM,
  bufferAfterH, bufferAfterM}]}]}`. UI as the artifact (`planner-shadcn/src/c14.js`).
  A declined event, a birthday and a working location are not copied.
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
  - **Afspraken** (first, Wim 2026-12-05; then Verjaardagen, Taken, Timer): switch "Afspraken en tijdsloten", one global switch (default on). When on, Planner follows each
    event's own Google reminders (`reminders.useDefault` → that calendar's `defaultReminders`
    from `calendarList`; method `popup` only), for visible calendars only (a project's time slot also when its calendar is off in Settings › Agenda's, as Meldingen lists it; 2026-12-19 on the PC and website too). A link "Herinneringen
    aanpassen in Google Agenda" opens https://calendar.google.com/calendar/r/settings.
  - **Verjaardagen** (second, and only while a Verjaardagen calendar is on; Wim, 2026-12-05):
    Google does not give its own birthday notification setting to apps (a birthday comes with
    `reminders.useDefault: false` and no overrides, checked 2026-12-05), so Planner has its own:
    switch "Melding bij verjaardagen" (default on), then a list of up to 5 notifications, each
    "<Op de dag zelf | 1 dag | 2 dagen | 1 week ervoor> om <time>" (default one: on the day at 09:00),
    "Melding toevoegen" (adds the first lead not used yet, at the last one's time) and a delete
    button while there is more than one (Wim, 2026-12-05: "Kan je ook meerdere?"). Windows/web: a
    dropdown, "om" and a time field per row; Android: one row per notification, a tap picks the day
    from a menu and then the time. A birthday that has its own popup
    reminders in Google uses those instead. Keys in `notify`: `birthdays`, `birthdayAlerts`
    (`[{days, time}]`). The text says Vandaag / Morgen / Over n dagen. The Afspraken switch does not
    cover birthdays.
  - **Taken**: switch "Melding bij planning" (at the planned start, minus the lead time) and
    switch "Melding bij deadline"; "Vooraf": Op het moment zelf / 5 / 10 / 15 / 30 min / 1 uur /
    1 dag (default 15 min, applies to timed items); "Hele dag: melding om" time picker (default
    09:00) for date-only planning/deadlines (on that day; 1 dag vooraf = the day before at that
    time). Done tasks never notify. An open task without a deadline whose planning ended before today
    (the same rule as "stays in sight on today", `carriesOver`) notifies again every following day at the "bij een hele
    dag" time, with "Gepland op <old day>", until it is ticked off or planned again (#216; part of
    "Melding bij planning"; `notify.js` kind `overdue`, Android `ReminderKind.OVERDUE`).
  - **Reliability** (Wim, 2026-12-18: Google Calendar's own notifications are off, Planner's must
    not miss one; audit in `docs/audit/2026-12-18-notifications/`). On every device a reminder
    follows its event or task when that moves or is renamed (the same id at a new time is set
    again; moved later after it showed, it comes again). A reminder whose moment passed while the
    device was off, asleep or Planner closed comes a moment later, once, while the appointment or
    task still lies ahead, looked for a day back (a routine's: while its moment is still open, 6 hours back); per item only the latest passed one, and not when that one already showed
    (PC/web: the shown ids are kept in `localStorage` `planner.notifyFired` for 3 days; Android:
    `Alarms.fired`). A reminder about a whole day comes late too, that same day, when the device was
    off at its time and comes back within the day (not when the task was only planned for today
    afterwards). The PC and the website notice a sleep (a 15-second tick that came more than five
    minutes late), load the data again and then plan again. The phone plans its reminders again from what it has
    stored at least every 6 hours and at its last alarm when they didn't all fit, without a network
    (`Reminders.renewAt`, `ClockReceiver.ACTION_RENEW`), and again when exact alarms are allowed. A
    reminder shows even when its buttons can't be worked out. The server's change messages wait a
    day for a phone that is offline (TTL), are tried once more after a hiccup, and a calendar change
    Firebase couldn't take is answered 503 so Google sends it again.
  - **The text under the title** is the same on the phone, the watch, the PC and the website
    (Wim, 2026-12-17; `notify.js` notificationBody, Android `Notifications.reminderText`): an
    appointment or a planned task its time ("14:00", "Hele dag" for a whole day), "Deadline 14:00"
    (a whole-day deadline: "Deadline do 17 dec"), "Gepland op do 17 dec", "Routine om 08:00", "Nog
    2 te gaan", "Bijna op: nog 5 pil(len)", "Timer loopt al 8 uur", a birthday's Vandaag / Morgen /
    Over n dagen.
  - **Routines** (Wim, 2026-12-14; only once routines are set up; between Taken and Timer): the
    Routines page's switch (all routine reminders, the low supply included), Bijna op (the daily
    low-supply reminder) and a switch per category, all per device ("Per device", below). A
    routine's own "Herinneren" still decides whether it reminds at all. `notify.js`
    routineNotifyOn, Android `Reminders.routines`.
  - **Combined reminders** (Wim, 2026-12-14): reminders of tasks of the same project at the same
    moment (planning, overdue and deadline) come as one notification, and so do routines of the
    same category (all routines without a category together). Title "3 taken · <project>" /
    "3 routines · <category>" ("3 routines" without one), the names under it, one line each when
    expanded (Android). A count routine's and a low supply's reminder stay apart, as do events,
    birthdays and timers. Android's own notification bundles are not used for this (Android 16+
    takes an app's bundles apart from three small ones on, see `NotifyGroups`): it is one
    notification in the Taken bundle. Buttons (Android): tasks Alles voltooien (when every task can
    be completed; opens Planner with "3 taken voltooien?" listing them, one "3 taken voltooid" with
    Ongedaan maken for all; a task whose database asks which done status opens with its own
    question) and Morgen, with one Ongedaan maken for all;
    routines Alles gedaan, Later, Alles overslaan. A tap opens the Taken or Routines tab (the
    watch: its Taken or Routines page). The watch gets the same combined reminders. `notify.js`
    combineSchedule, Android `Reminders.combine`.
  - **Tijdregistratie**: as Time Tracker: an ongoing notification while a timer runs, with the
    project as its title and the description on the line under it (without a project the
    description is the title; Wim, 2026-12-10: no longer all on one cut-off line), expanded with the
    whole description over several lines, "Gestart om 10:15" and a problem, if any, below it, and the timer as its icon (also on Android 17 and later, which otherwise
    shows the app icon), the elapsed time counted by Android's own clock in the header, the project's
    colour as an accent and one Stop button (a tap opens the timer). From Android 16 it is a **Live
    Update** (Wim, 2026-12-09): expanded at the top of the shade and the lock screen, with a chip in
    the status bar that shows the elapsed time. A Live Update may not be coloured in full, so the
    project's colour stays on the icon and the title. Older Android versions show the same ongoing
    notification. No foreground service runs and Planner never redraws it (issue #217): Android
    counts the time. The user can turn Live Updates off for Planner in Android's settings; the
    notification then stays a normal one. It stays on the phone (local only); the watch app shows
    its own (a Live Update on Wear OS 7, an Ongoing Activity before that). Stop
    writes the end to Notion itself, so it works with the
    app closed; failed stop → failed state with retry. Improvement over Time Tracker: a reminder
    "Timer loopt al <n> uur" after 8 hours (setting "Lang lopende timer na" on
    Windows, the website and Android: Uit / 4 / 8 / 10 uur).
  - **Quick actions** (Android, Wim 2026-12-09; `QuickActions`): a reminder carries at most three
    buttons. Afspraak: Deelnemen (video link), Timer starten (a project with a Notion time
    database, see "Timer from an event"), Route (location), 15 min later (the first three that
    apply); Verjaardag: Snooze
    15 min; a task's or routine's snooze is 30 min (Wim, 2026-12-16); Taak at its planning: Timer starten (project with time tracking), Voltooien, Morgen;
    deadline or overdue: Voltooien, Morgen, Inplannen (opens the task); Timer loopt al n uur:
    Stoppen. Voltooien opens the task in Planner with "Taak voltooien?" over it, the same
    question as the task's own Voltooien button (with the status choice where the database asks
    for one); the reminder goes (Wim, 2026-12-17: no longer a question inside the notification).
    Morgen plans the task tomorrow: a timed planning keeps its time and length, else
    the whole day. After Morgen the notification says what was done with Ongedaan
    maken for 10 s; a change that fails brings the reminder back with why. Timer starten stops a
    running timer first, as ▶ does; one that needs a description or field says to open the task
    (an event's: to open the appointment).
    Windows and the website have no buttons (see `docs/decisions.md`).
    A snoozed reminder comes back on the phone and the watch (also on the watch while the phone is
    out of reach), and a routine moment with "Blijven herinneren" doesn't repeat while it is snoozed.
    A snooze, and a reminder that shows and was not swiped away, tapped or answered, survive a
    restart of the phone, Planner being stopped and a crash: they come back when Planner starts
    again (`docs/architecture.md`, "After a restart").
    The task relation and its "Verplicht" show in Settings only while the switch "Timer aan taak
    koppelen" is on (Wim, 2026-12-18; off clears both, on picks the relation named like a task).
    When the project requires a linked task ("Verplicht" next to Koppeling met de taak), a timer
    only starts with one: Starten on the new-timer form waits for a task, and a start without one
    (▶ on an entry without a task) says "Dit project vraagt een gekoppelde taak." Saving time with an end on
    the new-timer form needs the task as well. A timer already running and a logged entry are not
    checked: those forms have no task field.
    When the project requires a description and the timer has none, Stop opens the timer in the
    app instead (a notification can't ask for text). The notification has the project's colour,
    and follows a timer started, changed or stopped on Windows or the website within seconds
    (push, section 5).
  - **Per device** (Wim, 2026-12-18; replaces "Per source" of 2026-12-16): which notifications
    come is set on each device, when they come is synced. The phone's watch follows its phone (it
    gets the phone's list of reminders); the PC app and the website each have their own choice.
    Meldingen holds four rows in the app's order, each opening its own page with its state under
    it (or Uit): **Afspraken en projecttijd** ("4 van 5 agenda's"), **Taken** ("Planning en
    deadline", "Bij planning", "Bij deadline"), **Routines** (only once set up; "Aan" or "Medicatie
    uit") and **Lang lopende timer** ("Na 8 uur"). The rows have no switch. Each page has, in
    this order: 1 the part's own switch (the same as its row, as Android's main switch), 2
    **Herinneringen**, the synced times, 3 the kinds and 4 the list. Afspraken: Herinneringen holds
    the link to Google Calendar's reminders and the birthday times (Melding toevoegen), then the
    switch Verjaardagen, then Agenda's (every shown calendar but the birthdays one). Taken:
    Herinneringen holds Vooraf and Hele dag: melding om, then Bij planning and Bij deadline, then
    Projecten en takenbronnen (each project with its sources under it; a source is greyed out while
    its project is off). Routines: Bijna op, then Categorieën. Lang lopende timer: Herinneringen
    holds Na (4, 8 or 10 uur). Every switch that holds for this device only has a device mark beside
    it (a computer on the PC and the website, a phone and a watch on the phone); no help text. A
    project's switch covers its tasks only, not the long-running timer; birthdays follow only the
    Verjaardagen switch, not a calendar's. A routine's own Herinneren and an event's reminders in
    Google stay where they are. Off on a part's page: everything under its switch is hidden.
    Stored on the device (Windows/web: `device.notify`; Android: `notify` in `planner_device`), the
    same JSON on both: `{events, birthdays, tasks, taskPlanning, taskDeadline, routines,
    routineSupply, longRunning, offCals, offProjects, offSources (task source keys), offCats}`.
    A device without its own choice yet starts from the synced switches (`notify.events` etc.,
    `cal.<id>.notify`, a project's and a source's `notify: false`, `notify.routinesMuted`;
    `longRunningHours` 0 = off), which stay in the synced document for older apps and are no longer
    written. `lib/deviceNotify.js`, Android `DeviceNotify`.
  - Android keeps the calendar and tasks in their own bundles (Wim, 2026-12-07, #175): events and
    birthdays share the calendar bundle, tasks (planning and deadline) and the long-running timer
    the tasks bundle, each with its own group and summary, so the shade never stacks events and
    tasks together (`notify/NotifyGroups.kt`). Never more than two groups (2026-12-14): Android 16
    and later take apart an app's groups once three of them hold only one or two notifications
    each and put them in one bundle of their own with the app icon instead of the kind's icon.
    The summary is posted before every notification of its bundle, also a quick action's question
    or answer: once the last one of a kind was cleared Android removes the summary too, and a
    notification that then arrives without one also goes into Android's own bundle. A bundle
    keeps its group key while its summary shows; a new one gets a new key (`planner.tasks:<time>`,
    also the summary's tag), because Android drops every later post of a summary it took away.
    A reminder that is snoozed (Android's own Snooze, or another app) keeps its bundle, so no empty summary shows for it.
  - Tapping a notification opens the event/task panel. Notifications are scheduled from the
    cached data and rescheduled after every refresh (Android: a periodic background refresh,
    ~30 min, plus on boot; exact alarms where allowed, else inexact). Settings are in the synced
    settings document (key `notify`), except which notifications come on this device ("Per device"
    above) and the device's own on/off for the whole app, which is the system setting.
- **Android main screen and forms** (Wim, 2026-11-28: "fewer words, more icons, like Google
  Calendar"):
  - **Week row** on a phone, in Dag and Planning (Wim, 2026-12-29; 3 dagen and Week name their days above the
    columns already): the days of one week, a letter and a number each, today in a strong circle, the chosen day in a soft one. It is the fold-out month
    folded to one line: a tap on the month in the bar folds the rest out in the same letters, numbers and columns, and a
    swipe moves a whole week (folded) or month (open); the title follows, no arrows. A tap opens that day, holding it
    starts a whole-day item, and a task dropped on it is planned for that whole day. It always starts on the first
    day of the week from Settings. In Planning it follows the list and a tap scrolls the list to that day.
  - **Around the floating toolbar** (Wim, 2026-12-29: a tap there made an event under it): between the views and "+",
    under them down to the Taken sheet, and 8dp around them, a tap or a hold does nothing; the strips beside them
    count too when they are narrower than 48dp. Scrolling there works. Material has no rule for it; the 8dp and 48dp
    are Android's for touch targets. Logic: `ToolbarPlacement.shields`.
  - **Kalender tapped again** in the bar at the bottom folds the Taken sheet down and goes to today (Wim, 2026-12-29).
  - **Pull to refresh** in Taken, Routines and Tijd, and at the top of Dag, 3 dagen and Week. Maand and Planning
    scroll on without end, so they have the refresh button (Wim, 2026-12-29).
    Only one of the two moves (Wim, 2026-12-29): after a pull the list's own indicator, for a tap on the button and the load when the
    app opens the button in the bar. Logic: `OneRefresh`.
  - **Planning loads ahead**: the days around what is on screen are read well before the list gets there, and only
    those days, so scrolling never waits (Wim, 2026-12-29).
  - Day header on a tablet: weekday and date on one line (today's date in a filled circle). The all-day row is
    always there, low when no shown day has an all-day item, and outlined while a task is dragged; no label.
  - Swipe sideways on the day, 3-day and week grid as in Google Calendar (Wim, 2026-12-02): the
    days follow the finger with the neighbouring days already drawn beside them while the hour
    column stays put, and on release they settle with a spring. The 3-day view settles on the
    nearest day (a fling glides a few days further, at most three); day and week move a whole
    period once dragged past half of it or flung. A quick flick (faster than 400 dp/s) always
    moves at least one step its way, however short; when a slow frame leaves too few points to
    measure a flick of at most 150 ms, its average speed counts (2026-12-03: short flicks sprang
    back from the week of 28 December on). Which way a finger goes is decided by the
    direction it moved most, also when one slow frame delivers a move past the touch slop both
    ways at once; once sideways, the swipe keeps the finger even when it drifts up or down (before,
    the hour grid's vertical scroll took such a swipe and the week stayed put). A swipe counts the
    moment the finger lets go, while the days still glide into place: quick swipes in a row each
    move a step (up to 1.3.4 a swipe during that glide undid the one before, so only the first
    of a burst counted). Vandaag, a picked date or another view chosen while the days still glide
    takes over once they stop (up to 1.49.8 it was dropped, so the week could stay on the old
    days or start on another day than the first of the week); the week view always starts on
    "Week begint op". The month view and the
    Planning list do not swipe (they scroll on without end).
  - Press and hold an empty spot in the day, 3-day or week grid, then drag up or down, to mark a
    time range in quarter hours (the range shows with its times); letting go opens the same choice
    as a tap (Afspraak · Tijdslot · Taak · Timer) for that range.
  - The day, 3-day and week grid always covers 00:00-24:00, as on the PC; "Dag begint om" sets
    where it opens (today: an hour before now). Android's Settings offer only "Dag begint om": the
    PC's "Dag eindigt om" fits its hour rows to the window, and the phone keeps a fixed row height.
  - Vertical zoom (Wim, 2026-12-14): a two-finger pinch on the hour grid (phone, a touch screen on
    the website) and Ctrl + scroll or a trackpad pinch (PC, website) make the hours taller or
    shorter, from 0.4 to 4 times the normal height; the time under the fingers or the pointer stays
    in place. One level for Dag, 3 dagen and Week, kept on this device only (not synced). On the
    phone no button resets it (Wim, 2026-12-16: pinching back is enough); the PC and website still
    show "Reset zoom" (Zoom herstellen) beside the view switch while zoomed until they get the new
    layout; Maand, Planning and the widgets don't zoom. Planned tasks of a day show once that day's events
    are loaded, so a task inside a slot or meeting never flashes up as a loose block first. There is no side
    menu (Wim, 2026-12-03): the avatar at the end of the top bar
    opens Instellingen (since 2026-12-16). On a phone the views are in the
    floating toolbar (above). On the website under 600 px and a tablet too narrow for them in the bar they
    (Maand, Week, 3 dagen, Dag, Planning: Wim, 2026-12-29; then Vandaag) are a row of connected buttons under the top bar, each as
    wide as its label; when the labels don't all fit, only the chosen view keeps its label and the
    others show their icon (Android `ConnectedFit.labelsFit`, Windows `lib/viewRow.js`). The row
    slides away while the Taken sheet (website: the dock, folded until it is opened) is open and comes back when it folds down
    (Wim, 2026-12-14; it replaced the view menu). The Agenda filter stays an icon in the top
    bar. A wide window keeps the segmented switch and a filter button. The Taken sheet on Kalender has no new-task button (new tasks go through +), and the
    Taken tab's tasks have no drag handle and can't be dragged: there is no calendar there (the PC
    and the website too, Wim 2026-12-17; dragging stays in the side panel beside the calendar). On a phone the top bar has no previous/next arrows (a wide window
    keeps them) and no timer button: a new timer is made with +. The + button hides while a panel is open.
  - Month: a chosen day without events shows "Geen afspraken" (adding goes through +), in an area
    of fixed height so the weeks above don't move.
  - Every edit screen (afspraak, tijdslot, taak, tijdregistratie, Toggl entry, project) saves with
    "Opslaan" in a bar at the bottom of the screen, with "Verwijderen" next to it where the item can
    be deleted (Wim, 2026-12-05), as the side panel's footer on the PC. The top bar keeps close and
    the icons (open in the service, restart, stop).
  - Afspraak and Tijdslot form as in Google Calendar: a large title without a box ("Titel
    toevoegen"; a slot shows its project there), then rows led by
    an icon and separated by dividers: Hele dag, start date and time, end date and time, calendar
    (dot and name) or the slot's tasks, Bezet/Beschikbaar, Locatie toevoegen (from 3 typed
    characters, after a quarter second, up to 5 Google Maps places: addresses, businesses and
    landmarks, name over the rest of the address, with "Google Maps" under the list as Google's terms
    ask; a tap writes "Name, address" as Google Calendar shows a place; free text stays possible;
    asked through the Planner server's `/places/` with one session per typing session, nothing
    stored, at most 100 questions a minute per account; without the server's key there are no suggestions and the field is plain text; same
    field on new and existing events, on Windows and the website too; a map button beside a filled-in
    place, also on an event you can't change, opens it in Google Maps: a search for its text, the
    Google Maps app when installed, or the address itself when the place is a `https://` link;
    Wim, 2026-12-10; `lib/maps.js` placeUrl, Android `QuickActions.placeUrl`), Herinneringen (below),
    Beschrijving
    toevoegen, Gasten toevoegen (your own events; while typing it suggests the guests of the loaded
    events and, read through the People API, your Google contacts, "other contacts" and your
    Workspace directory of every Google account, kept in memory only and loaded again after half an
    hour; a sign-in without the contacts scopes shows "Sign in to Google again" under the field and
    the rest keeps working; same on Windows and the website); for an invitation Deelnemen, Ja/Nee/Misschien
    and the guests. Tapping Ja, Nee or Misschien asks "Antwoord versturen?" first (Versturen /
    Annuleren); Versturen sends the answer (Google mails the organizer) and saves the other changes
    on the screen with it, the same as Opslaan, so nothing is left to save (Wim, 2026-12-08; the
    phone closes the screen as after Opslaan). Opslaan is greyed out on an existing event until
    something on the screen differs from the event (`EventForm.canSave`, `hasChanges` in
    `windows/src/lib/eventStyle.js`); Maken on a new event only waits for a valid form. The slot's tasks are list rows: a drag handle (drag to reorder; move up and
    down for TalkBack), the title over the project's dot and name, and remove; then "Taak
    toevoegen" (a bottom sheet), the last row of the same block. Empty, the block holds only that
    row: no "nothing yet" line. An event's tasks ("Taken voor deze afspraak", "Taak koppelen")
    look the same (`LinkedSection`; `LinkedSection` in Panels.jsx on Windows and the website).
  - Colours: Google Calendar's eleven event colours (Tomaat … Grafiet, in Google's order) plus
    "Andere kleur" (hue or hex), for projects and calendars. New projects take them in the order
    #039BE5, #0B8043, #F4511E, #8E24AA, #D50000, #3F51B5, #F6BF26, #E67C73, #33B679, #7986CB,
    #616161; a project without a valid colour shows #039BE5. Same lists as the website.
  - Tijd: a running entry is edited like a stopped one (description, opdracht, date, start);
    "Stoppen" saves the edits first, "Opslaan" saves without stopping. A Notion entry linked to a
    task shows that task (row "Taak"); tapping it opens the task, or its page in Notion when the task
    isn't loaded. The task screen lists its entries the other way round (Windows and website too). Stop asks for a required
    description first, then a missing opdracht (bottom sheets); those prompts and the dialog offer "Timer
    weggooien" (the page goes to the trash, nothing is recorded), which is never blocked. Tapping
    the timer bar edits it.
  - Also (2026-12-03): on a tablet lists and forms keep a readable column width; the handle on a
    selected block's end and the items of the Planning list have 48dp touch targets; the calendar
    and the lists follow a clock that changes once a minute, only a running timer's own time
    redraws every second, and only while the app is in front.
  - Project editor: task sources and the time database are cards; every time field (description,
    date, status, running, done and invoiced value, task and opdracht relation) is a drop-down, guessed when
    the database is chosen (another status field guesses its values again) and changeable later.
- **Android widgets** (Wim, 2026-11-28: as many as useful; Jetpack Glance, M3, dynamic colour,
  resizable, light/dark, all text translated, tap opens the right screen):
  The set (Wim, 2026-12-06: "show as much information as possible", Material 3 Expressive; the
  mockups were approved in full) is eight widgets, nine with Routines (2026-12-14). A task row in Taken, Planning and Agenda en
  taken starts with a small circle in its project's colour, the same for every task: it tells a
  task from an event (a colour bar is only ever an event's) and does nothing of its own (Wim,
  2026-12-06: "waarom zien deze taken er niet hetzelfde uit?" and "het hoeft niks te doen"); tapping
  the row opens the task, where it can be ticked off. A widget control reacts to a tap only when it
  is at least Material's 48dp touch target (Wim: "enkel als de knop groot genoeg is moet het
  functioneel zijn"): the "+", play and stop have a 48dp touch area around their smaller look.
  The old Vandaag, Volgende and Timer receivers carry Dag, Nu and Tijd, so placed widgets keep
  working; Planning in twee kolommen and Agenda naast taken were folded into Planning and Agenda
  en taken (placed copies of those two have to be added again).
  **Each widget its own calendars and projects** (Wim, 2026-12-07, #173): placing a widget opens
  a page with a switch per calendar (the ones on in Settings, and the projects' slot calendars) and per
  project, all on; Klaar saves, leaving without it keeps the widget showing everything. A long
  press on the widget opens it again (Android 12+). Taken and Tijd show only the projects. The
  choice is apart from the app's filters and stays on this phone (`widget_<id>` in
  `planner_device`, gone with the account and when the widget is removed). Taken's widget follows
  Taken's other filters (dates, Niet ingepland, properties); once it has its own choice, its
  projects come from that choice instead of Taken's project filter. A widget never set up shows
  what it showed before. Klaar redraws the widget with the new choice at once; the app need not
  be opened (Wim, 2026-12-07).
  **Routines in the widgets follow the same choice** (Wim, 2026-12-18, as the calendar's bottom
  sheet filters them): a project switched off also hides that project's routines (a routine without
  a project always stays), and Planning, Agenda en taken, Nu, Dag, Week and Maand get a **Categorieën** group
  under Projecten (Geen categorie last; left out with fewer than two categories) for the planned
  routines they show. A planned routine's event never shows as a plain event there, also with
  every category off. The Routines widget keeps only its categories; the watch's Filter hides a
  project's routines too.
  1. **Planning** (Wim, 2026-11-28, like Google Agenda's Planning widget): everything in the next
     14 days, per day (only days with something on them); title the date (no week number since
     2026-12-09), "+"
     opens the app with the same choice as "+" there (Afspraak, Tijdslot, Taak, Timer) in a bottom
     sheet, then that form (Wim, 2026-12-05; on every widget with a "+"); tap a day heading to open
     that day. An event shows its time with its place or "Videogesprek", and the tasks in a slot or
     meeting a line each under it; the event going on now sits in a tonal block marked "Nu" (no
     countdown that goes stale). One list that scrolls at every width (Wim, 2026-12-14: no two
     columns). Android drops a widget that is too heavy, so a very full list (some 40 rows) stops there
     with "+N more", which opens the app; so do Agenda en taken, Taken and Routines (2026-12-30).
  2. **Agenda en taken**: the same coming days and the open tasks that are overdue or due today,
     with a count and the play button. Narrower than 260dp one list that scrolls, the tasks under
     the days; from 260dp agenda left and tasks right, each column scrolling on its own (Wim,
     2026-12-05; scrolling since 2026-12-14).
  3. **Taken**: deadline-ordered list (Te laat, Vandaag, Morgen, …) like the Taken panel, with
     Taken's filters, a count per group (Te laat in the error colour) and in the title; each task
     shows its project and deadline. Play (round) starts a timer, or opens the app to switch when
     another runs; the task whose timer runs shows stop (a filled rounded square).
  4. **Nu**: the running timer large with its stop and description; idle, a play that opens the
     new-timer form, today's total and the last thing timed as a chip that starts it again. From
     250dp wide also what comes next ("Volgende", title, time), a planned routine too. A running
     Toggl timer shows here and in Tijd as well, with its stop (2026-12-30).
  5. **Dag**: today as a timeline: all-day items as chips on top, timed items at their hour
     (overlapping ones side by side), a now line. The hours are the settings' day widened to what
     is planned, cut around now when the widget is too small. The time worked is in Tijd only.
  6. **Week**: this week from the week start, title "Week 49". Four rows or more high, a row per
     day with how full it is, its first titles and the deadlines that day; smaller, seven small
     timelines side by side with today's date in a filled circle and a dot for deadlines.
  7. **Tijd**: time worked today (timers and Toggl), a bar split per project with a legend, and the
     running timer with stop or a play that opens the new-timer form. From 250dp wide also a bar
     per day of this week; a day whose time isn't loaded stays empty rather than showing zero. A tap on
     the time or the week opens Tijd.
  8. **Maand**: this month as a grid, today in a filled circle, a ring on days with a deadline and
     a dot per item; from 360dp wide and with room for two lines a day, titles instead of dots, as many as fit
     (at most 8), the last line "+N" with all that is left out, as in the app's Maand.
  9. **Routines** (Wim, 2026-12-13/14): today's routines and the counted ones ("1 van 3"), with
     the routine's icon; the ones with something left first, with the count in the title. Each
     row starts with the app's tick circle (2026-12-16; in a 48dp touch area): it ticks the next
     moment of today (or +1) at once; a finished one shows a check. A row opens the routine, the
     title the Routines place, "+" a new routine. Not set up: "Verbind
     met Notion" text that opens the app. Its own categories, chosen when it is placed or with a
     long press (paused routines never show). Under the Routines tab's headings (Vandaag, Per
     dag, Deze week, Deze maand, each with how many are left; Wim, 2026-12-17, as the Taken
     widget's groups). Rules: `Routines.widgetSections`, `WidgetScope.routines`.
  Planned routine moments (the ones the calendar shows) are also in Planning, Agenda en taken,
  Dag, Week and Maand and can be Nu's "Volgende" (2026-12-17; Maand and Nu since 2026-12-30). In Dag and Maand
  every item is filled and its icon tells what it is, as in the app's calendar. In the lists: a one-line row with the routine's icon (in its category's colour) and time like a task, and
  a whole-day one with the all-day items; a tap opens the routine with that moment, as a task row
  opens its task (`Agenda.withRoutines`, `Routines.openTarget`). A row of the Routines widget opens
  its routine too.
  Colours (Wim, 2026-12-03): on Android 12 and later the phone's Material You colours, from the
  wallpaper; before that the app's palette. Light or dark follows the phone, whatever the app's own
  theme setting says (Wim, 2026-12-04), and switches with it at once, the running timer's text too.
  In the "Nu" card the colour bar is centred vertically, the same space above and under it (Wim,
  2026-12-07).
  Lists in the widgets (Planning, Agenda en taken; Wim, 2026-12-04): a task is one small
  line, its start time and then its title; an all-day item has no "Hele dag", just its title; other
  events keep their title over their times.
  The agenda widgets' title is today's day and date with short day and month names ("Do 3 dec", Wim
  2026-12-05), not a name such as "Planning" (Wim, 2026-12-03); Taken, Tijd, Week and Maand name
  what they count (Taken with its count, Week 49, the month); the day headings in
  the widgets' lists are short the same way ("Za 5 dec"; Morgen stays a word, and today gets no heading of its own under a title that already is today's date: Wim, 2026-12-05). Every widget shows today and the coming days
  whatever range the app has open (Wim, 2026-11-29: the widgets showed only what the app had last
  loaded). What was loaded is saved on the phone and survives a restart; a load without network
  keeps what each calendar had for those days, never an empty day (Wim, 2026-12-03: widgets lost
  their data, an offline refresh in the background cleared them). Widgets refresh with the background
  refresh and right after changes in the app, drawn straight away by the app itself, never left
  waiting for a background job Android may postpone for hours (Wim, 2026-12-03: the widget still
  lost its data). A widget never goes empty because of the connection (Wim, 2026-12-29): drawing waits for no network, nor for the
  watch, a drawing that fails leaves the last picture, and Routines says it is offline instead of that there are no routines; the running
  timer ticks via Chronometer-style text, not by refreshing every second.
- **Wear OS watch app** (Wim, 2026-12-06: mockups approved, "Ziet er goed uit"): Kalender, Taken,
  Routines and Tijd as four swiped pages, in the phone's tab order (Routines added 2026-12-14: today's routines and the
  counted ones with the phone's second line; a tap on one not finished is Gedaan or +1 at once, as
  the phone's button; without Routines set up it asks to set it up on the phone); a task's detail with Voltooien and Starten; an appointment's or
  slot's detail, read only, with what the phone's event screen shows (Wim, 2026-12-09): its project,
  day and time, calendar (colour dot and name), Beschikbaar when it shows as free, place (a tap opens
  it in Google Maps on the watch when the watch has a maps app, else plain text; Wim, 2026-12-10), video
  call, your answer to an invitation, the description (at most 300 characters), the guests (the
  first 8 and "+n") and the tasks in it, with Starten when it has a project with a Notion time
  database (Wim, 2026-12-10, "Timer from an event"); the timer with a ring for the planned time and Stoppen; Timer starten (today's and
  late tasks, then recent entries). Tiles Timer, Volgende afspraak, Taken vandaag and Routines vandaag;
  complications timer, next appointment, today's task count, today's routines (how many are left; as a ring, how many are done) and the five day and date complications Wear OS itself offers, under the same names (Wim, 2026-12-07): Date ("DO" over "24"; long, the weekday and date written out, kept from #169), Day of week ("DO"), Day and date ("DO" over "24 MEI"), Day and month ("MEI" over "24") and Time and date ("24 MEI" over the time in the watch's 12 or 24 hour clock), as Wim's screenshots of Wear OS's own show them; in capitals, each with Wear OS's own icon above it (an empty calendar page, a clock for Time and date) in the slot and in the picker; a tap opens the calendar; drawn by the watch face from its own clock so they turn at midnight; the running timer on the watch
  face (a Live Update with the time in its status chip on Wear OS 7, an Ongoing Activity on older
  Wear OS), with the project as its title, the task and "Gestart om 10:15" under it and a Stop button
  (2026-12-10); a tap opens the timer screen. Stop asks "Timer stoppen?" first, on the timer screen,
  from the tile and from the notification, so a touch by accident doesn't stop it (Wim, 2026-12-09). Then the phone checks the timer's fields with Notion itself (they may have been filled in on another device, and a timer message from the PC or website carries no extra fields) and only answers "Rond af op je telefoon" when a required field is really empty (2026-12-11). A tap the phone has to carry out waits up to a minute for its answer, longer than the phone's own limit on one request (2026-12-17); "Telefoon niet bereikbaar" means the watch finds no phone at all (without a phone that declares Planner it sends the tap to the connected phone), "Telefoon antwoordt niet" that the phone sent no answer in that time, and anything that goes wrong on the phone answers "Lukte niet". The phone's reminders show on the watch as the watch app's own notifications: a tap opens
  the appointment or task in the watch app (Wim, 2026-12-07); swiping one away, tapping it or using one of its buttons clears it on both (the two apps tell each other, Wim 2026-12-18; a combined notification on one side goes only when everything it reminds of was cleared on the other). They have the phone notification's buttons that work on a watch (Wim, 2026-12-18): Snooze, Timer starten, Voltooien (Alles voltooien), Morgen, Stoppen, Gedaan, +1 and Overslaan (Alles gedaan, Alles overslaan); Deelnemen, Route and Inplannen stay on the phone. A button opens the watch app, which asks first where the watch always asks (Voltooien, Stoppen, Timer starten while a timer runs), sends it to the phone, which does what its own button does and takes its own copy away, and shows what happened; there is no Ongedaan maken on the watch. Voltooien for a Notion database that has no "Status bij voltooien" yet and several done statuses then shows "Kies een status" on the watch itself (the watch's task screen too); picking one ticks the task off and the phone keeps it as the database's choice, as its own "Taak voltooien?" does (Wim, 2026-12-19). Only tasks from databases that ask different things at once still answer "Rond af op je telefoon". They also come while the phone is out of reach (Wim, 2026-12-12): the phone hands the watch the coming four days' reminders with their text, the watch sets its own alarm for each and shows it at its time; when the phone's copy comes too, only the first shows (a snooze from the phone 15 minutes later shows again). Phone and watch can bundle the reminders of one moment differently (one side knows one more, so a "2 taken" notification on one side is a single task on the other): the watch compares the reminders a notification holds, not its name, shows nothing it already showed, and a bundle that holds a notification already showing takes its place (Wim, 2026-12-17, duplicate notifications on the watch). A reminder whose moment has come stays on the watch for up to an hour until it has shown, also when the phone's next list (which no longer holds it) arrives first, and when one of the watch's alarms goes off every other reminder due by then that hasn't shown comes with it: the watch may hold its alarms back while it sleeps (Wim, 2026-12-14, a birthday that showed only on the phone). The phone keeps its notification of a reminder the watch has its own alarm for off the watch, so it doesn't arrive a second time when they meet again. When Wear OS has lost the watch app's "I show reminders" mark for a while, the phone still hands its reminders to a connected watch that sets alarms of its own, so the watch app's notification (with its questions on the watch) comes instead of the phone's copy, whose Voltooien asked on the phone (Wim, 2026-12-19). With notifications off on the watch it sets no alarms and the phone's own come through as before. Ticking off asks for confirmation, as everywhere (Wim, 2026-12-06). The watch only shows
  what Planner on the phone sends and asks the phone to make changes; it has no sign-in and no
  network of its own. Dark only, Planner's blue, Material 3 Expressive for Wear OS (round screens).
  An invitation's page on the watch has Ja / Nee / Misschien (your answer chosen); a tap asks
  "Antwoord versturen?" as on the phone, then the phone sends it (Google mails the organizer).
  The next appointment (tile and complication) names its day when that is not today ("Morgen · 08:30–09:00"; the short complication has the
  weekday over the time), and a tap opens that appointment. An appointment's page names all its days ("ma 7 dec – do 10 dec"). Signed out,
  every tile says "Open Planner op je telefoon". Out of the phone's reach the watch itself leaves out days that have passed, today's
  ended appointments and yesterday's worked time (2026-12-30).
  Kalender shows today and the next six days; Tijd also shows this week's logged time, only when the
  phone has the whole week loaded (Wim, 2026-12-09).
  New on the watch (Wim, 2026-12-09: "onnozel dat je wel timers kan starten maar geen events of
  taken kan maken"; stable and neat before more features): "+" at the foot of Kalender makes an
  appointment, at the foot of Taken a task. The title is asked at once with Wear OS's own input
  (speech or keyboard). An appointment: Datum (today and the next two weeks), Begin (Wear OS's time
  picker in the phone's clock format; the next whole hour), Duur (15 min to 3 h, an hour, or Hele dag)
  and Agenda (the calendars you can write to and show, not birthdays or time slot calendars; the
  main account's primary first). A task: Project (every database or list "+" → Taak offers) and
  Datum (none, today or the next two weeks): its deadline where the list keeps one, else planned for
  that whole day. The calendar and list chosen last are remembered on the watch. Maken sends it to
  the phone, which makes it as its own forms do (busy, no guests; a Notion database's fields at their
  defaults) and confirms. Time slots, places, guests and other fields stay on the phone. A task's
  detail also shows the deadline's time, its people and its notes (Google Tasks, at most 300
  characters); a planned task whose day has passed shows that day in red on today, as on the phone.
  **Filter** on the watch (Wim, 2026-12-14: "We need filters on watch, like we already have for
  widgets on phone"; set on the watch only): a Filter button at the foot of Kalender and Taken, with
  "6 van 8 zichtbaar", opens one list of switches: Agenda's (the calendars a widget can show, in the
  phone's order), Projecten and, with two or more in use, Routinecategorieën (Geen categorie last;
  what is off leaves the Routines page, and a planned routine's event doesn't show as a plain
  appointment either; a category that is off stays in the list, also with fewer than two left). What is off leaves the whole watch: its appointments and slots, its
  tasks and logged time, also on the tiles and complications; the running timer always stays and
  reminders don't change. The choice is kept on the watch and handed to the phone over the Data
  Layer, also later when they meet again; the phone leaves those out before it builds what it sends,
  so the watch's limited lists go to what is shown.
  **Routines on the watch** (Wim, 2026-12-17: "op hetzelfde niveau als de rest"): the Routines page
  has the Routines tab's headings (Vandaag, Per dag, Deze week, Deze maand) as Taken has its groups,
  the ones with something left first in each, every row a task row (tick circle with the routine's
  icon, name, one short line: the next moment and how many are done, "20:00 · 1 van 3", or "2 van
  8"), and Filter at its foot. A planned routine on Kalender is the routine's row with its time and
  tick circle, never an appointment's card; it opens the routine (one planned on another day shows
  its name and moment). Tile Routines vandaag (how many are left, the first one or two, the edge
  button opens the page) and a Routines complication. A routine's reminder opens the routine on the
  watch (its Routines page when the watch doesn't have it). Rules: `Routines.widgetSections`,
  `Routines.rowLine`, `WatchView.routineSections`.
- **Calendars on this phone** (Android only; Wim, 2026-11-29: "lokale agendaopslag, zonder risico
  op conflicten met de Google cloud"): a switch in Settings, Agenda's. Planner then reads the
  phone's calendars (Calendar Provider, `READ_CALENDAR`) and shows those Google doesn't already give
  (local calendars, other accounts) as read-only calendars; an event in both shows once. Planner
  never writes to the phone's calendars. Offline, a Google calendar without a cached copy falls
  back to the phone's copy. The switch is per phone; showing or hiding such a calendar and its
  colour are normal calendar settings.
- **Also in this release** (Wim, 2026-11-28: all except the Android tile/shortcuts; shortcuts added 2026-12-05):
  1. Search tasks and events (desktop Ctrl+K / Cmd+K or / opens Zoeken in the side panel; Android search bar in the top app bar).
     Events of the same title show the nearest first: upcoming and running ones from the soonest, then past ones from the latest (2026-12-11, both apps).
  2. Desktop keyboard shortcuts like Google Calendar: D/X/W/M/P views, T today, J/K or arrows
     prev/next, N new appointment, / or Ctrl+K search, Esc closes the panel, ? shows the list.
  3. Recurring events: editing or deleting asks "Deze afspraak / Deze en volgende / Alle afspraken"
     (instance id vs recurringEventId). "This and following" (2026-12-03, every platform): the new
     series, from the chosen occurrence on, is inserted first; only then is the old series
     shortened with an RRULE UNTIL just before that occurrence. When shortening fails the new
     series is removed again, so no occurrence is lost or shown twice. A rule with a COUNT counts
     the whole old series, so the new series gets COUNT minus the occurrences before the split
     (counted from Google's list of the series' instances, deleted ones included), or, when that
     can't be counted, an UNTIL at the old series' last occurrence. The new series keeps the old
     one's place, guests, colour, reminders, visibility, free/busy, project, linked note, routine and
     video call. Moving "all" or "this and following" to another day moves the days in the rule along
     (2026-12-22); from the first occurrence on is the whole series.
     When occurrences get another id because of this (another time, day or zone, or a new series), the
     tasks linked to them move along, and so does the note of the chosen one. An occurrence that was
     deleted on its own stays away: its day goes into the rule as an exception (2026-12-22). When an
     event stops repeating, the chosen occurrence keeps its own time and text.
     **Herhalen** (Wim, 2026-12-21 and 2026-12-22, "feature parity with Google Calendar is the goal";
     phone, PC and web): an Afspraak, new or existing, has a repeat field with the date and times:
     Herhaalt niet, Elke dag, Elke week, Elke maand, Elk jaar. A repeating one also has:
     - Every how many days, weeks, months or years (1 to 99; "Om de 2 weken").
     - Elke week: the weekdays; the start's own day is always one of them, and until a day is chosen
       the rule follows a moved start.
     - Elke maand: the day of the month, the first to fourth weekday ("the fourth Tuesday") or the
       last one, whichever the start's date allows.
     - The end: never, a last day that counts in full, or a number of times (1 to 730). A last day
       before the start or an empty number is an error and saving is off.

     Also for out of office, focus time and a working location; not for a time slot, a routine's
     event, a birthday, an event Google made from an email or a read-only one. An event from a
     calendar file keeps its file's rule. Existing events:
     - The rule is read from the series (an occurrence doesn't carry it); without a connection the
       field stays away. A rule the form has no choice for shows as another rule and stays as it is
       until something else is chosen.
     - Another rule on a series asks "Deze en volgende afspraken" or "Alle afspraken", never only
       this one, as in Google Calendar. The start moves on to the first day the new rule falls on;
       occurrences deleted before stay deleted. For this and following, a number of times that wasn't
       changed gives the new series what was left of it.
     - Herhaalt niet for all events leaves the one that was open; for this and following it ends the
       old series and keeps this event on its own.
     - A single event that starts repeating becomes the first of its series.
     - Tasks linked to the opened event move along to its new id.
     - Moving all events of a monthly or yearly series moves each to the new rule's day in its own
       month (2026-12-22), not by a fixed number of days: from the second Tuesday to the third
       Wednesday, or from 1 May to 30 April. Left out days and a last day move the same way.

     After saving, the occurrences load from Google. Ongedaan maken deletes a new series and makes an
     event that started repeating a single one again; a changed series has no undo.
     Logic: `windows/src/lib/eventRepeat.js`, `android/.../data/model/EventRepeat.kt`.
     **Google Calendar's other event options** (Wim, 2026-12-22; phone, PC and web), on an
     Afspraak you may change, not on a time slot, out of office, focus time or a working location:
     - **Google Meet**: a switch. On makes a new Meet link when the event is saved, off takes the
       call away. An event with another call (Zoom) shows that call's name. The switch stays away on
       a calendar where Google doesn't allow Meet.
     - **Zichtbaarheid**: Standaard (as the calendar is shared), Openbaar or Privé. On a series it is
       changed for this and following or all events, never for one.
     - **Optional guests**: a click or tap on a guest's chip offers "Optioneel"; the chip says so.
     - **Gasten kunnen** (while there are guests): change the event, invite others, see the guest list.
       Changing the event includes the other two, as at Google. Starts as at Google: only the last two.
     - **Bijlagen**: up to 25 files from Google Drive (Google takes no other files). "Kiezen uit Google
       Drive" opens Google's own file picker (phone and PC: in the browser; website: in a small
       window); the files come back by name, and closing it changes nothing. Planner gets to see only
       the chosen files. Or a pasted link, which is added at once; it holds no name, so that can be typed. Who may open the file stays
       as it is in Drive. Everyone sees the attachments; a click or tap opens one.
     - **Tijdzone**: under the times, which are on that zone's clock; choosing another zone keeps the
       clock times. While that clock differs from the device's, the device's own times stand below.
       An opened event shows it only when its clock differs from the device's at those times (Wim, 2026-12-28);
       once it is being changed (a date or time field is opened, or anything in it is different) it always shows, and
       on a new event too.
       One zone for start and end; none for all-day events. Moving an event keeps its zone, and a
       series moves with it as a whole (its last day too). The calendar itself stays on the device's
       time.

     Ongedaan maken puts all of them back. Logic: `windows/src/lib/eventExtras.js`,
     `android/.../data/model/EventExtras.kt`.
  4. Confirmations and undo (Wim, 2026-12-09: "juiste vorm voor de juiste actie, consistent"), the
     same on the phone and the PC/website:
     - What can be put back gets no question but a toast/snackbar with "Ongedaan maken" (6 s):
       planning, unplanning and dragging, slot actions, a status change or completion, and saving
       an event, time slot, task or stopped time entry (it writes the old values back). Deleting a
       single event without guests also offers it (a new copy). One Opslaan gives one Ongedaan maken,
       also when it did several things (a new name and a new time): all of it goes back.
     - No undo where it can't be put back cleanly: a changed guest list or an event with guests
       (Google already emailed them), a whole series or "deze en volgende", a running timer.
     - What can't be put back asks first, with a red button: deleting an event, task, time entry or
       project, discarding a running timer, signing out or disconnecting an account. Replacing the
       settings with an imported file asks too. For a repeating event the "this / following / all"
       question is the confirmation (no second question): Material's dialog with a list of
       choices, as Google Calendar asks it. Its headline names the action ("Terugkerende afspraak
       verwijderen" / "wijzigen"), the answers are a radio list that starts at "Deze afspraak", then
       Annuleren and one answer, Verwijderen in red when deleting, else OK. Deleting an event asks one
       question only; for an event you organise with guests it holds a "Gasten mailen" checkbox
       (off at first) and Google emails them the cancellation when it is on (both apps, 2026-12-14). A question that picks a Notion status for Voltooien uses the same
       radio list with Voltooien. Sending an answer to an invitation asks,
       since Google emails the organizer.
     - Every finished save, create, delete, stop or answer is confirmed with a short toast/snackbar
       ("Afspraak opgeslagen", "Afspraak verwijderd", "Timer gestopt", "Tijdregistratie verwijderd",
       "Antwoord verstuurd", ...). Errors stay in a toast/snackbar with Opnieuw proberen where a
       retry helps. "Timer wisselen" is also asked between Notion and Toggl and between two Toggl accounts: one timer
       runs at a time, so no minute is counted twice (audit 2026-12-23, both apps; within one Toggl account Toggl stops the old one itself).
       A Toggl timer that can't be stopped now (offline, Toggl's limit) doesn't block the new one: Planner says it still runs. It says it once, "Timer gewisseld" when the new timer runs (not
"Timer gestopt" first). "Timer gestopt" has Ongedaan maken: the timer runs on from its own
       start (Notion: the same entry gets its start back, no end and the running status; Toggl, which
       can't restart an entry, starts the same timer anew from that start and drops the stopped one;
       Wim, 2026-12-19, both apps); ▶ on the task whose timer already runs asks nothing and says "Deze
       timer loopt al" (2026-12-11, both apps). Every timer that starts opens its own panel
       (Windows/web) or screen (Android), whatever started it: ▶ on a task or an entry, the
       new-timer form (not on Android since 2026-12-16: the timer bar shows it), "Timer wisselen", a Toggl timer (Wim, 2026-12-11: "Bij het starten van een
       timer altijd het paneel daarvoor openen"), so its description and fields can be filled in
       while it runs. A required extra field in the stop form turns red
       only after a try to stop. A new project gets a colour no project has yet. A tap on Ongedaan
       maken is confirmed with "Ongedaan gemaakt" (2026-12-11, both apps).
     - Inside a form with Opslaan (the phone's project editor) removing a row asks nothing: Annuleren
       undoes it. Where a change is saved at once (the PC's settings) removing a source, an extra
       field or time tracking asks first.
  5. Quick add task: "+" → Taak (choose source Notion DB / ClickUp list of a project, title,
     optional deadline, then Wanneer with the same rules as the task panel (Wim, 2026-12-04):
     Planning with Vandaag/Morgen/next week's first day, Begin (empty = the whole day), Einde and
     the project's time slots; a time picked in the calendar fills it in (a click or tap gives only
     a start, a dragged range a start and an end), and a slot picked puts
     the new task into it). For a Google Tasks list also Notities, as on an open task (Wim, 2026-12-27; a
     shared link goes under them) and Deadline, a day (Wim, 2026-12-28; written through Google Tasks
     (advanced), so only there; one Google refuses is told and the task stays without). What an open
     task lets you fill in, this form does too. Android share target "Delen naar Planner": shared text/link →
     new task form prefilled (title = text or page title, URL in the task's URL/description).
  6. Invitations: in the Afspraak panel for an event with guests where you are an attendee:
     Ja / Nee / Misschien (writes only your own responseStatus, sendUpdates=all as Google does for
     RSVPs) and an "Deelnemen" button for hangoutLink / conferenceData entry points. An event you
     declined (Nee) is not shown anywhere: calendar views, search, widgets, watch and reminders,
     on every platform. On another account's calendar (its id is that account's address) the
     owner's own No counts the same (Wim, 2026-12-10).
  7. Windows: tray icon with the running timer (the icon takes the running project's colour, as
     in Time Tracker), "Start bij aanmelden" setting, automatic updates (electron-updater from
     GitHub releases, as Time Tracker). Left click opens Planner. The menu (Wim, 2026-12-06),
     grouped as Windows tray menus are: Planner openen (back to the full window, also from the
     mini timer), Taken; then the timer: the running one as a greyed line ("Offerte · 1:05", its
     description or "Timer loopt") with Timer stoppen, or Timer starten, and Mini-timer; then
     Nieuwe afspraak, Nieuwe taak; then Start bij aanmelden with a check mark (the same words as
     Instellingen); then Afsluiten.
  8. Shortcuts (Wim, 2026-12-05; no Quick Settings tile): the same four actions on the Android
     launcher (long press on the app icon) and in the Windows taskbar's jump list (right click),
     in the tray menu's order: Taken, Timer starten (Timer stoppen while one runs; on Android only
     with time tracking set up, as "+"), Nieuwe afspraak, Nieuwe taak. Never more than four, the
     most an Android launcher shows. Each opens what "+" or the tab opens (the new-item
     form with that kind, the Taken tab); Timer stoppen works as Stop in the app (required fields
     are asked first). A jump list task started while Planner is closed opens Planner and then
     does it; Timer stoppen waits until the timer is loaded.
  9. Calendar files and links (Wim, 2026-12-05: "make sure the app captures calendar links and
     files"). Planner offers itself for them next to other calendar apps and never makes itself the
     default. What it takes, on every platform:
     - an .ics file (Android: opened or shared; Windows: opened with Planner, the installer adds
       Planner to "Open with" for .ics; web and Windows: dropped on the window). One event opens
       "+" → Afspraak filled in (title, date and times, all day, location, description, its repeat
       rule shown as "Herhaalt"), with the primary calendar chosen; several open a list "Afspraken
       toevoegen" with a checkbox per event (all on), the calendar and "N toevoegen", which adds
       them as they are; tapping an event's title opens it alone in the form. Guests and the
       organizer are never copied (an invitation stays Google's own). A cancellation
       (METHOD:CANCEL, STATUS:CANCELLED) and a changed occurrence of a series in the same file are
       left out; none left gives "Geen afspraken gevonden".
     - a Google Calendar "add to calendar" link (`calendar.google.com/calendar/render?action=TEMPLATE`,
       `…/r/eventedit?…`) or an Outlook compose link (`outlook.live.com|outlook.office.com/calendar/…/compose`):
       the same filled-in form.
     - a Google Calendar event link (`…/calendar/event?eid=…`): opens that event in Planner (loaded,
       or read from its calendar or a primary calendar), else "Afspraak niet gevonden".
     - a webcal:// link: Google Calendar's own subscribe page (`calendar.google.com/calendar/r?cid=…`)
       in the browser; Planner fetches no feed. Windows offers itself for webcal only when no other
       app has it.
     Android takes links when shared to Planner (a calendar link in shared text wins over a new
     task) and, once the user allows Planner for calendar.google.com in its app info, when tapped.
     Windows and the website take a link dropped on the window or pasted outside a text field.
     Parsing: `windows/src/lib/calendarImport.js` and `android/…/data/model/CalendarImport.kt`.
  9. First run: a short guided setup (Wim, 2026-12-18: sign in to Google → the calendars of every
     Google account, with "Ander Google-account" → "Je taken en tijd": Google Tasks (comes with
     Google), Notion, ClickUp, Toggl Track → first project, whose own Settings page holds Taken,
     Routines, Tijdregistratie, Projecttijd and Weekdoel). On Android the Google button signs in
     in one tap through Google Play services (the phone's account list); without Google Play
     services, or when Google or the server refuses it, the browser sign-in takes over. "Ander account
     gebruiken" under it always opens the browser sign-in, for an account that isn't on the phone.
     Skippable
     ("Overslaan" on the steps after Google; the welcome step has none on any platform, because
     Planner needs the main Google account, Wim 2026-12-18), never shown again. An account that used
     Planner before (its synced settings hold a project) skips the steps.
     After the steps, when nothing is loaded on this device yet, a setup screen shows what is
     restored and loaded, row by row ("Planner klaarzetten" for a new account on the phone,
     "Welkom terug" for one that used Planner before): Instellingen (n projecten), each connected
     service (n accounts when more than one; an expired sign-in gets "Aanmelden" on its row),
     then Kalender, Taken, Routines and Tijd, only those a project needs. It makes way for the app
     once nothing is loading (not while a sign-in is expired); "Doorgaan" always opens the app.
     Same rule: `FirstRun.rows` (Android) and `setupRows` (`windows/src/lib/onboarding.js`).
     Android then asks once, on its own screen, only what reminders still miss (notifications on
     Android 13+, alarms on the minute), each with "Toestaan"; the app works without them.
- **"Where is this stored" icons** (Wim, 2026-11-28: icon only, no sentences): a small muted
  monochrome icon (16 px) of the place where a setting's data lives, right of the heading. No
  popover, no help text; its accessible label (and desktop hover title) is only the place's name
  ("Google Agenda", "Notion", "ClickUp", "Planner"). Icons: Google Calendar glyph, Notion glyph,
  ClickUp glyph, and a cloud for Planner's own synced storage. Only where it is not obvious:
  - Settings section header: cloud (Planner).
  - A project's time slot calendar: Google Calendar.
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
    opdrachten, people and related pages, and since 2026-12-14 the routines and their log with the
    names of their Notion columns, only for the two databases chosen when they were saved) and
    opens from it; a load that fails keeps what is shown. So routines, their reminders and widgets
    show at once and offline, and a tick-off made offline waits in the queue (no read of Notion's
    columns first); a load keeps a tick-off that still waits.
  - **Writing:** a write to an item (create, change or delete of an event, a Google task, a Notion
    page or a ClickUp task) that gets no answer waits in a queue on the device (the "outbox",
    `windows/src/lib/outbox.js`, `android/…/data/model/Outbox.kt`) and the app goes on as if it
    was saved: a new item gets a temporary id (`local-…`; a new Google event gets its real id from
    the app, so it is never made twice). The queue waits per service and account (2026-12-03): while
    an account of a service has waiting writes, new writes with that account join the queue, so
    their order is kept, and an account that can't be reached never holds up another. Writes to one item
    that are sent straight away go one after another too (2026-12-22), so an older one that gets no
    answer never ends up over a newer one. A change of a waiting item is merged into the waiting write;
    deleting an item made offline drops it, unless it may have reached the service (below). The synced settings and planning documents already
    work offline (section 3). Things that need a read first (changing "this and following" or all
    events of a series, sign-ins) still say "no connection".
  - **Sending:** on the next answer from a service, on window focus or app resume, every 60 s and
    with Vernieuwen, the queue is sent first, then everything is loaded again. Before a waiting
    change or delete the item is read and compared **field by field** (2026-12-22): a field that still
    says what it said before the change, or what an earlier try of this change wrote, is written. A
    field that somebody else changed meanwhile keeps the latest of the two changes, and the user is
    told when the change from here lost (“… is intussen elders gewijzigd. Je offline wijziging is niet
    bewaard.”). So two devices that change different fields both keep their change, for events, tasks (Notion,
    ClickUp and Google Tasks) and time entries: each keeps what the service last said next to it
    (`seen`). For a field the app doesn't have there (a routine's log, a Notion column the phone
    doesn't show) the times of the changes decide. Date fields of one item count as one field. A gone item drops the change (and is told); a refused write is
    dropped and told with the service's reason; no answer, 401, 429, Google's "rate limit
    exceeded" (a 403 with reason `rateLimitExceeded` or `userRateLimitExceeded`) or a server error
    keeps it, and with it the later writes of that service and account. A write whose account is
    no longer on this device (it was disconnected) can never be sent: it is dropped and reported
    ("Het account van deze bron is niet meer verbonden."); an expired account keeps its writes,
    because it can be connected again, and while the main Google sign-in itself is expired every
    write waits. Signing out of the main Google account empties the queue.
    A new Google event whose first try reached Google without an answer comes back as "already
    made" (409) when it is sent again; the event is then patched with everything the waiting
    write holds, so a change made meanwhile (a new time, a title) is never lost (2026-12-07). Gone
    in Google by then, it is told as gone.
    A new Notion page, ClickUp task or Google task whose answer was lost may exist as well, and
    those services take no id from the app (2026-12-22). It is looked for first, among the items
    made around that moment in the same database or list, with everything that was written equal
    (times to the minute, because Notion drops the seconds):
    found, it is used and the later changes are written to it; not found, it is made. Without an
    answer to that question it waits. Deleting such an item offline deletes the one that was made
    after all, and an event that may exist is moved after it was made, never made again in the
    other calendar.
    A new item's real id replaces the temporary one in the waiting writes and in the app (tasks,
    timers, the timer chosen with "Hier verdergaan", plans and meeting links in the planning
    document, routines and their log; on the website in every open tab). A tick-off that was sent
    counts once: a load keeps a temporary one only while it is still in the queue. A timer started offline reaches the phones once it has its real id. A load never
    undoes a waiting change: items with a waiting write keep their local version.
  - **Showing it:** offline, or while changes wait, the refresh button becomes a cloud icon
    (while it loads, a spinner on the PC and website; one sign at a time, so the calendar's own spinner stays away then)
    (Windows/web: "Offline" and the number of waiting changes; Android: the icon with a badge);
    its label says when the data was last updated and how many changes wait, and pressing it tries
    again. On Android the refresh button stands in the top bar of every tab (Wim, 2026-12-29): it shows a moving shape while refreshing
    (not after a pull, which has its own), and a cloud while offline, while changes wait or when something couldn't be
    updated (red then). A tap on the cloud opens a dialog with what is wrong and Retry; the red banner is gone. After sending: "Offline wijziging opgeslagen" / "N offline wijzigingen opgeslagen".

- **Weather** (Wim, 2026-12-26, every platform but the watch and widgets): an **opened** event, project time or planned
  routine shows an icon, the temperature and the chance of rain (of snow when it snows), "8° · 70%", with the day it is
  for, so each of a routine's moments clearly has its own (Wim, 2026-12-26): on the PC and website at the end of the
  day's label, on the phone at the end of a routine's moment (its day and times alone, without the word Dag; the weather
  goes under them when it doesn't fit) and for an event or project time a row under its end, "8° · 70% regen". "Open-Meteo"
  stands at the end of that same line, as its licence asks for the name, and there is no separate line for it or for the place
  (Wim, 2026-12-28); on hover (PC, website) and for a screen reader, which hears the weather in words, the place is there too:
  "Weer voor Gent". On the PC and website the name is a link to Open-Meteo's site. On the phone a tap on the weather opens the app
  Expressive Weather (`dev.vis.weather`) at that place and that moment's day, with its link
  `expressiveweather://open?lat=&lon=&name=&day=` (a version of that app without the link opens at the day with the place
  chosen there), and Open-Meteo's site on a phone without the app. Never in the calendar views: they are full enough.
  - **Which place:** the event's location; without one, or with only a video call (an address on the web, "Teams",
    "Online"), the **home location** (`home`, Weergave › Weer › Thuislocatie; empty: only events with a location). A location that is
    not found for sure shows nothing, never home's weather: Google's best guess counts only when it is itself a town or
    its town or postal code is in the text. Project time and routines have no location: home.
  - **When:** today and the 7 days after it, not over yet. The temperature at the start and the highest chance of rain
    between start and end (going on: from now); a whole day: its high and its chance of rain, of several days the first still to come.
  - **Not on** birthdays, Google's holiday calendars, out of office, focus time, a working location, and events of the
    phone's own calendars (they never leave the phone).
  - **Routines:** a switch per category, "Weer tonen" (`routines.cats.<name>.weather`, off by default), on the routine's
    Planning card, under every planned moment it lists that is in those days (Wim, 2026-12-26).
  - Offline, no answer, nothing sure: no line, no error. Changing the time or place asks again after a second; an
    answer is used for half an hour. The rules about places and hours are in the worker (`worker/src/weather.js`), which items ask in
    Windows/web `lib/weather.js` and Android `Weather.kt`, tested alike.

## 7. Identity

App name "Planner". Android applicationId `to.wim.planner` (debug suffix `.debug`, name
"Planner Dev"), deep link schemes `planner` / `planner-debug`. Windows appId `to.wim.planner`,
productName "Planner" (Dev build "Planner Dev"), new NSIS guid. Icon: chosen
`/mnt/project-files/planner/icon/blauw/d-kalender-taart/` (blue gradient #62C6FF → #2D7FF9 →
#1F4FD1, seed colour #2D7FF9). Brand accent for UI: #2D7FF9.

## Icon set

Routines pick their icon from one set of about 280 icons in seven groups
(Gezondheid & sport, Huis & gezin, Eten & drinken, Natuur & dieren, Werk & geld, Vrije tijd &
reizen, Symbolen), the same keys on every device: settings and Notion store the key. The picker
has a search field that matches the start of any word of an icon's names in the app's language
and in English (accents and case ignored; an icon whose name starts with the search comes first),
the groups ("In gebruik" first, the icons routines already have) and the
grid. The list lives in `windows/scripts/icon-catalog.tsv` (key, group, Material and Fluent name,
names per language); `npm run icons` writes the files both apps read from it. Widgets draw the
icon as a bitmap, the watch as the phone does. A key that is no longer known shows the default
(the repeat arrows).

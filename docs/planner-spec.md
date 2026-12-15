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

Synced through the worker (Cloudflare KV, `worker/src/sync.js`), per Google account:
`GET https://planner.wim.to/sync/settings` → `200 {updatedAt, data}` or `404` (nothing yet);
`PUT /sync/settings` with JSON `{data, baseUpdatedAt}` → `200 {updatedAt}` or `409 {updatedAt, data}`
when another device saved since `baseUpdatedAt` (then merge and PUT again with the new base).
Header `Authorization: Bearer <Google access token>` (renew first if expired; 401 = renew and
retry once). Same for `/sync/planning`. Max 256 KB per document. `data` must be a JSON object: an
array, or anything else, is refused with `400 invalid_request`. An app sends one sync of a document
at a time (Android: a lock in `DocSyncer`), so two saves never push from the same base. On the
server the saves of one Google account go through one writer (a Durable Object that stores nothing
itself), one after the other, so two devices saving at the same moment can't both pass the
`baseUpdatedAt` check: the second gets the 409.
Each device keeps a local copy (works offline), saves debounced (~1 s) after a change, pulls on
start, on window focus/app resume and every 60 s. Merge on 409 (and when a pull finds a newer copy while
local changes wait): a three-way merge against the version this device last synced. Only what this
device changed since then is put on the remote document, as deep as it goes: objects per key (a
calendar in `cal`, a task in `plans`, a link in `meetings`, a field of a project) and lists whose
items all have an `id` (`projects`) per item, with this device's order when it reordered them. A
list without ids (a project's `sources`) is one value. Where both devices changed the same value,
the device that saves last wins (Wim, 2026-12-06: no change of another device may be lost
otherwise). A pull never goes back to an older copy than the device last had (the server's reads
can lag a moment behind its saves). Windows/web: `lib/merge3.js`; Android: `SyncMerge`. The `planning`
document is `{ updatedAt, plans: {…}, meetings: { "<notion|clickup>:<taskId>": { cal, ev, o? } } }`
(section 4); `o` (Wim, 2026-11-29) is an optional order number inside the meeting: apps that
don't know it ignore it, and a link without it sorts after the numbered ones. Device-only state (window size, current view and date, dock
height, panel widths, the Google sign-in) is NOT in the synced document. Settings also offers
"Exporteren"/"Importeren" (JSON) as a backup, and an "AI assistants" page (Claude, ChatGPT or any MCP client; Wim, 2026-12-08) with the MCP server's address
(copy button), and the three steps to add it in Claude (no button to Claude itself; Wim, 2026-12-12)
(docs/mcp.md; Windows/web `lib/claude.js`, Android `ClaudeConnector`).

```
{ v: 2,                                // 1 (or missing): the routines' one-time move is not done yet
  theme: "system"|"light"|"dark", lang: "system"|"nl"|"en"|"fr"|"de"|"es"|"it", weekStart: 0..6, hours: {from: 7, to: 20},
  dateFormat: "DD/MM/YYYY"|"MM/DD/YYYY"|"YYYY-MM-DD", timeFormat: "24h"|"12h",
  showNotionLink: true, showArchiveAction: true, home: "today"|"plan",
  view: "day"|"3day"|"week"|"month", cal: { <calendarId>: {on: bool, color: "#hex"|null /* one of Google's 24 calendar colours */, notify?: false, compact?: bool, icon?: "cake"|"flag"|…, away?: false, location?: false} },
  compactOrder?: ["<calendarId>", "<calendarId>::away", "<calendarId>::location", …],
  calOrder?: ["<calendarId>", …],      // the user's order of the ordinary calendars (2026-12-12)
  routineOrder?: ["<routineId>", …],   // the user's order of the routines within their project: Notion page ids without dashes (2026-12-14)
  routines?: {acct, db, log, dbTitle, logTitle}|null,  // Routines (2026-12-14)
  projects: [ { id, name, color: "#hex" /* one of Google's 11 event colours */, notify?: false,
     slotCal: <calendarId>|null,         // where this project's new blocks are saved (2026-12-08)
     slotFree: bool,                     // new blocks of this project show as free (default busy)
     routineMinutes?: <minutes>|null,    // how long its routine moments last: 5–240 (2026-12-15; empty = 15)
     sources: [ {type: "notion", db: <databaseId>, title, planning: <date prop>|null, deadline: <date prop>|null,
                 manual: bool, mine: bool, assignee: <people prop>|null, openOnly: bool,
                 doneStatus: <Complete status>|null, acct?},
                {type: "clickup", level: "workspace"|"space"|"folder"|"list", id, title, mine: bool,
                 dateIs: "deadline"|"planning", openOnly: bool, acct?},
                {type: "gtasks", id: <listId>, title, dateIs: "planning", openOnly: bool, acct?} ],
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
                      date: <date prop>|null, people: <people prop>|null, acct? } } ],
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
the slot forms say "This project has no calendar for time slots yet". Since the redesign (Wim,
2026-12-15) a time slot is a **blok** (block), an Afspraak with a project (section 6, "Afspraak
with a project is a block"): the keys keep their names, and the project's settings call them
**Agenda voor blokken** and **Tonen als** in its Agenda section. Logic:
`windows/src/lib/slotCal.js`, Android `data/model/SlotCalendar.kt`. A project's `hidden` (the calendar filter of before
2026-12-08) is dropped when read (2026-12-15).
`routines` (Wim, 2026-12-14): the Notion account (`acct`) and the two databases of Routines, the
routines (`db`) and their log (`log`), with their titles; absent or null when Routines is not set
up. Routines and their log, planned moments included, are never in the settings or planning
documents (see "Routines").
**Version 2** (Wim, 2026-12-15, redesign step 3, `docs/redesign/step3.md`): `v` becomes 2 once the
routines' one-time move ("Routine categories become projects" in section 6) has finished; 1 or
missing means it hasn't run yet. The move removes `routines.cats` (per routine category a calendar,
busy/free, colour and length), `routineCatOrder` (the categories' order) and `notify.routinesMuted`
(categories whose reminders stayed quiet): a routine category is now a project. Until the move has
run the apps keep those keys untouched for it. A backup with `v` 1 or 2 can be imported.
**Google colours only** (Wim, 2026-12-15, `docs/redesign/visual.md`): a project's `color` is one of
Google Calendar's 11 event colours and a calendar's `cal.<id>.color` one of its 24 calendar colours,
so the app and Google Calendar always show the same colour. The one-time move snaps any other
colour to the nearest Google one (Windows/web `snapToGoogleColor` in `lib/settings.js`, Android
`GoogleColors.snap`).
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
follow the language; the two switches show or hide "Openen in Notion" and delete/discard on time
entries (the panel, Recent and Lopende timers). `home` (Wim, 2026-12-15, redesign; default
`"today"`, anything else reads as it): Weergave › **Startscherm**, Vandaag or Plannen, the place
Planner opens on (set and synced now; the places themselves come in a later step of the
redesign, `docs/redesign/mobile-proposal.md` section 9). `showStats` (Weergave › Overzicht bovenaan, 2026-12-14) is gone with the
summaries on top of the lists (redesign, 2026-12-15: the totals move to Overzicht): the apps drop
it when they read the settings or import a backup, and no longer write it.
`routineMinutes` on a project (Wim, 2026-12-15, redesign): how long a planned routine moment of
that project lasts when the routine has no Duur of its own: whole minutes from 5 to 240, written
only once set; empty or anything else reads as 15. Set in the Routines section of the project's
settings ("Duur van een routinemoment").
Device-only, not synced: Android's "Dynamische
kleuren" and Windows' "Mini-timer altijd bovenop".
**Task sources, one model** (Wim, 2026-12-03). There is no "Automatisch" any more: a Notion source
uses exactly the `planning` and `deadline` properties chosen in Settings (`manual: true`; either
may be "Geen"). A source saved before the choice (`manual` missing) keeps its stored names, else
the old guess from names (plan|gepland|inplan|schedul|werkdatum|do date; deadline|due|vervaldatum|
einddatum|uiterlijk), and the apps write it back with `manual: true` the next time Settings shows
it. A ClickUp source has one date; `dateIs` says whether it is the deadline (default) or the
planning. A Google Tasks source is always `dateIs: "planning"` (Wim, 2026-12-05; the apps write it
so for older versions): Google's date (and time) is the planning, and Google's own deadline field
(a day; Google keeps no time for it) is the deadline. The Tasks API documents no deadline field
(its `due` "doesn't represent the deadline", reference of 2026-12-01), but returns an undocumented
`deadline` (`{date: {year, month, day}}`) on a read and ignores it on a write. So every Google task
shows its deadline; Planner writes it (a day, not on a repeating task) only through Google Tasks
times, and without them it is read-only. Its
tasks sort into the Taken buckets by that deadline. What follows from the choice, the same for
every source:
- both dates: as before, planning and deadline in the service;
- deadline only: the planning is kept in Planner's `planning` document (`plans`, section 4);
- planning only: the task is shown in the calendar only (no deadline, not in the Taken deadline
  buckets) and planning it writes the service's date. The service keeps no end, so such a task shows
  only its start, never an end (`startOnly`). A task with a start and no end (this one, or a
  Notion planning with a start time only, `noEnd`) is one row high in the day grid, as a task in a
  time slot, with its title and start on one line; it takes half an hour of room, so what starts
  half an hour later stands under it (Wim, 2026-12-04; every platform). Google Tasks keeps a day
  only (its API can neither read nor write a time): without Google Tasks (advanced) the planning is a
  day, with no start, end or time slot (Wim, 2026-12-04, see "Read-only where the service can't
  hold it" below; before, a time was kept in `plans`, which is now ignored and removed when the
  task is planned again). **Google Tasks (advanced) (shown as "Google Tasks (geavanceerd)"; called "echte uren" before 2026-12-12; Wim 2026-12-04, every platform,
  off until connected):** every Google account (the main one too) opens a page of its own from
  Settings › Koppelingen (Accounts until 2026-12-15), "Google Tasks (geavanceerd)", with an information block (Wim 2026-12-06:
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
  open occurrence, which Planner shows read-only (completed, edited and planned in Google Tasks);
  Openen in Google Tasks opens tasks.google.com for them. A repeating task's date and time are
  read-only in Planner;
- neither: the task has no dates in the service; its planning goes in the `planning` document.
`openOnly` on every source (Wim, 2026-12-03, "Alleen open taken", default true; missing =
true): off, complete tasks load too (Notion: the complete pages edited in the last 90 days;
ClickUp `include_closed=true`; Google Tasks `showCompleted=true&showHidden=true`).
`mine` on a Notion source (Wim, 2026-12-03, "Alleen taken die aan mij toegewezen zijn"): only
pages whose people property `assignee` (the first people property when null) holds the Notion user
of the connection (`GET users/me` → `bot.owner.user.id`).
**A new task is the maker's own** (Wim, 2026-12-12, on phone, PC, website and watch, with or
without `mine`): a new Notion page gets that same person in the `assignee` property (the first people
property when null; nothing without a people property or a known person, e.g. an internal
integration or offline), a new ClickUp task gets the signed-in ClickUp user in `assignees`. Google
Tasks has no assignee.
**Read-only where the service can't hold it** (Wim, 2026-12-04: "Als het niet naar de service kan
geschreven worden, moet het alleen-lezen zijn, punt. Voor alle services. Eén uitzondering: als de
service geen planner datum veld heeft (notion, clickup) dan mag dat in Planner bewaard worden.").
Every field Planner offers to change is written to the task's service; what the service can't take
is shown as text. The only thing Planner keeps of its own is a planning for a source without a
planning field (a Notion database without a planning property, a ClickUp source whose one date is
the deadline): `plans`. Per service (`planAccess` / `deadlineAccess`, Windows
`lib/gtasktimes.js`, Android `GtaskTimes`):
- Notion: title, status, deadline (day and time) and the planning property (start and end) are
  written; the other properties are shown only. Without a planning property: planning in Planner.
  **Verwijderen** archives the page (`PATCH pages/{id}` with `{"archived": true}`: Notion's trash).
- Every kind of task can be deleted (see "Verwijderen").
- ClickUp: title, status, people and the due date (day and time) are written; the due date as the
  planning shows only its start (ClickUp keeps no end). **Verwijderen** deletes the task
  (`DELETE task/{id}`).
- Verwijderen (Wim, 2026-12-05) is in the task panel for every source, with the same yes/no question
  as an event's ("Taak verwijderen?", what happens to it in the service); afterwards the task leaves
  the lists, its time slot and meeting link, and any plan Planner kept for it.
- Notion people (Wim, 2026-12-05) are shown by name, never by user id: the name the page carries,
  else the workspace's users list, else "Onbekend". A people picker offers the workspace's users and
  the people known only from pages (Windows `lib/people.js`).
- Google Tasks: title, notes, done and delete through the Tasks API; the date (the planning) its day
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
meeting's task picker. The new-task form shows a deadline only where the source keeps one, and no end where the planning is the service's one date (Google Tasks, ClickUp with its due date as the planning): those keep only a start.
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
`clickup` or `toggl`. Each service holds up to 10 accounts. An account id (`acct`) is `"0"` for the
first one (KV key `tk:<sub>:<service>`, where the single sign-in always lived, so older apps keep
working with it) or `a` + 10 lowercase letters/digits given by the server (KV key
`tk:<sub>:<service>:<acct>`, listed in `tki:<sub>:<service>`).
- `POST /tokens/<service>` adds an account: the token answer the app got from
  `/auth/<service>/token` (`access_token, refresh_token, expires_in`, and `workspace_id,
  workspace_name, bot_id` for Notion), plus `account_key` (who it is: ClickUp's `user.id`, Toggl's
  `me.id`; Notion uses `workspace_id`) and `workspace_name` (the label: ClickUp `user.email`, Toggl
  `me.email`) → `200 {acct, access_token, expires_at, workspace_name, workspace_id}`. An account
  with the same `account_key` is replaced (same `acct`) instead of added twice; the first account
  (or the first after account 0 was removed) becomes `"0"`; an 11th → `409 too_many_accounts`.
  For `google` the server asks Google's tokeninfo whose token it is (it must be a Planner token and
  carry a refresh token): its Google id is the `account_key` and its e-mail the `workspace_name`;
  the main account itself → `409 main_account`.
- `PUT /tokens/<service>[/<acct>]` replaces account `acct` (default `0`); apps from before accounts
  use `PUT /tokens/<service>` for account 0. An `acct` other than `0` that the server never gave
  out → `404 not_found` (new ids only come from `POST`).
- `GET /tokens` → `{accounts: {google: [...], notion: [...], clickup: [...], toggl: [...]},
  expiredAccounts: [{service, acct}…]}`, each account `{acct, access_token, expires_at,
  workspace_name, workspace_id}`, account 0 first, plus, for older apps, `notion`, `clickup`,
  `toggl` (account 0 without `acct`, or null) and `expired` (services whose account 0 expired).
  Refresh tokens never leave the server. Notion and Google tokens that expire within 5 minutes are
  renewed by the server first (at most 8 renewals per call); a renewal refused twice deletes the
  account and lists it in `expiredAccounts`. Refused means the service answered `invalid_grant` and
  no other device renewed meanwhile: two devices can renew at once, and the one that comes second is
  refused because the refresh token was already used. So after a refusal the server reads the
  stored sign-in again, at once and once more after about 1.5 s, and hands out the other device's
  token when it finds one. When it finds none, one refusal is still not proof (the other renewal's
  token can take up to a minute to show up everywhere): the server notes the time (KV key
  `tkr:<sub>:<service>[:<acct>]`, kept a day at most) and keeps the account; it deletes the account
  when the service refuses the same sign-in again at least 5 minutes after that note. A 429 or
  other trouble at the service keeps the account.
- `POST /tokens/<service>[/<acct>]/refresh` `{access_token: <the token that got a 401>}` → `200`
  with a fresh token (or the one another device already renewed), `410` when it can't be renewed
  (deleted; ClickUp and Toggl tokens can't be renewed; Notion and Google only after the second
  refusal, above), `429 rate_limited` when the service asks to slow down and `502` when it has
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
- When `GET /tokens` fails, Android says why instead of "sign in again": Settings › Koppelingen shows
  "Je verbindingen konden niet opgehaald worden van de Planner-server (<reason>)" and a source whose
  account is missing shows the same reason in the error bar. "Meld je opnieuw aan bij …" is only for
  an account marked expired; one the phone doesn't have says "niet verbonden met … op deze telefoon".
- **Settings › Koppelingen** (named Accounts until 2026-12-15) lists the main Google account first with the label **Hoofdaccount** and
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
  accounts can be connected (Settings › Koppelingen › Toggl Track › Account toevoegen, or in the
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
  stop − start; a running entry keeps `stop: null` and only its description, project and start
  change) and `DELETE workspaces/{wid}/time_entries/{id}`; start: `POST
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
  that matches several Planner projects shows once, for the first. Entries show in the day columns'
  time lane (project colour muted like a past event, Wim 2026-12-03; full colour on hover, striped while running), in the day totals and the day's list in Tijd.
  Clicking one opens the time entry side panel (on Android full screen, as a Notion time entry):
  the title (the entry's description) as the heading, **Toggl-project** (the projects of that workspace, or none), date, start and end
  (end not shown while running) and the duration, with **Opslaan**, **Stoppen** while it runs and **Verwijderen** (yes/no
  confirmation) and **Openen in Toggl** (`https://track.toggl.com/timer`; Toggl has no link to a
  single entry; on Android the open icon in the top bar, as an event's "Openen in Google"). Dragging a Toggl entry in the calendar is not offered.

## 4. Planning document, time slots and recognising events

**The `planning` document** (synced like the settings, section 3): `plans` holds the planning that
Planner keeps itself, per task id (`{ps, pe}`, the same values as on a task): for ClickUp and Google
Tasks sources whose date is the deadline, and Notion sources without a planning field. `meetings`
holds the explicit task-to-meeting links (`"<notion|clickup>:<taskId>" → {cal, ev, o?}`). The
document has the same 256 KB limit as the settings, so after a load in which every task source
answered, each app drops the `plans` of tasks that are no longer loaded (completed or deleted in
their service) whose planning ended more than 90 days ago; ids are compared without dashes and
case (2026-12-15; Windows/web `prunePlans`, Android `Planning.prunePlans`).

**Time slots** are Google Calendar events in the project's slot calendar (section 3). Their
description starts with "Tijdslot van de Planner", then `Project: <name>` and the numbered tasks
with their links, so Google Calendar shows them too. Since 2026-12-15 every slot Planner makes or
changes also carries the project's id as the private extended property `plannerProject` (the same
key an event with a project uses), so a renamed project keeps its slots. A slot's project is, in
this order: `plannerProject`; the `Project:` line (a name no project has: none); the title; the one
project that keeps its slots in that calendar. Windows/web `slotProject` / `slotProjectProp`,
Android `Slots.parse(event, settings)` / `Slots.projectProp`.

**Tasks in a slot** (every app, the same rule): a task listed in a slot is inside it only while it
is open, timed and planned on the slot's day, and in one slot at most. Planned at another time
that day, it follows the slot: the app plans it at the slot's times (only the start for a task with
a start and no end) once per session, and says "1 task moved along" / "{n} tasks moved along".
A task planned on another day shows there and not in the slot. Windows/web `slotMembership` (used
by `dayBlocks` and `followSlots`), Android `MembershipRules.compute`.

**Routines in a block** (Wim, 2026-12-15, redesign step 3): a block's description lists a routine
moment like a task, a numbered line with the routine's Notion page link. The same rules: it is
inside while it is open (not done or skipped), timed and planned on the block's day (of several,
the one nearest the block's start), in one block at most, and a routine moment inside a block
moves with it (its Ingepland log page gets the new date). Windows/web `slotRoutines`
(`lib/planning.js`), Android `TimeBlock.routineHosts`.

**Recognising events** (one function per platform: Windows/web `eventKind` / `eventProjectId` in
`lib/planning.js`, Android `EventKinds`), in this order: Google's status events (out of office,
focus time, working location); a time slot; a meeting (it has guests); an ordinary event. An
event's project is its slot project for a slot, else its `plannerProject`. Since 2026-12-15
(redesign step 3) a planned routine moment is no Google event: it is a log page in Notion (section
6, "Routines"), so the `plannerRoutine` kind is gone.

**Blocks** (Wim, 2026-12-15, redesign "Afspraak = Tijdslot"): an event is a **blok** (block) when
it is a time slot, or any other event whose project (`plannerProject`) is one of the projects in
the settings; never a status event. A meeting with a project is a
block too, still drawn as a meeting (its guest icon); other blocks get the block icon, and a screen
reader hears "Blok van <project>". Windows/web `isBlock` (`lib/planning.js`), Android
`EventKinds`; the MCP server's `list_events` uses the same rule (`block: true`). Under the hood
nothing changes: a block you own without guests is a time slot and lists its tasks in its
description; a block with guests, or one you can't change, keeps its tasks as links in the
`planning` document, as a meeting does.
**Wording** (2026-12-15): the apps say **blok** (en block, de Block, fr bloc, es bloque, it blocco)
where they said tijdslot ("Taken in dit blok", "Samen in een blok", "Agenda voor blokken",
"Kopiëren als blok", the Meldingen switch "Afspraken en blokken"). This spec still says "time
slot" for a block Planner keeps its tasks in (its description); the description's first line
`Tijdslot van de Planner` stays as it is, since every app reads it.

## 5. Time tracking and timers

A timer is a page in the project's Notion time-entries database (section 3, `time`), with the
same properties as Time Tracker for Notion, so either app adopts the other's running timer; a
project may track time in Toggl Track instead (section 3, "Toggl Track"). A timer started,
changed or stopped on Windows or the website reaches the phones within seconds through the
Planner server's push (Firebase Cloud Messaging, `/push`, `docs/sign-in-setup.md`). The screens
and actions are in section 6 (Tijd, the timer panel, notifications).

## 6. Screens and behaviour (reference: planner-shadcn artifact; Android: mockups canvas)

- **Loading window** (Wim, 2026-11-29, every platform): events, time entries and Toggl are loaded
  for the whole month(s) around the shown days, from the week before to the week after. A view or
  date change inside that window shows at once without loading, also a day tapped to open it in Dag
  or Planning (Android reloaded on every tapped day up to 1.49.8); outside it the new window loads.
  The 60 s poll and Vernieuwen reload the current window. What was loaded before stays next to
  the new window (Wim, 2026-12-03, every platform): up to 120 days in all, cut on the side away
  from the new window, so going back to a week seen before shows it at once. When the shown days
  come within a week of the edge of what is loaded, the window two weeks further either way is
  loaded meanwhile, so the next swipe or step never lands on days that still have to load. Start,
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
  and previous/next or a new date starts again from that day. A timed item is as high as its length
  asks (44 px at least, about 17 px more per hour, 112 px at most), an all-day item 64 px. A tap on a date opens that day; a task
  dropped on a day is planned on it for the whole day.
- **Fold-out month** (Wim, 2026-11-29, every platform): a tap on the period title folds a month out
  under the top bar, as in Google Calendar (the arrow turns). Its arrows, a sideways swipe (Android),
  the mouse wheel or PageUp/PageDown (Windows/web) show another month; a tap on a day goes there in
  the current view and folds it back. The chosen day is a filled circle; today is a bold number in
  the accent colour with a ring (filled when it is also the chosen day). Under each day up to three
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
  with chips filled in the item's colour (a task with a check icon, a time slot with the slot icon; Wim, 2026-12-09), leaves out
  a sixth week that holds no day of the month, and has no list of the chosen day under the month
  any more.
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
- **A tapped day** (Wim, 2026-12-05, every platform, as Google Calendar): a day tapped or clicked in
  the week, 3-day or month view (its date, or anywhere on the day in the month that is not an
  item: Windows/web too since 2026-12-10, Wim) opens in Dag or Planning,
  whichever was chosen last (device-only, Android `day_view`, Windows/web `dayView`); a date in
  Planning opens Dag. Back (Android) or the mouse's back button or Alt+Left (Windows/web) returns to
  the view and day it came from; choosing a view in the menu ends that.
- **Naar vandaag only when today is out of view** (Wim, 2026-12-15, phone, PC and website; since the
  redesign an icon button "Naar vandaag", so it doesn't clash with the place Vandaag): Dag on another
  day, 3 dagen and Week without today, Maand on another month, Planning with today's row scrolled off
  screen. Only the day counts: Week scrolled to the evening of this week keeps it hidden.
- **Vandaag in Planning** (Wim, 2026-12-05): the list starts at today again and scrolls back to it,
  also when it already started at today and was only scrolled away.

- **Planned tasks that are not done stay in sight** (Wim, 2026-12-08, every platform and widget;
  mockups approved): an open task whose planning ended before today (the same rule as Taken's
  Niet ingepland) shows on today, first in the all-day row (Dag, 3 dagen, Week, Maand, Planning and
  the widgets), until it is ticked off or planned again. It also stays on its own day, loose or in
  its time slot or meeting (Wim, 2026-12-12). It comes to today loose (option B). A task planned
  earlier today stays at its time.
  **Only tasks without a deadline carry over** (Wim, 2026-12-12): a task with a planning and a
  deadline (even a deadline that has passed) stays on its own day only and is found in Taken; it
  also gets no daily "Gepland op" notification, its deadline notice is enough. **Active until the
  end of their day, then faded**: an open task does not fade when its time is over, and a time
  slot or meeting that holds open tasks stays active until the end of the day it ends on; after
  that day they fade there like past events (a task brought to today never fades).
  Windows/web: `carriesOver`, `eventFadeAt` and `blockPast`; Android: `Planning.carriesOver`,
  `Planning.fadeAt`, `CalendarModel.taskPast` and `Agenda.past`. The cue is its old
  day in the error colour where the time would be ("ma 7 dec", lowercase like every date in a row or chip; in Planning with its start time; no
  time slot name or icon, Wim 2026-12-12). In the widgets' lists (Planning, Agenda en taken) an
  open task of today whose time has passed stays too, at its time and not in red (red only from
  the next day on), and an ended time slot or meeting stays while it holds an open task (Wim,
  2026-12-08). The widgets have no heading or "Achterstallig" text:
  the red day replaces the time on the task's one line. On the Android month view, whose chips are filled with their colour, a red dot stands where
  the check icon is. Taken's calendar mark turns red too. Windows/web: `plannedPast`,
  `overdueTasks` and `dayBlocks({today})` in `lib/planning.js`; Android: `Planning.plannedPast`,
  `Agenda.overdue` and `Agenda.day(…, today)`.

- **Where Planner opens** (Wim, 2026-12-03 and 2026-12-04, every platform; since the redesign,
  2026-12-15, on the start place instead of the Kalender tab): on the place chosen in Weergave ›
  Startscherm (`home`: Vandaag, the default, or Plannen), on today, whatever place, page or date
  was shown when it closed; the chosen view (Dag, Week, …) stays. It also comes back there after it
  was out of sight for 10 minutes or more (Android: in the
  background; Windows: minimized or closed to the tray; website: another tab or a minimized
  browser). A quick look at another app keeps the place, and on Windows and the website an open
  side panel keeps it too. Windows/web: `lib/startView.js`; Android: `StartView`.
- **Calendar**: Day / 3 days / Week / Month, today button, prev/next, 15-min snap, now line,
  overlapping events side by side, an all-day row that is always there (low when empty) and is
  the one place to drop a task for a whole day (Wim, 2026-12-03: the date heading is no drop target), day headers on one line (weekday, date, logged time with a timer icon as "1 u 42"), past items
  with strongly faded fill, border and icon, and their title and time lighter too (Wim, issue #229: a
  muted text colour that still keeps 4.5:1 contrast; an open task never
  fades, it keeps its colour until it is ticked off: Wim, 2026-12-08; the month's chips and the Planning list fade the same way on every platform, Wim 2026-12-09 and 2026-12-10), kind icon per event
  (afspraak / with guests / blok: since 2026-12-15 every block, section 4, has the block icon, a meeting with a project keeps its guest icon), slot events in project colour with their task list. **Completed
  tasks leave a time slot** (Wim, 2026-12-11, every view and platform, widgets and watch too): a slot
  draws only its open tasks. A ticked-off task (or one Planner no longer has among the open tasks,
  which is how a done task looks after a reload) stays in the slot's description, after the open
  ones, and in the slot's panel / dialog as a completed row: a check, its title struck through, no
  reorder, Remove (and it opens when Planner still has it). Every write keeps the completed tasks at
  the end, so a drop counts only the open rows; a slot that still holds completed tasks is not turned
  back into a task; splitting or fitting a slot uses only its open tasks. Planned
  tasks of a day only show once that day's events are loaded, so a task in a slot or linked to a
  meeting never shows as a loose block first. A timed event that runs past midnight is drawn on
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
  maand, Later, Zonder deadline. Each period starts where the one before ends (so at the end of a week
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
  on touch screens). Filter "Agenda" (calendars + projects; named "Tonen" until 2026-12-03, no help text) sits in the calendar's toolbar
  next to the view switch with a dot while something is hidden (also on an Android phone, as its own top-bar icon; Wim, 2026-12-03); it filters the calendar only (Wim,
  2026-12-02). Its calendars are only the ones switched on in Settings › Agenda's, and hiding one
  there is this device's own choice (Windows/web `device.calHidden`, Android `cal_hidden`; Wim,
  2026-12-07, #171): the switch in Settings decides which calendars are in Planner at all (synced,
  `cal.<id>.on`), the filter only hides one for a while on this device. Its Wissen clears the
  filter and never switches a calendar on in Settings. Since 2026-12-08 (Wim) it has no projects:
  time slots are filtered by the calendar they are in, a project's time slot calendar is a filter
  row also when it is off in Settings (its slots show, its other events don't), and planned tasks
  of every project show. Taken, Routines and Tijd each have their own filter button at the end of the list's row (Wim, 2026-12-15; no longer in the top bar): a
  checkbox per project, kept on this device only (not synced), with a dot while a project is left
  out. Next to it Taken has a "Nieuwe taak" button and Tijd a "Timer starten" button.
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
  **relation** properties are no filters (Wim, 2026-12-05). **Scope is a filter** (Wim, 2026-12-15, replaces the scope row of 2026-12-14): the choice Niet ingepland / Alle (Taken, Routines) and Niet gefactureerd / Alle (Tijd) lives only in the filter panel; it counts as a filter (the dot on the filter button, and Wissen sets it back to Alle). The full list shows the period row with the filter button at its end, then the list (the summary that stood between them is gone since 2026-12-15, see "Overzicht bovenaan"; where the text below still names it, it no longer applies). What follows describes the earlier two rows where it still names them. **Two rows of buttons on every tab** (Wim, 2026-12-14,
  Taken, Routines and Tijd alike, phone and PC/web): the period **Deze week / Deze maand / Alle**
  and the scope, **Niet ingepland / Alle** (Taken, Routines) or **Niet gefactureerd / Alle** (Tijd,
  only when a project has an invoiced status); Alle is the default scope. Order on every tab (Wim, 2026-12-15): the period row, then the list's row with the scope and the filter button at its end, then the list. On a phone and a narrow website the rows scroll away with the list and come back on the first scroll up. Each tab's filter holds
  the same settings ("quick filter = filter"): the scope, and **Periode** with the same list on
  every tab: Vandaag, Vorige week, Deze week, Volgende week, Deze maand, Aangepast (a from and a to
  day) and Alle; Taken also keeps Achterstallig and Zonder datum. A period outside the three
  buttons lights none of them and lights the filter mark; Wissen sets it back (Tijd and Routines:
  Deze week; Taken: Alle) and keeps a button's period and the scope. **Gefactureerd** (Wim, 2026-12-08): a project's time database can name the
  status value of an invoiced entry (Settings, under the done value; guessed from the options,
  "Gefactureerde tijdsregistratie", Invoiced, Abgerechnet, Facturé, Facturado, Fatturato, never
  "Factureerbaar" or "Niet gefactureerd"). Only then do Tijd's bar and filter show
  **Niet gefactureerd / Alle** (Alle by default, this device only: Windows/web
  `device.timeInvoiced`, Android `time_invoiced`); Niet gefactureerd leaves the invoiced entries out
  of Tijd. Like Taken's scope it is a view choice: no filter mark, Wissen keeps it. With "Meteen gefactureerd bij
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
  status back). Where the source can't hold "done" (a Notion database without a Complete status, a
  repeating Google task only Google's sync service shows) there is no circle or button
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
  sign-in keeps its own line. Android shows what went wrong with a retry button where a list or
  form failed to load.
- **One order everywhere: Taken → Routines → Tijd** (Wim, 2026-12-15, redesign; it replaces
  "Taken | Tijd | Routines": routines are things to do, like tasks, so they come before time), then
  Verslagen where it applies, on every platform: Overzicht's totals, project cards and rows, a
  project page's tabs, the "+" choice (Afspraak, then Taak, Routine, Timer), a project's settings
  (Agenda, Taken, Routines, Tijd, Vergaderverslagen, Meldingen), Meldingen (Afspraken, Verjaardagen,
  Taken, Routines, Timer), filters, search results, the watch's pages, the widgets' order and the
  MCP tools.
- **Three places** (Wim, 2026-12-15, redesign steps 4–6, `docs/redesign/step4-6.md`; replaces the
  main tabs of 2026-12-03 and the one screen with its Taken | Tijd | Routines list of 2026-12-15).
  Every platform has three places: **Vandaag** (do it), **Plannen** (plan it) and **Overzicht** (look
  back), in that order. Phone: Material 3's navigation bar at the bottom. PC and website: a
  navigation rail on the left with labels from 1200 px wide, icons only below that (the labels stay
  for screen readers), and the phone's bar at the bottom under 600 px. The place already open goes
  back to its top. Planner opens on the start place (see "Where Planner opens"). There are no list
  sizes and no boards of their own any more: Taken, Routines and Tijd as full lists are Overzicht's
  pages (Alle taken, Alle routines, Alle registraties) and a project page's tabs. **Reading older
  text in this spec**: "the Taken tab", "the Routines tab" and "the Tijd tab" (or "Tijd") now mean
  Overzicht › Alle taken, Alle routines and Alle registraties; "the list beside the calendar", "the
  side list" and "the Taken sheet" mean Te plannen; "Kalender" means Plannen.
  **One top bar per place**: the place's title (inside a page: Back and the page's title), the place's
  own action (Plannen: the Agenda filter and the view switch, in the calendar's toolbar on the PC;
  Overzicht: its period), then the running timer (PC/web: the chip), search, "+" and Instellingen
  (PC/web also refresh and, on Windows, Mini Vandaag). The offline cloud and pull to refresh (phone)
  work in all three. **"+"** opens the four kinds on the one that fits the place: Vandaag → Taak,
  Plannen → Afspraak (on the day the calendar shows), Overzicht → Timer (Afspraak when no project
  tracks time). The **running timer** shows in every place: on Plannen and Overzicht as today's
  timer (phone: the bar just above the navigation; PC/web: the top bar's chip), on Vandaag inside
  the block or task it belongs to or as its own Nu card. Logic: Windows/web `lib/placeLinks.js` and
  `lib/placeViews.js`, Android `data/model/Navigation.kt` and `data/model/PlaceViews.kt`, with the
  same test cases.
  **Links into the app** (notifications, widgets, launcher shortcuts, the watch, the Windows tray and
  jump list, the website's app shortcuts): `place:today|plan|overview`, `overview:tasks|routines|time`
  (an Overzicht page), `project:<id>` (a project page) and `day:<YYYY-MM-DD>` (Plannen on that day).
  Old links still work: Taken → Overzicht › Alle taken, Tijd → Overzicht, Routines → Vandaag,
  Kalender → Plannen (`main:<tab>` or a bare tab name). The launcher shortcuts, the Windows jump list
  and the website's manifest shortcuts are **Vandaag**, Timer starten / stoppen, Nieuwe afspraak and
  Nieuwe taak ("Taken" became "Vandaag"; an old pinned "Taken" opens Vandaag).
  **Search** also finds projects (opens the project page) and routines (opens the routine), besides
  tasks and events.
  **Keyboard** (PC/web): 1, 2, 3 open Vandaag, Plannen, Overzicht; D, X, W, M and T switch to Plannen
  first; Alt+← (or the mouse's back button) goes back out of a page. The ? list is grouped per place:
  what works everywhere, Plannen (with the calendar's own keys), Overzicht (Back) (`shortcutGroups`
  in `lib/commands.js`).
- **Vandaag** (Wim, 2026-12-15, redesign step 5; every platform; `today()` in `lib/placeViews.js`,
  Android `PlaceViews.today`): "what do I do now?", top to bottom:
  - **Nu**: the block or appointment going on now (a block before an ordinary appointment; with two,
    the one that started last), tinted in its project's colour (`docs/design.md`), with its title,
    the time left, its tasks (checkbox, ▶ / ■) and routine moments (Gedaan), and the running timer
    inside it when it belongs to it (same project, or one of its tasks). Else the running timer on
    its own card. More than one timer running: "2 timers lopen", which opens Lopende timers (on top
    of Alle registraties). Nothing going on: **Hierna** with the next timed item of today and the
    last two time entries as chips that start the same timer again.
  - **Straks**: the rest of today from now in time order: routine moments, meetings and blocks
    (with their tasks), appointments and planned timed tasks; today's all-day events first, as one
    line.
  - **Nog te doen**: open tasks due today or planned today without a time (or planned earlier today
    and not done), count routines ("X keer per …") still behind in their period (with +1), and
    routine moments planned today without a time. Fixed moments of today still to come are in
    Straks.
  - **Te laat** (folded, with its count): tasks whose deadline passed and tasks without a deadline
    planned on a past day, each with its day in red, oldest first. A routine missed today is not
    late (Overzicht counts it as missed).
  Left out: done tasks, paused routines, declined or cancelled events, events of calendars that are
  off or hidden, out of office and working locations. Rows open the same panels as everywhere; a
  task row has its checkbox (asks first) and ▶, a routine row its icon in a round tint, today's
  moments as labels and Gedaan / Overslaan / +1. PC/web: two columns from 900 px (left Nu and
  Straks, right Nog te doen and Te laat) and from 1400 px a small day grid of today to drag tasks
  and routines onto.
- **Plannen** (Wim, 2026-12-15, redesign step 4; every platform): the calendar as before (Dag,
  3 dagen, Week, Maand, Planning) with **Te plannen** beside or under it (`toPlan()`, Android
  `PlaceViews.toPlan`): one group per project in project order (projects with nothing to show left
  out), each with its weekly-goal bar when it has a goal, its unplanned open tasks in the Taken
  order and its routines still to plan in the days the calendar shows (a count routine with fewer
  Ingepland and Gedaan pages than its count; a fixed-moment routine without Altijd inplannen with
  due days without a page; never paused ones); then **Zonder project** for tasks without one. Its
  filter (this device only, `planFilter`): the projects and **Ook ingeplande tonen**. Dragging a
  task or routine onto the calendar plans it; dragging a project's header (its goal bar) makes a
  block of that project, as long as is still to plan this week (at most two hours); a click on the
  header opens the project page; a planned item dropped on Te plannen leaves the calendar. Phone (and
  PC/web under 900 px): a bottom sheet in two sizes, peek (the handle, "Te plannen" and its count)
  and half, never full screen; drag or tap the handle to switch, Back folds it, and while something
  is dragged out of it it folds and the folded sheet is the cancel area. PC/web from 900 px: a 360 px
  panel on the right that folds to a strip of icons, folded by default from 900 to 1199 px until the
  user chooses (`planPanelFolded`).
- **Overzicht** (Wim, 2026-12-15, redesign step 4; every platform; `overview()`, Android
  `PlaceViews.overview`): "how am I doing?", for the period in the top bar: **Week** (default),
  **Maand** or **Aangepast** (two days). Top to bottom: the totals in the app's order (open and late
  tasks; routines done in % and missed; time worked with the difference to the period before, only
  when a project tracks time); one **card per project** in project order showing only the parts it
  has (late and open tasks; routines done of due, missed and supply running low; tracked time, in a
  week against the goal with the planned part striped); then three rows: **Alle taken** (open,
  late), **Alle routines** (count, paused) and **Alle registraties** (the period's total). A card
  opens the project page; each row opens its full page with Back: Alle taken is the former Taken
  board (deadline groups, filters, grouping), Alle routines the former Routines board (grouping,
  scope, period, paused routines), Alle registraties the former Tijd board (period, filters,
  invoiced, Lopende timers on top). The summaries on top of those lists stay gone. PC/web: the cards
  in a grid, two columns from 900 px, three from 1400 px.
- **Project page** (Wim, 2026-12-15, redesign step 4; every platform; `projectPage()`, Android
  `PlaceViews.projectPage`): opened from a project anywhere (Overzicht's card, Te plannen's header,
  search, `project:<id>`). Header: colour dot, name and goal bar (tracked solid, planned striped),
  **Blok plannen** (a new appointment with the project, so a block) and **Timer starten** when it
  tracks time; ✎ opens the project's settings page. Then the tabs it has, in this order: **Taken**
  (it has task sources; its open tasks in deadline groups), **Routines** (it has routines; today's,
  the counted ones, the rest, paused last), **Tijd** (it tracks time in Notion or Toggl; its entries
  newest first) and **Verslagen** (it has a meeting-notes database; its notes, opening in Notion).
  The first tab it has opens first.
- **First run** (Wim, 2026-12-15, redesign step 5; every platform; Windows/web `lib/onboarding.js`):
  five steps, each skippable: Google → Agenda's → Koppelingen (Notion and ClickUp; the routines
  databases are optional and can be set up later in Koppelingen › Notion) → the first project (a
  name; PC/web then shows its calendar for blocks and task sources in the same step, the phone a
  name and colour) → Startscherm (Vandaag or Plannen). Shown once per device; signing in with an account that already has settings skips the
  rest.
- **Weekdoel** (Wim, 2026-12-15): a project that tracks time can have a goal in hours per week
  (`weekGoal` on the project, synced; empty or 0 = none), set in the Tijd section of the project's
  settings (only once it tracks time).
  Rules, the same on every platform (Windows `lib/weekGoal.js`, Android `WeekGoal`):
  *tracked* = the project's entries of the week, with the running timer up to now;
  *te presteren* = goal − tracked; *ingepland* = the project's blocks from now to the end of
  the week (of a block that is running only the rest). **Every timed event with a project counts
  as planned** (Wim, 2026-12-15, redesign; before, only time slots did): a time slot, an
  appointment and a meeting with guests that has the project (section 4, "Blocks"). Not counted:
  whole-day events, planned routine moments (no Google events since 2026-12-15; a block they sit
  in counts, whatever is in it), status events (out of office, focus time, working
  location), cancelled events, invitations you declined and events whose project no longer
  exists; an event loaded twice counts once;
  *in te plannen* = te presteren − ingepland. Never below zero; past the goal it reads "Doel
  gehaald" with the extra time. It shows where the period is a week (Deze week, Vorige week, Volgende week; slots count
  from now, so a week that is over has none left and next week counts whole; while the week's
  slots are not loaded only "te presteren" shows): one line on top of the full Tijd list for all
  projects with a goal (only with more than one goal), and per project "6 u 30 van 20 u", a bar (solid =
  tracked, striped = planned, empty = still to plan) and the two figures, in the full list's
  project heading and on the short list's project card. Blocks themselves stay the calendar's:
  Tijd only reads how much is planned. The Tijd widget shows the week's total against the goal.
  The watch has no goal (a light version).
- **Weekly goal in the appointment form** (Wim, 2026-12-15; since the redesign the Afspraak form
  with a project, which replaced the form "Nieuw tijdslot"): for a project with a weekly goal the
  form shows, under the times, "Weekdoel: daarna nog 2 u 30 in te plannen" or
  "Weekdoel: daarmee alles ingepland": what is left to plan in the block's week once this block is
  saved (the event being edited is not counted twice). Not for a whole day, a block that is already
  over, a week that isn't loaded, or once the goal is reached. The phone also shows it in an
  existing appointment's screen with a project; the PC and website only in "+". Logic:
  `goalAfterSlot` in `windows/src/lib/weekGoal.js`, Android `WeekGoal.afterBlock`.
- **What "+" makes** (Wim, 2026-12-15, redesign): every new item that can stand in the calendar:
  **Afspraak, Taak, Routine, Timer**, in that order (Tijdslot is no longer a kind of its own: an
  Afspraak with a project is a block). Timer only with time tracking set up; for a whole day only
  Afspraak, Taak and Routine. A widget's or notification's old target `new:slot` opens Afspraak.
  The plan button and dragging give something that already exists (a task, a routine, a project's
  time) a place in the calendar.
- **Afspraak with a project is a block** (Wim, 2026-12-15, redesign "Afspraak = Tijdslot",
  `docs/redesign/mobile-proposal.md` section 6; every platform). The Afspraak form (new and
  existing) asks **Project** first (Geen project, or one of the projects; not on a repeating event
  from a calendar file or a working location; a new appointment with a project offers no
  out-of-office or focus-time type). On a **new timed
  appointment** a project makes it a block: it is saved in the project's calendar for blocks (no
  Agenda choice; "This project has no calendar for blocks yet" when there is none), busy or free
  as the project says (changeable; another project starts it again from that project's setting),
  in the project's colour (no Kleur row), with the project kept on the event (`plannerProject`)
  and the weekly-goal line. Its title is optional: empty, it is named after the project. A block
  has no reminders or description of its own (its description lists its tasks); a place can be
  filled in. Picking a project on a whole-day appointment makes it timed (09:00–10:00 that day):
  a block has times. **With guests** it is a meeting with a project: also saved in the project's
  calendar (the same on every platform since 2026-12-15), in its colour and counted for the
  weekly goal; its tasks are kept as a meeting's links. **Every new timed appointment can take
  tasks** ("Taak toevoegen", before it is made; with a project only that project's tasks), with or
  without a project; they join it once it is made. An **existing event** that gets a project
  stays in its own calendar and becomes a block where it is; a time slot keeps a project (no
  Geen). Changing a time slot's project renames it only when its title was the old project's name
  or empty. The watch's new appointment has an optional Project row too (see "Wear OS watch app").
- **Routines** (Wim, 2026-12-13/14; mockups and review in project files `routines/`). Things done
  again and again (medication, vitamins, plants, a backup), never shown among tasks. Stored only in
  the person's own Notion, in two databases Planner makes under Instellingen › Koppelingen › Notion
  › **Routines** (the `routines` setting; Instellingen › Routines until 2026-12-15): the routines
  (properties `Naam` title, `Icoon` (a key of the icon set), `Tijden` text "08:00, 20:00",
  `Herhalen` select Elke dag / Bepaalde dagen / Om de X dagen / X keer per periode, `Dagen`
  multi-select Ma…Zo, `Om de` number, `Vanaf` date, `Aantal` number, `Periode` select Dag / Week /
  Maand, `Altijd inplannen`, `Herinneren`, `Blijven herinneren`, `Gepauzeerd` checkboxes, and
  `Project` select, see "Every routine has a project" below) and the
  log (`Naam` title, `Routine` relation, `Moment` date with time when the moment has one and, for a
  planned moment with a length, its end, `Status`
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
  day with `Aantal` (each +1 adds one). Missed moments are never stored: a moment is missed on a
  past day, or 60 minutes after its time, or once the next moment of the day has come; a planned
  (Ingepland) page whose time has passed without being ticked off is missed too.
  **Every routine has a project** (Wim, 2026-12-15, redesign step 3, `docs/redesign/step3.md`;
  replaces the categories of 2026-12-14): the routines database's select column **`Project`** (in
  the database's language: nl Project, en Project, de Projekt, fr Projet, es Proyecto, it Progetto)
  holds the project's **name**; a routine belongs to the project whose name matches (trimmed, in any
  case). The routine form's **Project** field is required: the projects in project order, with Nieuw
  project. A routine takes its project's colour (its icon too, everywhere) and routines sort by the
  project order, then by `routineOrder` within the project, then by name; a routine whose project
  is unknown ("Zonder project") comes last. **Renaming a project** rewrites the `Project` value of
  its routines in Notion; **deleting a project** with routines first asks which project they move
  to (or a new one), since a routine can't be left without one. Before the one-time move a
  routine's project is read from the old column `Categorie` (in any of the six languages).
  **Planned moments are log pages** (Wim, 2026-12-15, redesign step 3; reversing "Planning is a
  Google Calendar event" of 2026-12-14): planning a routine (a drag, the Planning card, "+" at a
  picked time, Tijd blokkeren's routine, the MCP server's `plan_routine`) makes a log page with
  status **Ingepland** whose `Moment` holds the day, or the start and, when timed, the end; moving
  it changes that date and clearing it archives the page, as a Notion task keeps its planning in
  Notion. Nothing about routines is written to Google Calendar or the planning document. A
  moment's length is the routine's own **Duur** (an optional Notion number column in the app's
  language, added on first need), else its project's `routineMinutes`, else 15 minutes; there is
  no busy/free per moment any more. **Altijd inplannen** routines show their fixed times in
  Planner's calendar on every due day, computed, never stored. Windows/web `lib/routines.js`
  (`calendarMoments`, `planChanges`), Android `Routines.kt`.
  **Ticking off uses up the period's plan**: Gedaan (or a count routine's +1) turns one of the
  routine's Ingepland pages of the current period into **Gedaan**, dated at the moment it was
  ticked off: today's earliest open one first, else the period's earliest open one (a count
  routine's day, week or month; a fixed-moment routine's period is the day; a whole-day page
  counts as the start of its day). Only without one is a new Gedaan page made. Overslaan on a
  planned moment turns that page into **Overgeslagen**. Ongedaan maken puts the page back to
  Ingepland with its old date. Windows/web `planToUseUp`, Android `Routines.planToUseUp`; the MCP
  server's `mark_routine` does the same.
  The Routines tab: **Vandaag** (today's routines with fixed moments, by first time; each moment a
  small label with its state; **Gedaan** and **Overslaan** act on the next open moment), **Per
  dag**, **Deze week**, **Deze maand** (the counted routines with a bar and "1 van 3", and +1; the
  week starts on `weekStart`) and **Gepauzeerd** (Hervatten). Gedaan, +1 and Overslaan never ask:
  a toast with Ongedaan maken. A routine's panel shows the streak (due days, or periods, fully
  done in a row; today counts once done and never breaks it; skipped days neither break nor add),
  the share done in the last 30 days (today left out), a 4-week grid and the last entries, with
  Pauzeren / Hervatten (Pauzeren keeps the history). Its fields are not on that screen (Wim,
  2026-12-14: "the main screen is only planning and history"): **Bewerken** (the pencil in the
  phone's top bar, a button in the PC/web panel) opens them on a page of their own with Opslaan,
  and Verwijderen there asks first (red) and archives the routine and every log page. Unlike a
  task, whose panel is its form, a routine's panel is for planning it. A routine can be planned
  any number of times: every drag onto the calendar adds a moment, and the Planning card lists
  every moment planned from today, each with its own day and time (no Bezet/Vrij since
  2026-12-15), a remove button
  when there are several, and **Moment toevoegen** for one more (Wim, 2026-12-14: "I can't
  schedule more than one entry"; Opslaan moves, removes and adds them, `planChanges`). "+" offers
  Routine (after Taak), also at a time picked in the calendar or on the
  all-day row (Wim, 2026-12-14): the new routine is then planned there once made; on the Routines
  tab "+" opens on it. Without the routines databases, "+" › Routine and an empty Routines list
  show **Routines instellen**, which opens Instellingen › Koppelingen › Notion. Rules: Windows/web
  `lib/routines.js`, Android `Routines.kt`, with the same cases tested in both.
  **Filter** (Wim, 2026-12-14: "filters like tasks"; since 2026-12-15 by project): the
  Routines tab has a filter button like Taken's (a dot while it leaves something out), kept on
  this device: **Groeperen** Periode (the sections above) or Project (one section per project in
  project order, then routines without a known project, then Gepauzeerd), **Niet ingepland / Alle** and **Periode** (the
  same as the tab's buttons, see "Two rows of buttons on every tab"),
  **Gepauzeerde routines tonen**, and a checkbox per project that has routines; Wissen puts the
  filters back, the grouping stays. The category filter of before is not read. As Taken's filter
  does for the tasks, it also filters the Routines side list beside the
  calendar (with its own filter button); nothing left: "Geen routines met deze filters." with
  Filters wissen. The Routines widget has its own choice of projects (as a Taken widget's own
  projects), and the watch's Filter has no routine group of its own: its Projecten switches cover
  the routines too.
  **Volgorde** (Wim, 2026-12-14; since 2026-12-15 per project): the Routines section of a project's
  settings has **Volgorde** for its routines, paused ones included (from two routines). Rows move
  with up/down buttons on the PC and the website and by their drag handle (or TalkBack's up and
  down) on the phone; **Klaar** goes back. The order is synced (`routineOrder`); routines not in it
  follow by name. With the project order it is the order everywhere routines are listed: the
  Routines tab (Vandaag stays in time order, routines at the same time follow the order), the list
  beside the calendar, the widget, the watch, the filter and Claude's `list_routines`. The phone's "+" on the Routines tab shows the Routines icon with a
  small plus (as Taken's shows its own add-task icon).
  **Overzicht bovenaan** (the summary on top of Routines, Taken and Tijd, 2026-12-14) is gone
  (Wim, 2026-12-15, redesign): the totals move to the place Overzicht in a later step of the
  redesign, so the lists show no summary and Weergave has no switch for it (`showStats`, section
  3). Its counting rules stay in `lib/stats.js` (Android `Stats`) for Overzicht. The Routines list
  beside the calendar has no buttons (as Taken's there): the tab's scope applies to it.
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
  in state Ingepland, every moment of an "Altijd inplannen" routine, and a moment that was planned
  at a time of its own and then done or skipped. They look exactly like planned tasks (Wim, 2026-12-14:
  "just make it look like scheduled tasks"): a task's block with the project's colour (as a task
  takes its project's; neutral without one) and the routine's icon in place of the task icon, one
  line with name and time, without a time in the all-day row (and in the month and the Planning
  list as a planned task is). A routine moment inside a block is drawn in it, as a task is
  (section 4, "Routines in a block"). A routine's **icon takes its project's colour** everywhere
  (Routines tab, side list, calendar, widgets, watch, Volgorde; Wim, 2026-12-14), in a round tint of
  that colour (`docs/design.md`); a symbol beside the name says done (check) or skipped (cross);
  a missed one has its name in the overdue colour, as an overdue task's date, without a symbol
  (Wim, 2026-12-14: no "!", also not in the widget, on the watch or in the 4-week grid, where a
  missed day has the error fill and border); done and skipped ones fade. A planned page on a past day
  is missed. Planning: the panel next to the calendar (PC/web; the bottom sheet on the phone) has
  a segmented button **Taken | Routines** once Routines is set up (Wim, 2026-12-14: no tabs). A
  tap on either side opens the folded bottom sheet (phone) or dock (narrow website). The
  Routines side lists every active routine as a card like a task's (drag handle, icon, name, how
  often), in sections that follow the Routines grouping (Wim, 2026-12-14): per period (Vandaag,
  Per dag, Deze week, Deze maand, Niet vandaag) or per project. The Routines tab's **Niet
  ingepland / Alle** applies here (no buttons of its own, as Taken's beside the calendar): Niet ingepland hides a routine already planned in its current
  period (a moment in the calendar today, "Altijd inplannen" included; for "X keer per …" a page
  Ingepland in its day, week or month). On PC/web the Routines tab shows its sections as columns,
  as Taken's deadline columns, and choosing another main tab closes the open side panel (a form
  with unsaved changes asks first); a routine dragged from there onto the grid is planned at that time (a new Ingepland log page, see "Planned moments are log pages"), onto a day (the all-day row, a month day, a Planning day) for that day without a
  time (a moment moved to another Planning day keeps its time). A moment in the calendar drags to another time or day, and back onto the Routines side to
  leave the calendar. **Routines work as tasks** (Wim, 2026-12-14): a click or tap on a routine,
  anywhere (calendar moment, side list, Routines tab, widget, watch), opens its details, never a
  menu or a planning sheet; there is no right-click menu, as on a task. A routine's details start
  in the task panel's order (Wim, 2026-12-14: "experience should be exactly the same"): the
  name, the status (**Gedaan** / **Overgeslagen**, also for a routine that is not planned, at the
  current time; Overslaan not for a per-day count routine), the **Planning** card as a task's
  (day, time, duration, one block per planned moment; opened from a calendar moment
  that moment comes first, clearing a day or removing a block takes it out of the calendar as for
  a task, so there is no Uit de kalender button),
  then the history, then Voorraad. The day and time are saved with Opslaan. Every task card and routine card next to the
  calendar has a **calendar button** (Inplannen): it opens the details at the Planning card with
  an empty block for one more moment (the phone opens its day and time picker at once). Empty, loading and failed states of the Routines
  side use the app's empty state (icon, text, button). Each change shows a toast with
  Ongedaan maken. A per-day count routine ticked in the calendar adds one to its day and its
  planned page goes.
  "Planning is a Google Calendar event" (2026-12-14) is gone (see "Planned moments are log pages"
  above): widgets, the watch and the MCP server read the same Ingepland log pages.
  **Routine categories become projects: the one-time move** (Wim, 2026-12-15, redesign step 3,
  `docs/redesign/step3.md` section 2; every platform, the same test cases: Windows/web
  `lib/routineMove.js`, Android `data/model/RoutineMove.kt` with `repo/RoutineMover.kt`). It runs
  on the first device where the settings (`v` below 2), the routines and the calendar list are
  loaded. Each part first checks whether anything is left to do, so running it twice, or on two
  devices at once, does nothing the second time:
  1. Every category (the keys of `routines.cats` and every `Categorie` value, in the old category
     order, then by name) becomes a project. A project with that name (trimmed, any case) keeps
     everything and only takes the category's length as `routineMinutes` when it has none. Otherwise
     a new project is added at the end with id `r-<slug of the name>` (the same on every device, so
     the merge joins them), the category's colour snapped to a Google colour (else the next free
     one), its calendar and busy/free as `slotCal` / `slotFree`, its length as `routineMinutes`, no
     task sources or time tracking, and `notify: false` when the category was muted.
  2. Routines without a category: the app asks once ("Bij welk project horen je routines zonder
     categorie?", the projects and Nieuw project) and writes that project's name on them. Until it
     is answered the move stops here and asks again at the next start.
  3. The Notion column `Categorie` (in any of the six languages) is renamed to `Project` in the
     database's language; without such a column a select `Project` is added when the first value is
     written.
  4. Every Google event of a routine (private property `plannerRoutine`, in every calendar a
     category used): single moments ending today or later become Ingepland log pages (unless one
     already holds that moment); the `plannerRoutineAt` series (Altijd inplannen) need nothing.
     Then every such event, past ones and series too, is deleted (404/410 counts as done).
  5. The settings: colours snapped to Google's (section 3), `routines.cats`, `routineCatOrder` and
     `notify.routinesMuted` removed, `v: 2`. A short message says "Routinecategorieën zijn nu
     projecten"; no other dialog.
  **Tijd blokkeren** (Wim, 2026-12-15, redesign step 3; en Block time, de Zeit blocken, fr Bloquer
  du temps, es Bloquear tiempo, it Blocca tempo): a planned task or routine moment with a time has
  it in its menu (PC right-click, phone long press) and panel. It makes a block of the item's
  project at exactly its start and end, in the project's calendar for blocks with its busy/free,
  with the item inside, and shows the usual block toast (Ongedaan maken). Not offered when the item
  is already in a block (or a task linked to a meeting), has no project, or is done. Windows/web
  `blockTimeOf` / `blockTime` (store), Android `TimeBlock`.
  **Reminders** (Wim, 2026-12-13/14): a routine with Herinneren reminds at each of its times
  that is still open or planned (and at a moment planned at another time or day), with Blijven
  herinneren again every 30 minutes for the rest of the day (Wim, 2026-12-14; until midnight, or
  until the routine's next open moment that day takes over), until it is done or skipped. Each
  new reminder takes the place of the earlier notification of the same moment (phone, watch,
  Windows and website), so only the newest shows; a combined one goes only when the new one covers
  all its routines (Wim, 2026-12-14). On the phone
  the notification (own channel "Routines" with the Repeat icon, in the tasks bundle) has **Gedaan**, **Later** (15 minutes, like every snooze)
  and **Overslaan**, without a question first; a tap opens the routine, as a task's reminder opens
  the task. The watch shows the
  same reminder from the phone's list (no buttons, like the watch's other reminders). Windows and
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
  before the phone first saw the link. Each training or session long enough counts once per routine
  on the day it started (sleep on the day you woke up), steps once per day when the goal is reached,
  water once per full amount: a "X keer per …" routine gets +1 per unit on that day's log page, a
  fixed-moment routine gets the day's first open moment Gedaan (nothing when every moment is done or
  skipped). The log page keeps the Health Connect record ids in its optional `Health Connect`
  column (newest within Notion's limit) and is named after what counted ("Hardlopen, 32 min",
  "10.412 stappen"). What counted is remembered on the phone for 7 days and by the ids on the log
  page, so a tick undone in Planner or a session deleted in Health Connect never counts again. Each
  automatic tick shows a toast "Sporten +1: Hardlopen, 32 min" with Ongedaan maken; a heart marks
  automatic ticks on the Routines tab and in a routine's history (**Health Connect · …** or
  **Zelf**, on every platform). Permissions are asked only for the kind a routine is linked to,
  when it is linked. Instellingen › Koppelingen › **Health Connect** (phone only; under Instellingen ›
  Routines until 2026-12-15): connected or not,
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
  this in the project colour ("Samen in een blok"). A new slot starts at the earliest task and
  lasts as long as its tasks together. After that only you change its length (Wim, 2026-12-08): a
  task joining or leaving a slot never makes it longer or shorter ("Lengte aanpassen aan de taken"
  in the block menu fits it to its tasks). With one task left the slot turns back into that planned
  task, for its own length (unknown: the slot's). However a task joins a slot (dropped on it, its
  "Taak toevoegen" row, the new slot form), it is planned at the slot's times, so Taken's Niet
  ingepland no longer lists it (Wim, 2026-12-11: the PC planned only a task moved within its slot). So a short slot still shows all its tasks (both
  apps, same rule: `chipLayout` / `ChipLayout`): with room for every task and the time, one task per
  line under the time; with room for the tasks only, the time goes; with more tasks than lines,
  they share the lines side by side, equally wide (the first lines take one more, a chip sharing
  its line drops its handle to keep its title); with no line under the title, they share the
  title's line. A task dropped there lands where the chips are drawn. Tasks of different projects never merge: a
  task dropped on a slot of another project is planned there as a block of its own. The slot's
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
  meeting notes (`notes`, section 3; Instellingen → project → Vergaderverslagen; the date and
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
  custom task id such as `DEV-123`; a Google Tasks link is `tasks.google.com/task/<id>`.
  **Block menu** (Wim, 2026-12-03): right-click, the menu key or Shift+F10 on a block (PC); a
  long-press let go without moving (Android; long-press and move still drags). It holds only actions
  found nowhere else: a timed event or meeting (also read-only or repeating): **Kopiëren als blok**
  (a new block of the chosen project at the same time, in the project's calendar for blocks, the
  event untouched; named "Klonen als tijdslot" until 2026-12-03 and "Kopiëren als tijdslot" until
  2026-12-15: the only way to block time for an event you can't change); a time slot you can change
  that holds tasks: "Opsplitsen in
  taken" (the slot goes, its tasks follow one another from its start, each for its own length)
  and "Lengte aanpassen aan de taken" (its length becomes its tasks' total; "Passend maken op
  taken" until 2026-12-03). "Omzetten naar tijdslot" is gone (Wim, 2026-12-15, redesign): an event
  you can change gets a project in its form's Project field instead, and stays in its own calendar.
  Copying asks
  only the project, in the side panel (Android: a bottom sheet); it starts on the project named like
  the event, else the first. Each action can be undone. The same actions are in the event's own
  screen: "Meer acties" (⋯) in the side panel's footer (PC), ⋮ in the top bar (Android). A long press
  on Android counts as let go "without moving" while the finger stays within the touch slop of
  where it pressed (a wobbling finger still opens the menu).
  **Moving events to another day** (Wim, 2026-12-14, every platform): an all-day event you may
  move (writable calendar, your own event, not a birthday) drags along the all-day row of Dag and
  Week (PC: drag; Android: long-press and drag). It moves as many days as the pointer did, so a
  trip of several days picked up on its second day lands with that day under the pointer, and it
  keeps its number of days (also over a clock change). It stays all-day: the hour grid takes no
  all-day event. A timed event dropped on the all-day row keeps its times on that day. Guests are
  asked about as for any move, and the toast offers Ongedaan maken. Rules: `lib/eventMove.js`,
  Android `EventMove.kt`, tested alike. Maand and Planning keep events in place.
  **Changing an end by dragging** (Wim, 2026-12-03): the bottom edge of an event or slot you may
  change (writable calendar, you organise it) drags to a new end in quarter hours, at least a
  quarter after its start; it keeps its start, and guests are asked about as for a move. PC: drag
  the block's bottom edge (a small bar shows on hover). Android: a long press let go selects the
  block (outlined, with its menu) and puts a round handle on its end; drag the handle. A tap
  elsewhere, Back or a finished drag lets the block go.
- **Side panel** (Windows/web; on Windows' Mica a rounded card inside the content frame, and Taken's filter on the Kalender tab exactly on top of the tasks sidebar it belongs to, Wim 2026-12-04) or full screen (Android) for an event (Afspraak: Project first, then title, time, calendar, free/busy; a block's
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
  and end, Blok, Afspraak); the rows inside are called "Dag" (en Day, de Tag, fr Jour, es Día,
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
  2026-12-05); the new-task form calls its list picker **Project**. "Blok" ("Tijdslot" until 2026-12-15) lists the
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
  Google Calendar): the "+" in the top bar (Windows/web) or the + button (Android) is the only
  place to create: **Afspraak · Taak · Routine · Timer** (since 2026-12-15; Tijdslot is an Afspraak
  with a project, see "What "+" makes"; Timer only when Notion is connected and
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
  their own in their bar: the top bar's "+" opens on Taak or Timer there. A
  click or tap on an hour in the hour column opens it at that hour on the
  first day shown; one on a free part of the all-day row (or its label beside it) opens it for
  that whole day, with only Afspraak (an all-day event), Taak (planned for that day) and Routine. In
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
  appointment, a block or a timer does (Wim, 2026-12-05); a failure shows and keeps the form.
  Afspraak holds the same fields as the event's own panel on every platform (2026-12-09,
  phone and PC alike): its description (not for a block) and its tasks ("Taken in dit blok" for a
  block, "Taken voor deze afspraak" otherwise; picked and ordered before it is made; they join it
  once it exists; see "Afspraak with a project is a block"). Timer:
  omschrijving, project (also Toggl projects), the linked task (an open Notion task of the project,
  in the default task order; its title fills an empty omschrijving; Wim, 2026-12-05), the day and its times,
  opdracht and extra fields (not for Toggl), filled with their default values; the same on every
  platform. The day and times are given the way an appointment's and a task's are (Wim,
  2026-12-06): Windows/web the appointment's Datum / Start / Einde fields, Android one row without a
  label ("zo 6 dec, 12:17–13:00", no "Wanneer") with the task planning's picker. Start shows today and the current time until changed (a
  past day starts the timer then, never later than now); Einde stays empty. Without an end the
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
  (2026-12-04). The Te plannen sheet on Plannen is down at its peek again whenever Plannen comes back
  after another place, Settings or Search, and when Plannen is tapped on Plannen (Wim, 2026-12-04).
  Back with the Te plannen sheet pulled up folds it down to its peek, before any other step back
  (Wim, 2026-12-07; PC/web under 900 px too: Back and Esc).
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
- **Timer**: header chip with running time + stop (Notion or Toggl); start from task card/panel
  play button or with "+" → Timer. A Notion time entry runs only while its status is the
  project's running value (`time.running`); an entry with another status, or none, is a stopped
  entry, also without an end (it then takes no time). The same on every platform (2026-12-03).
- **Tijd** (Wim, 2026-12-03, every platform): a board with a column (Android: a block) per project
  that tracks time, in the order of Settings, entries without a project last. Above it the tab's
  period row and the list's row (Niet gefactureerd / Alle, filter button), see "Two rows of
  buttons on every tab"; the period is kept on the device (no separate
  total any more, Wim 2026-12-14). Toggl gives at most about three months back, so Alle shows Toggl entries of the last 89
  days. Each column shows the project colour, name and
  total, and its entries (running first, then newest first) with description, a Notion or Toggl
  mark, date, start–end ("nu" while running), duration and the actions: stop when running, else ▶
  (start again), open (with the "Openen in Notion" switch) and delete (with the delete switch). Entries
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
  (Groeperen › Project), project group of Routines (Groeperen › Project, Gepauzeerd
  included; by category until 2026-12-15) and project block of Tijd folds shut or open with a tap on its heading, a chevron at
  its end, as Tijd's blocks (#170). Since the audit of 2026-12-15 every grouping folds (Taken's deadline columns, Routines' period sections too), every heading shows its count (Tijd: its total), headings stick to the top while their group scrolls (phone), and a screen reader hears whether a group is open. The same groups beside the calendar (Taken's and Routines' side
  list or bottom sheet, the PC's Recent per project) share the choice with their tab. Kept on this
  device per list by key (`p:<project id>`, also for Routines' project groups; `paused`): Windows/web
  `device.tasksCollapsed`, `routinesCollapsed`, `timeCollapsed`; Android `tasks_collapsed`,
  `routines_collapsed`, `time_collapsed`. Deadline and period groups don't fold.
- **Vernieuwen** (Windows and web, top bar, as Time Tracker's refresh): takes the sign-ins from the
  server again and loads the calendar list, events, tasks, time entries, Toggl and Recent at once
  (the 60 s poll loads events, time entries and Recent only).
- **Mini-timer** (Windows only, not the website; Wim 2026-11-29, as Time Tracker's mini window): the
  same window shrinks to a small timer (340×620: refresh, back to the full window, the running timer,
  "Nieuwe timer" while none runs (it opens the new-timer form full width), Lopende timers and Recent), from the top-bar button or the tray menu.
  Since the redesign (2026-12-15, step 6) it is **Mini Vandaag**: the same timer card on top, then
  the tasks of the block going on now (Vandaag's Nu, with ✓ and ▶) and the next item of today
  (`MiniToday` in `components/Places.jsx`). "Mini-timer altijd
  bovenop" (Settings › Windows, device-only, on by default; the key is unchanged) keeps it above other windows.
  The **tray menu**: Planner openen · Vandaag · (the timer line) · Timer starten / stoppen · Mini
  Vandaag · Nieuwe afspraak · Nieuwe taak · Start bij aanmelden · Afsluiten; the jump list has
  Vandaag, Timer starten / stoppen, Nieuwe afspraak and Nieuwe taak. The mini
  size and position are remembered on this PC. On Windows 11 (build 22621+) the window uses Mica.
- **Settings** (Wim, 2026-12-15, redesign `docs/redesign/mobile-proposal.md` section 7; replaces
  the groups of 2026-12-14): **Instellingen is for the app, the project's own page for the
  project.** One list without groups, phone and PC/web alike, in this order:
  **Koppelingen** (named Accounts until 2026-12-15: Google, Notion, ClickUp and Toggl Track:
  connect / disconnect / status, Notion's "Pagina's kiezen" while connected, a Google account's
  Google Tasks (geavanceerd); under Notion a part **Routines**: the routines database and log, with
  "Databases aanmaken in Notion" while there are none and "Bestaande database koppelen"; on the
  phone a row **Health Connect** of its own); **Agenda's** (on, colour, compact, order; see "Shared calendars"
  below); **Projecten**; **Meldingen**; (the Routines row is gone since step 3 of the redesign:
  its databases and Health Connect are in Koppelingen, its order on each project); **Weergave**; **AI-assistenten**; **Back-up** (Exporteren, Importeren). The PC and
  the website (not a phone-sized window) also have **Agendasynchronisatie**, the Windows app
  **Windows**. Each row's line under it shows its current state.
  **Weergave** holds everything about how the app looks: theme (Android 12+ also "Dynamische
  kleuren", device-only, off by default), language, date and time format, **Startscherm** (Vandaag
  or Plannen, `home`), then a section **Agenda** (formerly the page Kalenderweergave: week start
  (any weekday), default view (synced; the phone too since 2026-12-09, it opens there until a view
  is picked on that device), hours) and a section **Tijdregistraties** (the switches 'Knop "Openen
  in Notion" tonen' and "Verwijderknop tonen bij tijdregistraties", formerly on Tijdregistratie).
  No sync status line. The pages Tijdsloten, Takenbronnen, Tijdregistratie and Kalenderweergave
  and the switch Overzicht bovenaan are gone.
  **Projecten** lists the projects (colour and what each holds), **Volgorde** and **Nieuw project**,
  which asks only a name and a colour (phone: a sheet with Maken; PC/web: a row under the list with
  Project toevoegen), then opens the new project's page; the first-run setup on the phone uses the
  same sheet. **A project's page** is one page that saves by
  itself, in the app's order: Naam and Kleur; **Agenda** (Agenda voor blokken, Tonen als
  Bezet / Vrij); **Taken** (its task sources and the buttons to add one); **Routines** (only once
  it has routines: **Duur van een routinemoment**, `routineMinutes`, 5–240 min, and from two routines
  **Volgorde**); **Tijd** (time tracking in
  Notion or Toggl Track, and once it tracks time its Weekdoel); **Vergaderverslagen**;
  **Meldingen** (one switch, "Taken, timers en routines": its tasks' reminders, its long-running
  timer and its routines' reminders; it moved here from Meldingen, see "Per calendar and per
  project"); then **Project verwijderen** (asks first; a project with routines asks which project
  they move to). Renaming a project also renames it on its routines in Notion. A project may have no task sources and no time tracking. Forward opens a page at its top. Back (the phone's system or predictive back, Esc or the back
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
- **Dagregel** (the day line; Wim, 2026-12-09, option A of the mockups; redesigned 2026-12-10;
  Windows, web, Android, widgets and watch alike). All-day events of compact calendars, a whole day
  out of office and the working location are not blocks: they show on one quiet line at the date,
  an icon and a name in the secondary text colour (supporting text, not chips: chips are actions in
  Material). **Compact calendars:** any calendar can be compact, from its own page in Settings ›
  Agenda's (tap a calendar: its colour, "Compact tonen" and, when on, a choice from the icon set; by
  default a cake for Verjaardagen, a flag for Google's holiday calendars, a calendar otherwise).
  On by default for Google's holiday calendars (id ending `#holiday@group.v.calendar.google.com`)
  and the Verjaardagen calendars. Only its all-day events go on the line; its timed events stay
  blocks. **Event types:** only Google Workspace accounts have out of office and working location,
  on their primary calendar, and the Calendar API has no flag for it (Wim, 2026-12-10). So the
  account's own primary calendar whose address isn't a personal Gmail one (gmail.com,
  googlemail.com), and any calendar with such an event among the loaded events (a colleague's), has
  "Afspraaktypes compact tonen" on its page: Afwezig and Werklocatie, each a switch, on by default.
  Off: out of office becomes a striped block, the working location an ordinary all-day item.
  The page has no help text about this (Wim, 2026-12-12): its top shows a **Voorbeeld**, a sample
  day of today that follows the switches at once (phone above the switches; PC and website beside
  them when the panel is wide enough, else above): an all-day "Teamdag" goes from the all-day row to
  the calendar's icon at the date, out of office from a striped block at 11:00 to a plane, the
  working location "Thuis" from the all-day row to a house, and the meeting at 10:00 always stays
  in the grid. Logic: `compactPreview` (lib/dayLabels.js) and `DayLabels.preview`.
  Focus time (always timed) stays a block. **Settings › Agenda's** lists every calendar under its
  own Google account (Wim, 2026-12-12), each row opening its page with its show switch after a
  divider: first the ordinary calendars in the user's order, then the compact ones in the Compact
  order, each with its icon instead of the colour dot and "Compact" under its name; a calendar whose
  Afwezig or Werklocatie is compact shows their small icons before the switch. The phone's own
  calendars follow under their own heading. **Volgorde** (a button at the top of the page; the
  phone's top bar) opens one list over every account in two parts, each row naming its account
  when there are several: **Agenda's**, the ordinary calendars, in the order lists, the calendar
  filter and every calendar choice show them (`calOrder`; calendars not in it follow, your own
  before the shared ones); and **Compact**, the compact calendars with the switched-on Afwezig and
  Werklocatie of every shown calendar (subtitle: the calendar they belong to). Rows move with up/down
  buttons on the PC and the website, and by dragging their handle (or TalkBack's up and down) on
  the phone; **Klaar** goes back. The Compact order is the order of the icons everywhere. Projecten
  and Routines have the same Volgorde button and page (Wim, 2026-12-14: one way to sort). **One icon per entry of that list and day**:
  two birthdays of one calendar share its cake, out of office of two calendars are two planes
  (Wim, 2026-12-10: nothing merges automatically). Every icon takes its calendar's colour (out of
  office and working location that of the calendar they belong to); on a day before today the
  icons fade halfway to the background, as past events do. Where names show (wide columns,
  Planning), every item is its own name that opens its own event. A name that doesn't fit shows as much as fits and ends in "…", never a bare "…" (Wim, 2026-12-10). Where only icons show, each place
  has a fixed number of slots: PC week 5, PC month 4, watch 4, phone week and widgets 3, phone month
  2; with more entries a small dot follows the icons (Wim, 2026-12-12, instead of "+n", so hidden
  icons are never invisible). A column too narrow for its slots shows what fits with the dot: the
  last icon makes room for it. The phone month (and any narrow month cell on the website) draws its
  icons as small as the date's digits (12 dp, 2 dp apart; Wim, 2026-12-12), so two icons and the
  dot fit. An icon opens its
  event, or the day when it stands for several; the dot opens the day and reads "+n more" to a
  screen reader. The month leaves out the working
  location (it is on almost every day). Widgets: icons only, on the title line before the "+", and
  beside a day's heading in the lists, without the working location; the title is cut with "…"
  before the icons are. Watch: under each day's heading in Kalender, one entry as its icon and name,
  several as icons; the next-appointment complication and tile skip them. Stored in the synced
  settings (section 3): `compact`, `icon`, `away: false`, `location: false` on `cal.<id>`, each
  only where it differs from the default, and the top-level `compactOrder` once the user has
  ordered the list. Logic: `windows/src/lib/dayLabels.js`, `android/.../data/model/DayLabels.kt`.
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
  Out of office for some hours is a striped block with a plane, focus time a block with
  headphones (it takes linked tasks like any timed event); a whole day out of office and a working
  location (also when it is for some hours) are on the day line (Dagregel, above) with the place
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
  - **Afspraken** (first, Wim 2026-12-05; then Verjaardagen, Taken, Timer): switch "Afspraken en blokken" ("Afspraken en tijdsloten" until 2026-12-15), one global switch (default on). When on, Planner follows each
    event's own Google reminders (`reminders.useDefault` → that calendar's `defaultReminders`
    from `calendarList`; method `popup` only), for visible calendars only. A link "Herinneringen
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
  - **Routines** (Wim, 2026-12-14; only once routines are set up; between Taken and Timer):
    switch "Melding bij routines" (all routine reminders, the low supply included), switch
    "Melding bij bijna op" (the daily low-supply reminder). The switches per category are gone
    (2026-12-15): a project's own switch (`notify: false`) silences its routines too. A routine's
    own "Herinneren" still decides whether it reminds at all. Keys in `notify`: `routines` and
    `routineSupply` (both default true; `routinesMuted` was removed by the one-time move). Synced
    like the rest of `notify`. `notify.js` routineNotifyOn, Android `Reminders.routines`.
  - **Combined reminders** (Wim, 2026-12-14): reminders of tasks of the same project at the same
    moment (planning, overdue and deadline) come as one notification, and so do routines of the
    same project (all routines without a known project together; by category until 2026-12-15).
    Title "3 taken · <project>" / "3 routines · <project>" ("3 routines" without one), the names under it, one line each when
    expanded (Android). A count routine's and a low supply's reminder stay apart, as do events,
    birthdays and timers. Android's own notification bundles are not used for this (Android 16+
    takes an app's bundles apart from three small ones on, see `NotifyGroups`): it is one
    notification in the Taken bundle. Buttons (Android): tasks Alles voltooien (when every task can
    be completed; asks "3 taken voltooien?" first) and Morgen, with one Ongedaan maken for all;
    routines Alles gedaan, Later, Alles overslaan. A tap opens Overzicht › Alle taken for tasks and Vandaag for routines (before 2026-12-15 the Taken or Routines tab; the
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
    15 min; Taak at its planning: Timer starten (project with time tracking), Voltooien, Morgen;
    deadline or overdue: Voltooien, Morgen, Inplannen (opens the task); Timer loopt al n uur:
    Stoppen. Voltooien first turns the notification into "Taak voltooien?" (Annuleren /
    Voltooien). Morgen plans the task tomorrow: a timed planning keeps its time and length, else
    the whole day. After Voltooien or Morgen the notification says what was done with Ongedaan
    maken for 10 s; a change that fails brings the reminder back with why. Timer starten stops a
    running timer first, as ▶ does; one that needs a description or field says to open the task
    (an event's: to open the appointment).
    Windows and the website have no buttons (see `docs/decisions.md`).
    When the project requires a linked task ("Verplicht" next to Koppeling met de taak), a timer
    only starts with one: Starten on the new-timer form waits for a task, and a start without one
    (▶ on an entry without a task) says "Dit project vraagt een gekoppelde taak." Saving time with an end on
    the new-timer form needs the task as well. A timer already running and a logged entry are not
    checked: those forms have no task field.
    When the project requires a description and the timer has none, Stop opens the timer in the
    app instead (a notification can't ask for text). The notification has the project's colour,
    and follows a timer started, changed or stopped on Windows or the website within seconds
    (push, section 5).
  - **Per calendar and per project** (Wim, 2026-12-07, #176, synced): with more than one, a
    switch per calendar that is on in Settings under Afspraken (and per birthdays calendar under
    Verjaardagen), and a switch per project ("Taken, timers en routines"; under Taken on Meldingen until
    2026-12-15, now in the Meldingen section of the project's own page). A calendar switched off gives no event or
    birthday notifications; a project switched off gives none for its tasks (planning, deadline),
    its long-running timer or its routines (since 2026-12-15). Stored as `notify: false` on `cal.<id>` and on the project, written only
    when off (a missing key means on, so older apps and documents are unaffected).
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
  - Tapping a notification opens the event/task panel. Notifications are scheduled from the
    cached data and rescheduled after every refresh (Android: a periodic background refresh,
    ~30 min, plus on boot; exact alarms where allowed, else inexact). Settings are in the synced
    settings document (key `notify`), except the device's own on/off for the whole app, which is
    the system setting.
- **Android main screen and forms** (Wim, 2026-11-28: "fewer words, more icons, like Google
  Calendar"):
  - Day header: weekday and date on one line (today's date in a filled circle), logged time beside
    it or, in a narrow column, small below it. The all-day row is always there, low when no shown
    day has an all-day item, and outlined while a task is dragged; no label.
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
    "Week begint op". The month view swipes a month at a time; the
    Planning list does not swipe (it scrolls on without end).
  - Press and hold an empty spot in the day, 3-day or week grid, then drag up or down, to mark a
    time range in quarter hours (the range shows with its times); letting go opens the same choice
    as a tap (Afspraak · Taak · Routine · Timer) for that range.
  - The day, 3-day and week grid always covers 00:00-24:00, as on the PC; "Dag begint om" sets
    where it opens (today: an hour before now). Android's Settings offer only "Dag begint om": the
    PC's "Dag eindigt om" fits its hour rows to the window, and the phone keeps a fixed row height.
  - Vertical zoom (Wim, 2026-12-14): a two-finger pinch on the hour grid (phone, a touch screen on
    the website) and Ctrl + scroll or a trackpad pinch (PC, website) make the hours taller or
    shorter, from 0.4 to 4 times the normal height; the time under the fingers or the pointer stays
    in place. One level for Dag, 3 dagen and Week, kept on this device only (not synced). While
    zoomed, a small "Reset zoom" (Zoom herstellen) button beside the views goes back to the normal
    height: at the end of the phone's view row, beside the view switch on the PC, website and a wide
    Android screen. No zoom button
    otherwise; Maand, Planning and the widgets don't zoom. Planned tasks of a day show once that day's events
    are loaded, so a task inside a slot or meeting never flashes up as a loose block first. There is no side
    menu (Wim, 2026-12-03): the Kalender top bar holds a gear for
    Instellingen, which every tab's top bar has. On a phone (and the website under 600 px) the views
    (Dag, 3 dagen, Week, Maand, Planning) are a row of connected buttons under the top bar, each as
    wide as its label; when the labels don't all fit, only the chosen view keeps its label and the
    others show their icon (Android `ConnectedFit.labelsFit`, Windows `lib/viewRow.js`). The row
    slides away while the Taken sheet (website: the dock) is open and comes back when it folds down
    (Wim, 2026-12-14; it replaced the view menu). Vandaag and the Agenda filter stay icons in the top
    bar. A wide window keeps the segmented switch and a filter button. The Taken sheet on Kalender has no new-task button (new tasks go through +), and the
    Taken tab's tasks have no drag handle and can't be dragged: there is no calendar there. On a phone the top bar has no previous/next arrows (a wide window
    keeps them) and no timer button: a new timer is made with +. While the Taken sheet is pulled up the + button rides on its top edge (the sheet never slides under it) and hides once the sheet opens fully; it also hides while a panel is open.
  - Month: a chosen day without events shows "Geen afspraken" (adding goes through +), in an area
    of fixed height so the weeks above don't move.
  - Every edit screen (afspraak, blok, taak, tijdregistratie, Toggl entry, project) saves with
    "Opslaan" in a bar at the bottom of the screen, with "Verwijderen" next to it where the item can
    be deleted (Wim, 2026-12-05), as the side panel's footer on the PC. The top bar keeps close and
    the icons (open in the service, restart, stop).
  - Afspraak form (also for a block) as in Google Calendar: the Project row first (redesign,
    2026-12-15), a large title without a box ("Titel
    toevoegen"; a block without a title of its own shows its project there), then rows led by
    an icon and separated by dividers: Hele dag, start date and time, end date and time, calendar
    (dot and name) or the slot's tasks, Bezet/Beschikbaar, Locatie toevoegen (from 3 typed
    characters, after a quarter second, up to 5 Google Maps places: addresses, businesses and
    landmarks, name over the rest of the address, with "Google Maps" under the list as Google's terms
    ask; a tap writes "Name, address" as Google Calendar shows a place; free text stays possible;
    asked through the Planner server's `/places/` with one session per typing session, nothing
    stored; without the server's key there are no suggestions and the field is plain text; same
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
  - Colours (Wim, 2026-12-15, `docs/redesign/visual.md`): a project takes one of Google Calendar's
    eleven event colours (Tomaat … Grafiet, in Google's order), a calendar one of its 24 calendar
    colours, and nothing else: "Andere kleur" (hue or hex) is gone on every platform, and an old
    custom colour is snapped to the nearest Google one by the one-time move. New projects take them in the order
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
  mockups were approved in full) is eight widgets, nine with Routines (2026-12-14), ten with Project (2026-12-15). A task row in Taken, Planning and Agenda en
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
  1. **Planning** (Wim, 2026-11-28, like Google Agenda's Planning widget): everything in the next
     14 days, per day (only days with something on them); title the date (no week number since
     2026-12-09) with the day line's icons, "+"
     opens the app with the same choice as "+" there (Afspraak, Taak, Routine, Timer) in a bottom
     sheet, then that form (Wim, 2026-12-05; on every widget with a "+"); tap a day heading to open
     that day. An event shows its time with its place or "Videogesprek", and the tasks in a slot or
     meeting a line each under it; the event going on now sits in a tonal block marked "Nu" (no
     countdown that goes stale). One list that scrolls at every width (Wim, 2026-12-14: no two
     columns).
  2. **Vandaag** (Wim, 2026-12-15, redesign step 5; was **Agenda en taken**, whose receiver and
     choice of calendars and projects it keeps, so placed copies turn into it): the place Vandaag
     (`PlaceViews.today`): the Nu block (the block or appointment going on, tinted, with its open
     tasks ▶ / ■, its routine moments with Gedaan and the timer running in it; or the running timer
     alone; idle "Hierna" and the next item), today's all-day line, the rest of today in time order
     (routine moments with Gedaan, meetings, blocks with their tasks, planned tasks), then Nog te
     doen (tasks with ▶, count routines with +1) and "Te laat (n)", which opens Vandaag. One list
     that scrolls; from 4 cells wide the timeline left and Nog te doen right, each scrolling on its
     own.
  3. **Taken**: deadline-ordered list (Te laat, Vandaag, Morgen, …) like the Taken panel, with
     Taken's filters, a count per group (Te laat in the error colour) and in the title; each task
     shows its project and deadline. Play (round) starts a timer, or opens the app to switch when
     another runs; the task whose timer runs shows stop (a filled rounded square).
  4. **Nu** (redesigned 2026-12-15 as Vandaag's Nu card): running, a large ■, the project's dot
     and the description, the time so far and the block or appointment it runs in; idle, a large ▶
     (a new timer), what comes next with its time and Recent chips that start a timer again (one,
     two when wide). At 2×1 only ■ or ▶ with the time.
  5. **Dag**: today as a timeline: all-day items as chips on top, timed items at their hour
     (overlapping ones side by side), a now line. The hours are the settings' day widened to what
     is planned, cut around now when the widget is too small. From 250dp wide a strip beside it
     shows the time worked, in the projects' colours.
  6. **Week**: this week from the week start, title "Week 49". Four rows or more high, a row per
     day with how full it is, its first titles and the deadlines that day; smaller, seven small
     timelines side by side with today's date in a filled circle and a dot for deadlines.
  7. **Overzicht** (Wim, 2026-12-15, redesign step 5; was **Tijd**, whose receiver and projects
     it keeps): this week ("Deze week · 14–20 dec"), a row per project with its late tasks,
     routines done of due and its goal bar (tracked solid, planned lighter, "6 u 30 / 20 u"; the
     time tracked without a goal), a tap opening the project page; at the foot today's total with ■
     or ▶. At 2×2: the week against all goals together, routines done and late tasks, with ■ / ▶.
     Its time comes from this week's entries the phone keeps (see `docs/architecture.md`).
  8. **Maand**: this month as a grid, today in a filled circle, a ring on days with a deadline and
     a dot per item; large enough (360×330dp), the first titles instead of dots.
  9. **Routines** (Wim, 2026-12-13/14): today's routines and the counted ones ("1 van 3"), with
     the routine's icon; the ones with something left first, with the count in the title. Each
     row has one 48dp button: Gedaan (the next moment of today) or +1; a finished one shows a
     check. Grouped per project in project order ("Zonder project" last) when it shows more than
     one. The title opens Vandaag, "+" a new routine. Not set up: "Verbind
     met Notion" text that opens the app. Its own projects (categories until 2026-12-15), chosen
     when it is placed or with a long press (paused routines never show). Rules: `Routines.widgetRows`, `WidgetScope.routines`, `WidgetPlaces.routineGroups`.
  10. **Project** (Wim, 2026-12-15, redesign step 5): one project, chosen when it is placed (a long
     press picks another; not set up or removed: "Houd de widget ingedrukt om een project te
     kiezen"). Its colour dot and name (the title opens its project page), its weekly goal with
     **Blok plannen** (a new appointment with the project) and ▶ / ■ when it tracks time, its open
     tasks for today (timed first, then Nog te doen's), its late tasks and its routines of today.
     A part it doesn't have is left out; "+" makes a task, or a routine for a project with only
     routines (`WidgetPlaces.projectToday`).
  **Title targets** (redesign step 5): a widget's title opens the app at its place: Planning,
  Maand and Vandaag's day headings Plannen (`place:plan`; Dag and a day heading that day,
  `day:<date>`), Vandaag, Nu and Routines Vandaag (`place:today`), Taken Overzicht › Alle taken
  (`overview:tasks`), Overzicht Overzicht, Project its project page (`project:<id>`). "+" on a
  widget asks the four kinds; the Project widget's Blok plannen and ▶ open `new:event:<project>`
  and `new:timer:<project>`, the form with that project filled in (`NewKinds.targetProject`).
  Planned routine moments (the ones the calendar shows) are also in Planning, Vandaag
  and Dag: a one-line row with the routine's icon (in its project's colour) and time like a task, and
  a whole-day one with the all-day items; a tap opens the routine with that moment, as a task row
  opens its task (`Agenda.withRoutines`, `Routines.openTarget`). A row of the Routines widget opens
  its routine too.
  Colours (Wim, 2026-12-03): on Android 12 and later the phone's Material You colours, from the
  wallpaper; before that the app's palette. Light or dark follows the app's theme setting
  (Systeem follows the phone and switches with it at once, the running timer's text too).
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
  lost its data); the running
  timer ticks via Chronometer-style text, not by refreshing every second.
- **Wear OS watch app** (Wim, 2026-12-06: mockups approved, "Ziet er goed uit"). **Three swiped
  pages** since the redesign (Wim, 2026-12-15, step 5; before: Kalender, Taken, Routines and Tijd):
  **Vandaag** (the phone's Vandaag, worked out on the phone: the Nu block with its open tasks and
  routines and the timer when it runs in it, or "Hierna" and the next item; Straks; Nog te doen
  with tasks and routines, a tap on a routine not finished is Gedaan or +1 at once; Te laat),
  **Agenda** (the coming days from tomorrow) and **Overzicht** (Alle taken with open and late
  tasks, which opens the task list; routines done of due this week; worked today and this week;
  each project's weekly goal with a thin bar, "6 u 30 van 20 u"). Without Routines set up the
  routine parts are left out; a task's detail with Voltooien and Starten; an appointment's or
  slot's detail, read only, with what the phone's event screen shows (Wim, 2026-12-09): its project,
  day and time, calendar (colour dot and name), Beschikbaar when it shows as free, place (a tap opens
  it in Google Maps on the watch when the watch has a maps app, else plain text; Wim, 2026-12-10), video
  call, your answer to an invitation, the description (at most 300 characters), the guests (the
  first 8 and "+n") and the tasks in it, with Starten when it has a project with a Notion time
  database (Wim, 2026-12-10, "Timer from an event"); the timer with a ring for the planned time and Stoppen; Timer starten (today's and
  late tasks, then recent entries). Tiles Timer, **Nu en straks** (was Volgende afspraak: the
  block or appointment going on now, or the running timer, and the next one; a routine due now
  shows with its Gedaan button instead of the next one) and **Te doen vandaag** (was Taken
  vandaag: how many tasks and routine moments are still open today and the first ones; a task
  opens the task, a routine Vandaag);
  complications timer, next appointment, today's count ("3 te doen vandaag": open tasks and
  routine moments together, a tap opens Vandaag) and the five day and date complications Wear OS itself offers, under the same names (Wim, 2026-12-07): Date ("DO" over "24"; long, the weekday and date written out, kept from #169), Day of week ("DO"), Day and date ("DO" over "24 MEI"), Day and month ("MEI" over "24") and Time and date ("24 MEI" over the time in the watch's 12 or 24 hour clock), as Wim's screenshots of Wear OS's own show them; in capitals, each with Wear OS's own icon above it (an empty calendar page, a clock for Time and date) in the slot and in the picker; a tap opens the calendar; drawn by the watch face from its own clock so they turn at midnight; the running timer on the watch
  face (a Live Update with the time in its status chip on Wear OS 7, an Ongoing Activity on older
  Wear OS), with the project as its title, the task and "Gestart om 10:15" under it and a Stop button
  (2026-12-10); a tap opens the timer screen. Stop asks "Timer stoppen?" first, on the timer screen,
  from the tile and from the notification, so a touch by accident doesn't stop it (Wim, 2026-12-09). Then the phone checks the timer's fields with Notion itself (they may have been filled in on another device, and a timer message from the PC or website carries no extra fields) and only answers "Rond af op je telefoon" when a required field is really empty (2026-12-11). The phone's reminders show on the watch as the watch app's own notifications: a tap opens
  the appointment or task in the watch app (Wim, 2026-12-07); swiping one away clears it on both. They also come while the phone is out of reach (Wim, 2026-12-12): the phone hands the watch the coming four days' reminders with their text, the watch sets its own alarm for each and shows it at its time; when the phone's copy comes too, only the first shows (a snooze from the phone 15 minutes later shows again). A reminder whose moment has come stays on the watch for up to an hour until it has shown, also when the phone's next list (which no longer holds it) arrives first, and when one of the watch's alarms goes off every other reminder due by then that hasn't shown comes with it: the watch may hold its alarms back while it sleeps (Wim, 2026-12-14, a birthday that showed only on the phone). The phone keeps its notification of a reminder the watch has its own alarm for off the watch, so it doesn't arrive a second time when they meet again. With notifications off on the watch it sets no alarms and the phone's own come through as before. Ticking off asks for confirmation, as everywhere (Wim, 2026-12-06). The watch only shows
  what Planner on the phone sends and asks the phone to make changes; it has no sign-in and no
  network of its own. Dark only, Planner's blue, Material 3 Expressive for Wear OS (round screens).
  An invitation's page on the watch has Ja / Nee / Misschien (your answer chosen); a tap asks
  "Antwoord versturen?" as on the phone, then the phone sends it (Google mails the organizer).
  Kalender shows today and the next six days; Tijd also shows this week's logged time, only when the
  phone has the whole week loaded (Wim, 2026-12-09).
  New on the watch (Wim, 2026-12-09: "onnozel dat je wel timers kan starten maar geen events of
  taken kan maken"; stable and neat before more features): "+" at the foot of Agenda (Kalender before 2026-12-15) makes an
  appointment, at the foot of Overzicht › Alle taken a task. The title is asked at once with Wear OS's own input
  (speech or keyboard). An appointment: **Project** (Wim, 2026-12-15, redesign; only when there are
  projects: Geen project, the default, or one of the phone's projects, which the phone sends with
  their colours), Datum (today and the next two weeks), Begin (Wear OS's time
  picker in the phone's clock format; the next whole hour), Duur (15 min to 3 h, an hour, or Hele dag)
  and Agenda (the calendars you can write to and show, not birthdays or time slot calendars; the
  main account's primary first). A timed appointment with a project is a block: the phone saves it
  in the project's calendar for blocks as its own form does, so the watch then asks no Agenda.
  The watch calls a block "Blok" (its detail and screen reader label; "Tijdslot" before). A task: Project (every database or list "+" → Taak offers) and
  Datum (none, today or the next two weeks): its deadline where the list keeps one, else planned for
  that whole day. The calendar and list chosen last are remembered on the watch. Maken sends it to
  the phone, which makes it as its own forms do (busy, no guests; a Notion database's fields at their
  defaults) and confirms. Tasks in a block, places, guests and other fields stay on the phone. A task's
  detail also shows the deadline's time, its people and its notes (Google Tasks, at most 300
  characters); a planned task whose day has passed shows that day in red on today, as on the phone.
  **Filter** on the watch (Wim, 2026-12-14: "We need filters on watch, like we already have for
  widgets on phone"; set on the watch only): a Filter button at the foot of Vandaag (Kalender and Taken before 2026-12-15), with
  "6 van 8 zichtbaar", opens one list of switches: Agenda's (the calendars a widget can show, in the
  phone's order) and Projecten (the group Routinecategorieën is gone since 2026-12-15).
  What is off leaves the whole watch: its appointments and slots, its
  tasks, routines and logged time, also on the tiles and complications; the running timer always stays and
  reminders don't change. The choice is kept on the watch and handed to the phone over the Data
  Layer, also later when they meet again; the phone leaves those out before it builds what it sends,
  so the watch's limited lists go to what is shown.
- **Calendars on this phone** (Android only; Wim, 2026-11-29: "lokale agendaopslag, zonder risico
  op conflicten met de Google cloud"): a switch in Settings, Agenda's. Planner then reads the
  phone's calendars (Calendar Provider, `READ_CALENDAR`) and shows those Google doesn't already give
  (local calendars, other accounts) as read-only calendars; an event in both shows once. Planner
  never writes to the phone's calendars. Offline, a Google calendar without a cached copy falls
  back to the phone's copy. The switch is per phone; showing or hiding such a calendar and its
  colour are normal calendar settings.
- **Also in this release** (Wim, 2026-11-28: all except the Android tile/shortcuts; shortcuts added 2026-12-05):
  1. Search tasks and events, and since 2026-12-15 projects and routines (desktop Ctrl+K / Cmd+K or / opens Zoeken in the side panel; Android search bar in the top app bar).
     Events of the same title show the nearest first: upcoming and running ones from the soonest, then past ones from the latest (2026-12-11, both apps).
  2. Desktop keyboard shortcuts like Google Calendar: D/X/W/M views, T today, J/K or arrows
     prev/next, N new appointment, / or Ctrl+K search, Esc closes the panel, ? shows the list
     (since 2026-12-15 also 1/2/3 for the places; see "Three places").
  3. Recurring events: editing or deleting asks "Deze afspraak / Deze en volgende / Alle afspraken"
     (instance id vs recurringEventId). "This and following" (2026-12-03, every platform): the new
     series, from the chosen occurrence on, is inserted first; only then is the old series
     shortened with an RRULE UNTIL just before that occurrence. When shortening fails the new
     series is removed again, so no occurrence is lost or shown twice. A rule with a COUNT counts
     the whole old series, so the new series gets COUNT minus the occurrences before the split
     (counted from Google's list of the series' instances, deleted ones included), or, when that
     can't be counted, an UNTIL at the old series' last occurrence. The new series keeps the old
     one's place, guests, colour, reminders, visibility and free/busy.
  4. Confirmations and undo (Wim, 2026-12-09: "juiste vorm voor de juiste actie, consistent"), the
     same on the phone and the PC/website:
     - What can be put back gets no question but a toast/snackbar with "Ongedaan maken" (6 s):
       planning, unplanning and dragging, slot actions, a status change or completion, and saving
       an event, time slot, task or stopped time entry (it writes the old values back). Deleting a
       single event without guests also offers it (a new copy).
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
       retry helps. "Timer wisselen" says it once, "Timer gewisseld" when the new timer runs (not
       "Timer gestopt" first); ▶ on the task whose timer already runs asks nothing and says "Deze
       timer loopt al" (2026-12-11, both apps). Every timer that starts opens its own panel
       (Windows/web) or screen (Android), whatever started it: ▶ on a task or an entry, the
       new-timer form, "Timer wisselen", a Toggl timer (Wim, 2026-12-11: "Bij het starten van een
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
     the new task into it). Android share target "Delen naar Planner": shared text/link →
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
     mini window), Vandaag (Taken until 2026-12-15); then the timer: the running one as a greyed line ("Offerte · 1:05", its
     description or "Timer loopt") with Timer stoppen, or Timer starten, and Mini Vandaag (Mini-timer until 2026-12-15); then
     Nieuwe afspraak, Nieuwe taak; then Start bij aanmelden with a check mark (the same words as
     Instellingen); then Afsluiten.
  8. Shortcuts (Wim, 2026-12-05; no Quick Settings tile): the same four actions on the Android
     launcher (long press on the app icon) and in the Windows taskbar's jump list (right click),
     in the tray menu's order: Vandaag (Taken until 2026-12-15), Timer starten (Timer stoppen while one runs; on Android only
     with time tracking set up, as "+"), Nieuwe afspraak, Nieuwe taak. Never more than four, the
     most an Android launcher shows. Each opens what "+" or the place opens (the new-item
     form with that kind, Vandaag); Timer stoppen works as Stop in the app (required fields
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
  9. First run: a short guided setup, five steps since 2026-12-15 (see "First run": Google →
     Agenda's → Koppelingen → first project → Startscherm). Skippable ("Instellen overslaan"
     on Windows and the website; "Overslaan" on Android, not on its welcome step, because the phone
     app needs the Google sign-in), never shown again.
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
    their order is kept, and an account that can't be reached never holds up another. A change of a waiting item is merged into the waiting write;
    deleting an item made offline drops it. The synced settings and planning documents already
    work offline (section 3). Things that need a read first (changing "this and following" or all
    events of a series, sign-ins) still say "no connection".
  - **Sending:** on the next answer from a service, on window focus or app resume, every 60 s and
    with Vernieuwen, the queue is sent first, then everything is loaded again. Before a waiting
    change or delete the item is read: changed elsewhere **after** the change was made here, the
    other change wins and the user is told (“… is intussen elders gewijzigd. Je offline wijziging
    is niet bewaard.”); changed before, the change from here is written (only the fields it
    changes, so other fields stay). A gone item drops the change (and is told); a refused write is
    dropped and told with the service's reason; no answer, 401, 429, Google's "rate limit
    exceeded" (a 403 with reason `rateLimitExceeded` or `userRateLimitExceeded`) or a server error
    keeps it, and with it the later writes of that service and account. A write whose account is
    no longer on this device (it was disconnected) can never be sent: it is dropped and reported
    ("Het account van deze bron is niet meer verbonden."); an expired account keeps its writes,
    because it can be connected again. Signing out of the main Google account empties the queue.
    A new Google event whose first try reached Google without an answer comes back as "already
    made" (409) when it is sent again; the event is then patched with everything the waiting
    write holds, so a change made meanwhile (a new time, a title) is never lost (2026-12-07). Gone
    in Google by then, it is told as gone.
    A new item's real id replaces the temporary one in the waiting writes and in the app (tasks,
    timers, the timer chosen with "Hier verdergaan", plans and meeting links in the planning
    document). A timer started offline reaches the phones once it has its real id. A load never
    undoes a waiting change: items with a waiting write keep their local version.
  - **Showing it:** offline, or while changes wait, the refresh button becomes a cloud icon
    (Windows/web: "Offline" and the number of waiting changes; Android: the icon with a badge);
    its label says when the data was last updated and how many changes wait, and pressing it tries
    again. After sending: "Offline wijziging opgeslagen" / "N offline wijzigingen opgeslagen".

## 7. Identity

App name "Planner". Android applicationId `to.wim.planner` (debug suffix `.debug`, name
"Planner Dev"), deep link schemes `planner` / `planner-debug`. Windows appId `to.wim.planner`,
productName "Planner" (Dev build "Planner Dev"), new NSIS guid. Icon: chosen
`/mnt/project-files/planner/icon/blauw/d-kalender-taart/` (blue gradient #62C6FF → #2D7FF9 →
#1F4FD1, seed colour #2D7FF9). Brand accent for UI: #2D7FF9.

## Icon set

Routines and compact calendars pick their icon from one set of about 280 icons in seven groups
(Gezondheid & sport, Huis & gezin, Eten & drinken, Natuur & dieren, Werk & geld, Vrije tijd &
reizen, Symbolen), the same keys on every device: settings and Notion store the key. The picker
has a search field that matches the start of any word of an icon's names in the app's language
and in English (accents and case ignored; an icon whose name starts with the search comes first),
the groups ("In gebruik" first, the icons routines and compact calendars already have) and the
grid. The list lives in `windows/scripts/icon-catalog.tsv` (key, group, Material and Fluent name,
names per language); `npm run icons` writes the files both apps read from it. Widgets draw the
icon as a bitmap, the watch as the phone does. A key that is no longer known shows the default
(a calendar for a compact calendar, the repeat arrows for a routine).

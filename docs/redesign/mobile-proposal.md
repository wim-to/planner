# Redesign proposal: mobile first (draft 2, 2026-12-15)

Status: proposal for discussion. Nothing here is built. Labels are in Dutch (the app's default).
Mockup: `docs/redesign/mockup-mobile.html`.

## 0. Review of draft 1: what changed and why

| Draft 1 | Problem found in review | Draft 2 |
| --- | --- | --- |
| Routines become "a repeating task" | Wrong: a routine's Notion structure (two databases, four repeat types, moments, log, counters, supply) is much tighter than a task's | Routines stay their own kind, unchanged |
| Routine categories stay (after the correction) | Left the real overlap in place: a category already *is* a project (calendar, busy/free, colour) | **Categories become projects**, in Notion and in the settings; no old structure kept (one user) |
| "Voor een project" switch on an appointment | An appointment already has a Project field today; a switch adds a step | **The Project field is the switch**: an appointment with a project *is* a block |
| Only time slots count toward the weekly goal | With Afspraak = Tijdslot, a client meeting with the project should count too | **Every event with a project counts as planned** (decided) |
| Planning (agenda list) view removed | Weak reason; it's used for dragging across days | **Kept** |
| Full Taken board removed | Cross-project triage (all late tasks, deadline columns) would be lost | **Kept as Overzicht › Alle taken** |
| "Phone first, desktop later" | Repo rule: a feature both apps have must behave the same | **Design phone first, but each step ships on both** (open decision 1) |
| Vandaag built first, as the test | The problem is the model, not only the screens; the model changes should go first | **New order** (section 8) |

## 1. Why it feels stuck

Eight ideas overlap today:

| Idea | What it really is | Overlaps with |
| --- | --- | --- |
| Project | Colour + calendar + busy/free + task sources + time tracking + goal | Routine category |
| Routine category | Colour + calendar + busy/free + duration | Project |
| Afspraak | A Google event; can already have a project and hold tasks | Time slot |
| Tijdslot | A Google event with a project, holding tasks | Afspraak |
| Taak | Something to do once | — |
| Routine | Something to do again and again, with a log | — |
| Timer / registration | Time spent, per project | — |
| Weekly goal | Goal vs. tracked vs. planned per project | — |

Each overlap brought its own list, filter, order, settings page, widget choice and watch filter.
Three lists × three sizes × period/scope/filter/summary is the visible result.

## 2. The model after the redesign

**Five ideas, each with one job:**

1. **Project**: *what* you spend time and attention on. Everything belongs to one: tasks,
   routines, blocks, time. "Klant X", "Website", but also "Gezondheid" and "Huis" (formerly routine
   categories). A project only shows what it has: a project with only routines has no time
   tracking, no task source, no weekly goal.
2. **Taak**: something to do once (Notion, ClickUp, Google Tasks). Unchanged.
3. **Routine**: something to do again and again. Its own structure, unchanged: two Notion
   databases, four repeat types, moments, log, counters, supply, reminders, pause, Health Connect,
   streak. Only its *category* becomes its *project*.
4. **Afspraak**: anything in your Google Calendar. **With a project it is a block**: time for that
   project, it can hold tasks, it takes the project's colour and counts as planned time for the
   weekly goal. With guests it is a meeting (that may also have a project). "Tijdslot" stops being
   a separate kind.
5. **Tijd**: what you actually spent, started from a task, block or project.

What disappears as a separate concept: routine category, tijdslot, the category filter, the
category order, the category settings page, the category choice in widgets and on the watch.

## 3. The phone: three places, following the day

Bottom navigation: **Vandaag** (do it), **Plannen** (plan it), **Overzicht** (look back). Settings
and search in the top bar. One "+" in every place.

### 3.1 Vandaag

"What do I do now?" The current block with its tasks and the running timer inside it; then the
rest of today in time order (routine moments, meetings with their tasks, blocks); then what is
due today without a time (tasks, and count routines with +1); then **Te laat** folded.

Tasks and routines share the timeline but keep their own rows: a task its checkbox and ▶, a
routine its icon, today's moments as labels and its action (Gedaan, Overslaan, +1).

### 3.2 Plannen

The calendar (Dag, 3 dagen, Week, Maand, Planning) with **one sheet, "Te plannen"**, in two sizes
(peek, half). It never goes full screen: what the full board did (filters, summary, the whole
list) now lives in Overzicht › Alle taken. So there's no arrow: drag or tap the handle to switch
between the two sizes; Back folds it to peek; while something is dragged out of it, it folds and
the folded sheet is the cancel area, as now. It is **grouped by project**, and that is where the merge pays off: under each
project, its weekly-goal bar (drag the project = a new block), its unplanned tasks *and* its
routines still to plan this period. One filter: projects (and "ook ingeplande tonen").

### 3.3 Overzicht

"How am I doing?" Period (Week, Maand, Aangepast); the totals (worked, routines done); **one card
per project** showing only what that project has: goal/tracked/planned, open and late tasks,
routines done and missed, supply running low. Under the cards, in the app's order (3.7): **Alle taken** (the current Taken board, for
cross-project triage, deadline groups, filters), **Alle routines** (the current Routines board
with its filter) and **Alle registraties** (the current Tijd list, with Lopende timers, Recent and
the invoiced filter).

### 3.4 Project page

Tap a project anywhere. Header: its goal bar (if any), **Blok plannen** and **Timer starten** (if
it tracks time). Tabs, only those it has: **Taken**, **Routines**, **Tijd**, **Verslagen**. ✎ opens
its settings (task sources, calendar, busy/free, time tracking, goal, meeting notes, default
routine duration). A routine-only project like "Gezondheid" opens straight on its routines, with
Gepauzeerd at the bottom and the streaks per routine.

### 3.5 "+": four kinds instead of five

**Afspraak** (with a Project field: pick one and it is a block, saved in the project's calendar,
busy/free as the project says, with "Weekdoel: daarna nog 3 u in te plannen" and Taken toevoegen),
**Taak**, **Routine** (form unchanged; Categorie becomes Project), **Timer**.

### 3.6 Rules found in the feature review

The full check of every feature (`docs/redesign/feature-map.md`) found these gaps; this is how
they're filled:

1. **The running timer shows in all three places**, not only inside the current block on
   Vandaag. On Plannen and Overzicht it is today's timer bar, just above the navigation bar
   ("+" sits on its line, as now). On Vandaag it is drawn inside the block or task it belongs to;
   a timer without a block gets its own "Nu" card. More than one running timer: the card says
   "2 timers lopen" and opens **Lopende timers** (with "Hier verdergaan", as now).
2. **Vandaag with nothing going on** (no block, no timer): the Nu card shows the next item with
   its start, and the last two entries as chips that restart a timer (today's Recent).
3. **One top bar in every place**: title, the place's own action (Plannen: the Agenda filter;
   Overzicht: the period), then search and settings. The offline cloud and pull to refresh work
   in all three.
4. **The calendar's "Vandaag" button** (jump to today in Plannen) would clash with the Vandaag
   place. It becomes an icon button ("Naar vandaag" for screen readers), shown under the same
   rule as now (only while today is out of view).
5. **Alle routines**: next to Alle taken and Alle registraties, Overzicht gets **Alle routines**:
   every routine of every project with today's Routines filter (group by period or project,
   Niet ingepland / Alle, Periode, Gepauzeerde routines tonen, projects). The routines that are
   due neither today nor this period ("Niet vandaag") live there and on their project's page.
6. **Te laat** on Vandaag holds both: tasks whose deadline passed and tasks without a deadline
   planned on a past day (the "Gepland op …" ones), each with its red day, as the calendar does now.
7. **Every event can hold tasks**, with or without a project (as a meeting can now). A project
   adds the colour, the project's calendar for new blocks and the weekly goal.
8. **The block menu**: "Omzetten naar tijdslot" goes (setting the Project field does that);
   "Kopiëren als tijdslot" becomes **Kopiëren als blok** (still the only way for an event you
   can't change); "Opsplitsen in taken" and "Lengte aanpassen aan de taken" stay.
9. **Coming back after 10 minutes** goes to the start screen (Weergave › Startscherm) on today,
   instead of always to the calendar.
10. **Everything that opened a list from outside** (widgets, launcher shortcuts, notifications,
    the watch, the tray) gets a new target:

    | Opened today | Opens after |
    | --- | --- |
    | Taken, full | Overzicht › Alle taken |
    | Tijd, full | Overzicht |
    | Routines, full | Vandaag |
    | Calendar | Plannen |
    | A day (`day:`) | Plannen on that day |

    Launcher shortcuts and the Windows jump list: **Vandaag**, Timer starten / stoppen, Nieuwe
    afspraak, Nieuwe taak ("Taken" becomes "Vandaag").
11. **First-run setup** follows the new model: Google → Agenda's → Koppelingen (Notion, ClickUp,
    and optionally the routines databases) → first project (name, colour, calendar; a task
    source is optional) → Startscherm.
12. **Search** also finds projects (opens the project page) and routines (opens the routine),
    besides tasks and events.

### 3.7 One order everywhere: Taken → Routines → Tijd

Today's rule is "Taken | Tijd | Routines, in this order everywhere"; routines came last because
they were added last. Now routines are things to do, like tasks, so the order becomes **Taken,
Routines, Tijd** (then Verslagen where it applies), on every platform:

- Overzicht: the totals (open tasks, routines done, worked), each project card's lines, and the
  rows **Alle taken, Alle routines, Alle registraties**.
- The project page's tabs (Taken, Routines, Tijd, Verslagen) and the project settings' sections
  (Agenda, Taken, Routines, Tijd, Verslagen, Meldingen).
- "+": Afspraak, Taak, Routine, Timer.
- Meldingen (Afspraken, Verjaardagen, Taken, Routines, Timer), filters, search results, the
  watch's pages and filter, the widget picker, the MCP tool list.

`docs/planner-spec.md` gets this as the new rule when the redesign is built.

### 3.8 Unchanged

The routine page and edit page, the task panel, the timer, notifications, widgets and watch
(except that the category choice becomes a project choice), sharing to Planner, search,
calendar sync, accounts.

## 4. Old → new

| Today | After |
| --- | --- |
| Calendar + list beside it | **Plannen** |
| Taken, short list | **Te plannen** sheet; today's on **Vandaag** |
| Taken, full board | **Overzicht › Alle taken**, and per project on its page |
| Routines, Vandaag section | **Vandaag** |
| Routines, Per dag / week / maand | **Vandaag** (today's counts), **Te plannen** (still to plan) |
| Routines, Gepauzeerd | **Project page › Routines** |
| Routine categories | **Projects** |
| Routine category filter and order | The **project** filter and order (one for everything) |
| Tijd, short list (goal cards) | **Overzicht** project cards |
| Tijd, full list | **Overzicht › Alle registraties**, and per project on its page |
| Summaries on top of every list | **Overzicht** |
| Tijdslot | **Afspraak with a project** (a block) |
| Instellingen › Projecten › a project | **Project page › ✎** (Instellingen keeps the list) |
| Instellingen › Routines | Gone: categories become projects, Volgorde goes to the project, the databases and Health Connect to Koppelingen (section 7) |

## 5. Routine categories → projects: how

There is one user, so there's no need to support older app versions or keep the old structure
next to the new one. The category simply *becomes* the project, in Notion and in the settings.

**New structure**

- Routines database: the select column `Categorie` is renamed to **`Project`** (in the database's
  own language: Project, Projet, Proyecto, Progetto; the names table in `lib/routineNames.js` /
  `RoutineNames.kt` changes with it). Its value is the project's name. Notion's API can rename a
  column; the options keep their names, which are already the project names after the move.
- Settings: `routines.cats` and `routineCatOrder` are **removed**. A routine's colour comes from
  its project; the order is the project order. (Calendar and busy/free no longer apply to routines:
  see "Planning a routine works like planning a task" below.)
- A project gets one new field, `routineMinutes`: the default length of a routine moment (15 when
  empty).
- A project may have no task sources and no time tracking.

**Renaming a project** with routines also rewrites the `Project` value of its routines in Notion
(one write per routine; a handful of pages). **Deleting a project** with routines asks first and
moves them to another project.

**One-time move**, built into the new version and run once, on the first device that loads both
settings and routines: each category becomes a project (name, colour, calendar, busy/free,
duration) or joins an existing project with the same name; routines without a category join a
project you choose (every routine has one); the column is renamed; `routines.cats` and `routineCatOrder` are
deleted. It checks first whether there's anything left to move, so running it twice, or on two
devices at once, does nothing the second time. A short message says it's done; no dialog.

**Weekly goal**: routine moments don't count as planned time. The goal is about working time.

**Planning a routine works like planning a task** (Wim, 2026-12-15, reversing 2026-12-14's
"Planning is a Google Calendar event"). Today a planned task only gets a time (in its source or
Planner's `planning` document) while a planned routine moment becomes a Google event; that
difference goes:

- A planned routine moment is a page in the routines log with status **Ingepland** (its date and
  time), as a Notion task keeps its planning in Notion; shown in Planner's calendar, Vandaag,
  widgets and watch like a planned task, and **not** written to Google Calendar. Ticking a routine
  off uses up a planned page of that period (it becomes Gedaan) instead of adding one (Wim,
  2026-12-15; `step3.md`). Its length: the routine's own Duur, else
  the project's `routineMinutes`, else 15 minutes.
- To block time for it, put it in a **block**, as for a task. New on both: a planned task or
  routine moment gets **Tijd blokkeren** (in its menu and panel): one tap makes a block of its
  project at exactly that time with it inside, so it shows in Google Calendar.
- **Altijd inplannen** no longer writes a recurring Google series: the routine's fixed times simply
  show in Planner's calendar every due day.
- Per-moment Bezet/Vrij goes. The project's Agenda settings (calendar, Bezet/Vrij) are only for its
  blocks.
- The one-time move turns every Google event with `plannerRoutine` (single moments and the
  `plannerRoutineAt` series) into Ingepland pages (series: nothing, the times show anyway) and
  deletes those events.
- MCP `plan_routine` writes an Ingepland page instead of an event.

## 6. Afspraak = Tijdslot: how

- The calendar recognises: a routine moment; Google's status events; **an event with a project
  (a block)**, with guests drawn as a meeting; an event without a project.
- Every block takes tasks the same way, with the same rules (moves along with the block, one block
  per task, out when planned elsewhere). Under the hood the existing storage stays: a block you
  own without guests lists its tasks in its description (as a time slot does now, also visible in
  Google Calendar); a block with guests or that you can't edit keeps its links in the planning
  document (as a meeting does now). The person never sees the difference.
- New blocks are saved in the project's calendar; an existing event that gets a project stays in
  its own calendar.
- Your existing time slots are recognised as blocks, using the rules that recognise them now
  (`plannerProject`, else the `Project:` line). No conversion of calendar events is needed.

## 7. Settings

### 7.1 What's wrong today

The hub (phone; PC and website alike) has 11 rows in 7 groups:

| Group | Rows |
| --- | --- |
| — | Accounts |
| Projecten | Projecten (→ a project: name, colour, Tijdsloten, Taakbronnen, Tijdregistratie, Vergaderverslagen) |
| Agenda | Agenda's · Kalenderweergave · **Tijdsloten** |
| Taken | **Taakbronnen** |
| Tijd | **Tijdregistratie** (two display switches, then the projects) |
| Routines | Routines (databases, **categories**, Volgorde, Health Connect) |
| Algemeen | Meldingen · Weergave · AI-assistenten (PC: Agendasynchronisatie, Windows, Back-up) |
| Back-up | Exporteren · Importeren (phone) |

1. **Every project setting has two ways in.** Tijdsloten, Taakbronnen and Tijdregistratie are
   lists of projects that open the same pages as the project itself. Three of the eleven rows are
   detours.
2. **Routine categories** have their own calendar, busy/free, colour and duration: a second
   project editor.
3. **Notifications are split by kind**: one switch per project (tasks and timers) and another
   switch per routine category, both on Meldingen, far from the project.
4. **Two display pages**: Weergave (theme, language, formats, Overzicht bovenaan) and
   Kalenderweergave (first weekday, default view, first hour). The time-entry switches ("Openen in
   Notion", "Verwijderen tonen") are display switches too, but sit on Tijdregistratie.
5. **Two project editors**: a new project uses a full-screen form with Opslaan; an existing one is
   a page that saves by itself.
6. **Overzicht bovenaan** becomes pointless: the summaries move to Overzicht.

### 7.2 Proposal: Settings for the app, the project page for the project

**Everything that belongs to a project is set on that project**, reached from the project page (✎)
or from Instellingen › Projecten: the same page either way. Instellingen keeps only what is about
the app, your accounts and your calendars.

**Instellingen** (7 rows instead of 11, no groups needed):

| Row | Holds | Line under it (current state) |
| --- | --- | --- |
| Koppelingen | Google, Notion (with the routines databases), ClickUp, Toggl, Health Connect | "Google, Notion, Toggl, Health Connect" |
| Agenda's | Which calendars show, colours, compact, order | "7 van 9" |
| Projecten | The list, **Nieuw project**, **Volgorde** (after Agenda's: a project picks one of them) | "Klant X, Website, Gezondheid +2" |
| Meldingen | Appointments, birthdays, tasks (how long before, all-day time), routines and supply, long timers | "Afspraken, taken, routines" |
| Weergave | Theme, language, date and time; **Startscherm**; the calendar's first weekday, default view and first hour; time-entry buttons | "Systeem · Nederlands" |
| AI-assistenten | As now | — |
| Back-up | Exporteren, Importeren | — |

PC only, as now: Agendasynchronisatie, Windows.

**No Routines row, as there is no Taken or Tijd row**: what is about routines is either a
connection or a project setting. **Koppelingen** (today's Accounts, renamed because Health Connect
is not an account) holds every connection, one tile per service:

- **Notion**: its accounts, Pagina's kiezen, and **Routines**: the routines database and the log,
  with "Databases aanmaken in Notion" while there are none (and "Bestaande database koppelen" for
  recovery), as on today's Routines page.
- **Health Connect** (phone): its own tile, with today's Health Connect page behind it.
- Google, ClickUp, Toggl Track: as now.

Where routines aren't set up yet, the ways in lead there: "+" › Routine and a project's empty
Routines tab show "Routines instellen", which opens Koppelingen › Notion.

**A project's settings** (one page, saves by itself, as the project page does now):

| Section | Holds | Shown |
| --- | --- | --- |
| (top) | Naam, Kleur | always |
| Agenda | The calendar for its blocks; Tonen als (Bezet / Vrij) | always |
| Taken | Taakbronnen (Notion, ClickUp, Google Tasks) | always ("Taakbron toevoegen") |
| Routines | Duur van een routinemoment; Volgorde of its routines | with routines (Volgorde from two) |
| Tijd | Tijdregistratie (Notion or Toggl, fields, rounding, invoicing); Weekdoel | always ("Tijdregistratie instellen") |
| Vergaderverslagen | The Notion database | always |
| Meldingen | One switch: its tasks, timers and routines | always |
| (bottom) | Project verwijderen (asks; its routines move to another project) | always |

**Nieuw project** asks only for a name and a colour, then opens this same page.

### 7.3 What goes, what moves

| Today | After |
| --- | --- |
| Instellingen › Tijdsloten, Taakbronnen, Tijdregistratie | Gone (detours); the parts are on the project |
| Instellingen › Routines › Categorieën | Gone; projects (section 5) |
| Instellingen › Routines › databases, Health Connect | **Koppelingen** › Notion › Routines; Koppelingen › Health Connect |
| Instellingen › Routines › Volgorde | The project's settings › Routines › Volgorde |
| Instellingen › Accounts | Renamed **Koppelingen** |
| Meldingen: switch per project, switch per routine category | One switch on each project |
| Kalenderweergave | Part of Weergave (section "Agenda") |
| Tijdregistratie's "Openen in Notion" / "Verwijderen tonen" | Weergave (section "Tijdregistraties") |
| Weergave › Overzicht bovenaan (`showStats`) | Gone (Overzicht is its own place) |
| New-project form (ProjectEditor) | Name and colour, then the project's page |
| — | **Weergave › Startscherm**: Vandaag or Plannen (new) |

**Settings data**: a new synced key `home: "today" | "plan"` (default `"today"`); `showStats`,
`routines.cats`, `routineCatOrder` and `notify.routinesMuted` are removed; a project's `notify`
now also covers its routines.

## 8. Decisions

Made (2026-12-15):

- **Weekly goal**: a meeting with a project counts as planned time.
- **Start screen**: a setting, Weergave › Startscherm (Vandaag or Plannen), default Vandaag.
- **No backward compatibility**: one user; old structures are removed, not kept alongside.
- **Every routine has a project**, always (no "Zonder project"). The move asks once which project
  the routines without a category join.
- **The Te plannen sheet** has two sizes and never goes full screen.
- **One order everywhere**: Taken → Routines → Tijd (section 3.7).
- **One pull request** for the whole redesign, every platform at once (phone, PC and website,
  watch, widgets, MCP). This overrides the repository's "one focused change per pull request"
  for this redesign, at the owner's request.
- **Data changes approved**: remove `routines.cats`, `routineCatOrder`, `showStats` and
  `notify.routinesMuted`; add `routineMinutes` and `home`; allow projects without sources; rename
  `Categorie` to `Project` in Notion. No backward compatibility.
- **Widgets**: "Agenda en taken" retires; widgets may be redesigned and added
  (`desktop-watch-widgets.md`, section 3).
- **Mini timer → mini Vandaag** (Windows) and **the weekly goal on the watch**: yes (left to
  the designer; reasons in `desktop-watch-widgets.md`).

## 9. Order of work (one pull request; built and committed in this order)

Each step is one or more commits on the same branch, every platform within the step, with the
checks run after each step so a problem shows where it came from:

1. **Afspraak = Tijdslot.** "+" loses Tijdslot; the appointment form's Project field makes a block;
   the weekly goal counts every event with a project. Small and visible.
2. **Project page + Overzicht + project settings.** Move the Tijd list, goals and summaries to
   Overzicht (Alle taken, Alle registraties); the project page with ✎; the project settings as one
   page; Instellingen loses Tijdsloten, Taakbronnen and Tijdregistratie; Nieuw project asks only
   name and colour.
3. **Routine categories → projects.** The one-time move, the renamed Notion column, the routine
   form's Project field, one project filter and order everywhere (lists, widgets, watch, MCP's
   `list_routines`), one notification switch per project.
4. **Plannen with one Te plannen sheet** grouped by project, and the bottom navigation.
5. **Vandaag**, with Weergave › Startscherm; Weergave absorbs Kalenderweergave; Overzicht
   bovenaan goes.
6. **Desktop and website layout**: the three places as a left rail; Plannen with the calendar
   and Te plannen side by side.
7. **The softer look** (`visual.md`): tints, the tonal palette on the PC and website, and only
   Google colours ("Andere kleur" goes).

The watch, widgets and MCP changes go into the step they belong to
(`desktop-watch-widgets.md`, section 5). The pull request updates `docs/planner-spec.md`,
`docs/usage.md`, `docs/design.md` and `docs/decisions.md`, and its description has the test
steps for the phone, PC, watch and widgets, step by step.

## 10. Risks

- **Size**: one pull request that touches almost every screen on every platform. CI must be
  green on all jobs before merging; the emulator flows and the Windows screenshots are run for it,
  since a change this wide can't be trusted on unit tests alone.
- **The one-time move** runs on your real Notion and settings data: it must be safe to run twice
  and tested with the same cases on both platforms. Export a settings backup (Instellingen ›
  Back-up) before installing that version.
- **Habit**: the calendar is the home of the app today. Vandaag only helps if it's where you
  naturally start; Weergave › Startscherm keeps Plannen one setting away.

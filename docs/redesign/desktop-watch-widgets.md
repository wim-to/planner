# Redesign: desktop, watch, widgets and AI tools (draft, 2026-12-15)

Follows `mobile-proposal.md` (the model, the three places, settings) and `feature-map.md`
(where every feature goes). Same model everywhere: projects hold tasks, routines, blocks and
time; three places, Vandaag, Plannen and Overzicht; Instellingen only for the app.

## 1. PC and website (Fluent 2, one React UI)

### 1.1 Layout by width

| Width | Navigation | Plannen's Te plannen | Side panels |
| --- | --- | --- | --- |
| 1200 px and up | **Navigation rail** on the left: Vandaag, Plannen, Overzicht (icon and label) | Panel on the right, 360 px, always there (a strip of icons when folded) | 420 px on the right, over Te plannen |
| 900–1199 px | Rail with icons only (labels for screen readers) | Panel, folds to a strip by default | Same |
| 600–899 px | Rail with icons only | Dock at the bottom (peek, half), as the phone | Full width |
| Under 600 px | **Bottom navigation**, as the phone | As the phone | Full width |

The top bar stays: brand, the running timer chip, search, "+", refresh/offline, mini timer
(Windows) and settings. The rail replaces today's strip, list panel and full board: there is
no full board any more.

### 1.2 Vandaag

Two columns from 900 px, one below.

- **Left, the timeline** (max 720 px): the Nu card (the current block with its tasks and the
  running timer; idle: the next item and two Recent chips), then Straks.
- **Right, what's not on the clock**: Nog te doen vandaag (tasks and count routines with +1),
  Te laat (folded), and a small day grid of today (from 1400 px) so a task can be dragged onto a
  time without leaving Vandaag.

Clicking any row opens its side panel, as now.

### 1.3 Plannen

The calendar as now (toolbar: arrows, period title with the fold-out month, the today icon,
the view switch, the Agenda filter) with **Te plannen** on the right: grouped by project
(goal bar, unplanned tasks, routines still to plan), one filter (projects, "ook ingeplande
tonen"). Dragging works as today. No board, no Taken | Tijd | Routines switch.

### 1.4 Overzicht

A dashboard that uses the width:

- Top row: the period (Week, Maand, Aangepast), then in the app's order: open and late tasks,
  routines done, worked (with the comparison).
- **Project cards in a grid** (2 columns from 900 px, 3 from 1400 px): name with the goal bar,
  then late tasks, routines done and missed (low supply), tracked and planned. A click opens the
  project page.
- **Alle taken**, **Alle routines** and **Alle registraties** open as full pages inside
  Overzicht (with Back). They are today's boards: Alle taken in deadline columns, Alle routines
  in period columns, Alle registraties per project or per day; each with its filter panel.

### 1.5 Project page

A page inside the place it was opened from (Back returns there): header with name, colour,
goal bar, **Blok plannen** and **Timer starten**; tabs Taken, Routines, Tijd, Verslagen (only
those it has); ✎ opens the project's settings in the side panel, the same page as Instellingen ›
Projecten.

### 1.6 Instellingen

The side panel as now, with the new list: Koppelingen, Agenda's, Projecten, Meldingen, Weergave,
AI-assistenten, Back-up; PC only: Agendasynchronisatie, Windows.

### 1.7 "+" and the Nieuw panel

Tabs **Afspraak · Taak · Routine · Timer**. The Afspraak tab has Project first (picking one
makes a block, with the weekly-goal line and Taken). Opens on the kind that fits the place
(feature map, "+" and creating).

### 1.8 Keyboard

New: **1 / 2 / 3** for Vandaag, Plannen, Overzicht. D, X, W, M and T switch to Plannen if
needed. N, /, Ctrl+K, Esc, ?, Alt+← as now. The ? list groups them per place.

### 1.9 Windows only

- **Tray menu**: Planner openen · **Vandaag** · (timer line) · Timer stoppen/starten ·
  Mini-timer · Nieuwe afspraak · Nieuwe taak · Start bij aanmelden · Afsluiten. ("Taken"
  becomes "Vandaag".)
- **Jump list**: Vandaag, Timer starten/stoppen, Nieuwe afspraak, Nieuwe taak.
- **Mini timer becomes "mini Vandaag"**: the running timer (or Nieuwe timer), the current
  block's tasks with ✓ and ▶, the next item, Lopende timers and Recent. Same small window,
  always on top, same setting.
- Start at login, close to tray, auto-update, .ics and webcal: unchanged.

### 1.10 Website

Same as the PC without the Windows-only parts. The installable app's shortcuts become Vandaag,
Timer starten, Nieuwe afspraak, Nieuwe taak.

## 2. Watch (Wear OS)

The watch is for **doing**, not planning: it follows Vandaag closely, keeps the coming days for
a glance, and folds Taken, Tijd and Routines into those.

### 2.1 Pages (three instead of four)

| Page | Shows | Replaces |
| --- | --- | --- |
| **Vandaag** | Nu (current block or the running timer, with Stoppen), then today in time order: routine moments (Gedaan), meetings, blocks, planned tasks; then Nog te doen (tasks, count routines with +1); Te laat. A tap opens the task, routine or appointment screen | Routines page; today's part of Kalender and Taken |
| **Agenda** | The coming days (today's Kalender page, from tomorrow on), "+" new appointment at the foot | Kalender page |
| **Overzicht** | In the app's order: **Alle taken** (a row with the open count, opening today's Taken page with its deadline groups and "+" new task), Routines gedaan, then Gewerkt vandaag / deze week and per project with a goal "6 u 30 van 20 u" with a thin bar (new on the watch) | Tijd page, Taken page |

Detail screens (task, routine, appointment, timer, start), the confirmations and the forms stay.
The new-appointment form gets an optional **Project** row (makes it a block); the new-task form
is unchanged. The Filter screen keeps calendars and projects; **Routinecategorieën goes**
(routines follow their project).

### 2.2 Tiles

| Tile | After |
| --- | --- |
| Timer | Unchanged |
| Volgende afspraak | Becomes **Nu en straks**: the current block or appointment and the next one; a routine due now shows with a Gedaan button |
| Taken vandaag | Becomes **Te doen vandaag**: tasks and routine moments still open today; a tap opens it |

### 2.3 Complications

Timer, next appointment and the five date ones: unchanged. "Tasks today" counts **tasks and
routine moments** still open today.

### 2.4 Notifications

Unchanged. Combined routine reminders group per project.

## 3. Widgets (Android)

The widgets mirror the places: one for each place, the calendar ones for Plannen, and one for a
single project. Ten instead of nine, each with one clear job.

### 3.1 The set

| Widget | Mirrors | Size (min → max) | Status |
| --- | --- | --- | --- |
| **Vandaag** | Vandaag | 3×2 → 5×5 | **New**; takes over the receiver of Agenda en taken, so a placed Agenda en taken becomes Vandaag by itself |
| **Nu** | Vandaag's Nu card | 2×1 → 5×2 | Redesigned |
| **Planning** | Plannen › Planning | 3×2 → 5×5 | Unchanged |
| **Dag**, **Week**, **Maand** | Plannen's views | as now | Unchanged |
| **Taken** | Overzicht › Alle taken | 3×2 → 5×5 | Small change |
| **Routines** | Overzicht › Alle routines (today) | 3×2 → 5×5 | Small change |
| **Overzicht** | Overzicht | 2×2 → 5×4 | **Redesigned** from Tijd; takes over its receiver |
| **Project** | A project page | 3×2 → 5×4 | **New**, set to one project |

Retired: **Agenda en taken** (its days are the Planning widget, its tasks are Vandaag's) and
**Tijd** (inside Overzicht). Because the new widgets reuse their receivers, nothing disappears
from the home screen: placed ones turn into the new widget.

### 3.2 Per widget

**Vandaag**
- Header: "Vandaag · di 15 dec", the day-line icons, "+".
- The Nu block: the current block or appointment with its tasks (✓ opens the task, ▶ / ■ for
  its timer), or the running timer alone; idle: the next item.
- Then today in time order (routine moments with **Gedaan**, meetings, blocks, planned tasks),
  then **Nog te doen** (tasks with ▶, count routines with **+1**), then "Te laat (2)", which
  opens Vandaag.
- From 4 cells wide: two columns, the timeline left and Nog te doen right, each scrolling.

**Nu**
- Running: a large ■, project dot and description, chronometer, and the current block's name.
- Idle: a large ▶ (new timer), the next item with its time, and Recent chips (1, or 2 when wide).
- 2×1 shows only ■ or ▶ with the time.

**Taken**: follows Alle taken's filters, or its own projects. Rows in deadline groups, ▶ / ■; a
tap opens the task (ticking off stays in the app, which asks first). Title opens Alle taken.

**Routines**: own **projects** instead of categories, grouped per project in the project order
when it shows more than one. **Gedaan** / **+1** as now; title opens Vandaag.

**Overzicht** (was Tijd)
- Header: "Deze week · 14–20 dec".
- One row per project, in the app's order: dot and name, then late tasks, routines "14/16", and
  the goal bar "6 u 30 / 20 u" (or the tracked time without a goal). A tap opens the project page.
- Footer: today's total and ■ with the chronometer, or ▶.
- 2×2: the week's total against all goals, routines done, late tasks, and ■ / ▶.
- Title opens Overzicht.

**Project** (new)
- Set to one project when placed (the configuration page lists projects instead of calendars).
- Header: colour dot, name, "+" (makes a task, or a routine for a project with only routines).
- The goal bar for the week, with **Blok plannen** (opens the new-block form) and ▶ / ■ for the
  project's timer, when it tracks time.
- Then the project's tasks for today and late ones (▶), its routines for today (**Gedaan**,
  **+1**), in the app's order.
- Fits "Klant X" (tasks, time, goal) and "Gezondheid" (routines only) alike; a part it doesn't
  have is left out.
- Title opens the project page.

### 3.3 Shared

- **Configuration**: calendars and projects, as now; Routines picks projects; Project picks one
  project.
- **Title taps**: Planning, Dag, Week, Maand → **Plannen** (on that day where it applies);
  Vandaag, Routines → **Vandaag**; Taken → **Alle taken**; Overzicht → **Overzicht**; Project →
  the **project page**; Nu → the timer.
- New links into the app: `place:today|plan|overview`, `overview:tasks|routines|time`,
  `project:<id>`.
- "+" in a widget's header opens the four kinds.
- Routine icons and moments in the **project** colour.

## 4. AI assistants (MCP tools)

| Tool | After |
| --- | --- |
| `list_projects` | Also returns `routine_minutes`; projects without task sources are included (no routines count: it would need Notion calls on every call) |
| `create_event`, `update_event` | New optional `project`: makes the event a block (project colour, counts toward the goal); `create_event` with a project and no calendar uses the project's calendar |
| `list_events` | Each event says its project and whether it is a block |
| `list_routines` | Filter `category` becomes `project`; each routine says its project |
| `plan_routine` | Uses the routine's **project** calendar and busy/free |
| `mark_routine`, `restock_routine`, `routine_history` | Unchanged |
| `list_calendars`, `list_tasks`, `delete_event`, timers | Unchanged |

## 5. Order of work

One pull request; these platforms come into the steps of `mobile-proposal.md`, section 9:

| Step | Phone | PC and website | Watch | Widgets | MCP |
| --- | --- | --- | --- | --- | --- |
| 1 Afspraak = Tijdslot | ✓ | ✓ (Nieuw tabs) | Project row in new appointment | "+" shows four kinds | `project` on events |
| 2 Project page, Overzicht, project settings | ✓ | ✓ (rail not yet) | Weekly goal on Overzicht | Overzicht and Project widgets; Taken title target | `list_projects` |
| 3 Categories → projects | ✓ | ✓ | Filter without categories | Routines widget projects | `list_routines`, `plan_routine` |
| 4 Plannen + navigation | ✓ (bottom nav) | ✓ (rail, Te plannen panel) | — | Title targets | — |
| 5 Vandaag + Startscherm | ✓ | ✓ (two columns, mini Vandaag) | Three pages, tiles, complication | Vandaag and Nu widgets | — |

## 6. Decisions (2026-12-15)

1. **Agenda en taken retires**; the widget set is redesigned (section 3).
2. **Mini timer → mini Vandaag** (Windows): yes. The mini timer is what stays on screen all day;
   adding the current block's tasks and the next item makes it the desktop's Vandaag without a
   second window. The timer card stays on top and the window keeps its size.
3. **Weekly goal on the watch**: yes, on the Overzicht page only (one line and a thin bar per
   project with a goal). The phone already computes it, so the watch only shows numbers; no tile
   or complication, to keep the watch light.

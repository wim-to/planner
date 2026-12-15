# Steps 4–6: the three places (build spec)

The exact rules for the phone, the PC/website, the widgets and the watch. Background:
`mobile-proposal.md` sections 3, 3.6 and 3.7, `desktop-watch-widgets.md` sections 1–3, the mockup
`mockup-mobile.html`, the look in `visual.md`. Order everywhere: Taken → Routines → Tijd.

## 1. Shared logic (pure, with the same test cases on both platforms)

Windows/web `src/lib/placeViews.js` (`places.js` is the location suggestions), Android `PlaceViews.kt` (in `android/shared` when the watch
needs it). Names of the test cases start with the section number below.

**1.1 Vandaag** `today(now, events, tasks, routines, logs, timers, settings)` returns:
- `now`: the current item: the block or appointment going on now (a block before an ordinary
  event; with two, the one that started last) with its tasks and routine moments, and the running
  timer when it belongs to it (same project, or a task inside it); else the running timer alone;
  else null. `timers` > 1 running: `runningCount`.
- `idle` (when `now` is null): the next timed item today (event, block, planned task, routine
  moment) and the last two time entries (Recent chips).
- `later`: the rest of today in time order from now: routine moments, meetings, blocks (with their
  tasks), appointments, planned timed tasks not in a block. All-day events first, as a line.
- `todo` (Nog te doen): open tasks due today or planned today without a time; count routines
  ("X keer per …") still behind in their period, with their count; fixed-moment routines of today
  without a planned page whose time is still to come are in `later` as moments, not here.
- `late` (Te laat, folded): tasks whose deadline passed, and tasks without a deadline planned on
  a past day; each with its red day. Routines missed today are not "late" (they show as missed
  on Overzicht).
- Hidden: done tasks, paused routines, events of calendars that are off, declined events.

**1.2 Te plannen** `toPlan(tasks, routines, logs, events, settings, range, showPlanned)` returns one
group per project in project order (projects with nothing to show are left out), each with:
- `goal`: the weekly-goal numbers when the project has a goal (as Tijd's goal cards now).
- `tasks`: unplanned open tasks of the project (with `showPlanned`: also planned ones), in the
  current Taken order (deadline first).
- `routines`: routines of the project still to plan in the shown period: count routines with
  fewer Ingepland/Gedaan pages than their count; fixed-moment routines without "Altijd inplannen"
  that have due days without a page. Paused ones are left out.
- A last group "Zonder project" for tasks without a project.
Filter: projects (one list, the same `projects` filter as the calendar's Agenda filter is NOT
reused: its own device-only key `planFilter`).

**1.3 Overzicht** `overview(period, …)` for Week (default), Maand, Aangepast:
- Totals in the app's order: open tasks and late tasks; routines done % and missed; worked time
  with the difference to the previous period.
- One card per project in project order, only the parts it has: late tasks and open tasks;
  routines done/due and missed, supply running low; tracked and planned against the goal (week),
  or tracked only.
- Rows: Alle taken (open, late), Alle routines (count, paused), Alle registraties (this period's
  total).

**1.4 Project page** `projectPage(project, …)`: which tabs it has, in the order Taken, Routines,
Tijd, Verslagen: Taken when it has task sources; Routines when it has routines; Tijd when it
tracks time (Notion or Toggl); Verslagen when it has a meeting-notes database. The first tab it
has opens first.

## 2. Navigation (step 4)

- Three places: **Vandaag**, **Plannen**, **Overzicht** (icons: `today`, `calendar_month`,
  `insights`). Phone: Material 3 navigation bar. PC/web: a navigation rail on the left (labels from
  1200 px, icons only below; under 600 px the bottom bar).
- Start: Weergave › Startscherm (`home`). Coming back after 10 minutes away goes to the start
  place on today.
- One top bar per place: title, the place's own action (Plannen: the Agenda filter and the view
  switch; Overzicht: the period), then search and Instellingen. "+" as now (phone: the FAB on the
  bar's line; PC: the top bar), opening the four kinds on the kind that fits the place (Plannen →
  Afspraak, Vandaag → Taak, Overzicht → Timer).
- Removed: the Taken | Tijd | Routines switch, the list sizes (small/half/full), the full boards as
  separate screens; they live on as Overzicht › Alle taken / Alle routines / Alle registraties
  (full pages with Back) and the project page's tabs.
- Keyboard (PC): 1, 2, 3 for the places; D, X, W, M, T switch to Plannen first.
- Links into the app: `place:today|plan|overview`, `overview:tasks|routines|time`,
  `project:<id>`; old ones map as in `mobile-proposal.md` 3.6 item 10. Launcher shortcuts, the
  Windows jump list and tray, and the website's manifest shortcuts: Vandaag, Timer starten /
  stoppen, Nieuwe afspraak, Nieuwe taak.
- The running timer: on Plannen and Overzicht a bar just above the navigation (phone) / the
  top-bar chip (PC); on Vandaag inside its block or its own Nu card.
- Search also finds projects (opens the project page) and routines (opens the routine).

## 3. Plannen (step 4)

- The calendar as now (Dag, 3 dagen, Week, Maand, Planning), the "Vandaag" button becomes an icon
  button "Naar vandaag" with the same show rule.
- Phone: one bottom sheet **Te plannen** (1.2), two sizes: peek (handle, title "Te plannen" and the
  count) and half. Never full screen, no arrow. Drag the handle or tap it to switch; Back folds it.
  While something is dragged out of it, it folds and the folded sheet is the cancel area (as now).
- PC/web: Te plannen as a panel on the right (360 px from 1200 px; a strip of icons when folded,
  folded by default at 900–1199 px; under 900 px the phone's sheet).
- Dragging: a task or routine onto the calendar plans it; a project's header (its goal bar) onto
  the calendar makes a block of that project (as dragging a project card does now).

## 4. Vandaag (step 5)

Phone and PC/web (two columns from 900 px: left the Nu card and Straks; right Nog te doen and Te
laat, and from 1400 px a small day grid of today to drag onto):
- **Nu card** (1.1 `now`): tinted in the project colour (visual.md rule 2); title, time left, the
  block's tasks with checkbox and ▶ / ■, its routine moments with Gedaan; the timer inside it.
  `runningCount` > 1: "2 timers lopen" opening Lopende timers. Idle: "Hierna" with the next item and
  two Recent chips (restart a timer).
- **Straks** (`later`), **Nog te doen** (`todo`, count routines with +1, tasks with ▶), **Te laat**
  (`late`, folded with its count).
- Rows open the same panels/dialogs as elsewhere. A task row: checkbox (asks first, as now), ▶. A
  routine row: its icon in a round tint, today's moments as labels, Gedaan / Overslaan / +1.

## 5. Overzicht and the project page (step 4)

- Overzicht (1.3): period switch in the top bar; the totals; project cards (phone: a list; PC: a
  grid, 2 columns from 900 px, 3 from 1400 px); then the three rows. Each card opens the project
  page; each row opens its full page (today's boards with their filters; Alle routines is today's
  Routines board with its group/scope/period filters and paused routines).
- Project page (1.4): header with name, colour dot, the goal bar (tracked solid, planned striped),
  **Blok plannen** (opens a new appointment with the project) and **Timer starten** when it
  tracks time; the tabs; ✎ opens the project's settings page (step 2's page).

## 6. Widgets (step 5)

As `desktop-watch-widgets.md` section 3: the **Vandaag** widget reuses the receiver of "Agenda en
taken" (its configuration stays: calendars and projects); **Overzicht** reuses the receiver of
Tijd; new **Project** widget (configuration: one project); **Nu** redesigned; Taken and Routines
title targets; "+" opens the four kinds. Built on 1.1 and 1.3.

## 7. Watch (step 5)

Three pages: **Vandaag** (1.1 from the phone, as WatchModel data), **Agenda** (the coming days,
from tomorrow), **Overzicht** (Alle taken row, routines done, worked today/week and the weekly goal
per project with a thin bar). Tiles: Timer; **Nu en straks** (was Volgende afspraak); **Te doen
vandaag** (was Taken vandaag; tasks and routine moments still open today). The complication
"Tasks today" counts tasks and routine moments.

## 8. Windows only (step 6)

- **Mini Vandaag** (was the mini timer): the timer card on top (as now), then the Nu block's tasks
  with ✓ and ▶ and the next item. Same window, same setting ("Mini-timer altijd bovenop" keeps its
  key).
- Tray: Planner openen · Vandaag · (timer line) · Timer stoppen/starten · Mini Vandaag · Nieuwe
  afspraak · Nieuwe taak · Start bij aanmelden · Afsluiten.

## 9. First run (step 5)

Google → Agenda's → Koppelingen (Notion, ClickUp, optionally the routines databases) → first
project (name and colour; then its page) → Startscherm.

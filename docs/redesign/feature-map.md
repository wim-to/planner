# Feature map: every feature and its home after the redesign (2026-12-15)

Built from a full inventory of `docs/planner-spec.md`, the phone app, the PC and website, the watch,
the widgets and the MCP server (about 400 features). Features are grouped where they move together.
"Unchanged" means: same behaviour, same place (or the same panel, reached from the new places).

Order everywhere: Taken → Routines → Tijd (`mobile-proposal.md`, 3.7).

Places: **Vandaag**, **Plannen**, **Overzicht** (with **Alle taken**, **Alle routines**, **Alle
registraties**), the **project page** and its **settings**, **Instellingen**, panels (task, event,
routine, timer, new), and outside the app (notifications, widgets, watch, tray, MCP).

## Calendar

| Today | After |
| --- | --- |
| Views Dag, 3 dagen, Week, Maand, Planning; view switch; arrows; swipe; fold-out month with dots; tapped day opens Dag or Planning; Back to the earlier view | **Plannen**, unchanged |
| Loading window, 60 s refresh, load ahead, load guard, loading ring | Unchanged (all three places refresh) |
| "Vandaag" button / Today FAB | Plannen, as an **icon button** (name clash with the place, review rule 4) |
| Hour grid: 24 h, Dag begint om, zoom and Zoom herstellen, now line, 15-minute snap, overlaps, all-day row, day header with logged time, past items fade | Plannen, unchanged |
| Planning view: endless list, empty days left out, month headings, drags across days | Plannen, kept (draft 1 dropped it; restored) |
| Month view: chips, "+N meer", bars, hold a day to create, drops on a day | Plannen, unchanged |
| Day line (compact calendars, out of office, working location, birthdays) | Unchanged everywhere it shows (Plannen, Vandaag's header, widgets, watch) |
| Agenda filter (hide calendars on this device) | Plannen's top bar, unchanged |
| Overdue planned tasks shown first on today, red old day | Plannen unchanged; also **Vandaag › Te laat** (review rule 6) |
| Calendars on this phone, shared calendars, read-only events, declined events hidden | Unchanged |
| Status events: out of office, focus time, working location; Soort in the form | Unchanged; Soort stays in the Afspraak form |
| Return to today after 10 minutes away | Returns to the **Startscherm** on today (rule 9) |

## Blocks, appointments and time slots

| Today | After |
| --- | --- |
| "+" › Tijdslot; slot panel; "Taken in dit tijdslot"; weekly-goal line in "Nieuw tijdslot" | **Afspraak with a project** (= block): same form, Project field first |
| What counts as a slot (marker line, project name, `plannerProject`) | Still recognised; shown as blocks |
| Event Project row and Kleur row; automatic project colour; colour precedence | Unchanged; the Project row now moves to the top of the form |
| Tasks in a slot / linked to a meeting; drag in, out, reorder; Omhoog/Omlaag; Alt+↑/↓; writable rule; drop outlines; 12 dp tolerance; "moved along" | Unchanged; one rule set for every event that holds tasks (rule 7) |
| Snapping two tasks into a slot; slot length is manual; one task left turns back into a task; different projects never merge | Unchanged, the result is called a block |
| Completed tasks in a slot (panel rows, not drawn) | Unchanged |
| Block menu: Omzetten naar tijdslot | **Gone**: set the Project field |
| Block menu: Kopiëren als tijdslot | **Kopiëren als blok** |
| Block menu: Opsplitsen in taken, Lengte aanpassen aan de taken | Unchanged |
| Weekly goal counts slots | Counts **every event with a project** (decided) |
| Kind icons: appointment, meeting, slot | Appointment; meeting (guests); block (list icon, project colour); a meeting with a project keeps the people icon in the project colour |
| Event panel: RSVP, Deelnemen, location and map, guests, reminders, description, links, recurring scope, delete with guests, Gasten mailen | Unchanged |
| Meeting notes: Verslag koppelen, Nieuw verslag | Unchanged in the event panel; also the **project page › Verslagen** tab |
| Timer from an event (▶) | Unchanged; also ▶ on the block in **Vandaag** |
| Move all-day events, resize the end, drag events | Plannen, unchanged |
| .ics import, Google/Outlook links, webcal, drop or paste links | Unchanged (they open the new-event form or the import list) |

## Tasks

| Today | After |
| --- | --- |
| Taken full board: deadline groups, group rules, card, sticky headings, folding, empty and error states | **Overzicht › Alle taken** (PC: columns, as now) |
| Taken filters: projects, service properties, status, priority, tags, people, Datum (deadline or planning), period, Niet ingepland / Alle, Groeperen, completed bucket, Wissen | **Alle taken**'s filter, unchanged; the project page's Taken tab has the same filter without Projects |
| Taken short list (to drag from) | **Plannen › Te plannen**, grouped by project |
| Today's and late tasks | **Vandaag** (Nog te doen vandaag, Te laat) |
| Ticking off ("Taak voltooien?", done status per service, pick a status, undo) | Unchanged, wherever a task shows (Vandaag, Te plannen, project page, Alle taken, widgets, watch) |
| Task panel: status, deadline, planning (day, start, end, Tijdslot, Afspraak), properties, description, ClickUp details, people, Verwijderen, linked time entries, Opslaan | Unchanged; the Planning card's "Tijdslot" row is called **Blok** |
| Inplannen (calendar) button on cards | Te plannen cards and Vandaag's "Nog te doen" rows |
| Drag a task: grid, slot, meeting, all-day row, Month, Planning, back to the list | Plannen, unchanged (back to **Te plannen**) |
| Quick add ("+" › Taak), share to Planner, new task assigned to me | Unchanged |
| Google Tasks: day-only, advanced times, repeating read-only | Unchanged; the advanced sign-in is under **Koppelingen › Google** |
| Planning kept by Planner, multi-day planning, start-only tasks | Unchanged |

## Routines

| Today | After |
| --- | --- |
| Routines tab › Vandaag (moments, Gedaan, Overslaan) | **Vandaag** timeline and "Nog te doen vandaag" |
| Routines tab › Per dag, Deze week, Deze maand (counts, +1) | **Vandaag** (today's counts) and **Te plannen** (still to plan this period) |
| Routines tab › Gepauzeerd; Niet vandaag | **Alle routines** and the **project page › Routines** |
| Routines filter (Groeperen, Niet ingepland, Periode, Gepauzeerde tonen, categories) | **Alle routines**' filter; categories become projects |
| Routines side list (cards, drag, Inplannen) | **Te plannen**, under each project |
| Routine panel: status, Planning card with several moments, streak, 30-day share, 4-week grid, history, Pauzeren/Hervatten, Voorraad, Aangevuld, Ander aantal | Unchanged |
| Edit page: repeat types, times, Altijd inplannen, Herinneren, Blijven herinneren, icon, Voorraad, Health Connect, Verwijderen | Unchanged; **Categorie becomes Project** (required) |
| "+" › Routine (also at a picked time) | Unchanged |
| Planned moment = Google event in the category's calendar; Duur; Altijd inplannen series | Same, in the **project's** calendar; Duur from the routine, else the project's `routineMinutes`, else 15 |
| Calendar moments look like planned tasks; icon in the category colour | Same, in the **project** colour |
| Missed, done and skipped marks | Unchanged |
| Routines summary (%, gemist, per category, low supply) | **Overzicht** (totals and project cards) |
| Instellingen › Routines: databases, create, link existing | **Koppelingen › Notion › Routines** |
| Instellingen › Routines › Health Connect page | **Koppelingen › Health Connect** |
| Instellingen › Routines › categories (calendar, busy/free, colour, duration) | **Project settings** (section Agenda) |
| Volgorde: categories, then routines | **Projecten › Volgorde**; routines in **project settings › Routines › Volgorde** |
| Routine order used everywhere | Unchanged, within each project |
| Health Connect auto-ticks, heart mark, history, permissions | Unchanged |
| Offline routines and queued ticks | Unchanged |

## Time

| Today | After |
| --- | --- |
| Timer chip / timer bar | Timer bar on **Plannen** and **Overzicht**; inside its block or a Nu card on **Vandaag** (rule 1) |
| New timer ("+" › Timer): description, project, Toggl, task, day and times, extra fields, log past time, range from the calendar | Unchanged |
| ▶ on a task, ▶ on an event, ▶ on a time entry | Unchanged; also on Vandaag's rows and blocks |
| Timer panel: edit running, Stoppen om, Timer weggooien, stop prompts, required fields, rounding | Unchanged |
| Timer wisselen, "Deze timer loopt al" | Unchanged |
| Lopende timers, Hier verdergaan | **Alle registraties** (top) and Vandaag's Nu card ("2 timers lopen") |
| Recent | **Alle registraties**; two chips on Vandaag's idle Nu card (rule 2) |
| Tijd board: per project, period, Niet gefactureerd, filters (status, taakstatus, Toggl tags, billable, extra fields), Groeperen Project/Datum | **Overzicht › Alle registraties**; per project on the **project page › Tijd** |
| Tijd short list: project cards with goal; drag a project = new slot | **Te plannen** project rows (drag = new block) and **Overzicht** cards |
| Weekly goal: figures, bar, summary line | **Overzicht**, **project page**, **Te plannen**, the new block form, Overzicht and Project widgets, the watch's Overzicht |
| Tijd summary (total, comparison, per project, invoiced) | **Overzicht** |
| Toggl timers and entry panel; rate limit | Unchanged |
| Time in the calendar (lane, day header) | Plannen, unchanged |

## "+" and creating

| Today | After |
| --- | --- |
| "+" › Afspraak, Tijdslot, Taak, Timer, Routine | **Afspraak, Taak, Routine, Timer** |
| Tap, drag or right-click on the empty grid; hour column; all-day row | Plannen, unchanged (offers the same four) |
| "+" opens on the list's kind (Taken → Taak, Tijd → Timer) | Vandaag → choice; Plannen → choice; Overzicht › Alle taken → Taak; Alle routines → Routine; Alle registraties → Timer; project page → Taak (or Routine on its Routines tab) |

## Search, keyboard and general

| Today | After |
| --- | --- |
| Search (tasks, events) | Every place's top bar; also **projects and routines** (rule 12) |
| Keyboard D/X/W/M, T, J/K, N, /, Ctrl+K, Esc, ?, Alt+← | Unchanged (D/X/W/M/T switch to Plannen); new **1 / 2 / 3** for the places (PC) |
| Undo, red confirmations, toasts, Wijzigingen weggooien, double-click guard, pop-ups only for questions | Unchanged |
| Offline reading, outbox, offline cloud | Unchanged, in every place's top bar |
| Load errors (one message, Opnieuw proberen) | Unchanged, per place |
| "Overzicht bovenaan" summaries on three lists | **Overzicht**; the setting goes |
| One screen with three list sizes (shut, short, full) | **Gone**: three places; Te plannen has two sizes |

## Settings

| Today | After |
| --- | --- |
| Accounts (Google main and extra, Notion, ClickUp, Toggl; sign out, disconnect, Pagina's kiezen, Google Tasks advanced) | **Koppelingen** |
| Agenda's (on/off, colour, compact, icon, Afwezig/Werklocatie, preview, order, phone calendars) | **Agenda's**, unchanged (now before Projecten) |
| Kalenderweergave (week start, default view, hours) | **Weergave › Agenda** |
| Projecten list, Volgorde, project page, new-project form | **Projecten** → the project's settings (one page); Nieuw project asks name and colour |
| Tijdsloten (slot calendar, busy/free) | **Project settings › Agenda** |
| Takenbronnen (Notion, ClickUp, Google Tasks; planning/deadline, mine, open only, done status) | **Project settings › Taakbronnen** |
| Tijdregistratie (Notion or Toggl, fields, rounding, required, extra fields, invoiced, weekly goal) | **Project settings › Tijdregistratie** |
| "Openen in Notion" / "Verwijderen tonen" | **Weergave › Tijdregistraties** |
| Vergaderverslagen | **Project settings** |
| Routines page | Split: Koppelingen, project settings (rows above) |
| Meldingen: events (per calendar), birthdays, tasks (lead, all-day time), per-project switches, routines, supply, per-category mutes, long-running timer | **Meldingen** keeps the kinds; per project and per category become **one switch in project settings** |
| Weergave (theme, dynamic colour, language, date and time formats, Overzicht bovenaan) | **Weergave**, plus **Startscherm**; Overzicht bovenaan goes |
| AI-assistenten, Back-up | Unchanged |
| Agendasynchronisatie, Windows (PC) | Unchanged |
| First-run setup | New order (rule 11) |

## Notifications

| Today | After |
| --- | --- |
| Event, birthday, task, deadline, overdue, routine, count routine, supply, long-timer reminders; combined reminders; bundles | Unchanged (combined routines group per **project**) |
| Buttons: Deelnemen, Timer starten, Route, Snooze, Voltooien, Morgen, Inplannen, Stop, Gedaan, Later, Overslaan, +1, Alles …; undo for 10 s | Unchanged |
| Running timer notification, Live Update, push from PC | Unchanged |
| A tap opens the item | Unchanged; list targets follow rule 10 |

## Outside the app

| Today | After |
| --- | --- |
| Widgets | See `desktop-watch-widgets.md`, section 3 |
| Watch | See `desktop-watch-widgets.md`, section 2 |
| Launcher shortcuts, jump list, website app shortcuts | Vandaag, Timer starten/stoppen, Nieuwe afspraak, Nieuwe taak |
| Tray, mini timer, start at login, close to tray, auto-update, .ics association | See `desktop-watch-widgets.md`, section 1 |
| MCP tools | See `desktop-watch-widgets.md`, section 4 |

## Result

Every feature has a home. Nothing is dropped except what the redesign replaces on purpose:
the three list sizes, the Tijdslot kind and "Omzetten naar tijdslot", routine categories (as
projects now), the Instellingen detours, and Overzicht bovenaan.

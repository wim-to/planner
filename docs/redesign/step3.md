# Step 3: routine categories become projects; routines planned like tasks (build spec)

The exact rules for the phone, the PC/website and the MCP server. Every platform implements them
the same way, with the same unit-test cases. Background: `mobile-proposal.md` sections 5 and 7.

## 1. Data

**Settings document**
- Removed: `routines.cats`, `routineCatOrder`, `notify.routinesMuted`.
- Project gets `routineMinutes?: number` (default length of a routine moment; empty = 15).
- `v` becomes **2** once the one-time move (section 2) has finished. Apps read `v` 1 or missing as
  "move not done yet".
- Colours: a project's `color` and a calendar's `cal[id].color` must be Google colours (project:
  the 11 event colours; calendar: Google's 24 calendar colours). The move snaps others to the
  nearest one (same distance function as the existing "nearest Google event colour").

**Notion routines database**
- The select column `Categorie` is renamed to **`Project`** in the database's language:
  nl Project, en Project, de Projekt, fr Projet, es Proyecto, it Progetto (the names table in
  `windows/src/lib/routineNames.js` / Android `RoutineNames.kt` changes with it). Its value is the
  project's **name**. A routine's project = the project whose name matches (trimmed,
  case-insensitive). Every routine has one.

**Planning document**
- New `routinePlans: { "<routineId>": [ {ps, pe}, … ] }`: planned routine moments, kept by
  Planner (routine id = Notion page id without dashes, as in `routineOrder`; `ps`/`pe` the same
  format as `plans`). A list is one value for the three-way merge (as `sources`).
- Prune like `plans`: moments that ended more than 90 days ago go.

## 2. The one-time move

Runs on the first device where settings (`v` < 2), the routines (loaded from Notion) and the
calendar list are loaded. Each part first checks whether there is anything to do, so running it
twice, or on two devices at once, does nothing the second time.

1. **Categories → projects.** For every category name (the keys of `routines.cats` except `""`, and
   every `Categorie` value on a routine), in `routineCatOrder` order then name order:
   - A project with that name (trimmed, case-insensitive) exists: it keeps everything; it only
     gets `routineMinutes` from the category's `minutes` when it has none.
   - Otherwise a new project, appended at the end: `id` = `"r-" + slug(name)` (lowercase,
     a–z0–9 and `-`; the same on every device, so two devices make the same project and the
     merge joins them), `name`, `color` = the category's colour snapped (else the next free Google
     colour), `slotCal` = the category's `cal`, `slotFree` = the category's `free`,
     `routineMinutes` = its `minutes`, `sources: []`, `time: null`, and `notify: false` if the
     category was in `notify.routinesMuted`.
2. **Routines without a category**: the app asks once, in a dialog listing the projects ("Bij welk
   project horen je routines zonder categorie?", with Nieuw project), and writes that project's
   name on them. Until answered the move stops here (and asks again next start).
3. **The column**: rename `Categorie` (in any of the six languages) to `Project` in the database's
   language (Notion PATCH database properties `{ "<old>": { "name": "<new>" } }`). Skipped when
   there is no such column. If there was no column at all, add a select `Project` when the first
   value is written.
4. **Routine events → Planner**: for every routine, list the events with private extended
   property `plannerRoutine=<id>` (Google `privateExtendedProperty`) in every calendar that held
   routine moments (the `cal` of every category and `""`). Single moments that end today or later
   become `routinePlans` entries (their start and end); the `plannerRoutineAt` series (Altijd
   inplannen) need nothing (their times show anyway). Then **every** event with `plannerRoutine`
   (past ones too, and the series) is deleted. 404/410 on delete counts as done.
5. **Settings**: snap the colours (section 1), remove `routines.cats`, `routineCatOrder`,
   `notify.routinesMuted`, set `v: 2`. A short message: "Routinecategorieën zijn nu projecten"
   (all six languages). No other dialog.

Logic in plain modules with tests (Windows/web `lib/routineMove.js`, Android
`data/model/RoutineMove.kt`): given settings, routines and found events, return the new
settings, the Notion writes, the `routinePlans` additions and the events to delete. Same test cases
on both platforms.

## 3. Behaviour after the move

- **Colour and order**: a routine takes its project's colour; routines sort by project order, then
  `routineOrder` within the project.
- **Notifications**: a project's `notify: false` silences its tasks, timers **and** routines. The
  Meldingen page loses the per-category switches.
- **Routine form**: Categorie → **Project** (required; picker of projects in project order, with
  Nieuw project). Writes the project's name to the `Project` column.
- **Renaming a project** rewrites the `Project` value of its routines in Notion. **Deleting a
  project** with routines asks which project they move to (they can't be left without one).
- **Settings**: the Routines row in Instellingen goes.
  - Koppelingen › Notion gets a **Routines** part: the routines database and log (today's
    Routines page's database part, with "Databases aanmaken in Notion" while there are none and
    "Bestaande database koppelen").
  - Koppelingen › **Health Connect** (phone): its own row, today's Health Connect page.
  - A project's settings get a **Routines** section between Taken and Tijd, shown when it has
    routines: **Duur van een routinemoment** (`routineMinutes`; 5–240 min) and **Volgorde**
    (its routines, from two).
  - "+" › Routine and an empty Routines list without databases show **Routines instellen**,
    opening Koppelingen › Notion.
- **Filters**: every routine category filter becomes the project filter (lists, widgets, watch).
  The Routines widget's own choice is projects. The watch's Filter loses Routinecategorieën.
- **Planning a routine** (drag, the Planning card, "+", MCP) adds a moment to `routinePlans`;
  moving or clearing changes it. Nothing is written to Google Calendar. A moment's length: the
  routine's own Duur, else its project's `routineMinutes`, else 15. Per-moment Bezet/Vrij goes.
- **Altijd inplannen** routines show their fixed times in Planner's calendar on every due day,
  computed, not stored.
- **Calendar**: routine moments come from `routinePlans` and Altijd inplannen, drawn as now (like
  a planned task, in the project's colour). The `plannerRoutine` event kind goes from the event
  recogniser.
- **Reminders**: as now, from these moments.
- **Weekly goal**: routine moments don't count; a block does (whatever is in it).

## 4. Tijd blokkeren

A planned task or routine moment (timed) gets **Tijd blokkeren** in its menu and panel (nl
"Tijd blokkeren", en "Block time", de "Zeit blocken", fr "Bloquer du temps", es "Bloquear tiempo",
it "Blocca tempo"). It makes a block of its project at exactly its start and end, in the
project's calendar with its busy/free, with the item inside, and shows the usual block toast.
Hidden when the item is already in a block or has no project.

**Routines in a block**: a block's description lists a routine moment like a task (a numbered
line with its Notion page link); the same membership rules as tasks (inside while it is open and
planned on the block's day, at most one block, follows the block). A routine moment inside a block
moves with it (its `routinePlans` entry changes).

## 5. MCP (worker)

- `list_routines`: filter `project` (name or id) instead of `category`; each routine says
  `project`.
- `plan_routine`: adds to `routinePlans` in the planning document (as the apps do, through the
  same sync storage), no event. Its description says so.
- Remove routine-event code that is no longer used.

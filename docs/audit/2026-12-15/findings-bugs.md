# Planner audit: PRs 315–325 (git 70569f0^..HEAD, plus a76c18b #315)

Read-only review. `cd windows && npm test`: 881/881 pass. Android tests not run (no Gradle run in this pass).

## Findings

### B1 — PC/web Routines tab "Niet ingepland" ignores moments planned in Google Calendar
- Severity: Medium (wrong behaviour, parity gap). Status: CONFIRMED (code path).
- `windows/src/components/Routines.jsx:308-313` filters with `plannedNow(r, state.logs, …)` and builds `overview(shown, state.logs, …)`.
  `state.logs` is only the Notion log. Planned moments live as Google events and are merged in only by
  `routineLogs()` (`routinesSlice.js:201-205`, `withEventLogs`).
- The side panel uses the merged log (`RoutineCalendar.jsx:151,162`), and Android uses `state.all` for both the filter
  and the overview (`RoutinesScreen.kt:146-147,161`).
- Result: with Niet ingepland on, the PC/web Routines tab still lists a routine already planned in the calendar. The same
  routine is hidden beside the calendar and on the phone. The tab's moment states also miss "planned" from Google events.
  That second part is older (the overview used `state.logs` before #317), but #317 made the gap visible through the new
  scope filter.
- Fix: `const logs = useStore((s) => s.routineLogs())` and use it in both `plannedNow` and `overview`. Add a component or lib
  test where a routine whose only planned moment is an event log counts as planned.

### B2 — "Altijd inplannen" series can be rewritten from the stale offline copy (Android at start-up; PC/web when the load fails)
- Severity: Medium (an unwanted change in the user's Google Calendar across devices). Status: SUSPECTED (depends on timing).
- #315 restores routines from the cache with `loaded = true` (`RoutineStore.restore`, `cached = true`). `RoutineStore.ensureSeries()`
  (`RoutineStore.kt:677-685`) only checks `st.loaded`. `PlannerApp.kt:239-246` calls it on every change of the event state,
  including the cached events at start-up, before Notion answers.
- HealthSync was given an explicit `state.cached` guard. ensureSeries was not.
- Scenario: on the PC, "Altijd inplannen" is turned off and the series is deleted. The phone then starts from its offline
  copy (always = true) while its cached events no longer hold the series, so it writes the series again.
- On PC/web, `ensureRoutineSeries()` runs after `loadRoutines()` in `poll`/`refreshAll` (`useStore.js:696,716`). When that
  load fails (offline, Notion error), the list is still the cached one.
- Fix: Android: `if (!st.loaded || st.cached || calendar == null) return` in `ensureSeries`. PC/web: run `ensureSeries` only
  after a successful load, for example with a `fresh` flag that `loadRoutines` sets and `restoreRoutines` clears. Add a unit test.

### B3 — Phone routine screen saves an end before the start; PC/web refuses it
- Severity: Medium (parity: the same input gives different results). Status: CONFIRMED (code path).
- PC/web: `Routines.jsx:891,915` blocks Opslaan when any row is `planOf(...).kind === 'invalid'` (an end at or before the start).
- Android: `RoutineDialog.kt:261-283` has no validity check (`confirmEnabled = dirty && !saving`). `minutes` becomes null
  when `end <= start`, so the moment is planned with no end instead of being refused.
- Android has the rule already: `PlanForm.valid(f)`.
- Fix: `val invalid = rows.any { !PlanForm.valid(it.plan) }` and `confirmEnabled = dirty && !saving && !invalid`, with the
  same error text the task screen shows.

### B4 — Phone routine screen runs its saves at the same time and doesn't stop on a failure
- Severity: Low/Medium. Status: CONFIRMED (code structure); the effect is SUSPECTED.
- PC/web (`Routines.jsx:916-930`) awaits each step in order (name, state, then each unplan/move/plan) and stops at the first failure.
- Android (`RoutineDialog.kt:271-284`) starts each `vm.*` call as its own `viewModelScope.launch` and closes the dialog at once.
- Effects: several Notion/Google writes for the same routine run in parallel; a failed move doesn't stop the plan after it;
  the order of name change, state and plan is not fixed.
- Fix: one ViewModel function that runs the changes in order (suspend) and stops on the first failure, as the PC does.

### B5 — Default routine and category order differs between phone and PC/web (and Claude/MCP)
- Severity: Low (parity; visible for names that differ in case or accents). Status: CONFIRMED by reading the code.
- `Routines.rank` (`Routines.kt:742-746`): `.thenBy { it.name }`, which is ordinal and case-sensitive ("Zeta" before "apple").
- JS `routineRank` (`routines.js:545-556`) and the worker (`mcproutines.js:239`): `localeCompare` ("apple" before "Zeta").
- `categoryRank`: Kotlin uses `CASE_INSENSITIVE_ORDER` (ordinal, so "École" sorts after "Werk"); JS uses `localeCompare`
  (`É` sorts with `E`).
- Until the user sets an order on the Volgorde page (the default for everyone), Routines, the side panel, widgets and the
  watch list routines in a different order on phone and PC.
- The gap is older than these PRs but is carried into the new rank/categoryRank twins. The twin tests use ASCII names of one
  case, so they don't catch it.
- Fix: Kotlin `.thenBy(java.text.Collator.getInstance()) { it.name }`, or `String.CASE_INSENSITIVE_ORDER` plus a
  Normalizer-based fold, the same way in JS. Add a twin test with mixed case and accents.

### B6 — Planning list: a task that can only take a day is offered to slots and meetings on the phone
- Severity: Low (parity; the repository refuses it afterwards). Status: CONFIRMED (code path).
- PC/web `ScheduleEntry` accepts a task only with `canTime(task)`, and the item drags only with `canDay(task)`
  (`Calendar.jsx` ScheduleEntry / dayDrop).
- Android `ScheduleView.kt` drop target (`register("schedule")`) returns `DropHit.Time` for a slot or meeting without checking
  `planAccess`. Task items are always `movable` (`a.task != null -> true`).
- On the phone, a Google Tasks task with a day-only plan dropped on a slot gets the "GoogleDayOnly" notice and is not planned.
  On the PC it falls through to the day and is planned for the whole day. A task with a read-only plan shows a drag that is
  then refused.
- Fix: in the Planning register, skip hosts when `repo.planAccess(task) != ALL`, and make the drag source depend on
  `planAccess != NONE`.

### B7 — Pinch zoom on the phone can be lost when a drag starts mid-pinch
- Severity: Low. Status: SUSPECTED.
- `TimeGrid.kt` keys `pointerInput(drag.dragging)`. A change of `drag.dragging` during a pinch cancels the gesture coroutine
  before `onEnd`, so `liveZoom` is not saved.
- The grid stays zoomed, but `view.gridZoom` (the saved level, which also decides whether "Reset zoom" shows) keeps the old value.
- Fix: save `liveZoom` in a `try/finally` around `detectVerticalPinch`, or key the pointerInput on `Unit` and read
  `drag.dragging` through `rememberUpdatedState`.

## Checked and found sound
- Synced vs device-local:
  - `routineOrder` and `routineCatOrder` are synced settings on both apps (`settings.js:227-229`, `Settings.kt:340-341,526-527`).
    Both are written only once set, empty category names are dropped on both sides, and the worker reads them for MCP `list_routines`.
  - Folded groups (`tasksCollapsed`, `routinesCollapsed`, `timeCollapsed`) and `gridZoom` are device-only on both apps.
  - Fold keys match (`p:<id>` / `c:<name>` / `paused`; `projectFoldKey('none')` matches `Fold.projectKey("none")`), and Tijd's
    `columnKey` uses the same `p:` key.
- Twins (logic matches; tests exist):
  - `orderGroups` / `moveInGroups` (bounds-guarded on both sides) and `planChanges`.
  - `keepTimeOnDay`. The Kotlin version returns only the start; `vm.dropTask` adds `ownMinutes` and `noEnd`, the same as JS
    `planAt(start, minutes)`.
  - `periodRange` / `TimePeriods.range` for day, lastWeek and nextWeek; `statsWindow` (nextWeek and all have no comparison).
  - `taskOverview` (dedupe, late, planned, done only for a bounded range); `taskDoneSince`; `routineStats` with the floor for
    Alle and parts limited to `STATS_MAX`.
  - `datesChanged`, `resetPatch` / `resetDates`; Niet gefactureerd removed from timeChanged on both; `labelsFit`; `clampZoom` /
    `GridZoom.clamp` (0.4–4); `anchorScroll`.
- Planning drag:
  - PC and phone both drag tasks, routines (`RoutineChip` drag), events (writable, `canDrag`) and a slot or meeting's own tasks.
  - A drop on a day keeps the time for tasks and routines.
  - An all-day event keeps its grab offset (`grabDay` / `grabMinutes`).
  - The list scrolls near its edges on both.
- Notifications (#321):
  - `summariesLeft` only cancels a summary when the cancelled reminder was the last child.
  - `routinesOnly` is re-checked on every normal post (not `onlyIfMissing`).
  - A new bundle gets a new key, so Android 16 doesn't drop the summary again.
- Offline copy (#315): stale databases are rejected by `key`; offline tick-offs survive a load (`keepWaitingLogs`); `tmp-` ids
  are left out; sign-out clears the cache on Android.
- React hooks:
  - `useDropTarget` keeps its handlers in a ref, so `ScheduleEntry` handlers are not stale closures.
  - `useGridZoom` reads `hour` through a ref and the store through `getState`.
  - `WithOrder` focus effect; `OrderLists` Klaar focus.
  - Projects Volgorde uses fresh `s.projects`. Routines Volgorde uses render-time groups, which is harmless: a second click
    before the re-render gives the same result.
- Empty paths: Volgorde is hidden with fewer than two routines or projects on both apps, the empty orderGroups list is
  handled, and Planning has no drag registry when `drag == null`.

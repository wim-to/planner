# Planner Android: scroll behaviour and UX audit (read-only)

Date: 2026-12-14. Scope: `android/app/src/main/kotlin/to/wim/planner/ui/`, PRs #316 to #325
(`git diff 70569f0^..HEAD -- android`), checked against CLAUDE.md, docs/ui-rules.md,
docs/design.md (the app's own choices win over generic M3) and the owner's standing rules.
Paths below are relative to `android/app/src/main/kotlin/to/wim/planner/ui/` unless they start
with `android/` or `windows/`. No repo files were changed.

## Part 1: scroll behaviour, screen by screen (what happens now)

| Screen | Top app bar | Top of the content | FAB / "+" | Notes |
|---|---|---|---|---|
| Kalender (all views), phone | `TopAppBar` with no `scrollBehavior`: always pinned, never changes colour (MainScreen.kt:627) | View button row (`LabelOrIconChoice`, MainScreen.kt:668-691): pinned under the bar. Hidden only when the Taken sheet's `targetValue == Expanded` (AnimatedVisibility, :672), not on scroll | `FabMenu` (ToggleFAB + FloatingActionButtonMenu), always shown; rides on the sheet's top edge while the sheet is pulled up, hidden while dragging and while panels are open (:982-1009) | `BottomSheetScaffold` with the default drag handle; the sheet's LazyColumn scrolls inside it (nested scroll moves the sheet first) |
| Dag / 3 dagen / Week | as above | Day headers and the all-day row are fixed; only the hour grid scrolls (`verticalScroll`, TimeGrid.kt:618). Sideways swipe and pinch use their own `pointerInput` (TimeGrid.kt:481, :603; PinchZoom.kt, Initial pass) | as above | The all-day row grows without a limit (see S-4) |
| Maand | as above | Fixed grid; no vertical scroll; the folded-out MiniMonth scrolls inside `heightIn(max)` (MainScreen.kt:706) | as above | |
| Planning | as above | `LazyColumn` (ScheduleView.kt:197); month headings scroll with the day rows (not sticky); auto-scroll at the edges while dragging (:176-191) | as above | |
| Taken tab | `TopAppBar`, no scrollBehavior: pinned (MainScreen.kt:601-617) | **Period + scope buttons fixed** above the list (`header`, MainScreen.kt:828-834); summary strip scrolls with the list (`top`, :840); group headers are **sticky** (`stickyHeader`, TasksPanel.kt:162, :175) | Plain icon `FloatingActionButton` (AddTask), always visible, list ends 88dp clear of it | |
| Routines tab | same pinned bar | Buttons **and** summary scroll with the list (RoutinesScreen.kt:146-155); category headings are **not sticky**: each category is one `item` holding its `FoldTitle` and all its rows (:194-213) | Icon FAB (Repeat + small plus) | |
| Tijd tab | same pinned bar | Buttons and summary scroll with the list (TimeScreen.kt:138-155); project/date headings **not sticky**, own `ProjectBlock` header (not `FoldTitle`), each block one `item` holding all its entries (:157-158, :198-229) | Icon FAB (Play) | |
| Kalender sheet (Taken / Routines) | n/a | Tabs and "Taken" header fixed in the sheet; Taken groups sticky; Routines sections not sticky (RoutineCalendar.kt:238-268) | hidden while the sheet is up | |
| Item screens (Taak, Afspraak, Tijd, Toggl, Routine, Project) | `FullScreenDialog`: small `TopAppBar` with `pinnedScrollBehavior`, `scrolledContainerColor = surface`, so it never tints (Common.kt:569, :589, :614) | Whole form in one `verticalScroll`; `PanelActions` fixed in `bottomBar` | none | Deliberate (comment at Common.kt:588): "the tiles are the tinted layer" |
| Instellingen and every subpage | `LargeTopAppBar` + `exitUntilCollapsedScrollBehavior` (Common.kt:569, :612, SettingsScreen.kt:325); collapsed colour = surface | Whole page in one `verticalScroll`; scroll and bar state saved per page (PageScroll) | none | Order pages: drag handles inside that scroll, no auto-scroll (A-6) |
| Bottom sheets (`InputSheet`: filters, Nieuw at a time, colour picker, import, links...) | n/a | `ModalBottomSheet`, `skipPartiallyExpanded`, default drag handle, content in one `verticalScroll`, `PanelActions` **at the end of the scroll** (Common.kt:756-770) | n/a | Some sheets hold a `LazyColumn(heightIn(max = 360/400dp))` inside that scroll (EventDialog.kt:1440, :1464; ProjectEditor.kt:906, :965, :1016; TimeDialogs.kt:671) |
| Zoeken | none; a rounded search field pinned at the top | `LazyColumn` (SearchScreen.kt:109) | none | No navigation-bar padding (A-7) |
| Onboarding | none | `verticalScroll` body, progress bar and Skip/Back/Next row fixed (Onboarding.kt:83-151) | none | Sound |

Navigation bar: always shown, never hides on scroll. Bottom app bar: not used.

## Part 2: findings

### S-1 Taken, Routines and Tijd scroll their tops differently (High: the three must behave alike)
CONFIRMED. Taken keeps the period and scope buttons fixed above the list (MainScreen.kt:828-834,
passed as `header`, laid out outside the LazyColumn at TasksPanel.kt:146-148). Routines
(RoutinesScreen.kt:146-153) and Tijd (TimeScreen.kt:140-144) put the same `TabButtons` inside
the LazyColumn, so they scroll away. On the PC all three keep them in the fixed board bar
(windows/src/components/Time.jsx:290-297, Routines.jsx:322, Tasks.jsx:591). So the phone
disagrees with itself and with the PC. The two rows take about 112dp on a phone already carrying
the status bar, a 64dp bar, an 80dp navigation bar and, while a timer runs, an 80dp timer bar.
Fix (recommended, phone): one rule for all three tabs. The button rows and the summary are the
first items of the list, and the tab bar gets `enterAlways`:
- MainScreen.kt:828-840: pass the `TabButtons` block to `TasksPanel` through `top`, before
  `TaskOverview` (e.g. `top = { Column { TabButtons(...); TaskOverview(...) } }`), and leave
  `header` empty on the Taken tab. The Kalender sheet keeps its fixed `header`.
- MainScreen.kt:601: `val tabScroll = TopAppBarDefaults.enterAlwaysScrollBehavior()` (one per
  tab, keyed on `main`), `TopAppBar(..., scrollBehavior = tabScroll, colors =
  topAppBarColors(scrolledContainerColor = surface))` so it keeps the app's flat look.
- MainScreen.kt:965, :968, :971: `Scaffold(modifier = Modifier.nestedScroll(tabScroll.nestedScrollConnection), ...)`.
  On a wide window (Scaffold at :922) do the same, or keep pinned there (there is room).
The bar returns on the first upward scroll, so filter, search and settings stay one flick away.
The other way (rows pinned on all three, PC parity) is also consistent; the owner chooses.
Either way, add a rule test (as `FiltersApplyRuleTest`) that the three tabs place `TabButtons`
the same way.
Risk: `RefreshBox` (pull to refresh) also uses nested scroll. `enterAlways` takes pre-scroll
deltas and pull-to-refresh takes post-scroll overscroll at the top, so they can coexist. Check it
on a device (emulator flow: scroll down, the bar hides; scroll up a little, it returns; at the top
pull down, refresh starts).

### S-2 Folding groups: three implementations, only Taken's headers stick (Medium)
CONFIRMED.
- Taken: `stickyHeader` + `FoldTitle` (titleSmall, primary, count pill), rows as separate items
  (TasksPanel.kt:162-171).
- Routines tab: `FoldTitle` and the whole `TileGroup` of a category in one `item` (RoutinesScreen.kt:194-213), not sticky.
- Kalender sheet routines: `FoldTitle` item + `itemsIndexed` rows, not sticky (RoutineCalendar.kt:238-264).
- Tijd: its own header (titleMedium, onSurface, total time; TimeScreen.kt:201-217), not
  `FoldTitle`, the block and all its entries in one item. On the PC, Tijd's heading uses the same
  `.bucket h3 .fold` look as Taken and Routines (Time.jsx:437-443, ui.jsx:81-97).
Fix: one pattern everywhere. `stickyHeader(key) { Surface(color = surface) { FoldTitle(...) } }`
followed by `itemsIndexed(rows) { i, r -> Row(...tileShape(i, n)) }`, as TasksPanel does.
- RoutinesScreen.kt:194-213: split each category into a sticky `FoldTitle` and per-row items (`Modifier.tile` / `tileShape` in place of `TileGroup`).
- TimeScreen.kt:157-158, :188-229: replace `ProjectBlock` with a sticky `FoldTitle(name, lead =
  dot, end = { Text(total, tnum) })` plus one item per `EntryCard` (`tileShape(i, n)`). That also
  fixes S-3.
- RoutineCalendar.kt:241: `stickyHeader` in place of `item` for the category title.
Sticky headers need `containerColor` behind them (Taken passes `color = containerColor`).

### S-3 Tijd "Alle" composes every entry at once (Medium, performance)
CONFIRMED. PR #317 added "Alle" as a quick period (TimePeriod.kt:56, range 2000 to 2100 at :96).
`TimeBoard` renders each project as one LazyColumn item that loops over all its entries
(TimeScreen.kt:157-158, :227). With a year of entries one item is hundreds of rows tall: the first
frame and every recomposition (the running timer ticks every second) lay out all of them.
Fix: one item per entry (see S-2) with `key = e.id` and a `contentType`.

### S-4 The all-day row in Dag / 3 dagen / Week has no height limit (Medium)
CONFIRMED. `MonthLayout.pages(allDay, n, ...)` calls `week(chunk, Int.MAX_VALUE, key)`
(MonthLayout.kt:66), so every item gets a line; `rowH = ALL_DAY_LINE * lines` (TimeGrid.kt:549)
plus one line per whole-day routine. A week with a holiday, birthdays, a trip and tasks planned for
the whole day gives 6 to 8 lines (130 to 180dp) of fixed space, and the hour grid shrinks under it.
Google Calendar caps the row and adds an expand toggle.
Fix: cap at 3 lines (`week(chunk, fit = 3, key)`, which already makes "+N more"), show "+N" on
the last line (as MonthView does) and a chevron in the 44dp gutter (TimeGrid.kt:553) that
expands to all lines (state saved per session). Keep the row's height fixed during a drag (the
comment at :531-533 relies on that). Don't touch the swipe and pinch inputs: the cap only changes `rowH` and which bars are drawn.

### S-5 Item screens: content slides under a bar that never changes (Low, design note)
SOUND by the app's own rule (Common.kt:588). Note only: M3's "on scroll" container colour exists
to separate the bar from content under it. The bar has `pinnedScrollBehavior` wired, so this is
one colour change if the owner ever wants it. No change proposed.

### S-6 FABs on Taken / Routines / Tijd are icon-only and never shrink (Low, optional)
CONFIRMED, consistent with design.md (only the Kalender "+" opens a menu of extended FABs).
The icon-only FABs (MainScreen.kt:1013-1015) have no scroll behaviour, which is right for a
regular FAB. The Play icon for "Timer starten" and the Repeat-with-plus badge are ambiguous without
a label. Optional, owner's choice: `ExtendedFloatingActionButton(text = { Text(task_add / routine_new / timer_start) }, icon = ..., expanded = listState.isScrollingUp())`.
That needs each tab to hoist its `LazyListState` to MainScreen (TasksPanel, RoutinesBoard and
TimeBoard create their own now). `FabPlacement` assumes a 56dp-wide FAB beside the timer bar
(FAB_SPACE, TimerBar end padding), so check the expanded width against the timer bar's end padding.
Don't hide the navigation bar on scroll: FabPlacement, the timer bar and the snackbar lift all
assume a fixed NAV_BAR.

### S-7 Calendar view row: pinned, which is right (sound) plus one note (Low)
SOUND: the row stays put on scroll, as Google Calendar's view controls do. It only slides away
while the Taken sheet is pulled up (MainScreen.kt:672). Keep it pinned: the grid, the month and
the schedule have their own gestures (sideways swipe, pinch, drag auto-scroll). Hiding the row on
the grid's vertical scroll would move the hours under the finger during a drag. Note: the
visibility follows `targetValue`, which flips halfway through a sheet drag, so the row starts
collapsing while the finger is still moving. Using `currentValue` (settled) makes it calmer.
SUSPECTED visual jitter only.

### S-8 Bottom-sheet actions scroll away; lists scroll inside a scroll (Low)
CONFIRMED. `InputSheet` puts `PanelActions` at the end of its `verticalScroll` (Common.kt:765-770).
On a tall sheet (Taken's filter with many properties, the import sheet) Klaar/Opslaan sits below the
fold. The pickers with `LazyColumn(heightIn(max = 360dp))` inside that scroll create a scroll
inside a scroll. Fix: in `InputSheet`, put the scrolling fields in `Column(Modifier.weight(1f,
fill = false).verticalScroll(...))` and keep `PanelActions` under it, outside the scroll (sticky,
as `FullScreenDialog`'s `bottomBar`). For the pickers, let the outer sheet scroll a plain
`Column` of options, or give the inner list the sheet's remaining height.

### A-1 Question-word headings in onboarding (High, owner's rule)
CONFIRMED. `onboarding_calendars` "Welke agenda's?" / "Which calendars?" and `onboarding_sources`
"Waar staan je taken?" / "Where are your tasks?" in every language (values*/strings.xml:394-400),
shown as headlineSmall headings (Onboarding.kt:109, :130). `UiRulesTest` only catches strings that
are *only* a question word. Fix: name the thing, as Settings does: "Agenda's" / "Calendars" and
"Takenbronnen" / "Task sources" (the existing `sources` string), in all six languages. Extend the
rule test to strings starting with a question word followed by "?". Check Windows Onboarding.jsx
for the same strings.

### A-2 Touch targets under 48dp in new and recent controls (Medium)
CONFIRMED (design.md: "Touch targets are at least 48dp").
- StatsStrip period button `heightIn(min = 32.dp)` (StatsStrip.kt:119), on all three tabs.
- StatsStrip legend rows `heightIn(min = 36.dp)` (StatsStrip.kt:181): tapping one filters the tab.
- Task status circle `Modifier.size(40.dp)...clickable` (TasksPanel.kt:347): asks "Taak voltooien?".
Fix: `Modifier.minimumInteractiveComponentSize()` on the period row and the circle (no visual
change), and `heightIn(min = 48.dp)` on the legend rows (or keep 36 visual with
`minimumInteractiveComponentSize`).

### A-3 Picked legend row is nearly invisible (Medium, WCAG 1.4.11)
CONFIRMED. The picked part of the summary (the tab shows only that project or category) is marked
only by `surfaceContainerHighest` on `surfaceContainer` (StatsStrip.kt:182): #E1E2E9 on #EDEDF4 =
1.11:1 (light); dark #33353A on #1E1F25 is also far below 3:1. Nothing else changes. Fix: a
leading check icon (`Icons.Rounded.Check`, the app's "chosen carries a check" rule) or
`secondaryContainer` fill with `onSecondaryContainer` text, and keep `selected = on` in semantics.

### A-4 Tijd has no "filtered away" state (Medium, parity)
CONFIRMED. With every project hidden or a facet filter that matches nothing, Android shows the
strip and per-block "Niets in deze periode" tiles, or nothing (TimeScreen.kt:157-160). The PC
shows the filter-empty state with "Filter wissen" (Time.jsx:417-426); Routines (RoutinesScreen.kt:177-184)
and Taken (EmptyTasks) have one on the phone too. Fix: when `result.columns.none { it.entries.isNotEmpty() }`
and `PanelFilter.timeChanged(...)` or `!view.timeInvoiced`, show `EmptyState(FilterList,
time_filtered) { OutlinedButton(vm::resetTimeFilters) { filter_clear } }` after the buttons and
the strip (add `time_filtered` in all six languages, as on the PC).

### A-5 Loading states differ between the three tabs (Low)
CONFIRMED. Taken: still placeholder rows under its buttons (TasksPanel.kt:150). Routines: a
centred spinner with no buttons or strip (RoutinesScreen.kt:171). Tijd: buttons, strip, then a
"Laden…" tile per block (TimeScreen.kt:221). Fix: Routines and Tijd show the same `LoadingRows`
style placeholders under their `top()` items.

### A-6 Volgorde pages: drag can't reach rows off screen, rows don't make room (Medium)
CONFIRMED. `OrderList` (SettingsScreen.kt:886-939, used by the calendar, project and routine order
pages from PR #316) moves only the lifted row (`translationY`). There is no auto-scroll at the
screen edge, and the other rows don't shift while it moves. With 15+ routines the target place is
off screen: the row can't be dragged there, it needs several drags, or TalkBack's actions. Fix:
while `dragging >= 0`, scroll the page's `ScrollState` (passed down from FullScreenDialog, or
`LocalScrollState`) when the finger is within 56dp of the top or bottom, as ScheduleView.kt:176-191
does. Shift the rows between `i` and `ListReorder.target(...)` by one row height (animate
`translationY`) so the drop place shows.

### A-7 Search results end under the navigation bar (Low)
CONFIRMED. The search dialog is edge to edge (`decorFitsSystemWindows = false`). The column pads
the status bar and the keyboard only (SearchScreen.kt:85), and the list has `bottom = 24.dp`
(:109). With the keyboard closed and three-button navigation, the last result sits under the
bar. Fix: `contentPadding = WindowInsets.navigationBars.asPaddingValues() + 24.dp` (or
`.navigationBarsPadding()` on the LazyColumn).

### A-8 Dynamic color supporting text says where the setting is kept (Low, owner's rule)
CONFIRMED. `dynamic_color_help` = "Kleuren van je achtergrond gebruiken (alleen op dit toestel)"
and so on in all languages (values*/strings.xml:538/548). The CLAUDE.md shared-wording table fixes
this line as "Kleuren van je achtergrond gebruiken" without the suffix. The suffix is help text
about where the value is kept, against the owner's rule. Fix: drop the brackets in all six files.

### A-9 Tijd's top sits 4dp lower and is spaced 12dp, not 8dp (Low, alignment)
CONFIRMED. Tijd: `contentPadding(top = 4.dp)` + item `padding(top = 8.dp)` and
`spacedBy(12.dp)` (TimeScreen.kt:138, :141). Taken and Routines: `top = 8.dp, bottom = 4.dp`
(MainScreen.kt:831, RoutinesScreen.kt:151) then the strip's own `vertical = 8.dp`. Switching
tabs makes the buttons jump 4dp, and the strip sits 4dp further down. Fix: Tijd `contentPadding(top = 0.dp)`,
`spacedBy(0.dp)` with the same `padding(top = 8.dp, bottom = 4.dp)` on the buttons and
`padding(vertical = 8.dp)` on the strip, as the other two. Best done with S-2, which moves Tijd to per-row items anyway.

### A-10 Fold headings don't announce expanded / collapsed (Low, a11y)
CONFIRMED. `FoldTitle` (Common.kt:248-252) and Tijd's header (TimeScreen.kt:204-206) give only an
`onClickLabel` ("Uitvouwen"/"Invouwen"); the PC sets `aria-expanded` (ui.jsx:88). Fix: add
`stateDescription = if (folded) collapsedLabel else expandedLabel` in the same `semantics` block
(two new strings × 6 languages), or reuse `action_expand`/`action_collapse` wording.

### A-11 Category heads in Routines have no count; Taken's do (Low, consistency, both apps)
CONFIRMED on both apps (RoutinesScreen.kt:197-207; Routines.jsx:267-269 vs Tasks.jsx:300-318).
Wim asked for counts to match across the three tabs (PR #318 "task counts"). Fix (both apps):
`end = { CountBadge(sec.items.size) }` / `<span className="count">`. Tijd shows the total time
there, which is its count.

### A-12 Leftovers from PR #324 around the FAB (Low, code hygiene)
CONFIRMED. `@OptIn(ExperimentalMaterial3ExpressiveApi::class)` and the KDoc ending "...and Back
closes the menu." now sit above `RoutineAddIcon` (MainScreen.kt:1356-1367) instead of `FabMenu`
(:1380), which uses the Expressive API. It compiles (the opt-in is probably module-wide), but the
annotation and the doc belong on `FabMenu`. In `RoutineAddIcon` the small plus's
`primaryContainer` circle is the FAB's own container colour, so only a 14dp glyph over the Repeat
icon's corner shows. Consider `Icons.Outlined.AddCircle`-style badge in `onPrimaryContainer`
outline, or (S-6) a label.

### A-13 Routine icon in the category colour on an 18% tint (Low, SUSPECTED contrast)
`RoutineBadge` (RoutinesScreen.kt:310-320) tints the icon with the user's category colour on a
container 18% of that colour. A light category colour (yellow, light green) gives well under 3:1.
The name next to it carries the meaning, so this is cosmetic. Fix: tint the container only
(`lerp(..., cat, 0.38f)` in dark as the calendar blocks do) and keep the icon `onSurface`, or
check the ratio and fall back to `onSurfaceVariant` below 3:1.

## Checked and found sound
- Settings: `LargeTopAppBar` + `exitUntilCollapsed`, scroll and bar position restored per page
  (PageScroll), shared-axis transitions with a reduced-motion fallback, Volgorde ends with Klaar.
- Item screens: one pinned bar, fixed `PanelActions` bottom bar, discard question on close with changes.
- The Kalender sheet: default drag handle, nested scroll moves the sheet before the list, Back folds it, "+" rides on its edge, drag folds it down.
- TimeGrid: the pinch runs on the Initial pass and consumes both fingers, so it doesn't fight the
  swipe, the vertical scroll or block drags; the scroll keeps the hour under the fingers;
  zoom reset is labelled (`reset_zoom`) and only shown when zoomed.
- Planning drag (PR #319): drop on a day row, auto-scroll at the edges, tinted target day, TalkBack day labels.
- Calendar view row (PR #323): `selectableGroup`, group content description, icon-only buttons keep their label as contentDescription, 48dp minimum width, no dropdown (two-or-three-options rule not applicable: five views).
- Routine planning rows (PR #316/#318): AvailabilityRow is a connected choice (no dropdown for
  two options), `ConnectedRow` for Per dag/week/maand and Waarschuwen; remove buttons labelled.
- No new hard-coded colours or user-visible strings in the PR range (the `sp` values are in the
  calendar grid, which is allowed); dates in rows stay lowercase (`Format.dayMedium`), headings capitalised (`dayHeading`, `monthYear`).
- Destructive actions: deleting a project or a time entry asks with a red button (`destructive = true`).
- Onboarding: safe-drawing padding, scrollable body, fixed action row.
- No "Per project"-style filler headings found as screen headings (`filter_group_project` is an
  option label in the Groeperen choice, which is fine).

# Design of Planner

This app's own design choices. They apply to this app only (see CLAUDE.md, "Decisions stay in this repository"). Everything not covered here follows Material 3 (the material-design-3-ui skill). The rules that keep
every screen alike (fields, titles, choices, buttons, words) are in `docs/ui-rules.md`.

- Seed `#F04438` (red), green tertiary (`#16A34A`) for Start when a workspace has no colour.
- Signature element: the timer. The elapsed time sits on a nine-lobed cookie shape (the
  Material 3 Expressive shape Snoozer's toggle uses), on both the idle and the running screen:
  idle it stands still at 00:00:00; running it turns slowly and springs in when the timer
  starts, over the same slowly breathing glow as Snoozer's snoozing screen. No progress ring:
  a running timer has no target. Start and Stop are Material 3 Expressive medium buttons
  (56dp, Title Medium label, 24dp icon), round, tightening to 12dp corners while pressed. They
  sit on the cookie's bottom edge, overlapping it by half their height, as a FAB anchored to a
  surface does: labelled, full size, and never over the time. Because they sit on the cookie
  they are never see-through: busy, they keep their colour with a spinner; unavailable, they
  take a solid grey.
- Idle and running share one layout, top to bottom: preset chips; the workspace as the
  screen's title (Headline Small, its colour dot; idle, a button opening the workspace menu,
  each workspace with its dot); the cookie with Start or Stop; one card (`AppShapes.Group`)
  holding every timer field; the lists.
- Presets are made and changed in one place: the pen after the preset chips opens Manage
  presets (a list row per preset: its name over its workspace with colour dot, a pen to edit
  and a drag handle to move it within its workspace), with New preset as a dialog action. New and Edit open a full-screen editor: the name
  on top on its own, then a card (`AppShapes.Group`) with what the preset fills in (workspace,
  description, extra fields; required ones marked but not enforced); editing adds Remove
  preset at the bottom, with a confirmation. A new preset starts from the timer form.
  Before the first preset, a "New preset" chip stands in for the chips.
- The card's fields are standard outlined fields with the field's name as its own floating
  label: description, start time (and end time while running), extra fields. Idle, the start
  time is empty ("Now") unless the user picks one for a timer they forgot to start.
- List sections (Active timers, Recent time entries) start with a Title Medium heading and
  are set apart by space, not dividers. Their entries are list rows (at least 56dp high, icon
  buttons with full 48dp touch targets), not a card each; a recent entry shows its workspace
  colour as a dot at the start.
- Preset chips keep Material's 48dp touch target.
- Chips that wrap onto several rows (filters, multi-select fields, guests) sit 8dp apart both
  ways, with a 40dp touch area (`ChipRow`), so wrapped rows don't drift apart.
- A phone on its side has the tablet's layout: the rail, and the tasks beside the calendar on at most half the
  width (`WindowLayout`). With the bars above and below each other the calendar had no height left.
- A running timer (Toggl too) shows on a phone only on Tijd: a card under the summary, and a primary dot on Tijd in the bottom bar. On a tablet
  the timer bar stays, with "+" on its line at the right end; on Kalender it stays under the calendar and "+" above it.
- Every notification shows its own icon (calendar, check, timer), also on Android 17 and later, which otherwise shows the app icon; titles carry no emoji.
- Notifications show the tab's icon in the status bar, as a full-size 24dp one-colour icon:
  the calendar for events, the check for tasks (planning and deadline), the stopwatch for timers.
- Start is green and Stop is red whatever the theme or wallpaper colours (a workspace colour
  replaces the green), so their meaning never depends on Dynamic color.
- The icon is a round dial in orange → red → magenta with a white elapsed-time slice (35%
  opaque), a white hand and a white pivot. On Android it sits on a white background; on
  Windows (app, taskbar, installer) it stands on its own, bare, with no background. The tray shows
  the same dial, grey while idle and in the running workspace's colour. The Android launcher
  shortcuts show it in the workspace colour on white.
- The launcher icon comes from `windows/scripts/generate-icons.cjs` (`npm run icons`), which
  also draws the Windows icons. Edit the artwork there, not the generated XML.
- **All-day events** (Wim, 2026-12-29) look like a normal event, only slimmer: one line, the title, no icon, no
  "Hele dag" (PC 20px bars, 36px in Planning). They replace the compact icons at the date.
- **Icons on calendar items** (Wim, 2026-12-29): an appointment has none, a time slot always its list icon, a routine
  always its own, a task always its tick, also in the narrowest column: all are filled alike (Wim, 2026-12-30), so
  the icon is the only thing that tells them apart. It is in the item's own colour.
- A routine's form has an icon picker (Wim, 2026-12-14): a search field (app language and English, synonyms, accents
  ignored), the groups as filter chips ("In gebruik" first; on the PC a list on the left from 480px) and a grid of
  48dp radio targets (40px on the PC), the chosen one tinted on a 16% wash of its colour.
- No help text that says where something is stored or which services it never goes to ("Alleen in je eigen Notion, nooit in …"), on any platform (Wim, 2026-12-14, after asking more than once). That belongs in PRIVACY.md, not on a screen.
- The Windows app is described in its own section below. Its timer follows the same order in Fluent
  terms (Subtitle workspace title as a drop-down button, the time in Title Large on a card with
  Start or Stop as the card's action, a card with every field; presets made and edited from
  Manage presets), so the two apps are recognisably the same.

### Planner on Windows and the web

The bullets above describe the Time Tracker for Notion Android app still in `android/`. Planner's
Windows app and website (one React UI, `windows/src/`) follow Fluent 2:

- Segoe UI Variable, 4 to 8 px corner radius, accent `#2D7FF9`; text and fills on the accent use
  `#1A66D9` (white on it is 5.3:1). Light and dark follow the system unless chosen in Settings.
  Every text pair in `src/index.css` is checked for 4.5:1.
- The icon is d-kalender-taart: a calendar page with a pie-chart slice.
- Google's status events look as in Google Calendar (Wim, 2026-12-07): out of office striped
  with a plane, focus time with headphones, a working location an outlined label above the day
  with a house, building or pin. The phone draws the same (`ui/calendar/StatusLook.kt`).
- Layout (Wim, 2026-12-16): the Fluent look of 1.53.3 with the phone's structure. The top bar
  holds the name, the four places as Fluent tabs (Kalender, Taken, Routines, Tijd: icon and text,
  accent underline; icons only under 900 px), then the running timer, search, +, refresh, the mini
  timer and the avatar, which opens Instellingen and shows the main Google account's photo in a
  24 px circle, else the first letter on the strong accent colour. No FAB and no floating timer on
  the desktop or the website. Under 600 px the places move to a bar at the bottom (icon above its
  name, a short accent bar over the current one). The calendar's toolbar runs Vandaag, the arrows,
  the period, then the view buttons side by side and the filter; when the names do not fit, only the
  chosen view keeps its name and the others show their icon. Kalender has the side panel on the
  right, 420 px wide (360 below 1024 px) like an item's panel so the calendar keeps its width when one opens: its head
  "Taken" with its own filter (a dot when it differs from its default); it doesn't fold (Wim,
  2026-12-17); then the projects as small cards that wrap (the project's colour on the left, the
  hours still to plan under the name; drag one onto the calendar or click it for new project time),
  then tasks and routines in one list. Under 900 px it is a sheet under the calendar that folds to
  its head. On the desktop the summary and the groups never fold; only a phone-width window folds them.
- Taken, Routines and Tijd fill the window with their list. Their filter button (a dot when the
  list differs from its default) sits in the top bar before search, not in a row of its own: a row
  that held only that button was an empty bar (Wim, 2026-12-17). The grouping and period are in
  the filter. The summary is the list's first row, scrolls away with it and folds. The summary's own period is a
  quiet menu button in its period line ("Deze week ⌄ · 14–20 dec"; on the phone a text with ▾
  opening a menu).
- A block takes its calendar's colour, or its project's colour for tasks and time slots. Kinds of
  appointment are told apart by an icon (plain, meeting with guests, time slot with its tasks), not
  by colour alone. Past blocks look like the others (Wim, 2026-12-29); the current time is a red line; tracked time shows as a
  thin bar beside each day. A block in Dag, 3 dagen and Week shows no time (Wim, 2026-12-24): the hours
  beside the grid do, and its title wraps over the lines that fit. Only while its end is dragged does it
  show its times; a task with a time of its own inside a slot keeps that time before its title. Planning
  is the one view that shows every time. While events load, a small ring shows
  in the calendar toolbar, in a place that is always kept free so the toolbar does not jump.
- A block narrower than 72dp/px (every day of Week on a phone, events side by side) gives its
  title the room, in Maand's chip text (11sp medium, 14sp lines): a time slot, task or routine keeps its icon inside the title's first line, the
  title wraps over the block's height, hyphenated where the language allows. A one-line title is cut off rather than ended with "…",
  as in Maand, so it shows as many letters
  (`BlockText.kt`, `@container (max-width: 72px)` in `index.css`). Tasks in a narrow slot drop
  their task icon and handle.
- A task card has a drag handle (`ReOrderDotsVertical16Regular`) after its colour bar, shown on
  hover or keyboard focus (always on touch screens); the whole card drags.
  Tasks inside a time slot or meeting in the calendar are chips, as on the phone: a light
  surface with the handle (small, dimmed until hover), the task icon (`CheckmarkCircle16Regular`)
  and the title, one per row.
- Side panels open on the right and close with Esc. Esc closes only what is on top (a menu, a
  colour palette, a question, then the panel under it; `lib/layers.js`), and a question always
  shows in front of the panel it came from. The focus moves into a panel or pop-up when it opens
  and back to where it was when it closes; where a panel covers the page (under 900 px, the mini
  timer) Tab stays inside it. Anything that changes other people's calendars (guests) or removes
  data asks first; most changes offer Ongedaan maken.
- On a touch screen every button, field, menu row and day in the small calendar is at least 44 px
  high (`pointer: coarse` in `src/index.css`).
- An empty list says why and offers the way out: no task or time source yet (Naar instellingen),
  nothing with these filters (Filters wissen), or a failed load (one message for all sources).
  A failed load looks the same everywhere: a light red band with the error icon, the message and
  Opnieuw proberen (the calendar's across its frame, Taken's and Tijd's as a rounded band in their
  list); in a narrow column the button goes under the message. No open tasks shows the empty state
  with its icon too.
- A deadline with a time shows Deadline and Uur side by side, as Van and Tot in an appointment.
- Item forms (Wim, 2026-12-12; `components/FormParts.jsx`): the status is a neutral rounded
  button beside the project under the title, with only its icon in the status's colour
  (`StatusButton`); each group of fields is a `FormCard` (a heading in `section-title`, then a
  bordered card); a value Planner can't change is a `ReadOnlyField` (a lock before its name, grey).
- Deadline labels (`components/DateChips.jsx`): a 12 px label with a flag, never wrapping:
  late `--late-bg`/`--late-text` with a filled flag, today or tomorrow `--soon-bg`/`--soon-text`
  (a fixed orange) with a filled flag, later outlined in `--border-strong` with an outlined flag;
  the planning `--plan-bg`/`--plan-text` with the calendar-check icon. Android has the same
  (`ui/components/DateChips.kt`: errorContainer, the same fixed orange, outlined; the planning on
  secondaryContainer).
- The hour grid on the PC and the website is one surface (Wim, 2026-12-29, "Keep desktop Fluent"): softer lines between hours and days
  (`--grid-line`), one border above the hours, none between or beside the dates and no tint on today's column. No blocks as on Android.
- A day's tracked time in the calendar's day header is left out when the column is too narrow for
  it (three days on a phone) rather than cut off; the bar beside the day still shows it.
- On a phone a board column (Taken, Tijd) is the screen's width less a strip of the next column.
- A required extra field carries "* verplicht" after its name; its error shows under the field.
- Select and multi-select fields are dropdowns everywhere (Wim, 2026-12-05: the task panel's
  properties, the extra fields of time entries and their default values): a single select is the
  shared `Select` (`components/Select.jsx`); a multi-select is one button showing the chosen values joined with ", " (or "Geen")
  that opens a list of checkboxes under it (`MultiSelect` in `components/ExtraFields.jsx`). Escape,
  Tab away or a click elsewhere closes it and the focus goes back to the button. Filter panels keep
  their checkbox lists. Both get a search field above more than 8 options (docs/ui-rules.md, "Dropdowns").
- One icon per concept, as on Android (Wim, 2026-12-05): a project is a folder (`Folder16Regular`,
  every Project field and Projecten in Settings), a time slot the list icon (`TaskListLtr`, calendar
  blocks and the Tijdslot field). The "+" panel's close button is named Annuleren while it holds a
  form; Sluiten only when the task form only says there is no task source.
- One round "+" at the bottom right of every place makes everything new (the kinds as a segmented
  choice at the top of its side panel; Wim, 2026-12-16: the same button everywhere, no other
  "new" buttons). A drag on
  the empty grid opens the same panel for that time. Maken closes the form and a toast confirms it
  ("Afspraak gemaakt", "Tijdslot gemaakt", "Taak gemaakt", "Tijdregistratie gemaakt"; "Afspraak gemaakt" with
  Ongedaan maken, which deletes it again, guests told only when they were invited, 2026-12-10); a failure
  keeps the form open. Android shows the same words in its snackbar. The mini timer, which has no "+", keeps "Nieuwe timer".
- Pop-ups only for a yes / no / OK question and the shortcut list; every input (new item, stop
  form, Tonen, Zoeken, Settings and its Notion and ClickUp pickers) opens in a side panel.
- One side panel design for all of them, built once (`SidePanel` in `components/ui.jsx`; no
  panel has its own layout CSS): 420 px wide on the right under the top bar (full width under
  900 px), a header with the title on the left and Sluiten (×) on the right, a scrolling body with
  14 px between fields (labels above the fields, `Field`; a form is `PanelForm`), and a footer with
  the actions (`PanelActions`) on one line: the primary action first on the left, then the other
  actions, and the icon actions and delete or discard together on the far right. Long labels
  shorten rather than wrap. A picker opened from a panel (Settings' Notion database or ClickUp
  list) is the same panel on top of it.
- Instellingen opens in that side panel from the avatar (Wim, 2026-12-16, as the phone): on top two
  big tiles side by side (2026-12-17), Agenda's (after Google sign-in) and Projecten, each a Fluent
  card with its icon above the name and its state under it ("3 van 5 zichtbaar", "4 projecten");
  Projecten opens the projects (each a row with up/down arrows, then "Project toevoegen", which
  opens the new project's page with its name selected). Then a card per page:
  Accounts, AI-assistenten, Meldingen, Weergave, Windows (start at sign-in, mini timer on top; PC
  only) and Back-up, as in 1.53.3 (Wim, 2026-12-16: these don't belong under Accounts),
  each with an icon, its name, what is set there now (`lib/settingsOverview.js`, the same lines as
  on the phone) and a chevron. A project's page holds its name and colour, then a row per part
  (Projecttijd, Takenbronnen, Routines, Tijdregistratie, Vergaderverslagen), each its own page. A
  page replaces the one before; its name is the panel's title, with an arrow before it that goes
  back one page. Esc goes back first and closes the panel from the start page; the focus returns to
  the row or card that opened the page. No order pages: a list that has an order shows up/down
  arrows on its rows (`MoveArrows`).
- A setting that is on or off is a row with its name, a line of help where the name does not say
  it, and a switch at the end. A checkbox stays for picking items in a list (calendars, a
  project's sources) and for a choice inside a form.
- Date and time fields are Planner's own (`DateInput` and `TimeInput` in `components/ui.jsx`), not
  the system's: they show and read the date and time format chosen in Settings › Weergave,
  whatever Windows or the browser use. A date can be typed or picked from the calendar behind the
  button in the field; a time is typed (9, 930, 9:30, 2 pm) and moved with the up and down arrows.
  What is typed is taken when it is complete, on Enter or on leaving the field; anything that is
  not a date or time falls back to the last value.
- An empty screen shows an icon in a round surface above its one line and its one way out.
- Next to the calendar (Wim, 2026-12-16): one list of tasks and routines under the project chips
  (Te laat, Vandaag, Deze week …), no switch between them. A row opens its item on a click or tap;
  dragging plans it. On the PC and website a right-click opens the item's menu (open, plan, tick off …;
  `lib/contextMenus.js`, Wim 2026-12-17); the phone has no long-press menu on a task or routine.
- A task's and a routine's card in the list beside the calendar are built the same (Wim,
  2026-12-16): the 4px side line in the project's or category's colour, the handle, the tick
  circle, the name, then ONE meta line (a task: project, deadline label, planning label; a
  routine: how often and its category) and the buttons. PC/web keep the meta line on one line
  (the project name and the planning label are cut off first); the phone's tiles have no side line
  and wrap the labels only when the line is too narrow.
- A new item's form has the shape of the open item (visual audit, 2026-12-16): the title, then the
  date and time in a card without a heading, the calendar and how it shows in a second card, then
  Details (Afspraak); Deadline and Planning cards and Eigenschappen (Taak); the times in a card
  (Timer). A project's or calendar's colour is a dot on every screen, never a square. The
  times a calendar block shows while its end is dragged are one line: the end goes when it doesn't fit beside the start.
- One tick circle for tasks and routines everywhere (`TickCircle.jsx`, Android
  `ui/components/TickCircle.kt`, widgets and watch): a ring in the item's colour, a routine's icon
  inside, filling per moment or per +1, a check when done, a cross when skipped. A task still asks first; a routine
  ticks at once with Ongedaan maken in the toast, and has a skip button.
- Routines (2026-12-14, UX review; tick circle 2026-12-16): a card per routine, like a task in
  Taken and an entry in Tijd (Wim, 2026-12-16: consistent; on the phone the same tiles as Taken and Tijd). A row: the tick circle, name, today's moments as small labels
  (done green with a tick, missed red, skipped struck through) or a progress bar with "1 van 3",
  and Overslaan as an icon button (Hervatten for a paused routine). The whole row except the action opens the routine's panel.
  Weekdays of "Bepaalde dagen" are toggle buttons in a row; the icon is picked from a grid.
- The tick circle is Fluent's circular checkbox (as Microsoft To Do): a 26 px ring in the item's
  colour (as the phone's 26 dp), a faint check on hover, filled with a check when done. On a card it is centred
  on the card, as a routine's row and the phone's rows (Wim, 2026-12-21; before, it sat level with
  the title's first line). A short block in the calendar keeps a narrow title on one line, cut off. Tasks and
  routines have the same ring, done or not (Wim, 2026-12-17: a 20 px task ring beside a 28 px
  routine ring didn't line up); a routine's 16 px icon sits inside it. Phone-width views are buttons
  with Fluent's small radius, no Material pills.
- Cards, rows and names (visual review, 2026-12-30; guarded by `looks.rule.test.js`). A card's border is the only one: a switch
  inside a card is a plain row, and a project's own page has no box around it. A field's name has the text's weight; only a
  sub-heading above several fields is bold. A bin in a row or on a card is neutral, as on the phone; red is for the bin
  of the open item and for the question that follows. Begin and Einde are beside each other in every form, at every width.
  A row that opens something lights up as a whole and ends in a chevron. On a phone's width a panel with three buttons
  shows them without icons, so they fit on one line.
- The desktop stays Fluent. What it shares with the phone is the structure (Settings as pages
  with the same summaries, switches for on and off, the same order of fields), not Material's
  shapes or colours.

### Planner on Android

Planner's Android app (`android/`) follows Material 3 with its own seed `#2D7FF9`, so it looks
the same as Windows and the web on every phone. Settings › Weergave offers a Dynamic color
switch on Android 12+ (device-only, off by default).

- Home-screen widgets (Glance) follow the phone's light or dark mode, whatever the app's own
  theme setting says (Wim, 2026-12-04: like his other widgets). On Android 12+
  their background is the launcher's wallpaper-tinted widget tone (accent2 50, 800 in the dark;
  Wim, 2026-12-04: as Assistant's widget, not the near-white app surface), with 28dp corners
  and a bold 16sp title, like the app's heavier titles.
- Top app bar: menu, the month as the title (the year only when it isn't this year) as a button
  that opens a date picker, the filter, search, settings. A phone has no Vandaag button (Wim, 2026-12-29): the chosen view tapped again
  goes there. On wide windows it is an icon in the bar
  beside the arrows, only while today is out of view. Every view menu runs Maand, Week, 3 dagen, Dag,
  Planning (Wim, 2026-12-29; `CalView.MENU`). On wide windows (840dp and up) the
  view switch is a connected button group in the bar; on a phone it is the floating toolbar (below); in between it is
  a full-width connected button group under the bar, each button as wide as its label; when the
  labels don't all fit (German, Italian on a narrow phone) only the chosen view keeps its label and
  the others show their icon. It slides away while the Taken sheet is pulled up.
- **The calendar on a phone** (Wim, 2026-12-28, after four mockups):
  - The views are a standard floating toolbar (64dp, icons with their name as label and tooltip, the chosen one a round primary fill: Wim, 2026-12-29) with
    the FAB 8dp beside it, centered as one group (`ViewToolbar.kt`, `ToolbarPlacement`). They leave after 40dp of scrolling
    down and return after 24dp up, and ride on the edge of the Taken sheet while fading between 20% and 80% of its way up.
  - The background is tinted (surfaceContainer). Dates and all-day items lie straight on it, and each hour of a day is a soft block in the
    panel colour, 3dp apart with 7dp corners (5dp in Week), in place of lines (Wim, 2026-12-29); Maand's tiles have the same gaps and corners.
    Only Planning lies on a panel with rounded top corners. Dark turns the colours
    around, as light has the brightest panel (`CalendarTones.kt`, Wim, 2026-12-29): backdrop surface, panel surfaceContainer, days one step lighter. The toolbar is surfaceContainerHighest there, so it has an edge over the hours.
  - The week row (Dag and Planning) and the fold-out month are one design (`MonthStrip.kt`, Wim, 2026-12-29): the row is the month
    folded to one line, 44dp cells, a letter and a number. No arrows: a swipe moves it.
  - A task dragged from a list hangs 16dp above the finger, so the finger never covers where it lands. An item moved within the calendar keeps its place under the finger.
  - No decorative shapes (scallops, flowers): it is a productivity app (Wim).
  - The folded Taken sheet is 24dp, only its handle.
- **Vibrations** (Android, `ui/Haptics.kt`, Wim, 2026-12-28; the system's own effects, so the phone's setting for touch feedback
  counts and no permission is needed):

  | Moment | Effect |
  | --- | --- |
  | Lifting an item | LONG_PRESS |
  | Dragging past a quarter; past a whole hour | SEGMENT_FREQUENT_TICK; SEGMENT_TICK |
  | Dropping, ticking off | CONFIRM |
  | Unticking | TOGGLE_OFF |
  | Starting and stopping a timer | TOGGLE_ON, TOGGLE_OFF |
- Calendar blocks are tonal: the calendar or project colour mixed into the surface (Android 26% light, 42% dark, without a
  border; PC 20% and 38% with a thin solid border) and onSurface text, so text reads on any colour.
  Time slots have the same colour as events, with the slot icon in front of the title (also on
  month chips; Wim, 2026-12-09); one shown as free (Beschikbaar) looks the same (Wim, 2026-12-29);
  planned tasks and routine moments are filled the same way in every view: Dag, 3 dagen, Week, Maand and
  Planning (`itemLook`, Wim, 2026-12-30; a routine done or skipped is lighter). Today is a filled
  primary circle with onPrimary text and the chosen day a primaryContainer one, wherever a date is marked (Wim, 2026-12-29, as Google
  Calendar); today chosen stays primary. Material's date picker can't fill today while another day is chosen, so it has a
  primary ring there. Weekend days have no colour of their own. The current time is an error-coloured line with a dot.
- Month (Android): every day is a tile, and each month's own corners are rounded (16dp); today's tile has no tint, only the circle; on the PC weeks are separated by a hairline. On a phone (and the website under 600 px) the chips are low, 14dp with 1dp
  between them and 11sp text, and the grid runs down to the Taken sheet, so a day shows about five items
  with five weeks on screen (Wim, 2026-12-24). On Android the weeks scroll on up and down, so the last week can be moved clear of
  the toolbar and "+", which lie over it. The PC keeps its 20 px chips.
- Tasks: rows show the tick circle (open, busy, done) in the project colour, the title, then the
  project's dot and name, the deadline (error colour when late) and the planning. Group headings
  are Title Small with the number of open tasks. Loading shows still placeholder rows; no
  projects or no open tasks show the empty state (`EmptyState`).
- The + button, the one way to make something new, opens a menu of extended FABs over a scrim
  (Afspraak, Projecttijd, Taak, Routine, Timer, each with its icon); it closes with back, a tap outside or
  the button itself (which turns into a close button). A tap on a free time in the calendar
  opens the same choice in a bottom sheet, at that time. No other "new task" or "new timer"
  buttons (Taken, the Tijd screen and the top bar have none). + rides on the list's top edge in
  every size, also when the list is full.
- Navigation (Wim, 2026-12-16): a bottom bar with Kalender, Taken, Routines and Tijd (a rail on
  the left on a tablet). The calendar's bottom sheet is the drawer: project chips on top, then
  tasks and routines in one list (each chip and card with a grip: drag for project time, tap to see only that project); it never slides under the system's gesture area. Taken, Routines
  and Tijd share one row on top (period chip, grouping chip, filter). The avatar at the end of the
  top bar opens Instellingen.
- One icon per concept on every screen (Wim, 2026-12-05): a project is a folder (Projecten in
  Settings, the Project field of a new task and a new timer), a time slot is the list icon
  (`ListAlt`: the + menu, calendar blocks, Planning and the Tijdslot field of a task), Bezet/Vrij
  keeps the briefcase. A form sheet's dismiss button is Annuleren; Sluiten only where the sheet has
  nothing to fill in. The Accounts tiles show the service's icon at full size (24dp), as the other
  settings tiles do. Every widget's title is the same 40dp line (16sp bold), the Week widget too.
- A widget keeps whole what it shows at every size (review of 2026-12-30). Under 150 dp wide the title is smaller, the date
  shorter ("Wo 30") and nothing stands beside it; a button and a day's circle get as big as the room allows; Maand always
  shows all its weeks. The line of now in Dag never crosses a title: over one, only its dot shows.
- In the widgets a time slot and an appointment are told apart as in the app (Wim, 2026-12-08):
  the same icon before the title (list for a slot, people for a meeting, calendar for any other
  appointment) and a slot's bar or block in the same colour as an appointment (`WidgetLine.mark`, `WidgetLine.alpha`).
- The new-task sheet leads each row with an icon, as the event editor (title, where, deadline,
  the database's other properties with an icon per type, link, planning).
- A time slot's tasks and an event's tasks are the same two-line list rows (72dp) in the look of
  the time entries on a task's screen: the title over the project's dot and name, then remove (×)
  and the drag handle at the row's end; a lifted row takes surfaceContainerHighest. The task picker behind "Taak toevoegen" / "Taak koppelen" shows each task's
  project dot, project and planning, as Taken does.
- Linked lists (a slot's tasks, an event's tasks; on Windows and the website also a task's time
  entries) are one block under a Title Small heading without a place icon: the rows, then as the
  last row a list item led by a + in the primary colour ("Taak toevoegen", "Taak koppelen"). Empty,
  the block holds only that + row, never a "Nog geen taken." line. Android: `LinkedSection` and
  `AddRow` in Common.kt; Windows/web: `LinkedSection` in Panels.jsx. Rule tests on both apps keep
  every list on it.
- A task row in Taken (Android and Windows/web, after the calendar-check icon, no words) shows its planning as the day with start and end ("za 5 dec 10:00–11:00", only
  the start for a task that keeps no end); the project, deadline and planning wrap onto a second
  line when they don't fit, so the project's name is never cut to nothing.
- Large text (Android's font size): rows give the title the room first. The hour labels of the day
  views stop growing at 130% so "08:00" stays on one line; a When row puts its label above the
  button; a Tijd entry moves its length into the line under the title; connected choices wrap to
  two lines instead of cutting the word.
- Accounts: every account, the main Google account too, is one tile with the service's icon, the
  name on its own line over its state and the actions under them on the right, lined up with
  "Account toevoegen".
- Pop-ups (AlertDialog) only for a yes / no / OK question; input goes in a bottom sheet or a
  full-screen form. Every bottom sheet is the one `InputSheet` (`ui/components/Common.kt`): a
  Title Large heading, the fields 8dp apart with 24dp side margins, then its `PanelActions`.
- A main action that can't be used yet (`btn primary` disabled, e.g. Opslaan before a change) is
  grey on Windows and the web too, not a faded blue (2026-12-14, UX review).
- Panel buttons (Wim, 2026-12-05: "zeker die buttons is echt de absolute basics"): every bottom
  sheet and full-screen form ends with the one `PanelActions` row (`ui/components/Common.kt`), on
  the right: delete or discard outlined in the error colour, then the way out or secondary action
  (Annuleren, Wissen, Terug) outlined, then the one main action (Maken, Opslaan, Starten, Stoppen,
  Klaar) filled. Screens pass `PanelAction` values, never buttons; `PanelActionsRuleTest` fails
  on a hand-built panel button. Yes / no questions (AlertDialog) and the date, time and planning
  pickers keep Material's text buttons. On Windows and the web the same rule holds inside
  `PanelActions` (one `btn primary` first, `btn` secondaries, delete as the red icon at the end;
  `panelActions.rule.test.js`); filters end with Klaar and Wissen there too. **Opslaan als standaard**
  is a filter's third action (Wim, 2026-12-17, Material's text button for a lesser action): a text
  button at the start of the same row on Android (`PanelActions(tertiary = …)`), a quiet `btn
  subtle` in the footer's `more` slot on Windows and the web, never on a line of its own. A filter applies the
  moment it changes; its Klaar only closes the panel (docs/ui-rules.md, "Filters apply at once"). The system's date and
  time pickers stay as they are. The running timer is a primaryContainer
  bar with 24dp corners and the time in tabular figures.
- Grouped tiles (Wim, 2026-12-04, the look approved on the Planner canvas): rows that belong
  together sit in one group on `surfaceContainer` with 20dp outer corners, 4dp corners between
  the rows and 2dp gaps (`TileGroup`, `Tile`, `Modifier.tile` and `tileShape` for lazy lists, in
  `ui/components/Common.kt` and `ui/theme/Shapes.kt`). The shared rows (`SettingRow`, `SwitchRow`,
  `ChoiceRow`, `FormRow`, `CheckRow`, `ChoiceField`) turn into tiles by themselves inside a group.
  Groups have 16dp side margins; a section title and a form's title line up with the text inside
  the tiles, at 32dp. Settings, the task list, Tijd, search results and every full-screen form use
  them; bottom sheets stay flat.
- Titles are heavier than Material's default (`PlannerTypography`: Display Small to Title Large
  in SemiBold), and a screen's main number (the total on Tijd) is Display Small in tabular figures.
- Settings is a list of its pages (Accounts, Agenda's, Projecten, Meldingen, Weergave), each row
  with an icon and what is set there now (`SettingsOverview`), then Back-up and the version. On the
  phone it opens behind the avatar with Agenda's and Projecten as two big tiles side by side
  (2026-12-17: icon in a circle, name, state at the bottom), then Accounts, AI-assistenten,
  Meldingen and Weergave, and the version; Back-up is on Accounts. Groups
  without a heading between them are 16dp apart; a page's first heading has no top padding. A
  page comes in with Material 3's "forward and backward" motion for Android (shared axis X,
  `Motion.sharedAxisX`): both pages move 30dp sideways in 300 ms with emphasized easing, the list
  fades out in the first 90 ms and only then the page fades in; back does the reverse. Before
  2026-12-04 both faded at once over a longer slide, which showed two pages through each other.
  With animations reduced the pages only fade. The
  top bar has a round tonal back button.
- A page's main switch is a pill in primaryContainer when on (`MainSwitchRow`): only "Afspraken
  en tijdsloten" on Meldingen. Other switches are rows with a check in the thumb when on.
- A choice of two or three is Material 3 Expressive's connected button group (`ToggleButton`s with
  the connected shapes, since 2026-12-05), the chosen one filled with a check (`ConnectedChoice`:
  theme, time format, the period on Tijd, Taken's filters, the day/start/end of a time, the view
  switch); a longer choice is a row that opens
  a menu (`ChoiceRow`). Theme shows a small light and dark calendar above it (`ThemePreview`), the
  one in use outlined.
- A warning that needs an action (notifications or exact alarms not allowed) is a tile in
  errorContainer at the top of its page, with its button.
- The colour picker's chosen colour carries a check. A calendar's picker offers Google's 24 calendar
  colours, a project's Google's 11 event colours; both also take any other colour.
- Search: a rounded search field; results start with a 40dp tile in the item's colour with a task
  or event icon.
- Closing a form with changes asks first ("Wijzigingen weggooien?": Weggooien or Verder
  bewerken). A field's error sits under the field in the error colour with an icon
  (`ErrorText`); a list that failed to load shows the message with Opnieuw proberen.
- Buttons keep Material's own height (40dp, with Material's 48dp touch target around it); no
  button is stretched to 48dp, so buttons side by side line up. A button with a leading icon uses
  Material's icon size, gap and padding (`ButtonDefaults.IconSize`, `IconSpacing`,
  `ButtonWithIconContentPadding` / `TextButtonWithIconContentPadding`).
- Touch targets are at least 48dp, also the handle that changes a block's length in the day
  views and the task rows of a time slot in the Planning view.
- On wide windows the Taken sheet and the Tijd screen keep a readable column of at most 640dp
  (`readableWidth`, `ui/theme/Layout.kt`), centred.
- Tijd without a project that keeps time shows the empty state (`EmptyState`) with a button to Settings.
- Widgets use the phone's Material You colours on Android 12+ (the app's own light and dark schemes before that) on a rounded, wallpaper-tinted background.
- A connected button's label is always one line (`ConnectedFit`): when the widest label doesn't fit beside the check, the chosen button shows only its fill; when it doesn't fit Material's 24dp padding either, every button gets 8dp side padding. All buttons of a group follow the same choice so they stay one height ("Deze maand" broke over two lines on 2026-12-06, "Syst-em" before 2026-12-05).

### Planner on a Wear OS watch

- Material 3 Expressive for Wear OS (Wear Compose Material 3, ProtoLayout Material 3 for tiles),
  dark only, with the phone's own dark palette (`PlannerColors` in `wear/…/ui/Theme.kt`, copied from
  the phone's `DarkColors`) on a black background. Tiles follow the watch's dynamic colours when the
  watch has them, with the same palette as fallback.
- The watch looks and reads like the phone and its widgets (Wim, 2026-12-06): the same tick circle
  for a task and a routine (open, busy, done; `WatchView.taskTick` / `routineTick`, 2026-12-16), events as cards with the colour bar's colour as
  tint and border, tasks as buttons, the project as a dot with its name, the same icons (Flag for a
  deadline, EventAvailable for the planning, ListAlt for a time slot, Schedule, Place, Videocam),
  the same words, the phone's language setting and its 12/24-hour clock, "10:00–11:00" without
  spaces, days as "za 5 dec", time so far as h:mm:ss and worked time as "3 u 52". A task that keeps
  only a start in the calendar shows only its start time, as on the phone.
- Round screens first: lists scale at the edges (TransformingLazyColumn), the main action of a
  screen is the edge button at the bottom (Starten, Stoppen), headers are short list headers.
- Kalender, Taken, Routines and Tijd are four pages, in the order of the phone's four places, with a page indicator.
  No page titles (Wim, 2026-12-06): as in Google's watch apps, the time sits on top and the first
  list header says where you are: "Vandaag zo 6" on Kalender, the first group on Taken,
  "Vandaag 3 u 52" (worked today) on Tijd.
- Appointments and time entries are cards tinted with their calendar's or project's colour, the
  time on top, the title under it (Google's watch calendar). Every card and button in a list morphs
  at the round edge (`SurfaceTransformation`), and plain text keeps 12% of the screen width free on
  each side, so nothing is cut off by the round screen. Tasks are buttons with their tick circle in
  the project's colour.
- **Something for a whole day is one slim line** (Wim, 2026-12-30: "All day events are too tall"): 32dp at the normal font size,
  half an appointment; appointments, tasks and routines alike (`SlimRow`). An open task whose day has passed keeps two lines, with that
  day in red. Material's card is never lower than 64dp and its button never lower than 52dp, whatever least height they get.
- The name of a part of a list (a day, a deadline group, a routine section, Agenda's and Projecten in Filter) is in primary, "Te laat" in the
  error colour; the name of a page or form is white.
- An icon stands right beside its text, also when that breaks over two lines (`HugText`). The timer's ring is open at the bottom,
  where the button is.
- A detail page (an appointment, a task) and an empty list (only a note such as "Niets gepland")
  sit in the middle of the round screen when they fit, not right under the time; longer content
  starts at the top and scrolls (Wim, 2026-12-07).
- No question-word labels and no help text.
- Tiles fit any round size: the Timer starten and Taken vandaag tiles show one button below 225dp
  and two from 225dp, sharing the space between title and edge button. Each tile has a picture in
  the tile picker (`drawable-nodpi/tile_preview_*.png`, language-neutral, drawn with Planner's blue).
  The icon above a tile is drawn by Wear OS from the service's `android:icon`: an adaptive icon with a
  monochrome layer (`drawable/ic_tile_*.xml`), so it takes the watch's colors like the tile itself.
- Yes/no questions (Taak voltooien?, Timer wisselen?) are Wear's alert dialog with ✓ and ✕; what the
  phone answered shows as Wear's short confirmation (success or failure), never as a form.

## Audit of 2026-12-15 (phone, PC, website)

- **Tops of Taken, Routines and Tijd** (2026-12-16, phone, PC and web): one row with the grouping chip, the list's period chip (only grouped per project) and the filter, then the list with the summary (its own period menu) as its first row. On the phone the tab row (period and grouping chips, filter) stays put and the summary is the list's first row, scrolling away with it (2026-12-16); on a website under 600 px the top bar and the tab's bar do the same (`lib/scrollAway.js`), the summary scrolls with the list. Reduced motion is respected.
- **FAB**: the same plain icon-only button on every tab (Wim, 2026-12-16), with the tab's own icon: + on Kalender (opens the menu of what to
  make), a new task on Taken, a new routine on Routines, ▶ on Tijd.
- **Phone on its side**: the rail with the tasks beside the calendar, as a tablet, but without the timer bar (`WindowLayout.timerBar`): it
  would take half of the hours. The running timer is a dot on Tijd and a card there, as upright.
- **Motion and loading (Android)**: movement, size and opacity use the theme's `MotionScheme` springs (`Motion.kt`); only the page change is a
  fixed 300 ms. Ticking off springs the circle's fill open. Icon buttons change shape while pressed. A page or list that loads shows
  Material's loading shape (`Loading`); only a button and a row's own small state keep a ring.
- **Thin marks in the dark**: a tick ring and a widget's or watch's icon are the item's colour, 40% toward white
  (`lightened`), as on the PC.
- **All-day row** in Dag, 3 dagen and Week: 6 lines (fewer in a low window: at most two fifths of its height, never under 3), more fold into "+N"; "+N" opens all, a chevron in the hour column folds them again (phone and narrow website).
- **Sticky group headings** with a count (Tijd: total) on every grouped list.
- **Bottom sheets:** fields scroll, the buttons stay visible underneath.
- **PC under 600 px:** the rail of four places becomes a bar at the bottom (2026-12-16).
- **Narrow Week columns:** a block too narrow for a word shows the start of its title, never one letter per line.
- **Linked tasks in a slot's panel** take two lines (title; deadline and project), as on the phone.
- **Search** sorts by score, then the nearest date, then title.

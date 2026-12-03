# Design

Time Tracker for Notion (Android) is one of the sibling Android apps (Watchlist, Time Tracker
for Notion, Snoozer, RSS Reader and Noter for Notion) that share one design language.

The shared rules (every section except "This app") have their master copy in `DESIGN.md` of
the android-app template (`wimvdon/android-app`). Change them there first, then copy them
unchanged to every app. Only the "This app" section belongs to this repository.

## Icons

- One meaningful shape with one diagonal gradient through neighbouring hues (top left to bottom
  right). The shape itself says what the app does: no symbol dropped into a box, no shape inside
  a shape, no thin outlines, glass or drop shadows.
- Every app uses the same padding: the shape is centred, and its furthest point lies 26.3dp from
  the middle of the 108dp adaptive canvas (Clauder's ring), well inside the 66dp safe zone. Shapes
  built around a centre (rings, dials) keep that centre in the middle.
- No coloured backgrounds. Android needs a background layer, so the adaptive-icon background is
  plain white (`#FFFFFF`, `res/drawable/ic_launcher_background.xml`). A detail inside the shape
  (a check, a play button, a bell) is white.
- A themed (monochrome) layer: the same shape, with the detail cut out.
- Every other icon of the app follows the same shape. Only icons the system shows as a tile get
  the white background: the launcher icon, home-screen shortcuts, TV banners and the icons of an
  installed web app on a phone (maskable and Apple touch icons). Everywhere else the shape stands
  on its own: in-app logos, the TV home row logo, the status bar (notification) icon, Quick
  Settings tiles, web favicons, desktop web app and Windows icons, and extension icons.
- The app's colour scheme follows its icon: the Material seed colour is the gradient's middle
  stop.

| App | Shape | Gradient |
| --- | --- | --- |
| Watchlist | Wide TV screen with a fat check on its right side | `#3D7BFF` → `#7A5CFF` → `#D15CE6` |
| Content | A C built from the feed symbol's dot and arcs | `#4FC3F7` → `#0091EA` → `#0D47A1` |
| Player | Three uneven bars on their side, close together | `#FFA23A` → `#F0243A` → `#A0105E` |
| Clauder | Progress ring of six segments around a check | `#FAA75E` → `#DA6440` → `#A52E52` |
| Quick Settings | Settings cogwheel with a lightning bolt | `#4FC3F7` → `#3D7BFF` → `#5B4FD9` |
| TV Favorites | Heart with a play button | `#FF7AA8` → `#E83A7A` → `#A82BC4` |
| Screensaver | Crescent moon | `#B388FF` → `#7C4DFF` → `#4527A0` |
| Time Tracker for Notion | Clock dial with one hand and the elapsed time as a slice | `#FF8A3D` → `#F04438` → `#C81E5A` |
| Snoozer | Nine-lobed cookie with a bell and a Z on it | `#22C3B4` → `#3E7BDA` → `#4E5BB0` |
| Noter for Notion | Sticky note with its bottom right corner folded over and two lines of text | `#FFC94D` → `#F5A623` → `#E8710A` |

## Colour

- Each app's fallback palette is a full Material 3 tonal scheme generated from its icon's
  middle gradient stop, so every colour role is set (none fall back to Material's purple).
- Settings › Theme offers System / Light / Dark and, on Android 12+, a Dynamic color switch.
  Dynamic color is off by default so the app's own colours show.
- The status and navigation bar icons follow the app's theme, not the system's
  (`SystemBarsFollowTheme`).
- `android:windowBackground` (and the splash background) matches the theme's background.

## Material 3

- Top app bars are Material's `TopAppBar` family with the default title style
  (Title Large, regular weight). Weight is not used to make app bar titles stand out.
- Emphasis through weight is kept for hero content (a title on a detail page, a big number).
- Button labels are in sentence case and short: the action in one to three words ("Watched",
  "Open settings", "Retry"). The screen around the button gives the context, so a label never
  repeats it ("Watched", not "Mark as watched"); explanations go in the text above the button.
  Longer wording is fine in menus and for screen readers (`contentDescription`).
- Icons come from Material's Rounded set; direction-dependent icons use `AutoMirrored`.
- Cards and grouped surfaces use the `surfaceContainer*` roles.
- Components keep Material's shape scale (`MaterialTheme.shapes`). App-level containers use
  `AppShapes`: `Group` (24dp) for banners and grouped content, `Item` (20dp) for tiles and
  highlighted rows.

## Navigation and structure

Follows Material 3's split between destinations and actions:

- Top-level destinations (two to five) sit in Material's `NavigationBar`, docked at the bottom
  edge. On wide windows an app may switch to a `NavigationRail` with the same destinations in
  the same order. A selected destination shows its filled (Rounded) icon, the others their
  Outlined icon, as Material's navigation guidelines describe. Floating bars (M3 Expressive's floating toolbar) are for actions on the
  current screen, never for switching sections.
- Tabs are only for peer views of the same content. Chips filter or sort a collection; they are
  not navigation and not general buttons.
- Every other page is a child page: a top app bar with a back arrow, no navigation bar.
- One FAB at most, for the screen's main action (add, start). Destructive actions never sit in
  a FAB or next to routine actions without separation, and ask for confirmation or offer Undo.
- Lists are lists: `ListItem` rows (or rows with the same paddings), separated by spacing or
  dividers. A card is for a unit that stands on its own (a poster, a banner, a running timer),
  not for every row or section.
- Rows that scroll sideways (posters, trailers, chips) keep one height while they scroll: text
  under a tile has a fixed number of lines (two for a title, one for a caption, ending in "…"),
  and a missing line still takes its space. Otherwise the row grows and shrinks as tiles with
  longer titles scroll into view, and everything below it jumps.
- Content keeps a readable width on wide windows: lists, forms, settings and text stay at most
  640dp wide and centred (`Modifier.readableWidth()`). Grids of posters or cards and pictures
  may use the whole width.

## Reordering

Every list the user can put in their own order works the same way (`ui/theme/Reorder.kt`):

- A drag handle (the six-dot grip, `DragHandle`) at the end of each row. Dragging it moves the
  row at once; the dragged row lifts with a shadow on `surfaceContainerHigh`, with a haptic tick
  when the drag starts. The new order is saved when the row is dropped.
- No up and down arrows. Screen readers get Move up and Move down as actions on the handle (or
  on the row in a list with its own drag code).
- A row that can't move (for example a destination locked last) shows what it is instead of a
  handle, such as a lock, and other rows can't pass it.
- Short lists use `ReorderableColumn`. A long or lazy list, or one with sections, may build
  its own drag on the same look and handle.
- Cards in a grid (a staggered grid of notes) are moved with a long press instead, as on a
  home screen: a grid has no row end for a handle.

## Settings screen

Built from `ui/theme/SettingsKit.kt`, so every app's settings look and behave the same. It
follows the Android and Material 3 settings pattern: one scrolling list, grouped by headers.

- `SettingsScaffold`: a large top app bar ("Settings") that collapses on scroll, with a back
  button, over one list, at most 640dp wide.
- `SettingsSection`: a section header (Title Small in the primary colour) above its rows. No
  cards and no collapsing: every setting is visible and one tap away.
- Rows inside a section:
  - `SwitchSetting`: a `ListItem` with a switch; the whole row is the switch and the change
    applies at once (no Save button).
  - `SettingItem`: a `ListItem` that opens something (a page, a dialog, another app), with a
    chevron or "opens elsewhere" icon when it leaves the screen.
  - `ExpandableSetting`: a row that shows longer instructions below it (setup steps most people
    read once).
  - `SettingsBlock`: anything else (a text field, segmented buttons for a single choice among
    two to four options, an explanation, a button), lined up with the rows' text.
- A choice among more than four options, or with long labels, opens a dialog with radio buttons
  from a `SettingItem` that shows the current value.
- Sections in this order, leaving out what an app does not have:
  1. Connection (account, API key, sync)
  2. The app's own features
  3. Shortcuts and integrations
  4. Appearance (`AppearanceSettings`: Theme, then Dynamic color)
  5. Language and formats
  6. `SettingsFooter`: app name and version, plus links such as data sources

## Motion

- Material 3 easing and duration tokens in `Motion`.
- Screens change with the shared-axis X transition (`Motion.sharedAxisX`, 30dp).
- State changes fade through (`Motion.fadeSpec`).
- Decorative animation is skipped when the user turned animations off
  (`rememberReducedMotion()`).

## Loading

- Content that loads over the network shows placeholders while it loads for the first time
  (`ui/theme/Skeleton.kt`), shaped like what will appear: poster tiles, list rows, form fields,
  lines of text. A soft highlight sweeps across them; with animations off they stay still.
- Screen readers read the placeholders out as one "Loading…" element.
- A refresh keeps the content on screen and shows pull-to-refresh or a small progress
  indicator instead; a busy button shows a spinner in place of its icon.
- An app with nothing to load (Snoozer) leaves `Skeleton.kt` out.

## Empty and setup states

Every screen that can be empty uses `EmptyState` (`ui/theme/EmptyState.kt`), so an empty
screen looks the same in every app:

- Centred in the space below the app bar, at most 360dp wide, and scrollable so pull-to-refresh
  keeps working.
- An icon in a 72dp `secondaryContainer` circle that says what is missing (a bookmark for an
  empty watchlist, a key for a missing API key), a title in Title Large that says what the state
  means ("No feeds yet"), and, when it helps, one or two sentences in Body Medium on how to fill
  the screen or what will appear here.
- At most two buttons, for the next useful step: a filled `Button` for the main one, an
  `OutlinedButton` or `TextButton` for an alternative. No button when there is nothing useful
  to do (a list that fills by itself).

The same component covers four situations:

| Situation | Example | Button |
| --- | --- | --- |
| Nothing here yet | "No watched movies" | The way to add something, if there is one |
| Nothing matches | A search or filter found nothing | "Clear filters" when filters are on |
| Couldn't load | The network failed and there is nothing to show | "Retry" |
| Setup needed | Not signed in, no API key, a permission missing | Straight to the place that fixes it ("Open settings") |

- A setup-needed state replaces the screen's content: a screen that can't work shows what to
  do, not a disabled screen with a small banner above it. Apps that need the same setup use the
  same words (Time Tracker for Notion and Noter for Notion both say "Connect to Notion").
- A banner (a `Group`-shaped card at the top) is only for something worth knowing while the
  screen still works. An error from an action on a screen that has content is a snackbar.

## Wording

Shared settings and actions use the same words in every app and language (strings are kept in
English, Dutch, German, French, Spanish and Italian).

| Meaning | en | nl | de | fr | es | it |
| --- | --- | --- | --- | --- | --- | --- |
| Theme: follow the device | System | Systeem | System | Système | Sistema | Sistema |
| Theme: light / dark | Light / Dark | Licht / Donker | Hell / Dunkel | Clair / Sombre | Claro / Oscuro | Chiaro / Scuro |
| Settings section | Appearance | Weergave | Darstellung | Apparence | Apariencia | Aspetto |
| Wallpaper colours | Dynamic color | Dynamische kleuren | Dynamische Farben | Couleurs dynamiques | Color dinámico | Colori dinamici |
| Back | Back | Terug | Zurück | Retour | Atrás | Indietro |
| Cancel / Save | Cancel / Save | Annuleren / Opslaan | Abbrechen / Speichern | Annuler / Enregistrer | Cancelar / Guardar | Annulla / Salva |
| Clear | Clear | Wissen | Löschen | Effacer | Borrar | Cancella |
| Retry | Retry | Opnieuw proberen | Wiederholen | Réessayer | Reintentar | Riprova |
| Dynamic color, supporting text | Use colors from your wallpaper | Kleuren van je achtergrond gebruiken | Farben deines Hintergrundbilds verwenden | Utiliser les couleurs du fond d’écran | Usar los colores del fondo de pantalla | Usa i colori dello sfondo |
| Go to settings | Open settings | Naar instellingen | Zu den Einstellungen | Ouvrir les paramètres | Abrir ajustes | Apri impostazioni |
| Setup needed (Notion apps) | Connect to Notion | Verbind met Notion | Mit Notion verbinden | Connexion à Notion | Conéctate a Notion | Collegati a Notion |
| Close a dialog that only shows something | Close | Sluiten | Schließen | Fermer | Cerrar | Chiudi |
| Finish an editing mode | Done | Klaar | Fertig | OK | Listo | Fine |
| Leave an account | Sign out | Uitloggen | Abmelden | Se déconnecter | Cerrar sesión | Esci |
| Screen reader: reorder handle | Reorder | Volgorde wijzigen | Neu anordnen | Réorganiser | Reordenar | Riordina |
| Screen reader: move a row | Move up / Move down | Omhoog / Omlaag | Nach oben / Nach unten | Monter / Descendre | Subir / Bajar | Sposta su / Sposta giù |

- Prefer the shortest clear wording ("System", not "Follow device (Auto)").
- American spelling in English ("color").
- Address the user informally in Dutch, German, Spanish and Italian (je, du, tú, tu) and with
  "vous" in French.
- Labels and buttons in sentence case.
- Help text only says what the screen doesn't: a consequence ("Your SIMKL lists stay as they
  are"), where data goes, or a term people may not know. It never restates a label ("Hide
  specials" needs no "Leave out special episodes"), describes a standard control (drag handles,
  switches, tapping a row) or explains why the app was built this way. One sentence where
  possible; longer setup steps go in an `ExpandableSetting` or the user guide.
- Buttons name the action as briefly as the language allows; drop "mark as", "markeren als",
  "als … markieren" and the like when the screen already makes it clear ("Gezien", not
  "Markeren als gezien").

## Shared design kit

These files live in each app (the template does not include them). They are identical in every
app apart from their package (and `R` import) lines. Copy a change to the other repositories:

- `ui/theme/Motion.kt`: motion tokens, the shared-axis transition and `rememberReducedMotion()`.
- `ui/theme/Shapes.kt`: `AppShapes`.
- `ui/theme/SystemBars.kt`: `SystemBarsFollowTheme()`.
- `ui/theme/Skeleton.kt`: loading placeholders (`Modifier.skeleton()`, `SkeletonLine`,
  `SkeletonBlock`).
- `ui/theme/EmptyState.kt`: `EmptyState` for empty, no-result, failed and setup-needed screens
  (see "Empty and setup states").
- `ui/theme/SettingsKit.kt`: the settings screen components above. It also needs
  `drawable/ic_arrow_back`, `drawable/ic_expand_more` and the strings `section_expanded` and
  `section_collapsed`.
- `ui/theme/Layout.kt`: `ReadableWidth` (640dp) and `Modifier.readableWidth()`.
- `ui/theme/Reorder.kt`: `DragHandle` and `ReorderableColumn` (see "Reordering"). It also
  needs `drawable/ic_drag_handle` and the strings `action_reorder`, `action_move_up` and
  `action_move_down`. An app without lists to reorder (Snoozer) leaves it out.

## This app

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
- Start is green and Stop is red whatever the theme or wallpaper colours (a workspace colour
  replaces the green), so their meaning never depends on Dynamic color.
- The icon is a round dial in orange → red → magenta with a white elapsed-time slice (35%
  opaque), a white hand and a white pivot. On Android it sits on the shared white background; on
  Windows (app, taskbar, installer) it stands on its own, bare, with no background. The tray shows
  the same dial, grey while idle and in the running workspace's colour. The Android launcher
  shortcuts show it in the workspace colour on white.
- The launcher icon comes from `windows/scripts/generate-icons.cjs` (`npm run icons`), which
  also draws the Windows icons. Edit the artwork there, not the generated XML.
- The Windows app is not covered by this file. Its timer follows the same order in Fluent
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
- Layout: a top bar (brand, main tabs, the running timer, search, new, refresh, settings), the
  calendar with its own toolbar inside its frame (Vandaag, arrows, the period as the page title,
  views, the Agenda filter; Wim, 2026-12-03), and a Taken / Tijd sidebar from 900 px (the
  button that opens Taken as a board sits on the tab row); under 900
  px the sidebar becomes a dock at the bottom that folds away. Under 600 px Vandaag is a calendar icon (as in Google
  Calendar) and the period and the view list get shorter (ending in …) rather than wrapping.
- A block takes its calendar's colour, or its project's colour for tasks and time slots. Kinds of
  appointment are told apart by an icon (plain, meeting with guests, time slot with its tasks), not
  by colour alone. Past blocks are faded; the current time is a red line; tracked time shows as a
  thin bar beside each day. The time line on a block is the text colour mixed 85% into the surface,
  not the lighter secondary text, so it reads on every tint. While events load, a small ring shows
  in the calendar toolbar, in a place that is always kept free so the toolbar does not jump.
- A task card has a drag handle (`ReOrderDotsVertical16Regular`) after its colour bar, shown on
  hover or keyboard focus (always on touch screens); the whole card drags.
  Task rows inside a time slot or meeting in the calendar show the same handle, small, before
  the title.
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
- A required extra field carries "* verplicht" after its name; its error shows under the field.
- One "+" in the top bar makes everything new (Afspraak · Tijdslot · Taak · Timer as a segmented
  choice at the top of its side panel); no other "new" buttons elsewhere. A drag on the empty grid
  opens the same panel for that time. The mini timer, which has no top bar, keeps "Nieuwe timer".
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

### Planner on Android

Planner's Android app (`android/`) follows the Material 3 rules above with its own seed
`#2D7FF9`, so it looks the same as Windows and the web on every phone. As the shared rule says,
Settings › Weergave offers a Dynamic color switch on Android 12+ (device-only, off by default).

- Top app bar: menu, the month as the title (the year only when it isn't this year) as a button
  that opens a date picker, Vandaag, previous, next, search. On wide windows (840dp and up) the
  view switch (Dag / 3 dagen / Week / Maand) is a segmented button in the bar; on a phone it is
  in the drawer, where the chosen view has a filled icon.
- Calendar blocks are tonal: the calendar or project colour mixed into the surface (20% light,
  38% dark) with a thin border in the colour and onSurface text, so text reads on any colour.
  Time slots use a lighter tint and a dashed border; events shown as free have a dashed border;
  planned tasks are a plain surface with a 1.5dp border in the project colour. Today is a primary
  circle; the current time is an error-coloured line with a dot.
- Month: weeks are separated by a hairline, not a box per day; the chosen day is a
  secondaryContainer tile with 12dp corners.
- Tasks: rows show a status icon (open, busy, done) in the project colour, the title, then the
  project's dot and name, the deadline (error colour when late) and the planning. Group headings
  are Title Small with the number of open tasks. Loading shows still placeholder rows; no
  projects or no open tasks show the shared empty state.
- The + button, the one way to make something new, opens a menu of extended FABs over a scrim
  (Afspraak, Tijdslot, Taak, Timer, each with its icon); it closes with back, a tap outside or
  the button itself (which turns into a close button). A tap on a free time in the calendar
  opens the same choice in a bottom sheet, at that time. No other "new task" or "new timer"
  buttons (Taken, the Tijd screen and the top bar have none). While Taken is pulled up, + rides on
  the sheet's top edge instead of the sheet sliding under it.
- The new-task sheet leads each row with an icon, as the event editor (title, where, deadline,
  the database's other properties with an icon per type, link, planning).
- A time slot's tasks are list rows (at least 64dp): a drag handle in the icon column, the title
  over the project's dot and name, and remove; a lifted row takes surfaceContainerHigh.
- Pop-ups (AlertDialog) only for a yes / no / OK question; input goes in a bottom sheet or a
  full-screen form. Every bottom sheet is the one `InputSheet` (`ui/components/Common.kt`): a
  Title Large heading, the fields 8dp apart with 24dp side margins, then the buttons at the end
  in Material's order (Cancel or Back, then the primary action on the right). The system's date and
  time pickers stay as they are. The running timer is a secondaryContainer
  bar with the time in tabular figures.
- Settings: a large top app bar with back; switches and checkboxes take the whole row; Theme is a
  segmented button and Language a dropdown (exposed dropdown field, too many options for a row); the chosen colour in the colour picker carries a check.
- Search: a rounded search field; results start with a 40dp tile in the item's colour with a task
  or event icon.
- Closing a form with changes asks first ("Wijzigingen weggooien?": Weggooien or Verder
  bewerken). A field's error sits under the field in the error colour with an icon
  (`ErrorText`); a list that failed to load shows the message with Opnieuw proberen.
- Touch targets are at least 48dp, also the handle that changes a block's length in the day
  views and the task rows of a time slot in the Planning view.
- On wide windows the Taken sheet and the Tijd screen keep a readable column of at most 640dp
  (`readableWidth`, `ui/theme/Layout.kt`), centred.
- Tijd without a project that keeps time shows the shared empty state with a button to Settings.
- Widgets use the app's own light and dark colour schemes on a rounded surface.

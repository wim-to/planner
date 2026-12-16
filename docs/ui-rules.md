# UI rules

One way to show each kind of thing, on every screen and on both apps. Wim, 2026-12-05: "Ik vind
het wel crazy dat ik nog zoveel ui inconsistenties eruit moet halen […] Het gaat natuurlijk niet
alleen om knoppen." These rules came from laying every screen of both apps next to each other and
picking one look per pattern. Before a screen is built or changed, check it against this list;
in a UX pass, compare screens with each other, not each screen on its own. Tests guard the rules
that a test can see (end of this page). `docs/design.md` has the rest of the look.

## Panels and sheets

- **Input lives in a side panel (Windows/web) or a bottom sheet / full-screen form (Android).**
  Pop-ups only ask yes / no / OK.
- **Buttons** go through the shared panel-actions row: one filled main action (Maken, Opslaan,
  Starten, Stoppen, Klaar), the way out or a second action (Annuleren, Wissen, Terug) outlined,
  delete outlined in the error colour (Windows/web: the red delete icon). Android: delete,
  secondary, main, right-aligned at the bottom. Windows/web: main action first. Yes / no
  questions use two text buttons. Never a hand-built panel button.
- **Header:** the panel's kind ("Taak", "Afspraak") with one close button; nothing else.
- **Filters apply at once** (Wim, 2026-12-06: "filters automatisch updaten wanneer je
  parameters selecteert"). In every filter panel (Agenda, Taken, Tijd, and so the Kalender
  sidebar and the Taken widget, which follow Taken's filter) each checkbox, chip, toggle, choice
  and day is written the moment it changes, and the calendar and the lists follow while the panel
  is open. A filter panel keeps no draft: **Klaar** only closes it (the panel's one main action,
  as on every panel), Wissen puts everything back at once.
  Anything the calendar works out once and remembers (the month view's days, the folded-out
  month's dots) is keyed on what the filter changes (`CalendarModel.viewSettings`, which holds
  this device's own calendar filter), so it redraws at once too (Wim, 2026-12-07).

## Fields

- **A value is cleared in its own picker, never with a ✕ beside it** (Wim, 2026-12-16: clearing
  must not happen by accident). A date or time: Wissen in its picker (phone: the date and time
  dialogs; PC/web: Clear in the calendar, or empty the text). A choice: Geen in its list. A linked
  task: Geen taak in the task picker. Rows of a list (reminders, guests, tasks in a slot or
  meeting, routine moments) keep their ✕, and so do search boxes. Guarded by `uiRules.test.js` and
  `UiRulesTest`.

- **The title is the heading**, edited in place (Windows/web `TitleInput`, Android `PlainField`
  in headline style). Never a boxed field labelled "Titel". An empty title shows "Titel
  toevoegen" in the placeholder colour.
- **One project line** under the title of a task, a time entry and a Toggl entry: the project's
  dot and name, then the icon of the service that keeps it (`ProjectLine`, Android `Common.kt`,
  Windows/web `ui.jsx`). A time entry's description is its title, as a task's title is: on the
  new-timer form, the stop form, a logged or running entry and a Toggl entry it is the heading,
  named "Titel" ("Titel toevoegen" while empty), never a field called "Beschrijving".
- **Every field row starts with the icon of its concept**, the same icon on every panel and on
  both apps (Windows/web `FIELD_ICON` and `propIcon` in `fieldIcons.jsx`, Android `FormRow` /
  `SheetRow` icons and `fieldIcon`): date, time, calendar, availability, guests, location,
  description, project, time slot, deadline, planning, status, task, link, and a Notion
  property's icon by its type.
- **Android forms are flat rows**, never boxed text fields: text with `PlainField`, a choice with
  the one `ChoiceField` look (small label over the value, a drop-down arrow at the end, the whole
  row tappable), dates and times as text at the row's end (`DateText`, `TimeText`). Date and time
  buttons (`DatePickerButton`) stay for filters and the period picker, where they stand alone.
- **Dropdowns** are the shared one on each app: Windows/web `Select` (`components/Select.jsx`),
  Android `ChoiceField`, `MultiChoiceField`, `ChoiceRow` or `MenuRow`, all opening `OptionsMenu`
  (`Common.kt`). A list of more than 8 options gets a search field on top (Wim, 2026-12-06:
  "dropdowns met veel opties doorzoekbaar"): type to narrow, case and accents don't matter, every
  word must match. Up to 8 options stay a plain list (Windows/web: the system's select). Never a
  hand-built `<select>` or a `DropdownMenu` over a list of data; a plain `DropdownMenu` is only
  for a fixed menu of actions.
- **Two or three options** are a connected choice (Android `ConnectedChoice`, or `ConnectedRow`
  for a settings row with its name above the buttons) or a segmented control (Windows/web
  `Segmented`), never a drop-down, in forms and in settings alike. Bezet / Beschikbaar is one;
  so are 24 / 12 uur, Dag / Week / Maand and "De datum is" Deadline / Planning.
- **Labels** are the plain field name in the same style on every panel. Shared words: Begin and
  Einde (never Starttijd / Eindtijd / Van / Tot), Opslaan (never Bewaren), Wissen, Annuleren,
  Klaar, Uitloggen.
- **No help text** under a field. A line under a field only states a consequence the screen
  can't show (a repeating Google task's planning stays in Google).
- **A project's task sources and its time tracking are cards** of the same look (Windows/web
  `SourceCard` in `Settings.jsx`, Android `SourceCard` in `ProjectEditor.kt`; Wim, 2026-12-06):
  where it is kept (the service's icon and the database, list or service name) with its actions
  on top, its settings inside. Each group has its own heading (Takenbronnen, Tijdregistratie);
  the heading names the group, the card says where the data is kept.
- **A field that belongs to the field above it** is indented under it with the shared `Nested`
  (Android `Common.kt`, 16 dp; Windows/web `ui.jsx`, `.nested`): the running and stopped values
  under Statusveld, an extra field's Standaardwaarde, the assignee under "Alleen mijn taken" and
  Toggl's client or project under its scope.
- **Empty optional values** show "Geen" or the value they fall back to ("Nu") in the placeholder
  colour, not a hint.
- **A required field** has an asterisk after its name ("Titel *", "Taak *", an extra field
  set to Verplicht), as Material 3 marks required text fields, and nothing else: no "… is
  verplicht" placeholder or "(verplicht)" label. Screen readers hear "verplicht". Left empty when it
  is needed, the name turns red with "Vul dit veld in." under it. Only the shared pieces mark it:
  Windows/web `<Field required>`, `RequiredMark` and `<TitleInput required>` (`ui.jsx`), Android
  `requiredLabel` (`Common.kt`).
- **A day with its times** (an appointment, a time slot, a task's planning, every timer form) is
  given the same way: Windows/web the shared `TimeFields` (Datum, Begin, Einde) or a task's
  `PlanInputs`, Android one `WhenRow` with its day-and-times picker (`TimerWhenRow` for timers,
  without a label: the value at the start of the row, as an appointment's date).
- **No question words as labels or headings** ("Wanneer", "Waar", "Wie", "Wat", in any language;
  Wim, 2026-12-06, said many times). A row names its field ("Planning", "Deadline", "Locatie") or
  shows only its value.

## Lists and rows

- **Row actions are plain icon buttons** (no filled or tonal icon buttons in a list row), in the
  same place on Taken and Tijd: start on the left, open and archive at the end (those two follow
  the settings that turn them on).
- **Linked tasks** in a slot or meeting are the same rows everywhere (see `docs/design.md`).
- **Row details are an icon and a value**, never a sentence: a planned task shows the
  calendar-check icon and "za 5 dec 10:00–11:00", not "Ingepland op …".
- **A task row starts with its status circle** in its project's colour, in every list and every
  widget, whether or not the task can be ticked off. A colour bar marks an event, never a task (exception: the PC task card's project bar, `docs/design.md`). In
  a widget the circle is only a mark: no widget control smaller than 48dp reacts to a tap.
- **Day labels** in lists are written out the same way ("za 5 dec").

## Text and colour

- Text styles come from the theme (Material type scale on Android, the CSS variables on
  Windows/web). No font size or weight set on a single screen, outside the calendar grid and the
  theme.
- Colours come from the theme roles. No hex colour on a screen, outside the theme and the shared
  components.
- Icons: Material Symbols rounded/outlined on Android, Fluent 2 on Windows/web; icon colour
  `onSurfaceVariant` (Android) / `--text-2` (Windows/web) unless the icon carries a state.

## What the tests check

- Android `UiRulesTest`: every list of options goes through `OptionsMenu` (plain `DropdownMenu`
  only for the three action menus); no boxed text fields, stand-alone date/time buttons or exposed drop-downs
  in forms; no filled or tonal icon buttons in Taken and Tijd rows; no dividers in forms; no
  `fontSize` / `fontWeight` / `.sp` or `Color(0x…)` outside the theme and shared components; no
  "Bewaren", "Starttijd" or "Eindtijd" in Dutch; every item screen uses `ProjectLine`; no
  "Ingepland op"; no string that is only a question word; no drop-down over a choice of two
  (`listOf(false, true)`, deadline or planning). `PanelActionsRuleTest` guards the buttons, `DependentFieldsRuleTest` the
  indented fields of the project panel, `RequiredFieldsRuleTest` the required marks, `WidgetTaskRowRuleTest` that every widget task row
  starts with the same circle (`TaskMark`), never a colour bar, and that no widget button is smaller
  than 48dp, `ThemeRuleTest` that every window follows Dynamic color like the app, `FiltersApplyRuleTest`
  that the filter sheets keep no draft, Klaar only closes them and what the calendar remembers is
  keyed on the filter, `WidgetFirstFrameRuleTest` that a widget draws with this phone's values already read.
- Windows/web `select.rule.test.js`: no `<select>` outside `Select.jsx`, the long-list
  search stays in `Select` and the multi-select, and no `Select` with two or three fixed options. `uiRules.test.js`: every `Field` and hand-made field label on an item panel has its
  icon, no title in a labelled field, the shared Dutch words, `ProjectLine` on every item panel and
  a timer's and a time entry's description as its title, no string that is only a question word.
  `panelActions.rule.test.js` guards
  the buttons, `nested.rule.test.js` the indented fields of the project panel,
  `required.rule.test.js` the required marks, `sourceCard.rule.test.js` that task sources and
  time tracking are the same card, `filters.rule.test.js` that the filter panels keep no draft,
  every control writes on change and Klaar only closes the panel. Android `UiRulesTest` checks the
  same cards in the project editor.

## Audit of 2026-12-15

- The day field is called **Dag** everywhere; an empty value shows **Geen**, never a format hint ("DD/MM/YYYY") or "Kiezen…".
- A delete question's confirm button is the filled red button, on every platform.
- A group heading (Taken, Routines, Tijd, the sheet and side panel beside the calendar) is one shared heading: fold chevron, count or total, its open/closed state announced to screen readers (`GroupHeading` on Android, `FoldHeading` on the PC).
- Tap targets are at least 48dp, also the task's status circle and the summary's legend rows; a picked legend row shows a check, not only a tint.
- Settings show a group heading only above two or more pages (no "Projecten" over a single "Projecten").

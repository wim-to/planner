# Planner PC app and website: visual UX/UI audit (2026-12-14)

Build: windows/dist with demo data (nl-BE), Playwright Chromium. Widths 1280x800, 768x900, 390x844 (touch).
Screenshots: /tmp/audit/shots/final-*.png. The repo was not changed.
Skills applied: design:design-critique, design:accessibility-review, antislop:antislop-ui, antislop:antislop-human.
The app's own rules (CLAUDE.md, docs/ui-rules.md, docs/design.md) and the owner's standing rules came before generic advice.

## Findings

### PC-01 Top bar runs off screen between 600 and 798 px, so Instellingen can't be reached — High — CONFIRMED
Shot: final-week-768.png, final-tasks-768.png (no gear at the right). Measured: at 768 px wide the Instellingen button sits at x 766–798 and document.scrollWidth is 798, so the whole page scrolls sideways. Same at 620 and 700 px. Fine at ≥800 and <600 (bottom nav).
Fix: windows/src/index.css, the `@media (max-width: 899px)` block (~line 2983). Below 900 px, show only the icons of the main tabs (`.main-tab-label {display:none}`; the tabs keep their aria-label/title) or drop the timer chip's text, so the topbar fits. Add a 768 px screenshot step to windows/scripts/screenshots.mjs.

### PC-02 Narrow events in Week break their title into single letters ("O / v / er") — High — CONFIRMED
Shot: final-week-1280.png (Wo 16, 11:00–12:00), final-zoom-1280.png ("O v er la p A"), final-week-768.png. Three overlapping events at 1280 px are about 25 px wide.
Cause: index.css:1311–1319, `@container (max-width:72px)` sets `overflow-wrap:anywhere`, which breaks inside words at any width.
Fix: keep that wrap only from about 40 px up. Add `@container (max-width:40px)` with `.bt .ellipsis {overflow-wrap:normal; word-break:keep-all; white-space:nowrap; text-overflow:clip}`, which shows "Ove" cut off as design.md asks. Below about 24 px, show only the colour block and the tooltip.

### PC-03 A time slot's task rows cut the task title to 4 letters ("Offe…") — High — CONFIRMED
Shot: final-slot-panel-1280.png (Taken in dit tijdslot). The deadline chip and "Klant Delta" (the same project as the slot itself) push the title out.
Fix: the linked task row in windows/src/components/Panels.jsx (rows inside `LinkedSection`, line 361). Make it two lines, as docs/design.md describes for the phone: the title on line 1, the deadline and project on line 2. Hide the project when it is the slot's own project.

### PC-04 Phone width: fixed chrome takes 35–45% of the screen (scroll behaviour) — Medium — CONFIRMED
Measured at 390x844:
- Kalender: top bar 0–57, cal-head 57–110, view row 110–162, day header 162–201 and all-day row 201–241 stay fixed. The dock bar (~61) and bottom nav (775–844) are fixed too. Only the hour grid (241–713, 472 px) scrolls. With the Taken dock open (the default) the grid is 122 px tall, about 2 hours (final-cal-390.png).
- Taken/Routines: top bar plus title row plus two full-width segmented rows (0–226) stay fixed. The stats card scrolls away inside .board-body (final-tasks-390.png, -scrolled.png). Only one task shows above the fold before scrolling.
- Tijd: same pattern with one segmented row.
- "+" sits in the top bar and scrolls nowhere. The Android app uses a FAB, so the two differ (parity).
Proposals (M3 top app bar "enterAlways", FAB guidance):
1. Below 600 px, hide the top bar (timer chip, search, +, refresh, gear) when the user scrolls down and bring it back on the first scroll up. On Kalender, hide the view row with it. Keep the day header and all-day row pinned because they are the column legend.
2. Move "+" to an extended FAB "Nieuw" bottom-right above the bottom nav. It shrinks to the icon once the list or grid scrolls and grows back at the top. This is the phone's behaviour and gives parity.
3. Taken/Routines/Tijd: put both segmented rows into one horizontally scrolling chip row ("Deze week ▾", "Niet ingepland"), or let them scroll away with the content. Show the stats card in a compact form (number plus bar, no legend) below 600 px.
4. Open the Taken dock folded by default below 600 px, or as a peek (only the bar), so the calendar gets the screen.
Where: App.jsx (ViewRow, line ~530; topbar), index.css `@media (max-width:599px)` blocks (2746, 3001), components/TabTop.jsx and StatsStrip.jsx.

### PC-05 Long titles are clipped in the item panel at phone width — Medium — CONFIRMED
Shot: final-tasks-390-cardopen.png: "Presentatie voorbereiden voor de stu" is cut off (a single-line `<input>`). The Deadline row's Uur field shows only ":00".
Fix: TitleInput in windows/src/components/ui.jsx:211. Use an auto-growing `<textarea rows=1>` (no Enter, so it stays one value) so the title wraps. In the deadline row, put Uur under Dag below about 420 px panel width.

### PC-06 Filler headings that repeat the content (owner rule) — Medium — CONFIRMED
- Instellingen: the group heading "Projecten" sits over a single card "Projecten", and "Routines" over "Routines". "Taken" over "Takenbronnen" and "Tijd" over "Tijdregistratie" are near repeats (final-settings-1280.png, final-settings-390b.png). Settings.jsx:174 and GROUP_TITLES at 199. Fix: show a group heading only when a group holds 2 or more pages (only Kalender and Algemeen), or drop the groups.
- Afspraak panel: the card heading "Agenda" holds the field "Agenda" (final-event-panel-1280.png). Fix: drop the heading, or rename the card to the topic it holds (for example no heading, as the date card has none).
- Agenda filter panel: the title "Agenda" with the heading "Agenda's" right under it (final-filter-cal-1280.png). Drop the heading.

### PC-07 New appointment shows "Afspraak" twice: kind switch plus a "Soort" dropdown — Medium — CONFIRMED
Shot: final-new-1280.png. The segmented control already says Afspraak. The Soort select (Afspraak/Afwezig/Focustijd/Werklocatie) repeats it as its first value, and "Soort" uses the status icon.
Fix: Panels.jsx:2934. Name the default option "Gewone afspraak" or "Standaard", or move Soort below the title and time as "Type". Better still, make Focustijd and Afwezig appear only when chosen from a small "Meer" row.

### PC-08 Taken, Routines and Tijd don't fold alike — Medium — CONFIRMED (code + shots)
- Tijd folds every grouping (per project and by date) and shows a chevron (final-time-1280.png).
- Taken folds only "Per project". Its default deadline columns (Te laat, Vandaag…) have no chevron (Tasks.jsx:306–322).
- Routines folds only "Per categorie". The default period sections have no chevron (Routines.jsx:252–259).
- Tijd builds its own fold button instead of the shared FoldHeading (Time.jsx:437–443) and puts an inline style on the empty line (Time.jsx ~449).
- Headings differ: Taken shows a count badge, Tijd a total, Routines nothing. Taken and Tijd project headings have a colour square, Routines category headings don't.
Fix: use `FoldHeading` (ui.jsx:81) for every column in all three tabs, in every grouping. Add the count to Routines sections and the category colour to Routines category headings.

### PC-09 Filter panels differ between Taken, Routines and Tijd — Medium — CONFIRMED
Shots: final-tasks-filter-1280.png, final-routines-filter-1280.png, final-time-filter-1280.png.
- Order: Taken is Periode, Planning, Groeperen. Routines is Groeperen, Periode, Planning. Tijd is Periode, Groeperen.
- Periode is the custom `Select` (flat, chevron icon) on Taken but the system select on Routines and Tijd. Kalenderweergave mixes both looks in one form: "Week begint op"/"Standaardweergave" are system selects, "Dag begint om" is custom (final-set-calview.png).
Fix: the same order everywhere (Groeperen, Periode, Planning, then the lists). Style the ≤8-option system select (`select.input`) like `Select` (appearance:none plus the same ChevronDown) so both look the same (index.css `.input` select rules).

### PC-10 Tijdregistratie panel: Opslaan is blue (enabled) before any change — Medium — CONFIRMED
Shot: final-timer-panel-1280.png, final-timeentry-panel-1280.png. Taak, Afspraak, Tijdslot and Routine panels show a grey disabled Opslaan until something changes (docs/design.md: "Opslaan before a change is grey").
Fix: the time entry form's dirty check in Panels.jsx (time entry panel). The required Fase or the Factureerbaar default probably counts as a change on load. Compare against the loaded values.

### PC-11 Search results are sorted alphabetically, not by date — Medium — CONFIRMED
Shot: final-search-1280.png. "Overleg 1/1, 1/12, 10/12, 11/1, 11/12…" With limit 20, today's and tomorrow's Overleg can fall off the list.
Cause: lib/commands.js:34 sorts on `localeCompare(title)` before `nearness`.
Fix: `a.score - b.score || nearness(a) - nearness(b) || title`. Update lib/commands test. Also drop the grey "Afspraak" chip on every row in favour of the item's colour and icon, as on Android (docs/design.md "Search").

### PC-12 Settings › Projecten: rows need a "Bewerken" button; the row itself doesn't open — Medium — CONFIRMED
Shot: final-set-projects.png. Owner rule: clicking an item opens its details. Agenda's and Tijdregistratie › Projecten already open on a row click with a chevron.
Fix: Settings.jsx:905–915. Make the row the button (list-row-open plus chevron) and drop "Bewerken".

### PC-13 Ticking off a task asks "Taak voltooien?" instead of toast + Ongedaan maken — Medium — CONFIRMED (owner decision conflict)
Shot: final-complete-task.png. Completing is reversible (the status can be set back), so the standing rule says toast with Ongedaan maken. store/useStore.js:1734 asks first, and its comment records Wim, 2026-12-06. Routine skip already uses the toast (final-destructive-sheet.png).
Fix (owner to decide): complete at once and show "Taak voltooid · Ongedaan maken" (pushUndo). Keep the question only for the one-time status pick (line 1730).

### PC-14 Task cards carry a colour bar; ui-rules says a bar marks an event, never a task — Medium — CONFIRMED (doc conflict)
Shots: final-week-1280.png sidebar, final-tasks-1280.png. Every task card has a 4 px project-colour bar plus the status circle, with an empty ~30 px gap between them (the hover handle). docs/ui-rules.md "Lists and rows" forbids the bar. docs/design.md "Planner on Windows and the web" describes it.
Fix: pick one rule. If ui-rules wins, remove the bar from `.card` task cards (index.css) and let the handle overlay the left padding on hover, which also closes the gap.

### PC-15 Non-text contrast of input borders 1.69:1 — Medium — CONFIRMED (measured)
`--border-strong` #c7c7c7 on #ffffff is 1.69:1, and #545454 on #242424 in dark is 2.05:1. WCAG 1.4.11 needs 3:1 for the boundary that identifies a field. Fluent 2 solves it with a darker bottom stroke.
Fix: index.css `.input` (~251/304). Add `border-bottom-color: var(--text-2)` (#616161 is 5.9:1) in both themes and keep the light side borders.

### PC-16 Empty values show hints instead of "Geen" — Low — CONFIRMED
"DD/MM/YYYY" (task Planning, routine Dag: final-task-panel-top.png, final-routine-tab-panel-1280.png), "Kiezen…" (new task Status, new timer Fase: final-new-task-1280.png, final-new-timer-1280.png), "—" (routine Einde, timer Einde). The rule is "Geen" (or "Nu") in the placeholder colour.
Fix: DateInput/TimeInput placeholder props in ui.jsx and the `Select` placeholder.

### PC-17 Same field, different names: "Datum" vs "Dag" — Low — CONFIRMED
Afspraak/Tijdslot/Tijdregistratie use "Datum". Taak (Deadline, Planning) and Routine use "Dag" (locales nl-BE.js:247, 981). Pick one in every locale.

### PC-18 Routine panel footer: Opslaan + Bewerken + Pauzeren — Low — CONFIRMED
Shot: final-routine-tab-panel-1280.png. The panel is already editable (Planning), so a second "Bewerken" mode is confusing. The noCalendar error under the 2nd moment is red text with no icon.
Fix: Routines.jsx:986–994. Put "Bewerken" as an icon in `more` (or a "Instellingen van deze routine" row) and add the error icon.

### PC-19 Delete questions use an outlined red-text button — Low — CONFIRMED
Shot: final-destructive-sheet.png (Timer verwijderen?, Afspraak verwijderen?, Glas water verwijderen?). The owner's rule is "question with a red button". Make the confirm a filled error-colour button. Also, "Timer verwijderen?" for a finished entry should read "Tijdregistratie verwijderen?".

### PC-20 Month on a phone ends chips with "…" — Low — CONFIRMED
Shot: final-month-390b.png ("Ove…", "Wer…"). docs/design.md says one-line titles are cut off, not ended with "…", to show more letters. "+4 meer" wraps to two lines. Fix: `.chip-ev` text-overflow:clip and "+4" below 56 px column width.

### PC-21 Small text inconsistencies — Low — CONFIRMED
- Month title is "dec" (abbreviated, final-month-1280.png); the week shows "14 – 20 dec". Use "december" for a month title.
- Planning view weekday "MA"/"DI" in capitals vs "Ma" elsewhere (final-schedule-1280.png).
- Planning view cards have a fixed min height that leaves empty space under one-line items (final-schedule-1280.png).
- "Hele dag" wraps to two lines in the gutter (all widths).
- Routines "Vitamine D" is truncated to "Vitamin…" at 768, and "Back-up contro…" at 1280, because the action buttons take the width (final-routines-768.png).
- Settings › Routines: the option "Zoals Geen categorie" is hard to parse, and an empty white circle is shown as the category icon (final-set-routines.png).
- Empty Taken tab: the empty state is left-aligned under a "0 open" stats card. Centre it as in the sidebar and hide the stats when there is nothing (final-tasks-empty-1280.png).

### PC-22 No skip link; Tab stops on every day header — Low — SUSPECTED
Tab order: tabs, timer, toolbar, then every day header (7 stops) before any event (final-focus-sheet.png). Add a "Naar agenda" skip link and make the day headers a single roving-tabindex group.

## Checked and sound
- Focus ring: 2 px accent outline with offset on every control tried (tabs, top bar icons, segmented, arrows, day headers): final-focus-sheet.png.
- Text contrast: --text-2 #616161 on surface-2/3 is 5.58/5.10:1. Dark #adadad on #2c2c2c/#363636 is 6.22/5.38:1. Past events (#616161 on the 4% tint) are 5.86:1.
- No page errors or console errors in any of the ~60 captured states.
- Dark mode: week, tasks and routines read well. Blocks stay tonal.
- Dates in rows and chips are lowercase ("wo 16 dec", "ma 14 dec 10:00–11:00").
- Two or three options use segmented controls (Bezet/Beschikbaar, Groeperen, Datum, Niet ingepland/Alle, Taken/Routines). The 5-view switch and 4-option Soort are dropdowns, which is allowed.
- Clicking a task card, event, slot, routine (block, sidebar card, tab row), time entry or the timer chip opens its side panel.
- Filter panels apply at once. Klaar is primary, and Wissen is disabled until there is something to clear.
- Reversible routine skip shows a toast with Ongedaan maken. Deletes ask with a question.
- Bottom nav at 390 px follows M3 (active pill, icon plus label). The view row folds while the dock is open. Settings is a list of cards with summaries.
- No question-word labels found. No "where data is stored" help text seen on the screens visited. Required fields carry "*".
- Zoom: Ctrl+wheel grows the hour height and shows the "Zoom herstellen" icon button (final-zoom-1280.png).
- Empty calendar and empty sidebar show an icon in a round surface with one line.

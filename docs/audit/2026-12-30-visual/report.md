# Visual review, 2026-12-30

Skill: visual-ux-development (Material 3 for the phone and tablet, Fluent 2 and `docs/design.md` for the PC and website). The home screen widgets and
the watch had a review of their own the same day.

## What was looked at

- PC and website (`windows/dist` with `testers/desktop/demo-api.js`, Playwright): every calendar view, Taken, Routines, Tijd, every details panel,
  Nieuw, search, filters and every Settings page, at 1280×800, 1024×700 and 390×844, light and dark, in Dutch, German and French, and the empty demo.
  Contrast of 1845 texts measured in light and dark: none under 4.5:1.
- Phone and tablet (emulator, demo mode, `scripts/looks-flows.sh`): the same screens and the first start on a phone, dark, in German with large text, on
  its side, and on a tablet on its side and upright.

## Fixed

| Id | Platform | Finding | Severity |
| --- | --- | --- | --- |
| W1 | Website on a phone | The list under the calendar started half open, so only a third of the screen was calendar. It starts folded now, as in the app | High |
| W2 | Phone | Waiting changes: from ten on, the number on the cloud was cut off with large text | Medium |
| W3 | Phone | The routine form had its own fields (boxed texts, settings rows, no icons); now the same rows as every other form | Medium |
| W4 | Phone | The fields of an open time entry had no icons, those of a new timer had | Medium |
| W5 | PC, website | Cards inside cards: bordered switch rows in a form's card, a box around a whole project page, a pill for a main switch | Medium |
| W6 | PC, website | Red bins on every row and card of Tijd; now neutral, as on the phone. Red stays for the open item's own bin and the question after it | Medium |
| W7 | Phone, PC, website | The 4-week grid of a routine didn't say which day is which; the letters of the days are above it | Medium |
| W8 | PC, website | Field names were bold in one form and regular in another | Low |
| W9 | PC, website | Begin and Einde of a task's planning stood under each other, an appointment's beside each other | Low |
| W10 | Website on a phone | A panel's buttons took two lines; an extra field's arrows and bin were spread over two | Low |
| W11 | PC, website | A linked task on a time entry looked like plain text; now a row with a chevron. Rows light up as a whole | Low |
| W12 | PC, website | The calendar's title started without a capital ("december"); today's circle touched the day's name in a narrow week | Low |
| W13 | Phone | "Agenda" as a heading right above the field "Agenda" of an appointment; the heading is gone | Low |
| W14 | Phone | Settings: choices in a card stood 4 dp left of the switches, calendars and routines had lighter names than projects, and choosing a database for notes was a loose button | Low |
| W15 | Phone, PC, website | Tijd was grouped "Per dag" beside "Op project"; now "Op dag". German "Lange laufender Timer" is "Lang laufender Timer" | Low |

## Left (low)

- Large text in German: "Standard" and "Öffentlich" of an appointment's visibility are cut off.
- A category without moments this week shows "0 van 0" in the summary of Routines.
- Categories without a colour of their own share the project's colour in that summary (known).
- French at 390 px: a panel with three buttons still takes two lines.

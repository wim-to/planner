# Visual UX pass, 2026-12-19

Skill: visual-ux-development (antislop for the look, Material 3 for the phone, watch and widgets, Fluent 2 and docs/design.md for the PC and website). Main at 050d5c4.

## What was looked at

- PC and website (windows/dist with testers/desktop/demo-api.js, Playwright): every calendar view, Taken, Routines, Tijd, every details panel, Nieuw, search, filters, every Settings page, at 1280×800 light and dark and at 390×844, and the empty demo.
- Phone, widgets and launcher (emulator run on the branch, demo mode): 252 flow steps, settings tour light and dark, widget gallery. 47 steps failed, all the known stale flows after the navigation redesign (views filter/today, items, sheets, forms, when, dark all-day); no crash.
- Watch (Wear OS emulator) and notifications on Android 37.0 and 37.2: all passed, no crash.

## Fixed

| Id | Platform | Finding | Severity |
| --- | --- | --- | --- |
| V1 | Phone, PC, website | Tijd with nothing in the period showed one small grey line, unlike the icon-and-text empty state of Taken and Routines | Medium |
| V2 | PC, website | "Oudere registraties laden" sat at the very bottom of the window, far from the cards; now right under them, centred as on the phone | Medium |
| V3 | PC, website | A time entry's day and times started 50 px after the source icon (the card meta's 64 px minimum also applied to the icon) | Low |
| V4 | Website (narrow) | In Maand, "+3 meer" ran onto a second line over the next week; now one line, cut off as on the phone | Low |
| V5 | PC, website | Notion accounts had a hint "Andere pagina's delen? Voeg dezelfde werkruimte opnieuw toe." where the phone has a **Pagina's kiezen** button; an expired Notion, ClickUp or Toggl account had no button to sign in again (phone: **Opnieuw aanmelden**). Both buttons now on the PC/website row, the hint is gone | Medium |

## Left (low)

- Week/3 dagen: blocks that share a narrow column cut their title without an ellipsis ("Works"); same on the phone.
- Routines summary: categories without their own colour all use the project colour, so their bar parts look alike (the legend still names them). Giving categories a colour in Instellingen fixes it.
- Routines summary: the phone shows "77 %" (small unit), the PC "79%".
- Routine history grid has no day labels, so it's not clear which square is today.

## Second round (main at 0ff2570, after PRs 396-405)

PC and website at 1280 (light), 1024 (dark), 820 (tablet) and 390; phone, widgets, watch and notifications in the emulator on the branch (watch 25/25, notifications passed, phone 212 OK and 41 known stale steps, no crash). No new Medium or High finding.

| Id | Platform | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| V6 | Phone | Accounts named the Google section and the settings summary "Google Agenda", the PC "Google"; the sign-in is more than the calendar | Low | FIXED: "Google" on the phone too |

# Audit of the navigation without tabs and the weekly goal (2026-12-15)

Scope: the whole diff of this pull request (phone, tablet layout, PC, website, widgets, watch),
source and the PC/website UI in a browser with demo data. Out of scope: every live service
(planner.wim.to, Google, Notion, ClickUp, Toggl); nothing was run against them.

Security: no new network access, no new stored data on the server, one new optional field in the
synced settings (`weekGoal`, a number, normalised to 0.25–168 on both platforms). Nothing found.

## Gate

| | Before (main) | After |
| --- | --- | --- |
| Windows `npm run check` | pass | 907 tests pass, lint and build clean |
| Android `testDebugUnitTest lintDebug` (app, wear) | pass | pass, lint 0 errors |
| `android/scripts/tests` | 36 pass | 36 pass |

## Findings

| # | Area | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| 1 | PC | An open panel squeezed the full list to 420 px (`.sidebar` rule outranked `.wide`) | High | FIXED |
| 2 | PC | Opening a full list changed where clicked days open (Dag/Planning) for good | Medium | FIXED |
| 3 | PC | Beside a full list a day heading or Instellingen › Kalenderweergave could leave Planning, with no view switch to get back | Medium | FIXED (the choice waits until the calendar is back; a day only moves the list) |
| 4 | PC | Keyboard focus was lost each time the list changed size | Medium | FIXED |
| 5 | PC | `aria-expanded` on "Volledige lijst tonen" | Low | FIXED |
| 6 | PC | A click on the chosen list raises it; not announced to screen readers | Low | WON'T FIX: the arrow next to it does the same with a label |
| 7 | PC | Narrowing ignored "Wijzigingen weggooien?" answered with no | Low | FIXED |
| 8 | PC | Returning from a full list pinned the view when it followed the default | Low | FIXED |
| 9 | PC | Settings summary showed a goal for a project without time tracking | Low | FIXED |
| 10 | PC/phone | Slot minutes: fractions on the PC, whole minutes on the phone; an event loaded twice counted twice on the PC | Low | FIXED (test added) |
| 11 | PC | Weekly goal field kept an old value after a change from another device | Low | FIXED |
| 12 | PC | Filter button on Routines before routines are set up | Low | FIXED |
| 13 | Phone | A long press on a project card, let go without moving, made a time slot behind the list | Medium | FIXED |
| 14 | Widget | Tijd widget with its own project choice counted goals of projects it leaves out | Medium | FIXED (test added) |
| 15 | Phone | The list could keep re-opening after a drag when its opening was interrupted | Low | FIXED |
| 16 | Phone | A day tapped on a widget left a full list in front of the calendar | Low | FIXED |
| 17 | Phone | A weekly goal typed just before leaving the page was not saved | Low | FIXED |
| 18 | Both | With "Niet gefactureerd" on, a project's heading and its goal bar count different entries | Low | OPEN: the goal counts all tracked time by design; the heading follows the list |
| 19 | Both | Decimal comma in every language in the goal field | Low | OPEN: as the other number fields |

## Verified sound

Restart with a full list open; resizing across 600 and 900 px; every entry point that opened a tab
(widgets, launcher shortcuts, notifications, watch, tray); `weekGoal` kept by older versions; drops
of a project on hours, the all-day row, month and Planning; six languages complete on both
platforms; filters and Wissen with the scope; Compose rules; 48 dp targets and labels.

## Not checked on a device

The phone's sheet (three positions, drag from the sheet, cancel area) was read in code and is
covered by the emulator flows of this pull request, not seen by a person.

# Full audit and visual UX, round 5 of 2026-12-29

On the state after round 4's repairs and the Material 3 Expressive work (issue 520). Six new reviewers: PC and website data, phone data,
server and security, website screens, phone screens with widgets and watch, dates and equality between the platforms.

**Nothing Critical or High**: the second clean round in a row, so the audit ends here.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | PC, website | A Notion task made offline after a fresh start got no person, so with "Only my tasks" it left the list once sent. `useStore.js` |
| Medium | Phone | Routines stayed without their log when the databases were unlinked and linked again. `RoutineStore.kt` |
| Medium | Phone | The Week widget cut the last days at 250 to 330 high, and in large text. `Widgets.kt` |
| Medium | Phone, watch | In the dark, open tick circles in dark project colours were hardly visible on widgets and watch. `Widgets.kt`, `Screens.kt`, `TileParts.kt` |
| Medium | Phone | The dragged card left the screen at the right edge. `MainScreen.kt` |
| Medium | Phone | In large text, a project's name on Tijd had no room beside its time. `StatsStrip.kt` |
| Medium | Website | After a quick swipe up and down, the top bar could stay hidden at the top of the page. `App.jsx` |
| Medium | Website | Several buttons were smaller than 44 px by touch. `index.css` |
| Low | PC, website | An older answer could put back a Google deadline's time. `useStore.js` |
| Low | All | A tick on a day that is no due day any more left the calendar. `routines.js`, `Routines.kt` |
| Low | PC, website | A block of more than a day that ends at midnight was read as a night. `planFields.js` |
| Low | Server | Google being down read as a refused sign-in of an extra account. `tokens.js` |
| Low | Phone | Google Tasks times were not asked again after a load that was broken off; routines could keep "loading"; the loading shape was too small in two forms. |

## Open

The small points are in `docs/audit/known-limits.md`.

## Not checked

Real accounts, a real phone or watch, and a real Windows PC.

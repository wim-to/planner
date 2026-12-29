# Full audit, round 2 of 2026-12-29

On the state after round 1's repairs. Seven new reviewers who saw no earlier report: the website and PC screens in a browser, the PC's
data and shell, the phone's screens, the phone's data and the watch, the server and its security, dates and the PC against the phone, and
whole flows with speed.

**Nothing Critical or High**: the first clean round.

## Repaired

| Severity | Where | Finding |
|---|---|---|
| Medium | Phone, watch | When the Google sign-in expired, every reminder stopped without a word. `Background.kt`, `WatchSync.kt` |
| Medium | Phone | Many open tasks above Dag pushed the hours off the screen. They scroll now, in two fifths of the screen. `TimeGrid.kt` |
| Medium | PC, website | A time entry over midnight ran past the day's end and was missing on the next day. `timeTracking.js` |
| Medium | PC, website | A block folded on Tijd in a narrow window stayed shut in a wide one. `Time.jsx` |
| Medium | PC, website | Moving a series left a linked task on the old day. `useStore.js` |
| Medium | PC, website | With a very large account nothing could be read offline. The weeks around today are kept now. `nearCache.js` |
| Medium | PC, phone | The choices of a relation field missed open pages in a database of more than 500. `notion.js`, `NotionClient.kt` |
| Medium | Server | A very short calendar sync could fail while it had gone well. `calsync.js` |
| Medium | Server | Claude counted a colleague's running timer as yours. `mcptime.js` |
| Medium | Server | One account could ask for place suggestions without a daily limit. `writer.js` |
| Low | PC, website | A double click on a routine's circle also ticked the next routine. The routine log was read half as far as on the phone. A percentage could differ by one from the phone. |
| Low | PC | A malformed request during a sign-in could stop the app. `auth.cjs` |

## Open

- Medium: a routine's streak and percentage judge the days before a pause or a changed time by today's schedule. This needs a change of
  what is stored, so it is the owner's choice.
- Medium: a change on the phone is only written down once its first try has no answer. If Android stops the app in those seconds, the change is lost.
- Medium: events of 15 minutes right after each other overlap a little in the hours, because each is at least one line high.
- Low: with more than eleven destinations the last calendar syncs wait very long; a meeting can show twice in chained syncs; a reconnect
  loads twice; a long routine log is cut at 2000 lines; search stops at 20 results without saying so; the double click on a dialog's button
  reaches what is behind it; an open date picker closes when the phone turns; some routine times ignore the 12-hour clock.

## Not checked

Real accounts, a real phone or watch, and a real Windows PC.

# Full audit before the release, 2026-12-19 (second run)

On main 0ff2570, after every PR of the day (testers up to 405, phone drag and scroll, notifications
and filters, the MCP connector). Skill: full-audit. Functional and security reviews of the phone
(`android/`), the PC app and website (`windows/`) and the server (`worker/`), each finding checked
again in the code before it was fixed.

## Scope

In scope: the source tree, the unit tests of both apps and the worker. Out of scope: planner.wim.to in
production, real Google/Notion/ClickUp/Toggl/Firebase accounts, Cloudflare and Google Cloud settings,
load testing.

## Gate

| Gate | Baseline (main 0ff2570) | Final |
| --- | --- | --- |
| `windows: npm run check` | pass, 1045 tests | pass, 1050 tests |
| `worker: npm test` | pass, 187 tests | pass, 188 tests |
| `android: :app:testDebugUnitTest` | pass | pass (and in the pull request's CI) |

## Findings

| Id | Area | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| S1 | Security (worker, MCP sign-in) | After Allow, the Google sign-in link could be passed to someone else: whoever finished it in another browser gave the waiting AI app access to their own account | High | FIXED: Allow sets a short-lived `mcp_google` cookie (only for the Google callback path); the callback refuses a Google answer without it (test) |
| S2 | Security (worker, MCP sign-in) | A bad sign-in request (missing PKCE, wrong response type, no Google settings) redirected to the client's own address before the person agreed: an open redirect | Medium | FIXED: such requests show an error page, no redirect (test) |
| D1 | Drag (website on a touch screen) | A long press on a task or event opened the browser's context menu mid-drag and the drag died; a hold without moving dropped the item in place | High | FIXED: the context menu is held back while dragging; a hold without a move opens the item's own menu, a moved hold drops (`pressEnd`, test) |
| D2 | Drag (phone, Planning and Taken lists) | Dragging a row far enough that it scrolled out of view cancelled the drag (the row was disposed) | High | FIXED: the row stays pinned while its own drag runs (no device test here; build and unit tests in CI) |
| D3 | Drag (phone) | A drop used the target from the last finger move; after the list scrolled on under a still finger, the item landed on the old spot | Medium | FIXED: the drop asks the targets again where the finger is (test) |
| D4 | Drag (PC/web time grid) | Edge auto-scroll started when the pointer was over the hour labels on the left | Low | FIXED: the hour column is left out |
| D5 | Drag (PC/web) | The drag ghost appeared at the page's corner until the first move | Low | FIXED: placed at the finger at once |
| R1 | Routines (both apps) | A moment planned later in the day (08:00 moved to 11:00) counted as missed an hour after 08:00 | Medium | FIXED: a planned moment is late an hour after its planned time (tests in both apps) |
| P1 | PC/web | Deleting an event closed whatever side panel was open, also another item's | Medium | FIXED: only that event's panel closes (`panelAfterDelete`, test) |
| P2 | PC/web | The timer stop form focused the first button instead of the first field it asked for | Low | FIXED |
| P3 | PC/web parity | An extra Google account that needs a new sign-in had no "Opnieuw aanmelden" button on its row (the phone has one) | Medium | FIXED (`accountRowAction`, test) |

## Open (proposals or low)

- MCP: the consent page shows the name the AI app gives itself, unchecked (Medium, design choice: show the redirect host too).
- MCP: two consent pages open at once share one cookie (Low); respond_to_invite writes the full attendee list (Low); start_timer with Toggl stops Notion timers before Toggl answered (Low); plan_task doesn't clear a Google Tasks time (Low).
- Tijd summary counts future entries in the current week (Low, both apps); the "planned" toast across midnight lacks the end day (Low, both apps); a long block menu label is cut (Low, phone).
- Edge auto-scroll on PC/web can start without a move (Low).

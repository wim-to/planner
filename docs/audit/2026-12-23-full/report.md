# Full audit by Fable (2026-12-23)

One round of the full audit on `f33f887` (v3.17.0), all five areas: bugs, looks, architecture, accounts
and data, speed. Nine reviewers read the code and ran the apps before anyone looked at the earlier
rounds; every finding was checked again before it was accepted, and the repairs were reviewed once more
by a reviewer who hadn't seen them. Scope and inventory: as in `../2026-12-22-full/scope.md` (nothing
was added to the apps since).

**Nothing critical.** One high finding (only when Android's keystore fails for a moment), 16 medium,
and a list of small ones.

| Severity | Found | Fixed | Proposal | Open |
|---|---|---|---|---|
| Critical | 0 | | | |
| High | 1 | 1 | | |
| Medium | 16 | 12 | 4 | |
| Low | 41 | 13 | 11 | 17 |

## Findings

All were confirmed by a failing test, a run of the app or the code path, unless marked "suspected".

### Server (`worker/`)

| # | Finding | Severity | Status |
|---|---|---|---|
| W1 | Anyone with a Google account could put themselves on the list of another Notion workspace (the list for change messages) with a made-up token, and 20 of them pushed the real members off it. `tokens.js` | Medium | Fixed: the server asks Notion which workspace a token reaches |
| W2 | An assistant got an empty ClickUp list when ClickUp was down or refused, as if there were no tasks. `mcptools.js` | Medium | Fixed |
| W3 | A time database shared by two projects was counted twice for an assistant. `mcptime.js` | Low | Fixed |
| W4 | "The next day" was 24 hours later, wrong on the two days the clock changes. `mcptools.js`, `mcptime.js` | Low | Fixed |
| W5 | `update_event` from whole day to timed used the wrong end. `mcptools.js` | Low | Fixed |
| W7 | `POST /tokens/clickup\|toggl/<acct>/refresh` deleted the sign-in on the app's word. `tokens.js` | Low | Fixed: the service itself must refuse twice |
| W8 | Dates that don't exist (30 February) were accepted in routines and Google Tasks times. | Low | Fixed |
| W9 | An assistant saw the fallback title of a time entry as its description. | Low | Fixed |
| W10 | `plan_task` said "something went wrong" when the date was saved and only Planner's own note of it wasn't. `mcptasks.js` | Low | Fixed |
| W6 | Calendar sync: a run that was killed is always first in line; guards around its lock; no cursor. `calsync.js` | Low | Open (the cursor is a proposal) |
| W11 | "Delete my data" when a revoke fails, and other server instances' 5-minute cache | Low | Proposal: a "deleted at" mark |
| W12 | An assistant's access can't be ended one by one and outlives a Google revoke by up to an hour | Low | Proposal |
| W13 | Notion's webhook verification code can be read by any signed-in account during the 30 minutes of setup | Low | Proposal |
| W14 | The list of phones for push is read, changed and written back in KV (two phones registering at once) | Low | Proposal: move it to the account's Durable Object |
| W15 | `PUT` to an account id other than 0 doesn't check who it is; a `tkr:` note for ClickUp/Toggl | Low | Open |
| W16 | Squatters from before W1 keep their place on a list until their sign-in is removed | Low | Open (only if it was ever abused) |

### PC and website (`windows/`)

| # | Finding | Severity | Status |
|---|---|---|---|
| D1 | Deleting a ClickUp task offline wasn't queued: it failed. `outbox.js` | Medium | Fixed |
| D2 | A timer or time entry made offline vanished after it was sent, with a false "stopped on another device". `useStore.js` | Medium | Fixed (`lib/justSent.js`) |
| D3 | The description field turned into the link view while typing an address. `ui.jsx` | Medium | Fixed |
| D4 | Dropping an event that runs over midnight on the day line moved it a day too far. `eventMove.js` | Medium | Fixed |
| D5 | Escape while resizing or selecting on the grid closed the panel and still saved. `Calendar.jsx` | Medium | Fixed (`lib/pointerGesture.js`) |
| D6 | A new device said "nothing is set up" while the settings were still on their way. | Medium | Fixed |
| D7 | Week view on a phone-wide window: the day's tracked time showed as "…". `index.css` | Medium | Fixed, seen in a screenshot |
| D8 | A refresh asks routines, the time database and one calendar twice. | Medium | Proposal: one shared "load in flight" per source; the load guards are delicate |
| P1 | One 1.5 MB script with six languages and the whole icon set (487 kB zipped). First paint is still 248 ms. | Medium | Proposal: split per language and per tab |
| D9 | Toggl answers "who am I" with the account's API token, and the PC's network door passed it to the page. `apiRequest.cjs` | Low | Fixed |
| D13 | Resizing while the hours scroll used the old position. | Low | Fixed |
| D14 | A selection on the grid couldn't end at 24:00. | Low | Fixed |
| D10–D12, D15–D19 | Escape in the location field, a failed planning save resets "Wanneer", a routine panel's old name, "+ Taak" with a stale source, the stop form when the timer is gone, "+3 weitere" cut, the fold button's touch size, a task source twice in one project | Low | Open |
| V4, V5, V7, V8, P5 | A planning chip cut in the side panel, the browser's own date picker, dropdowns partly hidden at 390 px, a "required" message on an untouched timer panel (suspected), 500 tasks in one list without windowing | Low | Proposals |

### Phone (`android/`)

| # | Finding | Severity | Status |
|---|---|---|---|
| A1 | Any error opening the encrypted sign-in file deleted it: the phone was signed out and everything waiting to be sent was thrown away. Android's keystore fails for a moment now and then. `AndroidStores.kt` | High | Fixed: only a file that can never be read again is started over (`TokenFile.kt`) |
| A2 | An event that sits in two calendars collapsed into one while a change to it waited. `Outbox.kt` | Medium | Fixed |
| A3 | A task just made vanished when a load that started earlier came back. `TaskEdits.kt` | Medium | Fixed |
| A4 | When "who am I" at Notion fails, the "assigned to me" filter is dropped and new tasks are unassigned. | Medium | Proposal: keep the last known Notion user on the device (a new stored value) |
| A13 | The form is lost when Android ends the app in the background (known, issue 441) | Medium | Proposal, unchanged |
| A5 | Another app could end a waiting sign-in through `planner://auth`. `Accounts.kt` | Low | Fixed: only the answer that names this sign-in counts |
| A9 | "This and following" on a series whose count was used up. `Recurrence.kt` | Low | Fixed (as the PC) |
| A6–A8, A11, A12 | Background notification texts ignore the app's own language, a widget's setup resets on rotation, a routine reminder vanishes when the store isn't ready, no setup screen after signing out and in, a reminder for an item deleted elsewhere | Low | Open |
| A14 | Widget and push callbacks touch state from several threads; a plan keeps its `local-` key after the app was ended | Low | Proposals |

### Repository

| # | Finding | Severity | Status |
|---|---|---|---|
| R1 | A pull request from a fork whose branch is named `claude/…` skipped tests and lint (from Clauder's audit). `ci.yml` | Medium | Fixed |
| R2 | `CLAUDE.md`'s list of allowed addresses left out `people.googleapis.com`, which the apps use and `PRIVACY.md` names. | Low | Fixed |

## What the second review found in the repairs

Nothing critical or high. Three medium points, all worked in:

- A1: after a start that couldn't read the sign-in file, a sign-in or sign-out lived in memory only, so
  the next start could bring back who was signed in before. Now remembered, and the old file is dropped.
- A1: in such a start, changes for Notion and ClickUp wait until the server has listed those accounts,
  instead of being dropped as "account disconnected".
- W1: when Notion takes a token without naming a workspace, the app's word still counts (see below).

## Checked and sound

- Two accounts can't read or change each other's settings, planning, sign-ins or push addresses.
- Sign-in state and redirects, the consent page for assistants, sealed sign-in codes.
- The PC app: window settings, the `app://` handler, every message to the system, external links
  (https only), the network door's paths, the loopback sign-in, the token store, command-line
  arguments, no unsafe HTML, both content policies, the fuses, the updater.
- The phone: exported parts, backup rules, cleartext off, intents, encrypted token storage.
- The same rules give the same answers in JavaScript, Kotlin and the server (merge, queue, dates, slots).
- Speed on the PC: first paint 248 ms, layout shift 0.02, no memory growth in a long session, no
  console errors. Contrast and focus rings pass in light and dark.
- `npm audit`: 0. `zizmor`: third-party actions are pinned to a commit; GitHub's own `actions/*`
  follow a version tag (the choice of the earlier audit).

## Not checked, and what remains

- **gitleaks, Semgrep and OSV-Scanner did not run**: their downloads or lookups are blocked here. The
  earlier audit ran gitleaks on the history (clean).
- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC.
- W1 rests on Notion naming the workspace in `GET /v1/users/me` (`bot.workspace_id`, in Notion's
  reference). If Notion ever leaves it out, the server falls back to the app's word, as before.
- At Cloudflare and Google only: rate limits on `/auth/*/refresh`, `/places` and `/api`,
  `STATE_SECRET`, `NOTION_WEBHOOK_SECRET`, the limits on `PLACES_API_KEY`, redirect addresses, HSTS.
- Whether Google's revoke ends the refresh tokens of other devices; whether an extra Google sign-in
  can carry the `profile` scope.
- The Windows installer isn't code-signed, and the website keeps sign-ins in the browser's storage (both by design).

## Checks before and after

| Check | Before | After |
|---|---|---|
| PC: `npm run check` | 1346 tests pass, build ok | 1367 pass, build ok |
| Server: `npm test` | 280 pass | 295 pass |
| Phone: `testDebugUnitTest lintDebug` | pass | pass (1599 tests) |
| Testers | 5 pass | 5 pass |
| Workflow script tests | 41 pass | 41 pass |
| `zizmor` | 75 notes | 75 notes (none new) |

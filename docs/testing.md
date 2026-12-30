# Testing

## Running the tests

Windows app and website (one UI; Node's built-in test runner, no extra framework):

```bash
cd windows
npm ci
npm test            # node --test, unit tests in src/ and electron/
npm run lint        # ESLint
npm run check       # lint + unit tests + build
npm run build:web   # the website into ../web/dist (CI builds it too)
```

The tests import only plain modules (`src/lib/`, `src/platform/web.js` with stand-in DOM objects, the Electron-free `electron/*.cjs`), so they run without Electron or a browser. On a fresh checkout, `npm install --ignore-scripts` is enough and skips downloading the Electron binary.

CI (`.github/workflows/ci.yml`) runs lint and `npm test` on every push to `main`, on Dependabot's and on other pull requests. A pull request from a Claude session (branch `claude/…` of this repository; a fork's branch with that name is tested like any other) skips them, because the session ran them before opening it (`CLAUDE.md`). On a pull request CI runs only the parts it touches (Windows, worker, Android; docs only: nothing). The release workflow doesn't run the tests again: it checks that CI passed on the commit it releases, so a failing test on `main` blocks the release.

**Installer smoke test (Windows, in CI).** On every pull request and before every release, `windows/scripts/smoke-test-installer.ps1` installs the installer silently on a Windows machine, checks the Start menu shortcut, starts the installed app with all Electron fuses on, waits for its window (titled *Planner*), checks it doesn't crash, and uninstalls it. Pull requests use the *Dev* installer, which is attached to the run so it can be tried by hand without touching the real app.

Android, inside `android/`:

```bash
./gradlew testDebugUnitTest                      # JVM unit tests
./gradlew lintDebug                              # Android lint; errors fail the build (no baseline)
python3 -m unittest discover -s scripts/tests    # scripts (version maths, keystore secret, emulator helper)
```

CI runs the script tests, unit tests and lint (not on a Claude session's pull request, see above), then builds the debug and release APKs, so compile and R8 errors fail the check too. Test and lint reports are attached to every CI run (`android-reports`).

## Emulator tests (Android)

Unit tests run on the JVM; some bugs only show on a real phone (a quick short flick on a slow frame,
the week of 28 December). For those, `.github/workflows/emulator.yml` ("Emulator tests") starts an
Android 14 emulator (Pixel 6). It runs **only when started**: Actions → Emulator tests → Run
workflow on a branch, or a Claude Code session starts it when a change needs a device (see
`CLAUDE.md`). The whole phone run takes up to an hour; **calendar** under "Run only one part" stops after the calendar's flows, **widget** only looks at a Planning widget with two full weeks (a few minutes). It installs the debug APK and runs
`android/scripts/emulator-flows.sh`, which taps and swipes through the app with `adb` and checks:

- the week swipe: quick short flicks, slow drags and fast swipes each move exactly one week, from
  14 December 2026 past the week of 28 December and back, also slow drags that drift up or down
  as a thumb does, and five quick swipes in a row each counting (recorded as a video);
- every view from the floating toolbar (Dag, 3 dagen, Week, Maand, Planning; it leaves on scrolling down and with Taken pulled up), swiping in them, the items in the month cells, the chosen view tapped again going to today (Planning also after scrolling away), the calendar filter (Agenda, its own top-bar icon);
- the week row in Dag (flow `week-row`): a swipe moves a week, a tap opens that day; Kalender tapped folds the sheet down and goes
  to today; a tap between the views and "+" or under them makes nothing; Planning keeps scrolling with quick swipes in a row;
- an appointment, Taken (a task opened), Tijd with the running timer, Nieuw, Zoeken, Instellingen;
- forms (flow `forms`): a title typed in a new appointment is still there after the phone is
  turned and turned back; Sluiten then asks "Wijzigingen weggooien?" ("Verder bewerken" keeps the
  form, "Weggooien" closes it); Uitloggen of the main account in Instellingen asks "Uitloggen bij
  Planner?" and Annuleren stays signed in;
- a settings tour (flows `settings-light` and `settings-dark`): every page of Instellingen (Agenda's
  and a calendar's page, Accounts, AI-assistenten, Meldingen, Weergave, a project and each of its
  parts) opens, with a screenshot per screenful, for the visual review of the settings;
- advanced settings behind a switch (flow `advanced-switches`): Tijdregistratie shows Status na
  facturatie and Koppeling met de taak only after their switch is turned on;
- the block menu: a long press let go on a meeting or a plain event (held with a wobbling finger)
  no longer offers "Omzetten naar projecttijd" or "Kopiëren als projecttijd", and the event's end
  handle dragged an hour down shows the new end;
- time zones (flow `time-zone`): an all-day event (Kerstmis) stays on 25 December when the phone's
  time zone changes from Brussels to New York (while the app is open and after a restart) and to
  Tokyo, as it does in Google Calendar;
- bottom sheets (flow `sheets`): the filters of Taken and Tijd, a new task and a new timer stand
  still once open (a sheet that reached the status bar used to jump up and down), and the list under
  the calendar goes through its sizes: shut, pulled up, full and back down with Back. The flows
  reach a list with the helpers `open_list` (full) and `to_calendar` in `emulator-flows.sh`, since
  there are no tabs to tap;
- the end of the hours (flows `end-week`, `end-day`): Week and Dag stop at 23:00 to midnight, the toolbar and "+" are gone there and
  return on scrolling up a little;
- project chips (flow `chips`): not on the folded sheet; a tap shows only that project's tasks, a second tap all of them; a finger that keeps pulling the project chips on top of the list
  past their start leaves the row as it was (no stretch at the edge), compared pixel by pixel with
  `emulator_ui.py band-diff`, and a swipe still scrolls to the last chip;
- dragging to the edge of the hours (flow `drag-edge`): the Stand-up held just above the folded list
  scrolls the hours on to the evening, and it lands there;
- the day and time picker (flow `when`): on a new task's Planning, the start tab shows the dial
  with "Hele dag" in the action row next to Annuleren (on a line above it at 200% text), and
  "Hele dag" returns to the day tab;
- a task in a slot dragged onto the all-day row, with the hours scrolled down, lands in that row;
- offline after a restart: the app closed and opened twice without network still shows today's
  appointments (today's all-day item; the saved copy the widgets read too) and the offline cloud;
- a Dag widget on the home screen (put there by the debug-only `PinWidgetActivity`) still shows
  today after the app is killed, after a refresh with and without network, after Doze and after a
  restart of the phone;
- the dark theme on the week of 28 December and an empty calendar;
- every widget on the home screen (`PinWidgetActivity --es widget <name>`), pictured in light and
  dark (`gallery-*`), and the launcher shortcuts as Android lists them (`shortcuts.txt`);
- no crash or freeze in the log, and the app still running at the end.

With "only" set to `gallery`, the job does one thing instead: it pictures every widget in the sizes people give
them (`WidgetGalleryActivity`, debug builds only, which holds the widgets itself, without a launcher), in light, dark,
large text, without a running timer, without data and with twelve more appointments a day. The pictures are `shots/<run>-<widget>-<width>x<height>.png`, sizes in dp.
The run without a timer also makes each widget 10 times as the app does and fails when one comes out empty.

The same workflow has a second job, **Wear OS emulator** (`scripts/wear-flows.sh`, a large round
watch on Wear OS 6.1): the watch app gets made-up data as if the phone had sent it (the debug-only
`WatchDemoActivity`; also idle, empty and signed out) and every screen and tile is pictured, with a crash
check; then the form and the question before stopping a timer, and the main screens again on a small
watch with large text in German. Results on the branch `emulator-results/wear/<branch>`.

A fourth kind, **Pictures of every screen** (`scripts/looks-flows.sh`), checks nothing: it is for a visual review. It runs
only when `looks` is chosen under "Run only one part", never with the others, and walks through every screen in demo mode on six
looks at once: a phone, dark, with German and large text, on its side, a tablet and a tablet upright. The pictures, and a
`missing.txt` with what it could not reach, are on the branch `emulator-results/looks/<branch>`, a folder per look.

A third job, **Notifications on Android 17** (`scripts/notify-flows.sh`, Android 17.0 and 17.2 on a Pixel 6),
shows reminders of every kind the way the alarm does (a broadcast to `ReminderReceiver` through
`adb root`), several of a kind so Android bundles them, and pictures the shade collapsed and with
every bundle opened, next to what Android keeps about each notification (`records.txt`,
`dumpsys.txt`): its group and whether it asks for its own icon, and that it has no Wear OS dismissal id. It also clears a bundle and then
shows a new reminder of that kind, which must land in Planner's own bundle again, never in
Android's (`Aggregate_AlertingSection`, app icon); any notification there fails the job. And it hides a
routine's reminder as a snooze does (`cmd notification snooze`) and restarts Planner: nothing may be in
sight, no empty summary either, and let go the reminder itself must be back, unless it was ticked off. Results on
the branch `emulator-results/notify/<version>/<branch>` and in the `notify-results-<version>`
artifact. Run workflow → "only" picks one job (phone, watch or notifications) instead of all three.

It reads what the app shows with `uiautomator dump` and where it is (date and view) from the app's
own DataStore (`scripts/emulator_ui.py`, tested in `scripts/tests/`). Every step keeps a
screenshot. Results: the job summary, the `emulator-results` artifact, and the branch
`emulator-results/<branch>` (README.md with every check, `shots/`, `video/`, `logcat.txt`), which can
be read on GitHub without downloading anything. Add a flow there for every Android fix that a
person can see.

The emulator on GitHub's runners is slow and sometimes stalls. Then `input swipe` can send the
press and the release with nothing in between (the app sees a tap and opens Nieuw) or skip the end
of the movement (the page springs back). The script closes such a Nieuw sheet and swipes again,
and when a week swipe left the date unchanged it tries once more; such a step is named
`…-retried` in the results, so a swipe that really sticks still fails.

**Demo mode.** The emulator has no accounts, so the debug build has a demo mode
(`src/debug/kotlin/to/wim/planner/demo/`): made-up sign-ins for every service, no network at all
(every call fails as "no connection", so a change waits in the offline queue as it would on a
train), the synced documents kept on the phone, and loads that come from `DemoSeed` (three
projects, meetings on every working day, a running timer, a holiday period full of all-day items
around 28 December and another busy all-day week two weeks after today). It is on only while the
file `files/demo` exists in the app's folder, which only `adb shell run-as to.wim.planner.debug`
can create; the file may hold options (`theme`, `lang`, `view`, `anchor=YYYY-MM-DD` (the day the app opens on instead of today), `data=empty`,
`load_ms`, `busy=12`: that many more appointments a day for two weeks, `network=off`: loads fail as offline, so the app shows only what it saved before). Release builds have none of it: `PlannerApp` asks only when `BuildConfig.DEBUG`, and the
release source set's `DemoSetup` always answers null. The debug build also has `PinWidgetActivity`, which asks the launcher to place the Dag widget. To try it on a local emulator:

```bash
adb shell "run-as to.wim.planner.debug sh -c 'mkdir -p files && printf \"anchor=2026-12-28\n\" > files/demo'"
```

## Screenshot run (Windows)

The unit tests don't show how the Windows app looks. For that, `.github/workflows/screenshots.yml`
("Screenshots") starts the real app on a Windows machine, walks through it and saves a picture of
every step. It runs **only when started**: Actions → Screenshots → Run workflow on a branch, or a
Claude Code session starts it when a UI change needs to be seen (see `CLAUDE.md`). It does not run
on pull requests and is not a required check. A run takes a few minutes. It builds the app
(`npm run build`) and runs `windows/scripts/screenshots.mjs`.

It covers what is on screen **without signing in** (a fresh settings folder, signed out):

- the first-run welcome (only the Google sign-in) and, with the setup marked done, the signed-out screen, the sign-in card with
  the top bar;
- Search (typing something that finds nothing), the keyboard shortcuts list (the "?" key), with
  the lines for Esc ("Menu, venster of paneel sluiten"), a block's actions and the small calendar's
  months;
- Settings (the avatar button): the start page with the big tile Projecten ("0 projecten") on top,
  then the cards Accounts, AI-assistenten, Meldingen and Weergave (no Agenda's tile without Google); each
  card opens a page with an arrow back; Windows and Back-up are cards of their own; Meldingen starts with Afspraken, Taken, Timer;
- Projects: "Project toevoegen" opens the new project's page ("Nieuw project"), renamed "Demo" it
  shows under Projecten; its page has the rows Projecttijd, Takenbronnen, Routines,
  Tijdregistratie and Vergaderverslagen; Takenbronnen has a greyed-out "Toevoegen" and "Nog niet
  verbonden: Notion, ClickUp, Google."; Vergaderverslagen's button is greyed out without Notion;
  choosing Toggl Track under Tijdregistratie shows the one button "Toggl-account toevoegen" and no
  key box of its own;
- layers: "Project verwijderen" opens the question "Demo verwijderen?" in front of the settings
  panel (checked by what is on top at the question's place), and Esc closes the question only, the
  project page stays open;
- dark and light theme, Dutch and English, the mini timer, and a narrow window (420 px wide),
  where the project row shows in full and nothing is wider than the window.

**Not covered:** everything that needs an account: the calendar, tasks, time tracking, calendar
sync, the four places in the left rail, Agenda's in Settings. The Windows app has no demo mode (the Android app has
one, see above), so a possible later step is a build with made-up data for these screens.

Each step is checked (the expected text is on screen) and gets a screenshot, also when it fails.
Results: the job summary, the `screenshots` artifact, and the branch `screenshots/<branch>`
(`README.md` with a table of every step, pictures in `shots/`, `app.log`), which can be read on
GitHub without downloading anything. These branches are overwritten on every run; delete old ones
whenever you like.

**How it works.** No new dependency: the script starts Electron with Chromium's
`--remote-debugging-port` and drives the page over the Chrome DevTools Protocol, with Node's
built-in `fetch` and `WebSocket` (Node 22 or newer). It finds buttons by their visible text or
aria-label, so a step like `click('Instellingen')` reads like what a person does. The pictures show
the page inside the window (laid out at 1280 x 800, or 420 x 760 and 340 x 620 for the narrow
window and the mini timer), not the Windows title bar. The logic that needs no window (finding the
app's page, matching labels, the report table) is in `screenshots-lib.mjs` and unit tested in
`screenshots-lib.test.mjs`. Add a step to the walk for every fix a person can see.

To run it yourself: `cd windows && npm ci && npm run screenshots`; on Linux without a screen
`xvfb-run -a -s "-screen 0 1280x1024x24" npm run screenshots`. The results are in
`windows/screenshots-out/`. It starts the app with its own empty settings folder, so it never
touches your own Planner data. It doesn't test the installed app: the installer smoke test does
that, and its security switches (the Electron fuses) block the debugging port by design.

## AI testers (Android and PC)

The scripted runs above check what they were told to check. The **AI testers** look further: one
Claude Code agent per persona (`testers/personas.json`: four on Android, four on the PC screens, in
Dutch, English, German, French, Spanish and Italian, light and dark, large text, a small phone, a
tablet, a narrow window) uses Planner like a new user with a goal of its own, takes a screenshot of
every step and writes a report (in Dutch) with every problem it found and a score out of 10. The
idea and the brief follow the `mobile-agent-testers` template (MIT), built into this repository
instead of a separate one and without its encryption (the owner's choice, see `docs/decisions.md`).

It runs **only when started**: Actions → AI testers → Run workflow (or a Claude Code session with
`gh api -X POST repos/{owner}/{repo}/actions/workflows/agent-testers.yml/dispatches -f ref=<branch>`).
Inputs: which personas per platform (`all`, `none` or ids), the brief, the most turns per agent and
the model. A run takes 30 to 45 minutes and uses the owner's Claude subscription (the secret
`CLAUDE_CODE_OAUTH_TOKEN`, made with `claude setup-token`).

- **Android**: the debug APK on an emulator in demo mode (see "Demo mode" above); the persona's
  language, theme, text size and screen size are set before the app starts. The agent's tools are
  `testers/android/phone.py` (screenshot plus what uiautomator sees, tap, swipe, type, keys).
- **PC**: the Windows app's screens (`windows/dist`, the same UI as the website) in headless Chrome
  at the persona's window size. The Windows app has no demo mode, so `testers/desktop/demo-api.js`
  stands in for `window.plannerAPI`: it answers like Google Calendar, Notion, ClickUp and the Planner
  server with the same made-up data as Android's demo mode, keeps changes in the page's storage and
  never reaches the network. It is never part of the app: `testers/desktop/desktop.mjs` serves
  `windows/dist` and adds it to the page. The agent's tools are that script's commands (screenshot
  plus the elements with where to click, click, drag, scroll, type, keys, `choose` for a native dropdown, whose list headless Chrome draws where a click can't reach it). `testers/desktop/smoke.sh`
  checks in CI ("Windows checks") that the demo still opens with the current UI.

Each agent works in a folder of its own (not the repository, so the developers' `CLAUDE.md` doesn't
reach it) and may run only its own tools. Results: the branch `agent-results/<branch>` (`README.md`
with the average score, a row per persona and every issue, most severe first; a folder per persona
with `report.md`, `findings.json`, the screenshots and `transcript.md`) and the run's
`agent-results` artifact. Agents sometimes misread a screen: look at the screenshots of an issue
before fixing it.

## What is covered

All tests are unit tests. Windows and website: 385 tests across 47 files (`src/` and `electron/`); the table names the main ones:

| File | Covers |
|---|---|
| `src/i18n.test.js` | every language (nl, en, fr, de, es, it) has exactly the same keys and placeholders; no em dashes or empty strings; every key the code uses exists; placeholders and the Dutch fallback |
| `src/lib/longPress.test.js` | Holding a day in the month: still for half a second runs once and the release is no click, a quick release is a click, moving more than 8 px or a cancel stops it, the day column under the pointer |
| `src/lib/dateTap.test.js` | A date above the hours makes a whole-day item in Dag and opens Dag in 3 dagen and Week |
| `src/lib/monthScroll.test.js`, `src/store/monthScroll.test.js` | Maand's endless weeks: which week and day a place is, the week it opens on (the current one on the second row, a search result's own), the title following the scrolling, the days loaded holding every week on screen, Back keeping the place |
| `src/lib/dates.test.js` | Local-time ISO with offset, date-only days, week and month ranges with any weekday as the first day (0 = Sunday to 6 = Saturday), the period title |
| `src/lib/edgeScroll.test.js` | Dragging near the top or bottom of the hours or Planning scrolls that way, faster nearer the end; nothing outside them or in a part too short, passing through doesn't scroll (same cases as Android's `EdgeScrollTest`) |
| `src/lib/allDayZone.test.js` | Travelling: an all-day event loaded in Brussels keeps its dates in New York and Tokyo (the same as loading it there), there and back again, timed events keep their moment, nothing moves in the same zone or from an unknown one, a day on the night the clocks change (same cases as Android's `AllDayZoneTest`) |
| `src/lib/loadedSpan.test.js` | The weeks kept loaded next to a new load (joined, cut at the most that is kept, never an old running timer), when the next weeks load ahead, and the days both events and time are loaded for; the load guard: an older load never overwrites a newer one or a change made here meanwhile |
| `src/store/scrollLoad.test.js` | Scrolling: the months around are there without a new question, and a jump while they load shows first |
| `src/lib/planFields.test.js` | The task's Wanneer fields: a day plans, no day unplans, no start is the whole day, an end at midnight, an end before the start and half-typed fields refused, a start keeping the length, quick days, the project's coming time slots, what Opslaan saves (`planChange`), the planning a new task is made with (`newTaskPlan`), a half-typed date ignored (`typedDay`) |
| `src/lib/wholeDay.test.js` | All-day events (same cases as Android's `WholeDayTest`, `ItemKindTest`): what stands above the hours, the order of the calendars, no gaps filled, how many lines show, which items have an icon |
| `src/lib/planning.test.js` | Time-slot descriptions written and read exactly as the spec; meeting links; deadline buckets; day layout and drag snapping; planned tasks wait for their day's events; a task dropped into, out of or within a slot or meeting (`dropIntoList`); meeting order numbers (`meetingTasks`, `orderMeeting`, `placeInMeeting`); a drop lands where the pointer is (`dropStart`); a dragged end (`resizeEnd`); which planned task or slot of its project a task snaps into (`snapTarget`); each task's own length in a slot, a slot after a task leaves (`slotAfterLeave`), the nearest Google colour; the block menu's actions (`blockMenu`), a split slot's tasks one after another (`slotSequence`); task links on notion.so, notion.site and notion.com and ClickUp ids with `-` and `_`; no `Project:` or `Taken:` line when empty; a block that crosses midnight on its last day; a whole-day plan with a last day (`pe`); a meeting link skipped while its calendar is not loaded (`meetingLinkStep`); order inside a deadline bucket (deadline, project order, title); a slot matched by its project id |
| `src/lib/settings.test.js` | The synced settings document: defaults, cleaning, unknown keys kept, projects and guessed properties, the date and time formats, the two display switches and every language value; the week start (0 = Sunday to 6 = Saturday, 7 read as Sunday, anything else Monday) |
| `src/lib/language.test.js` | The language setting: System, Nederlands, English, Français, Deutsch, Español, Italiano; System follows the first supported system language, else English; dates per language (nl-BE, en-GB, fr-FR, de-DE, es-ES, it-IT) |
| `src/lib/format.test.js` | Date formats (DD/MM/YYYY, MM/DD/YYYY, YYYY-MM-DD), clock times in 24h and 12h, the calendar's hour labels, as Time Tracker; what a date or time field shows and reads in each format (short entries such as 4/12 and 930, am and pm), what it refuses, and the arrow keys' steps |
| `src/lib/settingsOverview.test.js` | The line under each page in the list of settings pages: connected services, calendars shown, the first project names, which notifications are on |
| `src/lib/outbox.test.js` | Offline writes: which requests are queued, made-up answers (Notion properties read back, `toGoogleRaw` round trip), merging writes for one item, a create and delete made offline cancel out, order kept behind waiting writes, sending again with the temporary id swapped, last change wins (Notion by the minute, our own earlier write not counted), gone items, refused writes, Google insert sent twice, waiting service vs. others; one queue per service and account (a failing account holds up only its own writes), Google's rate-limit 403 waits while another 403 is a refusal, a write for an account that is gone is dropped and reported (never while the main sign-in is expired), `clear` on the main sign-out; a create whose answer was lost is found again and never made twice (also after the app closed, deleted, moved or undone meanwhile, identical items stay apart); `overlay`, `replaceId`, packing dates for the offline copy; writes to one item in order when an older one hangs, nothing sent or kept after signing out, two windows sharing the real ids, a timer's seconds |
| `src/lib/outboxLost.test.js` | Two devices and lost answers, each a found way to lose a change: per field, a create, change, move or delete without an answer, undo offline, no temporary id in another service |
| `src/lib/recurringMoves.test.js` | Moving and splitting series, checked against a separate expander of repeat rules |
| `src/lib/syncDocTabs.test.js` | Two tabs that share one stored copy, also with random changes on three devices |
| `src/store/audit4.test.js`, `src/store/auditAccounts.test.js`, `src/store/auditSeries.test.js` | Audit rounds 4 and 5 through the store: stopping a timer that was changed elsewhere; nothing of the old account after signing out or replacing one; links, notes, text and deleted days of a series that moves, splits or stops, also offline |
| `src/lib/sessionGate.test.js`, `src/store/account.test.js`, `src/platform/storage.test.js` | A main sign-out ends running requests, forgets everything loaded and the reminders to come, and counts the changes that were not sent; a full storage gives up the offline copy for them |
| `src/lib/syncDoc.test.js` | Offline copy, changed keys, debounced save, 409 merge, pull without losing unsaved keys; the main sign-out forgets both documents (data, base, unsent changes), the next account starts empty and a late answer for the old one is not taken; a device that never synced keeps the account's projects and calendars |
| `src/lib/timeTracking.test.js` | Rounding, schema detection, start and stop write the same properties as Time Tracker for Notion, required fields (also extra fields), an empty description is an empty title and a new entry takes the linked task's title, the poll's 60 s guards and "stopped on another device", a page Notion no longer finds, "next day" for an end before the start, when the description auto-saves; Recent (query, merge, at most 15), the running timers and "Hier verdergaan", what ▶ starts again; day totals split at midnight |
| `src/lib/extraFields.test.js` | Extra fields: the stored list (at most five, old string form, unknown keys kept), which properties can be one, the Notion value per type written, cleared and read back, default values, required fields |
| `src/lib/toggl.test.js` | Toggl Track: the project's `toggl` settings (with its `acct`), which entries belong to which project per scope (workspace, client, project) and account, running entries, GET calls and paging, the edit body (UTC times, duration, running entries) and its checks, PUT and DELETE of an entry and replacing it in the list, the 5-minute / 60 s load throttle, the hourly-limit error; a stopped entry without a stop time ends its duration after its start |
| `src/lib/clients.test.js` | Google, Notion and ClickUp clients: paging, guests never notified by default, a new event's guests and its sendUpdates, done tasks, task fields, a single-page Notion query (Recent), access roles, an event organized by the shared calendar itself |
| `src/lib/calendars.test.js` | Shared calendars: own ones first, the free/busy role and its "Bezet" title; which Google account a calendar goes with; an event moves inside one Google account and is copied only to another (`transferMode`), the copy with every field Planner can write (`eventCopyBody`); the user's calendar order (`orderCalendars`, also per account) and moving a row |
| `src/lib/taskEdits.test.js` | The same rules as Android's `TaskEditsTest`: a task deleted, ticked off or changed here stays that way in a load that started before and in any load for 2 minutes, the latest change counts, and a Google task deleted or ticked off here is done in Google's times read before |
| `src/store/gtaskOccurrence.test.js` | A coming occurrence of a repeating Google task: ticked off through the Planner server only, opened again by undo, back with the reason when Google refused; off the screen before Google answers, the next occurrence at once; a new repeating task never without its time |
| `src/lib/gtasktimes.test.js` | Google Tasks (advanced): the pasted cookie cleaned, the server calls and their error codes, matching Google's tasks to Planner's (by id in either form, else title and day; never another day), Google's time on the planning or deadline, Google's deadline written as a day (`setDeadline`, `deadlineAccess`), the counts, the repeating tasks the Tasks API leaves out (first open occurrence per series), each Google account's own connection, tasks and expiry (`accountTimes`, `nextTimesState`) |
| `src/lib/calsync.test.js` | Sync label (adopting an existing `Sync-NNNNN:`), settings with the Apps Script field names, token on/off with the frequency, run and clear calls |
| `src/lib/poll.test.js` | The minute timer: everything (tasks too) while in sight, calendars and time every 5 minutes while away |
| `src/lib/timerPush.test.js` | Timer events for the phones: what a start, edit and stop send, in order, the stopped entry named in the next start, nothing without Google, a failed send doesn't block the next |
| `src/lib/notify.test.js` | Which reminders fire when: own and calendar-default popups, all-day items, planned tasks and deadlines, long-running timers |
| `src/lib/deadlineLabel.test.js` | A deadline's label in three steps (late, today or tomorrow, later), whole days late, a time passed earlier today counts as late, the words with and without a time |
| `src/lib/notionBlocks.test.js` | A Notion page's text for the task form: the kinds of lines, numbered items counted, empty paragraphs skipped, other blocks or a next page mean "Verder lezen", at most 12 lines, dividers only between lines |
| `src/lib/clickupDetails.test.js` | A ClickUp task's details for the task form: markdown description as plain lines of every kind, at most 12 then "Verder lezen", checklists counted (empty ones left out), subtasks done or not, deleted attachments left out, start date and estimate in minutes |
| `src/lib/statusColor.test.js` | A status's colour: Notion's colour names (and `_background`), ClickUp's hex colours, none |
| `src/lib/newKinds.test.js` | What "+" offers (Afspraak, Tijdslot, Taak, Timer only with time tracking), which kind it opens with, a timer now or for a chosen range, where a new task can go, which other properties the new-task form shows |
| `src/lib/eventTimer.test.js` | What an event's or slot's "Timer starten" fills in: its project (a slot's own, the event's, else its first linked task's that tracks time), the first open Notion task of that project, the title or the slot's task as description, nothing without a time-tracked project or for out of office and a working location (Android: `EventTimerTest`) |
| `src/lib/calendarImport.test.js` | Calendar files and links (same cases as Android's `CalendarImportTest`): .ics events with a time zone (also Outlook's Windows names and summer time), UTC, floating and all-day times, a duration, escaped text and folded lines, a repeat rule kept and its changed occurrences left out, cancellations; Google Calendar "add to calendar" links (all day, a time zone, a repeat rule, no dates), event links (`eid`), Outlook compose links, webcal to Google's subscribe page; other links refused; the first calendar link in a text |
| `src/components/panelActions.rule.test.js` | The panel buttons rule (`docs/design.md`): inside a side panel every Save/Create/Cancel/Clear/Done button sits in the shared `PanelActions` row, with one primary button, first, and the delete as a danger icon; a hand-built panel button fails the test |
| `src/components/required.rule.test.js` | Required fields (`docs/ui-rules.md`): marked only by the shared `<Field required>`, `RequiredMark` or `<TitleInput required>` (an asterisk after the name); a hand-built "*" or an input with `required` whose field is not marked fails the test |
| `src/components/filters.rule.test.js` | Filters apply at once (`docs/ui-rules.md`): the Agenda, Taken and Tijd filter panels keep no draft (no `useState`), every checkbox, choice and day in them writes on change, and Klaar is only `onClose` |
| `electron/openArgs.test.cjs` | The .ics files and webcal links on Windows' command line, Chromium switches skipped; a file read only when it exists and is at most 1 MB |
| `src/lib/guests.test.js` | Guests: plausible addresses, chips from Enter/comma/"Name <address>", duplicates and your own address skipped, when the list is editable, suggestions from loaded events, attendees written with kept entries unchanged |
| `src/lib/commands.test.js` | Search, shortcuts (never while typing), undo window, RSVP and join links, "this event / this and following / all" edits of recurring events (`recurring.js`) |
| `src/lib/taskDates.test.js`, `src/store/sourceDates.test.js` (Android `TaskDatesTest`, `GtaskTimesRepoTest`) | Every task source's Planning and Deadline: older settings keep what they did, which choices are greyed, a used date swaps, never nowhere; a date kept in Planner goes into the planning document only, a date of the service only to the service; the new-task form follows |
| `src/store/series.test.js` | Saving a repeating event through the store: all, this and following, another calendar |
| `src/lib/recurring.test.js` | A moved series takes the days and end of its rule along (`moveRecurrence`); what a split keeps; "This and following": the new series gets what is left of a COUNT (occurrences before the split counted from Google's instances), else an UNTIL at the last occurrence (`splitRecurrence`, `lastOccurrence`); the new series keeps colour, reminders, visibility, place and guests |
| `src/lib/layers.test.js` | The open layers (panels, pop-ups, menus): Escape closes the top one only |
| `src/lib/eventStyle.test.js` (`hasChanges`) | The event panel's Opslaan: greyed out while only the same calendar and guests (in any letter case) are passed; a new calendar, guest list, title or project/colour enables it |
| `src/lib/formState.test.js` | Forms: a reload overwrites only untouched fields (`mergeClean`); an end that is not after the start, also for whole days (`rangeProblem`); when a range needs its own end date |
| `src/lib/emptyStates.test.js` | Why Taken or Tijd is empty (loading, not set up, filtered, every task planned, really empty); one message when every source failed, a source that needs a new sign-in keeps its own line |
| `src/lib/uiHelpers.test.js` | Keyboard clicks (Enter, Space) against pointer clicks, arrow keys in a choice group, when arrows may turn the calendar's page, Tab inside a modal layer, black or white on a colour |
| `src/lib/onboarding.test.js` | First-run steps, going back without Google, skip and finish |
| `src/lib/webSession.test.js` | Web sign-in (PKCE, start page, callback), addresses (Google direct, Notion/ClickUp through the server), renewal; Notion and ClickUp from the server (`/tokens`): taken on a new browser, uploaded once from an older sign-in, disconnect everywhere (also when offline), server renewal and 410, Google needed first; several accounts per service (adding, extra Google accounts, "this is already your main account", expired accounts kept until disconnected, the right token per account); a 429 or server error on renewal keeps the Google sign-in (only a 400 asks to sign in again); a path can never leave its service's base address |
| `src/platform/web.test.js` | Redirect sign-in keeps the verifier per tab; the callback is redeemed and the address cleaned; forged callbacks refused |
| `electron/apiRequest.test.cjs` | Fixed host per service, refused shapes (`push` only posts `timer`), a path can never leave the service's base address (`..`, encoded steps, a scheme at the start) and a refused path never reaches the network, the token per service, one renewal on 401, a ClickUp 401 retried only with a newer token |
| `electron/auth.test.cjs` | Windows sign-in through the server and a local callback, renewal, "sign in again"; the same `/tokens` behaviour as the web (hand-over, migration, disconnect everywhere, server renewal, ClickUp never renewed, several accounts per service and extra Google accounts); a 429 or server error on renewal keeps the Google sign-in and a Notion account; Google's file picker (chosen, closed, refused, a second choice) |
| `electron/timeoutFetch.test.cjs`, `src/lib/timeoutFetch.test.js` | Every request gets a 30 second limit; a service that never answers ends the request, which the website's door reports as no connection |
| `electron/tokens.test.cjs` | Sign-ins encrypted at rest, plain fallback, unreadable ones count as signed out |
| `electron/tray.test.cjs` | Tray menu and tooltip with and without a running timer (the timer line, the four actions), the jump list and its `--open=` argument, every language |
| `src/lib/launchAction.test.js` | What a tray or jump list action opens in the window |
| `electron/windowState.test.cjs` | Window size and position restored only on a screen that still exists; the mini timer's place, kept on a screen |
| `electron/buildConfig.test.cjs` | The real app keeps its name, app ID and installer ID; the Dev build is a separate app |
| `electron/bundlePath.test.cjs` | `app://bundle/` maps only to files inside `dist/` |

Android: JVM tests in `android/app/src/test/` (532 tests; the table names the main ones):

| File | Covers |
|---|---|
| `QuarterTickTest` | Dragging over the hours: a tick per quarter, a firmer one on the hour |
| `SettingsOverviewTest` | The line under each page in the list of settings pages: connected services, calendars shown, the first project names, which notifications are on |
| `SettingsAndMergeTest` | The synced settings document: defaults, odd values, unknown keys such as `calsync` kept, the date and time formats and the display switches, every language value, the merge rule, the meeting links' optional order number `o`, Google Calendar's colours and the order new projects get them |
| `NotifySettingsTest` | The `notify` key with the web app's field names, rejected values, unknown keys kept |
| `AllDayZoneTest`, `PlacedInTest` | Travelling: an all-day event placed in Brussels keeps its dates in New York and Tokyo (the same as loading it there), there and back again, timed events keep their moment, a day on the night the clocks change; the loaded data and a saved copy from another zone (also the coming days) are placed in the phone's zone, one without a zone is stamped as it is |
| `RemindersTest` | Which reminders fire when: own and calendar-default popups, hidden calendars and declined events, planned tasks with a lead, all-day items at the chosen time (a day lead the day before), deadlines, done tasks, long-running timers; a reminder missed before the item was known comes at once, once, only the latest, not after the start |
| `DeadlineLabelTest` | The same three steps as `deadlineLabel.test.js`: late by whole days, a time earlier today late by 0 days, today, tomorrow, later |
| `NotionBlocksTest` | The same page text as `notionBlocks.test.js` |
| `ClickUpDetailsTest` | The same ClickUp details as `clickupDetails.test.js` |
| `StatusColorTest` | The same colours as `statusColor.test.js` |
| `TaskEditsTest` | A task deleted, ticked off or changed here stays that way in a load that started before, and in any load for 2 minutes; the latest change counts (undo puts it back); a changed task a load lacks isn't added. `GtaskTimesTest` also: a Google task deleted or ticked off here is done in Google's times read before |
| `EventEditsTest`, `RefreshGateTest` | An event deleted, edited or created during a load stays that way in the load's result; older edits are not laid over newer data; one background refresh at a time, a change during it loads once more |
| `HoldTrackerTest` | A long press let go near where it began is a hold (the block menu), however much the finger wobbled; moving away is a drag |
| `SlotsTest`, `SlotOwnTimeTest`, `MembershipTest`, `PlanningTest`, `SlotSnapTest`, `BlockMenuTest` | Slot descriptions exactly as the spec (each task's own length too); a task's own time inside its slot (in the window, shown, kept when joining, carried along when the slot moves); which planned task or slot a dragged task snaps into and the merged slot's time; a slot after a task leaves; the nearest Google colour; where a drop lands (`dropMinute`); the block menu's actions, a split slot's tasks one after another; a slot's list after a drop (`dropInto`, same rule as Windows); which tasks belong to a slot or meeting and in which order (`MeetingOrder`); planning values; why Taken is empty (no source, a load error, every task planned, nothing open); which tasks Taken lists (its own filter, Niet ingepland: no planning or one that ended before today) |
| `StructureTest` | The structure fixes of 2026-12-15 (twins of `planning.test.js` and `routineEvents.test.js`): a slot's project by its `plannerProject` id, then its Project line, title and calendar; the hidden property; one way to recognise events; a slot task with only a start; dropping long-past plannings of tasks no longer loaded (ids without dashes and case); old routine pages Ingepland; the top-level `slotCal` no longer written |
| `RecurrenceTest` | A moved series takes the days and end of its rule along (`move`); what a split keeps (`followingBody`); an all-day series ends on a day; "This and following": the old series ends before the instance, the new one keeps the rule and gets what is left of a COUNT (or an UNTIL at the last occurrence); which id an edit goes to |
| `SignOutTest`, `DeviceKeysTest` | Signing out of the main account clears the synced documents, their sync state and the waiting changes; a load still running at the sign-out brings nothing back; what was loaded can be dropped while the documents stay; which device values go with the account |
| `FormStoreTest`, `PlanFormTest` | What an open form keeps over a rotation (a value per key, dropped when the form closes) and the minute clock; the Wanneer card: fields of a planning, a start keeping the length, the whole day, an end before the start refused, quick days, the project's time slots, what Opslaan writes (a planning, back to Taken, into or out of a slot) |
| `AgendaTest` | Day agendas for the widgets, the next item, a day's load, search |
| `WholeDayTest`, `ItemKindTest` | All-day events: what stands above the hours (events with times of 24 hours or longer too), their order by the calendars, the old Compact keys kept in the synced settings, which items have an icon |
| `StripPagesTest`, `PlanRowsTest` | The week row and the fold-out month (which page and line show a day); Planning's rows, today's place in them and which days load next |
| `WatchDataTest` | What the phone sends the watch: Taken's late and today groups, which tasks can start a timer or be ticked off, Timer starten (tasks, then recent entries, never the running one), the running timer, time logged today, an unchanged snapshot not sent again, the messages both ways read back and unknown bytes ignored, a task that keeps only a start sent without an end and with its status, the phone's language and clock format, a reminder for the watch with its kind, what a tap opens and the shared dismissal id, the calendars a new appointment can go in (writable, shown, no birthdays or slot calendars, main primary first), the task lists a new task can go in, a new task's day as deadline or whole-day planning, a task's deadline time, notes and people, this week's time only when the whole week is loaded, an answer to an invitation read back and only Google's three answers, an event's calendar (Planner's colour first), project, description as short plain text, free, your answer to an invitation (none when you organise it) and its guests (at most 8, with the count), the watch's Filter leaving out its calendars and projects everywhere but the running timer, with every calendar and project still listed to switch back on, and the Filter read back |
| `WatchViewTest` (wear/) | The watch: time so far as h:mm:ss, the phone's time, range, day and duration formats, the status circle per status group, the timer title, the ring of the planned time, the next appointment (never all-day, slots or planned tasks), today's tasks counted once, colours with the phone's fallback blue, where a tap on a reminder opens the watch app, a planned task whose day has passed showing that day, all-day events in the list and never as the next appointment; days and appointments that passed while the phone is out of reach, all days on an item's page, the day before the next appointment's time |
| `WatchRemindersTest` | The watch's own alarms for the phone's reminders: those still ahead, soonest first, and those due less than an hour ago that haven't shown yet (also after a newer list from the phone, and all of them at once when one alarm goes off), at most 64, each with its text; sent again only when they changed; the watch's alarm stays quiet when the phone's copy already came (also a few minutes apart) or when it is over an hour late, the phone's copy stays quiet right after the watch's own and shows again for a snooze; the lists read back over the Data Layer |
| `WatchCompleteTest` | Voltooien from the watch: ticked off at once when the database has its done status, otherwise the watch asks which one (once for several tasks of one database, again for a status no longer offered), databases that ask different things or a task that can't be ticked off stay on the phone; which watches the phone hands a reminder to (the capable ones, else connected watches that show reminders of their own) |
| `NewItemTest` (wear/) | A new appointment or task on the watch: the next whole hour as start, the calendar and list chosen last while still offered, the times or whole day sent to the phone, a task with or without a day, the two weeks of days |
| `WidgetDataTest` | What the Dag, Week, Tijd, Maand and Nu widgets draw, and from what width Agenda en taken goes side by side: timeline blocks and lanes, the hours shown (cut around now), worked time per project and day, the week and month days, week numbers, deadlines per day, recent entries |
| `WidgetBudgetTest` | A widget's list stops before it gets too heavy for Android to hand to the launcher, however many sizes the launcher keeps: what fits stays whole, the rest is counted, no heading without a line, the first line always shows, long titles weigh more, tasks take at most half beside the agenda |
| `WidgetWakeTest` | The list widgets (Planning, Agenda en taken, Taken, Routines) are drawn again at unlock, at most once every two minutes |
| `DeviceCalendarsTest` | Phone calendars: stable ids, which ones are extra (not already from Google), events from the Calendar Provider (all-day dates, declined), no duplicates; the widgets' coming days next to the app's range |
| `CalendarOrderTest` | The user's calendar order (`calOrder`): listed calendars first, the rest with your own first; stored only once set |
| `SharedCalendarsTest` | Shared calendars: own ones first, read-only and free/busy roles, "Bezet" for busy-only events, the address in an e-mail, calendar ID or Google Calendar link |
| `TaskPropsTest` | Reading, writing and diffing the Notion properties the task dialog edits (the undo) |
| `TimeTrackingTest` | Rounding and the properties written on start, stop and edit (running or not, opdracht cleared) and for an entry recorded for a picked time, as Time Tracker for Notion; what blocks a stop (description, then opdracht, then a required extra field); an empty description is an empty title and a new entry takes the linked task's title; the poll's 60 s guards and "stopped on another device"; "next day" for an end before the start; when the description auto-saves; discard vs delete; "Start" (yesterday when later than now) and "Einde" (next day when before the start); the time fields guessed from a database and the drop-down choices; Recent (filter, order, merge, at most 15), the running timers and "Hier verdergaan", what ▶ starts again; Recent with Toggl Track entries and Tijd's filter |
| `NewKindsTest` | What + offers (the same kinds and order as Windows' `newKinds.js`), a timer now or for a picked time (one hour), a widget's "+" asking first while other targets open their form, the new-task form's other properties (same rule as `taskFieldDefs`) |
| `EventTimerTest` | The same rules as Windows' `eventTimer.test.js` for an event's or slot's "Timer starten" |
| `PanelActionsRuleTest` | The panel buttons rule (`docs/design.md`): Save, Create, Cancel, Clear, Done, Delete and the timer buttons are only built by the shared `PanelActions` row (InputSheet, FullScreenDialog); a hand-built one outside a yes/no AlertDialog fails the test |
| `SignInRuleTest` | The welcome screen offers Android's account window and, under it, the browser sign-in for an account that isn't on the phone |
| `RequiredFieldsRuleTest` | Required fields (`docs/ui-rules.md`): marked only by the shared `requiredLabel` (an asterisk after the name); a hand-built " *" label or a "… is verplicht" placeholder fails the test |
| `FiltersApplyRuleTest` | Filters apply at once (`docs/ui-rules.md`): the filter sheets (`PanelFilterSheet.kt`, the Agenda's `CalendarFilterSheet`) keep no draft state, and Klaar is only `onDismiss` |
| `ListReorderTest` | Where a dragged row of a slot's tasks lands |
| `DragControllerTest` | One drag at a time (a second source can't start, move or end it), no drop target left after a cancel, the cancel zone drops nothing, a list leaving doesn't remove another list's target, a list scrolled under a still finger gives the new hit, only what lies over the calendar covers it |
| `EdgeScrollTest` | Held near the top or bottom of the hours or Planning they scroll that way, faster nearer the end; nothing over the all-day row, the folded list or in a part too short; the bottom edge lies where the folded list starts; passing through an edge doesn't scroll, only staying there |
| `SheetFlingGuardTest` | A fling that ends in the drawer's list leaves the resting sheet alone; a sheet the finger dragged still settles |
| `TimeMarkTest`, `DayDotsTest`, `PanelFilterTest`, `SwipeBaseTest`, `SwipeColumnsTest`, `SwipeSlopTest`, `LoadedSpanTest` | An answer of the view model to an earlier swipe never pulls the grid back (`SwipeEchoes`); The grid swipe moves its own first day at once and only follows another first day from outside (endless swiping, also across the new year); whether a finger is a sideways swipe (the direction moved most, also after one big move on a slow frame; held still it is a long press); how far a swipe goes (a quick short flick always moves one step its way); The time range marked by press and drag (quarter hours, at least one, within the day); the mini month's dots (up to three colours per day); Taken's and Tijd's own project filters as stored on the device; the weeks kept loaded (joined, cut at the most that is kept, never an old running timer), what scrolling asks for and which months load ahead |
| `ScrollLoadTest` | Scrolling loads events beside a running refresh, which leaves them there (also after a jump far away); loaded weeks are read again only after five minutes or a change elsewhere; offline, new weeks are not known as empty; at most 400 days stay |
| `MonthFollowTest`, `MonthGridTest` | Maand's endless weeks: which week and day a point is on, the week it opens on (today's on the second row, again after a new start of the app), the title following the scrolling, a late answer never pulling a fling back, Vandaag, how many items fit a day |
| `FabPlacementTest` | + and the toolbar ride up with the Taken sheet, never below their place, and fade together |
| `RoutinesNoteTest` | The Routines widget never says there are no routines while they couldn't be read |
| `SyncLookTest` | Which icon the refresh button shows: busy, failed, offline, changes waiting |
| `DropLiftTest` | A task from a list lands above the finger |
| `ToolbarPlacementTest` | The toolbar and + centered together and on narrow screens too; they leave on scrolling down, return on scrolling up; the strips around them that take no taps |
| `WeekDaysTest`, `DayEdgeTest` | The week row's days (always from the first day of the week in Settings) and the day under a drop; the hours ending at midnight |
| `DisplayFormatTest` | Date formats, clock times in 24h and 12h and the hour labels, the same output as Windows' `format.js` |
| `ExtraFieldsTest` | Extra fields as on Windows: the stored list, the Notion value per type written, cleared and read back, default values, required fields |
| `EventFormTest` | The event screen as on Windows: Opslaan only once something changed (Maken once valid); after a sent Ja / Nee / Misschien the other changes are saved, else the screen closes |
| `GuestsTest` | Guests as on Windows: plausible addresses, adding and removing chips, your own address and duplicates skipped, when the list is editable, suggestions, the attendees written (kept entries unchanged) |
| `ApiClientsTest`, `CalendarExtrasTest` | Google, Notion and ClickUp parsing; reminders, series, video links and RSVP; a new event's guests |
| `AccountsTest`, `ServerAccountsTest`, `TokensClientTest`, `DocSyncerTest` | Sign-in and renewal (only a 400 is a refusal); Notion and ClickUp from the server (`/tokens`) as on the web and Windows; the synced documents: offline copy, save, 409 merge, a change made during a sync kept and pushed, two syncs at once run one after the other, clearing for the next account, a document that belongs to another account (a restored backup) dropped before the first save; answers that arrive after a sign-out or a disconnect are ignored |
| `FormatTest`, `AppLanguageTest` | Month titles, the widget's "next" text and lengths as "1 u 42" in the app's language; the app language as a locale (nl-BE, en-GB, fr-FR, de-DE, es-ES, it-IT), System following the phone or English |
| `AccountSwitchTest` | Another main account signs in while a renewal, disconnect or write of the one before is under way: nothing goes out as, or is kept for, the new one |
| `OutboxLostTest` | The cases of `outboxLost.test.js`, and a queue kept by an older version is still sent |
| `OutboxLookupTest` | A create whose answer was lost is found again and never made twice, as on Windows |
| `OutboxTest`, `OfflineCallsTest` | Offline writes as on Windows (`outbox.test.js`): which requests are queued, made-up answers, merging writes for one item, a create and delete made offline cancel out, order kept, conflicts (the other change wins), gone items, refusals, temporary ids replaced, one queue per service and account, Google's rate-limit 403, a write whose account is gone; `ServiceCaller` with the outbox, an event's raw round trip and a Notion page made offline read back; `OutboxLookupTest`: the same lost answers, order per item, sign-out and temporary ids as on Windows |
| `GtaskTimesTest`, `GtaskTimesClientTest`, `GtaskTimesRepoTest` | Google Tasks (advanced) as on Windows (`gtasktimes.test.js`): the pasted cookie cleaned, the server calls and their error codes, matching Google's tasks to Planner's (by id in either form, else title and day), Google's time on planning and deadlines, Google's deadline written as a day (`deadlineAccess`, `deadlineWritten`), no write for repeating tasks, the repeating tasks the Tasks API leaves out (first open occurrence per series, never deleted through the Tasks API; ticked off through the server, the next one at once, undo, a refused tick), a new task never shown without its time (`withoutTimes`, `askAgain`), each Google account's own connection, tasks and expiry (`accountView`, `next`, `allExpired`) |
| `BackupRulesTest` | Only the settings file is backed up; tokens, caches and the outbox never |
| `DemoServerTest`, `DemoSeedTest` (in `src/testDebug/`) | Demo mode for the emulator tests: a load gets only its window; the made-up data (all-day items on every day of the week of 28 December and two weeks from today, meetings on working days, a running timer, unique events, the offline cache round trip); the demo file's options; no network; every service signed in without real tokens; the synced documents kept on the phone |
| `RemoteTimerTest`, `PushRegistrarTest`, `PushClientTest` | Timer pushes: reading the message (ids as the app keeps them), following a start only without an own timer (or for the same or the switched-away entry), a stop ends only its entry, unknown projects ignored; registering the push token while signed in with Google and removing it before the sign-out; `/push/devices` with the Google token |
| `CalendarWatchTest`, `CalendarWatcherTest` | Google Calendar push channels: one per shown calendar, renewed on its last day and the old one stopped after, a calendar turned off loses its channel, older duplicates end, offline tries again next time and a refusal waits 6 hours, the same channel id for every phone of the account on one day, at most 25 calendars, the server's address asked once |
| `ServiceHooksTest`, `HookWatcherTest` | ClickUp and Toggl webhooks: targets from the projects' sources, the hook address next to the calendar one, missing hooks made, suspended ones switched on, leftovers and doubles removed, Toggl hooks enabled and validated, ClickUp's and Toggl's formats; checked once and then only after 12 hours or when the sources change, a source taken away loses its hook, offline counts as not checked |

Plus the script tests in `android/scripts/tests/` (version parsing and bumping, version codes, keystore-secret decoding, and the emulator tests' screen and DataStore reading). The Windows screenshot run's helpers are tested in `windows/scripts/screenshots-lib.test.mjs` (the app's page among the debugging targets, finding buttons and options by their text, the report table).

Worker (`worker/`): `src/weather.test.js` (an opened item's weather: video calls name no place, only a place the text really names, home only without a location, the hours that count, whole days on the place's own date, only rounded coordinates to Open-Meteo), `src/drive.test.js` (Google's file picker: only the picker's own scope, the way back per app, the names of the picked files, no token handed out), `src/index.test.js` (sign-in start, callback and token swap for Google, Notion and ClickUp, the website and its files; the Google token answer carries the e-mail from the ID token, never the ID token; only a real refusal is a 400, a rate limit is 429, any other failure 502), `src/sync.test.js` (settings and planning documents per Google account, 409 on an older base, an array refused; two saves at the same moment through the account's writer: one stored, the other gets it back; a writer that can't be reached is a 503, never "nothing stored"), `src/accountstore.test.js` (what Workers KV held is taken over, an older version it still shows never wins from something saved, deletes stay deleted, every change copied to KV and a failed copy written later), `src/permanentIds.test.js` (an account id never comes to mean another account, an older app's sign-in lands under its own id, two devices renewing at once use one renewal, everything survives without KV), `src/timeout.test.js` (the 30 second limit on the server's own calls, 504 when a service never answers), `src/proxy.test.js` (Notion, ClickUp and Toggl pass-through for the website, nothing else), `src/calsync.test.js` (copies, private and custom modes, buffers, labels, the schedule, clearing copies; a copy that still runs because of its buffer is kept, copies of events with unusual ids are recognised, switching the sync off during a run stays off) and `src/tokens.test.js` (Notion and ClickUp sign-ins per Google account: sealed at rest, refresh tokens never in an answer, renewal by the server with the rotated pair stored, a renewal refused once keeps the sign-in and one refused again some minutes later deletes it, a refusal from before a new sign-in doesn't count, a rate limit or other failure keeps the sign-in, a refusal after another device renewed uses that device's token, also when it shows up late, an account id the server never gave out is not stored, disconnect, unknown services, at most one renewal per call) `src/gtasktimes.test.js` (Google Tasks (advanced) test: the Android sign-in forms and answers, a raw HTTP answer and a chunked body, the sync answer decoded by the Tasks API's ids with time, whole day, repeat and done, the pasted sign-in sealed and checked against the signed-in account, Google's refusal reported with the way it was sent, a refused master token forgotten, disconnect; one connection per Google account: both read with each task's account, the same account replaces its sign-in, one disconnected alone, the first stored form still read, one expired account dropped while the other works, a write found in the account that has the task) and `src/push.test.js` (timer notifications: phones per Google account, at most 10, only the push token stored, unregister, gone tokens forgotten, the FCM access token reused, nothing sent without the secret, refused input, the signed JWT checked with the public key; calendar changes: the watch token and address, a change reaches only that account's phones at high priority with one collapse key, a channel's first `sync` message and forged or foreign tokens send nothing; ClickUp and Toggl hooks reach the token's phones as `tasks` and `time`, Toggl's validation answered; a Notion event only with Notion's signature, to the accounts filed under its workspace, the verification code shown for a while; the Notion workspace list filled at sign-in and at listing, emptied at sign-out), `src/mcpauth.test.js` (the MCP sign-in for Claude and other assistants: discovery documents, 401 with where to sign in, any https or loopback redirect address registers but not plain http, https localhost, a fragment or a user name, loopback addresses on any port, the consent page with the app's host before Google and its Allow refused without the same browser's cookie, Google's main sign-in through the existing callback, the sealed code redeemed only with the PKCE verifier and the same address, an expired code, renewal with a new refresh token, Google's refusal as `invalid_grant`, the apps' token endpoint never redeems a Claude sign-in) and `src/mcp.test.js` (the MCP server: initialize, server/discover, tools/list, notifications, an expired token and a token Google refuses give 401; the tools against fake Google, Notion and ClickUp: calendars Planner shows, a day in the person's time zone, events created and moved with their length kept, read-only calendars refused, projects and tasks from the synced settings with Notion's done statuses left out, a failing source reported next to the rest, a timer started with a linked task and the extra field's default after the running one stopped with the project's rounding, one of several running timers stopped by id; events marked as time slot with its tasks, routine, meeting with your answer, out of office or event, with their reminders; an invitation answered with only your own entry changed; reminders set with the e-mail ones kept; a task ticked off in Notion only with a chosen or asked done status (kept for the source), in Google Tasks and ClickUp (done before closed); a task planned in Notion's field, Google Tasks (day only) or Planner's planning document, leaving its meeting; time entries of Notion and Toggl with totals, weekly goal and invoiced; Toggl timers listed, started with the client's project and billable default and stopped now or at a given end), `src/mcproutines.test.js` and `src/routinesources.test.js` (the assistant's routine tools read every project's routine databases, or the one shared pair, plan a routine in its own project's calendar and report its project), run with `node --test` in the "Worker" CI job.

## Strategy

- **Logic lives in `src/lib/` and gets unit tests.** Slot descriptions, dates, rounding and the synced documents are where silent data errors would end up in the user's calendar, Notion or ClickUp. The API clients take the network as a parameter, so `node --test` covers them with fake answers.
- **Compatibility is tested where it can break silently:** time entries use the same properties as Time Tracker for Notion, slot descriptions match the spec, calendar sync uses the owner's Apps Script field names.
- **Security-relevant main-process logic is split into Electron-free modules** (`apiRequest.cjs`, `tokens.cjs`, `bundlePath.cjs`) so it can be unit tested.
- **Not covered by unit tests:** `main.cjs` (the installer smoke test only checks that it starts), the store and the React components. They were checked by driving the website build in a browser against mocked Google, Notion, ClickUp and server answers (desktop 1440 x 900 and phone 390 x 844, light and dark); see the pull request for the screenshots.

No coverage tool is configured.

## Manual checks

For each pull request (before or after it is merged: merging only waits for green CI), install the Dev installer and/or the debug APK from the CI run (the installer installs as *Planner Dev*, the APK as *Planner Dev*, each next to the real app) and follow the steps in the pull request. Before a release, also check:

- [ ] Windows and https://planner.wim.to: sign in with Google, Notion and ClickUp; drag a task into the week; open a time slot; start and stop a timer (the Notion row gets its start, end and status); with an extra field set up, fill it in and see it in Notion.
- [ ] Dark mode on and off: text stays readable.
- [ ] Toggl Track: in a project's Tijdregistratie choose Toggl Track, add a Toggl account ("Toggl-account toevoegen", paste the API token), pick a workspace and a client or project; your Toggl entries show in the Tijd tab (Windows, website and phone), a click opens the Toggl panel: change the description, Toggl project or times and Opslaan (the change shows in Toggl), Verwijderen asks first and removes it in Toggl, Openen in Toggl opens Toggl. Loskoppelen under Accounts removes it on every device.
- [ ] Several accounts: under Instellingen › Accounts the main Google account shows Hoofdaccount and Uitloggen; Account toevoegen under Google, Notion, ClickUp and Toggl Track adds a second account (Toggl asks the API key in the side panel). Adding the main Google account again says "Dit is al je hoofdaccount". The second Google account's calendars show in their own group in Settings and Tonen, and an event in one of them can be opened, changed and created. Pickers show the accounts as groups; a source of the second account loads its tasks. Loskoppelen asks first and removes the account on every device.
- [ ] Windows: the mini timer (top-bar button and tray menu) stays on top with "Mini-timer altijd bovenop" on and not with it off; back to the full window; on Windows 11 the window shows Mica. Recent shows stopped entries and ▶ starts one again (also on Android, from the menu's Tijd). Date and time format 12h/YYYY-MM-DD change the calendar and the panels on every platform.
- [ ] Android: sign in, drag a task from the Tasks sheet into the week, start and stop a timer from the notification, add the widgets, share a link from the browser to Planner.
- [ ] Calendar files and links: open an .ics invitation with Planner (Android: from the mail app or Files; Windows: right-click › Open with › Planner) and the new appointment opens filled in; a file with several events opens the list. Share a Google Calendar event link to Planner on the phone and the event opens; drop an .ics file on the Windows window or the website.
- [ ] Every language (Settings › Weergave › Taal, on every platform): English, Français, Deutsch, Español and Italiano show all text translated, with dates in that language; Systeem follows the language of Windows, the browser or the phone (English when Planner doesn't have it). The widgets and the tray menu follow.
- [ ] After a release: install over the previous version. Settings and a running timer are kept; you are asked to sign in with Notion once (older versions used an API key).

## Reading a crash from a release APK

Release APKs are minified. Download `Planner-<version>-mapping.txt` from the matching GitHub Release and decode the trace with R8's `retrace` (Android SDK `cmdline-tools/latest/bin/retrace`):

```bash
retrace Planner-<version>-mapping.txt stacktrace.txt
```

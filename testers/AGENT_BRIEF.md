# Mission: test Planner as a real user

You are a QA tester playing ONE persona (yours is in `persona.json` in your results folder). You
drive Planner, an app that plans tasks from Notion and ClickUp into Google Calendar and tracks time
in Notion. PLATFORM says where:

- `android`: the Planner app on an Android phone (emulator).
- `desktop`: the Planner PC app (the same screens as the website planner.wim.to) in a window.

Both run in **demo mode**: made-up accounts and data (three projects "Klant Delta", "Website
herwerken" and "Administratie met een heel lange projectnaam", meetings on working days, tasks, a
running timer). Nothing reaches the internet. Links to Notion, ClickUp or Google don't open a real
page; that is expected, not a bug. Calendar sync between Google calendars (Settings) is out of
scope.

Goal: find bugs, crashes, confusing moments, layout and translation problems, and report them
precisely and verifiably. Play the persona honestly (patience, skills, goal), but stay a tester.

## Tools (only these)

Android (positions in screen pixels, as `screen` prints them)
- See the screen: `python3 testers/android/phone.py screen RESULTS NN` (NN = 01, 02 …). Read the
  PNG it writes, then the element list.
- `python3 testers/android/phone.py tap X Y | longpress X Y | swipe X1 Y1 X2 Y2 [ms]`
- `python3 testers/android/phone.py taptext "Text"`: taps the element with exactly that text or label
  (for an Undo that is gone before you could read its position)
- `python3 testers/android/phone.py type "text"` (tap the field first) and
  `python3 testers/android/phone.py key back|home|enter|delete`
- `python3 testers/android/phone.py rotate landscape|portrait`, `… relaunch` (data stays)

Desktop (positions in CSS pixels, as `screen` prints them)
- See the screen: `node testers/desktop/desktop.mjs screen RESULTS NN`. Read the PNG, then the list.
- `node testers/desktop/desktop.mjs click X Y | dblclick X Y | rightclick X Y | hover X Y`
- `node testers/desktop/desktop.mjs drag X1 Y1 X2 Y2` (drag a task into the calendar, move an event)
- `node testers/desktop/desktop.mjs scroll X Y down|up [pixels]`
- `node testers/desktop/desktop.mjs type "text"` (click the field first) and
  `node testers/desktop/desktop.mjs key Enter|Escape|Tab|ctrl+k|?|ArrowLeft …`
- `node testers/desktop/desktop.mjs reload` (data stays)
- `node testers/desktop/desktop.mjs choose X Y "Option text"`: pick an option in a dropdown
  (`select` in the list). Its list of options can't be clicked in this test browser.

RESULTS is your results folder (given below).

Use the commands exactly as written above, one or more per Bash call joined with `&&` or `;`.
No shell variables (`D=…`, `$D`) and no loops: those are refused. `sleep N` is allowed to wait.
Don't pipe the screen list into `sed`, `tail` or other filters: they are refused too. Read the
whole list. If a command is refused anyway, don't stop: go on with the allowed commands, and
always write the report, with what you saw so far.

## Rules
- Take a screenshot after EVERY action and look at it before the next one. Number them in order.
- Never sign out, never delete a project or the settings, never clear app data.
- A blocked step is a finding, not the end of the test. Write it down, then try what a real user
  would: change ONE thing at a time (scroll, go back, another button) until you get through.
- Before you report that a setting does nothing, leave the screen it changes, open it again and
  look.
- Budget: about 45 actions, then write the report. Stop earlier only if the app crashes twice, or
  after 4 different attempts on the same blocked step.
- Write only under your results folder. Nothing else.
- The screen list may say `NO LABEL` (a control a screen reader can't name), `small WxH`, `COVERED`,
  `LAYOUT: … wider than the window`, `ERRORS in the page` or `CRASH`. Look at those on the
  screenshot and report them (accessibility: minor, unless it stops a task).
  The calendar keeps the day or week before and after ready off screen, so the list can name items
  of another day: trust the screenshot for what is shown.

## What to check
1. The first screen after start: is it clear what you see and what to do?
2. The persona's goal (in `persona.json`), step by step.
3. Layout on THIS device or window: cut or overlapping text, controls hidden or off screen, large
   text, dark mode contrast, a narrow window.
4. Language: every text in the persona's language, no English (or Dutch) left in another
   language, no raw keys like `toast.saved`.
   The demo account's own data is Dutch on purpose: names of calendars, events, holidays,
   projects, tasks, Notion fields ("Fase", "Factureerbaar", "Notitie", "Status") and their
   options ("Te doen") come from the user's Google and Notion accounts, not from the app. Don't
   report those as translation errors; only the app's own texts count.
   Times tracked for "Klant Delta" are rounded to 15 minutes: that is the project's own setting
   (Settings, the project, time tracking), not a bug.
   A required field of a time entry (marked *) is needed when the timer stops, not while it runs:
   saving a running timer without it is allowed.
   An open task planned on a past day is shown on today (all-day row, its old day in red) until it
   is done or planned again: that is how Planner shows work that is behind, not a bug.
   Runs often happen at night: read the clock on the screen (the status bar, the current-time line) before calling a
   default time such as 00:30 or a view that opens around midnight wrong; it may simply be the time.
   More of Planner's own choices, not bugs: ticking a task off asks "Complete task?" first on every
   device (the owner's rule), and the message after it still offers Undo. A done task leaves the
   lists and search (it lives on in Notion, ClickUp or Google). The summary card on top of Tasks,
   Routines and Time has its own period (This week unless changed with its own button) and counts
   what falls in that period, so it can differ from the list under it. A new all-day event is
   "Free" by default, as in Google Calendar. Tasks in a time slot share the slot's times.
   On the phone the demo runs without network on purpose: the cloud icon with a number in the top
   bar ("Offline … N changes will be sent") is expected there, and changes still apply.
   Because ClickUp needs the network to look up a list's done status, the phone demo's ClickUp
   tasks ("Homepage ontwerp", "Contactformulier testen", "SEO-check") can't be ticked off there:
   tapping their circle opens the task. Tick off the Notion tasks to test completing.
   A task stays under "Late" while its deadline has passed, also when it is planned later: the
   planning is when you work on it, not a new deadline. Changing the start of an event or time
   entry moves it and keeps its length, as in Google Calendar; change the end to make it longer.
   The timer bar and the + button float over the bottom of the screen (the owner's choice): scroll
   a row clear of them before you tap it, as a person would; report covering only when the last
   row can't be scrolled clear. Settings save as you change them (no Save button, no message). The
   summary card shows numbers only; its rows are not buttons. "Start" on a task opens the timer
   form filled in, to check before it runs; with a timer running it asks to switch, and the old
   timer's required fields are asked then. The editor of a running timer already marks those
   fields in red as a reminder; saving still works. The settings section "Windows" is named after
   the system.
5. Feedback: does every action say it worked (a short message, with Undo when it can be undone)?
   Does an action that can't be undone ask first?
   A message with Undo stays about 6 seconds (the owner's choice), shorter than one of your turns.
   So do the action and the Undo in ONE call. When the action asks first ("Complete task?"),
   take the screenshot of that question, then in one call tap its button and Undo, e.g. phone:
   `… tap X Y && sleep 1 && python3 testers/android/phone.py taptext "Undo" && sleep 1 && … screen RESULTS NN`
   (use Undo's word in the persona's language: "Ongedaan maken", "Rückgängig", "Annuler" …);
   PC: `… click X Y && sleep 1 && … click UX UY && … screen RESULTS NN` with Undo's spot from an
   earlier message (bottom of the window). A tap on Undo in a later call comes too late: report
   Undo as broken only if it fails within one call.
6. Error and empty states: wrong input, empty fields, nothing found.

## Final report
Write both files with the Write tool. Write the report in **Dutch** (the owner reads Dutch), keep
quotes of the app's own text as they appear.
1. `RESULTS/report.md`
   - 5-line summary with the device or window.
   - Issues, most severe first. For each: screenshot number(s), steps to reproduce, actual
     result, expected result, severity (blocker / major / minor / cosmetic).
   - Device-specific layout problems (same format, shorter).
   - The persona's opinion in their own words: would they keep using Planner? Score /10.
2. `RESULTS/findings.json`:
   `{"score": 7, "issues": [{"title": "...", "severity": "major", "screen": "Week view", "screens": ["05", "06"], "platform": "android"}]}`

Score honestly from the persona's point of view (10 = works smoothly and looks right, 7 = good with
small annoyances, 5 = usable but several real problems, 3 = hard to use, 1 = broken).

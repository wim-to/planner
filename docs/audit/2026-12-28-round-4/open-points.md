# Small points left open by the four rounds of 2026-12-28

All Low: cosmetic, or only in an unusual moment. Older ones are in GitHub issue 441.

## Calendar

- PC: scrolling the list up past the oldest event loads again; a list slot past midnight is one drop target; the hours are built again
  when the handle is pulled back; "+3 meer" is cut at 360 px; the focus is lost after Enter on a day of the small month.
- Phone: dragging in the month doesn't scroll at its edge; Back does nothing once when a block is selected on another tab; a widget's
  item opens behind an open form; "+" ignores a notch on the right.
- Several quick moves of one event can reach Google in another order. A series moved over a clock change keeps its real length.
- An item left out of a series in the hour a clock change skips can be read wrongly. An all-day reminder over a clock change is an hour off.

## Tasks, time and routines

- A refused offline change stays visible until the next load (up to two minutes). An item made and deleted offline counts as waiting.
- Undo of an event edit on the phone also puts back what others changed since. A refused undo can show two messages.
- The end of a running timer's form is cleared after midnight. The save-and-stop button does nothing while a stop is still going on.
- Switching timers can overlap by seconds. "Volgende week" on Tijd lists the running timer.
- A task deadline with a time is an hour off on the days the clock changes, in the phone's task form.
- Time slots lose their project when it is renamed and the slot is old; two projects with the same name can be mixed up.
- Routines: a log line's offset is that of noon; the summary's "all" period and "meer dan vorige week" are worded loosely.
- "Altijd inplannen" routines follow the home time zone while travelling (a choice for the owner, not a fault).

## Watch and widgets

- Watch: the day's minutes and ticks stay on yesterday until the phone is reached; Start from a reminder switches timers without asking;
  Create pressed twice makes two; "Nieuwe taak" loses the chosen day.

## Sync, server and builds

- A deleted item can return after three unanswered saves of the synced documents. The server keeps a sign-in in memory for 5 minutes
  after it was deleted. Damaged settings are read differently by the PC and the phone.
- The limit on place suggestions doesn't hold while the counter is down. An MCP sign-in code could be used twice within its short life.
- The publish jobs in the workflows have no time limit of their own.

## Text

- The German summary wraps; "Hoofdaccount" shows on the website; Tijd's columns are 32 px short; some text sizes are in px.
- Search on the PC stops at 20 results without saying so.
